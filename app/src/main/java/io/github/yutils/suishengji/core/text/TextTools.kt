package io.github.yutils.suishengji.core.text

import android.content.Context
import io.github.yutils.suishengji.core.asr.Segment
import io.github.yutils.suishengji.core.data.TranscriptRecord
import java.util.Locale
import io.github.yutils.suishengji.core.i18n.L10n

class ChineseScriptConverter(private val context: Context) {
    @Volatile private var s2t: Map<Char, Char>? = null
    @Volatile private var t2s: Map<Char, Char>? = null

    private fun ensureLoaded() {
        if (s2t != null && t2s != null) return
        synchronized(this) {
            if (s2t != null && t2s != null) return
            val st = HashMap<Char, Char>(4500)
            val ts = HashMap<Char, Char>(4500)
            runCatching {
                context.assets.open("opencc_chars.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        val p = line.split('\t')
                        if (p.size == 3 && p[1].length == 1 && p[2].length == 1) {
                            if (p[0] == "S") st[p[1][0]] = p[2][0] else ts[p[1][0]] = p[2][0]
                        }
                    }
                }
            }
            s2t = st
            t2s = ts
        }
    }

    fun toTraditional(text: String): String {
        ensureLoaded()
        val map = s2t ?: return text
        return buildString(text.length) { text.forEach { append(map[it] ?: it) } }
    }

    fun toSimplified(text: String): String {
        ensureLoaded()
        val map = t2s ?: return text
        return buildString(text.length) { text.forEach { append(map[it] ?: it) } }
    }
}

object TextToolbox {
    fun removeFillers(text: String, fillers: Set<String>): Pair<String, Int> {
        if (fillers.isEmpty() || text.isBlank()) return text to 0
        // Conservative: only remove standalone short fillers at start / after punctuation or whitespace.
        val escaped = fillers.filter { it.isNotBlank() }.sortedByDescending { it.length }
            .joinToString("|") { Regex.escape(it) }
        if (escaped.isEmpty()) return text to 0
        val pattern = Regex("(^|[\\n，。！？!?、；;])\\s*(?:$escaped)(?:[，,、\\s]+)")
        var current = text
        var totalRemoved = 0
        repeat(4) {
            val next = pattern.replace(current) { m ->
                totalRemoved++
                m.groupValues[1]
            }
            if (next == current) return@repeat
            current = next
        }
        return normalizePunctuation(current) to totalRemoved
    }

    fun normalizePunctuation(text: String): String {
        var s = text
        s = s.replace(Regex("([，。！？、])\\1+"), "$1")
        s = s.replace(Regex(",{2,}"), "，")
        s = s.replace(Regex("！{2,}"), "！")
        s = s.replace(Regex("？{2,}"), "？")
        s = s.replace(Regex("[ \\t]+(?=[，。！？、；：）】》])"), "")
        s = s.replace(Regex("(?<=[（【《])[ \\t]+"), "")
        s = s.replace(Regex("\\n{3,}"), "\n\n")
        return s.trim()
    }

    fun addCjkLatinSpacing(text: String): String {
        var s = text.replace(Regex("(?<=[\\u4e00-\\u9fff])(?=[A-Za-z0-9])"), " ")
        s = s.replace(Regex("(?<=[A-Za-z0-9])(?=[\\u4e00-\\u9fff])"), " ")
        return s
    }

    fun percentNumbersToDigits(text: String): String {
        return text.replace(Regex("百分之([零一二三四五六七八九十百点]+|\\d+(?:\\.\\d+)?)")) { m ->
            val raw = m.groupValues[1]
            val num = if (raw.all { it.isDigit() || it == '.' }) raw else chineseNumToIntString(raw)
            "${num}%"
        }
    }

