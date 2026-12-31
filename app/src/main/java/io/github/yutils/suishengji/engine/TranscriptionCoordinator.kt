package io.github.yutils.suishengji.engine

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import io.github.yutils.suishengji.BuildConfig
import io.github.yutils.suishengji.core.asr.AsrJsonParser
import io.github.yutils.suishengji.core.asr.ContextBias
import io.github.yutils.suishengji.core.asr.Segment
import io.github.yutils.suishengji.core.asr.SegmentBuilder
import io.github.yutils.suishengji.core.asr.SegmentCodec
import io.github.yutils.suishengji.core.asr.SegmentText
import io.github.yutils.suishengji.core.asr.TinyAsrNative
import io.github.yutils.suishengji.core.asr.WordCodec
import io.github.yutils.suishengji.core.asr.WordItem
import io.github.yutils.suishengji.core.asr.WordJoiner
import io.github.yutils.suishengji.core.audio.InterruptedIOExceptionCancelled
import io.github.yutils.suishengji.core.audio.MediaAudioDecoder
import io.github.yutils.suishengji.core.audio.WavFile
import io.github.yutils.suishengji.core.audio.WavPcmWriter
import io.github.yutils.suishengji.core.data.AppDatabase
import io.github.yutils.suishengji.core.data.LexiconPack
import io.github.yutils.suishengji.core.data.SettingsStore
import io.github.yutils.suishengji.core.data.SuiShengJiRepository
import io.github.yutils.suishengji.core.data.TranscriptRecord
import io.github.yutils.suishengji.core.util.CryptoUtil
import io.github.yutils.suishengji.core.util.FormatUtils
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import io.github.yutils.suishengji.core.i18n.L10n

data class ModelSetupState(
    val ready: Boolean = false,
    val preparing: Boolean = true,
    val progress: Float = 0f,
    val message: String = L10n.t("正在准备本地离线模型…")
)

data class ModelPackInfo(
    val path: String,
    val displayName: String,
    val sizeBytes: Long,
    val languages: List<String>,
    val isBuiltinZh: Boolean,
    val isBuiltinEn: Boolean = false
)

data class ModelEngineInfo(
    val loaded: Boolean = false,
    val modelPath: String = "",
    val packName: String = "",
    val languages: List<String> = emptyList(),
    val loading: Boolean = false,
    val loadCostMs: Long = 0L,
    val bigCores: Int = 0,
    val threads: Int = 2,
    val abiVersion: Int = 10
)

data class LiveUiState(
    val phase: String = "IDLE", // IDLE / PREPARING / RECORDING / PAUSED / FINISHING / SAVED / ERROR
    val sessionId: String = "",
    val scene: String = "general",
    val languageCode: String = "zh-Hans",
    val context: ContextBias = ContextBias(),
    val elapsedMs: Long = 0L,
    val committedWords: List<WordItem> = emptyList(),
    val openWords: List<WordItem> = emptyList(),
    val tailWords: List<WordItem> = emptyList(),
    val eouCount: Int = 0,
    val lastEouProb: Float = 0f,
    val waveBars: List<Float> = emptyList(),
    val peakCount: Int = 0,
    val lowVolumeWarning: Boolean = false,
    val audioSourceLabel: String = L10n.t("机身内置麦克风"),
    val notice: String? = null,
    val error: String? = null,
    val completedRecordId: String? = null,
    val wavPath: String? = null
)

data class RefineProgressInfo(
    val recordId: String,
    val progress: Float,
    val decodedSec: Float,
    val durationSec: Float,
    val speedX: Float
)

data class ImportJob(
    val id: String = UUID.randomUUID().toString(),
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long = 0L,
    val status: String = "WAITING", // WAITING / COPYING / DECODING / TRANSCRIBING / DONE / FAILED / CANCELLED
    val progress: Float = 0f,
    val detail: String = L10n.t("等待开始"),
    val languageCode: String = "zh-Hans",
    val autoLanguage: Boolean = false,
    val scene: String = "general",
    val context: ContextBias = ContextBias(),
    val resultRecordId: String? = null,
    val errorMessage: String? = null
)

interface LiveCaptureHost {
    fun requestPauseFromCoordinator(reason: String)
    fun requestResumeFromCoordinator(): Boolean
    fun requestFinishFromCoordinator()
    fun requestCancelFromCoordinator()
}

private sealed class LiveCommand {
    data class Pcm(val samples: FloatArray) : LiveCommand()
    data class Context(val bias: ContextBias) : LiveCommand()
    data class Finish(val cancel: Boolean, val wavPath: String) : LiveCommand()
}

data class FileAsrOutput(
    val words: List<WordItem>,
    val durationMs: Long,
    val costMs: Long,
    val rtfSpeed: Double
)

