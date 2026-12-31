package io.github.yutils.suishengji.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.yutils.suishengji.BuildConfig
import io.github.yutils.suishengji.core.asr.Segment
import io.github.yutils.suishengji.core.asr.SegmentCodec
import io.github.yutils.suishengji.core.asr.WordCodec
import io.github.yutils.suishengji.core.asr.WordItem
import io.github.yutils.suishengji.core.asr.WordJoiner
import io.github.yutils.suishengji.core.data.Scenes
import io.github.yutils.suishengji.core.data.TranscriptRecord
import io.github.yutils.suishengji.core.text.PrivacyMasker
import io.github.yutils.suishengji.core.util.FormatUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import io.github.yutils.suishengji.core.i18n.L10n

enum class ExportKind(val labelKey: String, val ext: String, val mime: String) {
    TXT("纯文本 TXT", "txt", "text/plain"),
    MARKDOWN("Markdown 文稿", "md", "text/markdown"),
    SRT("SRT 字幕", "srt", "application/x-subrip"),
    VTT("WebVTT 字幕", "vtt", "text/vtt"),
    JSON("完整数据 JSON", "json", "application/json"),
    CSV("句段表格 CSV", "csv", "text/csv");

    val label: String get() = L10n.t(labelKey)
}

object ExportManager {

    private data class Cue(val startMs: Long, var endMs: Long, val text: String)

    private fun buildCues(segments: List<Segment>, words: List<WordItem>): List<Cue> {
        val raw = ArrayList<Cue>()
        if (words.isNotEmpty()) {
            var curWords = ArrayList<WordItem>()
            fun flush() {
                if (curWords.isEmpty()) return
                val text = WordJoiner.joinWords(curWords).trim()
                if (text.isNotEmpty()) {
                    val s = (curWords.first().start * 1000f).toLong().coerceAtLeast(0L)
                    val e = (curWords.last().end * 1000f).toLong().coerceAtLeast(s + 600L) + 100L
                    raw.add(Cue(s, e, text))
                }
                curWords = ArrayList()
            }
            for (w in words) {
                if (w.text == "\n" || w.text == "\n\n") {
                    flush()
                    continue
                }
                val prevEnd = curWords.lastOrNull()?.end
                curWords.add(w)
                val text = WordJoiner.joinWords(curWords)
                val gap = if (prevEnd != null) (w.start - prevEnd) else 0f
                val ends = w.text.lastOrNull() in setOf('。', '！', '？', '!', '?', '；', ';')
                val dur = w.end - curWords.first().start
                val tooLong = text.count { !it.isWhitespace() } >= 22 || dur >= 6.5f || (gap > 1.3f && text.length > 3)
                if (ends || tooLong) flush()
            }
            flush()
        } else {
            for (seg in segments) raw.add(Cue(seg.startMs, maxOf(seg.startMs + 800L, seg.endMs), seg.text))
        }

        // Resolve overlaps so timeline is strictly increasing
        for (i in 1 until raw.size) {
            val prev = raw[i - 1]
            val cur = raw[i]
            if (prev.endMs > cur.startMs) {
                prev.endMs = maxOf(prev.startMs + 200L, cur.startMs - 40L)
            }
        }
        return raw.filter { it.text.isNotBlank() }
    }

