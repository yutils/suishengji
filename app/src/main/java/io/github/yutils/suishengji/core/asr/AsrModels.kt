package io.github.yutils.suishengji.core.asr

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToInt

data class WordItem(
    val text: String,
    val start: Float,
    val end: Float,
    val join: Boolean = false
)

data class Segment(
    val id: String = UUID.randomUUID().toString(),
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val speaker: String = "",
    val starred: Boolean = false,
    val edited: Boolean = false,
    val newParagraph: Boolean = false
)

data class ContextBias(
    val title: String = "",
    val description: String = "",
    val caption: String = "",
    val score: Float = 1.5f
) {
    fun isEmpty(): Boolean = title.isBlank() && description.isBlank() && caption.isBlank()
    fun toJson(): JSONObject = JSONObject()
        .put("title", title)
        .put("description", description)
        .put("caption", caption)
        .put("score", score.toDouble())

    companion object {
        fun fromJson(s: String?): ContextBias {
            if (s.isNullOrBlank()) return ContextBias()
            return runCatching {
                val o = JSONObject(s)
                ContextBias(
                    title = o.optString("title", ""),
                    description = o.optString("description", ""),
                    caption = o.optString("caption", ""),
                    score = o.optDouble("score", 1.5).toFloat()
                )
            }.getOrDefault(ContextBias())
        }
    }
}

object AsrJsonParser {
    fun parseWords(arr: JSONArray?): List<WordItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<WordItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val text = o.optString("text", "")
            if (text.isEmpty()) continue
            val s = o.optDouble("start", 0.0).toFloat()
            val e = o.optDouble("end", s.toDouble()).toFloat()
            val j = o.optBoolean("join", false)
            out.add(WordItem(text, s, e, j))
        }
        return out
    }

    fun parseFileWords(bytes: ByteArray?): List<WordItem> {
        if (bytes == null || bytes.isEmpty()) return emptyList()
        val s = String(bytes, Charsets.UTF_8).trim()
        if (s.isEmpty() || s == "[]") return emptyList()
        return runCatching {
            if (s.startsWith("[")) parseWords(JSONArray(s))
            else parseWords(JSONObject(s).optJSONArray("words"))
        }.getOrDefault(emptyList())
    }

    data class LiveUpdate(
        val committed: List<WordItem>,
        val open: List<WordItem>,
        val tail: List<WordItem>,
        val eouCount: Int,
        val lastEouProb: Float
    )

    fun applySessionEvents(
        currentCommitted: List<WordItem>,
        currentOpen: List<WordItem>,
        currentTail: List<WordItem>,
        currentEouCount: Int,
        currentLastEouProb: Float,
        jsonBytes: ByteArray?
    ): LiveUpdate {
        var committed = currentCommitted
        var open = currentOpen
        var tail = currentTail
        var eouCount = currentEouCount
        var lastP = currentLastEouProb
        if (jsonBytes != null && jsonBytes.isNotEmpty()) {
            runCatching {
                val arr = JSONArray(String(jsonBytes, Charsets.UTF_8))
                for (i in 0 until arr.length()) {
                    val ev = arr.optJSONObject(i) ?: continue
                    when (ev.optString("type")) {
                        "commit" -> {
                            val w = parseWords(ev.optJSONArray("words"))
                            if (w.isNotEmpty()) committed = committed + w
                            open = emptyList()
                            tail = emptyList()
                        }
                        "partial" -> {
                            open = parseWords(ev.optJSONArray("open"))
                            tail = parseWords(ev.optJSONArray("tail"))
                        }
                        "replace" -> {
                            committed = parseWords(ev.optJSONArray("words"))
                            open = emptyList()
                            tail = emptyList()
                        }
                        "eou" -> {
                            eouCount++
                            lastP = ev.optDouble("p", 0.0).toFloat()
                        }
                    }
                }
            }
        }
        return LiveUpdate(committed, open, tail, eouCount, lastP)
    }
}

