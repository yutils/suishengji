package io.github.yutils.suishengji

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import io.github.yutils.suishengji.core.asr.ContextBias
import io.github.yutils.suishengji.core.util.OemHelper
import io.github.yutils.suishengji.service.RecordingService
import io.github.yutils.suishengji.ui.components.*
import io.github.yutils.suishengji.ui.screens.*
import io.github.yutils.suishengji.ui.theme.LocalContainer
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import io.github.yutils.suishengji.ui.theme.SuiShengJiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.yutils.suishengji.core.i18n.L10n

class MainActivity : ComponentActivity() {

    private val container by lazy { (application as SuiShengJiApp).container }
    internal val isLockedState = mutableStateOf(false)
    internal val pendingIntentState = mutableStateOf<Intent?>(null)
    internal val privacyDialogVisible = mutableStateOf(false)
    private val pendingLiveRequest = mutableStateOf<Triple<String, String, ContextBias>?>(null)
    internal val showMicRationale = mutableStateOf(false)

    private var biometricCancel: CancellationSignal? = null
    @Volatile private var authInProgress = false

    private val keyguardLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        authInProgress = false
        if (result.resultCode == Activity.RESULT_OK) {
            isLockedState.value = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = if (getSharedPreferences("suishengji_settings", MODE_PRIVATE).getBoolean("lock_portrait", true))
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        enableEdgeToEdge()
        registerAppShortcuts()

        val s = container.settingsStore.settings.value
        isLockedState.value = s.appLockEnabled
        val needsPrivacy = s.privacyStatus == "UNSET" || (s.privacyStatus == "AGREED" && s.privacyVersion < container.adManager.policyVersion)
        privacyDialogVisible.value = needsPrivacy
        pendingIntentState.value = intent

        setContent {
            SuiShengJiAppRoot(
                activity = this,
                onLaunchKeyguard = { launchKeyguardUnlock() }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingIntentState.value = intent
    }

    override fun onPause() {
        super.onPause()
        if (isLockedState.value == false) {
            container.settingsStore.lastBackgroundAt = System.currentTimeMillis()
        }
    }

    override fun onResume() {
        super.onResume()
        val s = container.settingsStore.settings.value
        if (s.appLockEnabled && !isLockedState.value) {
            val bgMs = System.currentTimeMillis() - container.settingsStore.lastBackgroundAt
            if (bgMs > 5 * 60 * 1000L) {
                isLockedState.value = true
            }
        }
        if (isLockedState.value) requestBiometricUnlock()
    }

    override fun onDestroy() {
        biometricCancel?.cancel()
        super.onDestroy()
    }


    fun requestBiometricUnlock() {
        if (authInProgress) return
        authInProgress = true
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                biometricCancel?.cancel()
                val cs = CancellationSignal()
                biometricCancel = cs
                val executor = ContextCompat.getMainExecutor(this)
                val builder = BiometricPrompt.Builder(this)
                    .setTitle(L10n.t("解锁随声记"))
                    .setSubtitle(L10n.t("验证身份以查看你的本地转写记录"))
                    .setNegativeButton(L10n.t("取消"), ContextCompat.getMainExecutor(this)) { _, _ ->
                        authInProgress = false
                    }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    builder.setDeviceCredentialAllowed(true)
                }
                val prompt = builder.build()
                prompt.authenticate(cs, executor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        authInProgress = false
                        isLockedState.value = false
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        authInProgress = false
                    }
                })
            } else {
                launchKeyguardUnlock()
            }
        } catch (t: Throwable) {
            authInProgress = false
            launchKeyguardUnlock()
        }
    }

    private fun launchKeyguardUnlock() {
        if (authInProgress && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            // allow retry after launcher returns
        }
        authInProgress = true
        runCatching {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
            val intent = km.createConfirmDeviceCredentialIntent(L10n.t("解锁随声记"), L10n.t("请输入锁屏密码以查看本地转写记录"))
            if (intent != null) {
                keyguardLauncher.launch(intent)
            } else {
                // Device has no secure lockscreen -> cannot provide meaningful lock, unlock session
                authInProgress = false
                isLockedState.value = false
            }
        }.onFailure {
            authInProgress = false
            isLockedState.value = false
        }
    }

    fun startLiveFlow(scene: String, lang: String, bias: ContextBias) {
        if (!container.coordinator.modelSetup.value.ready) {
            container.coordinator.lastNotice.value = L10n.t("本地模型正在准备中，请稍候几秒")
            return
        }
        if (isLockedState.value) requestBiometricUnlock()

        val micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!micGranted) {
            pendingLiveRequest.value = Triple(scene, lang, bias)
            showMicRationale.value = true
            return
        }
        // Ensure previous finished session UI state is cleared
        container.coordinator.consumeLiveSessionUiReset()
        val countdown = container.settingsStore.settings.value.countdownSec
        activityScopeLaunchDelayed(countdown) {
            RecordingService.launch(this, scene, lang, bias)
        }
    }

    private var pendingStartRunnable: (() -> Unit)? = null

    private fun activityScopeLaunchDelayed(seconds: Int, block: () -> Unit) {
        if (seconds <= 0) {
            block()
        } else {
            pendingStartRunnable = block
            // Simple delayed execution on main handler
            android.os.Handler(mainLooper).postDelayed({
                val b = pendingStartRunnable
                pendingStartRunnable = null
                b?.invoke()
            }, seconds * 1000L)
        }
    }

    fun launchMicPermissionRequest() {
        micRequestLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    private val micRequestLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        showMicRationale.value = false
        val triple = pendingLiveRequest.value
        pendingLiveRequest.value = null
        if (granted && triple != null) {
            container.coordinator.consumeLiveSessionUiReset()
            val countdown = container.settingsStore.settings.value.countdownSec
            activityScopeLaunchDelayed(countdown) {
                RecordingService.launch(this, triple.first, triple.second, triple.third)
            }
        }
    }

    private fun registerAppShortcuts() {
        runCatching {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
            val sm = getSystemService(ShortcutManager::class.java) ?: return
            val list = listOf(
                Triple("record_now", L10n.t("一键离线转写"), Intent(this, MainActivity::class.java).apply { action = "io.github.yutils.suishengji.action.QUICK_RECORD" }),
                Triple("import_audio", L10n.t("导入音频文件"), Intent(this, MainActivity::class.java).apply { action = "io.github.yutils.suishengji.action.OPEN_IMPORT" }),
                Triple("invite_friend", L10n.t("分享随声记"), Intent(this, MainActivity::class.java).apply { action = "io.github.yutils.suishengji.action.OPEN_INVITE" })
            ).map { (id, label, i) ->
                ShortcutInfo.Builder(this, id).setShortLabel(label).setLongLabel(label).setIntent(i).setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher)).build()
            }
            sm.dynamicShortcuts = list
        }
    }
}

