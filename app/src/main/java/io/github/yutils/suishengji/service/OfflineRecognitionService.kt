package io.github.yutils.suishengji.service

import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import io.github.yutils.suishengji.SuiShengJiApp
import io.github.yutils.suishengji.core.asr.AsrJsonParser
import io.github.yutils.suishengji.core.asr.ContextBias
import io.github.yutils.suishengji.core.asr.WordJoiner
import io.github.yutils.suishengji.core.asr.WordItem
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Optional Android system speech recognition service (SpeechRecognizer backend).
 * Shares the same TinyAsr model instance & engine thread with the main app.
 */
class OfflineRecognitionService : RecognitionService() {

    private class ActiveJob(
        val cancelled: AtomicBoolean = AtomicBoolean(false),
        val stopRequested: AtomicBoolean = AtomicBoolean(false),
        val sessionHandle: AtomicLong = AtomicLong(0L),
        @Volatile var worker: Thread? = null
    )

    @Volatile private var activeJob: ActiveJob? = null
    private val lock = Object()

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        if (listener == null) return
        synchronized(lock) {
            if (activeJob != null) {
                runCatching { listener.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY) }
                return
            }
            val job = ActiveJob()
            activeJob = job
            val t = Thread({ runSession(recognizerIntent, listener, job) }, "ExternalRecognizer")
            job.worker = t
            t.start()
        }
    }

    override fun onStopListening(listener: Callback?) {
        val job = activeJob ?: return
        job.stopRequested.set(true)
        job.worker?.interrupt()
    }

    override fun onCancel(listener: Callback?) {
        val job = activeJob ?: return
        job.cancelled.set(true)
        job.worker?.interrupt()
        synchronized(lock) {
            if (activeJob === job) activeJob = null
        }
    }

    private fun runSession(intent: Intent?, listener: Callback, job: ActiveJob) {
        val coordinator = (application as SuiShengJiApp).container.coordinator
        if (coordinator.liveState.value.phase in setOf("PREPARING", "RECORDING", "PAUSED")) {
            runCatching { listener.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY) }
            synchronized(lock) { if (activeJob === job) activeJob = null }
            return
        }
        var handle = 0L
        var ar: AudioRecord? = null
        val committed = ArrayList<WordItem>()
        try {
            val langExtra = intent?.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)
            val preferred = when {
                langExtra.isNullOrBlank() -> coordinator.settingsState.value.defaultLang
                langExtra.contains("zh-TW", true) || langExtra.contains("zh-HK", true) || langExtra.contains("Hant", true) -> "zh-Hant"
                else -> "zh-Hans"
            }
            handle = runBlocking { coordinator.externalSessionStart(preferred, ContextBias()) }
            job.sessionHandle.set(handle)
            listener.readyForSpeech(Bundle.EMPTY)

            val minBuf = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            ar = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf * 2, 8192)
            )
            ar.startRecording()
            listener.beginningOfSpeech()
            val buf = ShortArray(1600)
            var lastPartialEmit = 0L
            var currentOpen = emptyList<WordItem>()
            while (!job.cancelled.get() && !job.stopRequested.get()) {
                if (Thread.currentThread().isInterrupted) {
                    Thread.interrupted()
                    if (job.stopRequested.get() || job.cancelled.get()) break
                }
                val n = try { ar.read(buf, 0, buf.size, AudioRecord.READ_NON_BLOCKING) } catch (e: Exception) { -1 }
                if (n > 0) {
                    val floats = FloatArray(n) { buf[it] / 32768f }
                    val json = runBlocking { coordinator.externalSessionPush(handle, floats) }
                    val upd = AsrJsonParser.applySessionEvents(
                        committed.toList(), currentOpen, emptyList(), 0, 0f, json.toByteArray(Charsets.UTF_8)
                    )
                    committed.clear()
                    committed.addAll(upd.committed)
                    currentOpen = upd.open
                    val now = System.currentTimeMillis()
                    if (now - lastPartialEmit > 250) {
                        lastPartialEmit = now
                        val partialText = WordJoiner.joinWords(committed + currentOpen)
                        if (partialText.isNotBlank()) {
                            val b = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(partialText)) }
                            runCatching { listener.partialResults(b) }
                        }
                    }
                } else {
                    try { Thread.sleep(15) } catch (e: InterruptedException) {
                        Thread.interrupted()
                        if (job.stopRequested.get() || job.cancelled.get()) break
                    }
                }
            }

            if (job.cancelled.get()) {
                runBlocking { coordinator.externalSessionCancel(handle) }
                handle = 0L
            } else {
                runCatching { listener.endOfSpeech() }
                val finalJson = runBlocking { coordinator.externalSessionFinish(handle) }
                handle = 0L
                val upd = AsrJsonParser.applySessionEvents(committed.toList(), emptyList(), emptyList(), 0, 0f, finalJson.toByteArray(Charsets.UTF_8))
                val text = WordJoiner.joinWords(upd.committed).ifBlank { WordJoiner.joinWords(committed) }
                val b = Bundle().apply {
                    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
                }
                listener.results(b)
            }
        } catch (t: Throwable) {
            if (!job.cancelled.get()) {
                runCatching {
                    val code = if (t is SecurityException) SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS else SpeechRecognizer.ERROR_CLIENT
                    listener.error(code)
                }
            }
        } finally {
            try { ar?.stop() } catch (_: Throwable) {}
            try { ar?.release() } catch (_: Throwable) {}
            if (handle != 0L) runCatching { runBlocking { coordinator.externalSessionCancel(handle) } }
            synchronized(lock) { if (activeJob === job) activeJob = null }
        }
    }
}
