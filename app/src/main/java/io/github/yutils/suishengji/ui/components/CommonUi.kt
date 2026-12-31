package io.github.yutils.suishengji.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yutils.suishengji.R
import kotlin.math.max
import io.github.yutils.suishengji.core.i18n.L10n

@Composable
fun AppTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    titleMaxLines: Int = 1,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Surface(color = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = 56.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(AppIcons.ChevronLeft, contentDescription = L10n.t("返回"), modifier = Modifier.size(26.dp))
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title, style = MaterialTheme.typography.titleLarge, maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold
                )
                if (subtitle != null) {
                    Text(L10n.t(subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            actions()
        }
    }
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = if (onClick != null) modifier.clip(shape).clickable(onClick = onClick) else modifier,
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun PillTag(text: String, containerColor: Color = MaterialTheme.colorScheme.surfaceVariant, contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: (() -> Unit)? = null) {
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    ) {
        Text(
            L10n.t(text), color = contentColor, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SegmentedSwitch(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
    ) {
        Row(modifier = Modifier.padding(3.dp)) {
            for ((key, label) in options) {
                val active = key == selected
                Surface(
                    modifier = Modifier.weight(1f).padding(1.dp).clip(RoundedCornerShape(11.dp)).clickable { onSelect(key) },
                    shape = RoundedCornerShape(11.dp),
                    color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
                    shadowElevation = if (active) 1.dp else 0.dp
                ) {
                    Text(
                        label, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, description: String, actionText: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(L10n.t(title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        Text(L10n.t(description), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction, shape = RoundedCornerShape(12.dp)) { Text(L10n.t(actionText)) }
        }
    }
}

@Composable
fun LiveWaveformCanvas(bars: List<Float>, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Canvas(modifier = modifier) {
        val count = 56
        val gap = 4.dp.toPx()
        val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
        val step = max(1, bars.size / count)
        for (i in 0 until count) {
            val idx = if (bars.isEmpty()) -1 else (bars.size - (count - i) * 1).coerceAtLeast(0)
            val v = if (bars.isEmpty() || i >= count - bars.size) 0.07f
            else bars[idx].coerceIn(0.05f, 1f)
            val h = (size.height * v).coerceAtLeast(4.dp.toPx())
            val x = i * (barW + gap)
            val y = (size.height - h) / 2f
            drawRoundRect(color = color.copy(alpha = 0.45f + 0.55f * v), topLeft = Offset(x, y), size = Size(barW, h), cornerRadius = CornerRadius(barW / 2f))
        }
    }
}

@Composable
fun SeekableWaveform(
    peaks: List<Int>,
    progress: Float,
    onSeek: ((Float) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val played = MaterialTheme.colorScheme.primary
    val rest = MaterialTheme.colorScheme.outlineVariant
    val cursor = MaterialTheme.colorScheme.secondary
    var mods = modifier
        .fillMaxWidth()
        .height(76.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    if (onSeek != null) {
        mods = mods
            .pointerInput(onSeek) {
                detectTapGestures { offset ->
                    onSeek((offset.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(onSeek) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onSeek((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
    }
    Canvas(modifier = mods.padding(horizontal = 12.dp, vertical = 8.dp)) {
        val barCount = 96
        val gap = 2.4.dp.toPx()
        val w = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(1.5f)
        val maxPeak = (peaks.maxOrNull() ?: 80).coerceAtLeast(20)
        for (i in 0 until barCount) {
            val fraction = i.toFloat() / (barCount - 1)
            val p = if (peaks.isEmpty()) 0.35f + 0.3f * kotlin.math.abs(kotlin.math.sin(i * 0.37)).toFloat() else {
                val idx = (i * peaks.size / barCount).coerceIn(0, peaks.lastIndex)
                peaks[idx].toFloat() / maxPeak
            }.coerceIn(0.06f, 1f)
            val h = size.height * (0.12f + 0.88f * p)
            val x = i * (w + gap)
            val y = (size.height - h) / 2f
            drawRoundRect(color = if (fraction <= progress) played else rest, topLeft = Offset(x, y), size = Size(w, h), cornerRadius = CornerRadius(w / 2f))
        }
        val cx = (size.width * progress.coerceIn(0f, 1f)).coerceIn(1f, size.width - 1f)
        drawLine(cursor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
    }
}

@Composable
fun StatTile(label: String, value: String, unit: String = "", modifier: Modifier = Modifier, accent: Color = MaterialTheme.colorScheme.primary) {
    SectionCard(modifier = modifier, contentPadding = PaddingValues(14.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = accent, fontWeight = FontWeight.Bold, maxLines = 1)
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                Text(unit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp), maxLines = 1)
            }
        }
    }
}

@Composable
fun SpeechRateLineChart(buckets: List<Pair<String, Int>>, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val primaryArgb = primary.toArgb()
    Canvas(modifier = modifier.fillMaxWidth().height(172.dp)) {
        val left = 42.dp.toPx()
        val right = size.width - 14.dp.toPx()
        val top = 16.dp.toPx()
        val bottom = size.height - 30.dp.toPx()
        if (buckets.isEmpty() || right <= left) return@Canvas
        val maxVal = (buckets.maxOfOrNull { it.second } ?: 100).coerceAtLeast(40)
        val niceMax = ((maxVal + 39) / 40) * 40
        val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f
            color = textColor
            isAntiAlias = true
        }
        for (g in 0..2) {
            val y = bottom - (bottom - top) * (g / 2f)
            drawLine(grid, Offset(left, y), Offset(right, y), strokeWidth = 1.2.dp.toPx())
            val lbl = (niceMax * g / 2).toString()
            drawContext.canvas.nativeCanvas.drawText(lbl, 4.dp.toPx(), y + 7f, labelPaint)
        }
        val path = Path()
        val fillPath = Path()
        val stepX = if (buckets.size > 1) (right - left) / (buckets.size - 1) else 0f
        buckets.forEachIndexed { i, (_, v) ->
            val x = if (buckets.size == 1) (left + right) / 2 else left + i * stepX
            val y = bottom - (bottom - top) * (v.toFloat() / niceMax)
            if (i == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, bottom)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            if (i == buckets.lastIndex) {
                fillPath.lineTo(x, bottom)
                fillPath.close()
            }
            if (i == 0 || i == buckets.size - 1 || i == buckets.indexOf(buckets.maxByOrNull { it.second } ?: buckets[0])) {
                drawCircle(primary, radius = 3.5.dp.toPx(), center = Offset(x, y))
            }
        }
        drawPath(fillPath, brush = Brush.verticalGradient(listOf(primary.copy(alpha = 0.26f), Color.Transparent), startY = top, endY = bottom))
        drawPath(path, color = primary, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))

        // X labels
        drawContext.canvas.nativeCanvas.drawText(buckets.first().first, left, size.height - 4.dp.toPx(), labelPaint)
        if (buckets.size > 1) {
            val lastLabel = buckets.last().first
            drawContext.canvas.nativeCanvas.drawText(lastLabel, right - labelPaint.measureText(lastLabel), size.height - 4.dp.toPx(), labelPaint)
            drawContext.canvas.nativeCanvas.drawText(L10n.t("字/分钟"), right - 58.dp.toPx() * 0.5f, top - 2.dp.toPx(), labelPaint)
        }
    }
}

@Composable
fun KeywordBarChart(keywords: List<Pair<String, Int>>, onClick: ((String) -> Unit)? = null) {
    if (keywords.isEmpty()) {
        Text(L10n.t("文本还不够丰富，多说几句话就能看到高频词分布。"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val maxC = keywords.maxOf { it.second }.coerceAtLeast(1)
    val barColor = MaterialTheme.colorScheme.primary
    val barBg = MaterialTheme.colorScheme.surfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        keywords.forEach { (word, count) ->
            Row(
                modifier = Modifier.fillMaxWidth().then(
                    if (onClick != null) Modifier.clickable { onClick(word) } else Modifier
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(word, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(88.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(8.dp))
                Canvas(modifier = Modifier.weight(1f).height(16.dp)) {
                    drawRoundRect(barBg, size = Size(size.width, size.height), cornerRadius = CornerRadius(8.dp.toPx()))
                    val w = (size.width * count / maxC).coerceAtLeast(8f)
                    drawRoundRect(barColor, size = Size(w, size.height), cornerRadius = CornerRadius(8.dp.toPx()))
                }
                Spacer(Modifier.width(8.dp))
                Text(L10n.t("{0}次", count), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(34.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}

@Composable
fun AuroraBackground(modifier: Modifier = Modifier, scrimAlpha: Float = 0.55f) {
    Box(modifier = modifier) {
        Image(
            painter = painterResource(id = R.drawable.bg_aurora),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            alpha = 0.95f
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xFF06292B).copy(alpha = scrimAlpha * 0.6f), Color(0xFF0B3B39).copy(alpha = scrimAlpha + 0.2f)))
            )
        )
    }
}

@Composable
fun FilterChipRow(labels: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        labels.forEach { (key, label) ->
            val active = key == selected
            FilterChip(
                selected = active,
                onClick = { onSelect(key) },
                label = { Text(L10n.t(label), maxLines = 1) },
                shape = RoundedCornerShape(50)
            )
        }
    }
}
