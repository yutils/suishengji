package io.github.yutils.suishengji.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.yutils.suishengji.BuildConfig
import io.github.yutils.suishengji.core.i18n.L10n
import io.github.yutils.suishengji.core.update.AppReleaseInfo
import io.github.yutils.suishengji.core.update.AppUpdateManager
import io.github.yutils.suishengji.ui.theme.LocalContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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

    var needInstallPermission by mutableStateOf(false)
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
                    needInstallPermission = false
                } else if (manual) {
                    infoDialog = Pair(
                        L10n.t("检查更新"),
                        L10n.t("当前已是最新版本（v{0}）", BuildConfig.VERSION_NAME)
                    )
                }
            }.onFailure { e ->
                if (manual) {
                    val detail = e.message ?: L10n.t("未知网络错误")
                    infoDialog = Pair(
                        L10n.t("当前网络无法访问 GitHub"),
                        L10n.t("请检查网络连接、Wi-Fi/移动数据或代理设置是否正常，稍后重试。") + "\n\n" + L10n.t("错误详情：{0}", detail)
                    )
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
        pendingRelease = null
        needInstallPermission = false
        readyApkFile = null
    }

    fun cancelDownload() {
        cancelRequested = true
        downloadJob?.cancel()
        downloading = false
        needInstallPermission = false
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
                    pendingRelease = null
                    infoDialog = Pair(
                        L10n.t("下载安装包失败"),
                        L10n.t("无法从 GitHub 下载新版本安装包，请检查网络或前往浏览器下载。") + "\n\n" + L10n.t("错误详情：{0}", t.message ?: "")
                    )
                }
            }
        }
    }

    fun tryInstallNow(file: File? = readyApkFile) {
        val targetFile = file ?: return
        if (manager.canRequestInstall()) {
            try {
                manager.launchPackageInstaller(targetFile)
                // Close dialogs; system package installer takes over
                pendingRelease = null
                needInstallPermission = false
            } catch (e: Exception) {
                infoDialog = Pair(L10n.t("无法启动系统安装器"), e.message ?: "")
            }
        } else {
            needInstallPermission = true
        }
    }

    fun openInstallSettings() {
        try {
            manager.openInstallPermissionSettings()
        } catch (e: Exception) {
            infoDialog = Pair(L10n.t("请手动开启安装权限"), L10n.t("请在系统设置中允许本应用安装未知来源应用。"))
        }
    }

    fun onHostResume() {
        // When user returns from system "Install unknown apps" settings, auto-continue installation if granted
        if (needInstallPermission && readyApkFile != null && manager.canRequestInstall()) {
            tryInstallNow(readyApkFile!!)
        }
    }
}

@Composable
fun rememberAppUpdateController(): AppUpdateController {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(context.applicationContext) { AppUpdateController(AppUpdateManager(context.applicationContext), scope) }
    // Keep scope reference fresh
    LaunchedEffect(scope, controller) { /* scope is stable across recompositions */ }
    return controller
}

@Composable
fun AppUpdateOverlay(controller: AppUpdateController) {
    val lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) controller.onHostResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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

            controller.needInstallPermission -> {
                AlertDialog(
                    onDismissRequest = { controller.dismissPrompt() },
                    title = { Text(L10n.t("需要安装应用权限"), fontWeight = FontWeight.Bold) },
                    text = {
                        Text(
                            L10n.t("Android 系统要求先允许「安装未知应用」才能升级。点击「去开启权限」，在系统页面中允许「随声记」，返回后自动继续安装。"),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    confirmButton = {
                        Button(onClick = { controller.openInstallSettings() }) { Text(L10n.t("去开启权限")) }
                    },
                    dismissButton = {
                        OutlinedButton(onClick = { controller.dismissPrompt() }) { Text(L10n.t("暂不升级")) }
                    }
                )
            }

            else -> {
                AlertDialog(
                    onDismissRequest = { controller.dismissPrompt() },
                    title = { Text(L10n.t("发现新版本 {0}", release.displayVersion), fontWeight = FontWeight.Bold) },
                    text = {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            Text(L10n.t("当前版本：v{0}", BuildConfig.VERSION_NAME), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val asset = release.recommendedApk
                            if (asset != null && asset.sizeBytes > 0) {
                                Text(L10n.t("安装包大小：约 {0} MB", String.format("%.1f", asset.sizeBytes / (1024.0 * 1024.0))), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(L10n.t("更新内容"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (release.notes.isBlank()) L10n.t("GitHub 已发布新版本，欢迎升级体验最新功能。") else release.notes.take(4000),
                                style = MaterialTheme.typography.bodySmall,
                            )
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