    private fun chineseNumToIntString(s: String): String {
        if (s == "十") return "10"
        val map = mapOf('零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9)
        if (s.contains('点')) {
            val parts = s.split('点')
            val intPart = chineseInt(parts[0], map)
            val frac = parts.getOrElse(1) { "" }.map { map[it]?.toString() ?: "" }.joinToString("")
            return "$intPart.$frac"
        }
        return chineseInt(s, map).toString()
    }

    private fun chineseInt(s: String, map: Map<Char, Int>): Int {
        if (s.isEmpty()) return 0
        var total = 0
        var section = 0
        var number = 0
        for (ch in s) {
            when (ch) {
                in map -> number = map[ch] ?: 0
                '十' -> { section += (if (number == 0) 1 else number) * 10; number = 0 }
                '百' -> { section += (if (number == 0) 1 else number) * 100; number = 0 }
            }
        }
        total += section + number
        return total
    }
}

object PrivacyMasker {
    /** Masks phone numbers, ID numbers, emails and long bank card numbers. Returns masked text + count. */
    fun mask(text: String): Pair<String, Int> {
        var count = 0
        var s = text
        val idRegex = Regex("(?<!\\d)(\\d{3})\\d{11}(\\d{3}[\\dXx])(?!\\d)")
        s = idRegex.replace(s) {
            count++
            "${it.groupValues[1]}***********${it.groupValues[2]}"
        }
        val phoneRegex = Regex("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)")
        s = phoneRegex.replace(s) {
            count++
            "${it.groupValues[1]}****${it.groupValues[2]}"
        }
        val emailRegex = Regex("([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@([A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+)")
        s = emailRegex.replace(s) {
            count++
            "${it.groupValues[1]}***@${it.groupValues[2]}"
        }
        val bankRegex = Regex("(?<!\\d)(\\d{12,19})(?!\\d)")
        s = bankRegex.replace(s) { m ->
            val full = m.groupValues[1]
            if (full.startsWith("202") && full.length <= 14) m.value else {
                count++
                "**** **** ${full.takeLast(4)}"
            }
        }
        return s to count
    }
}

data class DiffPart(val text: String, val type: Int) // 0=same, 1=inserted, 2=deleted
data class DiffSummary(val hunks: Int, val insertedChars: Int, val deletedChars: Int, val parts: List<DiffPart>)

object DiffEngine {
    fun compare(oldText: String, newText: String): DiffSummary {
        if (oldText == newText) return DiffSummary(0, 0, 0, listOf(DiffPart(newText, 0)))
        var start = 0
        val minLen = minOf(oldText.length, newText.length)
        while (start < minLen && oldText[start] == newText[start]) start++
        var endOld = oldText.length
        var endNew = newText.length
        while (endOld > start && endNew > start && oldText[endOld - 1] == newText[endNew - 1]) {
            endOld--; endNew--
        }
        val prefix = oldText.substring(0, start)
        val suffix = oldText.substring(endOld)
        val a = oldText.substring(start, endOld)
        val b = newText.substring(start, endNew)

        val rawParts = ArrayList<DiffPart>()
        if (prefix.isNotEmpty()) rawParts.add(DiffPart(prefix, 0))

        if (a.isNotEmpty() && b.isNotEmpty() && a.length.toLong() * b.length.toLong() <= 3_500_000L) {
            lcsDiff(a, b, rawParts)
        } else {
            if (a.isNotEmpty()) rawParts.add(DiffPart(a, 2))
            if (b.isNotEmpty()) rawParts.add(DiffPart(b, 1))
        }

        if (suffix.isNotEmpty()) rawParts.add(DiffPart(suffix, 0))

        // Merge adjacent parts of same type
        val merged = ArrayList<DiffPart>()
        for (p in rawParts) {
            if (p.text.isEmpty()) continue
            val last = merged.lastOrNull()
            if (last != null && last.type == p.type) {
                merged[merged.size - 1] = DiffPart(last.text + p.text, p.type)
            } else {
                merged.add(p)
            }
        }
        var hunks = 0
        var ins = 0
        var del = 0
        var lastChanged = false
        for (p in merged) {
            if (p.type != 0) {
                ins += if (p.type == 1) p.text.length else 0
                del += if (p.type == 2) p.text.length else 0
                if (!lastChanged) hunks++
                lastChanged = true
            } else {
                lastChanged = false
            }
        }
        return DiffSummary(hunks, ins, del, merged.take(2000))
    }

