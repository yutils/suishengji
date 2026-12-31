package io.github.yutils.suishengji.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.yutils.suishengji.MainActivity
import io.github.yutils.suishengji.R
import io.github.yutils.suishengji.SuiShengJiApp
import io.github.yutils.suishengji.core.asr.ContextBias
import io.github.yutils.suishengji.core.audio.WavPcmWriter
import io.github.yutils.suishengji.core.util.FormatUtils
import io.github.yutils.suishengji.core.util.OemHelper
import io.github.yutils.suishengji.engine.LiveCaptureHost
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.UUID
import io.github.yutils.suishengji.core.i18n.L10n

/**
 * Foreground microphone service.
 * Invariant: audio samples are written to WAV *only if* accepted by the ASR engine queue.
 * Pause releases AudioRecord (mic indicator off) and writes/pushes nothing, keeping
 * word timestamps and playback position strictly aligned across pauses and route changes.
 */
class RecordingService : Service(), LiveCaptureHost {

    companion object {
        const val ACTION_START = "io.github.yutils.suishengji.action.REC_START"
        const val ACTION_PAUSE = "io.github.yutils.suishengji.action.REC_PAUSE"
        const val ACTION_RESUME = "io.github.yutils.suishengji.action.REC_RESUME"
        const val ACTION_FINISH = "io.github.yutils.suishengji.action.REC_FINISH"
        const val ACTION_CANCEL = "io.github.yutils.suishengji.action.REC_CANCEL"
        const val EXTRA_SCENE = "extra_scene"
        const val EXTRA_LANG = "extra_lang"
        const val EXTRA_CONTEXT = "extra_context"
        const val NOTIF_ID = 4201

        fun launch(context: Context, scene: String, lang: String, bias: ContextBias) {
            val intent = Intent(context, RecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SCENE, scene)
                putExtra(EXTRA_LANG, lang)
                putExtra(EXTRA_CONTEXT, bias.toJson().toString())
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private val lock = Object()
    private val pauseMonitor = Object()
    @Volatile private var state = "IDLE" // IDLE / RECORDING / PAUSED / FINISHING
    @Volatile private var pauseFlag = false
    @Volatile private var finishFlag = false
    @Volatile private var cancelFlag = false

    private var sessionId: String = ""
    private var scene: String = "general"
    private var langCode: String = "zh-Hans"
    private var contextBias: ContextBias = ContextBias()
    private var wavFile: File? = null
    private var writer: WavPcmWriter? = null

    private var openArRef: AudioRecord? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var lastNotifUpdate = 0L

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (state == "RECORDING") pauseInternal(L10n.t("因来电或其他应用占用音频，已自动暂停"))
            }
        }
    }

    private val coordinator get() = (application as SuiShengJiApp).container.coordinator

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                synchronized(lock) {
                    if (state != "IDLE") return START_NOT_STICKY
                    sessionId = UUID.randomUUID().toString()
                    scene = intent.getStringExtra(EXTRA_SCENE) ?: "general"
                    langCode = intent.getStringExtra(EXTRA_LANG) ?: coordinator.settingsState.value.defaultLang
                    contextBias = ContextBias.fromJson(intent.getStringExtra(EXTRA_CONTEXT))
                    wavFile = File(coordinator.audioDir, "$sessionId.wav")
                    finishFlag = false
                    cancelFlag = false
                    pauseFlag = false
                    state = "RECORDING"
                }
                coordinator.attachHost(this)
                coordinator.markLivePreparing(sessionId, scene, langCode, contextBias)
                startForegroundSafely(buildNotification(L10n.t("正在准备本地离线模型…"), "RECORDING"))
                val t = Thread({ runCaptureLifecycle() }, "SuiShengJiMicCapture")
                t.start()
            }
            ACTION_PAUSE -> pauseInternal(null)
            ACTION_RESUME -> resumeInternal()
            ACTION_FINISH -> requestFinishFromCoordinator()
            ACTION_CANCEL -> requestCancelFromCoordinator()
        }
        return START_NOT_STICKY
    }

    private fun runCaptureLifecycle() {
        val sid = sessionId
        val wav = wavFile ?: File(coordinator.audioDir, "$sid.wav")

        val sessionResult = coordinator.beginLiveSessionBlocking(sid, scene, langCode, contextBias)
        if (sessionResult.isFailure) {
            val msg = sessionResult.exceptionOrNull()?.message ?: L10n.t("无法启动识别引擎")
            coordinator.completeLiveFromService(wav.absolutePath, true)
            ioCleanupDelay()
            coordinator.setLiveFatalError(L10n.t("启动识别失败：{0}", msg))
            state = "IDLE"
            stopForegroundAndSelf()
            return
        }

        try {
            acquireAudioFocus()
            acquireWakeLock()

            var preferredSource = MediaRecorder.AudioSource.VOICE_RECOGNITION
            var ar = openAudioRecord(preferredSource)
            if (ar == null) {
                preferredSource = MediaRecorder.AudioSource.MIC
                ar = openAudioRecord(preferredSource)
            }
            if (ar == null) {
                pauseInternal(L10n.t("无法打开麦克风，请检查是否被其他应用占用或系统麦克风开关被关闭"))
            }

            writer = WavPcmWriter(wav, 16000)
            val buffer = ShortArray(1600) // 100ms @ 16kHz
            var chunksSinceFlush = 0
            var reopenAttempts = 0

            while (!finishFlag && !cancelFlag) {
                if (pauseFlag) {
                    releaseAudioRecord(ar)
                    ar = null
                    releaseWakeLock()
                    state = "PAUSED"
                    startForegroundUpdate()
                    synchronized(pauseMonitor) {
                        while (pauseFlag && !finishFlag && !cancelFlag) {
                            pauseMonitor.wait(500)
                        }
                    }
                    if (finishFlag || cancelFlag) break

                    var nextAr = openAudioRecord(preferredSource)
                    if (nextAr == null) {
                        preferredSource = MediaRecorder.AudioSource.MIC
                        nextAr = openAudioRecord(preferredSource)
                    }
                    if (nextAr == null) {
                        pauseFlag = true
                        coordinator.notifyCaptureError(L10n.t("暂时无法恢复麦克风，请检查系统麦克风权限或隐私开关后重试"))
                        startForegroundUpdate()
                        continue
                    }
                    ar = nextAr
                    reopenAttempts = 0
                    acquireWakeLock()
                    state = "RECORDING"
                    coordinator.notifyCaptureResumed(OemHelper.inputDeviceSummary(this))
                    startForegroundUpdate()
                }

                val cur = ar ?: break
                val n = try {
                    cur.read(buffer, 0, buffer.size, AudioRecord.READ_NON_BLOCKING)
                } catch (se: SecurityException) {
                    pauseInternal(L10n.t("麦克风权限已被系统撤销，录音已自动暂停保护"))
                    continue
                }

                if (n > 0) {
                    reopenAttempts = 0
                    val accepted = coordinator.offerLiveAudio(buffer, n)
                    if (accepted) {
                        writer?.write(buffer, n)
                        chunksSinceFlush++
                        if (chunksSinceFlush >= 50) {
                            writer?.flush()
                            chunksSinceFlush = 0
                        }
                        updateNotificationPeriodic()
                    } else {
                        pauseInternal(L10n.t("设备处理繁忙，已自动暂停保护录音，点击继续可恢复"))
                    }
                } else if (n < 0) {
                    reopenAttempts++
                    releaseAudioRecord(ar)
                    ar = null
                    if (reopenAttempts > 3 || finishFlag || cancelFlag) {
                        pauseInternal(L10n.t("音频输入设备发生断开或切换，录音已暂停，请手动继续"))
                    } else {
                        Thread.sleep(200)
                        ar = openAudioRecord(preferredSource)
                    }
                } else {
                    Thread.sleep(12)
                }
            }
        } catch (t: Throwable) {
            Log.e("RecordingService", "Capture lifecycle error", t)
            coordinator.notifyCaptureError(L10n.t("录音异常中断：{0}（已保留已录部分）", t.message))
        } finally {
            releaseAudioRecord(openArRef)
            openArRef = null
            try { writer?.closeAndFix() } catch (_: Throwable) {}
            writer = null
            releaseWakeLock()
            releaseAudioFocus()
            state = "FINISHING"
            val cancelled = cancelFlag
            startForegroundUpdate()
            coordinator.completeLiveFromService(wav.absolutePath, cancelled)
            synchronized(lock) { state = "IDLE" }
            coordinator.detachHost(this)
            stopForegroundAndSelf()
        }
    }

    private fun ioCleanupDelay() {
        // Allow pump cancellation handling to complete asynchronously.
    }

    private fun openAudioRecord(source: Int): AudioRecord? {
        val minBuf = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val bufSize = maxOf(minBuf * 2, 16384)
        return try {
            val ar = AudioRecord(source, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize)
            if (ar.state != AudioRecord.STATE_INITIALIZED) {
                ar.release()
                return null
            }
            ar.startRecording()
            openArRef = ar
            ar
        } catch (t: Throwable) {
            Log.w("RecordingService", "AudioRecord init failed for source=$source: ${t.message}")
            null
        }
    }

    private fun releaseAudioRecord(ar: AudioRecord?) {
        try { ar?.stop() } catch (_: Throwable) {}
        try { ar?.release() } catch (_: Throwable) {}
        if (openArRef === ar) openArRef = null
    }

    private fun pauseInternal(reason: String?) {
        synchronized(lock) {
            if (state != "RECORDING") return
            pauseFlag = true
            state = "PAUSED"
        }
        synchronized(pauseMonitor) { pauseMonitor.notifyAll() }
        coordinator.notifyCapturePaused(reason)
        startForegroundUpdate()
    }

    private fun resumeInternal(): Boolean {
        synchronized(lock) {
            if (state != "PAUSED") return false
            pauseFlag = false
        }
        synchronized(pauseMonitor) { pauseMonitor.notifyAll() }
        coordinator.notifyCaptureResumed()
        startForegroundUpdate()
        return true
    }

    override fun requestPauseFromCoordinator(reason: String) = pauseInternal(reason)
    override fun requestResumeFromCoordinator(): Boolean = resumeInternal()

    override fun requestFinishFromCoordinator() {
        synchronized(lock) {
            if (state == "IDLE" || state == "FINISHING") return
            finishFlag = true
            state = "FINISHING"
        }
        synchronized(pauseMonitor) { pauseMonitor.notifyAll() }
        coordinator.liveState.update { it.copy(phase = "FINISHING") }
        startForegroundUpdate()
    }

    override fun requestCancelFromCoordinator() {
        synchronized(lock) {
            if (state == "IDLE") return
            cancelFlag = true
            finishFlag = true
            pauseFlag = false
        }
        synchronized(pauseMonitor) { pauseMonitor.notifyAll() }
        startForegroundUpdate()
    }

    private fun stopForegroundAndSelf() {
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Throwable) {}
        stopSelf()
    }

    private fun acquireAudioFocus() {
        val am = audioManager ?: return
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(focusListener)
                .setWillPauseWhenDucked(false)
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        } catch (_: Throwable) {}
    }

    private fun releaseAudioFocus() {
        try { focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) } } catch (_: Throwable) {}
        focusRequest = null
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (wakeLock == null) wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "soundtrace:recording")
            if (wakeLock?.isHeld != true) wakeLock?.acquire(4 * 60 * 60 * 1000L)
        } catch (_: Throwable) {}
    }

    private fun releaseWakeLock() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Throwable) {}
    }

    private fun pendingServiceAction(action: String, reqCode: Int): PendingIntent {
        val i = Intent(this, RecordingService::class.java).apply { this.action = action }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getService(this, reqCode, i, flags)
    }

    private fun buildNotification(statusText: String, phase: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("open_live", true)
        }
        val pi = PendingIntent.getActivity(this, 100, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, "record_status")
            .setSmallIcon(R.drawable.ic_notification_small)
            .setContentTitle(L10n.t("随声记 · 本地离线录音"))
            .setContentText(statusText)
            .setContentIntent(pi)
            .setOngoing(phase != "FINISHING")
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (phase == "PAUSED") {
            builder.addAction(0, L10n.t("继续录音"), pendingServiceAction(ACTION_RESUME, 201))
            builder.addAction(0, L10n.t("停止并保存"), pendingServiceAction(ACTION_FINISH, 202))
        } else if (phase == "RECORDING") {
            builder.addAction(0, L10n.t("暂停"), pendingServiceAction(ACTION_PAUSE, 203))
            builder.addAction(0, L10n.t("停止并保存"), pendingServiceAction(ACTION_FINISH, 202))
        }
        return builder.build()
    }

    private fun startForegroundSafely(n: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun startForegroundUpdate() {
        val phase = when (state) {
            "PAUSED" -> "PAUSED"
            "FINISHING" -> "FINISHING"
            else -> "RECORDING"
        }
        val elapsed = FormatUtils.durationShort(coordinator.liveState.value.elapsedMs)
        val text = when (phase) {
            "PAUSED" -> L10n.t("已暂停 · 已录 {0}（点击继续）", elapsed)
            "FINISHING" -> L10n.t("正在完成并保存识别结果…")
            else -> L10n.t("已录制 {0} · 点击返回应用", elapsed)
        }
        val n = buildNotification(text, phase)
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
            == android.content.pm.PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < 33
        ) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, n)
        }
        if (phase != "PAUSED") startForegroundSafely(n)
    }

    private fun updateNotificationPeriodic() {
        val now = System.currentTimeMillis()
        if (now - lastNotifUpdate < 1000) return
        lastNotifUpdate = now
        startForegroundUpdate()
    }

    override fun onDestroy() {
        cancelFlag = true
        finishFlag = true
        synchronized(pauseMonitor) { pauseMonitor.notifyAll() }
        releaseWakeLock()
        releaseAudioFocus()
        coordinator.detachHost(this)
        super.onDestroy()
    }
}
