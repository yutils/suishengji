package io.github.yutils.suishengji.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.yutils.suishengji.core.data.TranscriptRecord
import io.github.yutils.suishengji.core.i18n.L10n
import io.github.yutils.suishengji.ui.components.LocalNavigator
import io.github.yutils.suishengji.ui.theme.LocalContainer
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import kotlinx.coroutines.launch

private class RecordActionDialogState {
    var exportTarget by mutableStateOf<TranscriptRecord?>(null)
    var renameTarget by mutableStateOf<TranscriptRecord?>(null)
    var renameText by mutableStateOf("")
    var tagTarget by mutableStateOf<TranscriptRecord?>(null)
    var tagText by mutableStateOf("")
}

/**
 * Shared per-record action handler and dialogs used by both History (3-dot menu) and Home (3-dot menu / long-press).
 * Keys handled: "export", "rename", "tags", "refine", "trash".
 */
@Composable
fun rememberRecordActions(): (TranscriptRecord, String) -> Unit {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val notify = LocalNotifier.current
    val scope = rememberCoroutineScope()
    val state = remember { RecordActionDialogState() }

    state.exportTarget?.let { rec ->
        ExportOptionsDialog(
            record = rec,
            onDismiss = { state.exportTarget = null },
            openPoster = { state.exportTarget = null; nav.push("poster:${rec.id}") }
        )
    }

    state.renameTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { state.renameTarget = null },
            title = { Text(L10n.t("重命名记录")) },
            text = { OutlinedTextField(value = state.renameText, onValueChange = { state.renameText = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    scope.launch { container.repo.updateFields(t.id) { it.copy(title = state.renameText.trim().ifBlank { t.title }) } }
                    state.renameTarget = null
                }) { Text(L10n.t("保存")) }
            },
            dismissButton = { TextButton(onClick = { state.renameTarget = null }) { Text(L10n.t("取消")) } }
        )
    }

    state.tagTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { state.tagTarget = null },
            title = { Text(L10n.t("编辑标签（逗号分隔）")) },
            text = { OutlinedTextField(value = state.tagText, onValueChange = { state.tagText = it }, placeholder = { Text(L10n.t("例如：客户A,季度会")) }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    scope.launch { container.repo.updateFields(t.id) { it.copy(tags = state.tagText.trim()) } }
                    state.tagTarget = null
                }) { Text(L10n.t("保存")) }
            },
            dismissButton = { TextButton(onClick = { state.tagTarget = null }) { Text(L10n.t("取消")) } }
        )
    }

    return { rec, action ->
        when (action) {
            "export" -> state.exportTarget = rec
            "rename" -> { state.renameTarget = rec; state.renameText = rec.title }
            "tags" -> { state.tagTarget = rec; state.tagText = rec.tags }
            "refine" -> {
                container.coordinator.startRefineRecord(rec.id)
                notify(L10n.t("已开始重新精修（可在文稿页查看进度）"))
            }
            "trash" -> scope.launch {
                container.repo.softDelete(listOf(rec.id))
                notify(L10n.t("已移入回收站，30 天内可恢复"))
            }
        }
    }
}