@Composable
private fun SuiShengJiAppRoot(activity: MainActivity, onLaunchKeyguard: () -> Unit) {
    val container = LocalContainerHolder.get(activity)
    val context = activity
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState()

    // Apply portrait lock immediately and whenever user toggles it in settings
    LaunchedEffect(settings.lockPortrait) {
        activity.requestedOrientation = if (settings.lockPortrait)
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    val navigator = remember { AppNavigator("home") }
    val bridge = remember { UiBridge() }
    val snackbarHostState = remember { SnackbarHostState() }

    val notify: (String) -> Unit = remember {
        { msg ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(msg, withDismissAction = true)
            }
        }
    }

    // Keep status bar icon colors matching in-app dark/light theme (not just system theme)
    val darkUi = when (settings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> androidx.compose.foundation.isSystemInDarkTheme()
    }
    SideEffect {
        val controller = androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.isAppearanceLightStatusBars = !darkUi
        controller.isAppearanceLightNavigationBars = !darkUi
    }

    val startLiveAction: (String, String, ContextBias) -> Unit = remember(activity) {
        { scene, lang, bias ->
            navigator.push("live")
            activity.startLiveFlow(scene, lang, bias)
        }
    }

    // Global event intents from widget / shortcuts / share / deep links
    val pendingIntent by activityPendingIntentState(activity)
    val modelSetup by container.coordinator.modelSetup.collectAsState()
    val privacyVisible by activity.privacyDialogState()

    LaunchedEffect(pendingIntent, modelSetup.ready, settings.privacyStatus) {
        val pi = pendingIntent ?: return@LaunchedEffect
        when (pi.action) {
            "io.github.yutils.suishengji.action.QUICK_RECORD" -> {
                if (settings.privacyStatus == "UNSET") return@LaunchedEffect
                if (!modelSetup.ready) return@LaunchedEffect // keep pending until model ready
                activity.clearPendingIntent()
                navigator.push("live")
                activity.startLiveFlow("general", settings.defaultLang, ContextBias())
            }
            "open_live" -> Unit // handled below via extra flag
        }
        when {
            pi.getStringExtra("open_route") != null -> {
                val r = pi.getStringExtra("open_route")!!
                activity.clearPendingIntent()
                if (r in setOf("home", "history", "stats", "invite", "mine")) navigator.openTab(r)
                else navigator.push(r)
            }
            pi.getStringExtra("open_detail_id") != null -> {
                val detailId = pi.getStringExtra("open_detail_id")!!
                activity.clearPendingIntent()
                navigator.push("detail:$detailId")
            }
            pi.getBooleanExtra("open_live", false) -> {
                activity.clearPendingIntent()
                if (navigator.pushed.lastOrNull() != "live") navigator.push("live")
            }
            pi.action == "io.github.yutils.suishengji.action.OPEN_IMPORT" -> {
                activity.clearPendingIntent()
                navigator.push("import")
            }
            pi.action == "io.github.yutils.suishengji.action.OPEN_INVITE" -> {
                activity.clearPendingIntent()
                navigator.openTab("invite")
            }
            pi.action == Intent.ACTION_SEND || (pi.action == Intent.ACTION_VIEW && isAudioContent(pi)) -> {
                val uris = extractUrisFromIntent(pi)
                if (uris.isNotEmpty()) {
                    activity.clearPendingIntent()
                    container.coordinator.enqueueImportUris(uris, settings.defaultLang, autoLang = false, scene = "general", bias = ContextBias())
                    if (modelSetup.ready) container.coordinator.startImportQueue()
                    navigator.push("import")
                    notify(L10n.t("收到 {0} 个音频文件，已加入本地转写队列", uris.size))
                } else activity.clearPendingIntent()
            }
            pi.action == Intent.ACTION_VIEW && pi.data != null && (pi.data!!.scheme == "suishengji" || pi.data!!.scheme == "suishengji") -> {
                activity.clearPendingIntent()
                if (pi.data?.host == "invite" || pi.data?.host == "share") navigator.openTab("invite")
            }
            else -> {
                activity.clearPendingIntent()
            }
        }
    }

    // Retry auto-start import when model becomes ready (shared intent queued before ready)
    LaunchedEffect(modelSetup.ready) {
        if (modelSetup.ready) {
            val waitingJobs = container.coordinator.importJobs.value.any { it.status == "WAITING" }
            // Only auto-run if queued from an external share (flag not needed for manual add inside import page; handled above immediately when ready)
        }
    }

    val effectiveUiLang = io.github.yutils.suishengji.core.i18n.L10n.resolveTag(settings.uiLang)
    io.github.yutils.suishengji.core.i18n.L10n.setLanguageSync(effectiveUiLang)

    SuiShengJiTheme(settings) {
        val appUpdater = rememberAppUpdateController()
        CompositionLocalProvider(
            LocalContainer provides container,
            LocalNavigator provides navigator,
            LocalUiBridge provides bridge,
            LocalNotifier provides notify,
            LocalStartLive provides startLiveAction,
            LocalAppUpdater provides appUpdater
        ) {
          Box(modifier = Modifier.fillMaxSize()) {
            key(effectiveUiLang) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val wideRail = maxWidth >= 600.dp

                    // Handle Android back at root & pushed levels
                    BackHandler(enabled = navigator.pushed.isNotEmpty()) {
                        navigator.pop()
                    }
                    BackHandler(enabled = navigator.pushed.isEmpty() && navigator.selectedTab.value != "home") {
                        navigator.selectedTab.value = "home"
                    }

                    if (navigator.pushed.isNotEmpty()) {
                        val route = navigator.pushed.last()
                        PushedRoute(
                            route = route,
                            navigator = navigator,
                            activity = activity,
                            onStartLive = { s, l, b -> startLiveAction(s, l, b) }
                        )
                    } else {
                        val tabContent: @Composable () -> Unit = {
                            Box(modifier = Modifier.fillMaxSize()) {
                                when (navigator.selectedTab.value) {
                                    "home" -> HomeScreen()
                                    "history" -> HistoryScreen()
                                    "stats" -> DataScreen()
                                    "invite" -> InviteScreen()
                                    else -> MineScreen()
                                }
                            }
                        }

                        if (wideRail) {
                            Row(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                AppNavigationRail(
                                    selected = navigator.selectedTab.value,
                                    onSelect = { navigator.openTab(it) },
                                    modifier = Modifier.statusBarsPadding().navigationBarsPadding()
                                )
                                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) { tabContent() }
                            }
                        } else {
                            Scaffold(
                                modifier = Modifier.fillMaxSize(),
                                containerColor = MaterialTheme.colorScheme.background,
                                bottomBar = {
                                    AppBottomBar(selected = navigator.selectedTab.value, onSelect = { navigator.openTab(it) })
                                }
                            ) { innerPadding ->
                                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) { tabContent() }
                            }
                        }
                    }

                    // Snackbar overlay above bottom bars
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (navigator.pushed.isEmpty() && !wideRail) 92.dp else 20.dp).padding(horizontal = 16.dp),
                        snackbar = { data ->
                            Snackbar(snackbarData = data, shape = RoundedCornerShape(14.dp))
                        }
                    )
                }

                // Mic permission rationale dialog
                if (activity.micRationaleVisible().value) {
                    AlertDialog(
                        onDismissRequest = { activity.dismissMicRationale() },
                        title = { Text(L10n.t("需要麦克风权限才能听清你说话")) },
                        text = {
                            Text(L10n.t("随声记会把麦克风音频直接送入本机 TinyASR 引擎，完全离线处理，不上传任何云端。\n\n如果拒绝授权，你仍然可以正常导入音频文件进行转写。"))
                        },
                        confirmButton = {
                            Button(onClick = {
                                activity.dismissMicRationale()
                                activity.launchMicPermissionRequest()
                            }) { Text(L10n.t("授权麦克风并录音")) }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                activity.dismissMicRationale()
                                if (navigator.pushed.lastOrNull() == "live") navigator.pop()
                            }) { Text(L10n.t("暂不录音")) }
                        }
                    )
                }

                // Privacy gate dialog
                if (privacyVisible || bridge.reopenPrivacyDialog.value) {
                    PrivacyGateDialog(
                        reopenMode = !privacyVisible && bridge.reopenPrivacyDialog.value,
                        onCloseReopen = { bridge.reopenPrivacyDialog.value = false },
                        onPrivacyResolved = {
                            activity.privacyDialogState().let { st ->
                                if (st is androidx.compose.runtime.MutableState<*>) {
                                    @Suppress("UNCHECKED_CAST")
                                    (st as androidx.compose.runtime.MutableState<Boolean>).value = false
                                }
                            }
                            bridge.reopenPrivacyDialog.value = false
                        }
                    )
                }

                // App lock full screen mask (opaque, drawn last over everything)
                if (activity.lockedState().value) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(
                            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(modifier = Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                                Icon(AppIcons.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
                            }
                            Spacer(Modifier.height(20.dp))
                            Text(L10n.t("随声记已锁定"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text(L10n.t("你的离线会议与转写内容已被本地应用锁保护"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(26.dp))
                            Button(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) activity.requestBiometricUnlock()
                                    else onLaunchKeyguard()
                                },
                                modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)
                            ) { Text(L10n.t("验证身份解锁")) }
                            Spacer(Modifier.height(10.dp))
                            TextButton(onClick = { activity.finishAffinity() }) { Text(L10n.t("退出应用")) }
                        }
                    }
                }
            }
            }
        }
                AppUpdateOverlay(appUpdater)
            AutoUpdateTrigger(
                enabled = !privacyVisible && !bridge.reopenPrivacyDialog.value,
                controller = appUpdater
            )
          }
}
}

