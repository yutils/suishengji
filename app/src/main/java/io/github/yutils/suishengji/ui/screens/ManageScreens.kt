package io.github.yutils.suishengji.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yutils.suishengji.BuildConfig
import io.github.yutils.suishengji.core.asr.ContextBias
import io.github.yutils.suishengji.core.data.LexiconPack
import io.github.yutils.suishengji.core.data.ReplaceRule
import io.github.yutils.suishengji.core.data.Scenes
import io.github.yutils.suishengji.core.util.FormatUtils
import io.github.yutils.suishengji.core.util.OemHelper
import io.github.yutils.suishengji.ui.components.*
import io.github.yutils.suishengji.ui.theme.LocalContainer
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import io.github.yutils.suishengji.ui.components.LocalUiBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import io.github.yutils.suishengji.core.i18n.L10n

@Composable
fun MineScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val modelSetup by container.coordinator.modelSetup.collectAsState()
    val modelInfo by container.coordinator.modelInfo.collectAsState()
    val settings by container.settingsStore.settings.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(modifier = Modifier.statusBarsPadding().padding(start = 4.dp, top = 12.dp, bottom = 4.dp)) {
                Text(L10n.t("我的与设置"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(L10n.t("无需账号 · 所有数据只属于这台设备"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                        Icon(AppIcons.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            when (settings.privacyStatus) {
                                "AGREED" -> L10n.t("隐私政策已同意（离线优先）")
                                "DECLINED" -> L10n.t("未授权广告联网（纯离线运行中）")
                                else -> L10n.t("未设置隐私授权")
                            },
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            L10n.t("开源免费版 · 核心识别 100% 本地离线 · 无广告 SDK"),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            SectionCard(contentPadding = PaddingValues(6.dp)) {
                MenuRow(L10n.t("模型管理与扩展包"), L10n.t("当前：{0} · {1}", if (modelInfo.loaded) modelInfo.packName else L10n.t("按需加载"), L10n.t(if (modelSetup.ready) L10n.t("已就绪") else L10n.t("准备中"))), AppIcons.Globe) { nav.push("models") }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("热词词库与错词替换表"), L10n.t("给模型喂人名/术语偏置 + 识别后自动纠错"), AppIcons.Sparkles) { nav.push("lexicon") }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("识别、外观与隐私设置"), L10n.t("语言、二遍精修、低功耗、主题色、应用锁"), AppIcons.Settings) { nav.push("settings") }
            }
        }

        item {
            SectionCard(contentPadding = PaddingValues(6.dp)) {
                MenuRow(L10n.t("品牌机型保活助手"), L10n.t("{0} · 防止后台录音被杀", OemHelper.oemTitle()), AppIcons.Phone) { nav.push("guide") }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("系统语音输入引擎（实验性）"), L10n.t("让支持系统接口的键盘调用随声记离线听写"), AppIcons.Mic) { nav.push("system_asr") }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("回收站"), L10n.t("30 天内可恢复误删文稿与音频"), AppIcons.Trash) { nav.push("trash") }
            }
        }

        item {
            SectionCard(contentPadding = PaddingValues(6.dp)) {
                MenuRow(L10n.t("关于、隐私政策与开源许可"), L10n.t("TinyASR Apache-2.0 · Silero MIT · 诊断与反馈"), AppIcons.Info) { nav.push("about") }
            }
        }
    }
}

