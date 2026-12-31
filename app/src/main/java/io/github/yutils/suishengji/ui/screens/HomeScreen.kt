package io.github.yutils.suishengji.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yutils.suishengji.ads.AdSlot
import io.github.yutils.suishengji.core.asr.ContextBias
import io.github.yutils.suishengji.core.data.Scenes
import io.github.yutils.suishengji.core.data.TranscriptRecord
import io.github.yutils.suishengji.ui.components.*
import io.github.yutils.suishengji.ui.theme.LocalContainer
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import kotlinx.coroutines.launch
import io.github.yutils.suishengji.core.i18n.L10n

@Composable
fun HomeScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val bridge = LocalUiBridge.current
    val notify = LocalNotifier.current
    val startLive = LocalStartLive.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState()
    val modelSetup by container.coordinator.modelSetup.collectAsState()
    val modelInfo by container.coordinator.modelInfo.collectAsState()
    val refineMap by container.coordinator.refineProgress.collectAsState()
    val revision by container.repo.revision.collectAsState()
    val config = LocalConfiguration.current
    val compactHeight = config.screenHeightDp < 640

    var scene by remember { mutableStateOf("general") }
    var recent by remember { mutableStateOf<List<TranscriptRecord>>(emptyList()) }
    var lexIconsHint by remember { mutableStateOf("") }
    val recordActions = rememberRecordActions()

    LaunchedEffect(revision) {
        recent = container.repo.query(limit = 3)
    }

    LaunchedEffect(scene, revision) {
        val packs = container.repo.listLexicons()
        val p = pickLexiconForScene(packs, scene)
        lexIconsHint = p?.let { L10n.t("已联动词库「{0}」· {1}", it.name, it.titleWords.take(30)) } ?: L10n.t("默认使用「{0}」场景策略", Scenes.labelOf(scene))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.Wave, null, tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(L10n.t("随声记"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(L10n.t("离线语音转文字 · 免费无注册"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { bridge.searchFocusTick.value++; nav.openTab("history") }) {
                    Icon(AppIcons.Search, contentDescription = L10n.t("搜索记录"))
                }
            }
        }

        // Model status banner
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!modelSetup.ready) {
                    SectionCard(
                        contentPadding = PaddingValues(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (modelSetup.preparing) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                            } else {
                                Icon(AppIcons.Info, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                            }
                            Text(modelSetup.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            if (!modelSetup.preparing) {
                                TextButton(onClick = { scope.launch { container.coordinator.prepareBundledModels(true) } }) { Text(L10n.t("重试")) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { modelSetup.progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
                        Text(L10n.t("首次运行正在从安装包解压离线大脑，全程无需联网"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                if (settings.safeMode) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(AppIcons.Shield, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(L10n.t("兼容安全模式已开启（单线程稳定优先）"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { container.coordinator.exitSafeMode() }) { Text(L10n.t("恢复")) }
                        }
                    }
                }
            }
        }

        // Scene selector
        item {
            Column {
                Row(modifier = Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(L10n.t("当前场景"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Text(lexIconsHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(4.dp))
                FilterChipRow(
                    labels = Scenes.ALL.map { it.id to it.label },
                    selected = scene,
                    onSelect = { scene = it }
                )
            }
        }

        // Hero record card
        item {
            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(if (compactHeight) 214.dp else 248.dp)
                    .clip(RoundedCornerShape(28.dp))
            ) {
                AuroraBackground(modifier = Modifier.fillMaxSize(), scrimAlpha = 0.38f)
                Column(
                    modifier = Modifier.fillMaxSize().padding(if (compactHeight) 16.dp else 20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(50), color = Color(0x33000000)) {
                            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (modelSetup.ready) Color(0xFF5EEAD4) else Color(0xFFFBBF24)))
                                Spacer(Modifier.width(6.dp))
                                Text(if (modelSetup.ready) L10n.t("本地离线模型就绪") else L10n.t("模型准备中"), color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        var langMenuOpen by remember { mutableStateOf(false) }
                        Surface(shape = RoundedCornerShape(50), color = Color(0x40000000)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(2.dp)) {
                                val isZh = settings.defaultLang.startsWith("zh")
                                val isEn = settings.defaultLang == "en"
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (isZh) Color(0xFF5EEAD4) else Color.Transparent,
                                    modifier = Modifier.clickable { container.settingsStore.update { it.copy(defaultLang = "zh-Hans") } }
                                ) {
                                    Text(L10n.t("中文"), color = if (isZh) Color(0xFF052E2B) else Color.White, fontWeight = if (isZh) FontWeight.Bold else FontWeight.Normal, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (isEn) Color(0xFF5EEAD4) else Color.Transparent,
                                    modifier = Modifier.clickable { container.settingsStore.update { it.copy(defaultLang = "en") } }
                                ) {
                                    Text("EN", color = if (isEn) Color(0xFF052E2B) else Color.White, fontWeight = if (isEn) FontWeight.Bold else FontWeight.Normal, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                                }
                                Box {
                                    Text("▾", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(start = 2.dp, end = 6.dp).clickable { langMenuOpen = true })
                                    DropdownMenu(expanded = langMenuOpen, onDismissRequest = { langMenuOpen = false }) {
                                        DropdownMenuItem(text = { Text(L10n.t("中文（简体）")) }, onClick = { container.settingsStore.update { it.copy(defaultLang = "zh-Hans") }; langMenuOpen = false })
                                        DropdownMenuItem(text = { Text(L10n.t("中文（繁體）")) }, onClick = { container.settingsStore.update { it.copy(defaultLang = "zh-Hant") }; langMenuOpen = false })
                                        DropdownMenuItem(text = { Text("English") }, onClick = { container.settingsStore.update { it.copy(defaultLang = "en") }; langMenuOpen = false })
                                    }
                                }
                            }
                        }
                    }

                    Column {
                        Text(L10n.t("开口成文，隐私不出手机"), color = Color.White, fontSize = if (compactHeight) 21.sp else 24.sp, fontWeight = FontWeight.Bold)
                        if (!compactHeight) {
                            Spacer(Modifier.height(4.dp))
                            Text(L10n.t("流式实时出字 + 二遍精修 + 专属热词偏置"), color = Color(0xD9FFFFFF), fontSize = 13.sp)
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = {
                                if (!modelSetup.ready) {
                                    notify(L10n.t("模型正在解压准备中，请稍候几秒…"))
                                    return@Button
                                }
                                scope.launch {
                                    val packs = container.repo.listLexicons()
                                    val lp = pickLexiconForScene(packs, scene)
                                    val bias = lp?.toContextBias() ?: defaultSceneBias(scene)
                                    startLive(scene, settings.defaultLang, bias)
                                }
                            },
                            enabled = modelSetup.ready,
                            modifier = Modifier.weight(1f).height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5EEAD4), contentColor = Color(0xFF052E2B), disabledContainerColor = Color(0x66CCCCCC))
                        ) {
                            Icon(AppIcons.Mic, null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(L10n.t("开始实时转写"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Surface(
                            onClick = { nav.push("import") },
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0x2EFFFFFF),
                            modifier = Modifier.size(52.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(AppIcons.Folder, contentDescription = L10n.t("导入音频"), tint = Color.White)
                            }
                        }
                    }
                }
            }
        }

        // Quick tools
        item {
            Row(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTool(L10n.t("批量导入"), AppIcons.AudioFile, Modifier.weight(1f)) { nav.push("import") }
                QuickTool(L10n.t("热词词库"), AppIcons.Sparkles, Modifier.weight(1f)) { nav.push("lexicon") }
                QuickTool(L10n.t("模型扩展"), AppIcons.Globe, Modifier.weight(1f)) { nav.push("models") }
                QuickTool(L10n.t("分享开源"), AppIcons.Share, Modifier.weight(1f)) { nav.openTab("invite") }
            }
        }

        // Active refine progress cards
        if (refineMap.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    refineMap.values.forEach { rp ->
                        SectionCard(contentPadding = PaddingValues(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(L10n.t("二遍精修进行中 · {0}× 实时", String.format("%.1f", rp.speedX)), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                                TextButton(onClick = { container.coordinator.cancelRefine(rp.recordId) }) { Text(L10n.t("取消"), style = MaterialTheme.typography.labelSmall) }
                            }
                            LinearProgressIndicator(progress = { rp.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)))
                            Spacer(Modifier.height(4.dp))
                            TextButton(onClick = { nav.push("detail:${rp.recordId}") }, contentPadding = PaddingValues(0.dp)) {
                                Text(L10n.t("去查看这篇文稿 ›"), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        // Recent records
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(L10n.t("最近记录"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(L10n.t("查看全部 ›"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { nav.openTab("history") })
            }
        }

        if (recent.isEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    EmptyState(AppIcons.Mic, L10n.t("还没有转写记录"), L10n.t("点击上方「开始实时转写」，开始第一段离线文稿"))
                }
            }
        } else {
            items(recent, key = { it.id }) { r ->
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    TranscriptCard(
                        record = r,
                        onClick = { nav.push("detail:${r.id}") },
                        // 不传自定义 onLongClick，由 TranscriptCard 默认在长按弹出与记录页三点按钮相同的菜单
                        onStarToggle = { scope.launch { container.repo.updateFields(r.id) { it.copy(isStarred = !it.isStarred) } } },
                        onAction = { action -> recordActions(r, action) }
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            container.adManager.AdSlotComposable(AdSlot.DATA_BOTTOM, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }
    }
}

@Composable
private fun QuickTool(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
