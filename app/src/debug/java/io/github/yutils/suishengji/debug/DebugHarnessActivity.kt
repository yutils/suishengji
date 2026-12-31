package io.github.yutils.suishengji.debug

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import android.net.Uri
import io.github.yutils.suishengji.MainActivity
import io.github.yutils.suishengji.SuiShengJiApp
import io.github.yutils.suishengji.core.asr.ContextBias
import io.github.yutils.suishengji.core.asr.SegmentCodec
import io.github.yutils.suishengji.core.asr.WordCodec
import io.github.yutils.suishengji.core.asr.WordJoiner
import io.github.yutils.suishengji.core.audio.WavFile
import io.github.yutils.suishengji.core.audio.WavPcmWriter
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile

/** Debug-only end-to-end harness. Never compiled into release builds. */
class DebugHarnessActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tv = TextView(this).apply { textSize = 16f; setPadding(40, 60, 40, 40); text = "E2E harness running..." }
        setContentView(tv)
        val mode = intent.getStringExtra("mode") ?: "stream"
        Log.i("E2EHarness", "DebugHarnessActivity started mode=$mode")
        val path = intent.getStringExtra("path") ?: ""

        scope.launch {
            try {
                val msg = when (mode) {
                    "stream" -> runStreamTest(File(path))
                    "import" -> runImportTest(File(path), intent.getStringExtra("lang") ?: "zh-Hans", intent.getBooleanExtra("autoLang", true))
                    "lid" -> runLidTest(File(path))
                    "feature_graphic" -> runFeatureGraphic()
                    else -> "unknown mode"
                }
                tv.text = msg
            } catch (t: Throwable) {
                tv.text = "E2E ERROR: ${t.message}"
                Log.e("E2EHarness", "Harness error", t)
            }
        }
    }

    private suspend fun runStreamTest(src: File): String = withContext(Dispatchers.IO) {
        val app = (application as SuiShengJiApp).container.coordinator
        // Wait until model setup ready
        var waits = 0
        while (!app.modelSetup.value.ready && app.modelSetup.value.preparing && waits < 120) { delay(500); waits++ }
        check(app.modelSetup.value.ready) { "Model setup not ready: ${app.modelSetup.value.message}" }
        Log.i("E2EHarness", "Model ready, starting stream feed")

        val sessionId = java.util.UUID.randomUUID().toString()
        val wav = File(app.audioDir, "$sessionId.wav")
        val writer = WavPcmWriter(wav, 16000)
        val bias = ContextBias(
            title = "随声记 TinyASR",
            caption = "离线转写 热词偏置 二遍精修",
            description = "这是一场关于免费离线语音识别产品的讨论会议",
            score = 1.5f
        )

        val sessionRes = app.beginLiveSessionBlocking(sessionId, "meeting", "zh-Hans", bias)
        if (sessionRes.isFailure) throw IllegalStateException("beginLive failed: ${sessionRes.exceptionOrNull()}")

        var maxOpenLen = 0
        var sawPartialOpen = false
        val shorts = ShortArray(1600)
        var fedSamples = 0L
        val t0 = System.currentTimeMillis()

        withContext(kotlinx.coroutines.Dispatchers.IO) {
            // Read raw 16k mono PCM16 from WAV data offset
            val fmt = WavFile.parseFormat(src) ?: throw IllegalStateException("Invalid WAV")
            RandomAccessFile(src, "r").use { raf ->
                raf.seek(fmt.dataOffset)
                var remaining = fmt.dataSize
                val bytes = ByteArray(3200) // 100ms
                while (remaining >= 3200) {
                    val read = raf.read(bytes)
                    if (read < 3200) break
                    for (i in 0 until 1600) {
                        val v = (bytes[i * 2].toInt() and 0xFF) or ((bytes[i * 2 + 1].toInt() and 0xFF) shl 8)
                        shorts[i] = v.toShort()
                    }
                    val ok = app.offerLiveAudio(shorts, 1600)
                    if (ok) {
                        writer.write(shorts, 1600)
                        fedSamples += 1600
                    }
                    val st = app.liveState.value
                    val openChars = WordJoiner.joinWords(st.openWords).length
                    if (openChars > 0) sawPartialOpen = true
                    if (openChars > maxOpenLen) maxOpenLen = openChars
                    remaining -= read
                    delay(45) // ~2.2x realtime feed speed, simulating streaming microphone chunks
                }
            }
        }
        writer.closeAndFix()
        val feedElapsed = System.currentTimeMillis() - t0
        app.completeLiveFromService(wav.absolutePath, false)

        // Wait until first pass saved (SAVED)
        var sw = 0
        while (app.liveState.value.phase != "SAVED" && sw < 180) { delay(300); sw++ }
        val streamText = WordJoiner.joinWords(app.liveState.value.committedWords)
        val eouCount = app.liveState.value.eouCount

        // Also test LID detection on first 20s of audio
        val lidResult = runCatching {
            val pcm = WavFile.loadFirstSeconds(src, 20)
            app.detectLanguage(pcm, listOf("zh-Hans"))
        }

        // Wait for auto second-pass refinement DONE
        var rw = 0
        var rec = app.repo.getById(sessionId)
        while (rw < 240) {
            rec = app.repo.getById(sessionId)
            if (rec != null && rec.refineStatus in setOf("DONE", "FAILED", "CANCELLED")) break
            delay(500); rw++
        }

        val report = JSONObject().apply {
            put("mode", "stream")
            put("feedElapsedMs", feedElapsed)
            put("fedDurationSec", fedSamples / 16000f)
            put("sawPartialOpen", sawPartialOpen)
            put("maxPartialOpenChars", maxOpenLen)
            put("eouCount", eouCount)
            put("streamingText", streamText)
            put("refineStatus", rec?.refineStatus ?: "NULL")
            put("refinedText", rec?.refinedText ?: "")
            put("rtfSpeed", rec?.rtfSpeed ?: 0)
            put("refineCostMs", rec?.refineCostMs ?: 0)
            put("durationMs", rec?.durationMs ?: 0)
            put("segmentCount", SegmentCodec.fromJson(rec?.segmentsJson).size)
            put("wordItemsCount", WordCodec.fromJson(rec?.refinedWordsJson).size)
            put("lidLang", lidResult.getOrNull()?.first ?: "")
            put("lidProb", lidResult.getOrNull()?.second ?: 0.0)
            put("recordId", sessionId)
        }
        writeReport("e2e_stream_report.json", report)
        Log.i("E2EHarness", "STREAM_REPORT=" + report.toString())

        withContext(Dispatchers.Main) {
            startActivity(Intent(this@DebugHarnessActivity, MainActivity::class.java).apply {
                putExtra("open_detail_id", sessionId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
        report.toString(2)
    }

    private suspend fun runImportTest(src: File, langOpt: String = "zh-Hans", autoLangOpt: Boolean = true): String = withContext(Dispatchers.IO) {
        val app = (application as SuiShengJiApp).container.coordinator
        var waits = 0
        while (!app.modelSetup.value.ready && waits < 60) { delay(500); waits++ }
        val uri: Uri = Uri.fromFile(src)
        app.enqueueImportUris(
            listOf(uri), defaultLang = langOpt, autoLang = autoLangOpt, scene = "interview",
            bias = if (langOpt == "en") ContextBias() else ContextBias(title = "随声记 TinyASR", description = "会议产品方案讨论")
        )
        val jobId = app.importJobs.value.last().id
        app.startImportQueue()
        var w = 0
        var job = app.importJobs.value.firstOrNull { it.id == jobId }
        while (w < 360) {
            job = app.importJobs.value.firstOrNull { it.id == jobId }
            if (job != null && job.status in setOf("DONE", "FAILED", "CANCELLED")) break
            delay(500); w++
        }
        val finalJob = app.importJobs.value.firstOrNull { it.id == jobId }
        val rec = finalJob?.resultRecordId?.let { app.repo.getById(it) }
        val report = JSONObject().apply {
            put("mode", "import")
            put("status", finalJob?.status)
            put("detail", finalJob?.detail)
            put("error", finalJob?.errorMessage)
            put("title", rec?.title)
            put("durationMs", rec?.durationMs)
            put("text", rec?.displayText)
            put("rtfSpeed", rec?.rtfSpeed)
            put("segmentCount", SegmentCodec.fromJson(rec?.segmentsJson).size)
            put("audioExists", rec?.audioExists)
            put("recordId", rec?.id)
            put("languageCode", rec?.languageCode)
        }
        writeReport("e2e_import_report.json", report)
        Log.i("E2EHarness", "IMPORT_REPORT=" + report.toString())
        if (rec != null && finalJob?.status == "DONE") {
            withContext(Dispatchers.Main) {
                startActivity(Intent(this@DebugHarnessActivity, MainActivity::class.java).apply {
                    putExtra("open_detail_id", rec.id)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        }
        report.toString(2)
    }

    private suspend fun runLidTest(src: File): String {
        val app = (application as SuiShengJiApp).container.coordinator
        var waits = 0
        while (!app.modelSetup.value.ready && waits < 60) { delay(500); waits++ }
        val pcm = WavFile.loadFirstSeconds(src, 20)
        val (lang, p) = app.detectLanguage(pcm, listOf("zh-Hans"))
        return "LID -> lang=$lang p=$p"
    }


    private fun runFeatureGraphic(): String {
        val w = 1024; val h = 500
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val res = resources
        val raw = android.graphics.BitmapFactory.decodeResource(res, io.github.yutils.suishengji.R.drawable.bg_aurora)
        // Crop center to 1024:500 ratio
        val scale = maxOf(w.toFloat() / raw.width, h.toFloat() / raw.height)
        val dw = raw.width * scale; val dh = raw.height * scale
        val rect = android.graphics.RectF((w - dw) / 2f, (h - dh) / 2f, (w - dw) / 2f + dw, (h - dh) / 2f + dh)
        canvas.drawBitmap(raw, null, rect, null)
        raw.recycle()
        val scrim = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, w.toFloat(), 0f, android.graphics.Color.parseColor("#E6061F22"), android.graphics.Color.parseColor("#66262934"), android.graphics.Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrim)

        val brand = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.parseColor("#0F766E") }
        canvas.drawRoundRect(72f, 72f, 152f, 152f, 22f, 22f, brand)
        val white = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; strokeWidth = 6f; strokeCap = android.graphics.Paint.Cap.ROUND }
        for ((dx, hh) in listOf(-16f to 12f, -5f to 24f, 6f to 18f, 17f to 10f)) {
            canvas.drawLine(112f + dx, 112f - hh, 112f + dx, 112f + hh, white)
        }
        val brandText = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 34f; color = android.graphics.Color.parseColor("#CCFBF1"); typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD) }
        canvas.drawText("随声记 SuiShengJi", 172f, 126f, brandText)

        val title = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 66f; color = android.graphics.Color.WHITE; typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD) }
        canvas.drawText("本地离线语音转文字", 72f, 266f, title)
        val sub = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 29f; color = android.graphics.Color.parseColor("#D9F4F0") }
        canvas.drawText("开源免费 · 无需注册 · 中英离线 · 二遍精修 · 字幕导出", 74f, 332f, sub)

        val badgeBg = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.parseColor("#2A5EEAD4") }
        val badgeTx = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 24f; color = android.graphics.Color.parseColor("#5EEAD4"); typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD) }
        val tags = listOf("中英双语识别", "音频不出手机", "二遍精修", "SRT 字幕导出")
        var bx = 72f
        for (t in tags) {
            val tw = badgeTx.measureText(t)
            canvas.drawRoundRect(bx, 380f, bx + tw + 40f, 434f, 27f, 27f, badgeBg)
            canvas.drawText(t, bx + 20f, 416f, badgeTx)
            bx += tw + 58f
        }

        // Right decorative wave bars
        val barPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.parseColor("#995EEAD4") }
        for (i in 0 until 22) {
            val bh = 40f + 110f * kotlin.math.abs(kotlin.math.sin(i * 0.42 + 0.5)).toFloat()
            val x = 785f + i * 10f
            canvas.drawRoundRect(x, 250f - bh / 2f, x + 5f, 250f + bh / 2f, 2.5f, 2.5f, barPaint)
        }

        val out = File(getExternalFilesDir(null), "feature_graphic_1024x500.png")
        java.io.FileOutputStream(out).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it); it.flush() }
        return out.absolutePath
    }

    private fun writeReport(name: String, obj: JSONObject) {
        runCatching {
            val dir = getExternalFilesDir(null) ?: filesDir
            File(dir, name).writeText(obj.toString(2), Charsets.UTF_8)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