    fun render(record: TranscriptRecord, kind: ExportKind, includeMeta: Boolean = false, maskPrivacy: Boolean = false): String {
        val segs = SegmentCodec.fromJson(record.segmentsJson)
        val words = WordCodec.fromJson(record.wordsJson)
        val text = record.displayText
        val maskedText = if (maskPrivacy) PrivacyMasker.mask(text).first else text

        return when (kind) {
            ExportKind.TXT -> {
                if (includeMeta) {
                    buildString {
                        appendLine(record.title)
                        appendLine(L10n.t("时间：{0} · 时长：{1} · 字数：{2}", FormatUtils.dateTime(record.createdAt), FormatUtils.durationShort(record.durationMs), WordJoiner.nonBlankChars(maskedText)))
                        appendLine()
                        append(maskedText)
                    }
                } else maskedText
            }
            ExportKind.MARKDOWN -> buildString {
                appendLine("# ${if (maskPrivacy) PrivacyMasker.mask(record.title).first else record.title}")
                appendLine()
                appendLine(L10n.t("> 场景：{0}  ", Scenes.labelOf(record.scene)))
                appendLine(L10n.t("> 时长：{0}  ", FormatUtils.durationShort(record.durationMs)))
                appendLine(L10n.t("> 字数：{0}  ", WordJoiner.nonBlankChars(maskedText)))
                appendLine(L10n.t("> 语言：{0}  ", record.languageCode))
                appendLine()
                val starred = segs.filter { it.starred }
                if (starred.isNotEmpty()) {
                    appendLine(L10n.t("## 重点标记"))
                    appendLine()
                    starred.forEach { appendLine("- ${if (maskPrivacy) PrivacyMasker.mask(it.text).first else it.text}") }
                    appendLine()
                }
                appendLine(L10n.t("## 转写正文"))
                appendLine()
                if (segs.isNotEmpty()) {
                    segs.forEach { s ->
                        val body = if (maskPrivacy) PrivacyMasker.mask(s.text).first else s.text
                        val spk = if (s.speaker.isNotBlank()) "**${s.speaker}**：" else ""
                        appendLine("- `[${FormatUtils.durationShort(s.startMs)}]` $spk$body")
                    }
                } else {
                    append(maskedText)
                }
            }
            ExportKind.SRT -> {
                val cues = buildCues(segs, words)
                buildString {
                    cues.forEachIndexed { idx, c ->
                        appendLine((idx + 1).toString())
                        appendLine("${FormatUtils.srtTime(c.startMs)} --> ${FormatUtils.srtTime(maxOf(c.endMs, c.startMs + 200))}")
                        appendLine(if (maskPrivacy) PrivacyMasker.mask(c.text).first else c.text)
                        appendLine()
                    }
                }
            }
            ExportKind.VTT -> {
                val cues = buildCues(segs, words)
                buildString {
                    appendLine("WEBVTT")
                    appendLine()
                    cues.forEach { c ->
                        appendLine("${FormatUtils.vttTime(c.startMs)} --> ${FormatUtils.vttTime(maxOf(c.endMs, c.startMs + 200))}")
                        appendLine(if (maskPrivacy) PrivacyMasker.mask(c.text).first else c.text)
                        appendLine()
                    }
                }
            }
            ExportKind.JSON -> {
                val o = JSONObject()
                    .put("schemaVersion", 1)
                    .put("app", "SuiShengJi")
                    .put("appVersion", "1.0.0")
                    .put("engine", "TinyASR")
                    .put("engineAbi", 10)
                    .put("modelCommit", BuildConfig.MODEL_COMMIT)
                    .put("id", record.id)
                    .put("title", record.title)
                    .put("scene", record.scene)
                    .put("languageCode", record.languageCode)
                    .put("durationMs", record.durationMs)
                    .put("charCount", WordJoiner.nonBlankChars(maskedText))
                    .put("createdAt", record.createdAt)
                    .put("activeVersion", record.activeVersion)
                    .put("refineStatus", record.refineStatus)
                    .put("rtfSpeed", record.rtfSpeed)
                    .put("context", io.github.yutils.suishengji.core.asr.ContextBias.fromJson(record.contextJson).toJson())
                    .put("text", maskedText)
                val sa = JSONArray()
                segs.forEach { s ->
                    sa.put(JSONObject().apply {
                        put("startMs", s.startMs)
                        put("endMs", s.endMs)
                        put("speaker", s.speaker)
                        put("starred", s.starred)
                        put("text", if (maskPrivacy) PrivacyMasker.mask(s.text).first else s.text)
                    })
                }
                o.put("segments", sa)
                val wa = JSONArray()
                words.forEach { w ->
                    wa.put(JSONObject().apply {
                        put("text", w.text)
                        put("start", w.start.toDouble())
                        put("end", w.end.toDouble())
                        put("join", w.join)
                    })
                }
                o.put("words", wa)
                o.toString(2)
            }
            ExportKind.CSV -> buildString {
                append('﻿')
                appendLine(L10n.t("序号,开始时间,结束时间,说话人,字数,文本,是否星标"))
                segs.forEachIndexed { idx, s ->
                    val body = if (maskPrivacy) PrivacyMasker.mask(s.text).first else s.text
                    appendLine(
                        listOf(
                            (idx + 1).toString(),
                            FormatUtils.durationShort(s.startMs),
                            FormatUtils.durationShort(s.endMs),
                            s.speaker,
                            s.text.count { !it.isWhitespace() }.toString(),
                            body,
                            if (s.starred) L10n.t("是") else L10n.t("否")
                        ).joinToString(",") { csvEscape(it) }
                    )
                }
            }
        }
    }