// Small helpers to read private Activity Compose state without exposing mutable internals broadly
private object LocalContainerHolder {
    fun get(activity: MainActivity): AppContainer = (activity.application as SuiShengJiApp).container
}

@Composable private fun activityPendingIntentState(activity: MainActivity): State<Intent?> =
    remember(activity) { activity.pendingIntentPublic() }

private fun MainActivity.pendingIntentPublic(): MutableState<Intent?> = pendingIntentState

private fun MainActivity.clearPendingIntent() { pendingIntentState.value = null }

private fun MainActivity.privacyDialogState(): State<Boolean> = privacyDialogVisible

private fun MainActivity.micRationaleVisible(): MutableState<Boolean> = showMicRationale

private fun MainActivity.dismissMicRationale() { showMicRationale.value = false }

private fun MainActivity.lockedState(): MutableState<Boolean> = isLockedState

private fun isAudioContent(pi: Intent): Boolean {
    val mime = pi.type
    if (mime != null && mime.startsWith("audio/")) return true
    val p = pi.data?.path?.lowercase() ?: return false
    return listOf(".mp3", ".wav", ".m4a", ".aac", ".flac", ".ogg", ".opus", ".3gp", ".amr", ".wma").any { p.endsWith(it) }
}

private fun extractUrisFromIntent(pi: Intent): List<Uri> {
    val out = ArrayList<Uri>()
    val clip = pi.clipData
    if (clip != null) {
        for (i in 0 until clip.itemCount) clip.getItemAt(i)?.uri?.let { out.add(it) }
    }
    if (Build.VERSION.SDK_INT >= 33) {
        pi.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.let { out.add(it) }
    } else {
        @Suppress("DEPRECATION")
        pi.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { out.add(it) }
    }
    if (pi.action == Intent.ACTION_VIEW && pi.data != null && out.isEmpty()) out.add(pi.data!!)
    return out.distinct()
}

