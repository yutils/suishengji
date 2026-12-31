package io.github.yutils.suishengji.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yutils.suishengji.BuildConfig
import io.github.yutils.suishengji.core.i18n.L10n
import io.github.yutils.suishengji.core.update.AppReleaseInfo
import io.github.yutils.suishengji.core.update.AppUpdateManager
import io.github.yutils.suishengji.ui.theme.LocalContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

private object AutoUpdateGuard {
    val triggeredInThisProcess = AtomicBoolean(false)
}

class AppUpdateController(
    private val manager: AppUpdateManager,
    private val scope: CoroutineScope
) {
    companion object {
        @Volatile private var sharedInstance: AppUpdateController? = null

        /** Process-wide controller so downloads survive Activity recreation (fold/unfold, theme/language change). */
        fun getShared(context: android.content.Context): AppUpdateController {
            sharedInstance?.let { return it }
            return synchronized(this) {
                sharedInstance ?: AppUpdateController(
                    AppUpdateManager(context.applicationContext),
                    CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                ).also { sharedInstance = it }
            }
        }
    }

    var checkingManual by mutableStateOf(false)
        private set

    var pendingRelease by mutableStateOf<AppReleaseInfo?>(null)
        private set

    var downloading by mutableStateOf(false)
        private set

    var downloadProgress by mutableFloatStateOf(0f)
        private set

    var downloadedBytes by mutableLongStateOf(0L)
        private set

    var totalBytes by mutableLongStateOf(0L)
        private set

    /** Simple info dialog text (already-latest or manual network failure). */
    var infoMessage by mutableStateOf<String?>(null)

    /** Error message title/body for structured display */
    var infoDialog by mutableStateOf<Pair<String, String>?>(null)

    var downloadFailedDetail by mutableStateOf<String?>(null)
        private set

    private var downloadJob: Job? = null
    @Volatile private var cancelRequested = false
    private var readyApkFile: File? = null

    fun check(manual: Boolean) {
        if (checkingManual) return
        if (manual) {
            if (downloading) return
            infoDialog = null
            infoMessage = null
        }
        scope.launch {
            if (manual) checkingManual = true
            val result = manager.checkForUpdate()
            if (manual) checkingManual = false
            result.onSuccess { release ->
                if (release != null) {
                    pendingRelease = release
                } else if (manual) {
                    infoDialog = Pair(
                        L10n.t("检查更新"),
                        L10n.t("当前已是最新版本（v{0}）", BuildConfig.VERSION_NAME)
                    )
                }
            }.onFailure { e ->
                if (manual) {
                    val detail = e.message ?: L10n.t("未知网络错误")
                    when {
                        detail.contains("rate limit", ignoreCase = true) || detail.contains("频率超限") -> {
                            infoDialog = Pair(
                                L10n.t("GitHub 接口访问频率超限"),
                                L10n.t("当前网络或代理出口 IP 的 GitHub 共享访问额度已用完，请稍后重试或切换网络/代理节点。") + "\n\n" + L10n.t("错误详情：{0}", detail)
                            )
                        }
                        detail.contains("HTTP ") -> {
                            infoDialog = Pair(
                                L10n.t("检查更新失败"),
                                L10n.t("GitHub 返回了异常状态，请稍后重试或前往 GitHub Releases 页面查看。") + "\n\n" + L10n.t("错误详情：{0}", detail)
                            )
                        }
                        else -> {
                            infoDialog = Pair(
                                L10n.t("当前网络无法访问 GitHub"),
                                L10n.t("请检查网络连接、Wi-Fi/移动数据或代理设置是否正常，稍后重试。") + "\n\n" + L10n.t("错误详情：{0}", detail)
                            )
                        }
                    }
                }
                // 自动检查连接 GitHub 失败：静默处理，不弹任何提示
            }
        }
    }

    fun dismissPrompt() {
        if (downloading) {
            cancelDownload()
            return
        }
        downloadFailedDetail = null
        pendingRelease = null
        readyApkFile = null
    }

    fun cancelDownload() {
        cancelRequested = true
        downloadJob?.cancel()
        downloading = false
        readyApkFile = null
    }

    fun startUpdate() {
        val release = pendingRelease ?: return
        val asset = release.recommendedApk
        if (asset == null) {
            // Release 未附带 APK 附件 -> 跳转浏览器到 Release 页面下载
            manager.openReleasePage(release)
            pendingRelease = null
            return
        }
        if (downloading) return
        cancelRequested = false
        downloadFailedDetail = null
        downloading = true
        downloadProgress = 0f
        downloadedBytes = 0L
        totalBytes = asset.sizeBytes
        downloadJob = scope.launch {
            try {
                val file = manager.downloadApk(
                    asset = asset,
                    onProgress = { done, total ->
                        downloadedBytes = done
                        totalBytes = total
                        downloadProgress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                    },
                    isCancelled = { cancelRequested }
                )
                readyApkFile = file
                downloading = false
                tryInstallNow(file)
            } catch (t: kotlinx.coroutines.CancellationException) {
                downloading = false
            } catch (t: Throwable) {
                downloading = false
                if (!cancelRequested) {
                    // Keep pendingRelease set so the download-failed dialog can offer retry / browser download
                    downloadFailedDetail = t.message ?: L10n.t("未知网络错误")
                }
            }
        }
    }

    fun retryDownload() {
        downloadFailedDetail = null
        startUpdate()
    }

    fun openDownloadInBrowser() {
        val release = pendingRelease
        val url = release?.recommendedApk?.downloadUrl ?: release?.htmlUrl
        downloadFailedDetail = null
        pendingRelease = null
        if (url != null) {
            try {
                manager.openUrlInBrowser(url)
            } catch (_: Exception) {
                infoDialog = Pair(L10n.t("无法打开浏览器"), url)
            }
        }
    }

    /** Launches system installer directly; no in-app unknown-app permission prompt or settings redirect. */
    fun tryInstallNow(file: File? = readyApkFile) {
        val targetFile = file ?: return
        try {
            manager.launchPackageInstaller(targetFile)
            pendingRelease = null
            downloadFailedDetail = null
        } catch (e: Exception) {
            infoDialog = Pair(L10n.t("无法启动系统安装器"), e.message ?: "")
        }
    }
}

