package io.github.yutils.suishengji.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import io.github.yutils.suishengji.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

class UpdateNetworkException(message: String, cause: Throwable? = null) : IOException(message, cause)

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

data class AppReleaseInfo(
    val tagName: String,
    val displayVersion: String, // e.g. v0.0.2 (uses GitHub release name when present, fallback tag)
    val notes: String,
    val htmlUrl: String,
    val allApkAssets: List<ReleaseAsset>,
    val recommendedApk: ReleaseAsset?
)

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

class AppUpdateManager(
    private val context: Context,
    private val apiUrl: String = BuildConfig.GITHUB_RELEASES_API
) {
    private val userAgent = "SuiShengJi-Android-Updater/${BuildConfig.VERSION_NAME}"

    /**
     * Checks GitHub Releases. Success(null) = no newer release; Success(info) = update available;
     * Failure(exception) = network unreachable or API error.
     */
    suspend fun checkForUpdate(currentVersionName: String = BuildConfig.VERSION_NAME): Result<AppReleaseInfo?> = withContext(Dispatchers.IO) {
        try {
            val body = httpGetText(apiUrl)
            val info = parseLatestNewerRelease(body, currentVersionName)
            Result.success(info)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(if (t is UpdateNetworkException) t else UpdateNetworkException(t.message ?: "Network error", t))
        }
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
            val displayName = o.optString("name", "").ifBlank { tag }
            val info = AppReleaseInfo(
                tagName = tag,
                displayVersion = if (displayName.startsWith("v", ignoreCase = true)) displayName else "v$displayName",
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
        // Match user's APK naming pattern (contains flavor if any, and release builds preferred)
        val flavor = BuildConfig.FLAVOR.lowercase()
        return apks.firstOrNull { it.name.lowercase().contains(flavor) && it.name.lowercase().endsWith("release.apk") }
            ?: apks.firstOrNull { it.name.lowercase().contains(flavor) }
            ?: apks.firstOrNull { it.name.lowercase().contains("release") }
            ?: apks.first()
    }

    /**
     * Streams the APK to cacheDir/apk_updates with progress callbacks and cancellation support.
     */
    suspend fun downloadApk(
        asset: ReleaseAsset,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean = { false }
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "apk_updates").apply { mkdirs() }
        // Remove stale update files to free space
        dir.listFiles()?.forEach { runCatching { it.delete() } }

        val safeName = asset.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val tmp = File(dir, "$safeName.part")
        val target = File(dir, safeName)
        try {
            val parentJob = coroutineContext.job
            downloadToFile(
                urlStr = asset.downloadUrl,
                dest = tmp,
                hintTotal = asset.sizeBytes,
                onProgress = onProgress,
                onTick = {
                    parentJob.ensureActive()
                    if (isCancelled()) throw CancellationException("Download cancelled")
                }
            )
            if (!tmp.renameTo(target)) throw IOException("Cannot finalize APK file")
            target
        } catch (t: Throwable) {
            runCatching { if (tmp.exists()) tmp.delete() }
            throw t
        }
    }

    private fun downloadToFile(
        urlStr: String,
        dest: File,
        hintTotal: Long,
        onProgress: (Long, Long) -> Unit,
        onTick: () -> Unit,
        redirects: Int = 0
    ) {
        if (redirects > 5) throw IOException("Too many redirects while downloading APK")
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", userAgent)
            conn.connect()
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location") ?: throw IOException("Redirect missing Location")
                val next = URL(URL(urlStr), loc).toString()
                return downloadToFile(urlStr = next, dest = dest, hintTotal = hintTotal, onProgress = onProgress, onTick = onTick, redirects = redirects + 1)
            }
            if (code != 200) throw IOException("Download HTTP $code")

            val total = conn.contentLengthLong.let { if (it > 0) it else hintTotal }
            conn.inputStream.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var downloaded = 0L
                    var lastEmit = 0L
                    while (true) {
                        onTick()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        downloaded += n
                        val now = System.currentTimeMillis()
                        if (now - lastEmit > 120 || (total > 0 && downloaded >= total)) {
                            onProgress(downloaded, total)
                            lastEmit = now
                        }
                    }
                    out.fd.sync()
                    onProgress(downloaded, if (total > 0) total else downloaded)
                }
            }
            if (dest.length() <= 0L) throw IOException("Downloaded APK is empty")
        } finally {
            conn.disconnect()
        }
    }

    fun canRequestInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun launchPackageInstaller(apkFile: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openReleasePage(info: AppReleaseInfo) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.htmlUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