@Composable
private fun PushedRoute(route: String, navigator: AppNavigator, activity: MainActivity, onStartLive: (String, String, ContextBias) -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            route == "live" -> LiveScreen(
                onClose = { navigator.pop() },
                onOpenDetail = { id -> navigator.push("detail:$id") }
            )
            route == "import" -> ImportScreen(onOpenDetail = { id -> navigator.push("detail:$id") })
            route.startsWith("detail:") -> DetailScreen(
                recordId = route.substringAfter(":"),
                onBack = { navigator.pop() },
                onOpenPoster = { id -> navigator.push("poster:$id") }
            )
            route.startsWith("poster:") -> PosterEditorScreen(recordId = route.substringAfter(":"), onBack = { navigator.pop() })
            route == "invite_poster" -> PosterEditorScreen(recordId = null, onBack = { navigator.pop() })
            route == "models" -> ModelsScreen()
            route == "lexicon" -> LexiconScreen()
            route == "guide" -> DeviceGuideScreen()
            route == "settings" -> SettingsScreen()
            route == "about" -> AboutScreen()
            route.startsWith("legal:") -> LegalDocScreen(docKey = route.substringAfter(":"))
            route == "trash" -> HistoryScreen(trashInitial = true)
            route == "system_asr" -> SystemAsrScreen()
            else -> HomeScreen()
        }
    }
}