@Composable
fun rememberAppUpdateController(): AppUpdateController {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appContext = context.applicationContext
    return remember(appContext) { AppUpdateController.getShared(appContext) }
}

@Composable
fun AppUpdateOverlay(controller: AppUpdateController) {

    // 1) Manual checking progress dialog
    if (controller.checkingManual) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(L10n.t("正在检查更新…")) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(L10n.t("正在连接 GitHub 获取最新版本信息"), style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {}
        )
    }

    // 2) Info dialog (already latest / manual failure with GitHub unreachable)
    controller.infoDialog?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { controller.infoDialog = null },
            title = { Text(title, fontWeight = FontWeight.Bold) },
            text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { controller.infoDialog = null }) { Text(L10n.t("知道了")) } }
        )
    }

    // 3) New version prompt / download progress / install permission prompt
    val release = controller.pendingRelease
    if (release != null) {
        when {
            controller.downloading -> {
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text(L10n.t("正在下载新版本 {0}", release.displayVersion), fontWeight = FontWeight.Bold) },
                    text = {
                        Column {
                            LinearProgressIndicator(
                                progress = { controller.downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(8.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            val pct = (controller.downloadProgress * 100).toInt()
                            val doneMb = controller.downloadedBytes / (1024.0 * 1024.0)
                            val totalMb = controller.totalBytes / (1024.0 * 1024.0)
                            val sizeText = if (controller.totalBytes > 0)
                                L10n.t("{0}%（{1} / {2} MB）", pct, String.format("%.1f", doneMb), String.format("%.1f", totalMb))
                            else L10n.t("已下载 {0} MB", String.format("%.1f", doneMb))
                            Text(sizeText, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(L10n.t("下载完成后将自动调起系统安装界面"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { controller.cancelDownload() }) {
                            Text(L10n.t("取消下载"), color = MaterialTheme.colorScheme.error)
                        }
                    }
                )
            }

            controller.downloadFailedDetail != null -> {
                AlertDialog(
                    onDismissRequest = { controller.dismissPrompt() },
                    title = { Text(L10n.t("下载安装包失败"), fontWeight = FontWeight.Bold) },
                    text = {
                        Column {
                            Text(
                                L10n.t("已自动断点重试仍未能下完。可点击「重试」继续下载（已下载部分会保留续传），或用浏览器下载。"),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                L10n.t("错误详情：{0}", controller.downloadFailedDetail ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        Button(onClick = { controller.retryDownload() }) { Text(L10n.t("重试")) }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = { controller.openDownloadInBrowser() }) { Text(L10n.t("浏览器下载")) }
                            TextButton(onClick = { controller.dismissPrompt() }) { Text(L10n.t("取消")) }
                        }
                    }
                )
            }

            else -> {
                AlertDialog(
                    onDismissRequest = { controller.dismissPrompt() },
                    title = { Text(L10n.t("发现新版本 {0}", release.displayVersion), fontWeight = FontWeight.Bold) },
                    text = {
                        val notesScrollState = rememberScrollState()
                        val notesText = if (release.notes.isBlank()) L10n.t("GitHub 已发布新版本，欢迎升级体验最新功能。") else release.notes.take(8000)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(L10n.t("当前版本：v{0}", BuildConfig.VERSION_NAME), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val asset = release.recommendedApk
                            if (asset != null && asset.sizeBytes > 0) {
                                Text(L10n.t("安装包大小：约 {0} MB", String.format("%.1f", asset.sizeBytes / (1024.0 * 1024.0))), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(L10n.t("更新内容"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            // Fixed max-height viewport with its own vertical scrollbar (title above stays pinned)
                            Box(modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp)
                                        .verticalScroll(notesScrollState)
                                        .padding(end = 10.dp)
                                ) {
                                    Text(notesText, style = MaterialTheme.typography.bodySmall, lineHeight = 19.sp)
                                }
                                if (notesScrollState.maxValue > 0) {
                                    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    val thumbColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                    Canvas(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .fillMaxHeight()
                                            .width(4.dp)
                                    ) {
                                        val h = size.height
                                        val maxScroll = notesScrollState.maxValue.toFloat().coerceAtLeast(1f)
                                        val ratio = (h / (h + maxScroll)).coerceIn(0.12f, 1f)
                                        val thumbH = h * ratio
                                        val top = (h - thumbH) * (notesScrollState.value / maxScroll).coerceIn(0f, 1f)
                                        drawRoundRect(color = trackColor, size = Size(size.width, h), cornerRadius = CornerRadius(6f, 6f))
                                        drawRoundRect(
                                            color = thumbColor,
                                            topLeft = Offset(0f, top),
                                            size = Size(size.width, thumbH),
                                            cornerRadius = CornerRadius(6f, 6f)
                                        )
                                    }
                                }
                            }
                            if (asset == null) {
                                Spacer(Modifier.height(8.dp))
                                Text(L10n.t("该版本未附带 APK 安装包附件，点击「前往 GitHub 下载」将打开浏览器进入发布页面。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    },
                    confirmButton = {
                        Button(onClick = { controller.startUpdate() }) {
                            Text(if (release.recommendedApk != null) L10n.t("立即更新") else L10n.t("前往 GitHub 下载"))
                        }
                    },
                    dismissButton = {
                        OutlinedButton(onClick = { controller.dismissPrompt() }) {
                            Text(L10n.t("暂不升级"))
                        }
                    }
                )
            }
        }
    }
}

/** Shared helpers for startup silent auto-update check. */
@Composable
fun AutoUpdateTrigger(enabled: Boolean, controller: AppUpdateController) {
    LaunchedEffect(enabled) {
        if (enabled && AutoUpdateGuard.triggeredInThisProcess.compareAndSet(false, true)) {
            kotlinx.coroutines.delay(3500) // let first screen and model prep settle first
            controller.check(manual = false)
        }
    }
}