@Composable
private fun MenuRow(title: String, subtitle: String? = null, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(L10n.t(title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(L10n.t(subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(6.dp))
        Icon(AppIcons.ChevronRight, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SwitchRow(title: String, desc: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(L10n.t(title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (desc != null) Text(L10n.t(desc), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChipSelectRow(title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(L10n.t(title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (k, l) ->
                FilterChip(selected = selected == k, onClick = { onSelect(k) }, label = { Text(L10n.t(l), style = MaterialTheme.typography.labelSmall, maxLines = 1) })
            }
        }
    }
}

@Composable
fun ModelsScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val notify = LocalNotifier.current
    val scope = rememberCoroutineScope()
    val modelSetup by container.coordinator.modelSetup.collectAsState()
    val modelInfo by container.coordinator.modelInfo.collectAsState()
    val packs by container.coordinator.modelPacks.collectAsState()
    val settings by container.settingsStore.settings.collectAsState()
    var importing by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                runCatching { container.coordinator.importModelPack(uri, switchAfter = false) }
                    .onSuccess { notify(it) }
                    .onFailure { notify(L10n.t("导入失败：{0}", it.message)) }
                importing = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(title = L10n.t("模型管理与扩展"), subtitle = L10n.t("内置中英双模型常驻缓存（最多 2 个），切换免重载"), onBack = { nav.pop() })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionCard {
                    Text(L10n.t("模型组件状态"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { modelSetup.progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
                    Spacer(Modifier.height(6.dp))
                    Text(modelSetup.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { scope.launch { container.coordinator.prepareBundledModels(true) } }, enabled = !modelSetup.preparing, modifier = Modifier.fillMaxWidth()) {
                        Icon(AppIcons.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L10n.t("重新校验并修复内置模型（SHA-256）"))
                    }
                }
            }

            item {
                SectionCard {
                    Text(L10n.t("当前常驻识别模型"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(if (modelInfo.loaded) modelInfo.packName else L10n.t("尚未加载到内存（开始录音时自动加载）"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                    Text(L10n.t("语言代码：{0}", if (modelInfo.languages.isEmpty()) "zh-Hans, zh-Hant" else modelInfo.languages.joinToString(", ")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(L10n.t("引擎 ABI v{0} · 上次加载 {1} ms · {2} 线程", modelInfo.abiVersion, modelInfo.loadCostMs, modelInfo.threads), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    runCatching { container.coordinator.ensureModelLoaded() }.onSuccess { notify(L10n.t("模型已加载就绪（{0}）", modelInfo.packName)) }.onFailure { notify(it.message ?: L10n.t("加载失败")) }
                                }
                            },
                            modifier = Modifier.weight(1f), enabled = modelSetup.ready && !modelInfo.loading
                        ) { Text(if (modelInfo.loading) L10n.t("加载中…") else L10n.t("立即加载模型")) }
                        OutlinedButton(onClick = { scope.launch { container.coordinator.unloadResidentModel(); notify(L10n.t("已释放常驻模型内存，下次使用自动加载")) } }, modifier = Modifier.weight(1f)) { Text(L10n.t("释放模型内存")) }
                    }
                }
            }

            item {
                SectionCard {
                    Text(L10n.t("tinypar 自动分段模型"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    SwitchRow(L10n.t("开启长文本智能分段"), L10n.t("模型大小约 791 KB，在 >300 字长文中自动插入合理换行"), settings.smartPara) { on ->
                        container.settingsStore.update { it.copy(smartPara = on) }
                        scope.launch { container.coordinator.refreshSmartParaSetting() }
                    }
                }
            }

            item {
                SectionCard {
                    Text(L10n.t("导入扩展语言包"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(L10n.t("如果你需要粤语（yue.tzf，压缩包约 37.9 MiB）或纯英语整段音频识别，可手动导入对应 TinyASR `.tzf` 或 `.tzf.gz` 包。导入后选择对应语言会自动加载该包，并在导入多文件时开启 tinylid 自动判种。请确认模型来源可靠且与 ABI v10 兼容。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        enabled = !importing && modelSetup.ready,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (importing) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(AppIcons.Plus, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (importing) L10n.t("正在校验并导入模型…") else L10n.t("导入 .tzf / .tzf.gz 模型包"))
                    }
                }
            }

            item { Text(L10n.t("已安装模型包（{0}）", packs.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp)) }

            items(packs, key = { it.path }) { p ->
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (p.isBuiltinZh) PillTag(L10n.t("内置中文包"), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        if (p.isBuiltinEn) PillTag(L10n.t("内置英文包"), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(L10n.t("{0} · 支持：{1}", FormatUtils.fileSize(p.sizeBytes), p.languages.joinToString(", ")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(L10n.t("在语言选择中选对应项即可调用"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!p.isBuiltinZh && !p.isBuiltinEn) {
                            TextButton(onClick = { scope.launch { container.coordinator.deleteImportedModel(p.path); notify(L10n.t("已删除扩展模型包")) } }) {
                                Text(L10n.t("删除包"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L10n.t("Native 崩溃安全模式"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Text(L10n.t("Rust 引擎采用 panic=abort 编译。本应用每次进入原生推理前会写入持久化标记；若连续多次异常退出未完成标记，会自动开启安全模式（单线程、关闭 tinypar、低 CPU 占用）保障可用性。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    if (settings.safeMode) {
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { container.coordinator.exitSafeMode() }, modifier = Modifier.fillMaxWidth()) { Text(L10n.t("当前处于安全模式 · 点击恢复正常模式")) }
                    }
                }
            }
        }
    }
}

@Composable
fun LexiconScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val notify = LocalNotifier.current
    val scope = rememberCoroutineScope()
    val revision by container.repo.revision.collectAsState()
    val settings by container.settingsStore.settings.collectAsState()

    var tab by remember { mutableStateOf("lexicon") }
    var packs by remember { mutableStateOf<List<LexiconPack>>(emptyList()) }
    var rules by remember { mutableStateOf<List<ReplaceRule>>(emptyList()) }
    var editPackInit by remember { mutableStateOf<LexiconPack?>(null) }
    var showPackDialog by remember { mutableStateOf(false) }
    var showRuleDialog by remember { mutableStateOf(false) }

    LaunchedEffect(revision) {
        packs = container.repo.listLexicons()
        rules = container.repo.listReplaceRules()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(title = L10n.t("热词词库与纠错"), subtitle = L10n.t("模型层偏置 + 文本层替换双层保障专有名词"), onBack = { nav.pop() })
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            SegmentedSwitch(listOf("lexicon" to L10n.t("热词词库（识别前）"), "rules" to L10n.t("错词替换表（识别后）")), tab, { tab = it })
            Spacer(Modifier.height(10.dp))

            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tab == "lexicon") {
                    item {
                        SectionCard {
                            Text(L10n.t("TinyASR 原生上下文偏置怎么用？"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(L10n.t("本模型 C API 内置 set_context 能力，权重天然分层：\n· 核心人名/专名 → title（内部权重 2.0）\n· 主题关键词/型号 → caption（内部权重 1.3）\n· 背景与补充描述 → description（内部权重 1.0）\n\n推荐 score 保持 1.2～1.8。点击「设为当前词库」后，后续录音与重精修自动套用；也可在重精修弹窗临时修改。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 20.sp)
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = { editPackInit = null; showPackDialog = true }, modifier = Modifier.fillMaxWidth()) {
                                Icon(AppIcons.Plus, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(L10n.t("新建场景词库包"))
                            }
                        }
                    }

                    items(packs, key = { it.id }) { p ->
                        SectionCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Switch(checked = p.isEnabled, onCheckedChange = { on -> scope.launch { container.repo.saveLexicon(p.copy(isEnabled = on)) } })
                            }
                            Text(
                                ("优先级分布：" + listOfNotNull(p.boundScene.takeIf { it.isNotBlank() }?.let { L10n.t("绑定场景「{0}」", Scenes.labelOf(it)) }, if (p.isEnabled && p.boundScene.isBlank()) L10n.t("当前全局默认启用") else null).joinToString(" · ").ifBlank { L10n.t("未启用（手动开启后生效）") }),
                                style = MaterialTheme.typography.labelSmall, color = if (p.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (p.titleWords.isNotBlank()) Text(L10n.t("核心词（title）：{0}", p.titleWords), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                            if (p.captionWords.isNotBlank()) Text(L10n.t("关键词（caption）：{0}", p.captionWords), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                            if (p.descriptionText.isNotBlank()) Text(L10n.t("背景（description）：{0}", p.descriptionText), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))

                            Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = {
                                    scope.launch {
                                        for (other in packs) {
                                            if (other.id != p.id && other.isEnabled) container.repo.saveLexicon(other.copy(isEnabled = false))
                                        }
                                        container.repo.saveLexicon(p.copy(isEnabled = true, boundScene = ""))
                                    }
                                    notify(L10n.t("已将「{0}」设为全局当前词库", p.name))
                                }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(L10n.t("设为当前词库"), style = MaterialTheme.typography.labelSmall) }
                                TextButton(onClick = { editPackInit = p; showPackDialog = true }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(L10n.t("编辑"), style = MaterialTheme.typography.labelSmall) }
                                Spacer(Modifier.weight(1f))
                                if (!p.isBuiltin) {
                                    TextButton(onClick = { scope.launch { container.repo.deleteLexicon(p.id) } }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                        Text(L10n.t("删除"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item {
                        SectionCard {
                            SwitchRow(L10n.t("精修后自动应用替换表"), L10n.t("默认关闭；开启后每次二遍精修/导入识别完成后自动替换已启用规则"), settings.autoApplyReplace) { on ->
                                container.settingsStore.update { it.copy(autoApplyReplace = on) }
                            }
                            Text(L10n.t("规则说明：为防误伤，「错误词」至少 2 个字符；英文替换支持大小写敏感开关。适用于模型偏置仍偶发写错的固定同音词。"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { showRuleDialog = true }, modifier = Modifier.fillMaxWidth()) {
                                Icon(AppIcons.Plus, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(L10n.t("添加纠错替换规则"))
                            }
                        }
                    }

                    if (rules.isEmpty()) {
                        item {
                            EmptyState(AppIcons.Edit, L10n.t("还没有纠错规则"), L10n.t("例如把识别总写错的「声绩」替换为「随声记」，或同事名字的正确写法。"))
                        }
                    } else {
                        items(rules, key = { it.id }) { r ->
                            SectionCard(contentPadding = PaddingValues(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(checked = r.enabled, onCheckedChange = { on -> scope.launch { container.repo.saveReplaceRule(r.copy(enabled = on)) } })
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${r.fromText}  →  ${r.toText}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        if (r.caseSensitive) Text(L10n.t("区分大小写"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { scope.launch { container.repo.deleteReplaceRule(r.id) } }) {
                                        Icon(AppIcons.Trash, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(19.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPackDialog) {
        LexiconEditDialog(
            initial = editPackInit,
            onSave = { saved ->
                scope.launch { container.repo.saveLexicon(saved) }
                showPackDialog = false
                notify(L10n.t("词库「{0}」已保存", saved.name))
            },
            onDismiss = { showPackDialog = false }
        )
    }
    if (showRuleDialog) {
        AlertDialog(
            onDismissRequest = { showRuleDialog = false },
            title = { Text(L10n.t("新增错词替换规则")) },
            text = {
                var from by remember { mutableStateOf("") }
                var to by remember { mutableStateOf("") }
                var cs by remember { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = from, onValueChange = { from = it }, label = { Text(L10n.t("识别错误的词（至少 2 字）")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = to, onValueChange = { to = it }, label = { Text(L10n.t("正确写法")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = cs, onCheckedChange = { cs = it })
                        Text(L10n.t("区分英文大小写"), style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = {
                            if (from.trim().length < 2) notify(L10n.t("错误词至少需要 2 个字符以防误伤"))
                            else {
                                scope.launch { container.repo.saveReplaceRule(ReplaceRule(fromText = from.trim(), toText = to.trim(), caseSensitive = cs, enabled = true)) }
                                showRuleDialog = false
                                notify(L10n.t("替换规则已添加"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(L10n.t("保存规则")) }
                }
            },
            confirmButton = {}, dismissButton = { TextButton(onClick = { showRuleDialog = false }) { Text(L10n.t("关闭")) } }
        )
    }
}

@Composable
private fun LexiconEditDialog(initial: LexiconPack?, onSave: (LexiconPack) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var titleW by remember { mutableStateOf(initial?.titleWords ?: "") }
    var capW by remember { mutableStateOf(initial?.captionWords ?: "") }
    var desc by remember { mutableStateOf(initial?.descriptionText ?: "") }
    var score by remember { mutableStateOf(initial?.score ?: 1.5f) }
    var sceneBind by remember { mutableStateOf(initial?.boundScene ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) L10n.t("新建词库包") else L10n.t("编辑词库包")) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(L10n.t("词库名称，如「产品部周会」")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = titleW, onValueChange = { titleW = it }, label = { Text(L10n.t("核心人名/专名（权重 2.0，最高优先）")) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                OutlinedTextField(value = capW, onValueChange = { capW = it }, label = { Text(L10n.t("主题词/型号/英文缩写（权重 1.3）")) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text(L10n.t("场景背景描述与补充词（权重 1.0）")) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                Text(L10n.t("偏置强度 score = {0}", String.format("%.2f", score)), style = MaterialTheme.typography.bodySmall)
                Slider(value = score, onValueChange = { score = it }, valueRange = 0.8f..2.5f, steps = 16)
                Text(L10n.t("绑定场景（留空=可设为全局通用）"), style = MaterialTheme.typography.labelSmall)
                FlowRowWrapScenes(sceneBind) { sceneBind = it }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) name = L10n.t("未命名词库")
                onSave(
                    LexiconPack(
                        id = initial?.id ?: java.util.UUID.randomUUID().toString(),
                        name = name.trim().ifBlank { L10n.t("未命名词库") },
                        isBuiltin = initial?.isBuiltin ?: false,
                        titleWords = titleW.trim(), captionWords = capW.trim(), descriptionText = desc.trim(),
                        score = score, isEnabled = initial?.isEnabled ?: true, boundScene = sceneBind
                    )
                )
            }) { Text(L10n.t("保存")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.t("取消")) } }
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FlowRowWrapScenes(selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterChip(selected = selected.isBlank(), onClick = { onSelect("") }, label = { Text(L10n.t("不绑定"), style = MaterialTheme.typography.labelSmall) })
        Scenes.ALL.forEach { s ->
            FilterChip(selected = selected == s.id, onClick = { onSelect(s.id) }, label = { Text(L10n.t(s.label), style = MaterialTheme.typography.labelSmall) })
        }
    }
}

@Composable
fun DeviceGuideScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val notify = LocalNotifier.current
    val context = container.context
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) { while (true) { delay(2000); tick++ } }

    val micGranted = remember(tick) { androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
    val notifGranted = remember(tick) { Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
    val batteryOk = remember(tick) { OemHelper.isIgnoringBatteryOptimization(context) }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(title = L10n.t("机型保活与兼容性助手"), onBack = { nav.pop() })
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard {
                Text(OemHelper.oemTitle(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Text("${Build.BRAND} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(L10n.t("架构 {0} · 内存 {1}", Build.SUPPORTED_ABIS.firstOrNull(), OemHelper.memorySummary(context)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (Build.MANUFACTURER.equals("huawei", true) || Build.BRAND.equals("huawei", true)) {
                    Text(L10n.t("提示：支持基于 AOSP 的 HarmonyOS 4.x 及更早版本；纯血鸿蒙 HarmonyOS NEXT 不支持安装 Android APK。"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 4.dp))
                }
            }

            SectionCard {
                Text(L10n.t("后台长录音保活设置（重要）"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(L10n.t("国产 ROM 对后台麦克风限制较严格。为了保证会议、课堂熄屏录音不中断，请按你品牌对应的建议检查以下 3 项："), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
                OemHelper.oemTips().forEachIndexed { i, tip ->
                    Row(modifier = Modifier.padding(vertical = 4.dp)) {
                        Box(modifier = Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(tip, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(onClick = { OemHelper.openAppDetails(context) }, modifier = Modifier.fillMaxWidth()) { Text(L10n.t("打开随声记「应用详情」设置")) }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { OemHelper.openBatteryOptimizationList(context) }, modifier = Modifier.fillMaxWidth()) { Text(L10n.t("打开系统「电池优化白名单」列表")) }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        val tried = listOf(
                            "xiaomi" to Intent("miui.intent.action.APP_PERM_EDITOR").apply { putExtra("package_name", context.packageName) },
                            "oppo" to Intent().setClassName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                            "vivo" to Intent().setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                            "huawei" to Intent().setClassName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
                        )
                        val oem = OemHelper.manufacturerLabel()
                        var opened = false
                        tried.firstOrNull { it.first == oem }?.let { openIntent ->
                            opened = OemHelper.safeStartIntent(context, openIntent.second)
                        }
                        if (!opened) {
                            OemHelper.openAppDetails(context)
                            notify(L10n.t("已打开应用详情页，请在「自启动/后台管理」中手动允许（部分机型无统一公开入口）"))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(L10n.t("尝试跳转自启动 / 后台启动管理")) }
            }

            SectionCard {
                Text(L10n.t("权限与环境状态"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                StatusCheckRow(L10n.t("麦克风权限 RECORD_AUDIO"), micGranted, if (micGranted) L10n.t("已授予") else L10n.t("未授予 · 去开启")) { OemHelper.openAppDetails(context) }
                StatusCheckRow(L10n.t("通知权限（后台状态提示）"), notifGranted, if (notifGranted) L10n.t("已允许") else L10n.t("未允许（不影响录音本身，建议开启）")) { OemHelper.openAppDetails(context) }
                StatusCheckRow(L10n.t("忽略电池优化（可选增强）"), batteryOk == true, when (batteryOk) { true -> L10n.t("已在白名单中") ; false -> L10n.t("未加入（建议按上方品牌步骤设置无限制）"); null -> L10n.t("系统未提供状态") }) { OemHelper.openBatteryOptimizationList(context) }
            }

            SectionCard {
                Text(L10n.t("我们刻意「不申请」的权限"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(L10n.t("通讯录、通话记录、短信、精确定位、外部存储读写、应用列表（QUERY_ALL_PACKAGES）、悬浮窗、相机。导入音频使用系统 SAF 文件选择器，分享与导出使用系统能力，全程最小权限。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun StatusCheckRow(label: String, ok: Boolean, statusText: String, onAction: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (ok) AppIcons.Check else AppIcons.Info, null, tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            Text(statusText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!ok) TextButton(onClick = onAction) { Text(L10n.t("去设置"), style = MaterialTheme.typography.labelSmall) }
    }
}

@Composable
fun SettingsScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val bridge = LocalUiBridge.current
    val notify = LocalNotifier.current
    val scope = rememberCoroutineScope()
    val context = container.context
    val settings by container.settingsStore.settings.collectAsState()
    var confirmClearAll by remember { mutableStateOf(false) }
    var clearConfirmText by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(title = L10n.t("偏好设置"), onBack = { nav.pop() })
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {

            SectionCard {
                Text(L10n.t("识别与二遍精修"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                ChipSelectRow(L10n.t("默认识别语言"), listOf("zh-Hans" to L10n.t("简体中文"), "zh-Hant" to L10n.t("繁體中文"), "en" to "English"), settings.defaultLang) { k -> container.settingsStore.update { it.copy(defaultLang = k) } }
                SwitchRow(L10n.t("停止后自动二遍精修"), L10n.t("先用流式初稿秒级保存，再后台跑全上下文 beam 搜索"), settings.autoRefine) { on -> container.settingsStore.update { it.copy(autoRefine = on) } }
                ChipSelectRow(L10n.t("精修 beam 宽度"), listOf("4" to L10n.t("精准 4"), "2" to L10n.t("均衡 2"), "1" to L10n.t("极速 1")), settings.refineBeam.toString()) { k -> container.settingsStore.update { it.copy(refineBeam = k.toInt()) } }
                ChipSelectRow(L10n.t("推理工作线程"), listOf("1" to L10n.t("1 线程（最省电）"), "2" to L10n.t("2 线程（推荐）"), "4" to L10n.t("4 线程（高性能机型）")), settings.threads.toString()) { k -> container.settingsStore.update { it.copy(threads = k.toInt()) } }
                SwitchRow(L10n.t("低功耗识别（low_cpu）"), L10n.t("开启模型低 CPU 模式以减少发热，适合夏日或中低端机型"), settings.lowCpu) { on -> container.settingsStore.update { it.copy(lowCpu = on) } }
                SwitchRow(L10n.t("tinypar 智能自动分段"), L10n.t("长文自动分段换行，提升可读性"), settings.smartPara) { on ->
                    container.settingsStore.update { it.copy(smartPara = on) }
                    scope.launch { container.coordinator.refreshSmartParaSetting() }
                }
                SwitchRow(L10n.t("精修后自动应用纠错替换表"), L10n.t("开启后按「错词替换表」自动修正已启用规则"), settings.autoApplyReplace) { on -> container.settingsStore.update { it.copy(autoApplyReplace = on) } }
            }

            SectionCard {
                Text(L10n.t("录音与存储"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                ChipSelectRow(L10n.t("录音前倒计时"), listOf("0" to L10n.t("立即开始"), "1" to L10n.t("1 秒"), "3" to L10n.t("3 秒")), settings.countdownSec.toString()) { k -> container.settingsStore.update { it.copy(countdownSec = k.toInt()) } }
                SwitchRow(L10n.t("转写完成后保留录音音频"), L10n.t("关闭后完成转写将自动删除本地音频释放空间（无法回听/重精修）"), settings.keepAudio) { on -> container.settingsStore.update { it.copy(keepAudio = on) } }
                Text(L10n.t("录音时间轴采用「暂停即停止写入」策略，保证词级时间戳和回听位置严丝合缝。"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SectionCard {
                Text(L10n.t("外观与显示"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                ChipSelectRow(L10n.t("深色模式"), listOf("system" to L10n.t("跟随系统"), "light" to L10n.t("浅色"), "dark" to L10n.t("深色")), settings.themeMode) { k -> container.settingsStore.update { it.copy(themeMode = k) } }
                Text(L10n.t("品牌主题色"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    listOf("teal" to Color(0xFF0F766E), "blue" to Color(0xFF2563EB), "purple" to Color(0xFF7C3AED), "orange" to Color(0xFFEA580C)).forEach { (k, c) ->
                        Box(
                            modifier = Modifier.size(38.dp).clip(CircleShape).background(c)
                                .border(if (settings.colorTheme == k) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                .clickable { container.settingsStore.update { it.copy(colorTheme = k) } },
                            contentAlignment = Alignment.Center
                        ) {
                            if (settings.colorTheme == k) Icon(AppIcons.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                ChipSelectRow(L10n.t("界面语言 / Language"), listOf("system" to L10n.t("跟随系统 / System"), "zh" to "中文 (Chinese)", "en" to "English"), settings.uiLang) { k -> container.settingsStore.update { it.copy(uiLang = k) } }
                SwitchRow(L10n.t("锁定竖屏显示（默认开启）"), L10n.t("开启后应用始终保持竖屏，横放手机也不会转成横屏；关闭后跟随系统方向"), settings.lockPortrait) { on -> container.settingsStore.update { it.copy(lockPortrait = on) } }
                if (Build.VERSION.SDK_INT >= 31) {
                    SwitchRow(L10n.t("Material You 动态取色（安卓 12+）"), L10n.t("根据手机壁纸自动提取配色，覆盖品牌色"), settings.dynamicColor) { on -> container.settingsStore.update { it.copy(dynamicColor = on) } }
                }
            }

            SectionCard {
                Text(L10n.t("隐私、广告与应用锁"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                SwitchRow(L10n.t("启用应用锁（生物识别 / 锁屏密码）"), L10n.t("冷启动或退后台超过 5 分钟后需验证，防止他人翻看敏感会议记录"), settings.appLockEnabled) { on -> container.settingsStore.update { it.copy(appLockEnabled = on) } }
                SwitchRow(L10n.t("分享文本末尾附带来源（默认关闭）"), L10n.t("海报品牌角标不受影响；开启后分享纯文本末尾多一行来源说明"), settings.shareAppendSource) { on -> container.settingsStore.update { it.copy(shareAppendSource = on) } }

                if (BuildConfig.ENABLE_ADS) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Text(L10n.t("免横幅与广告说明"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    val freeLeft = (container.settingsStore.bannerFreeUntil - System.currentTimeMillis()).coerceAtLeast(0L) / 3600_000L
                    Text(
                        if (freeLeft > 0) L10n.t("当前处于免横幅保护中（剩余约 {0} 小时）", freeLeft) else L10n.t("默认构建使用 NoOpAdProvider，不内置任何商业广告 SDK，因此当前完全无广告展示。"),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            val act = context as? android.app.Activity
                            if (act != null) container.adManager.showRewardedBannerFree(act) { msg -> notify(msg) }
                            else { container.adManager.grantBannerFree24h(false); notify(L10n.t("已开启 24 小时免横幅体验")) }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    ) { Text(L10n.t("领取 24 小时免横幅体验")) }
                } else {
                    Text(L10n.t("转写与洞察全程离线运行；仅在你检查或下载新版本更新时访问 GitHub。"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(L10n.t("隐私政策授权状态"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(if (settings.privacyStatus == "AGREED") L10n.t("已同意 v{0}（可随时撤回）", settings.privacyVersion) else L10n.t("未同意（广告不初始化，离线功能正常）"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { bridge.reopenPrivacyDialog.value = true }) { Text(L10n.t("管理")) }
                }
            }

            SectionCard {
                Text(L10n.t("数据清理（危险操作）"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                Text(L10n.t("永久删除全部转写记录（含回收站）和对应的本地录音文件，词库与个人设置保留。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                OutlinedButton(
                    onClick = { clearConfirmText = ""; confirmClearAll = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) { Text(L10n.t("清空全部转写文稿与录音")) }
            }
        }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text(L10n.t("确认清空全部数据？")) },
            text = {
                Column {
                    Text(L10n.t("此操作不可撤销（回收站内容也会一并清除）。请输入「清空」确认。"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = clearConfirmText, onValueChange = { clearConfirmText = it }, placeholder = { Text(L10n.t("输入：清空")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    enabled = clearConfirmText.trim() == L10n.t("清空"),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        confirmClearAll = false
                        scope.launch {
                            val all = container.repo.allActive() + container.repo.query(trash = true, limit = 10000)
                            val ids = all.map { it.id }.distinct()
                            container.repo.softDelete(ids)
                            container.repo.deleteForever(ids)
                            notify(L10n.t("已清空全部转写数据与音频文件"))
                        }
                    }
                ) { Text(L10n.t("永久删除")) }
            },
            dismissButton = { TextButton(onClick = { confirmClearAll = false }) { Text(L10n.t("取消")) } }
        )
    }
}

@Composable
fun AboutScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val notify = LocalNotifier.current
    val clipboard = LocalClipboardManager.current
    val context = container.context

    fun diagnosticText(): String = buildString {
        appendLine(L10n.t("=== 随声记诊断信息（不含任何转写正文） ==="))
        appendLine(L10n.t("App 版本: {0} ({1})", BuildConfig.VERSION_NAME, if (BuildConfig.ENABLE_ADS) "store" else "pure"))
        appendLine(L10n.t("设备型号: {0} {1} ({2})", Build.MANUFACTURER, Build.MODEL, Build.DEVICE))
        appendLine(L10n.t("系统版本: Android {0} (API {1})", Build.VERSION.RELEASE, Build.VERSION.SDK_INT))
        appendLine("CPU ABI: ${Build.SUPPORTED_ABIS.joinToString(",")}")
        appendLine(L10n.t("内存状况: {0}", OemHelper.memorySummary(context)))
        appendLine("TinyASR ABI: ${container.coordinator.modelInfo.value.abiVersion}, Commit: ${BuildConfig.MODEL_COMMIT}")
        appendLine(L10n.t("大核簇数/线程: {0}/{1}", container.coordinator.modelInfo.value.bigCores, container.coordinator.modelInfo.value.threads))
        appendLine(L10n.t("模型就绪: {0}", container.coordinator.modelSetup.value.ready))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(title = L10n.t("关于与开源合规"), onBack = { nav.pop() })
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Icon(AppIcons.Wave, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(L10n.t("随声记 SuiShengJi"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(L10n.t("版本 {0}（开源版）", BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(L10n.t("把声音留在本机，把文字交给时间"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(L10n.t("核心引擎：TinyASR INT4 Zipformer（C ABI v10）\n模型许可证：Apache License 2.0（固定 2026-12-29 切换后的 commit）\n语音活动检测：Silero VAD（MIT）\n训练语料归属：YODAS v3（CC BY 3.0）· ESPnet"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 20.sp)
            }

            SectionCard(contentPadding = PaddingValues(6.dp)) {
                val updater = LocalAppUpdater.current
                MenuRow(L10n.t("检查更新"), L10n.t("当前版本 v{0} · 手动检查 GitHub 新版本", BuildConfig.VERSION_NAME), AppIcons.Refresh) {
                    updater.check(manual = true)
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("开源仓库（GitHub）"), "github.com/yutils/suishengji", AppIcons.Globe) {
                    OemHelper.safeStartIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.GITHUB_REPO_URL)))
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("隐私政策（离线全文）"), L10n.t("数据不出本机、权限说明、撤回授权与删除权"), AppIcons.Shield) { nav.push("legal:privacy") }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("用户协议（离线全文）"), L10n.t("服务说明、使用规范与免责边界"), AppIcons.FileText) { nav.push("legal:agreement") }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("第三方 SDK 与开源组件清单"), L10n.t("SDK 清单、开源库版本、MIT/Apache 许可与 YODAS 归属"), AppIcons.Book) { nav.push("legal:sdk") }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("TinyASR Apache-2.0 许可证原文"), L10n.t("上游仓库 commit c2e03f2 的 LICENSE 全文"), AppIcons.Shield) { nav.push("legal:license_tinyasr") }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("Silero VAD MIT 许可证原文"), L10n.t("语音活动检测组件 MIT 声明"), AppIcons.Shield) { nav.push("legal:license_silero") }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                MenuRow(L10n.t("OpenCC / ZXing 许可证原文"), L10n.t("Apache-2.0 第三方组件许可"), AppIcons.Shield) { nav.push("legal:license_opencc") }
            }

            SectionCard {
                Text(L10n.t("诊断与反馈"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(L10n.t("诊断信息只包含机型、系统、内存与引擎版本，绝不包含你的转写文本、文件名或录音。"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(diagnosticText()))
                            notify(L10n.t("诊断信息已复制（不含转写正文）"))
                        }, modifier = Modifier.weight(1f)
                    ) { Text(L10n.t("复制诊断信息"), style = MaterialTheme.typography.labelMedium) }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(diagnosticText()))
                            notify(L10n.t("诊断信息已复制，可在 GitHub Issue 中粘贴反馈"))
                            OemHelper.safeStartIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.GITHUB_REPO_URL + "/issues")))
                        }, modifier = Modifier.weight(1f)
                    ) { Text(L10n.t("GitHub 反馈"), style = MaterialTheme.typography.labelMedium) }
                }
                TextButton(onClick = {
                    OemHelper.safeStartIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.PRIVACY_POLICY_URL))) {
                        notify(L10n.t("未找到浏览器或链接暂不可达，App 内本地全文可随时查看"))
                    }
                }) { Text(L10n.t("浏览器打开在线隐私政策链接 ↗"), style = MaterialTheme.typography.labelSmall) }
            }

}
    }
}

@Composable
fun LegalDocScreen(docKey: String) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val clipboard = LocalClipboardManager.current
    val notify = LocalNotifier.current

    val (asset, title) = when (docKey) {
        "privacy" -> Pair("legal/privacy_policy.txt", L10n.t("隐私政策"))
        "agreement" -> Pair("legal/user_agreement.txt", L10n.t("用户协议"))
        "sdk" -> Pair("legal/sdk_list.txt", L10n.t("第三方 SDK 与开源组件清单"))
        "license_tinyasr" -> Pair("legal/LICENSE_TINYASR_APACHE2.txt", "TinyASR Apache-2.0 License")
        "license_silero" -> Pair("legal/LICENSE_SILERO_MIT.txt", "Silero VAD MIT License")
        "license_opencc" -> Pair("legal/LICENSE_OPENCC.txt", "OpenCC Apache-2.0 License")
        "license_zxing" -> Pair("legal/LICENSE_ZXING.txt", "ZXing Apache-2.0 License")
        else -> Pair("legal/open_source_notices.txt", L10n.t("开源与归属说明"))
    }

    val content by produceState(initialValue = L10n.t("加载中…"), asset) {
        value = withContext(Dispatchers.IO) {
            runCatching { container.context.assets.open(asset).bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrDefault(L10n.t("文档读取失败"))
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(
            title = title, onBack = { nav.pop() },
            actions = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(content))
                    notify(L10n.t("全文已复制"))
                }) { Text(L10n.t("复制"), style = MaterialTheme.typography.labelSmall) }
            }
        )
        if (docKey == "license_opencc") {
            // Offer quick switch between OpenCC and ZXing licenses
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillTag(L10n.t("当前：OpenCC"), onClick = null)
                TextButton(onClick = { nav.push("legal:license_zxing") }, contentPadding = PaddingValues(4.dp)) { Text(L10n.t("查看 ZXing 许可证"), style = MaterialTheme.typography.labelSmall) }
            }
        }
        SelectionContainer(modifier = Modifier.fillMaxSize()) {
            Text(
                text = content, fontSize = 14.sp, lineHeight = 22.sp,
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
fun SystemAsrScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val notify = LocalNotifier.current
    val context = container.context

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(title = L10n.t("系统语音输入引擎"), subtitle = L10n.t("实验性功能"), onBack = { nav.pop() })
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard {
                Text(L10n.t("把随声记设为 Android 系统语音识别服务"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(L10n.t("本应用实现了标准 Android `RecognitionService` 接口。支持调用系统 SpeechRecognizer 的键盘、搜索框或第三方 App，在将系统默认语音识别引擎选为「随声记」后，可以直接使用我们的本地离线 TinyASR 识别，不走云端。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 20.sp, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(12.dp))
                Text(L10n.t("开启步骤："), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Text(L10n.t("1. 点击下方按钮跳转到「语音输入 / 文字转语音」系统设置（部分国产 ROM 路径略有不同）；\n2. 找到「首选语音识别服务 / 语音输入服务」并选择「随声记」；\n3. 确保随声记已获得麦克风权限；\n4. 在支持系统语音输入的编辑框长按空格或点击麦克风图标测试。"), style = MaterialTheme.typography.bodySmall, lineHeight = 21.sp, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val ok = OemHelper.safeStartIntent(context, Intent("android.settings.VOICE_INPUT_SETTINGS"))
                        if (!ok) {
                            OemHelper.safeStartIntent(context, Intent(Settings.ACTION_SETTINGS))
                            notify(L10n.t("已打开系统设置，请进入「系统 → 语言和输入法 → 语音输入」选择随声记"))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(L10n.t("跳转系统语音输入设置")) }
            }

            SectionCard {
                Text(L10n.t("国产 ROM 与输入法兼容性须知（诚实说明）"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.secondary)
                Text(L10n.t("· 搜狗、讯飞、百度等第三方输入法通常调用**自家私有语音服务**，即便把系统语音输入设为随声记，它们在自家输入界面里仍可能走自家识别。\n· 部分原生键盘、AOSP 键盘或遵循 Android 标准 `SpeechRecognizer` 接口的 App 可正常调用本服务。\n· 本服务与主 App 实时录音**互斥**：若主 App 正在录音，外部调用会收到「识别服务忙」回调，避免两个会话抢占模型与麦克风。\n· 本服务不支持唤醒词常驻后台监听，也不申请无障碍服务权限。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 20.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}
