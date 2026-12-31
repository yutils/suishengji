package io.github.yutils.suishengji.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import io.github.yutils.suishengji.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.coroutines.coroutineContext

class UpdateNetworkException(message: String, cause: Throwable? = null) : IOException(message, cause)

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String? = null
)

data class AppReleaseInfo(
    val tagName: String,
    val displayVersion: String, // e.g. v0.0.2 (uses GitHub release name when present, fallback tag)
    val notes: String,
    val htmlUrl: String,
    val allApkAssets: List<ReleaseAsset>,
    val recommendedApk: ReleaseAsset?
)

/**
 * Pure byte-count rules for resumable downloads. Rounded HTML size hints (e.g. "83.5 MB") must NEVER
 * be used to decide whether a download finished; only exact HTTP Content-Length / Content-Range headers count.
 */
object DownloadStreamRules {
    fun parseContentRangeTotal(contentRange: String?): Long {
        if (contentRange.isNullOrBlank()) return -1L
        val tail = contentRange.trim().substringAfterLast('/', "").trim()
        if (tail.isEmpty() || tail == "*") return -1L
        return tail.toLongOrNull() ?: -1L
    }

    fun resolveTotalBytes(
        contentRangeTotal: Long,
        contentLength: Long,
        resumeFrom: Long,
        append: Boolean,
        fallbackHint: Long
    ): Long {
        if (contentRangeTotal > 0) return contentRangeTotal
        if (contentLength > 0) return if (append) resumeFrom + contentLength else contentLength
        // Only when HTTP provides no length at all do we use hint for display (never for completion checks)
        return maxOf(resumeFrom, fallbackHint, 0L)
    }

    fun isSessionComplete(bytesReadThisSession: Long, expectedContentLength: Long): Boolean {
        if (expectedContentLength < 0) return true // chunked/unknown length: EOF is authoritative
        return bytesReadThisSession == expectedContentLength
    }

    fun is416LocalComplete(localLength: Long, serverTotalFromRange: Long): Boolean {
        return localLength > 0 && serverTotalFromRange > 0 && localLength == serverTotalFromRange
    }
}

object VersionRules {
    /** versionCode -> versionName per user rule: code=12 -> 0.1.2, 206 -> 2.0.6, 1234 -> 12.3.4 */
    fun versionNameFromCode(code: Int): String =
        "${code / 100}.${(code / 10) % 10}.${code % 10}"

    /** Parses "0.0.2" or "v0.0.2" into (0, 0, 2); ignores pre-release suffix like "-beta.1". */
    fun parseSemver(raw: String): Triple<Int, Int, Int>? {
        val t = raw.trim().let { s -> if (s.startsWith("v", ignoreCase = true)) s.substring(1).trim() else s }
        val core = t.substringBefore('-').substringBefore('+').trim()
        if (core.isEmpty()) return null
        val parts = core.split('.')
        if (parts.size !in 1..3) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        return Triple(nums.getOrElse(0) { 0 }, nums.getOrElse(1) { 0 }, nums.getOrElse(2) { 0 })
    }

    fun compare(a: Triple<Int, Int, Int>, b: Triple<Int, Int, Int>): Int {
        if (a.first != b.first) return a.first.compareTo(b.first)
        if (a.second != b.second) return a.second.compareTo(b.second)
        return a.third.compareTo(b.third)
    }

    fun isNewer(tagOrVersion: String, currentVersionName: String): Boolean {
        val r = parseSemver(tagOrVersion) ?: return false
        val c = parseSemver(currentVersionName) ?: return false
        return compare(r, c) > 0
    }
}

/**
 * Pure-JVM parsers for GitHub's public web endpoints (github.com), which are NOT subject to
 * api.github.com's 60 requests/hour anonymous IP rate limit.
 */
object ReleaseWebParser {
    private val anchorRegex = Regex("""<a\s+[^>]*?href="([^"]*/releases/download/[^"]+)"[^>]*>""", RegexOption.IGNORE_CASE)
    private val sizeRegex = Regex("""[>\s](\d+(?:\.\d+)?)\s*(B|KB|MB|GB)\s*</span>""", RegexOption.IGNORE_CASE)
    private val shaRegex = Regex("""sha256:([0-9a-fA-F]{64})""")

