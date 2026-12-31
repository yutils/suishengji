package io.github.yutils.suishengji.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.yutils.suishengji.core.asr.Segment
import io.github.yutils.suishengji.core.asr.SegmentBuilder
import io.github.yutils.suishengji.core.asr.WordItem
import io.github.yutils.suishengji.core.data.TranscriptRecord
import io.github.yutils.suishengji.core.text.ChineseScriptConverter
import io.github.yutils.suishengji.core.text.PrivacyMasker
import io.github.yutils.suishengji.core.text.TextToolbox
import io.github.yutils.suishengji.core.util.FormatUtils
import io.github.yutils.suishengji.ui.components.AppIcons
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import io.github.yutils.suishengji.core.i18n.L10n

@Composable
fun SpeakerPickerDialog(
    currentSpeaker: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var custom by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L10n.t("标记说话人（手动标签）")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L10n.t("当前：{0}。说话人标签仅用于本地整理，非声纹自动识别。", L10n.t(currentSpeaker.ifBlank { L10n.t("未标记") })), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("A" to L10n.t("说话人 A"), "B" to L10n.t("说话人 B"), "C" to L10n.t("说话人 C")).forEach { (k, l) ->
                        FilterChip(selected = currentSpeaker == k, onClick = { onSelect(k) }, label = { Text(l) }, modifier = Modifier.weight(1f))
                    }
                }
                OutlinedTextField(
                    value = custom, onValueChange = { custom = it },
                    placeholder = { Text(L10n.t("输入姓名或角色，如「张经理」")) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Row {
                if (currentSpeaker.isNotEmpty()) {
                    TextButton(onClick = { onSelect("") }) { Text(L10n.t("清除"), color = MaterialTheme.colorScheme.error) }
                    Spacer(Modifier.width(4.dp))
                }
                Button(
                    onClick = { onSelect(custom.trim()) },
                    enabled = custom.isNotBlank()
                ) { Text(L10n.t("应用姓名")) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.t("关闭")) } }
    )
}

