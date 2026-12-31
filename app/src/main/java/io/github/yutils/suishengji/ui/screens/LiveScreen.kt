package io.github.yutils.suishengji.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yutils.suishengji.core.asr.WordJoiner
import io.github.yutils.suishengji.core.data.Scenes
import io.github.yutils.suishengji.core.util.FormatUtils
import io.github.yutils.suishengji.ui.components.*
import io.github.yutils.suishengji.ui.theme.LocalContainer
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import kotlinx.coroutines.delay
import io.github.yutils.suishengji.core.i18n.L10n

@Composable
fun LiveScreen(onClose: () -> Unit, onOpenDetail: (String) -> Unit = {}) {
    val container = LocalContainer.current
    val notify = LocalNotifier.current
    val startLive = LocalStartLive.current
    val clipboard = LocalClipboardManager.current
    val live by container.coordinator.liveState.collectAsState()
    val refineMap by container.coordinator.refineProgress.collectAsState()
    val settings by container.settingsStore.settings.collectAsState()

    var confirmLeave by remember { mutableStateOf(false) }
    var confirmCancel by remember { mutableStateOf(false) }
    var bigFont by remember { mutableStateOf(settings.liveFontSize >= 24f) }
    val scrollState = rememberScrollState()

    val isRecordingActive = live.phase in setOf("PREPARING", "RECORDING", "PAUSED", "FINISHING")

    BackHandlerCompat {
        if (isRecordingActive) confirmLeave = true else {
            container.coordinator.consumeLiveSessionUiReset()
            onClose()
        }
    }

    LaunchedEffect(live.committedWords.size, live.openWords.size, live.tailWords.size) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(
            title = L10n.t("实时离线转写"),
            subtitle = "${Scenes.labelOf(live.scene.ifBlank { "general" })} · ${live.languageCode}",
            onBack = {
                if (isRecordingActive) confirmLeave = true
                else {
                    container.coordinator.consumeLiveSessionUiReset()
                    onClose()
                }
            },
            actions = {
                TextButton(onClick = {
                    bigFont = !bigFont
                    val size = if (bigFont) 26f else 18f
                    container.settingsStore.update { it.copy(liveFontSize = size) }
                }) {
                    Text(if (bigFont) L10n.t("标准字号") else L10n.t("大字模式"), style = MaterialTheme.typography.labelLarge)
                }
            }
        )

        if (live.phase == "IDLE" || (live.phase == "ERROR" && live.error != null && live.completedRecordId == null && live.committedWords.isEmpty())) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SectionCard(modifier = Modifier.fillMaxWidth()) {
                    Text(L10n.t("实时转写已就绪"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    if (live.error != null) {
                        Text(live.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(10.dp))
                    }
                    Text(L10n.t("点击开始将启动前台录音服务，锁屏与切后台也能持续转写。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            container.coordinator.consumeLiveSessionUiReset()
                            startLive("general", settings.defaultLang, io.github.yutils.suishengji.core.asr.ContextBias())
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(AppIcons.Mic, null)
                        Spacer(Modifier.width(8.dp))
                        Text(L10n.t("开始实时转写"))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            return@Column
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Metrics + timer card
            SectionCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(10.dp).clip(CircleShape).background(
                            when (live.phase) {
                                "RECORDING" -> MaterialTheme.colorScheme.error
                                "PAUSED" -> MaterialTheme.colorScheme.secondary
                                "SAVED" -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        FormatUtils.durationShort(live.elapsedMs),
                        fontSize = 30.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f)
                    )
                    PillTag(
                        when (live.phase) {
                            "PREPARING" -> L10n.t("唤醒模型…")
                            "RECORDING" -> L10n.t("录音中")
                            "PAUSED" -> L10n.t("已暂停")
                            "FINISHING" -> L10n.t("收尾中")
                            "SAVED" -> L10n.t("已保存初稿")
                            else -> live.phase
                        },
                        MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                val allWords = live.committedWords + live.openWords
                val chars = WordJoiner.nonBlankChars(WordJoiner.joinWords(allWords))
                val cpm = if (live.elapsedMs >= 5000) (chars * 60000f / live.elapsedMs).toInt() else 0
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(L10n.t("字数 {0}", chars), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(L10n.t("语速 {0} 字/分", cpm), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(L10n.t("智能句尾 {0}", live.eouCount), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Waveform & status
            if (live.phase != "SAVED") {
                SectionCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    LiveWaveformCanvas(
                        bars = live.waveBars,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        color = if (live.phase == "PAUSED") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(live.audioSourceLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        if (live.lowVolumeWarning && live.phase == "RECORDING") {
                            Text(L10n.t("声音偏小，请靠近麦克风"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    if (live.notice != null && live.phase == "PAUSED") {
                        Spacer(Modifier.height(6.dp))
                        Text(live.notice!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }

            // Transcript area
            SectionCard(modifier = Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            live.phase == "SAVED" -> L10n.t("初稿已安全保存")
                            live.phase == "FINISHING" -> L10n.t("正在整理最终文本…")
                            else -> L10n.t("实时字幕")
                        },
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f)
                    )
                    if (live.committedWords.isNotEmpty()) {
                            Text(
                            L10n.t("复制"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {
                                clipboard.setText(AnnotatedString(WordJoiner.joinWords(live.committedWords)))
                                notify(L10n.t("已复制当前已确认文字"))
                            }.padding(horizontal = 8.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))

                if (live.phase == "PREPARING") {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(modifier = Modifier.size(36.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(L10n.t("正在加载离线模型并初始化热词…"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else if (live.phase == "SAVED" && live.completedRecordId != null) {
                    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Text(L10n.t("初稿已写入本地数据库，即使现在退出也不会丢失。"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(10.dp))
                        val rp = refineMap[live.completedRecordId!!]
                        if (rp != null) {
                            Text(L10n.t("正在二遍全上下文精修：{0}% · {1}× 实时", (rp.progress * 100).toInt(), String.format("%.1f", rp.speedX)), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(progress = { rp.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
                            TextButton(onClick = { container.coordinator.cancelRefine(rp.recordId) }) { Text(L10n.t("取消精修（保留初稿）"), style = MaterialTheme.typography.labelSmall) }
                        } else {
                            Text(L10n.t("精修已完成或正在后台排队，可在文稿详情查看「初稿 / 精修稿 / 差异对比」。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(WordJoiner.joinWords(live.committedWords).take(600), fontSize = 17.sp, lineHeight = 26.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                } else {
                    val cursorAlpha by rememberInfiniteTransition(label = "cursor").animateFloat(
                        initialValue = 1f, targetValue = 0.15f,
                        animationSpec = infiniteRepeatable(animation = tween(600), repeatMode = RepeatMode.Reverse), label = "a"
                    )
                    val primaryColor = MaterialTheme.colorScheme.primary
                    val tailColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f)
                    val baseColor = MaterialTheme.colorScheme.onSurface
                    val fontSp = settings.liveFontSize

                    if (live.committedWords.isEmpty() && live.openWords.isEmpty() && live.tailWords.isEmpty()) {
                        Text(
                            if (live.phase == "RECORDING") L10n.t("请开始说话，文字将实时出现在这里…\n\n提示：小声、背对麦克风或距离过远会影响识别效果。") else L10n.t("正在缓冲最后的语音帧…"),
                            fontSize = fontSp.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f), lineHeight = (fontSp * 1.6f).sp
                        )
                    } else {
                        val committedStr = WordJoiner.joinWords(live.committedWords)
                        val openStr = WordJoiner.joinWords(live.openWords)
                        val tailStr = WordJoiner.joinWords(live.tailWords)
                        val openJoined = if (committedStr.isNotEmpty() && openStr.isNotEmpty() && !committedStr.last().isWhitespace() && !openStr.first().isWhitespace() && !live.openWords.first().join) " $openStr" else openStr
                        val tailJoined = if (openStr.isNotEmpty() && tailStr.isNotEmpty() && !live.tailWords.first().join) " $tailStr" else tailStr
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = baseColor)) { append(committedStr) }
                                withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Medium)) { append(openJoined) }
                                if (live.phase == "RECORDING") withStyle(SpanStyle(color = primaryColor.copy(alpha = cursorAlpha))) { append("▍") }
                                withStyle(SpanStyle(color = tailColor)) { append(tailJoined) }
                            },
                            fontSize = fontSp.sp,
                            lineHeight = (fontSp * 1.62f).sp,
                            modifier = Modifier.fillMaxWidth().verticalScroll(scrollState)
                        )
                    }
                }
            }

            // Bottom dock
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 10.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    when (live.phase) {
                        "RECORDING", "PAUSED" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(
                                    onClick = { confirmCancel = true },
                                    modifier = Modifier.height(52.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                ) { Text(L10n.t("取消"), color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false) }

                                OutlinedButton(
                                    onClick = {
                                        if (live.phase == "RECORDING") container.coordinator.pauseLiveFromUi(null)
                                        else container.coordinator.resumeLiveFromUi()
                                    },
                                    modifier = Modifier.weight(1f).height(52.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Icon(if (live.phase == "RECORDING") AppIcons.Pause else AppIcons.Play, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (live.phase == "RECORDING") L10n.t("暂停") else L10n.t("继续"), maxLines = 1, softWrap = false)
                                }

                                Button(
                                    onClick = { container.coordinator.requestStopAndSaveLive() },
                                    modifier = Modifier.weight(1.2f).height(52.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                ) {
                                    Icon(AppIcons.Stop, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(L10n.t("完成"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        "SAVED" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val id = live.completedRecordId
                                        if (id != null) onOpenDetail(id)
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) { Text(L10n.t("查看文稿详情")) }

                                Button(
                                    onClick = {
                                        container.coordinator.consumeLiveSessionUiReset()
                                        startLive(live.scene, settings.defaultLang, live.context)
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) { Text(L10n.t("再录一段")) }
                            }
                        }
                        else -> {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(L10n.t("正在处理音频与模型结果，请稍候…"), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(L10n.t("录音仍在进行")) },
            text = { Text(L10n.t("你可以最小化到后台继续录音（通知栏可随时暂停/停止），或者现在就结束并保存。")) },
            confirmButton = {
                Button(onClick = { confirmLeave = false; container.coordinator.requestStopAndSaveLive() }) { Text(L10n.t("停止并保存")) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmLeave = false; onClose() }) { Text(L10n.t("后台继续")) }
                    TextButton(onClick = { confirmLeave = false; confirmCancel = true }) { Text(L10n.t("取消本次"), color = MaterialTheme.colorScheme.error) }
                }
            }
        )
    }

    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text(L10n.t("放弃本次录音？")) },
            text = { Text(L10n.t("本次录音音频与未保存的实时文本将被丢弃。")) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        confirmCancel = false
                        container.coordinator.requestCancelLive()
                        onClose()
                    }
                ) { Text(L10n.t("确认放弃")) }
            },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text(L10n.t("继续录音")) } }
        )
    }
}

@Composable
private fun BackHandlerCompat(enabled: Boolean = true, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(enabled = enabled, onBack = onBack)
}
