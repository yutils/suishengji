package io.github.yutils.suishengji.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.yutils.suishengji.core.asr.ContextBias
import io.github.yutils.suishengji.core.data.LexiconPack
import io.github.yutils.suishengji.core.data.Scenes
import io.github.yutils.suishengji.core.util.FormatUtils
import io.github.yutils.suishengji.share.ExportKind
import io.github.yutils.suishengji.share.ExportManager
import io.github.yutils.suishengji.ui.components.*
import io.github.yutils.suishengji.ui.theme.LocalContainer
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import kotlinx.coroutines.launch
import io.github.yutils.suishengji.core.i18n.L10n

@Composable
fun ImportScreen(onOpenDetail: (String) -> Unit) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val notify = LocalNotifier.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState()
    val modelSetup by container.coordinator.modelSetup.collectAsState()
    val jobs by container.coordinator.importJobs.collectAsState()
    val revision by container.repo.revision.collectAsState()

    var selectedLang by remember { mutableStateOf(settings.defaultLang) } // "auto" or lang code
    var scene by remember { mutableStateOf("general") }
    var bias by remember { mutableStateOf(ContextBias()) }
    var showBias by remember { mutableStateOf(false) }
    var lexPacks by remember { mutableStateOf<List<LexiconPack>>(emptyList()) }
    var zipFormat by remember { mutableStateOf("md") }

    LaunchedEffect(revision) { lexPacks = container.repo.listLexicons() }

    val modelPacks by container.coordinator.modelPacks.collectAsState()
    val langOptions = remember(modelPacks, settings.defaultLang) {
        val base = listOf("zh-Hans" to L10n.t("中文（简体）"), "zh-Hant" to L10n.t("繁體中文"), "en" to "English").toMutableList()
        base.add("auto" to L10n.t("自动中英识别"))
        base
    }

    val addUris: (List<android.net.Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            container.coordinator.enqueueImportUris(
                uris,
                defaultLang = if (selectedLang == "auto") settings.defaultLang else selectedLang,
                autoLang = selectedLang == "auto",
                scene = scene,
                bias = bias
            )
            notify(L10n.t("已加入 {0} 个文件到队列，点击「开始队列转写」执行", uris.size))
        }
    }

    val pickerAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) addUris(uris)
    }
    val pickerAny = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) addUris(uris)
    }

    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val doneIds = container.coordinator.importJobs.value.filter { it.status == "DONE" }.mapNotNull { it.resultRecordId }
                    val records = doneIds.mapNotNull { container.repo.getById(it) }
                    val bytes = ExportManager.exportZipBytes(records, if (zipFormat == "md") ExportKind.MARKDOWN else ExportKind.TXT)
                    ExportManager.writeBytesToUri(container.context, uri, bytes)
                }.onSuccess { notify(L10n.t("批量 ZIP 已导出")) }
                    .onFailure { notify(L10n.t("导出失败：{0}", it.message)) }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(title = L10n.t("导入音频转写"), subtitle = L10n.t("本地解码 · 免存储权限 · 支持批量队列"), onBack = { nav.pop() })

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionCard {
                    Text(L10n.t("识别语言"), style = MaterialTheme.typography.labelLarge)
                    FilterChipRow(labels = langOptions, selected = selectedLang, onSelect = { selectedLang = it })
                    Text(L10n.t("已内置中文包与英文包；选「自动中英识别」会先在本机判断语种，再自动调用中文或英文模型。"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    Spacer(Modifier.height(8.dp))
                    Text(L10n.t("场景"), style = MaterialTheme.typography.labelLarge)
                    FilterChipRow(labels = Scenes.ALL.map { it.id to it.label }, selected = scene, onSelect = { scene = it })

                    TextButton(onClick = { showBias = !showBias }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(if (showBias) L10n.t("收起专属热词偏置 ▲") else L10n.t("设置专属热词偏置（人名/术语）▼"))
                    }
                    if (showBias) {
                        OutlinedTextField(value = bias.title, onValueChange = { bias = bias.copy(title = it) }, label = { Text(L10n.t("核心人名/品牌（最高优先级）")) }, modifier = Modifier.fillMaxWidth(), maxLines = 2)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = bias.caption, onValueChange = { bias = bias.copy(caption = it) }, label = { Text(L10n.t("主题关键词/英文缩写")) }, modifier = Modifier.fillMaxWidth(), maxLines = 2)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = bias.description, onValueChange = { bias = bias.copy(description = it) }, label = { Text(L10n.t("场景背景说明（补充术语）")) }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
                        Spacer(Modifier.height(6.dp))
                        Text(L10n.t("偏置强度 {0}", String.format("%.1f", bias.score)), style = MaterialTheme.typography.labelSmall)
                        Slider(value = bias.score, onValueChange = { bias = bias.copy(score = it) }, valueRange = 0.8f..2.5f, steps = 16)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            lexPacks.take(8).forEach { p ->
                                FilterChip(selected = false, onClick = { bias = p.toContextBias() }, label = { Text(L10n.t("套用「{0}」", p.name), style = MaterialTheme.typography.labelSmall) })
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { pickerAudio.launch(arrayOf("audio/*")) },
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(AppIcons.Folder, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(L10n.t("选择音频"))
                        }
                        OutlinedButton(
                            onClick = { pickerAny.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)
                        ) { Text(L10n.t("选择其他格式")) }
                    }
                    Text(L10n.t("支持 WAV / MP3 / M4A / AAC / FLAC / OGG / 3GP 等系统可解码格式（部分 mp4 容器也可读取音轨）。文件会复制进应用私有目录并转为 16kHz 标准音频，避免部分国产 ROM 播放器编码兼容问题。"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    val waitingCount = jobs.count { it.status == "WAITING" }
                    Button(
                        onClick = { container.coordinator.startImportQueue() },
                        enabled = waitingCount > 0 && modelSetup.ready,
                        modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)
                    ) { Text(if (modelSetup.ready) L10n.t("开始队列转写（{0}）", waitingCount) else L10n.t("模型准备中…")) }
                    OutlinedButton(
                        onClick = { container.coordinator.clearFinishedImportJobs() },
                        modifier = Modifier.height(48.dp), shape = RoundedCornerShape(14.dp)
                    ) { Text(L10n.t("清空已结束")) }
                }
            }

            items(jobs, key = { it.id }) { job ->
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(job.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        val sc = when (job.status) {
                            "DONE" -> MaterialTheme.colorScheme.primary
                            "FAILED" -> MaterialTheme.colorScheme.error
                            "WAITING", "CANCELLED" -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.secondary
                        }
                        Text(
                            when (job.status) {
                                "WAITING" -> L10n.t("等待中"); "COPYING" -> L10n.t("复制中"); "DECODING" -> L10n.t("解码中")
                                "TRANSCRIBING" -> L10n.t("转写中"); "DONE" -> L10n.t("已完成"); "FAILED" -> L10n.t("失败"); else -> L10n.t("已取消")
                            },
                            style = MaterialTheme.typography.labelSmall, color = sc
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("${FormatUtils.fileSize(job.sizeBytes)} · ${job.detail}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (job.status in listOf("COPYING", "DECODING", "TRANSCRIBING")) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { job.progress.coerceIn(0.01f, 1f) }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)))
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                        when (job.status) {
                            "DONE" -> Button(
                                onClick = { job.resultRecordId?.let { onOpenDetail(it) } },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) { Text(L10n.t("打开文稿"), style = MaterialTheme.typography.labelSmall) }
                            "FAILED", "CANCELLED" -> {
                                TextButton(onClick = { container.coordinator.retryImportJob(job.id) }) { Text(L10n.t("重试"), style = MaterialTheme.typography.labelSmall) }
                                TextButton(onClick = { container.coordinator.removeImportJob(job.id) }) { Text(L10n.t("移除"), style = MaterialTheme.typography.labelSmall) }
                            }
                            "WAITING" -> {
                                TextButton(onClick = { container.coordinator.removeImportJob(job.id) }) { Text(L10n.t("移除"), style = MaterialTheme.typography.labelSmall) }
                            }
                            else -> {
                                TextButton(onClick = { container.coordinator.removeImportJob(job.id) }) { Text(L10n.t("取消"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                }
            }

            if (jobs.isEmpty()) {
                item {
                    EmptyState(AppIcons.AudioFile, L10n.t("队列为空"), L10n.t("添加多个音频文件，或直接从其他 App 把音频「分享 → 随声记」过来，批量自动排队转写。"))
                }
            }

            if (jobs.any { it.status == "DONE" }) {
                item {
                    SectionCard {
                        Text(L10n.t("导出本批次成功文稿"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = zipFormat == "md", onClick = { zipFormat = "md" }, label = { Text("Markdown (.md)") })
                            FilterChip(selected = zipFormat == "txt", onClick = { zipFormat = "txt" }, label = { Text(L10n.t("纯文本 (.txt)")) })
                        }
                        Button(
                            onClick = { zipLauncher.launch(L10n.t("随声记导入批次_{0}.zip", System.currentTimeMillis())) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(L10n.t("打包为 ZIP 保存")) }
                    }
                }
            }
        }
    }
}