object WordJoiner {
    private val NO_SPACE_BEFORE = setOf(
        '，', '。', '！', '？', '、', '；', '：', '）', '】', '》', '」', '』', '”', '’',
        ',', '.', '!', '?', ';', ':', ')', ']', '}', '%'
    )
    private val NO_SPACE_AFTER = setOf('（', '【', '《', '「', '『', '“', '‘', '(', '[', '{')

    fun joinWords(words: List<WordItem>): String {
        val sb = StringBuilder()
        for (w in words) {
            val t = w.text
            if (t.isEmpty()) continue
            if (t == "\n" || t == "\n\n") {
                while (sb.isNotEmpty() && sb.last() == ' ') sb.deleteCharAt(sb.length - 1)
                sb.append(t)
                continue
            }
            if (sb.isEmpty()) {
                sb.append(t)
                continue
            }
            val last = sb.last()
            val first = t.first()
            val needSpace = when {
                w.join -> false
                last.isWhitespace() -> false
                first.isWhitespace() -> false
                NO_SPACE_BEFORE.contains(first) -> false
                NO_SPACE_AFTER.contains(last) -> false
                else -> true
            }
            if (needSpace) sb.append(' ')
            sb.append(t)
        }
        return sb.toString()
    }

    fun nonBlankChars(text: String): Int = text.count { !it.isWhitespace() }

    fun englishWordCount(text: String): Int =
        Regex("[A-Za-z]+(?:'[A-Za-z]+)?").findAll(text).count()
}

object SegmentBuilder {
    private val SENTENCE_END = setOf('。', '！', '？', '!', '?', '；', ';')

    fun fromWords(words: List<WordItem>, maxChars: Int = 38, maxDurationSec: Float = 11f): List<Segment> {
        val segments = ArrayList<Segment>()
        var curWords = mutableListOf<WordItem>()
        var nextIsParagraph = true

        fun flush() {
            if (curWords.isEmpty()) return
            val text = WordJoiner.joinWords(curWords).trim()
            val meaningful = curWords.filter { it.text.trim().isNotEmpty() && it.text != "\n" }
            if (text.isNotEmpty() && meaningful.isNotEmpty()) {
                val sMs = (meaningful.first().start * 1000f).toLong().coerceAtLeast(0L)
                val eMs = (meaningful.last().end * 1000f).toLong().coerceAtLeast(sMs)
                segments.add(
                    Segment(
                        startMs = sMs,
                        endMs = eMs,
                        text = text,
                        newParagraph = nextIsParagraph
                    )
                )
            }
            curWords = mutableListOf()
        }

        for (w in words) {
            val t = w.text
            if (t.contains('\n')) {
                val parts = t.split("\n".toRegex())
                for ((idx, part) in parts.withIndex()) {
                    if (part.isNotEmpty()) {
                        curWords.add(w.copy(text = part))
                    }
                    val isLastPart = idx == parts.lastIndex
                    if (!isLastPart || t.endsWith("\n")) {
                        flush()
                        nextIsParagraph = (idx > 0 || t.startsWith("\n")) || t.contains("\n\n")
                    }
                }
                continue
            }
            curWords.add(w)
            val curText = WordJoiner.joinWords(curWords)
            val endsSentence = t.lastOrNull() in SENTENCE_END || curText.endsWith("…")
            val tooLong = nonBlankLen(curText) >= maxChars
            val tooMuchTime = curWords.isNotEmpty() &&
                (w.end - curWords.first().start) >= maxDurationSec && nonBlankLen(curText) >= 10
            val bigGapAfter = false
            if (endsSentence || tooLong || tooMuchTime || bigGapAfter) {
                flush()
                nextIsParagraph = false
            }
        }
        flush()
        return segments
    }

    fun textToSegments(text: String, durationMs: Long): List<Segment> {
        val parts = text.split(Regex("(?<=[。！？!?；;])\\s*|\\n+")).filter { it.isNotBlank() }
        if (parts.isEmpty()) return emptyList()
        val totalChars = parts.sumOf { it.length }.coerceAtLeast(1)
        var cursor = 0L
        return parts.mapIndexed { idx, p ->
            val share = (durationMs * (p.length.toDouble() / totalChars)).toLong().coerceAtLeast(400L)
            val s = cursor
            val e = if (idx == parts.lastIndex) durationMs.coerceAtLeast(s + 400) else (s + share).coerceAtMost(durationMs)
            cursor = e
            Segment(startMs = s, endMs = e, text = p.trim(), newParagraph = idx == 0)
        }
    }

