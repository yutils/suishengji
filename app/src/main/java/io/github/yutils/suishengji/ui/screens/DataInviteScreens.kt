package io.github.yutils.suishengji.ui.screens

import android.content.Intent
import android.net.Uri

import android.graphics.Canvas as AndroidCanvas
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yutils.suishengji.BuildConfig
import io.github.yutils.suishengji.ads.AdSlot
import io.github.yutils.suishengji.core.data.Scenes
import io.github.yutils.suishengji.core.data.TranscriptRecord
import io.github.yutils.suishengji.core.text.PrivacyMasker
import io.github.yutils.suishengji.core.util.FormatUtils
import io.github.yutils.suishengji.core.util.OemHelper
import io.github.yutils.suishengji.share.ExportManager
import io.github.yutils.suishengji.share.PosterRenderer
import io.github.yutils.suishengji.share.PosterTheme
import io.github.yutils.suishengji.share.PosterThemes
import io.github.yutils.suishengji.ui.components.*
import io.github.yutils.suishengji.ui.theme.LocalContainer
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import io.github.yutils.suishengji.core.i18n.L10n

@Composable
fun DataScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val notify = LocalNotifier.current
    val scope = rememberCoroutineScope()
    val revision by container.repo.revision.collectAsState()
    val modelInfo by container.coordinator.modelInfo.collectAsState()

    var records by remember { mutableStateOf<List<TranscriptRecord>>(emptyList()) }
    var storage by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var trendByChars by remember { mutableStateOf(true) }

    LaunchedEffect(revision) { records = withContext(Dispatchers.IO) { container.repo.allActive() } }
    LaunchedEffect(Unit) { storage = withContext(Dispatchers.IO) { container.coordinator.storageBreakdown() } }

    val totalDuration = records.sumOf { it.durationMs }
    val totalChars = records.sumOf { it.charCount }
    val manualMinutes = totalChars / 40.0
    val audioMinutes = totalDuration / 60000.0
    val savedMinutes = (manualMinutes - audioMinutes).coerceAtLeast(0.0)
    val avgRtf = records.map { it.rtfSpeed }.filter { it > 0.5 }.let { if (it.isEmpty()) 0.0 else it.average() }

    val daily = remember(records, trendByChars) {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        val labelFmt = SimpleDateFormat("MM/dd", Locale.ROOT)
        val dayMs = 24L * 3600 * 1000
        val todayStart = run {
            val c = java.util.Calendar.getInstance()
            c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
            c.timeInMillis
        }
        (13 downTo 0).map { back ->
            val dayStart = todayStart - back * dayMs
            val dayEnd = dayStart + dayMs
            val label = labelFmt.format(Date(dayStart))
            val value = records.filter { it.createdAt in dayStart until dayEnd }.sumOf {
                if (trendByChars) it.charCount else (it.durationMs / 60000L).toInt()
            }
            label to value
        }
    }

    val sceneGroups = remember(records) {
        val totalC = totalChars.coerceAtLeast(1)
        records.groupBy { it.scene }.map { (sc, list) ->
            val chars = list.sumOf { it.charCount }
            Triple(Scenes.labelOf(sc), chars, chars.toFloat() / totalC)
        }.sortedByDescending { it.second }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(L10n.t("数据与性能"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(top = 12.dp, start = 4.dp))
            Text(L10n.t("仅统计本机本地记录，无任何云端埋点上传"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(L10n.t("累计转写音频"), String.format("%.1f", audioMinutes / 60), unit = L10n.t("小时"), modifier = Modifier.weight(1f))
                    StatTile(L10n.t("累计产出文字"), "${totalChars}", unit = L10n.t("字"), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(L10n.t("文稿总篇数"), "${records.size}", unit = L10n.t("篇"), modifier = Modifier.weight(1f))
                    StatTile(L10n.t("估算节省听打"), String.format("%.1f", savedMinutes / 60), unit = L10n.t("小时"), modifier = Modifier.weight(1f))
                }
                Text(L10n.t("* 节省时长按「人工听打 40 字/分钟 − 实际音频时长」粗略估算，仅供参考。"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (trendByChars) L10n.t("近 14 天产出字数") else L10n.t("近 14 天录音时长（分钟）"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    FilterChip(selected = trendByChars, onClick = { trendByChars = !trendByChars }, label = { Text(if (trendByChars) L10n.t("字数") else L10n.t("分钟"), style = MaterialTheme.typography.labelSmall) })
                }
                Spacer(Modifier.height(10.dp))
                DailyBarsChart(daily)
            }
        }

        item {
            SectionCard {
                Text(L10n.t("场景分布（按字数）"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                if (sceneGroups.isEmpty()) {
                    Text(L10n.t("开始使用后这里会展示你的场景分布"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    sceneGroups.forEach { (label, chars, ratio) ->
                        Row(modifier = Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, modifier = Modifier.width(76.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            Box(modifier = Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(ratio.coerceIn(0.01f, 1f)).background(MaterialTheme.colorScheme.primary))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("${(ratio * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(34.dp))
                        }
                    }
                }
            }
        }

        item {
            SectionCard {
                Text(L10n.t("本地模型与本机实测"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                KVRow(L10n.t("引擎 ABI 版本"), "v${modelInfo.abiVersion}（C API 10）")
                KVRow(L10n.t("上游模型固定 Commit"), BuildConfig.MODEL_COMMIT.take(12) + "…")
                KVRow(L10n.t("当前常驻模型"), if (modelInfo.loaded) modelInfo.packName else L10n.t("未加载（按需秒级加载）"))
                KVRow(L10n.t("支持语言代码"), if (modelInfo.languages.isEmpty()) "zh-Hans, zh-Hant" else modelInfo.languages.joinToString(", "))
                KVRow(L10n.t("上次模型加载耗时"), if (modelInfo.loadCostMs > 0) "${modelInfo.loadCostMs} ms" else "—")
                KVRow(L10n.t("大核簇核心数 / 推理线程"), L10n.t("{0} 核 / {1} 线程", modelInfo.bigCores, modelInfo.threads))
                KVRow(L10n.t("历史二遍平均倍率"), if (avgRtf > 0) String.format(L10n.t("%.1f× 实时"), avgRtf) else L10n.t("完成一次精修后生成"))
                KVRow(L10n.t("运行设备"), "${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}")
                KVRow(L10n.t("运行内存"), OemHelper.memorySummary(container.context))
            }
        }

        item {
            SectionCard {
                Text(L10n.t("本地存储占用"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                storage.entries.sortedByDescending { it.value }.forEach { (k, v) ->
                    KVRow(k, FormatUtils.fileSize(v))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val freed = withContext(Dispatchers.IO) { container.coordinator.clearShareCaches() }
                                storage = withContext(Dispatchers.IO) { container.coordinator.storageBreakdown() }
                                notify(L10n.t("已清理临时分享缓存，释放 {0}", FormatUtils.fileSize(freed)))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(L10n.t("清理分享缓存"), style = MaterialTheme.typography.labelMedium) }
                    OutlinedButton(onClick = { nav.push("models") }, modifier = Modifier.weight(1f)) { Text(L10n.t("管理模型"), style = MaterialTheme.typography.labelMedium) }
                }
            }
        }

        item {
            container.adManager.AdSlotComposable(AdSlot.DATA_BOTTOM, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun KVRow(k: String, v: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(116.dp))
        Text(v, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun DailyBarsChart(data: List<Pair<String, Int>>) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    Canvas(modifier = Modifier.fillMaxWidth().height(148.dp)) {
        val top = 20.dp.toPx()
        val bottom = size.height - 28.dp.toPx()
        val maxV = (data.maxOfOrNull { it.second } ?: 0).coerceAtLeast(10)
        val slot = size.width / data.size.coerceAtLeast(1)
        val barW = (slot * 0.56f).coerceAtLeast(4f)
        val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 18f; color = textColor }
        data.forEachIndexed { i, (_, v) ->
            val cx = i * slot + slot / 2
            drawRoundRect(track, topLeft = androidx.compose.ui.geometry.Offset(cx - barW / 2, top), size = androidx.compose.ui.geometry.Size(barW, bottom - top), cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            val h = ((bottom - top) * (v.toFloat() / maxV)).coerceAtLeast(if (v > 0) 6.dp.toPx() else 0f)
            if (h > 0) {
                drawRoundRect(primary, topLeft = androidx.compose.ui.geometry.Offset(cx - barW / 2, bottom - h), size = androidx.compose.ui.geometry.Size(barW, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            }
            if (i == 0 || i == data.size / 2 || i == data.lastIndex) {
                val l = data[i].first
                drawContext.canvas.nativeCanvas.drawText(l, (cx - labelPaint.measureText(l) / 2).coerceAtLeast(0f), size.height - 4.dp.toPx(), labelPaint)
            }
        }
    }
}

@Composable
fun InviteScreen() {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val notify = LocalNotifier.current
    val clipboard = LocalClipboardManager.current
    val repoUrl = "https://github.com/yutils/suishengji"
    val downloadUrl = BuildConfig.SHARE_DOWNLOAD_URL

    val copies = listOf(
        L10n.t("职场会议版") to L10n.t("推荐一个开源免费的会议转写工具「随声记」（SuiShengJi）！无需注册登录，全程在手机本地离线转写，会议内容不上传云端。支持中文（简/繁）和 English 识别，自带二遍精修、热词纠错、点句回听，导 TXT/Markdown/SRT 都方便。开源地址 👉 {0}", repoUrl),
        L10n.t("学生课堂版") to L10n.t("听讲座、上专业课整理笔记神器！「随声记」是开源免费的安卓本地离线语音转文字 App：不用登录、不限时长、断网也能转中文和英文。转完点句子直接跳回录音原声位置播放，还能看语速曲线和高频词。GitHub 开源仓库：{0}", repoUrl),
        L10n.t("采访与创作者版") to L10n.t("采访录音和视频字幕不想传云端？推荐开源 App「随声记」：TinyASR 端侧 INT4 模型直接跑在手机本地，内置中英双模型包，二遍全上下文精修 + 一键导出 SRT 字幕，手机号/身份证还能一键脱敏再分享金句海报。开源免费：{0}", repoUrl)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(L10n.t("分享与开源"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(top = 12.dp, start = 4.dp))
            Text(L10n.t("完全开源、免费无广告套路。觉得好用，欢迎推荐给朋友或点个 Star。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
        }

        item {
            Box(modifier = Modifier.fillMaxWidth().height(176.dp).clip(RoundedCornerShape(26.dp))) {
                AuroraBackground(Modifier.fillMaxSize(), scrimAlpha = 0.32f)
                Column(modifier = Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    PillTag(L10n.t("Apache-2.0 开源 · 本地离线转写"), Color(0x33FFFFFF), Color.White)
                    Text(L10n.t("把这份清爽与安心\n分享给朋友"), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 32.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { nav.push("invite_poster") },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5EEAD4), contentColor = Color(0xFF052E2B)),
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                        ) { Text(L10n.t("生成金句海报")) }
                        OutlinedButton(
                            onClick = { ExportManager.shareText(container.context, copies[0].second, L10n.t("分享随声记")) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                        ) { Text(L10n.t("分享链接"), color = Color.White) }
                    }
                }
            }
        }

        item {
            SectionCard {
                Text(L10n.t("开源仓库地址"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(L10n.t("代码公开可审计，模型与引擎许可证清晰（Apache-2.0）。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Text(repoUrl, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(repoUrl))
                        notify(L10n.t("开源仓库地址已复制"))
                    }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text(L10n.t("复制地址")) }
                    OutlinedButton(onClick = {
                        OemHelper.safeStartIntent(container.context, Intent(Intent.ACTION_VIEW, Uri.parse(repoUrl)))
                    }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text(L10n.t("浏览器打开")) }
                }
            }
        }

        item {
            Text(L10n.t("精选推荐文案（一键复制）"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
        }

        items(copies.size) { i ->
            val (title, body) = copies[i]
            SectionCard {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(body))
                        container.settingsStore.localCopyInviteCount = container.settingsStore.localCopyInviteCount + 1
                        notify(L10n.t("推荐文案已复制，去粘贴给好友吧"))
                    },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(AppIcons.Copy, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L10n.t("复制「{0}」文案", title))
                }
            }
        }

        item {
            SectionCard {
                Text(L10n.t("纯净承诺"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(L10n.t("不强制分享、不设「分享后才能导出」门槛。核心转写功能永久免费开放；音频和文字默认只留在你的手机里。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            container.adManager.AdSlotComposable(AdSlot.INVITE_BOTTOM, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun PosterEditorScreen(recordId: String?, onBack: () -> Unit) {
    val container = LocalContainer.current
    val notify = LocalNotifier.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var record by remember { mutableStateOf<TranscriptRecord?>(null) }
    LaunchedEffect(recordId) {
        if (recordId != null) record = withContext(Dispatchers.IO) { container.repo.getById(recordId) }
    }

    val defaultQuote = remember(recordId, record?.id) {
        val r = record
        if (r == null) L10n.t("把声音留在本机，把文字交给时间。\n免费、无需注册的离线语音转文字工具，边说边出字。")
        else {
            val starred = io.github.yutils.suishengji.core.asr.SegmentCodec.fromJson(r.segmentsJson).firstOrNull { it.starred }?.text
            (starred ?: r.displayText.replace("\n", " ")).take(150)
        }
    }
    var quote by remember { mutableStateOf("") }
    LaunchedEffect(defaultQuote) { quote = defaultQuote }

    var themeKey by remember { mutableStateOf("warm") }
    var maskPrivacy by remember { mutableStateOf(true) }
    var showQr by remember { mutableStateOf(true) }

    val theme = PosterThemes.ALL.firstOrNull { it.key == themeKey } ?: PosterThemes.WARM
    val qrUrl = "https://github.com/yutils/suishengji"

    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, quote, themeKey, maskPrivacy, showQr, record?.id) {
        value = withContext(Dispatchers.Default) {
            val r = record
            val safeQuote = if (maskPrivacy) PrivacyMasker.mask(quote).first else quote
            val meta = if (r != null) L10n.t("{0} · {1} 字 · {2}", FormatUtils.durationShort(r.durationMs), r.charCount, Scenes.labelOf(r.scene)) else L10n.t("TinyASR INT4 · 中英离线双模型")
            val titleLine = if (r != null) (if (maskPrivacy) PrivacyMasker.mask(r.title).first else r.title) else L10n.t("GitHub 开源搜索：yutils/suishengji")
            val peaks = if (r != null) runCatching { val a = JSONArray(r.waveformPeaks); (0 until a.length()).map { a.getInt(it) } }.getOrDefault(emptyList()) else emptyList()
            PosterRenderer.render(safeQuote, meta, titleLine, theme, qrUrl, showQr, peaks)
        }
    }

    val safSaveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val bmp = bitmap
        if (uri != null && bmp != null) {
            scope.launch {
                runCatching { PosterRenderer.writeBitmapToSaf(container.context, uri, bmp) }
                    .onSuccess {
                        container.settingsStore.localPosterCount = container.settingsStore.localPosterCount + 1
                        notify(L10n.t("海报已保存到所选位置"))
                    }
                    .onFailure { notify(L10n.t("保存失败：{0}", it.message)) }
            }
        }
    }

    fun sharePoster() {
        val bmp = bitmap ?: run { notify(L10n.t("海报正在绘制中…")); return }
        scope.launch(Dispatchers.IO) {
            runCatching {
                val f = PosterRenderer.writeToShareCache(container.context, bmp)
                ExportManager.shareFile(container.context, f, "image/png", L10n.t("分享海报"))
            }.onSuccess {
                container.settingsStore.localPosterCount = container.settingsStore.localPosterCount + 1
            }.onFailure { notify(L10n.t("分享失败：{0}", it.message)) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(title = if (recordId != null) L10n.t("金句分享海报") else L10n.t("专属推荐海报"), onBack = onBack)

        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Live preview
            Box(
                modifier = Modifier.fillMaxWidth().aspectRatio(0.75f).clip(RoundedCornerShape(22.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    androidx.compose.foundation.Image(
                        bitmap = bmp.asImageBitmap(), contentDescription = L10n.t("海报预览"),
                        contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CircularProgressIndicator()
                }
            }

            OutlinedTextField(
                value = quote, onValueChange = { if (it.length <= 300) quote = it },
                label = { Text(L10n.t("海报金句内容（建议 30～140 字最美观）")) },
                modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6, shape = RoundedCornerShape(14.dp)
            )

            Text(L10n.t("选择主题配色"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PosterThemes.ALL.forEach { t ->
                    val selected = t.key == themeKey
                    Surface(
                        onClick = { themeKey = t.key },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = Color(t.bgTop),
                        border = androidx.compose.foundation.BorderStroke(if (selected) 2.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color(t.cardStroke))
                    ) {
                        Column(modifier = Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(modifier = Modifier.size(22.dp).clip(CircleShape).background(Color(t.accent)))
                            Spacer(Modifier.height(6.dp))
                            Text(t.name, style = MaterialTheme.typography.labelSmall, color = Color(t.primaryText), maxLines = 1)
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(L10n.t("隐藏手机号 / 身份证 / 邮箱"), style = MaterialTheme.typography.bodyMedium)
                    Text(L10n.t("默认开启，保护发布者隐私"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = maskPrivacy, onCheckedChange = { maskPrivacy = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L10n.t("显示品牌角标与推荐二维码"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = showQr, onCheckedChange = { showQr = it })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val bmp = bitmap ?: return@Button
                        if (Build.VERSION.SDK_INT >= 29) {
                            scope.launch(Dispatchers.IO) {
                                val uri = PosterRenderer.saveToGallery(container.context, bmp)
                                if (uri != null) {
                                    container.settingsStore.localPosterCount = container.settingsStore.localPosterCount + 1
                                    notify(L10n.t("海报已保存到相册（Pictures/随声记）"))
                                } else {
                                    safSaveLauncher.launch(L10n.t("随声记海报_{0}.png", System.currentTimeMillis()))
                                }
                            }
                        } else {
                            safSaveLauncher.launch(L10n.t("随声记海报_{0}.png", System.currentTimeMillis()))
                        }
                    },
                    modifier = Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(AppIcons.Download, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L10n.t("保存海报"))
                }
                Button(
                    onClick = { sharePoster() },
                    modifier = Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(AppIcons.Share, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L10n.t("分享给朋友"))
                }
            }
        }
    }
}
