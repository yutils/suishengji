package io.github.yutils.suishengji

import io.github.yutils.suishengji.core.asr.Segment
import io.github.yutils.suishengji.core.asr.SegmentBuilder
import io.github.yutils.suishengji.core.asr.SegmentText
import io.github.yutils.suishengji.core.asr.WordItem
import io.github.yutils.suishengji.core.asr.WordJoiner
import io.github.yutils.suishengji.core.audio.StreamingResampler
import io.github.yutils.suishengji.core.text.DiffEngine
import io.github.yutils.suishengji.core.text.InsightsAnalyzer
import io.github.yutils.suishengji.core.text.PrivacyMasker
import io.github.yutils.suishengji.core.text.TextToolbox
import io.github.yutils.suishengji.core.data.TranscriptRecord
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sin

class CoreLogicUnitTest {

    @Test
    fun wordJoiner_chineseNoSpaceAndEnglishSpaced() {
        val words = listOf(
            WordItem("今天", 0f, 0.5f, true),
            WordItem("讨论", 0.5f, 1f, true),
            WordItem("TinyASR", 1f, 1.4f, false),
            WordItem("模型", 1.4f, 1.8f, true),
            WordItem("。", 1.8f, 1.9f, false)
        )
        val s = WordJoiner.joinWords(words)
        assertEquals("今天讨论 TinyASR模型。", s)
        assertEquals(5, WordJoiner.nonBlankChars("a b 中文字"))
    }

    @Test
    fun wordJoiner_newlineAndPunctuation() {
        val words = listOf(
            WordItem("第一句。", 0f, 1f, true),
            WordItem("\n\n", 1f, 1f, true),
            WordItem("第二句", 1f, 2f, true),
            WordItem("！", 2f, 2.1f, false)
        )
        assertEquals("第一句。\n\n第二句！", WordJoiner.joinWords(words))
    }

    @Test
    fun segmentBuilder_splitsSentencesAndParagraphs() {
        val words = listOf(
            WordItem("这是", 0f, 0.3f, true), WordItem("第一句。", 0.3f, 0.8f, true),
            WordItem("第二句", 1.2f, 1.6f, true), WordItem("！", 1.6f, 1.7f, false),
            WordItem("\n\n", 1.7f, 1.7f, true),
            WordItem("新段落开始", 2f, 2.5f, true), WordItem("。", 2.5f, 2.6f, false)
        )
        val segs = SegmentBuilder.fromWords(words)
        assertEquals(3, segs.size)
        assertTrue(segs[0].newParagraph)
        assertFalse(segs[1].newParagraph)
        assertTrue(segs[2].newParagraph)
        val rendered = SegmentText.render(segs)
        assertTrue(rendered.contains("\n\n"))
    }

    @Test
    fun privacyMasker_masksSensitiveNumbers() {
        val src = "联系电话13812345678，身份证110101199003071234，邮箱zhangsan@example.com，卡号6222020200112233445"
        val (masked, count) = PrivacyMasker.mask(src)
        assertTrue(count >= 4)
        assertFalse(masked.contains("13812345678"))
        assertFalse(masked.contains("110101199003071234"))
        assertFalse(masked.contains("zhangsan@"))
        assertFalse(masked.contains("6222020200112233445"))
        assertTrue(masked.contains("138****5678"))
        assertTrue(masked.contains("***@example.com"))
    }

    @Test
    fun textToolbox_conservativeFillersAndSpacing() {
        val (cleaned, n) = TextToolbox.removeFillers("嗯，我们今天开会。那个方案很好，啊，就这样。", setOf("嗯", "啊", "那个"))
        assertTrue(n >= 2)
        assertFalse(cleaned.contains("嗯"))
        assertFalse(cleaned.contains("啊，"))
        // Conservative inline matching without pause punctuation is not aggressively removed
        val inline = TextToolbox.removeFillers("那个方案很好", setOf("那个")).first
        assertTrue(inline.contains("那个"))

        assertEquals("今年增长 30%属于 OKR 目标", TextToolbox.addCjkLatinSpacing("今年增长30%属于OKR目标"))
        assertEquals("本月增长30%和12.5%", TextToolbox.percentNumbersToDigits("本月增长百分之三十和百分之十二点五"))
    }

    @Test
    fun diffEngine_invariant_reconstruction() {
        val oldText = "今天我们讨论随声记离线转录产品的第一版方案。预计能达到三十倍以上。"
        val newText = "今天我们讨论随声记离线转录产品的第一版方案！预计能达到30倍以上，并且完全免费。"
        val diff = DiffEngine.compare(oldText, newText)
        val reconstructedOld = buildString {
            diff.parts.filter { it.type == 0 || it.type == 2 }.forEach { append(it.text) }
        }
        val reconstructedNew = buildString {
            diff.parts.filter { it.type == 0 || it.type == 1 }.forEach { append(it.text) }
        }
        assertEquals(oldText, reconstructedOld)
        assertEquals(newText, reconstructedNew)
        assertTrue(diff.hunks >= 2)
    }

