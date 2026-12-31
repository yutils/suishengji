package io.github.yutils.suishengji.ui.screens

import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yutils.suishengji.core.asr.ContextBias
import io.github.yutils.suishengji.core.text.DiffEngine
import io.github.yutils.suishengji.core.asr.Segment
import io.github.yutils.suishengji.core.asr.SegmentBuilder
import io.github.yutils.suishengji.core.asr.SegmentCodec
import io.github.yutils.suishengji.core.asr.WordCodec
import io.github.yutils.suishengji.core.asr.WordItem
import io.github.yutils.suishengji.core.asr.WordJoiner
import io.github.yutils.suishengji.core.data.TranscriptRecord
import io.github.yutils.suishengji.core.text.InsightsAnalyzer
import io.github.yutils.suishengji.core.text.LocalInsights
import io.github.yutils.suishengji.core.util.FormatUtils
import io.github.yutils.suishengji.share.ExportKind
import io.github.yutils.suishengji.share.ExportManager
import io.github.yutils.suishengji.ui.components.*
import io.github.yutils.suishengji.ui.theme.LocalContainer
import io.github.yutils.suishengji.ui.theme.LocalNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import io.github.yutils.suishengji.core.i18n.L10n

@Composable
fun DetailScreen(recordId: String, onBack: () -> Unit, onOpenPoster: (String) -> Unit) {
    val container = LocalContainer.current
    val nav = LocalNavigator.current
    val notify = LocalNotifier.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val revision by container.repo.revision.collectAsState()
    val refineMap by container.coordinator.refineProgress.collectAsState()
    val settings by container.settingsStore.settings.collectAsState()

    var record by remember { mutableStateOf<TranscriptRecord?>(null) }
    LaunchedEffect(recordId, revision) {
        record = withContext(Dispatchers.IO) { container.repo.getById(recordId) }
    }

    val r = record
    if (r == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    var mainTab by remember { mutableStateOf("transcript") } // transcript / insights / summary
    var viewMode by remember { mutableStateOf("segments") } // segments / diff / edit
    var showExport by remember { mutableStateOf(false) }
    var showToolbox by remember { mutableStateOf(false) }
    var showRefineDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var speakerTargetSeg by remember { mutableStateOf<Segment?>(null) }
    var editSegmentTarget by remember { mutableStateOf<Segment?>(null) }
    var editSegmentText by remember { mutableStateOf("") }
    var highlightKeyword by remember { mutableStateOf("") }
    var findQuery by remember { mutableStateOf("") }
    var showFindBar by remember { mutableStateOf(false) }
    var followScroll by remember { mutableStateOf(true) }
    var wordHighlight by remember { mutableStateOf(settings.wordHighlight) }
    var showDiffResult by remember { mutableStateOf<io.github.yutils.suishengji.core.text.DiffSummary?>(null) }

    // Editor state & undo stack
    var editorText by remember { mutableStateOf(r.displayText) }
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }
    LaunchedEffect(r.id) { editorText = r.displayText }

    // Summary state
    var summaryDraft by remember { mutableStateOf(r.notesSummary) }
    LaunchedEffect(r.id) { summaryDraft = r.notesSummary }

    // Media player
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playerReady by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableStateOf(0L) }
    var playerDuration by remember { mutableStateOf(r.durationMs) }
    var speedIdx by remember { mutableStateOf(0) }
    val speeds = listOf(1.0f, 1.25f, 1.5f, 2.0f, 0.75f)

    DisposableEffect(r.id, r.audioPath, r.audioExists) {
        var mp: MediaPlayer? = null
        if (r.audioExists && !r.audioPath.isNullOrBlank() && java.io.File(r.audioPath).exists()) {
            try {
                mp = MediaPlayer().apply {
                    setDataSource(r.audioPath)
                    setOnPreparedListener {
                        playerReady = true
                        playerDuration = it.duration.toLong().coerceAtLeast(1)
                    }
                    setOnCompletionListener {
                        isPlaying = false
                        positionMs = playerDuration
                    }
                    prepareAsync()
                }
            } catch (e: Exception) {
                notify(L10n.t("音频播放器初始化失败：{0}", e.message))
            }
        }
        player = mp
        playerReady = false
        isPlaying = false
        positionMs = 0L
        onDispose {
            runCatching { mp?.release() }
            player = null
        }
    }

    LaunchedEffect(isPlaying, playerReady) {
        while (isPlaying && playerReady) {
            val p = runCatching { player?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)
            positionMs = p
            delay(90)
        }
    }

    fun playPause() {
        val mp = player ?: run {
            notify(L10n.t("当前没有可播放的音频文件（示例笔记或未保留音频）"))
            return
        }
        if (!playerReady) { notify(L10n.t("音频正在准备…")); return }
        runCatching {
            if (isPlaying) { mp.pause(); isPlaying = false }
            else {
                runCatching { mp.playbackParams = mp.playbackParams.setSpeed(speeds[speedIdx]) }
                mp.start(); isPlaying = true
            }
        }
    }

    fun seekToMs(ms: Long, autoPlay: Boolean = false) {
        val mp = player ?: run {
            if (r.isSample) notify(L10n.t("这是内置示例笔记，未附带真实音频"))
            else notify(L10n.t("音频文件未保留或已被清理"))
            return
        }
        if (!playerReady) return
        runCatching {
            mp.seekTo(ms.coerceIn(0L, playerDuration).toInt())
            positionMs = ms
            if (autoPlay && !isPlaying) { mp.start(); isPlaying = true }
        }
    }

    fun pushUndo(prev: String) {
        undoStack.add(prev)
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun applyEditedText(newText: String, toastMsg: String) {
        pushUndo(record?.displayText ?: editorText)
        editorText = newText
        viewMode = "edit"
        scope.launch {
            container.repo.updateFields(recordId) { cur ->
                val oldSegs = SegmentCodec.fromJson(cur.segmentsJson)
                val newSegs = SegmentBuilder.textToSegments(newText, cur.durationMs).mapIndexed { i, s ->
                    val m = oldSegs.getOrNull(i)
                    s.copy(speaker = m?.speaker ?: "", starred = m?.starred ?: false, edited = true)
                }
                cur.copy(
                    editedText = newText, activeVersion = "edited", charCount = WordJoiner.nonBlankChars(newText),
                    wordCountEn = WordJoiner.englishWordCount(newText),
                    wordsJson = "[]", segmentsJson = SegmentCodec.toJson(newSegs)
                )
            }
            notify(toastMsg)
        }
    }

    fun switchVersion(v: String) {
        scope.launch {
            container.repo.updateFields(recordId) { cur ->
                when (v) {
                    "refined" -> {
                        val wj = cur.refinedWordsJson
                        val segs = SegmentCodec.rebuildPreservingMarks(SegmentCodec.fromJson(cur.segmentsJson), WordCodec.fromJson(wj))
                        cur.copy(activeVersion = "refined", wordsJson = wj, segmentsJson = SegmentCodec.toJson(segs), charCount = WordJoiner.nonBlankChars(cur.refinedText.ifEmpty { cur.firstPassText }))
                    }
                    "first" -> {
                        val wj = cur.firstWordsJson
                        val segs = SegmentCodec.rebuildPreservingMarks(SegmentCodec.fromJson(cur.segmentsJson), WordCodec.fromJson(wj))
                        cur.copy(activeVersion = "first", wordsJson = wj, segmentsJson = SegmentCodec.toJson(segs), charCount = WordJoiner.nonBlankChars(cur.firstPassText))
                    }
                    else -> cur.copy(activeVersion = "edited")
                }
            }
        }
    }

    val segments = remember(r.segmentsJson) { SegmentCodec.fromJson(r.segmentsJson) }
    val words = remember(r.wordsJson) { WordCodec.fromJson(r.wordsJson) }
    val peaks = remember(r.waveformPeaks) {
        runCatching { val a = JSONArray(r.waveformPeaks); (0 until a.length()).map { a.getInt(it) } }.getOrDefault(emptyList())
    }

    // Active segment index for follow highlight
    val activeSegIndex = remember(positionMs, segments, isPlaying) {
        if (!isPlaying) -1 else segments.indexOfFirst { positionMs in it.startMs..it.endMs }.let { idx ->
            if (idx >= 0) idx else segments.indexOfLast { it.startMs <= positionMs }.takeIf { it >= 0 } ?: -1
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(activeSegIndex, followScroll, viewMode, mainTab) {
        if (followScroll && activeSegIndex >= 0 && mainTab == "transcript" && viewMode == "segments") {
            runCatching { listState.animateScrollToItem(activeSegIndex) }
        }
    }

    LaunchedEffect(viewMode, r.firstPassText, r.refinedText) {
        if (viewMode == "diff") {
            showDiffResult = withContext(Dispatchers.Default) { DiffEngine.compare(r.firstPassText, r.refinedText) }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(
            title = r.title,
            onBack = onBack,
            titleMaxLines = 2,
            actions = {
                Box {
                    IconButton(onClick = { moreMenuOpen = true }) {
                        Icon(AppIcons.MoreVert, contentDescription = L10n.t("更多操作"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(L10n.t(if (r.isStarred) "取消收藏" else "收藏")) },
                            leadingIcon = {
                                Icon(
                                    if (r.isStarred) AppIcons.StarFilled else AppIcons.Star,
                                    contentDescription = null,
                                    tint = if (r.isStarred) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            onClick = {
                                moreMenuOpen = false
                                scope.launch {
                                    val newStar = !r.isStarred
                                    container.repo.updateFields(r.id) { it.copy(isStarred = newStar) }
                                    notify(if (newStar) L10n.t("已加入收藏") else L10n.t("已取消收藏"))
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(L10n.t("导出与分享")) },
                            leadingIcon = { Icon(AppIcons.Share, contentDescription = null) },
                            onClick = { moreMenuOpen = false; showExport = true }
                        )
                        DropdownMenuItem(
                            text = { Text(L10n.t("生成金句海报")) },
                            leadingIcon = { Icon(AppIcons.Sparkles, contentDescription = null) },
                            onClick = { moreMenuOpen = false; onOpenPoster(r.id) }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                        DropdownMenuItem(
                            text = { Text(L10n.t("移入回收站"), color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(AppIcons.Trash, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { moreMenuOpen = false; confirmDelete = true }
                        )
                    }
                }
            }
        )

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            SegmentedSwitch(
                options = listOf("transcript" to L10n.t("文稿"), "insights" to L10n.t("本地洞察"), "summary" to L10n.t("纪要")),
                selected = mainTab, onSelect = { mainTab = it }
            )
        }
        Spacer(Modifier.height(8.dp))

        // Refine running bar
        val rp = refineMap[r.id]
        if (rp != null || r.refineStatus == "RUNNING") {
            SectionCard(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), contentPadding = PaddingValues(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (rp != null) L10n.t("二遍精修中 {0}% · {1}×", (rp.progress * 100).toInt(), String.format("%.1f", rp.speedX)) else L10n.t("正在精修…"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { container.coordinator.cancelRefine(r.id) }) { Text(L10n.t("取消"), style = MaterialTheme.typography.labelSmall) }
                }
                LinearProgressIndicator(progress = { (rp?.progress ?: 0.2f).coerceIn(0.02f, 1f) }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)))
            }
        }

        when (mainTab) {
            "transcript" -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Player card
                    if (!r.isSample || r.audioExists) {
                        SectionCard(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), contentPadding = PaddingValues(12.dp)) {
                            SeekableWaveform(
                                peaks = peaks,
                                progress = if (playerDuration > 0) (positionMs.toFloat() / playerDuration).coerceIn(0f, 1f) else 0f,
                                onSeek = if (playerReady) ({ frac -> seekToMs((frac * playerDuration).toLong()) }) else null
                            )
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${FormatUtils.durationShort(positionMs)} / ${FormatUtils.durationShort(playerDuration)}",
                                    style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { seekToMs(positionMs - 15000) }, modifier = Modifier.size(36.dp)) { Icon(AppIcons.SkipBack, L10n.t("-15秒"), modifier = Modifier.size(20.dp)) }
                                IconButton(onClick = { playPause() }, modifier = Modifier.size(44.dp)) {
                                    Icon(if (isPlaying) AppIcons.Pause else AppIcons.PlayCircle, L10n.t("播放/暂停"), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                                }
                                IconButton(onClick = { seekToMs(positionMs + 15000) }, modifier = Modifier.size(36.dp)) { Icon(AppIcons.SkipForward, L10n.t("+15秒"), modifier = Modifier.size(20.dp)) }
                                TextButton(onClick = {
                                    speedIdx = (speedIdx + 1) % speeds.size
                                    val sp = speeds[speedIdx]
                                    runCatching { player?.let { it.playbackParams = it.playbackParams.setSpeed(sp) } }
                                }, modifier = Modifier.size(width = 52.dp, height = 36.dp), contentPadding = PaddingValues(0.dp)) {
                                    Text("${speeds[speedIdx]}x", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(selected = followScroll, onClick = { followScroll = !followScroll }, label = { Text(L10n.t("跟随"), style = MaterialTheme.typography.labelSmall) })
                                Spacer(Modifier.width(8.dp))
                                FilterChip(selected = wordHighlight, onClick = { wordHighlight = !wordHighlight }, label = { Text(L10n.t("词级高亮"), style = MaterialTheme.typography.labelSmall) })
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { viewMode = if (viewMode == "edit") "segments" else "edit"; editorText = r.displayText }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                    Text(if (viewMode == "edit") L10n.t("退出编辑") else L10n.t("编辑全文"), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f), shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).fillMaxWidth()
                        ) {
                            Text(L10n.t("内置示例笔记（无音频）：可体验文稿、洞察、纪要和海报。开始录音即可生成可回听的专属文稿。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
                        }
                    }

                    // Sub controls
                    Row(modifier = Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SegmentedSwitch(
                            options = listOf("segments" to L10n.t("分段"), "diff" to L10n.t("精修对照"), "edit" to L10n.t("全文编辑")),
                            selected = viewMode, onSelect = {
                                viewMode = it
                                if (it == "edit") editorText = r.displayText
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (viewMode == "segments") {
                            listOf("refined" to L10n.t("精修稿"), "first" to L10n.t("初稿"), "edited" to L10n.t("手动稿")).forEach { (k, l) ->
                                val enabled = k != "refined" || r.refinedText.isNotBlank() || r.refineStatus == "DONE"
                                val alsoEdited = k != "edited" || r.editedText != null
                                FilterChip(
                                    selected = r.activeVersion == k,
                                    onClick = { if (enabled && alsoEdited) switchVersion(k) else notify(if (!alsoEdited) L10n.t("尚未手动修改文稿") else L10n.t("精修稿尚未生成，可点击右上角或工具栏重跑精修")) },
                                    label = { Text(l, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        TextButton(onClick = { showFindBar = !showFindBar }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Icon(AppIcons.Search, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(L10n.t("查找"), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        TextButton(onClick = { showToolbox = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text(L10n.t("工具箱"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                        }
                        TextButton(
                            onClick = { if (!r.isSample && r.audioExists) showRefineDialog = true else notify(if (r.isSample) L10n.t("示例笔记无音频可重跑，请录音体验真实精修") else L10n.t("当前未保留音频文件，无法重新识别")) },
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) { Text(L10n.t("重精修"), style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    }

                    if (showFindBar) {
                        Row(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = findQuery, onValueChange = { findQuery = it },
                                placeholder = { Text(L10n.t("在本文中查找关键词…")) }, singleLine = true,
                                modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)
                            )
                            TextButton(onClick = { showFindBar = false; findQuery = "" }) { Text(L10n.t("关闭")) }
                        }
                    }

                    when (viewMode) {
                        "segments" -> {
                            val activeFilter = findQuery.trim().ifEmpty { highlightKeyword }
                            if (highlightKeyword.isNotEmpty() && findQuery.isEmpty()) {
                                Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(L10n.t("已高亮关键词「{0}」", highlightKeyword), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { highlightKeyword = "" }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(L10n.t("清除")) }
                                }
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                itemsIndexed(segments, key = { _, s -> s.id }) { idx, seg ->
                                    val isActive = activeSegIndex == idx
                                    val bg = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(bg, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                FormatUtils.durationShort(seg.startMs),
                                                fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.clickable { seekToMs(seg.startMs, autoPlay = false) }.padding(vertical = 4.dp, horizontal = 4.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            PillTag(
                                                if (seg.speaker.isBlank()) L10n.t("标角色") else seg.speaker,
                                                containerColor = if (seg.speaker.isNotBlank()) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = if (seg.speaker.isNotBlank()) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                onClick = { speakerTargetSeg = seg }
                                            )
                                            Spacer(Modifier.weight(1f))
                                            IconButton(onClick = { editSegmentTarget = seg; editSegmentText = seg.text }, modifier = Modifier.size(32.dp)) {
                                                Icon(AppIcons.Edit, L10n.t("编辑本句"), modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    val updated = segments.map { if (it.id == seg.id) it.copy(starred = !it.starred) else it }
                                                    container.repo.updateFields(r.id) { it.copy(segmentsJson = SegmentCodec.toJson(updated)) }
                                                }
                                            }, modifier = Modifier.size(32.dp)) {
                                                Icon(
                                                    if (seg.starred) AppIcons.StarFilled else AppIcons.Star,
                                                    L10n.t("星标重点"), modifier = Modifier.size(18.dp),
                                                    tint = if (seg.starred) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            text = buildSegmentAnnotatedString(
                                                text = seg.text, seg = seg, words = if (wordHighlight) words else emptyList(),
                                                positionSec = (positionMs / 1000f), highlightWord = wordHighlight && isActive,
                                                searchQuery = activeFilter,
                                                baseColor = MaterialTheme.colorScheme.onSurface,
                                                highlightBg = MaterialTheme.colorScheme.primaryContainer,
                                                searchBg = MaterialTheme.colorScheme.secondaryContainer
                                            ),
                                            fontSize = 17.sp, lineHeight = 27.sp,
                                            modifier = Modifier.fillMaxWidth().clickable { seekToMs(seg.startMs, autoPlay = r.audioExists) }.padding(vertical = 2.dp)
                                        )
                                    }
                                }
                                if (segments.isEmpty()) {
                                    item {
                                        Text(r.displayText.ifBlank { L10n.t("（暂无文本，可点击「重精修」或重新导入识别）") }, fontSize = 17.sp, lineHeight = 28.sp, modifier = Modifier.padding(8.dp))
                                    }
                                }
                            }
                        }

                        "diff" -> {
                            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
                                val diff = showDiffResult
                                if (diff == null) {
                                    Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                                } else if (r.refinedText.isBlank()) {
                                    EmptyState(AppIcons.Refresh, L10n.t("尚未生成精修稿"), L10n.t("点击「重精修」使用二遍全上下文识别生成高精度版本"))
                                } else {
                                    SectionCard(contentPadding = PaddingValues(12.dp)) {
                                        Text(L10n.t("精修共调整 {0} 处：新增 {1} 字 / 删改 {2} 字", diff.hunks, diff.insertedChars, diff.deletedChars), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Spacer(Modifier.height(6.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primaryContainer))
                                                Spacer(Modifier.width(4.dp)); Text(L10n.t("精修修改/新增"), style = MaterialTheme.typography.labelSmall)
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.error.copy(alpha = 0.25f)))
                                                Spacer(Modifier.width(4.dp)); Text(L10n.t("初稿被删文字"), style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    val insBg = MaterialTheme.colorScheme.primaryContainer
                                    val insFg = MaterialTheme.colorScheme.onPrimaryContainer
                                    val delBg = MaterialTheme.colorScheme.error.copy(alpha = 0.13f)
                                    val delFg = MaterialTheme.colorScheme.error
                                    Text(
                                        buildAnnotatedString {
                                            diff.parts.forEach { p ->
                                                when (p.type) {
                                                    0 -> withStyle(SpanStyle()) { append(p.text) }
                                                    1 -> withStyle(SpanStyle(background = insBg, color = insFg)) { append(p.text) }
                                                    else -> withStyle(SpanStyle(background = delBg, color = delFg, textDecoration = TextDecoration.LineThrough)) { append(p.text) }
                                                }
                                            }
                                        },
                                        fontSize = 16.sp, lineHeight = 28.sp
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedButton(onClick = { switchVersion("first"); viewMode = "segments" }, modifier = Modifier.weight(1f)) { Text(L10n.t("使用初稿")) }
                                        Button(onClick = { switchVersion("refined"); viewMode = "segments" }, modifier = Modifier.weight(1f)) { Text(L10n.t("采用精修稿")) }
                                    }
                                }
                            }
                        }

                        "edit" -> {
                            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            if (undoStack.isNotEmpty()) {
                                                val prev = undoStack.removeAt(undoStack.lastIndex)
                                                redoStack.add(editorText)
                                                editorText = prev
                                            }
                                        }, enabled = undoStack.isNotEmpty(), modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)
                                    ) { Text(L10n.t("撤销"), style = MaterialTheme.typography.labelSmall) }
                                    OutlinedButton(
                                        onClick = {
                                            if (redoStack.isNotEmpty()) {
                                                val next = redoStack.removeAt(redoStack.lastIndex)
                                                undoStack.add(editorText)
                                                editorText = next
                                            }
                                        }, enabled = redoStack.isNotEmpty(), modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)
                                    ) { Text(L10n.t("重做"), style = MaterialTheme.typography.labelSmall) }
                                    Button(
                                        onClick = { applyEditedText(editorText, L10n.t("已保存手动修改稿")) },
                                        modifier = Modifier.weight(1.4f), contentPadding = PaddingValues(4.dp)
                                    ) { Text(L10n.t("保存修改"), style = MaterialTheme.typography.labelSmall) }
                                }
                                OutlinedTextField(
                                    value = editorText,
                                    onValueChange = { editorText = it },
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, lineHeight = 26.sp)
                                )
                            }
                        }
                    }
                }
            }

            "insights" -> {
                InsightsTabContent(
                    record = r, segments = segments,
                    onJumpToSegment = { seg ->
                        mainTab = "transcript"
                        viewMode = "segments"
                        highlightKeyword = ""
                        seekToMs(seg.startMs, autoPlay = r.audioExists)
                    },
                    onFilterKeyword = { kw ->
                        mainTab = "transcript"
                        viewMode = "segments"
                        highlightKeyword = kw
                        findQuery = ""
                    },
                    onWriteSummary = { md ->
                        summaryDraft = md
                        scope.launch { container.repo.updateFields(r.id) { it.copy(notesSummary = md) } }
                        notify(L10n.t("已写入「纪要」页，可继续编辑后导出"))
                    }
                )
            }

            "summary" -> {
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val md = buildMeetingSummaryMarkdown(r, segments)
                                summaryDraft = md
                            },
                            modifier = Modifier.weight(1.4f), contentPadding = PaddingValues(6.dp)
                        ) { Text(L10n.t("生成结构化初稿"), style = MaterialTheme.typography.labelSmall) }
                        OutlinedButton(
                            onClick = {
                                scope.launch { container.repo.updateFields(r.id) { it.copy(notesSummary = summaryDraft) } }
                                notify(L10n.t("纪要已保存到本地"))
                            },
                            modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)
                        ) { Text(L10n.t("保存"), style = MaterialTheme.typography.labelSmall) }
                        Button(
                            onClick = {
                                val shareText = summaryDraft.ifBlank { buildMeetingSummaryMarkdown(r, segments) }
                                ExportManager.shareText(container.context, shareText, r.title + L10n.t(" · 纪要"))
                            },
                            modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)
                        ) { Text(L10n.t("分享"), style = MaterialTheme.typography.labelSmall) }
                    }
                    OutlinedTextField(
                        value = summaryDraft,
                        onValueChange = { summaryDraft = it },
                        placeholder = { Text(L10n.t("点击上方「生成结构化初稿」一键汇总星标重点与正文，也可以直接手写纪要…")) },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, lineHeight = 24.sp)
                    )
                    val mdExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
                        if (uri != null) {
                            scope.launch {
                                runCatching { ExportManager.writeTextToUri(container.context, uri, summaryDraft.ifBlank { buildMeetingSummaryMarkdown(r, segments) }) }
                                    .onSuccess { notify(L10n.t("Markdown 纪要已保存")) }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch { container.repo.updateFields(r.id) { it.copy(notesSummary = summaryDraft) } }
                            mdExportLauncher.launch(L10n.t("{0}_纪要.md", ExportManager.safeFileName(r.title)))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(AppIcons.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L10n.t("导出 Markdown 纪要 (.md)"))
                    }
                }
            }
        }
    }

    if (showExport) {
        ExportOptionsDialog(record = r, onDismiss = { showExport = false }, openPoster = { onOpenPoster(r.id) })
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(L10n.t("移入回收站？")) },
            text = { Text(L10n.t("确定将这篇记录移入回收站吗？30 天内可在「全部记录 → 回收站」恢复。")) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        confirmDelete = false
                        // 先释放播放器并取消可能的精修任务，再移入 30 天回收站并退出详情页
                        runCatching { player?.release() }
                        player = null
                        playerReady = false
                        isPlaying = false
                        container.coordinator.cancelRefine(r.id)
                        scope.launch {
                            container.repo.softDelete(listOf(r.id))
                            if (container.coordinator.liveState.value.phase == "SAVED") {
                                container.coordinator.consumeLiveSessionUiReset()
                            }
                            onBack()
                            // 若详情来自实时转写已保存页（栈底还有 "live"），一并退出避免停在旧已保存页
                            if (nav.pushed.lastOrNull() == "live") {
                                nav.pop()
                            }
                            notify(L10n.t("已移入回收站，30 天内可恢复"))
                        }
                    }
                ) { Text(L10n.t("移入回收站")) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(L10n.t("取消")) } }
        )
    }
    if (showToolbox) {
        ToolboxDialog(
            record = r, converter = container.scriptConverter,
            onApplySegments = { segs, _, msg ->
                scope.launch { container.repo.updateFields(r.id) { it.copy(segmentsJson = SegmentCodec.toJson(segs)) } }
                notify(msg)
            },
            onApplyFullText = { txt, msg -> applyEditedText(txt, msg) },
            onDismiss = { showToolbox = false }
        )
    }
    speakerTargetSeg?.let { seg ->
        SpeakerPickerDialog(
            currentSpeaker = seg.speaker,
            onSelect = { name ->
                scope.launch {
                    val updated = segments.map { if (it.id == seg.id) it.copy(speaker = name) else it }
                    container.repo.updateFields(r.id) { it.copy(segmentsJson = SegmentCodec.toJson(updated)) }
                }
                speakerTargetSeg = null
            },
            onDismiss = { speakerTargetSeg = null }
        )
    }
    if (editSegmentTarget != null) {
        AlertDialog(
            onDismissRequest = { editSegmentTarget = null },
            title = { Text(L10n.t("编辑这一句（{0}）", FormatUtils.durationShort(editSegmentTarget!!.startMs))) },
            text = { OutlinedTextField(value = editSegmentText, onValueChange = { editSegmentText = it }, minLines = 3, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    val target = editSegmentTarget!!
                    val updated = segments.map { if (it.id == target.id) it.copy(text = editSegmentText.trim(), edited = true) else it }
                    scope.launch {
                        container.repo.updateFields(r.id) { cur ->
                            val txt = SegmentCodec.toJson(updated)
                            val display = io.github.yutils.suishengji.core.asr.SegmentText.render(updated)
                            cur.copy(
                                segmentsJson = txt,
                                editedText = if (cur.activeVersion == "edited" || cur.activeVersion != "refined") display else cur.editedText,
                                refinedText = if (cur.activeVersion == "refined") display else cur.refinedText,
                                firstPassText = if (cur.activeVersion == "first") display else cur.firstPassText,
                                activeVersion = cur.activeVersion,
                                charCount = WordJoiner.nonBlankChars(display)
                            )
                        }
                    }
                    editSegmentTarget = null
                    notify(L10n.t("本句已校订"))
                }) { Text(L10n.t("保存")) }
            },
            dismissButton = { TextButton(onClick = { editSegmentTarget = null }) { Text(L10n.t("取消")) } }
        )
    }

    if (showRefineDialog) {
        RefineOptionsDialog(
            record = r,
            onStart = { lang, bias, beam ->
                showRefineDialog = false
                container.coordinator.startRefineRecord(r.id, langOverride = lang, biasOverride = bias, beamOverride = beam)
                notify(L10n.t("已开始重新精修，过程中仍可正常使用初稿"))
            },
            onDismiss = { showRefineDialog = false }
        )
    }
}

@Composable
private fun RefineOptionsDialog(record: TranscriptRecord, onStart: (String, ContextBias, Int) -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val options = container.coordinator.installedLanguageOptions()
    var lang by remember { mutableStateOf(record.languageCode.ifBlank { "zh-Hans" }) }
    var bias by remember { mutableStateOf(ContextBias.fromJson(record.contextJson)) }
    var beam by remember { mutableStateOf(container.settingsStore.settings.value.refineBeam) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L10n.t("重新精修参数")) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L10n.t("识别语言"), style = MaterialTheme.typography.labelLarge)
                options.forEach { (code, label) ->
                    Row(modifier = Modifier.fillMaxWidth().clickable { lang = code }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = lang == code, onClick = { lang = code })
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                HorizontalDivider()
                Text(L10n.t("热词上下文偏置（模型原生 set_context）"), style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(value = bias.title, onValueChange = { bias = bias.copy(title = it) }, label = { Text(L10n.t("核心人名/专名（权重最高）")) }, modifier = Modifier.fillMaxWidth(), maxLines = 2)
                OutlinedTextField(value = bias.caption, onValueChange = { bias = bias.copy(caption = it) }, label = { Text(L10n.t("主题关键词/术语（中优先）")) }, modifier = Modifier.fillMaxWidth(), maxLines = 2)
                OutlinedTextField(value = bias.description, onValueChange = { bias = bias.copy(description = it) }, label = { Text(L10n.t("背景说明与补充词")) }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
                Text(L10n.t("偏置强度 score = {0}（过高易误伤日常词）", String.format("%.1f", bias.score)), style = MaterialTheme.typography.bodySmall)
                Slider(value = bias.score, onValueChange = { bias = bias.copy(score = it) }, valueRange = 0.8f..2.5f, steps = 16)
                Text(L10n.t("精修策略（beam）"), style = MaterialTheme.typography.labelLarge)
                SegmentedSwitch(
                    options = listOf("4" to L10n.t("精准 beam=4"), "2" to L10n.t("均衡 2"), "1" to L10n.t("极速 1")),
                    selected = beam.toString(), onSelect = { beam = it.toInt() }
                )
            }
        },
        confirmButton = { Button(onClick = { onStart(lang, bias, beam) }) { Text(L10n.t("开始精修")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.t("取消")) } }
    )
}