    private fun lcsDiff(a: String, b: String, out: MutableList<DiffPart>) {
        val n = a.length
        val m = b.length
        val width = m + 1
        val dp = IntArray((n + 1) * width)
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i * width + j] = if (a[i] == b[j]) {
                    dp[(i + 1) * width + (j + 1)] + 1
                } else {
                    maxOf(dp[(i + 1) * width + j], dp[i * width + (j + 1)])
                }
            }
        }
        var i = 0
        var j = 0
        val raw = ArrayList<DiffPart>()
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> { raw.add(DiffPart(a[i].toString(), 0)); i++; j++ }
                dp[(i + 1) * width + j] >= dp[i * width + (j + 1)] -> { raw.add(DiffPart(a[i].toString(), 2)); i++ }
                else -> { raw.add(DiffPart(b[j].toString(), 1)); j++ }
            }
        }
        while (i < n) { raw.add(DiffPart(a[i].toString(), 2)); i++ }
        while (j < m) { raw.add(DiffPart(b[j].toString(), 1)); j++ }
        for (p in raw) {
            val last = out.lastOrNull()
            if (last != null && last.type == p.type && last.type != 0) {
                out[out.size - 1] = DiffPart(last.text + p.text, p.type)
            } else if (last != null && last.type == p.type && last.type == 0) {
                out[out.size - 1] = DiffPart(last.text + p.text, 0)
            } else out.add(p)
        }
    }
}

data class CandidateSentence(val segmentId: String, val text: String, val startMs: Long, val score: Int)
data class LocalInsights(
    val durationMs: Long,
    val charCount: Int,
    val enWordCount: Int,
    val avgCharsPerMin: Int,
    val rateBuckets: List<Pair<String, Int>>,
    val topKeywords: List<Pair<String, Int>>,
    val keyPoints: List<CandidateSentence>,
    val actionCandidates: List<CandidateSentence>,
    val dateMentions: List<String>
)

object InsightsAnalyzer {
    private val CN_STOP = setOf(
        "这个", "那个", "我们", "你们", "他们", "大家", "就是", "然后", "因为", "所以", "如果", "可以",
        "一个", "一些", "什么", "没有", "不是", "还是", "进行", "相关", "现在", "今天", "时候", "觉得",
        "知道", "可能", "应该", "这样", "那样", "还有", "已经", "自己", "以及", "或者", "但是", "而且",
        "一下", "怎么", "为什么", "的话", "来说", "方面", "问题", "东西", "事情", "目前", "其实", "感觉",
        "这边", "那边", "这种", "一种", "第一", "第二", "第三", "说", "对", "好", "很"
    )
    private val BAD_CHARS = setOf('的', '了', '着', '过', '吗', '呢', '吧', '啊', '嘛', '呀', '哈', '们', '也', '都')
    private val EN_STOP = setOf("the", "and", "for", "that", "this", "with", "from", "have", "are", "was", "you", "our", "not", "but", "all", "can", "will", "just", "is", "in", "to", "of", "it", "on")