    @Test
    fun streamingResampler_44kTo16k_preservesLengthAndSignal() {
        val srcRate = 44100
        val durSec = 2
        val samples = FloatArray(srcRate * durSec) { i -> (0.5 * sin(2 * Math.PI * 220.0 * i / srcRate)).toFloat() }
        val r = StreamingResampler(srcRate, 16000, emitChunkSamples = 8000)
        val allOut = ArrayList<Float>()
        for (off in samples.indices step 1234) { // odd block sizes to stress carry continuity
            val end = minOf(samples.size, off + 1234)
            for (piece in r.feed(samples.copyOfRange(off, end))) {
                piece.forEach { allOut.add(it) }
            }
        }
        for (piece in r.finish()) piece.forEach { allOut.add(it) }
        assertTrue(kotlin.math.abs(srcRate * durSec * 16000L / srcRate - allOut.size.toLong()) <= 3L)
        // Energy consistency roughly preserved (no catastrophic attenuation)
        val rms = kotlin.math.sqrt(allOut.sumOf { (it * it).toDouble() } / allOut.size)
        assertTrue("rms=$rms", rms > 0.2 && rms < 0.45)
    }

    @Test
    fun insightsAnalyzer_extractsActionCandidates() {
        val text = "核心结论是我们要免费。产品组需要在下周三之前提交备案号。技术团队负责优化性能。今天天气不错适合散步放松心情。"
        val segs = SegmentBuilder.textToSegments(text, 20000L)
        val rec = TranscriptRecord(id = "1", title = "测试", firstPassText = text, activeVersion = "first", durationMs = 20000L, charCount = text.length)
        val ins = InsightsAnalyzer.analyze(rec, segs)
        assertTrue(ins.actionCandidates.isNotEmpty())
        assertTrue(ins.actionCandidates.any { it.text.contains("提交备案号") })
        assertTrue(ins.dateMentions.isNotEmpty())
    }

    @Test
    fun record_activeVersionSelection() {
        val r = TranscriptRecord(id = "x", title = "t", firstPassText = "初稿内容", refinedText = "精修内容", editedText = "手动内容", activeVersion = "edited")
        assertEquals("手动内容", r.displayText)
        assertEquals("精修内容", r.copy(activeVersion = "refined").displayText)
        assertEquals("初稿内容", r.copy(activeVersion = "first").displayText)
    }

    @Test
    fun englishSegmentRenderAddsSpaceAfterPeriodAndComma() {
        val segs = listOf(
            Segment(startMs = 0L, endMs = 1000L, text = "Suishinji.", newParagraph = true),
            Segment(startMs = 1000L, endMs = 2500L, text = "Everything is offline.", newParagraph = false),
            Segment(startMs = 2500L, endMs = 3000L, text = ", completely private.", newParagraph = false)
        )
        assertEquals("Suishinji. Everything is offline., completely private.", SegmentText.render(segs))
        val zh = listOf(
            Segment(startMs = 0L, endMs = 500L, text = "今天开会", newParagraph = true),
            Segment(startMs = 500L, endMs = 1000L, text = "三个重点", newParagraph = false)
        )
        assertEquals("今天开会三个重点", SegmentText.render(zh))
    }

    @Test
    fun versionCodeMappingMatchesUserRule() {
        val vr = io.github.yutils.suishengji.core.update.VersionRules
        assertEquals("0.0.1", vr.versionNameFromCode(1))
        assertEquals("0.1.2", vr.versionNameFromCode(12))
        assertEquals("2.0.6", vr.versionNameFromCode(206))
        assertEquals("12.3.4", vr.versionNameFromCode(1234))
        assertTrue(vr.isNewer("0.0.2", "0.0.1"))
        assertTrue(vr.isNewer("v0.0.3", "0.0.2"))
        assertTrue(vr.isNewer("12.3.5", "12.3.4"))
        assertTrue(!vr.isNewer("0.0.1", "0.0.1"))
        assertTrue(!vr.isNewer("v0.0.1", "0.0.2"))
        assertTrue(!vr.isNewer("invalid-tag", "0.0.1"))
    }

    @Test
    fun liveShortRecordingDiscardBoundary() {
        val rules = io.github.yutils.suishengji.engine.LiveRecordingRules
        assertTrue(rules.shouldDiscard(0L))
        assertTrue(rules.shouldDiscard(1200L))
        assertTrue(rules.shouldDiscard(1999L))
        // 用户规则为「小于等于 2 秒不保存」，因此正好 2000ms 也应丢弃
        assertTrue(rules.shouldDiscard(2000L))
        org.junit.Assert.assertFalse(rules.shouldDiscard(2001L))
        org.junit.Assert.assertFalse(rules.shouldDiscard(5000L))
    }