private data class TabItem(val key: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabItems: List<TabItem>
    get() = listOf(
    TabItem("home", L10n.t("转录"), AppIcons.Mic),
    TabItem("history", L10n.t("记录"), AppIcons.History),
    TabItem("stats", L10n.t("数据"), AppIcons.Chart),
    TabItem("invite", L10n.t("推荐"), AppIcons.Gift),
    TabItem("mine", L10n.t("我的"), AppIcons.User)
)

@Composable
private fun AppBottomBar(selected: String, onSelect: (String) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        tabItems.forEach { item ->
            NavigationBarItem(
                selected = selected == item.key,
                onClick = { onSelect(item.key) },
                icon = { Icon(item.icon, contentDescription = item.label, modifier = Modifier.size(23.dp)) },
                label = { Text(L10n.t(item.label), style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                alwaysShowLabel = true
            )
        }
    }
}

@Composable
private fun AppNavigationRail(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    NavigationRail(modifier = modifier, containerColor = MaterialTheme.colorScheme.surface) {
        Spacer(Modifier.height(8.dp))
        tabItems.forEach { item ->
            NavigationRailItem(
                selected = selected == item.key,
                onClick = { onSelect(item.key) },
                icon = { Icon(item.icon, contentDescription = item.label) },
                label = { Text(L10n.t(item.label), style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}

@Composable
private fun PrivacyGateDialog(reopenMode: Boolean, onCloseReopen: () -> Unit, onPrivacyResolved: () -> Unit) {
    val container = LocalContainer.current
    val notify = LocalNotifier.current
    var docView by remember { mutableStateOf<String?>(null) } // "privacy" or "agreement"
    val docContent by produceState(initialValue = L10n.t("正在加载全文…"), docView) {
        val v = docView
        if (v == null) value = ""
        else {
            val path = if (v == "privacy") "legal/privacy_policy.txt" else "legal/user_agreement.txt"
            value = runCatching { container.context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrDefault(L10n.t("读取失败"))
        }
    }

    Dialog(
        onDismissRequest = { if (reopenMode) onCloseReopen() },
        properties = DialogProperties(dismissOnBackPress = reopenMode, dismissOnClickOutside = reopenMode, usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (docView != null) {
                        IconButton(onClick = { docView = null }) { Icon(AppIcons.ChevronLeft, L10n.t("返回")) }
                    }
                    Text(
                        when (docView) { "privacy" -> L10n.t("隐私政策全文"); "agreement" -> L10n.t("用户协议全文"); else -> if (reopenMode) L10n.t("隐私与授权管理") else L10n.t("欢迎使用随声记") },
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
                    )
                    if (reopenMode) {
                        TextButton(onClick = onCloseReopen) { Text(L10n.t("关闭")) }
                    }
                }

                if (docView != null) {
                    SelectionContainer(modifier = Modifier.fillMaxSize()) {
                        Text(docContent, fontSize = 14.sp, lineHeight = 22.sp, modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp))
                    }
                } else {
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Spacer(Modifier.height(4.dp))
                        Box(modifier = Modifier.size(58.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Wave, null, tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                        Text(L10n.t("把声音留在本机\n把文字交给时间"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, lineHeight = 32.sp)
                        Text(L10n.t("随声记是一款支持中文与英文的本地离线语音转文字工具。以下政策要点请你花 20 秒了解："), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        SectionCard(contentPadding = PaddingValues(14.dp)) {
                            PolicyPoint(L10n.t("① 音频和文字默认不出手机"), L10n.t("实时录音、二遍精修、导入识别与洞察抽取全部在你手机芯片上完成。我们不建用户账号，也不要求手机号登录。"))
                            PolicyPoint(L10n.t("② 权限少而透明"), L10n.t("仅在你点击录音时申请「麦克风」；后台录音使用前台服务通知，系统可见。不读取通讯录、位置、电话状态或应用列表，也不主动读取剪贴板。"))
                            PolicyPoint(L10n.t("③ 隐私授权与核心功能解耦"), L10n.t("点击「同意并继续」允许我们在未来需要时初始化合规广告（当前版本默认无第三方广告 SDK）。点击「暂不同意」广告永不加载，而所有离线转写、导入、导出与海报功能依然全部免费可用！"))
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { docView = "privacy" }, modifier = Modifier.weight(1f)) { Text(L10n.t("阅读《隐私政策》")) }
                            OutlinedButton(onClick = { docView = "agreement" }, modifier = Modifier.weight(1f)) { Text(L10n.t("阅读《用户协议》")) }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                container.settingsStore.setPrivacyStatus("AGREED", 1)
                                container.adManager.onPrivacyStateChanged()
                                onPrivacyResolved()
                                if (!reopenMode) notify(L10n.t("感谢信任！本地离线大脑已就绪"))
                            },
                            modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(15.dp)
                        ) { Text(L10n.t("同意并继续"), fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                        OutlinedButton(
                            onClick = {
                                container.settingsStore.setPrivacyStatus("DECLINED", 1)
                                onPrivacyResolved()
                                if (!reopenMode) notify(L10n.t("已切换为纯离线隐私模式（不加载任何广告），核心功能照常免费使用"))
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(15.dp)
                        ) { Text(L10n.t("暂不同意（仅使用离线功能）")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PolicyPoint(title: String, body: String) {
    Column(modifier = Modifier.padding(vertical = 5.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(3.dp))
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 19.sp)
    }
}