@Composable
fun ToolboxDialog(
    record: TranscriptRecord,
    converter: ChineseScriptConverter,
    onApplySegments: (List<Segment>, String, label: String) -> Unit,
    onApplyFullText: (String, label: String) -> Unit,
    onDismiss: () -> Unit
) {
    val notify = LocalNotifier.current
    var selectedFillers by remember {
        mutableStateOf(setOf("嗯", "啊", "呃"))
    }
    var showFillerPreview by remember { mutableStateOf(false) }

    val segments = remember(record.segmentsJson) { io.github.yutils.suishengji.core.asr.SegmentCodec.fromJson(record.segmentsJson) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L10n.t("文本工具箱"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(AppIcons.Close, L10n.t("关闭")) }
                }
                Text(L10n.t("所有修改都会进入本地撤销栈，不会覆盖初稿或精修底稿。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Text(L10n.t("简繁转换（文本字表）"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val t = converter.toSimplified(record.displayText)
                            onApplyFullText(t, L10n.t("已转为简体文本（重跑精修切换语言可原生改变引号与用词规则）"))
                            onDismiss()
                        }, modifier = Modifier.weight(1f)
                    ) { Text(L10n.t("转为简体")) }
                    OutlinedButton(
                        onClick = {
                            val t = converter.toTraditional(record.displayText)
                            onApplyFullText(t, L10n.t("已转为繁体文本"))
                            onDismiss()
                        }, modifier = Modifier.weight(1f)
                    ) { Text(L10n.t("转为繁體")) }
                }

                Text(L10n.t("口语与排版"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                Column {
                    listOf("嗯" to "嗯", "啊" to "啊", "呃" to "呃", "那个" to "那个", "就是" to "就是", "然后" to "然后").chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            row.forEach { (k, l) ->
                                FilterChip(
                                    selected = selectedFillers.contains(k),
                                    onClick = {
                                        selectedFillers = if (selectedFillers.contains(k)) selectedFillers - k else selectedFillers + k
                                    },
                                    label = { Text(l, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val (cleaned, n) = TextToolbox.removeFillers(record.displayText, selectedFillers)
                            if (n == 0) notify(L10n.t("未发现所选语气词的独立停顿用法（为保护语义未强行删词）"))
                            else {
                                onApplyFullText(cleaned, L10n.t("已保守清理 {0} 处语气词（可撤销）", n))
                                onDismiss()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(L10n.t("清理所选语气词（保守模式）")) }
                }

                OutlinedButton(
                    onClick = {
                        val cleaned = TextToolbox.normalizePunctuation(record.displayText)
                        onApplyFullText(cleaned, L10n.t("已整理重复与多余标点（可撤销）"))
                        onDismiss()
                    }, modifier = Modifier.fillMaxWidth()
                ) { Text(L10n.t("智能标点与空格整理")) }

                OutlinedButton(
                    onClick = {
                        val spaced = TextToolbox.addCjkLatinSpacing(record.displayText)
                        onApplyFullText(spaced, L10n.t("已在中英文与数字之间添加空格（可撤销）"))
                        onDismiss()
                    }, modifier = Modifier.fillMaxWidth()
                ) { Text(L10n.t("中英文/数字间自动加空格")) }

                OutlinedButton(
                    onClick = {
                        val converted = TextToolbox.percentNumbersToDigits(record.displayText)
                        onApplyFullText(converted, L10n.t("已将「百分之X」转换为数字%（可撤销）"))
                        onDismiss()
                    }, modifier = Modifier.fillMaxWidth()
                ) { Text(L10n.t("「百分之三十」→「30%」")) }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text(L10n.t("隐私与纠错"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                OutlinedButton(
                    onClick = {
                        val (masked, n) = PrivacyMasker.mask(record.displayText)
                        onApplyFullText(masked, L10n.t("已掩码 {0} 处敏感号码（原文仍可在初稿查看）", n))
                        onDismiss()
                    }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(L10n.t("一键脱敏替换正文（手机号/身份证等）")) }
            }
        }
    }
}

fun buildMeetingSummaryMarkdown(
    record: TranscriptRecord,
    segments: List<Segment>,
    candidates: List<String> = emptyList(),
    todos: List<String> = emptyList()
): String {
    return buildString {
        appendLine("# ${record.title}")
        appendLine()
        appendLine(L10n.t("> 场景：{0} · 时长：{1} · 字数：{2}", io.github.yutils.suishengji.core.data.Scenes.labelOf(record.scene), FormatUtils.durationShort(record.durationMs), record.charCount))
        appendLine(L10n.t("> 整理方式：随声记本地离线转写 + 手动确认重点"))
        appendLine()
        appendLine(L10n.t("## 一、重点结论"))
        val starred = segments.filter { it.starred }
        if (starred.isNotEmpty()) {
            starred.forEach { appendLine("- ${it.text}${if (it.speaker.isNotBlank()) "（${it.speaker}）" else ""}") }
        } else if (candidates.isNotEmpty()) {
            candidates.take(4).forEach { appendLine(L10n.t("- {0}（候选重点，请核对）", it)) }
        } else {
            appendLine(L10n.t("- （尚未星标句子，可在「文稿」页点击句子右侧星标添加重点）"))
        }
        appendLine()
        appendLine(L10n.t("## 二、待办事项"))
        if (todos.isNotEmpty()) {
            todos.forEach { appendLine("- [ ] $it") }
        } else {
            appendLine(L10n.t("- [ ] （在「洞察」页勾选待办候选后自动写入此处）"))
        }
        appendLine()
        appendLine(L10n.t("## 三、发言要点整理"))
        val useSpk = segments.any { it.speaker.isNotBlank() }
        if (useSpk) {
            val grouped = LinkedHashMap<String, MutableList<String>>()
            for (s in segments) {
                val key = s.speaker.ifBlank { L10n.t("未标注角色") }
                grouped.getOrPut(key) { ArrayList() }.add(s.text)
            }
            grouped.forEach { (who, texts) ->
                appendLine("### $who")
                appendLine(texts.joinToString(""))
                appendLine()
            }
        } else {
            appendLine(segments.joinToString("\n\n") { it.text })
        }
    }
}