    @Test
    fun githubWebExpandedAssetsParserExtractsApkSizeAndSha() {
        val sha = "4b78793d648c21515707f050bec9ed213303cb7e4ec53927c02ff96cb697c590"
        val html = """
            <div>
              <a href="/yutils/suishengji/releases/download/0.0.2/SuiShengJi_v0.0.1_202612311738_release.apk" rel="nofollow" class="wb-break-all">
                <span class="text-bold">SuiShengJi_v0.0.1_202612311738_release.apk</span>
              </a>
              <span class="Truncate-text">sha256:$sha</span>
              <span style="white-space: nowrap;" class="color-fg-muted text-right">83.5 MB</span>
            </div>
            <div>
              <a href="/yutils/suishengji/archive/refs/tags/0.0.2.zip" rel="nofollow">Source code (zip)</a>
              <span style="white-space: nowrap;">50 MB</span>
            </div>
            <div>
              <a href="/yutils/suishengji/archive/refs/tags/0.0.2.tar.gz" rel="nofollow">Source code (tar.gz)</a>
              <span style="white-space: nowrap;">40 MB</span>
            </div>
        """.trimIndent()
        val parser = io.github.yutils.suishengji.core.update.ReleaseWebParser
        val apks = parser.parseExpandedAssets(html, "https://github.com")
        assertEquals(1, apks.size)
        val apk = apks.first()
        assertEquals("SuiShengJi_v0.0.1_202612311738_release.apk", apk.name)
        assertEquals("https://github.com/yutils/suishengji/releases/download/0.0.2/SuiShengJi_v0.0.1_202612311738_release.apk", apk.downloadUrl)
        assertEquals((83.5 * 1024.0 * 1024.0).toLong(), apk.sizeBytes)
        assertEquals(sha, apk.sha256)
    }

    @Test
    fun githubWebAtomParserMatchesTagAndStripsHtml() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/123/0.0.2</id>
                <link rel="alternate" type="text/html" href="https://github.com/yutils/suishengji/releases/tag/0.0.2"/>
                <title>版本0.0.2</title>
                <content type="html">&lt;p&gt;&lt;strong&gt;修复&lt;/strong&gt;中文识别 &amp;amp; 界面问题&lt;/p&gt;&lt;p&gt;第二行说明&lt;/p&gt;</content>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/123/0.0.1</id>
                <link rel="alternate" type="text/html" href="https://github.com/yutils/suishengji/releases/tag/0.0.1"/>
                <title>v0.0.1</title>
                <content type="html">OLD_VERSION_TEXT</content>
              </entry>
            </feed>
        """.trimIndent()
        val parser = io.github.yutils.suishengji.core.update.ReleaseWebParser
        val notes2 = parser.parseAtomNotes(xml, "0.0.2")
        assertTrue(notes2.contains("修复中文识别 & 界面问题"))
        assertTrue(notes2.contains("第二行说明"))
        assertFalse(notes2.contains("<"))
        assertFalse(notes2.contains("OLD_VERSION_TEXT"))
        assertEquals("", parser.parseAtomNotes(xml, "9.9.9"))
    }

    @Test
    fun downloadCompletionUsesExactHttpHeadersNotRoundedHtmlSize() {
        val r = io.github.yutils.suishengji.core.update.DownloadStreamRules
        val realFileBytes = 87_517_971L
        // HTML displays rounded "83.5 MB" which becomes 87,556,096 when multiplied by 1024^2 (the exact cause of the 99% stall)
        val roundedHtmlHint = 83.5 * 1024.0 * 1024.0
        assertEquals(87_556_096L, roundedHtmlHint.toLong())

        // 1) Full download 200 OK: total must be exact Content-Length, not hint
        val total200 = r.resolveTotalBytes(-1L, realFileBytes, 0L, false, roundedHtmlHint.toLong())
        assertEquals(realFileBytes, total200)
        assertTrue(r.isSessionComplete(realFileBytes, realFileBytes))
        // Even though dest.length() < roundedHtmlHint, session must be considered complete:
        assertTrue(r.isSessionComplete(realFileBytes, total200))

        // 2) Resume 206 Partial Content: Content-Range exact total + Content-Length of remaining part
        val resumed = 50_000_000L
        assertEquals(realFileBytes, r.parseContentRangeTotal("bytes 50000000-87517970/87517971"))
        val total206 = r.resolveTotalBytes(
            r.parseContentRangeTotal("bytes 50000000-87517970/87517971"),
            realFileBytes - resumed, resumed, true, roundedHtmlHint.toLong()
        )
        assertEquals(realFileBytes, total206)
        assertTrue(r.isSessionComplete(realFileBytes - resumed, realFileBytes - resumed))

        // 3) HTTP 416 when local .part is already the exact server size -> complete locally, verify via SHA-256
        val total416 = r.parseContentRangeTotal("bytes */87517971")
        assertEquals(realFileBytes, total416)
        assertTrue(r.is416LocalComplete(realFileBytes, total416))
        assertFalse(r.is416LocalComplete(realFileBytes - 100, total416))

        // 4) Genuine interrupted stream (fewer bytes read than Content-Length) must still be detected
        assertFalse(r.isSessionComplete(realFileBytes - 4096, realFileBytes))
        assertTrue(r.isSessionComplete(12345L, -1L)) // chunked EOF
    }
}
