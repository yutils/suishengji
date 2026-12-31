package io.github.yutils.suishengji.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.yutils.suishengji.core.data.TranscriptRecord
import io.github.yutils.suishengji.core.text.PrivacyMasker
import io.github.yutils.suishengji.share.ExportKind
import io.github.yutils.suishengji.share.ExportManager
import io.github.yutils.suishengji.ui.components.AppIcons
import io.github.yutils.suishengji.ui.components.PillTag
import io.github.yutils.suishengji.ui.theme.LocalContainer
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import kotlinx.coroutines.launch
import io.github.yutils.suishengji.core.i18n.L10n

@Composable
fun ExportOptionsDialog(
    record: TranscriptRecord,
    onDismiss: () -> Unit,
    openPoster: (() -> Unit)? = null
) {
    val container = LocalContainer.current
    val context = container.context
    val notify = LocalNotifier.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var includeMeta by remember { mutableStateOf(false) }
    var maskPrivacy by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf<ExportKind?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val kind = pendingSave
        if (uri != null && kind != null) {
            scope.launch {
                runCatching {
                    val content = ExportManager.render(record, kind, includeMeta, maskPrivacy)
                    ExportManager.writeTextToUri(context, uri, content)
                }.onSuccess { notify(L10n.t("已保存 {0}", kind.label)) }
                    .onFailure { notify(L10n.t("保存失败：{0}", it.message)) }
            }
        }
        pendingSave = null
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L10n.t("导出与分享"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(AppIcons.Close, L10n.t("关闭")) }
                }
                Spacer(Modifier.height(6.dp))
                Text(record.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)

                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(L10n.t("隐私脱敏导出"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(L10n.t("自动隐藏手机号、身份证、邮箱、银行卡"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = maskPrivacy, onCheckedChange = { maskPrivacy = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(L10n.t("TXT 附带标题与时长信息"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = includeMeta, onCheckedChange = { includeMeta = it })
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                ExportKind.entries.forEach { kind ->
                    Surface(
                        onClick = {
                            pendingSave = kind
                            saveLauncher.launch("${ExportManager.safeFileName(record.title)}.${kind.ext}")
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(AppIcons.Download, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text(kind.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            TextButton(
                                onClick = {
                                    runCatching {
                                        val content = ExportManager.render(record, kind, includeMeta, maskPrivacy)
                                        val f = ExportManager.fileForShareCache(context, "${ExportManager.safeFileName(record.title)}.${kind.ext}", content)
                                        ExportManager.shareFile(context, f, kind.mime, L10n.t("分享{0}", kind.label))
                                    }.onFailure { notify(L10n.t("分享失败：{0}", it.message)) }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(AppIcons.Share, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(L10n.t("发送"), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val text = ExportManager.render(record, ExportKind.TXT, false, false)
                            clipboard.setText(AnnotatedString(text))
                            notify(L10n.t("已复制纯文本到剪贴板"))
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)
                    ) { Text(L10n.t("复制纯文本")) }
                    OutlinedButton(
                        onClick = {
                            val text = PrivacyMasker.mask(record.displayText).first
                            clipboard.setText(AnnotatedString(text))
                            notify(L10n.t("已复制脱敏文本（原文未改动）"))
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)
                    ) { Text(L10n.t("复制脱敏版")) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val body = ExportManager.render(record, ExportKind.TXT, false, maskPrivacy)
                            val withSource = if (container.settingsStore.settings.value.shareAppendSource) L10n.t("{0}\n\n—— 由「随声记」本地离线转写", body) else body
                            ExportManager.shareText(context, withSource, record.title)
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(AppIcons.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L10n.t("分享文本"))
                    }
                    if (openPoster != null) {
                        Button(
                            onClick = { onDismiss(); openPoster() },
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(AppIcons.Sparkles, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(L10n.t("金句海报"))
                        }
                    }
                }
            }
        }
    }
}