    fun parseExpandedAssets(html: String, origin: String): List<ReleaseAsset> {
        val result = LinkedHashMap<String, ReleaseAsset>()
        for (m in anchorRegex.findAll(html)) {
            val rawHref = decodeEntities(m.groupValues[1]).trim()
            val hrefOnlyPath = rawHref.substringBefore('?').substringBefore('#')
            val rawFileName = hrefOnlyPath.substringAfterLast('/')
            val fileName = runCatching { URLDecoder.decode(rawFileName, "UTF-8") }.getOrDefault(rawFileName)
            if (!fileName.endsWith(".apk", ignoreCase = true)) continue

            val fullUrl = when {
                rawHref.startsWith("http://", true) || rawHref.startsWith("https://", true) -> rawHref
                rawHref.startsWith("/") -> origin.trimEnd('/') + rawHref
                else -> origin.trimEnd('/') + "/" + rawHref
            }
            // Inspect the markup following this <a> tag for size and official sha256 digest
            val tailStart = m.range.last + 1
            val tailEnd = minOf(html.length, tailStart + 6000)
            val tail = html.substring(tailStart, tailEnd)

            val sizeBytes = sizeRegex.find(tail)?.let { sm ->
                val num = sm.groupValues[1].toDoubleOrNull() ?: 0.0
                val mult = when (sm.groupValues[2].uppercase()) {
                    "KB" -> 1024.0
                    "MB" -> 1024.0 * 1024.0
                    "GB" -> 1024.0 * 1024.0 * 1024.0
                    else -> 1.0
                }
                (num * mult).toLong()
            } ?: 0L
            val sha256 = shaRegex.find(tail)?.groupValues?.get(1)?.lowercase()

            result[fullUrl] = ReleaseAsset(name = fileName, downloadUrl = fullUrl, sizeBytes = sizeBytes, sha256 = sha256)
        }
        return result.values.toList()
    }

    fun parseAtomNotes(xml: String, tag: String): String {
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                setExpandEntityReferences(false)
            }
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
            val entries = doc.getElementsByTagName("entry")
            for (i in 0 until entries.length) {
                val el = entries.item(i) as? Element ?: continue
                val id = el.getElementsByTagName("id")?.item(0)?.textContent.orEmpty()
                val links = el.getElementsByTagName("link")
                var linkHref = ""
                for (j in 0 until links.length) {
                    val l = links.item(j) as? Element ?: continue
                    val h = l.getAttribute("href").orEmpty()
                    if (h.contains("/releases/tag/")) {
                        linkHref = h
                        break
                    }
                }
                val entryTag = linkHref.substringAfter("/releases/tag/", "").substringBefore('?')
                    .ifBlank { id.substringAfterLast('/') }
                if (entryTag == tag) {
                    val html = el.getElementsByTagName("content")?.item(0)?.textContent.orEmpty()
                    return htmlToPlainText(html).take(3000)
                }
            }
            ""
        } catch (_: Exception) {
            ""
        }
    }

    internal fun htmlToPlainText(html: String): String {
        if (html.isBlank()) return ""
        var s = html
        s = s.replace(Regex("""(?is)<(script|style)[^>]*>.*?</\1>"""), "")
        s = s.replace(Regex("""(?i)<br\s*/?>"""), "\n")
        s = s.replace(Regex("""(?i)</(p|div|li|ul|ol|h[1-6]|blockquote|pre|tr)>"""), "\n")
        s = s.replace(Regex("""(?i)<li[^>]*>"""), "• ")
        s = s.replace(Regex("""<[^>]+>"""), "")
        s = decodeEntities(s)
        // Strip common leftover Markdown markers so release notes read as clean plain text
        s = s.replace("**", "").replace("__", "").replace("~~", "").replace("`", "")
        s = s.replace(Regex("""(?m)^\s*#{1,6}\s+"""), "")
        s = s.lines().joinToString("\n") { it.trimEnd() }.trim()
        return s.replace(Regex("\n{3,}"), "\n\n")
    }

    private fun decodeEntities(s: String): String {
        var out = s
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
        out = Regex("""&#(\d+);""").replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 0..0x10FFFF) Character.toChars(code).concatToString() else m.value
        }
        return out.replace("&amp;", "&")
    }
}