    private fun csvEscape(v: String): String = "\"" + v.replace("\"", "\"\"").replace("\r", " ") + "\""

    fun writeTextToUri(context: Context, uri: Uri, content: String, bomForCsv: Boolean = false) {
        val out = openStream(context, uri) ?: throw java.io.IOException(L10n.t("无法写入目标位置"))
        out.use { os ->
            val writer = java.io.OutputStreamWriter(os, Charsets.UTF_8)
            // CSV BOM already included in content; for others never add BOM
            writer.write(content)
            writer.flush()
        }
    }

    fun writeBytesToUri(context: Context, uri: Uri, bytes: ByteArray) {
        val out = openStream(context, uri) ?: throw java.io.IOException(L10n.t("无法写入目标位置"))
        out.use { it.write(bytes); it.flush() }
    }

    private fun openStream(context: Context, uri: Uri, mode: String = "wt"): OutputStream? {
        return runCatching { context.contentResolver.openOutputStream(uri, mode) }.getOrNull()
            ?: context.contentResolver.openOutputStream(uri)
    }

    fun safeFileName(title: String): String {
        val cleaned = title.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), "_").trim().take(48)
        return cleaned.ifBlank { L10n.t("随声记转写") }
    }

    fun exportZipBytes(records: List<TranscriptRecord>, kind: ExportKind, maskPrivacy: Boolean = false): ByteArray {
        val bos = java.io.ByteArrayOutputStream()
        ZipOutputStream(bos.buffered()).use { zip ->
            val usedNames = HashSet<String>()
            records.forEachIndexed { idx, rec ->
                var base = safeFileName(rec.title)
                var candidate = "$base.${kind.ext}"
                var suffix = 2
                while (usedNames.contains(candidate)) {
                    candidate = "${base}_$suffix.${kind.ext}"
                    suffix++
                }
                usedNames.add(candidate)
                zip.putNextEntry(ZipEntry(candidate))
                zip.write(render(rec, kind, includeMeta = kind == ExportKind.TXT, maskPrivacy = maskPrivacy).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    fun shareText(context: Context, text: String, subject: String = L10n.t("随声记转写")) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, L10n.t("分享文稿")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(chooser)
    }

    fun fileForShareCache(context: Context, name: String, content: String): File {
        val dir = File(context.cacheDir, "share_exports").apply { mkdirs() }
        cleanupOldFiles(dir)
        val f = File(dir, "${System.currentTimeMillis()}_$name")
        f.writeText(content, Charsets.UTF_8)
        return f
    }

    fun shareFile(context: Context, file: File, mime: String, title: String = L10n.t("分享文件")) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("attachment", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    private fun cleanupOldFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - 24L * 3600 * 1000
        dir.listFiles()?.forEach { f -> if (f.lastModified() < cutoff) f.delete() }
    }
}