    fun nonBlankLen(s: String): Int = s.count { !it.isWhitespace() }
}

object WordCodec {
    fun toJson(words: List<WordItem>): String {
        val arr = JSONArray()
        for (w in words) {
            val o = JSONObject()
                .put("t", w.text)
                .put("s", (w.start * 100).roundToInt() / 100.0)
                .put("e", (w.end * 100).roundToInt() / 100.0)
            if (w.join) o.put("j", true)
            arr.put(o)
        }
        return arr.toString()
    }

    fun fromJson(json: String?): List<WordItem> {
        if (json.isNullOrBlank() || json == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            val out = ArrayList<WordItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    WordItem(
                        text = o.optString("t", o.optString("text", "")),
                        start = o.optDouble("s", o.optDouble("start", 0.0)).toFloat(),
                        end = o.optDouble("e", o.optDouble("end", 0.0)).toFloat(),
                        join = o.optBoolean("j", o.optBoolean("join", false))
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }
}

object SegmentCodec {
    fun toJson(list: List<Segment>): String {
        val arr = JSONArray()
        for (s in list) {
            val o = JSONObject()
                .put("id", s.id)
                .put("s", s.startMs)
                .put("e", s.endMs)
                .put("text", s.text)
            if (s.speaker.isNotEmpty()) o.put("spk", s.speaker)
            if (s.starred) o.put("star", true)
            if (s.edited) o.put("edited", true)
            if (s.newParagraph) o.put("np", true)
            arr.put(o)
        }
        return arr.toString()
    }

    fun fromJson(json: String?): List<Segment> {
        if (json.isNullOrBlank() || json == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            val out = ArrayList<Segment>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val s = o.optLong("s", 0)
                out.add(
                    Segment(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        startMs = s,
                        endMs = o.optLong("e", s).coerceAtLeast(s),
                        text = o.optString("text", ""),
                        speaker = o.optString("spk", ""),
                        starred = o.optBoolean("star", false),
                        edited = o.optBoolean("edited", false),
                        newParagraph = o.optBoolean("np", false)
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    /** Rebuilds segments for another pass while preserving star/speaker marks at nearby startMs. */
    fun rebuildPreservingMarks(oldSegments: List<Segment>, newWords: List<WordItem>): List<Segment> {
        val fresh = SegmentBuilder.fromWords(newWords)
        if (oldSegments.isEmpty() || fresh.isEmpty()) return fresh
        return fresh.map { seg ->
            val match = oldSegments.filter { kotlin.math.abs(it.startMs - seg.startMs) <= 1200 }
                .minByOrNull { kotlin.math.abs(it.startMs - seg.startMs) }
            if (match != null) seg.copy(speaker = match.speaker, starred = match.starred) else seg
        }
    }
}

object SegmentText {
    private fun isCjkIdeograph(c: Char): Boolean =
        c.code in 0x2E80..0x9FFF || c.code in 0x3040..0x30FF || c.code in 0xAC00..0xD7AF

    private val CLOSING_PUNCT = setOf(',', '.', '!', '?', ';', ':', ')', ']', '}', '%', '，', '。', '！', '？', '；', '：', '）', '】', '》')

    fun render(segments: List<Segment>): String {
        val sb = StringBuilder()
        for (s in segments) {
            val t = s.text.trim()
            if (t.isEmpty()) continue
            if (sb.isNotEmpty()) {
                val prev = sb.last()
                val first = t.first()
                when {
                    s.newParagraph -> sb.append("\n\n")
                    first in CLOSING_PUNCT -> Unit
                    prev.code < 128 && first.code < 128 -> sb.append(' ')
                    isCjkIdeograph(prev) && isCjkIdeograph(first) -> Unit
                    prev.isLetterOrDigit() && first.isLetterOrDigit() -> sb.append(' ')
                }
            }
            sb.append(t)
        }
        return sb.toString()
    }
}
