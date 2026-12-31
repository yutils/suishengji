package io.github.yutils.suishengji.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.yutils.suishengji.core.data.Scenes
import io.github.yutils.suishengji.core.data.TranscriptRecord
import io.github.yutils.suishengji.core.util.FormatUtils
import io.github.yutils.suishengji.core.i18n.L10n

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TranscriptCard(
    record: TranscriptRecord,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onStarToggle: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onAction: ((String) -> Unit)? = null
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = {
                    if (selectionMode && onToggleSelect != null) onToggleSelect() else onClick()
                },
                onLongClick = {
                    when {
                        onLongClick != null -> onLongClick()
                        onAction != null && !selectionMode -> menuOpen = true
                    }
                }
            ),
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f) else MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectionMode) {
                    Checkbox(checked = selected, onCheckedChange = { onToggleSelect?.invoke() })
                    Spacer(Modifier.width(4.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        record.title.ifBlank { L10n.t("未命名转写") },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (record.isPinned) {
                            Icon(AppIcons.Pin, null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            "${Scenes.labelOf(record.scene)} · ${FormatUtils.shortDate(record.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                if (onStarToggle != null && !selectionMode) {
                    IconButton(onClick = onStarToggle, modifier = Modifier.size(34.dp)) {
                        Icon(
                            if (record.isStarred) AppIcons.StarFilled else AppIcons.Star,
                            contentDescription = L10n.t("收藏"),
                            tint = if (record.isStarred) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (onAction != null && !selectionMode) {
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                            Icon(AppIcons.MoreVert, contentDescription = L10n.t("更多"), modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text(L10n.t("导出 / 分享")) }, onClick = { menuOpen = false; onAction("export") })
                            DropdownMenuItem(text = { Text(L10n.t("重命名")) }, onClick = { menuOpen = false; onAction("rename") })
                            DropdownMenuItem(text = { Text(L10n.t("编辑标签")) }, onClick = { menuOpen = false; onAction("tags") })
                            DropdownMenuItem(text = { Text(L10n.t("重新精修")) }, enabled = record.audioExists && !record.isSample, onClick = { menuOpen = false; onAction("refine") })
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text(L10n.t("移入回收站"), color = MaterialTheme.colorScheme.error) }, onClick = { menuOpen = false; onAction("trash") })
                        }
                    }
                }
            }

            if (record.displayText.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    record.displayText.replace("\n", " "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = MaterialTheme.typography.bodyMedium.lineHeight
                )
            } else {
                Spacer(Modifier.height(6.dp))
                Text(L10n.t("（正在生成文字…）"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Clock, null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(3.dp))
                    Text(FormatUtils.durationShort(record.durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(L10n.t("{0} 字", record.charCount), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (record.isSample) {
                    PillTag(L10n.t("示例 · 无音频"), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val sc = when (record.refineStatus) {
                        "DONE" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                        "RUNNING", "PENDING" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    PillTag(record.statusLabel, sc.first, sc.second)
                }
                if (record.audioExists) {
                    Icon(AppIcons.AudioFile, contentDescription = L10n.t("含音频"), modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