class AppUpdateManager(
    private val context: Context,
    private val apiUrl: String = BuildConfig.GITHUB_RELEASES_API
) {
    private val userAgent = "SuiShengJi-Android-Updater/${BuildConfig.VERSION_NAME}"

    private companion object {
        const val TAG = "AppUpdateManager"
    }

    private val repoUrl: String get() = BuildConfig.GITHUB_REPO_URL.trimEnd('/')
    private val originUrl: String get() = URL(BuildConfig.GITHUB_REPO_URL).let { "${it.protocol}://${it.host}" }

    /**
     * Checks GitHub Releases. Success(null) = no newer release; Success(info) = update available;
     * Failure(exception) = network unreachable or rate-limited.
     * Primary path uses github.com web endpoints (no 60 req/hour API rate limit); falls back to REST API.
     */
    suspend fun checkForUpdate(currentVersionName: String = BuildConfig.VERSION_NAME): Result<AppReleaseInfo?> = withContext(Dispatchers.IO) {
        try {
            return@withContext Result.success(checkViaGithubWeb(currentVersionName))
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Log.w(TAG, "github.com web check failed, falling back to REST API: ${t.message}")
        }
        try {
            val body = httpGetText(apiUrl)
            Result.success(parseLatestNewerRelease(body, currentVersionName))
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(if (t is UpdateNetworkException) t else UpdateNetworkException(t.message ?: "Network error", t))
        }
    }

    /**
     * Uses releases/latest 302 redirect (GitHub guarantees latest non-draft, non-prerelease release),
     * expanded_assets HTML for APK download links/sizes/SHA-256, and releases.atom for notes.
     */
    private fun checkViaGithubWeb(currentVersionName: String): AppReleaseInfo? {
        val latestUrl = "$repoUrl/releases/latest"
        val conn = URL(latestUrl).openConnection() as HttpURLConnection
        val tag: String
        val releaseHtmlUrl: String
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 12_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml")
            conn.connect()
            val code = conn.responseCode
            if (code == 404) return null // Repository has no formal release yet
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location") ?: throw UpdateNetworkException("Redirect without Location")
                val resolved = URL(URL(latestUrl), loc).toString()
                // When no non-prerelease release exists, GitHub redirects /releases/latest back to /releases
                if (!resolved.contains("/releases/tag/")) return null
                val extracted = resolved.substringAfter("/releases/tag/").substringBefore('?').substringBefore('#').trim().trimEnd('/')
                if (extracted.isBlank()) throw UpdateNetworkException("Blank tag in releases/latest redirect")
                tag = extracted
                releaseHtmlUrl = resolved
            } else {
                throw UpdateNetworkException("Unexpected HTTP $code on releases/latest")
            }
        } catch (e: UpdateNetworkException) {
            throw e
        } catch (e: Exception) {
            throw UpdateNetworkException(e.message ?: "Cannot reach github.com", e)
        } finally {
            conn.disconnect()
        }

        if (!VersionRules.isNewer(tag, currentVersionName)) return null

        val assetsHtml = httpGetText("$repoUrl/releases/expanded_assets/${Uri.encode(tag)}")
        val apks = ReleaseWebParser.parseExpandedAssets(assetsHtml, originUrl)
        val notes = runCatching {
            ReleaseWebParser.parseAtomNotes(httpGetText("$repoUrl/releases.atom"), tag)
        }.getOrDefault("")

        val displayVersion = "v" + tag.removePrefix("v")
        val preferred = pickPreferredApk(apks)
        return AppReleaseInfo(
            tagName = tag,
            displayVersion = displayVersion,
            notes = notes,
            htmlUrl = releaseHtmlUrl,
            allApkAssets = apks,
            recommendedApk = preferred
        )
    }

    private fun httpGetText(urlStr: String, redirects: Int = 0): String {
        if (redirects > 5) throw UpdateNetworkException("Too many redirects")
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10_000
            conn.readTimeout = 12_000
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.connect()
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location") ?: throw UpdateNetworkException("Redirect without Location")
                val next = URL(URL(urlStr), loc).toString()
                return httpGetText(next, redirects + 1)
            }
            if (code != 200) {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(600) }
                }.getOrNull().orEmpty()
                if (code == 403 && errBody.contains("rate limit", ignoreCase = true)) {
                    throw UpdateNetworkException("GitHub API HTTP 403 rate limit: 当前网络或代理出口 IP 的 GitHub 匿名额度已用完")
                }
                throw UpdateNetworkException("GitHub API HTTP $code")
            }
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                var n = reader.read(buf)
                while (n != -1) {
                    if (sb.length > 2_000_000) break
                    sb.append(buf, 0, n)
                    n = reader.read(buf)
                }
                sb.toString()
            }
            if (text.isBlank()) throw UpdateNetworkException("Empty response from GitHub")
            return text
        } catch (e: UpdateNetworkException) {
            throw e
        } catch (e: Exception) {
            throw UpdateNetworkException(e.message ?: "Cannot reach GitHub", e)
        } finally {
            conn.disconnect()
        }
    }

    fun parseLatestNewerRelease(jsonText: String, currentVersionName: String): AppReleaseInfo? {
        val arr = try {
            JSONArray(jsonText)
        } catch (e: Exception) {
            throw UpdateNetworkException("Invalid GitHub response format", e)
        }
        val candidates = ArrayList<Pair<Triple<Int, Int, Int>, AppReleaseInfo>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("draft", false) || o.optBoolean("prerelease", false)) continue
            val tag = o.optString("tag_name", "").ifBlank { o.optString("name", "") }
            if (!VersionRules.isNewer(tag, currentVersionName)) continue
            val ver = VersionRules.parseSemver(tag) ?: continue

            val assetsArr = o.optJSONArray("assets") ?: JSONArray()
            val apks = ArrayList<ReleaseAsset>()
            for (j in 0 until assetsArr.length()) {
                val ao = assetsArr.optJSONObject(j) ?: continue
                val name = ao.optString("name", "")
                val url = ao.optString("browser_download_url", "")
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                    apks.add(ReleaseAsset(name, url, ao.optLong("size", 0L)))
                }
            }
            val preferred = pickPreferredApk(apks)
            val info = AppReleaseInfo(
                tagName = tag,
                displayVersion = "v" + tag.trim().removePrefix("v"),
                notes = o.optString("body", "").trim(),
                htmlUrl = o.optString("html_url", BuildConfig.GITHUB_REPO_URL + "/releases"),
                allApkAssets = apks,
                recommendedApk = preferred
            )
            candidates.add(ver to info)
        }
        if (candidates.isEmpty()) return null
        candidates.sortWith { a, b -> VersionRules.compare(b.first, a.first) }
        return candidates.first().second
    }

    private fun pickPreferredApk(apks: List<ReleaseAsset>): ReleaseAsset? {
        if (apks.isEmpty()) return null
        if (apks.size == 1) return apks.first()
        // 单一 flavor 后优先挑正式 release APK，兼容排除历史 Release 上遗留的 -pure / debug 附件
        return apks.firstOrNull {
            val n = it.name.lowercase()
            n.endsWith("release.apk") && !n.contains("pure") && !n.contains("debug")
        } ?: apks.firstOrNull { it.name.lowercase().contains("release") }
            ?: apks.first()
    }

    /**
     * Streams the APK to cacheDir/apk_updates with HTTP Range resume and automatic retry on stalls.
     * Partial downloads are kept in .part so slow/lossy direct connections can resume instead of restarting.
     */
    suspend fun downloadApk(
        asset: ReleaseAsset,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean = { false }
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "apk_updates").apply { mkdirs() }
        val safeName = asset.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val tmp = File(dir, "$safeName.part")
        val target = File(dir, safeName)
        // Clean other stale files, keep this asset's .part for resume
        dir.listFiles()?.forEach { f -> if (f != tmp) runCatching { f.delete() } }
        if (target.exists()) runCatching { target.delete() }

        val parentJob = coroutineContext.job
        val onTick: () -> Unit = {
            parentJob.ensureActive()
            if (isCancelled()) throw CancellationException("Download cancelled")
        }

        var lastError: Throwable? = null
        val maxAttempts = 6
        for (attempt in 1..maxAttempts) {
            onTick()
            try {
                downloadOnce(asset.downloadUrl, tmp, asset.sizeBytes, onProgress, onTick)
                if (!asset.sha256.isNullOrBlank()) {
                    val actual = sha256OfFile(tmp)
                    if (!actual.equals(asset.sha256, ignoreCase = true)) {
                        runCatching { tmp.delete() } // discard bad bytes so next attempt starts clean
                        throw IOException("安装包完整性校验失败（SHA-256 不匹配），已清理后自动重新下载")
                    }
                }
                if (!tmp.renameTo(target)) throw IOException("Cannot finalize APK file")
                return@withContext target
            } catch (ce: CancellationException) {
                runCatching { if (tmp.exists()) tmp.delete() }
                throw ce
            } catch (t: Throwable) {
                lastError = t
                Log.w(TAG, "Download attempt $attempt/$maxAttempts failed (resumed size=${tmp.length()}): ${t.message}")
                onTick()
                kotlinx.coroutines.delay(minOf(1000L * attempt, 4000L))
            }
        }
        throw lastError ?: IOException("Download failed")
    }

    private fun downloadOnce(
        urlStr: String,
        dest: File,
        hintTotal: Long,
        onProgress: (Long, Long) -> Unit,
        onTick: () -> Unit,
        redirects: Int = 0
    ) {
        if (redirects > 5) throw IOException("Too many redirects while downloading APK")
        val resumeFrom = if (dest.exists()) dest.length() else 0L
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("User-Agent", userAgent)
            if (resumeFrom > 0) {
                conn.setRequestProperty("Range", "bytes=$resumeFrom-")
            }
            conn.connect()
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location") ?: throw IOException("Redirect missing Location")
                val next = URL(URL(urlStr), loc).toString()
                return downloadOnce(next, dest, hintTotal, onProgress, onTick, redirects + 1)
            }
            if (code == 416) {
                val serverTotal = DownloadStreamRules.parseContentRangeTotal(conn.getHeaderField("Content-Range"))
                if (DownloadStreamRules.is416LocalComplete(resumeFrom, serverTotal)) {
                    // Local .part already holds exactly the server's byte count -> let SHA-256 verify content
                    onProgress(resumeFrom, serverTotal)
                    return
                }
                runCatching { if (dest.exists()) dest.delete() }
                throw IOException("Range not satisfiable (HTTP 416, local=$resumeFrom, server=$serverTotal), restarting from 0")
            }
            if (code != 200 && code != 206) throw IOException("Download HTTP $code")

            val append = resumeFrom > 0 && code == 206
            val expectedThisSession = conn.contentLengthLong // exact Content-Length from server, or -1 if unknown
            val totalFromRange = DownloadStreamRules.parseContentRangeTotal(conn.getHeaderField("Content-Range"))
            // Display total comes ONLY from exact HTTP headers; hintTotal is never used to decide completion
            val total = DownloadStreamRules.resolveTotalBytes(totalFromRange, expectedThisSession, resumeFrom, append, hintTotal)
            var bytesReadThisSession = 0L
            val baseOffset = if (append) resumeFrom else 0L
            conn.inputStream.use { input ->
                FileOutputStream(dest, append).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var lastEmit = 0L
                    while (true) {
                        onTick()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        bytesReadThisSession += n
                        val now = System.currentTimeMillis()
                        val done = baseOffset + bytesReadThisSession
                        if (now - lastEmit > 120) {
                            onProgress(done, if (total > 0) total else done)
                            lastEmit = now
                        }
                    }
                    out.fd.sync()
                }
            }
            if (dest.length() <= 0L) throw IOException("Downloaded APK is empty")
            // Completion is judged strictly by exact Content-Length of THIS session (never the rounded HTML hint)
            if (!DownloadStreamRules.isSessionComplete(bytesReadThisSession, expectedThisSession)) {
                throw IOException("Stream ended early in session ($bytesReadThisSession / $expectedThisSession bytes), resuming")
            }
            val finalLen = dest.length()
            onProgress(finalLen, if (total > 0) maxOf(total, finalLen) else finalLen)
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Directly launches the system package installer without pre-checking or requesting unknown-app permission
     * in-app. Any OS-level confirmation/permission prompt is handled natively by the system installer UI.
     */
    @Suppress("DEPRECATION", "QueryPermissionsNeeded")
    fun launchPackageInstaller(apkFile: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // Explicitly grant read permission to every installer component so multi-step ROM installers never lose access
        runCatching {
            val resolved = context.packageManager.queryIntentActivities(intent, 0)
            for (ri in resolved) {
                val pkg = ri.activityInfo?.packageName ?: continue
                runCatching { context.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
        }
        context.startActivity(intent)
    }

    fun openReleasePage(info: AppReleaseInfo) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.htmlUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun openUrlInBrowser(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