class TranscriptionCoordinator(
    private val context: Context,
    val settings: SettingsStore,
    val repo: SuiShengJiRepository,
    private val appDb: AppDatabase
) {
    private val appContext = context.applicationContext
    val modelDir = File(appContext.filesDir, "models").apply { mkdirs() }
    val audioDir = File(appContext.filesDir, "audio").apply { mkdirs() }
    val importDir = File(appContext.filesDir, "imports").apply { mkdirs() }

    val engineExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "TinyAsrEngine").apply { priority = Thread.MAX_PRIORITY }
    }
    private val engineDispatcher = engineExecutor.asCoroutineDispatcher()
    private val exceptionHandler = CoroutineExceptionHandler { _, e ->
        android.util.Log.e("SuiShengJiEngine", "Coroutine exception in engine/io scope", e)
        settings.markNativeEnd()
    }
    private val engineScope = CoroutineScope(SupervisorJob() + engineDispatcher + exceptionHandler)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    // All model handle & session handles are ONLY touched on engineExecutor.
    // Multi-model LRU cache (up to 2 resident ASR models so CN <-> EN switching is instant, zero reload)
    private val modelCache = LinkedHashMap<String, Long>(4, 0.75f, true)
    private val paraEnabledForModel = HashMap<String, Boolean>()
    private val modelLastUsedAt = HashMap<String, Long>()
    private var liveSessionHandle: Long = 0L
    private var activeExternalSessions = 0
    private val meterLock = Any()
    private val allPeaks = ArrayList<Int>()
    private var peakAccum = 0f
    private var peakFrameToggle = 0

    private val liveCommandQueue = ArrayBlockingQueue<LiveCommand>(100)
    private var pumpJob: Job? = null
    private var pumpDoneDeferred: CompletableDeferred<Pair<Boolean, String>>? = null
    private var draftJob: Job? = null
    private val offeredSamples = AtomicLong(0L)
    private val draftCancelled = AtomicBoolean(false)
    private var lowVolumeStartMs: Long = 0L

    val settingsState = settings.settings
    val modelSetup = MutableStateFlow(ModelSetupState())
    val modelPacks = MutableStateFlow<List<ModelPackInfo>>(emptyList())
    val modelInfo = MutableStateFlow(ModelEngineInfo(abiVersion = runCatching { TinyAsrNative.nativeVersion() }.getOrDefault(10)))
    val liveState = MutableStateFlow(LiveUiState())
    val refineProgress = MutableStateFlow<Map<String, RefineProgressInfo>>(emptyMap())
    val importJobs = MutableStateFlow<List<ImportJob>>(emptyList())
    val lastNotice = MutableStateFlow<String?>(null)

    private val activeRefines = ConcurrentHashMap.newKeySet<String>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val cancelImportFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private var importQueueJob: Job? = null
    @Volatile var host: LiveCaptureHost? = null
    fun attachHost(h: LiveCaptureHost) { host = h }
    fun detachHost(h: LiveCaptureHost) { if (host === h) host = null }




    // ------------------------------------------------------------------
    // Bundled model preparation (extract .gz -> filesDir/models, verify SHA-256)
    // ------------------------------------------------------------------

    private data class BundledModel(
        val assetName: String, val targetName: String, val expectedSize: Long,
        val expectedSha256: String, val label: String
    )

    private val bundledModels = listOf(
        BundledModel("zh.tzf.gz", "zh.tzf", 49852403L, "77e634e6b16298862169df056b9f279dc9d4fd13f982eccc4f690c86a35e1bdd", "中文识别模型"),
        BundledModel("en-es-it-pt.tzf", "en-es-it-pt.tzf", 36923569L, "93d31b5893148bc52012611ad0075fd84d1b51eee5b32bac8fca39fa1c8afdf3", "英文识别模型"),
        BundledModel("silero_vad.onnx.gz", "silero_vad.onnx", 2204103L, "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31", "Silero VAD 语音检测"),
        BundledModel("tinypar.tpar.gz", "tinypar.tpar", 809036L, "0a1d94dd4580a67ba3a38946ff66681e2640bf02e411604410a12b6103896ac9", "tinypar 自动分段"),
        BundledModel("tinylid.bin.gz", "tinylid.bin", 4443098L, "fd4535843d26625a3267b5ca269e145007c62188da718672930bb409653e64bc", "tinylid 语种识别")
    )

    private val zhModelFile: File get() = File(modelDir, "zh.tzf")
    private val enModelFile: File get() = File(modelDir, "en-es-it-pt.tzf")
    private val vadFile: File get() = File(modelDir, "silero_vad.onnx")
    private val paraFile: File get() = File(modelDir, "tinypar.tpar")
    private val lidFile: File get() = File(modelDir, "tinylid.bin")
    private val stampFile: File get() = File(modelDir, ".verified_models_v1")

    suspend fun prepareBundledModels(forceVerify: Boolean) = withContext(Dispatchers.IO) {
        modelSetup.value = ModelSetupState(preparing = true, progress = 0f, message = L10n.t("正在准备本地离线模型…"))
        try {
            if (!forceVerify && stampValid()) {
                modelSetup.value = ModelSetupState(ready = true, preparing = false, progress = 1f, message = L10n.t("模型已就绪"))
                refreshModelPacksSync()
                warmupModelIfAppropriate()
                return@withContext
            }
            val totalExpected = bundledModels.sumOf { it.expectedSize }
            var completedBytes = 0L
            for ((idx, bm) in bundledModels.withIndex()) {
                val target = File(modelDir, bm.targetName)
                val needExtract = forceVerify || !target.exists() || target.length() != bm.expectedSize ||
                    (!stampValid() && CryptoUtil.sha256(target) != bm.expectedSha256)
                if (needExtract) {
                    modelSetup.value = ModelSetupState(preparing = true, progress = completedBytes.toFloat() / totalExpected,
                        message = L10n.t("正在解压：{0}（{1}/{2}）", L10n.t(bm.label), idx + 1, bundledModels.size))
                    val part = File(modelDir, "${bm.targetName}.part")
                    if (part.exists()) part.delete()
                    var lastUi = 0L
                    // AGP/AAPT transparently unpacks .gz assets into plain names at merge time,
                    // while some builds may keep .gz. Sniff gzip magic bytes to handle both cleanly.
                    val assetCandidates = listOf("models/${bm.targetName}", "models/${bm.assetName}")
                    var assetIn: java.io.InputStream? = null
                    for (cand in assetCandidates) {
                        try { assetIn = appContext.assets.open(cand); break } catch (_: java.io.IOException) {}
                    }
                    val opened = assetIn ?: throw java.io.IOException(L10n.t("APK 内未找到模型资产 {0}", bm.targetName))
                    opened.use { raw0 ->
                        val bis = java.io.BufferedInputStream(raw0, 65536)
                        bis.mark(4)
                        val h = ByteArray(4)
                        val hn = bis.read(h)
                        bis.reset()
                        val isGz = hn >= 2 && (h[0].toInt() and 0xFF) == 0x1F && (h[1].toInt() and 0xFF) == 0x8B
                        val stream: java.io.InputStream = if (isGz) GZIPInputStream(bis, 65536) else bis
                        stream.use { gz ->
                            BufferedOutputStream(FileOutputStream(part), 65536).use { out ->
                                val buf = ByteArray(65536)
                                var n = gz.read(buf)
                                var written = 0L
                                while (n > 0) {
                                    out.write(buf, 0, n)
                                    written += n
                                    n = gz.read(buf)
                                    val now = SystemClock.elapsedRealtime()
                                    if (now - lastUi > 120) {
                                        lastUi = now
                                        val p = ((completedBytes + written).toFloat() / totalExpected).coerceIn(0f, 0.99f)
                                        modelSetup.value = ModelSetupState(preparing = true, progress = p,
                                            message = L10n.t("正在解压：{0}", L10n.t(bm.label)))
                                    }
                                }
                            }
                        }
                    }
                    val sha = CryptoUtil.sha256(part)
                    if (sha != bm.expectedSha256) {
                        part.delete()
                        throw IOException(L10n.t("{0}校验失败（文件不完整）", bm.label))
                    }
                    if (target.exists()) target.delete()
                    if (!part.renameTo(target)) throw IOException(L10n.t("模型文件写入失败"))
                }
                completedBytes += bm.expectedSize
                modelSetup.value = ModelSetupState(preparing = true, progress = completedBytes.toFloat() / totalExpected,
                    message = L10n.t("已完成 {0}/{1} 个模型组件", idx + 1, bundledModels.size))
            }
            stampFile.writeText(bundledModels.joinToString("\n") { "${it.targetName}:${it.expectedSize}" })
            modelSetup.value = ModelSetupState(ready = true, preparing = false, progress = 1f, message = L10n.t("本地离线模型已就绪"))
            refreshModelPacksSync()
            warmupModelIfAppropriate()
        } catch (t: Throwable) {
            android.util.Log.e("SuiShengJiEngine", "prepareBundledModels failed", t)
            modelSetup.value = ModelSetupState(preparing = false, ready = false, progress = 0f, message = L10n.t("模型准备失败：{0}", t.message))
        }
    }

    private fun stampValid(): Boolean {
        val stamp = stampFile
        if (!stamp.exists()) return false
        val text = runCatching { stamp.readText() }.getOrDefault("")
        return bundledModels.all { bm ->
            val f = File(modelDir, bm.targetName)
            f.exists() && f.length() == bm.expectedSize && text.contains("${bm.targetName}:${bm.expectedSize}")
        }
    }

    private fun warmupModelIfAppropriate() {
        val canWarm = runCatching {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            mi.availMem > 1_400_000_000L
        }.getOrDefault(true)
        if (!canWarm) return
        ioScope.launch {
            delay(800)
            runCatching {
                ensureModelLoaded(zhModelFile.absolutePath, settings.settings.value.threads)
            }
        }
    }

    private fun refreshModelPacksSync() {
        val packs = ArrayList<ModelPackInfo>()
        val zhPath = zhModelFile.absolutePath
        packs.add(ModelPackInfo(zhPath, L10n.t("中文包（简/繁）"), zhModelFile.length(), listOf("zh-Hans", "zh-Hant"), true, false))
        if (enModelFile.exists()) {
            packs.add(ModelPackInfo(enModelFile.absolutePath, L10n.t("英文包（含英/西/意/葡）"), enModelFile.length(), listOf("en", "es", "it", "pt"), false, true))
        }
        val raw = appContext.getSharedPreferences("suishengji_models", Context.MODE_PRIVATE).getString("imported", "[]")
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val path = o.getString("path")
                val f = File(path)
                if (!f.exists()) continue
                val langs = ArrayList<String>()
                val la = o.optJSONArray("langs") ?: JSONArray()
                for (j in 0 until la.length()) langs.add(la.getString(j))
                packs.add(ModelPackInfo(path, o.optString("name", f.name), f.length(), langs, false))
            }
        }
        modelPacks.value = packs
    }

    fun installedLanguageOptions(): List<Pair<String, String>> {
        val options = LinkedHashMap<String, String>()
        options["zh-Hans"] = L10n.t("普通话 · 简体")
        options["zh-Hant"] = L10n.t("普通话 · 繁体")
        options["en"] = L10n.t("英语 · English")
        val labelMap = mapOf("yue" to L10n.t("粤语"), "en" to L10n.t("英语 · English"), "es" to L10n.t("西班牙语"), "it" to L10n.t("意大利语"), "pt" to L10n.t("葡萄牙语"), "ja" to L10n.t("日语"), "ko" to L10n.t("韩语"))
        for (p in modelPacks.value) {
            for (l in p.languages) {
                if (!options.containsKey(l)) options[l] = labelMap[l] ?: l
            }
        }
        return options.map { it.key to it.value }
    }

    private fun findPackForLanguageBlocking(lang: String): ModelPackInfo? {
        val list = modelPacks.value
        list.firstOrNull { it.languages.contains(lang) }?.let { return it }
        val base = lang.substringBefore("-")
        return list.firstOrNull { p -> p.languages.any { it == base || it.startsWith("$base-") } }
    }

    suspend fun importModelPack(uri: Uri, switchAfter: Boolean = false): String = withContext(Dispatchers.IO) {
        if (isBusyRecording()) throw IllegalStateException(L10n.t("录音进行中，请先停止录音再导入模型"))
        val temp = File(modelDir, "import_tmp_${System.currentTimeMillis()}.tzf")
        try {
            var total = 0L
            appContext.contentResolver.openInputStream(uri)?.use { rawInput ->
                val pushback = java.io.PushbackInputStream(java.io.BufferedInputStream(rawInput), 2)
                val head = ByteArray(2)
                val nHead = pushback.read(head)
                if (nHead > 0) pushback.unread(head, 0, nHead)
                val isGzip = nHead == 2 && (head[0].toInt() and 0xFF) == 0x1F && (head[1].toInt() and 0xFF) == 0x8B
                val actual: java.io.InputStream = if (isGzip) GZIPInputStream(pushback, 65536) else pushback
                BufferedOutputStream(FileOutputStream(temp), 65536).use { out ->
                    val buf = ByteArray(65536)
                    var n = actual.read(buf)
                    while (n > 0) {
                        out.write(buf, 0, n)
                        total += n
                        if (total > 512L * 1024 * 1024) throw IOException(L10n.t("模型文件超过 512 MB 上限"))
                        n = actual.read(buf)
                    }
                }
            } ?: throw IOException(L10n.t("无法读取所选文件"))

            // Verify TZF magic
            val magic = ByteArray(3)
            temp.inputStream().use { if (it.read(magic) != 3) throw IOException(L10n.t("文件为空")) }
            if (String(magic, Charsets.US_ASCII) != "TZF") throw IOException(L10n.t("不是有效的 TinyASR .tzf 模型文件"))

            val target = File(modelDir, "imported_${System.currentTimeMillis()}.tzf")
            if (!temp.renameTo(target)) throw IOException(L10n.t("保存模型文件失败"))

            // Validate on a temporary handle without disturbing resident cached models
            val langs = runOnEngine {
                settings.markNativeBegin("load_model_validate")
                val h = TinyAsrNative.nativeLoadModel(target.absolutePath, vadFile.absolutePath, null, settings.settings.value.threads)
                settings.markNativeEnd()
                if (h == 0L) {
                    val err = TinyAsrNative.lastError()
                    throw IOException(L10n.t("模型加载失败：{0}", err))
                }
                val lc = TinyAsrNative.nativeLangCount(h)
                val list = ArrayList<String>()
                for (i in 0 until lc) TinyAsrNative.nativeLang(h, i)?.let { list.add(it) }
                TinyAsrNative.nativeFreeModel(h)
                list
            }

            val prefs = appContext.getSharedPreferences("suishengji_models", Context.MODE_PRIVATE)
            val arr = JSONArray(prefs.getString("imported", "[]"))
            val name = queryDisplayName(uri) ?: target.name
            arr.put(JSONObject().put("path", target.absolutePath).put("name", name).put("langs", JSONArray(langs)))
            prefs.edit().putString("imported", arr.toString()).apply()
            refreshModelPacksSync()
            if (switchAfter && langs.isNotEmpty()) {
                settings.selectedModelPath = target.absolutePath
                runOnEngine { ensureModelLoadedBlocking(target.absolutePath) }
            }
            L10n.t("导入成功：识别语言 {0}", langs.joinToString(", "))
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    suspend fun deleteImportedModel(path: String): Boolean = withContext(Dispatchers.IO) {
        if (path == zhModelFile.absolutePath || path == enModelFile.absolutePath) return@withContext false
        if (isBusyRecording()) return@withContext false
        runOnEngine {
            freeCachedModelBlocking(path)
        }
        runCatching { File(path).delete() }
        val prefs = appContext.getSharedPreferences("suishengji_models", Context.MODE_PRIVATE)
        val old = JSONArray(prefs.getString("imported", "[]"))
        val next = JSONArray()
        for (i in 0 until old.length()) {
            val o = old.getJSONObject(i)
            if (o.getString("path") != path) next.put(o)
        }
        prefs.edit().putString("imported", next.toString()).apply()
        refreshModelPacksSync()
        true
    }

    suspend fun unloadResidentModel() = withContext(Dispatchers.IO) {
        runOnEngine { unloadModelBlocking() }
        modelInfo.value = modelInfo.value.copy(loaded = false, languages = emptyList())
    }

    suspend fun refreshSmartParaSetting() {
        val smart = settings.settings.value.smartPara && !settings.settings.value.safeMode
        runOnEngine {
            for ((path, h) in modelCache) {
                TinyAsrNative.nativeSetPara(h, if (smart) paraFile.absolutePath else "")
                paraEnabledForModel[path] = smart
            }
        }
    }

    fun exitSafeMode() {
        settings.exitSafeMode()
        ioScope.launch {
            refreshSmartParaSetting()
        }
        lastNotice.value = L10n.t("已退出安全模式，恢复正常识别参数")
    }

    private fun isBusyRecording(): Boolean =
        liveState.value.phase in setOf("PREPARING", "RECORDING", "PAUSED", "FINISHING")

    private suspend fun <T> runOnEngine(block: () -> T): T {
        return withContext(engineDispatcher) {
            ensureNotInterrupted()
            block()
        }
    }

    private fun ensureNotInterrupted() {
        // Placeholder for coroutine cancellation check where non-suspending.
    }

    private fun updateModelInfoForPath(targetPath: String, h: Long, costMs: Long = 0L, loading: Boolean = false) {
        val lc = TinyAsrNative.nativeLangCount(h)
        val langs = ArrayList<String>()
        for (i in 0 until lc) TinyAsrNative.nativeLang(h, i)?.let { langs.add(it) }
        modelInfo.value = ModelEngineInfo(
            loaded = true, modelPath = targetPath,
            packName = modelPacks.value.firstOrNull { it.path == targetPath }?.displayName ?: File(targetPath).name,
            languages = langs, loading = loading, loadCostMs = costMs,
            bigCores = TinyAsrNative.nativePinBigCores(), threads = settings.settings.value.threads,
            abiVersion = TinyAsrNative.nativeVersion()
        )
    }

    private fun freeCachedModelBlocking(path: String) {
        if (liveSessionHandle != 0L || activeExternalSessions > 0) return
        modelCache.remove(path)?.let {
            TinyAsrNative.nativeFreeModel(it)
        }
        paraEnabledForModel.remove(path)
        modelLastUsedAt.remove(path)
        if (modelCache.isEmpty()) {
            modelInfo.value = modelInfo.value.copy(loaded = false, languages = emptyList())
        }
    }

    private fun unloadModelBlocking() {
        check(isOnEngineThread()) { "unloadModel must run on engine thread" }
        if (liveSessionHandle != 0L || activeExternalSessions > 0) return
        for ((_, h) in modelCache) TinyAsrNative.nativeFreeModel(h)
        modelCache.clear()
        paraEnabledForModel.clear()
        modelLastUsedAt.clear()
        modelInfo.value = modelInfo.value.copy(loaded = false, languages = emptyList())
    }

    private fun isOnEngineThread(): Boolean = Thread.currentThread().name == "TinyAsrEngine"

    /** Must be called on engine thread. Keeps up to 2 ASR models resident for zero-cost CN<->EN switching. */
    private fun ensureModelLoadedBlocking(preferredPath: String?): Long {
        check(isOnEngineThread()) { "must call on engine thread" }
        var targetPath = preferredPath
        if (targetPath.isNullOrBlank()) targetPath = zhModelFile.absolutePath
        val wantPara = settings.settings.value.smartPara && !settings.settings.value.safeMode
        val threads = settings.settings.value.threads

        val cached = modelCache[targetPath]
        if (cached != null && cached != 0L) {
            if (paraEnabledForModel[targetPath] != wantPara) {
                TinyAsrNative.nativeSetPara(cached, if (wantPara) paraFile.absolutePath else "")
                paraEnabledForModel[targetPath] = wantPara
            }
            modelLastUsedAt[targetPath] = System.currentTimeMillis()
            updateModelInfoForPath(targetPath, cached)
            return cached
        }

        // Evict least-recently-used model when cache is full and no session is active
        if (modelCache.size >= 2 && liveSessionHandle == 0L && activeExternalSessions == 0) {
            val lruPath = modelCache.keys.minByOrNull { modelLastUsedAt[it] ?: 0L }
            if (lruPath != null && lruPath != targetPath) {
                freeCachedModelBlocking(lruPath)
            }
        }

        modelInfo.value = modelInfo.value.copy(loading = true)
        val t0 = SystemClock.elapsedRealtime()
        settings.markNativeBegin("load_model")
        val h = try {
            TinyAsrNative.nativeLoadModel(
                targetPath,
                vadFile.absolutePath,
                if (wantPara) paraFile.absolutePath else null,
                threads
            )
        } finally {
            settings.markNativeEnd()
        }
        val cost = SystemClock.elapsedRealtime() - t0
        if (h == 0L) {
            modelInfo.value = modelInfo.value.copy(loading = false)
            throw IllegalStateException(L10n.t("模型加载失败：{0}", TinyAsrNative.lastError()))
        }
        modelCache[targetPath] = h
        paraEnabledForModel[targetPath] = wantPara
        modelLastUsedAt[targetPath] = System.currentTimeMillis()
        updateModelInfoForPath(targetPath, h, cost, false)
        return h
    }

    suspend fun ensureModelLoaded(path: String? = null, threads: Int? = null): Long = withContext(engineDispatcher) {
        ensureModelLoadedBlocking(path ?: zhModelFile.absolutePath)
    }

    // ------------------------------------------------------------------
    // Language identification (tinylid) — candidates never mix zh-Hans & zh-Hant
    // ------------------------------------------------------------------

    fun lidCandidates(): List<String> {
        val out = LinkedHashSet<String>()
        out.add("zh-Hans")
        out.add("en")
        val seenBase = HashSet<String>()
        seenBase.add("zh")
        seenBase.add("en")
        for (p in modelPacks.value) {
            for (l in p.languages) {
                val base = l.substringBefore("-")
                if (seenBase.add(base)) out.add(l)
            }
        }
        return out.toList()
    }

    fun normalizeLanguageCode(code: String): String {
        return when {
            code.equals("auto", ignoreCase = true) -> "auto"
            code.equals("zh", true) || code.equals("zh-CN", true) || code.equals("zh-SG", true) || code.equals("zh-Hans", true) || code.equals("cmn", true) -> "zh-Hans"
            code.equals("zh-TW", true) || code.equals("zh-HK", true) || code.equals("zh-MO", true) || code.equals("zh-Hant", true) -> "zh-Hant"
            code.startsWith("en", ignoreCase = true) -> "en"
            else -> code
        }
    }

    suspend fun detectLanguage(pcm16k: FloatArray, candidates: List<String>): Pair<String, Float> {
        if (pcm16k.isEmpty() || candidates.isEmpty()) return Pair("", 0f)
        return runOnEngine {
            if (!lidFile.exists() || !vadFile.exists()) return@runOnEngine Pair("", 0f)
            if (!TinyAsrNative.nativeTinylidLoad(lidFile.absolutePath, vadFile.absolutePath)) return@runOnEngine Pair("", 0f)
            val csv = candidates.joinToString(",")
            val bytes = TinyAsrNative.nativeTinylidDetect(pcm16k, pcm16k.size, csv)
            val s = bytes?.let { String(it, Charsets.UTF_8) } ?: return@runOnEngine Pair("", 0f)
            runCatching {
                val o = JSONObject(s)
                Pair(o.optString("lang", ""), o.optDouble("p", 0.0).toFloat())
            }.getOrDefault(Pair("", 0f))
        }
    }

    // ------------------------------------------------------------------
    // Live recording session (driven by RecordingService capture thread)
    // ------------------------------------------------------------------

    fun beginLiveSessionBlocking(
        sessionId: String,
        scene: String,
        langCode: String,
        bias: ContextBias
    ): Result<Unit> {
        return runCatching {
            val future = engineExecutor.submit(Callable {
                if (!modelSetup.value.ready) throw IllegalStateException(L10n.t("模型尚未准备完成"))
                val langCode = normalizeLanguageCode(langCode)
                val pack = findPackForLanguageBlocking(langCode)
                val path = pack?.path ?: zhModelFile.absolutePath
                val m = ensureModelLoadedBlocking(path)
                // Resolve exact language code supported by this model
                val effectiveLang = resolveSupportedLang(m, langCode)
                liveCommandQueue.clear()
                val s = TinyAsrNative.nativeSessionNew(m, effectiveLang, 1, settings.settings.value.lowCpu)
                if (s == 0L) throw IllegalStateException(L10n.t("创建识别会话失败：{0}", TinyAsrNative.lastError()))
                liveSessionHandle = s
                if (!bias.isEmpty()) {
                    TinyAsrNative.nativeSessionSetContext(
                        s, bias.title.utf8OrNull(), bias.description.utf8OrNull(), bias.caption.utf8OrNull(), bias.score
                    )
                }
                offeredSamples.set(0L)
                synchronized(meterLock) { allPeaks.clear(); peakAccum = 0f; peakFrameToggle = 0 }
                draftCancelled.set(false)
                liveState.value = LiveUiState(
                    phase = "RECORDING", sessionId = sessionId, scene = scene, languageCode = effectiveLang,
                    context = bias, audioSourceLabel = OemHelperSafe.inputLabel(appContext)
                )
                val deferred = CompletableDeferred<Pair<Boolean, String>>()
                pumpDoneDeferred = deferred
                startPumpLoop(sessionId, scene, effectiveLang, bias, deferred)
                true
            })
            future.get(30, TimeUnit.SECONDS)
            // Start draft auto-saver on IO dispatcher (never touches engine thread)
            draftJob?.cancel()
            draftJob = ioScope.launch {
                delay(8000)
                while (isActive) {
                    val st = liveState.value
                    if (st.phase in setOf("RECORDING", "PAUSED") && st.committedWords.isNotEmpty() && !draftCancelled.get()) {
                        saveDraftSnapshot(st)
                    }
                    delay(10_000)
                }
            }
            Unit
        }
    }

    private fun resolveSupportedLang(m: Long, requested: String): String {
        val lc = TinyAsrNative.nativeLangCount(m)
        val langs = ArrayList<String>()
        for (i in 0 until lc) TinyAsrNative.nativeLang(m, i)?.let { langs.add(it) }
        if (langs.any { it.equals(requested, ignoreCase = true) }) {
            return langs.first { it.equals(requested, ignoreCase = true) }
        }
        val base = requested.substringBefore("-")
        if (base == "zh") {
            if (requested == "zh-Hant" && langs.contains("zh-Hant")) return "zh-Hant"
            if (langs.contains("zh-Hans")) return "zh-Hans"
        }
        return langs.firstOrNull { it.substringBefore("-") == base } ?: langs.firstOrNull() ?: requested
    }

    private fun startPumpLoop(
        sessionId: String,
        scene: String,
        langCode: String,
        initialBias: ContextBias,
        deferred: CompletableDeferred<Pair<Boolean, String>>
    ) {
        pumpJob = engineScope.launch {
            var committed = emptyList<WordItem>()
            var open = emptyList<WordItem>()
            var tail = emptyList<WordItem>()
            var eouCount = 0
            var lastP = 0f
            var cancelled = false
            try {
                while (true) {
                    val cmd = try {
                        liveCommandQueue.take()
                    } catch (e: InterruptedException) {
                        break
                    }
                    when (cmd) {
                        is LiveCommand.Pcm -> {
                            if (liveSessionHandle != 0L) {
                                val json = TinyAsrNative.nativeSessionPush(liveSessionHandle, cmd.samples, cmd.samples.size)
                                val upd = AsrJsonParser.applySessionEvents(committed, open, tail, eouCount, lastP, json)
                                committed = upd.committed
                                open = upd.open
                                tail = upd.tail
                                eouCount = upd.eouCount
                                lastP = upd.lastEouProb
                                liveState.update { prev ->
                                    prev.copy(
                                        committedWords = committed, openWords = open, tailWords = tail,
                                        eouCount = eouCount, lastEouProb = lastP
                                    )
                                }
                            }
                        }
                        is LiveCommand.Context -> {
                            if (liveSessionHandle != 0L) {
                                TinyAsrNative.nativeSessionSetContext(
                                    liveSessionHandle, cmd.bias.title.utf8OrNull(), cmd.bias.description.utf8OrNull(),
                                    cmd.bias.caption.utf8OrNull(), cmd.bias.score
                                )
                                liveState.value = liveState.value.copy(context = cmd.bias)
                            }
                        }
                        is LiveCommand.Finish -> {
                            cancelled = cmd.cancel
                            draftCancelled.set(cmd.cancel)
                            val s = liveSessionHandle
                            if (s != 0L) {
                                settings.markNativeBegin(if (cancelled) "live_cancel" else "live_finish")
                                try {
                                    if (!cancelled) {
                                        val json = TinyAsrNative.nativeSessionFinish(s)
                                        val upd = AsrJsonParser.applySessionEvents(committed, open, tail, eouCount, lastP, json)
                                        committed = upd.committed
                                        open = emptyList()
                                        tail = emptyList()
                                    }
                                } finally {
                                    TinyAsrNative.nativeSessionFree(s)
                                    liveSessionHandle = 0L
                                    settings.markNativeEnd()
                                }
                            }
                            liveState.value = liveState.value.copy(
                                committedWords = committed, openWords = emptyList(), tailWords = emptyList()
                            )
                            deferred.complete(Pair(cancelled, cmd.wavPath))
                            break
                        }
                    }
                }
            } catch (t: Throwable) {
                liveState.value = liveState.value.copy(phase = "ERROR", error = L10n.t("实时识别异常：{0}", t.message))
                if (liveSessionHandle != 0L) {
                    runCatching { TinyAsrNative.nativeSessionFree(liveSessionHandle) }
                    liveSessionHandle = 0L
                }
                deferred.complete(Pair(true, ""))
            }
        }
        // Observe pump completion and persist initial pass (never lose work)
        ioScope.launch {
            val (wasCancelled, wavPath) = deferred.await()
            draftJob?.cancel()
            val st = liveState.value
            if (wasCancelled) {
                repo.deleteForever(listOf(st.sessionId.ifEmpty { sessionId }))
                liveState.value = LiveUiState(phase = "IDLE")
                return@launch
            }
            try {
                val words = st.committedWords
                val segs = SegmentBuilder.fromWords(words)
                val firstText = SegmentText.render(segs).ifEmpty { WordJoiner.joinWords(words) }
            val wav = File(wavPath)
            val wavDur = WavFile.parseFormat(wav)?.durationMs ?: st.elapsedMs
            // 录制时长 <= 2 秒：丢弃本次录音，不入库并清理临时 WAV 文件，明确提示用户
            if (LiveRecordingRules.shouldDiscard(wavDur)) {
                draftCancelled.set(true)
                runCatching { repo.deleteForever(listOf(sessionId)) }
                runCatching {
                    if (wav.canonicalPath.startsWith(appContext.filesDir.canonicalPath + File.separator) && wav.exists()) {
                        wav.delete()
                    }
                }
                val msg = L10n.t("录制时间太短（需大于 2 秒），本次未保存")
                liveState.value = LiveUiState(phase = "IDLE", error = msg)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(appContext, msg, android.widget.Toast.LENGTH_LONG).show()
                }
                return@launch
            }
            val peaksJson = JSONArray(getPeaksSnapshot()).toString()
                var textFinal = firstText
                var segsFinal = segs
                if (settings.settings.value.autoApplyReplace) {
                    segsFinal = segs.map { it.copy(text = repo.applyEnabledRules(it.text).first) }
                    textFinal = SegmentText.render(segsFinal).ifEmpty { firstText }
                }
                val record = TranscriptRecord(
                    id = sessionId,
                    title = "${io.github.yutils.suishengji.core.data.Scenes.labelOf(st.scene)} · ${FormatUtils.shortDate(System.currentTimeMillis())}",
                    scene = st.scene,
                    languageCode = st.languageCode,
                    audioPath = wavPath,
                    audioExists = wav.exists() && wav.length() > 44,
                    durationMs = wavDur,
                    charCount = WordJoiner.nonBlankChars(textFinal),
                    wordCountEn = WordJoiner.englishWordCount(textFinal),
                    firstPassText = textFinal,
                    refinedText = "",
                    activeVersion = "first",
                    wordsJson = WordCodec.toJson(words),
                    firstWordsJson = WordCodec.toJson(words),
                    refinedWordsJson = "[]",
                    segmentsJson = SegmentCodec.toJson(segsFinal),
                    waveformPeaks = peaksJson,
                    contextJson = st.context.toJson().toString(),
                    refineStatus = "PENDING",
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
                repo.upsert(record)
                liveState.value = liveState.value.copy(phase = "SAVED", completedRecordId = sessionId, wavPath = wavPath)
                if (settings.settings.value.keepAudio == false && settings.settings.value.autoRefine == false) {
                    deleteAudioForRecord(record.id)
                }
                if (settings.settings.value.autoRefine) {
                    startRefineRecord(sessionId, autoTriggered = true)
                }
            } catch (t: Throwable) {
                liveState.value = liveState.value.copy(phase = "SAVED", error = L10n.t("保存录音文稿失败：{0}", t.message))
            }
        }
    }

    private suspend fun saveDraftSnapshot(st: LiveUiState) {
        if (draftCancelled.get()) return
        runCatching {
            val segs = SegmentBuilder.fromWords(st.committedWords)
            val txt = SegmentText.render(segs)
            if (txt.isBlank()) return@runCatching
            val existing = repo.getById(st.sessionId)
            val wav = existing?.audioPath?.let { File(it) } ?: File(audioDir, "${st.sessionId}.wav")
            val dur = WavFile.parseFormat(wav)?.durationMs ?: st.elapsedMs
            val rec = (existing ?: TranscriptRecord(id = st.sessionId, title = "", createdAt = System.currentTimeMillis())).copy(
                title = existing?.title?.takeIf { it.isNotBlank() } ?: "${io.github.yutils.suishengji.core.data.Scenes.labelOf(st.scene)} · ${FormatUtils.shortDate(System.currentTimeMillis())}",
                scene = st.scene,
                languageCode = st.languageCode,
                audioPath = wav.absolutePath,
                audioExists = wav.exists(),
                durationMs = dur,
                charCount = WordJoiner.nonBlankChars(txt),
                wordCountEn = WordJoiner.englishWordCount(txt),
                firstPassText = txt,
                firstWordsJson = WordCodec.toJson(st.committedWords),
                wordsJson = WordCodec.toJson(st.committedWords),
                segmentsJson = SegmentCodec.toJson(segs),
                waveformPeaks = JSONArray(getPeaksSnapshot()).toString(),
                contextJson = st.context.toJson().toString(),
                refineStatus = "NONE",
                updatedAt = System.currentTimeMillis()
            )
            repo.upsert(rec)
        }
    }

    /**
     * Called on RecordingService capture thread BEFORE writing WAV so offered samples == WAV samples.
     */
    fun offerLiveAudio(shortPcm: ShortArray, count: Int): Boolean {
        if (count <= 0) return true
        val floats = FloatArray(count)
        var sq = 0.0
        var peak = 0f
        for (i in 0 until count) {
            val v = shortPcm[i] / 32768f
            floats[i] = v
            sq += (v * v).toDouble()
            val a = kotlin.math.abs(v)
            if (a > peak) peak = a
        }
        val rms = kotlin.math.sqrt(sq / count).toFloat()
        val accepted = runCatching {
            liveCommandQueue.offer(LiveCommand.Pcm(floats), 1500, TimeUnit.MILLISECONDS)
        }.getOrDefault(false)
        if (!accepted) return false

        val newSamples = offeredSamples.addAndGet(count.toLong())
        val nowMs = SystemClock.elapsedRealtime()
        synchronized(meterLock) {
            peakAccum = maxOf(peakAccum, peak)
            peakFrameToggle++
            if (peakFrameToggle >= 2) { // ~200ms per peak
                allPeaks.add((peakAccum * 100f).roundToInt().coerceIn(0, 100))
                peakAccum = 0f
                peakFrameToggle = 0
            }
        }
        val lowVol = rms < 0.006f
        if (lowVol) {
            if (lowVolumeStartMs == 0L) lowVolumeStartMs = nowMs
        } else {
            lowVolumeStartMs = 0L
        }
        val lowWarn = lowVolumeStartMs > 0 && (nowMs - lowVolumeStartMs > 8000L)
        val bars = ArrayList<Float>()
        synchronized(meterLock) {
            // Lightweight bar ring kept in liveState.waveBars
        }
        val peakCountNow = getPeaksCount()
        liveState.update { prev ->
            if (prev.phase != "RECORDING") prev else {
                val nextBars = (prev.waveBars + (peak * 1.4f).coerceIn(0.04f, 1f)).takeLast(64)
                prev.copy(
                    elapsedMs = newSamples * 1000L / 16000L,
                    waveBars = nextBars,
                    peakCount = peakCountNow,
                    lowVolumeWarning = lowWarn
                )
            }
        }
        return true
    }

    fun getPeaksSnapshot(): List<Int> = synchronized(meterLock) { allPeaks.toList() }
    private fun getPeaksCount(): Int = synchronized(meterLock) { allPeaks.size }

    fun updateLiveContext(bias: ContextBias) {
        if (isBusyRecording()) {
            liveCommandQueue.offer(LiveCommand.Context(bias))
        }
    }


    fun markLivePreparing(sessionId: String, scene: String, lang: String, bias: ContextBias) {
        liveState.update {
            LiveUiState(
                phase = "PREPARING", sessionId = sessionId, scene = scene, languageCode = lang, context = bias,
                audioSourceLabel = io.github.yutils.suishengji.core.util.OemHelper.inputDeviceSummary(appContext)
            )
        }
    }

    fun setLiveFatalError(message: String) {
        draftCancelled.set(true)
        liveState.update { it.copy(phase = "ERROR", error = message) }
    }

    fun pauseLiveFromUi(reason: String? = null) {
        host?.requestPauseFromCoordinator(reason ?: L10n.t("已暂停"))
    }

    fun resumeLiveFromUi() {
        host?.requestResumeFromCoordinator()
    }

    fun requestStopAndSaveLive() {
        host?.requestFinishFromCoordinator()
    }

    fun requestCancelLive() {
        draftCancelled.set(true)
        host?.requestCancelFromCoordinator()
    }

    fun completeLiveFromService(wavPath: String, cancelled: Boolean) {
        liveState.update { it.copy(phase = "FINISHING", openWords = if (cancelled) emptyList() else it.openWords) }
        runCatching {
            liveCommandQueue.offer(LiveCommand.Finish(cancelled, wavPath), 15, TimeUnit.SECONDS)
        }
    }

    fun notifyCapturePaused(reason: String? = null) {
        val s = liveState.value
        if (s.phase == "RECORDING") {
            liveState.value = s.copy(phase = "PAUSED", notice = reason ?: L10n.t("已暂停录音"))
        }
    }

    fun notifyCaptureResumed(label: String? = null) {
        val s = liveState.value
        if (s.phase == "PAUSED" || s.phase == "FINISHING") {
            liveState.value = s.copy(phase = "RECORDING", notice = null, audioSourceLabel = label ?: s.audioSourceLabel)
        }
    }

    fun notifyCaptureError(message: String) {
        liveState.value = liveState.value.copy(notice = message)
    }

    fun consumeLiveSessionUiReset() {
        val p = liveState.value.phase
        // 仅重置已结束/空闲状态的 UI（顺带清掉上次错误提示），绝不重置进行中的录音会话
        if (p in setOf("IDLE", "SAVED", "ERROR")) {
            liveState.value = LiveUiState(phase = "IDLE")
        }
    }

    // ------------------------------------------------------------------
    // File transcription (second pass / whole-file pass / batch import)
    // ------------------------------------------------------------------

    fun startRefineRecord(
        recordId: String,
        autoTriggered: Boolean = false,
        langOverride: String? = null,
        biasOverride: ContextBias? = null,
        beamOverride: Int? = null
    ) {
        if (!activeRefines.add(recordId)) return
        val cancelFlag = AtomicBoolean(false)
        cancelFlags[recordId] = cancelFlag
        ioScope.launch {
            val record = repo.getById(recordId)
            if (record == null || record.audioPath == null || !File(record.audioPath).exists()) {
                activeRefines.remove(recordId)
                cancelFlags.remove(recordId)
                refineProgress.value = refineProgress.value - recordId
                if (record != null) repo.updateFields(recordId) { it.copy(refineStatus = "FAILED") }
                lastNotice.value = L10n.t("缺少音频文件，无法重新精修")
                return@launch
            }
            repo.updateFields(recordId) { it.copy(refineStatus = "RUNNING") }
            try {
                val lang = langOverride ?: record.languageCode.ifBlank { settings.settings.value.defaultLang }
                val bias = biasOverride ?: ContextBias.fromJson(record.contextJson)
                val beam = beamOverride ?: settings.settings.value.refineBeam
                val result = runFileTranscriptionBlocking(
                    wavFile = File(record.audioPath), langCode = lang, beam = beam, context = bias,
                    onProgress = { p, decSec, durSec, speed ->
                        refineProgress.value = refineProgress.value + (recordId to RefineProgressInfo(recordId, p, decSec, durSec, speed))
                    },
                    isCancelled = { cancelFlag.get() }
                )
                if (cancelFlag.get()) {
                    repo.updateFields(recordId) { it.copy(refineStatus = "CANCELLED") }
                } else {
                    persistRefineResult(recordId, result, lang)
                }
            } catch (t: Throwable) {
                if (cancelFlag.get() || t is InterruptedIOExceptionCancelled) {
                    repo.updateFields(recordId) { it.copy(refineStatus = "CANCELLED") }
                } else {
                    repo.updateFields(recordId) { it.copy(refineStatus = "FAILED", rtfSpeed = 0.0) }
                    lastNotice.value = L10n.t("精修失败：{0}", t.message)
                }
            } finally {
                activeRefines.remove(recordId)
                cancelFlags.remove(recordId)
                refineProgress.value = refineProgress.value - recordId
            }
        }
    }

    fun cancelRefine(recordId: String) {
        cancelFlags[recordId]?.set(true)
    }

    private suspend fun persistRefineResult(recordId: String, out: FileAsrOutput, lang: String) {
        var segments = SegmentBuilder.fromWords(out.words)
        var replaceCount = 0
        if (settings.settings.value.autoApplyReplace) {
            segments = segments.map { seg ->
                val (t, n) = repo.applyEnabledRules(seg.text)
                replaceCount += n
                seg.copy(text = t)
            }
        }
        val refinedText = SegmentText.render(segments).ifEmpty { WordJoiner.joinWords(out.words) }
        val wordsJson = WordCodec.toJson(out.words)
        val refinedWordsJson = wordsJson
        repo.updateFields(recordId) { cur ->
            val mergedSegments = SegmentCodec.rebuildPreservingMarks(
                SegmentCodec.fromJson(cur.segmentsJson), out.words
            ).let { rebuilt ->
                if (settings.settings.value.autoApplyReplace) {
                    // Keep replaced texts aligned by index where counts match
                    if (rebuilt.size == segments.size) rebuilt.mapIndexed { i, s -> s.copy(text = segments[i].text) } else segments
                } else rebuilt
            }
            val mergedText = SegmentText.render(mergedSegments).ifEmpty { refinedText }
            val activeVersion = if (cur.activeVersion == "edited") "edited" else "refined"
            val activeSegments = if (activeVersion == "refined") mergedSegments else SegmentCodec.fromJson(cur.segmentsJson)
            cur.copy(
                languageCode = lang,
                refinedText = refinedText,
                refinedWordsJson = refinedWordsJson,
                activeVersion = activeVersion,
                wordsJson = if (activeVersion == "refined") wordsJson else cur.wordsJson,
                segmentsJson = if (activeVersion == "refined") SegmentCodec.toJson(mergedSegments) else cur.segmentsJson,
                charCount = if (activeVersion == "refined") WordJoiner.nonBlankChars(mergedText) else cur.charCount,
                wordCountEn = if (activeVersion == "refined") WordJoiner.englishWordCount(mergedText) else cur.wordCountEn,
                durationMs = out.durationMs.coerceAtLeast(cur.durationMs),
                refineStatus = "DONE",
                rtfSpeed = out.rtfSpeed,
                refineCostMs = out.costMs
            )
        }
        if (replaceCount > 0) lastNotice.value = L10n.t("精修完成，并按纠错表修正了 {0} 处词汇", replaceCount)
        if (!settings.settings.value.keepAudio) {
            deleteAudioForRecord(recordId)
        }
    }

    private suspend fun deleteAudioForRecord(recordId: String) {
        val rec = repo.getById(recordId) ?: return
        val p = rec.audioPath ?: return
        runCatching {
            val f = File(p)
            if (f.canonicalPath.startsWith(appContext.filesDir.canonicalPath + File.separator)) f.delete()
        }
        repo.updateFields(recordId) { it.copy(audioExists = false, audioPath = null) }
    }

    /** Runs on engine thread synchronously; all JNI calls on single thread. */
    private fun runFileTranscriptionBlocking(
        wavFile: File,
        langCode: String,
        beam: Int,
        context: ContextBias,
        onProgress: (progress: Float, decodedSec: Float, durSec: Float, speedX: Float) -> Unit,
        isCancelled: () -> Boolean
    ): FileAsrOutput = runBlocking(engineDispatcher) {
        val langCode = normalizeLanguageCode(langCode)
        val pack = findPackForLanguageBlocking(langCode)
        val modelPath = pack?.path ?: zhModelFile.absolutePath
        val m = ensureModelLoadedBlocking(modelPath)
        val effectiveLang = resolveSupportedLang(m, langCode)
        val fmt = WavFile.parseFormat(wavFile)
        val durMs = fmt?.durationMs ?: 0L
        val durSec = (durMs / 1000f).coerceAtLeast(0.1f)

        val f = TinyAsrNative.nativeFileNew(m, effectiveLang, beam)
        if (f == 0L) throw IllegalStateException(L10n.t("创建文件识别器失败：{0}", TinyAsrNative.lastError()))
        val allWords = ArrayList<WordItem>()
        val t0 = SystemClock.elapsedRealtime()
        var pushedFraction = 0f
        var lastUiAt = 0L

        fun drainNext() {
            while (true) {
                val next = TinyAsrNative.nativeFileNext(f) ?: break
                allWords.addAll(AsrJsonParser.parseFileWords(next))
            }
        }

        try {
            settings.markNativeBegin("file_transcribe")
            if (!context.isEmpty()) {
                TinyAsrNative.nativeFileSetContext(
                    f, context.title.utf8OrNull(), context.description.utf8OrNull(),
                    context.caption.utf8OrNull(), context.score
                )
            }
            val totalSamples = WavFile.streamPcmTo16k(
                wavFile,
                onBytesRead = { read, total -> pushedFraction = if (total > 0) read.toFloat() / total else 1f },
                onChunk = { chunk ->
                    if (isCancelled()) throw InterruptedIOExceptionCancelled()
                    TinyAsrNative.nativeFilePush(f, chunk, chunk.size)
                    drainNext()
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUiAt > 120) {
                        lastUiAt = now
                        val posSec = TinyAsrNative.nativeFilePosition(f).coerceAtLeast(0f)
                        val decFrac = (posSec / durSec).coerceIn(0f, 1f)
                        val elapsedSec = ((now - t0) / 1000f).coerceAtLeast(0.01f)
                        val speed = (posSec / elapsedSec)
                        onProgress(0.12f * pushedFraction + 0.88f * decFrac, posSec, durSec, speed)
                    }
                }
            )
            if (isCancelled()) throw InterruptedIOExceptionCancelled()
            TinyAsrNative.nativeFileFinish(f)
            while (true) {
                if (isCancelled()) throw InterruptedIOExceptionCancelled()
                val next = TinyAsrNative.nativeFileNext(f)
                if (next == null) {
                    // After finish(), null means all pieces emitted; break when progress reaches 1.
                    break
                }
                allWords.addAll(AsrJsonParser.parseFileWords(next))
                val posSec = TinyAsrNative.nativeFilePosition(f).coerceAtLeast(0f)
                onProgress((0.85f + 0.15f * (posSec / durSec).coerceIn(0f, 1f)).coerceIn(0f, 1f), posSec, durSec, posSec / ((SystemClock.elapsedRealtime() - t0) / 1000f).coerceAtLeast(0.01f))
            }
            val cost = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
            val realDurMs = if (durMs > 0) durMs else (totalSamples * 1000L / 16000L)
            val speed = (realDurMs / 1000.0) / (cost / 1000.0)
            onProgress(1f, realDurMs / 1000f, durSec, speed.toFloat())
            FileAsrOutput(allWords, realDurMs, cost, speed)
        } finally {
            runCatching { TinyAsrNative.nativeFileFree(f) }
            settings.markNativeEnd()
        }
    }

    // ------------------------------------------------------------------
    // Import queue (copy URI -> decode to 16k mono WAV -> full-context pass)
    // ------------------------------------------------------------------

    fun enqueueImportUris(uris: List<Uri>, defaultLang: String, autoLang: Boolean, scene: String, bias: ContextBias) {
        if (uris.isEmpty()) return
        val added = uris.map { uri ->
            val (name, size) = queryNameAndSize(uri)
            ImportJob(
                uriString = uri.toString(), displayName = name, sizeBytes = size,
                languageCode = defaultLang, autoLanguage = autoLang, scene = scene, context = bias
            )
        }
        importJobs.value = (importJobs.value + added).distinctBy { it.id }
    }

    fun removeImportJob(id: String) {
        val flag = cancelImportFlags[id]
        val j = importJobs.value.firstOrNull { it.id == id }
        if (j != null && j.status in listOf("COPYING", "DECODING", "TRANSCRIBING", "WAITING")) {
            flag?.set(true)
            importJobs.value = importJobs.value.map {
                if (it.id == id && it.status == "WAITING") it.copy(status = "CANCELLED", detail = L10n.t("已取消")) else it
            }
        } else {
            importJobs.value = importJobs.value.filterNot { it.id == id }
        }
    }

    fun clearFinishedImportJobs() {
        importJobs.value = importJobs.value.filter { it.status in listOf("WAITING", "COPYING", "DECODING", "TRANSCRIBING") }
    }

    fun retryImportJob(id: String) {
        importJobs.value = importJobs.value.map {
            if (it.id == id && it.status in listOf("FAILED", "CANCELLED")) {
                it.copy(status = "WAITING", progress = 0f, detail = L10n.t("等待重试"), errorMessage = null)
            } else it
        }
        startImportQueue()
    }

    fun startImportQueue() {
        if (importQueueJob?.isActive == true) return
        importQueueJob = ioScope.launch {
            while (isActive) {
                val next = importJobs.value.firstOrNull { it.status == "WAITING" } ?: break
                processSingleImportJob(next.id)
            }
            lastNotice.value = L10n.t("导入队列处理完毕，可在「记录」中查看全部文稿")
        }
    }

    private fun updateJob(id: String, block: (ImportJob) -> ImportJob) {
        importJobs.value = importJobs.value.map { if (it.id == id) block(it) else it }
    }

    private suspend fun processSingleImportJob(jobId: String) {
        val job = importJobs.value.firstOrNull { it.id == jobId } ?: return
        val cancelFlag = AtomicBoolean(false)
        cancelImportFlags[jobId] = cancelFlag
        val safeBase = job.displayName.replace(Regex("[^A-Za-z0-9._\\-\\u4e00-\\u9fff]"), "_").take(60)
        val dstDir = File(importDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val localCopy = File(dstDir, safeBase.ifBlank { "import_audio.bin" })
        val recordId = UUID.randomUUID().toString()
        val wavOut = File(audioDir, "$recordId.wav")
        try {
            updateJob(jobId) { it.copy(status = "COPYING", progress = 0f, detail = L10n.t("正在复制到应用沙盒…")) }
            val uri = Uri.parse(job.uriString)
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(localCopy).use { out ->
                    val buf = ByteArray(65536)
                    var total = 0L
                    var n = input.read(buf)
                    var lastUpd = 0L
                    while (n > 0) {
                        if (cancelFlag.get()) throw InterruptedIOExceptionCancelled()
                        out.write(buf, 0, n)
                        total += n
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastUpd > 150) {
                            lastUpd = now
                            val p = if (job.sizeBytes > 0) (total.toFloat() / job.sizeBytes).coerceIn(0f, 1f) else 0.5f
                            updateJob(jobId) { it.copy(progress = p * 0.15f, detail = L10n.t("正在复制 {0}", FormatUtils.fileSize(total))) }
                        }
                        n = input.read(buf)
                    }
                }
            } ?: throw IOException(L10n.t("无法打开所选文件（权限可能已失效）"))

            // Decode to 16k mono WAV so playback & timestamps are always reliable across OEM codecs
            updateJob(jobId) { it.copy(status = "DECODING", progress = 0.15f, detail = L10n.t("正在解码并重采样为 16kHz…")) }
            val writer = WavPcmWriter(wavOut, 16000)
            val peaks = ArrayList<Int>()
            var peakBlockMax = 0f
            var sampleInBlock = 0
            var decodedSamples = 0L
            val preview = ArrayList<Float>()
            val maxPreview = 30 * 16000
            var decodeInfo: MediaAudioDecoder.DecodeInfo? = null
            try {
                decodeInfo = MediaAudioDecoder.decodeTo16k(
                    localCopy,
                    onChunk = { chunk ->
                        if (cancelFlag.get()) throw InterruptedIOExceptionCancelled()
                        val shorts = ShortArray(chunk.size)
                        for (i in chunk.indices) {
                            val v = chunk[i]
                            shorts[i] = (v * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                            val a = kotlin.math.abs(v)
                            if (a > peakBlockMax) peakBlockMax = a
                            sampleInBlock++
                            if (sampleInBlock >= 3200) { // 200ms
                                peaks.add((peakBlockMax * 100f).roundToInt().coerceIn(0, 100))
                                peakBlockMax = 0f
                                sampleInBlock = 0
                            }
                            if (preview.size < maxPreview) preview.add(v)
                        }
                        writer.write(shorts, shorts.size)
                        decodedSamples += chunk.size
                    },
                    onProgress = { _, durSec ->
                        if (durSec > 0) {
                            val ratio = (decodedSamples / 16000f / durSec).coerceIn(0f, 1f)
                            updateJob(jobId) { it.copy(progress = 0.15f + ratio * 0.2f, detail = L10n.t("解码中 · 已解码 {0}", FormatUtils.durationShort((ratio * durSec * 1000).toLong()))) }
                        }
                    },
                    isCancelled = { cancelFlag.get() }
                )
            } finally {
                writer.closeAndFix()
            }
            if (cancelFlag.get()) throw InterruptedIOExceptionCancelled()

            val wavDurMs = WavFile.parseFormat(wavOut)?.durationMs ?: (decodedSamples * 1000L / 16000L)
            if (wavDurMs < 150) throw IOException(L10n.t("音频时长过短或没有可识别的声音内容"))

            var lang = job.languageCode
            var detectedNote = ""
            if (job.autoLanguage) {
                val candidates = lidCandidates()
                if (candidates.size > 1 && preview.isNotEmpty()) {
                    updateJob(jobId) { it.copy(detail = L10n.t("正在识别语种…")) }
                    val (detected, p) = detectLanguage(preview.toFloatArray(), candidates)
                    if (detected.isNotBlank() && p >= 0.30f) {
                        lang = normalizeLanguageCode(detected)
                        val langLabel = when (lang) { "zh-Hans" -> L10n.t("中文"); "en" -> "English"; else -> lang }
                        detectedNote = L10n.t("自动判种 {0}（{1}%） · ", langLabel, (p * 100).toInt())
                    }
                }
            }

            val now = System.currentTimeMillis()
            val initialRec = TranscriptRecord(
                id = recordId,
                title = job.displayName.substringBeforeLast('.'),
                scene = job.scene,
                languageCode = lang,
                audioPath = wavOut.absolutePath,
                audioExists = true,
                durationMs = wavDurMs,
                waveformPeaks = JSONArray(peaks).toString(),
                contextJson = job.context.toJson().toString(),
                tags = "导入",
                refineStatus = "PENDING",
                createdAt = now,
                updatedAt = now
            )
            repo.upsert(initialRec)
            updateJob(jobId) { it.copy(status = "TRANSCRIBING", progress = 0.35f, detail = L10n.t("全上下文识别中…")) }

            val bias = job.context
            val beam = settings.settings.value.refineBeam
            val output = runFileTranscriptionBlocking(
                wavFile = wavOut, langCode = lang, beam = beam, context = bias,
                onProgress = { p, decSec, durSec, speed ->
                    updateJob(jobId) {
                        it.copy(progress = 0.35f + p * 0.65f, detail = L10n.t("识别中 {0}s / {1}s（{2}×）", decSec.roundToInt(), durSec.roundToInt(), String.format("%.1f", speed)))
                    }
                },
                isCancelled = { cancelFlag.get() }
            )
            if (cancelFlag.get()) throw InterruptedIOExceptionCancelled()

            var segments = SegmentBuilder.fromWords(output.words)
            if (settings.settings.value.autoApplyReplace) {
                segments = segments.map { it.copy(text = repo.applyEnabledRules(it.text).first) }
            }
            val text = SegmentText.render(segments).ifEmpty { WordJoiner.joinWords(output.words) }
            val wj = WordCodec.toJson(output.words)
            repo.updateFields(recordId) {
                it.copy(
                    languageCode = lang,
                    firstPassText = text, refinedText = text,
                    wordsJson = wj, firstWordsJson = wj, refinedWordsJson = wj,
                    segmentsJson = SegmentCodec.toJson(segments),
                    charCount = WordJoiner.nonBlankChars(text),
                    wordCountEn = WordJoiner.englishWordCount(text),
                    durationMs = output.durationMs,
                    refineStatus = "DONE", activeVersion = "refined",
                    rtfSpeed = output.rtfSpeed, refineCostMs = output.costMs,
                    tags = (if (detectedNote.isNotEmpty()) "导入,$lang" else "导入")
                )
            }
            if (!settings.settings.value.keepAudio) deleteAudioForRecord(recordId)
            updateJob(jobId) {
                it.copy(status = "DONE", progress = 1f, detail = detectedNote + L10n.t("完成（{0}）", it.displayName), resultRecordId = recordId)
            }
            // Imported original copy no longer needed once WAV exists (saves disk)
            if (!settings.settings.value.keepAudio) {
                localCopy.delete()
                dstDir.delete()
            } else {
                localCopy.delete()
                dstDir.delete()
            }
        } catch (t: Throwable) {
            runCatching { wavOut.delete() }
            runCatching { localCopy.delete() }
            runCatching { repo.deleteForever(listOf(recordId)) }
            if (cancelFlag.get() || t is InterruptedIOExceptionCancelled) {
                updateJob(jobId) { it.copy(status = "CANCELLED", detail = L10n.t("已取消")) }
            } else {
                val msg = when (t) {
                    is IOException -> t.message ?: L10n.t("解码失败")
                    else -> t.message ?: t.javaClass.simpleName
                }
                updateJob(jobId) { it.copy(status = "FAILED", errorMessage = msg, detail = L10n.t("失败：{0}", msg)) }
            }
        } finally {
            cancelImportFlags.remove(jobId)
        }
    }

    // ------------------------------------------------------------------
    // External RecognitionService bridge (runs on engineExecutor, shares model)
    // ------------------------------------------------------------------

    suspend fun externalSessionStart(langCode: String, bias: ContextBias): Long = withContext(engineDispatcher) {
        val langCode = normalizeLanguageCode(langCode)
        val pack = findPackForLanguageBlocking(langCode)
        val m = ensureModelLoadedBlocking(pack?.path ?: zhModelFile.absolutePath)
        val effective = resolveSupportedLang(m, langCode)
        val s = TinyAsrNative.nativeSessionNew(m, effective, 1, settings.settings.value.lowCpu)
        if (s == 0L) throw IllegalStateException(TinyAsrNative.lastError().ifBlank { L10n.t("无法创建会话") })
        if (!bias.isEmpty()) {
            TinyAsrNative.nativeSessionSetContext(s, bias.title.utf8OrNull(), bias.description.utf8OrNull(), bias.caption.utf8OrNull(), bias.score)
        }
        activeExternalSessions++
        s
    }

    suspend fun externalSessionPush(handle: Long, pcm: FloatArray): String = withContext(engineDispatcher) {
        TinyAsrNative.nativeSessionPush(handle, pcm, pcm.size)?.let { String(it, Charsets.UTF_8) } ?: "[]"
    }

    suspend fun externalSessionFinish(handle: Long): String = withContext(engineDispatcher) {
        val out = TinyAsrNative.nativeSessionFinish(handle)?.let { String(it, Charsets.UTF_8) } ?: "[]"
        TinyAsrNative.nativeSessionFree(handle)
        activeExternalSessions = (activeExternalSessions - 1).coerceAtLeast(0)
        out
    }

    suspend fun externalSessionCancel(handle: Long) = withContext(engineDispatcher) {
        if (handle != 0L) TinyAsrNative.nativeSessionFree(handle)
        activeExternalSessions = (activeExternalSessions - 1).coerceAtLeast(0)
    }

    // ------------------------------------------------------------------
    // Startup recovery & maintenance
    // ------------------------------------------------------------------

    private suspend fun recoverOrphanWavs() = withContext(Dispatchers.IO) {
        val files = audioDir.listFiles { f -> f.isFile && f.name.endsWith(".wav") } ?: return@withContext
        for (f in files) {
            val fixed = WavFile.fixHeaderIfNeeded(f)
            if (fixed) {
                android.util.Log.i("SuiShengJiEngine", "Repaired interrupted WAV: ${f.name}")
            }
        }
        // Clean orphan imported temp dirs older than 1 day
        val cutoff = System.currentTimeMillis() - 24L * 3600 * 1000
        importDir.listFiles()?.forEach { d ->
            if (d.isDirectory && d.lastModified() < cutoff) {
                // Keep files referenced by no DB row (imports are converted & deleted anyway)
                runCatching { d.listFiles()?.forEach { it.delete() }; d.delete() }
            }
        }
    }

    fun storageBreakdown(): Map<String, Long> {
        fun dirSize(f: File): Long {
            if (!f.exists()) return 0L
            if (f.isFile) return f.length()
            var sum = 0L
            f.listFiles()?.forEach { sum += dirSize(it) }
            return sum
        }
        return mapOf(
            L10n.t("模型文件") to dirSize(modelDir),
            L10n.t("音频文件") to (dirSize(audioDir) + dirSize(importDir)),
            L10n.t("数据库与词库") to dirSize(File(appContext.filesDir.parentFile, "databases")),
            L10n.t("临时分享缓存") to (dirSize(File(appContext.cacheDir, "share_exports")) + dirSize(File(appContext.cacheDir, "share_posters")))
        )
    }

    fun clearShareCaches(): Long {
        var freed = 0L
        listOf(File(appContext.cacheDir, "share_exports"), File(appContext.cacheDir, "share_posters")).forEach { dir ->
            dir.listFiles()?.forEach { f ->
                val len = f.length()
                if (f.delete()) freed += len
            }
        }
        return freed
    }

    private fun String.utf8OrNull(): ByteArray? = if (isBlank()) null else toByteArray(Charsets.UTF_8)

    private fun queryDisplayName(uri: Uri): String? = queryNameAndSize(uri).first.takeIf { it.isNotBlank() }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment ?: L10n.t("音频文件")
        var size = 0L
        runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        }
        return Pair(name, size)
    }

    private object OemHelperSafe {
        fun inputLabel(context: Context): String =
            io.github.yutils.suishengji.core.util.OemHelper.inputDeviceSummary(context)
    }
    init {
        // Native crash self-healing check
        val interrupted = settings.consumeInterruptedNativeOp()
        if (interrupted.isNotEmpty()) {
            android.util.Log.w("SuiShengJiEngine", "Previous process ended during native op: $interrupted")
        }
        refreshModelPacksSync()
        ioScope.launch {
            repo.seedDefaultsIfNeeded()
            repo.purgeExpiredTrash(30)
            recoverOrphanWavs()
            prepareBundledModels(false)
        }
    }

}

/** 纯逻辑规则：实时录音时长 <= 2 秒不保存（按实际写入 WAV 的录音时长计算，不含暂停时间） */
object LiveRecordingRules {
    const val MIN_SAVE_DURATION_MS = 2_000L

    fun shouldDiscard(durationMs: Long): Boolean = durationMs <= MIN_SAVE_DURATION_MS
}