private fun buildSegmentAnnotatedString(
    text: String,
    seg: Segment,
    words: List<WordItem>,
    positionSec: Float,
    highlightWord: Boolean,
    searchQuery: String,
    baseColor: Color,
    highlightBg: Color,
    searchBg: Color
): AnnotatedString {
    return buildAnnotatedString {
        withStyle(SpanStyle(color = baseColor)) { append(text) }
        // Search highlight
        val q = searchQuery.trim()
        if (q.isNotEmpty()) {
            var idx = 0
            while (idx < text.length) {
                val f = text.indexOf(q, idx, ignoreCase = true)
                if (f < 0) break
                addStyle(SpanStyle(background = searchBg, fontWeight = FontWeight.SemiBold), f, f + q.length)
                idx = f + q.length
            }
        }
        if (highlightWord && words.isNotEmpty()) {
            val segWords = words.filter { it.start * 1000f >= seg.startMs - 200 && it.start * 1000f <= seg.endMs + 300 && it.text.isNotBlank() && it.text != "\n" }
            var cursor = 0
            for (w in segWords) {
                val clean = w.text.trim()
                if (clean.isEmpty()) continue
                val found = text.indexOf(clean, cursor)
                if (found >= 0) {
                    if (positionSec >= w.start - 0.04f && positionSec <= w.end + 0.12f) {
                        addStyle(SpanStyle(background = highlightBg, color = baseColor, fontWeight = FontWeight.Bold), found, found + clean.length)
                        addStyle(SpanStyle(background = highlightBg), found, found + clean.length)
                    }
                    cursor = found + clean.length
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun InsightsTabContent(
    record: TranscriptRecord,
    segments: List<Segment>,
    onJumpToSegment: (Segment) -> Unit,
    onFilterKeyword: (String) -> Unit,
    onWriteSummary: (String) -> Unit
) {
    val insights by produceState<LocalInsights?>(initialValue = null, record.id, record.displayText, record.segmentsJson) {
        value = withContext(Dispatchers.Default) { InsightsAnalyzer.analyze(record, segments) }
    }

    val checkedActions = remember { mutableStateOf(setOf<String>()) }

    if (insights == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val ins = insights!!

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(L10n.t("音频时长"), FormatUtils.durationShort(ins.durationMs), modifier = Modifier.weight(1f))
                    StatTile(L10n.t("非空白字数"), ins.charCount.toString(), unit = L10n.t("字"), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(L10n.t("平均语速"), ins.avgCharsPerMin.toString(), unit = L10n.t("字/分"), modifier = Modifier.weight(1f))
                    StatTile(L10n.t("二遍实测倍率"), if (record.rtfSpeed > 0) String.format("%.1f", record.rtfSpeed) else "—", unit = if (record.rtfSpeed > 0) "×" else L10n.t("未测"), modifier = Modifier.weight(1f))
                }
            }
        }

        item {
            SectionCard {
                Text(L10n.t("语速节奏分布（单位：字/分钟）"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(L10n.t("根据分段字数与起止时间换算，峰值处通常为重点强调或语速加快片段"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                SpeechRateLineChart(ins.rateBuckets)
            }
        }

        item {
            SectionCard {
                Text(L10n.t("高频关键词 Top {0}（点击词可在全文高亮）", ins.topKeywords.size), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                KeywordBarChart(ins.topKeywords, onClick = onFilterKeyword)
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L10n.t("重点句候选 Top {0}", ins.keyPoints.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                }
                Text(L10n.t("信号词 + 数字密度 + 词库命中规则打分（非大模型生成）"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                if (ins.keyPoints.isEmpty()) {
                    Text(L10n.t("暂无明显重点句，试试在文稿中星标关键句子。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ins.keyPoints.forEach { kp ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(kp.text, style = MaterialTheme.typography.bodyMedium)
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = {
                                    segments.firstOrNull { it.id == kp.segmentId }?.let { onJumpToSegment(it) }
                                }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                                    Icon(AppIcons.Play, null, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text(FormatUtils.durationShort(kp.startMs), style = MaterialTheme.typography.labelSmall)
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(
                                    onClick = {
                                        val base = buildMeetingSummaryMarkdown(record, segments, listOf(kp.text))
                                        onWriteSummary(base)
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) { Text(L10n.t("写入纪要"), style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionCard {
                Text(L10n.t("待办 / 行动项候选（勾选后写入纪要）"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                if (ins.actionCandidates.isEmpty()) {
                    Text(L10n.t("未识别到明确的行动信号词句子（如「需要、负责、下周、提交、截止」等）。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ins.actionCandidates.forEach { c ->
                        Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 3.dp)) {
                            Checkbox(
                                checked = checkedActions.value.contains(c.text),
                                onCheckedChange = { on ->
                                    checkedActions.value = if (on) checkedActions.value + c.text else checkedActions.value - c.text
                                }
                            )
                            Column(modifier = Modifier.weight(1f).padding(top = 8.dp)) {
                                Text(c.text, style = MaterialTheme.typography.bodyMedium)
                                Text(L10n.t("原句时间 {0}", FormatUtils.durationShort(c.startMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable {
                                    segments.firstOrNull { it.id == c.segmentId }?.let { onJumpToSegment(it) }
                                })
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            val chosen = ins.actionCandidates.map { it.text }.filter { checkedActions.value.contains(it) }
                            onWriteSummary(buildMeetingSummaryMarkdown(record, segments, ins.keyPoints.map { it.text }, chosen))
                        },
                        enabled = checkedActions.value.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(L10n.t("将 {0} 条已勾选待办写入纪要", checkedActions.value.size)) }
                }
            }
        }

        if (ins.dateMentions.isNotEmpty()) {
            item {
                SectionCard {
                    Text(L10n.t("文中提及的时间与日期线索"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ins.dateMentions.forEach { PillTag(it, MaterialTheme.colorScheme.surfaceVariant) }
                    }
                }
            }
        }

        item {
            Text(
                L10n.t("说明：以上内容均由本机规则算法从原文统计抽取，未使用云端大模型，也不会上传任何内容；请结合原音回听核对。手动说话人标签不是声纹分离。"),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}