    fun analyze(record: TranscriptRecord, segments: List<Segment>, extraKeywords: List<String> = emptyList()): LocalInsights {
        val text = record.displayText
        val durationMs = record.durationMs.coerceAtLeast(1000L)
        val charCount = text.count { !it.isWhitespace() }
        val minutes = (durationMs / 60000.0).coerceAtLeast(0.05)
        val avgCpm = (charCount / minutes).toInt()

        // 1. Speech rate buckets (~24 buckets)
        val bucketCount = 24
        val bucketMs = (durationMs / bucketCount).coerceAtLeast(5000L)
        val actualBuckets = ((durationMs + bucketMs - 1) / bucketMs).toInt().coerceIn(1, 48)
        val counts = IntArray(actualBuckets)
        for (seg in segments) {
            val len = seg.text.count { !it.isWhitespace() }
            val b = (seg.startMs / bucketMs).toInt().coerceIn(0, actualBuckets - 1)
            counts[b] += len
        }
        val rateBuckets = counts.mapIndexed { i, c ->
            val startSec = (i * bucketMs) / 1000
            val minutesBucket = (bucketMs / 60000.0).coerceAtLeast(0.01)
            "${startSec / 60}:${(startSec % 60).toString().padStart(2, '0')}" to (c / minutesBucket).toInt()
        }

        // 2. Keywords n-gram
        val freq = HashMap<String, Int>()
        val lexBoost = extraKeywords.map { it.lowercase(Locale.ROOT) }.filter { it.length >= 2 }.toSet()
        val hanRuns = Regex("[\\u4e00-\\u9fff]{2,}").findAll(text).map { it.value }.toList()
        for (run in hanRuns) {
            val L = run.length
            for (n in 2..4) {
                if (L < n) continue
                for (i in 0..(L - n)) {
                    val gram = run.substring(i, i + n)
                    if (CN_STOP.contains(gram)) continue
                    if (BAD_CHARS.contains(gram.first()) || BAD_CHARS.contains(gram.last())) continue
                    freq[gram] = (freq[gram] ?: 0) + 1
                }
            }
        }
        val enFreq = HashMap<String, Int>()
        for (m in Regex("[A-Za-z][A-Za-z0-9_-]{1,}").findAll(text)) {
            val w = m.value.lowercase(Locale.ROOT)
            if (!EN_STOP.contains(w) && w.length >= 2) {
                val display = if (w.length <= 4) w.uppercase(Locale.ROOT) else m.value
                enFreq[display] = (enFreq[display] ?: 0) + 1
            }
        }
        data class Kw(val word: String, val count: Int, val score: Double)
        val all = ArrayList<Kw>()
        for ((k, c) in freq) {
            if (c < 2 && !lexBoost.contains(k)) continue
            val lenBonus = when (k.length) { 4 -> 1.45; 3 -> 1.3; else -> 1.0 }
            val bonus = if (lexBoost.contains(k)) 4.0 else 0.0
            all.add(Kw(k, c, c * lenBonus + bonus))
        }
        for ((k, c) in enFreq) {
            if (c < 2 && !lexBoost.contains(k.lowercase(Locale.ROOT))) continue
            all.add(Kw(k, c, c * 1.2 + (if (lexBoost.contains(k.lowercase(Locale.ROOT))) 4.0 else 0.0)))
        }
        all.sortByDescending { it.score }
        val chosen = ArrayList<Kw>()
        for (kw in all) {
            val redundant = chosen.any { other ->
                (other.word.contains(kw.word) || kw.word.contains(other.word)) &&
                    (other.count >= kw.count * 0.5)
            }
            if (!redundant) chosen.add(kw)
            if (chosen.size >= 8) break
        }
        val keywords = chosen.map { it.word to it.count }

        // 3. Key points & action candidates
        val pointSignals = listOf("结论", "决定", "确认", "目标", "核心", "关键是", "方案是", "原因", "重点", "原则", "坚持", "意味着", "本质")
        val actionSignals = listOf("需要", "负责", "跟进", "落实", "完成", "截止", "下周", "月底", "之前", "提交", "待办", "TODO", "对接", "确认一下", "安排")
        val digits = Regex("\\d+")
        val dates = Regex("(?:下周[一二三四五六日天]?|本周[一二三四五六日天]?|月底|月初|年底|周[一二三四五六日天]|\\d{1,2}月\\d{1,2}[日号]?|\\d{1,2}月(?:底|初)?|\\d{1,2}点(?:半)?|\\d{1,2}:\\d{2}|20\\d{2}年)")

        val scoredPoints = ArrayList<CandidateSentence>()
        val actions = ArrayList<CandidateSentence>()
        val dateMentions = LinkedHashSet<String>()
        for (seg in segments) {
            if (seg.text.length < 6) continue
            var score = 0
            if (digits.containsMatchIn(seg.text)) score += 2
            for (s in pointSignals) if (seg.text.contains(s)) score += 2
            for (kw in keywords.take(4)) if (seg.text.contains(kw.first)) score += 1
            if (seg.text.length in 12..80) score += 1
            if (seg.startMs < durationMs * 0.15 || seg.startMs > durationMs * 0.8) score += 1
            if (seg.starred) score += 5
            if (score >= 4) scoredPoints.add(CandidateSentence(seg.id, seg.text, seg.startMs, score))

            if (actionSignals.any { seg.text.contains(it) } && seg.text.length >= 8) {
                actions.add(CandidateSentence(seg.id, seg.text, seg.startMs, score))
            }
            for (dm in dates.findAll(seg.text)) {
                val v = dm.value
                if (v.length <= 8) dateMentions.add(v)
            }
        }
        val keyPoints = scoredPoints.sortedByDescending { it.score }.distinctBy { it.text }.take(5)
            .sortedBy { it.startMs }
        val actionList = actions.distinctBy { it.text }.take(10)

        return LocalInsights(
            durationMs = durationMs,
            charCount = charCount,
            enWordCount = record.wordCountEn,
            avgCharsPerMin = avgCpm,
            rateBuckets = rateBuckets,
            topKeywords = keywords,
            keyPoints = keyPoints,
            actionCandidates = actionList,
            dateMentions = dateMentions.take(12)
        )
    }
}
