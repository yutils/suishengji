package io.github.yutils.suishengji.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.yutils.suishengji.ads.AdSlot
import io.github.yutils.suishengji.core.data.TranscriptRecord
import io.github.yutils.suishengji.share.ExportKind
import io.github.yutils.suishengji.share.ExportManager
import io.github.yutils.suishengji.ui.components.*
import io.github.yutils.suishengji.ui.theme.LocalContainer
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import kotlinx.coroutines.launch
import io.github.yutils.suishengji.core.i18n.L10n

@Composable
fun HistoryScreen(trashInitial: Boolean = false) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val bridge = LocalUiBridge.current
    val notify = LocalNotifier.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val revision by container.repo.revision.collectAsState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var sort by remember { mutableStateOf("created") }
    var trashMode by remember { mutableStateOf(trashInitial) }
    var list by remember { mutableStateOf<List<TranscriptRecord>>(emptyList()) }

    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }

    var dialogRecord by remember { mutableStateOf<TranscriptRecord?>(null) }
    var showExport by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<TranscriptRecord?>(null) }
    var renameText by remember { mutableStateOf("") }
    var tagTarget by remember { mutableStateOf<TranscriptRecord?>(null) }
    var tagText by remember { mutableStateOf("") }
    var showBatchTag by remember { mutableStateOf(false) }
    var batchTagText by remember { mutableStateOf("") }

    val debouncedQuery = remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        kotlinx.coroutines.delay(220)
        debouncedQuery.value = query
    }

    LaunchedEffect(revision, debouncedQuery.value, filter, sort, trashMode) {
        list = container.repo.query(search = debouncedQuery.value, filter = if (trashMode) "all" else filter, sort = sort, trash = trashMode)
    }

    LaunchedEffect(bridge.searchFocusTick.value) {
        if (bridge.searchFocusTick.value > 0) {
            // focus handled by TextField focusRequester below
        }
    }

    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val ids = selectedIds.toList()
            scope.launch {
                runCatching {
                    val records = ids.mapNotNull { container.repo.getById(it) }
                    val bytes = ExportManager.exportZipBytes(records, ExportKind.MARKDOWN)
                    ExportManager.writeBytesToUri(container.context, uri, bytes)
                    selectionMode = false
                    selectedIds.clear()
                }.onSuccess { notify(L10n.t("已导出 {0} 篇文稿压缩包", ids.size)) }
                    .onFailure { notify(L10n.t("导出失败：{0}", it.message)) }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (selectionMode) {
                Row(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { selectionMode = false; selectedIds.clear() }) { Icon(AppIcons.Close, L10n.t("退出多选")) }
                    Text(L10n.t("已选 {0} 项", selectedIds.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        if (selectedIds.size == list.size) selectedIds.clear() else {
                            selectedIds.clear(); selectedIds.addAll(list.map { it.id })
                        }
                    }) { Text(if (selectedIds.size == list.size) L10n.t("取消全选") else L10n.t("全选")) }
                }
            } else {
                AppTopBar(
                    title = if (trashMode) L10n.t("回收站") else L10n.t("全部记录"),
                    onBack = if (trashMode) {
                        { trashMode = false; selectionMode = false; selectedIds.clear() }
                    } else null,
                    subtitle = if (trashMode) L10n.t("保留 30 天，超期后连同音频自动清理") else L10n.t("{0} 篇本地文稿", list.size),
                    actions = {
                        IconButton(onClick = { nav.push("import") }) { Icon(AppIcons.Folder, contentDescription = L10n.t("导入音频")) }
                        if (!trashMode) {
                            IconButton(onClick = { trashMode = true; filter = "all"; selectionMode = false; selectedIds.clear() }) {
                                Icon(AppIcons.Trash, contentDescription = L10n.t("回收站"))
                            }
                        }
                    }
                )
            }

            // Search & filters
            if (!trashMode) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = { Text(L10n.t("搜索标题、正文或标签…")) },
                    leadingIcon = { Icon(AppIcons.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(AppIcons.Close, null) } },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                FilterChipRow(
                    labels = listOf(
                        "all" to L10n.t("全部"), "starred" to L10n.t("⭐ 收藏"), "meeting" to L10n.t("会议"), "lecture" to L10n.t("课堂"),
                        "interview" to L10n.t("采访"), "memo" to L10n.t("速记"), "refined" to L10n.t("已精修"), "audio" to L10n.t("有音频")
                    ),
                    selected = filter,
                    onSelect = { filter = it }
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var sortMenu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { sortMenu = true }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                            Icon(AppIcons.Filter, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                when (sort) { "updated" -> L10n.t("最近修改"); "duration" -> L10n.t("时长最长"); "chars" -> L10n.t("字数最多"); else -> L10n.t("最近创建 · 置顶优先") },
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            listOf("created" to L10n.t("最近创建 · 置顶优先"), "updated" to L10n.t("最近修改"), "duration" to L10n.t("时长最长"), "chars" to L10n.t("字数最多")).forEach { (k, l) ->
                                DropdownMenuItem(text = { Text(l) }, onClick = { sort = k; sortMenu = false })
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        selectionMode = !selectionMode
                        selectedIds.clear()
                        focusManager.clearFocus()
                    }) { Text(if (selectionMode) L10n.t("取消选择") else L10n.t("批量管理")) }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (selectionMode) 120.dp else 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(list, key = { it.id }) { rec ->
                    if (trashMode) {
                        SectionCard(contentPadding = PaddingValues(14.dp)) {
                            Text(rec.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(rec.displayText.replace("\n", " "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
                            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { scope.launch { container.repo.restore(listOf(rec.id)) } }) { Text(L10n.t("恢复")) }
                                TextButton(onClick = { scope.launch { container.repo.deleteForever(listOf(rec.id)); notify(L10n.t("已彻底删除并释放音频空间")) } }) {
                                    Text(L10n.t("彻底删除"), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    } else {
                        TranscriptCard(
                            record = rec,
                            selectionMode = selectionMode,
                            selected = selectedIds.contains(rec.id),
                            onToggleSelect = {
                                if (selectedIds.contains(rec.id)) selectedIds.remove(rec.id) else selectedIds.add(rec.id)
                            },
                            onLongClick = {
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedIds.add(rec.id)
                                }
                            },
                            onClick = { nav.push("detail:${rec.id}") },
                            onStarToggle = { scope.launch { container.repo.updateFields(rec.id) { it.copy(isStarred = !it.isStarred) } } },
                            onAction = { action ->
                                when (action) {
                                    "export" -> { dialogRecord = rec; showExport = true }
                                    "rename" -> { renameTarget = rec; renameText = rec.title }
                                    "tags" -> { tagTarget = rec; tagText = rec.tags }
                                    "refine" -> {
                                        container.coordinator.startRefineRecord(rec.id)
                                        notify(L10n.t("已开始重新精修（可在文稿页查看进度）"))
                                    }
                                    "trash" -> scope.launch { container.repo.softDelete(listOf(rec.id)); notify(L10n.t("已移入回收站，30 天内可恢复")) }
                                }
                            }
                        )
                    }
                }

                if (list.isEmpty()) {
                    item {
                        EmptyState(
                            icon = if (trashMode) AppIcons.Trash else AppIcons.FileText,
                            title = if (trashMode) L10n.t("回收站是空的") else if (query.isNotBlank() || filter != "all") L10n.t("没有符合条件的记录") else L10n.t("暂无转写记录"),
                            description = if (trashMode) L10n.t("删除的记录会先在这里保留 30 天") else L10n.t("试试清空搜索条件，或直接开始录音 / 导入音频"),
                            actionText = if (!trashMode) L10n.t("开始实时转写") else null,
                            onAction = if (!trashMode) ({ nav.push("live") }) else null
                        )
                    }
                }

                if (!trashMode && !selectionMode) {
                    item {
                        container.adManager.AdSlotComposable(AdSlot.HISTORY_BOTTOM, Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                }
            }
        }

        // Multi-select bottom bar
        if (selectionMode) {
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(12.dp),
                shape = RoundedCornerShape(22.dp),
                tonalElevation = 4.dp,
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = {
                            if (selectedIds.isEmpty()) notify(L10n.t("请先选择记录"))
                            else zipLauncher.launch(L10n.t("随声记批量文稿_{0}.zip", System.currentTimeMillis()))
                        },
                        modifier = Modifier.weight(1.2f), shape = RoundedCornerShape(12.dp)
                    ) { Text(L10n.t("导出 ZIP"), style = MaterialTheme.typography.labelMedium) }
                    OutlinedButton(onClick = { showBatchTag = true; batchTagText = "" }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text(L10n.t("加标签"), style = MaterialTheme.typography.labelMedium) }
                    OutlinedButton(
                        onClick = {
                            if (trashMode) scope.launch { container.repo.restore(selectedIds.toList()) }
                            else scope.launch { container.repo.softDelete(selectedIds.toList()); notify(L10n.t("已移入回收站")) }
                            selectionMode = false; selectedIds.clear()
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)
                    ) { Text(if (trashMode) L10n.t("恢复") else L10n.t("删除"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
    }

    if (showExport && dialogRecord != null) {
        ExportOptionsDialog(record = dialogRecord!!, onDismiss = { showExport = false }, openPoster = { nav.push("poster:${dialogRecord!!.id}") })
    }

    if (renameTarget != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(L10n.t("重命名记录")) },
            text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    val t = renameTarget!!
                    scope.launch { container.repo.updateFields(t.id) { it.copy(title = renameText.trim().ifBlank { t.title }) } }
                    renameTarget = null
                }) { Text(L10n.t("保存")) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(L10n.t("取消")) } }
        )
    }

    if (tagTarget != null) {
        AlertDialog(
            onDismissRequest = { tagTarget = null },
            title = { Text(L10n.t("编辑标签（逗号分隔）")) },
            text = { OutlinedTextField(value = tagText, onValueChange = { tagText = it }, placeholder = { Text(L10n.t("例如：客户A,季度会")) }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    val t = tagTarget!!
                    scope.launch { container.repo.updateFields(t.id) { it.copy(tags = tagText.trim()) } }
                    tagTarget = null
                }) { Text(L10n.t("保存")) }
            },
            dismissButton = { TextButton(onClick = { tagTarget = null }) { Text(L10n.t("取消")) } }
        )
    }

    if (showBatchTag) {
        AlertDialog(
            onDismissRequest = { showBatchTag = false },
            title = { Text(L10n.t("批量设置标签")) },
            text = { OutlinedTextField(value = batchTagText, onValueChange = { batchTagText = it }, placeholder = { Text(L10n.t("标签（逗号分隔）")) }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    scope.launch { container.repo.batchUpdateTags(selectedIds.toList(), batchTagText.trim()) }
                    showBatchTag = false
                    selectionMode = false
                    selectedIds.clear()
                    notify(L10n.t("已更新所选记录标签"))
                }) { Text(L10n.t("确定")) }
            },
            dismissButton = { TextButton(onClick = { showBatchTag = false }) { Text(L10n.t("取消")) } }
        )
    }
}
