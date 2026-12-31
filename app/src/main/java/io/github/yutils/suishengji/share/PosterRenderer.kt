package io.github.yutils.suishengji.share

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import io.github.yutils.suishengji.core.i18n.L10n

data class PosterTheme(
    val key: String,
    val nameKey: String,
    val bgTop: Int,
    val bgBottom: Int,
    val cardBg: Int,
    val cardStroke: Int,
    val primaryText: Int,
    val secondaryText: Int,
    val accent: Int,
    val accent2: Int,
    val quoteMark: Int,
    val chipBg: Int
) {
    val name: String get() = L10n.t(nameKey)
}


object PosterThemes {
    private fun c(hex: String) = Color.parseColor(hex)
    val WARM = PosterTheme("warm", "暖纸晨光", c("#FAF7F0"), c("#EFE8DC"), c("#FFFFFF"), c("#E5DDD0"), c("#132E2B"), c("#5B6B68"), c("#0F766E"), c("#D97706"), c("#0F766E"), c("#E6F7F3"))
    val OCEAN = PosterTheme("ocean", "深海极光", c("#092A33"), c("#06161C"), c("#103B46"), c("#1E5865"), c("#ECFEFF"), c("#A5CFD4"), c("#5EEAD4"), c("#38BDF8"), c("#5EEAD4"), c("#155563"))
    val VERMILION = PosterTheme("vermilion", "东方朱砂", c("#F7F0E6"), c("#EFE3D2"), c("#FFFBF5"), c("#E7D7C3"), c("#2A1E1A"), c("#6F5B51"), c("#B91C1C"), c("#9A3412"), c("#B91C1C"), c("#FBEAE5"))
    val NEON = PosterTheme("neon", "极夜霓虹", c("#1B1336"), c("#0A0718"), c("#251C48"), c("#413474"), c("#F5F3FF"), c("#BEB4E8"), c("#A78BFA"), c("#22D3EE"), c("#C084FC"), c("#3A2B6B"))

    val ALL = listOf(WARM, OCEAN, VERMILION, NEON)
}

object PosterRenderer {
    const val W = 1080
    const val H = 1440

    fun render(
        quote: String,
        metaLine: String,
        titleLine: String,
        theme: PosterTheme,
        qrContent: String,
        showQr: Boolean,
        peaks: List<Int> = emptyList()
    ): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // 1. Background gradient
        val bgPaint = Paint().apply {
            shader = LinearGradient(0f, 0f, W.toFloat() * 0.8f, H.toFloat(), theme.bgTop, theme.bgBottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bgPaint)

        // 2. Soft aurora glows (software canvas supports BlurMaskFilter)
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            maskFilter = BlurMaskFilter(110f, BlurMaskFilter.Blur.NORMAL)
        }
        glowPaint.color = withAlpha(theme.accent, 46)
        canvas.drawCircle(150f, 240f, 260f, glowPaint)
        glowPaint.color = withAlpha(theme.accent2, 38)
        canvas.drawCircle(980f, 780f, 300f, glowPaint)
        glowPaint.maskFilter = null

        // 3. Decorative vector waveform band behind middle/bottom
        val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = withAlpha(theme.accent, 26)
        }
        val waveCount = 72
        val spacing = 13.2f
        for (i in 0 until waveCount) {
            val p = if (peaks.isNotEmpty()) peaks[(i * peaks.size / waveCount).coerceIn(0, peaks.size - 1)] / 100f
            else (0.25f + 0.75f * kotlin.math.abs(kotlin.math.sin(i * 0.23 + 1.3)).toFloat())
            val h = 24f + p * 120f
            val x = 56f + i * spacing
            val top = 960f - h / 2
            canvas.drawRoundRect(x, top, x + 6.5f, top + h, 3.5f, 3.5f, wavePaint)
        }

        // 4. Brand header
        drawBrandMark(canvas, 72f, 72f, 68f, theme.accent)
        val brandPaint = textPaint(34f, theme.primaryText, bold = true)
        canvas.drawText(L10n.t("随声记 · SuiShengJi"), 158f, 118f, brandPaint)
        val tagPaint = textPaint(22f, theme.secondaryText, bold = false)
        drawRightText(canvas, L10n.t("本地离线 · 隐私优先"), W - 72f, 114f, tagPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.cardStroke; strokeWidth = 2f }
        canvas.drawLine(72f, 176f, W - 72f, 176f, linePaint)

        // 5. Decorative quote mark
        val qPaint = textPaint(170f, withAlpha(theme.quoteMark, 58), bold = true, serif = true)
        canvas.drawText("“", 52f, 330f, qPaint)

        // 6. Quote body with automatic font fitting so it never collides with footer
        val cleanQuote = quote.trim().ifBlank { L10n.t("把声音留在本机，把文字交给时间。") }
        val startSize = when {
            cleanQuote.length <= 48 -> 58f
            cleanQuote.length <= 105 -> 48f
            cleanQuote.length <= 190 -> 40f
            else -> 35f
        }
        val maxQuoteWidth = W - 144f
        val quoteAreaTop = 318f
        val maxBottomY = 930f
        val maxQuoteHeight = maxBottomY - quoteAreaTop
        var fontSize = startSize
        var lines: List<String> = emptyList()
        var lineHeight = 0f
        while (fontSize >= 28f) {
            val p = textPaint(fontSize, theme.primaryText, bold = fontSize >= 40f)
            lines = wrapChinese(p, cleanQuote, maxQuoteWidth)
            lineHeight = fontSize * 1.52f
            if (lines.size * lineHeight <= maxQuoteHeight) break
            fontSize -= 2f
        }
        // Final safety cap on lines
        val maxLines = (maxQuoteHeight / lineHeight).toInt().coerceAtLeast(2)
        if (lines.size > maxLines) {
            val clipped = lines.take(maxLines).toMutableList()
            val lastP = textPaint(fontSize, theme.primaryText, bold = fontSize >= 40f)
            clipped[maxLines - 1] = ellipsizeToWidth(lastP, clipped.last(), maxQuoteWidth)
            lines = clipped
        }
        val bodyPaint = textPaint(fontSize, theme.primaryText, bold = fontSize >= 40f)
        var y = quoteAreaTop + fontSize
        for (line in lines) {
            canvas.drawText(line, 72f, y, bodyPaint)
            y += lineHeight
        }

        // 7. Meta chips / title below quote
        var chipY = min(max(y + 12f, 810f), 955f)
        if (metaLine.isNotBlank()) {
            val chipPaint = textPaint(24f, theme.accent, bold = true)
            val chipText = ellipsizeToWidth(chipPaint, metaLine, 880f)
            val tw = chipPaint.measureText(chipText)
            val chipRect = RectF(72f, chipY, 72f + tw + 44f, chipY + 52f)
            val chipBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.chipBg }
            canvas.drawRoundRect(chipRect, 26f, 26f, chipBg)
            canvas.drawText(chipText, 94f, chipY + 35f, chipPaint)
            chipY += 68f
        }
        if (titleLine.isNotBlank()) {
            val subPaint = textPaint(25f, theme.secondaryText, bold = false)
            val st = ellipsizeToWidth(subPaint, titleLine, W - 144f)
            if (chipY + 30f <= 1070f) canvas.drawText(st, 72f, chipY + 26f, subPaint)
        }

        // 8. Footer card with QR or slogan
        val cardRect = RectF(72f, 1100f, W - 72f, 1358f)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.cardBg }
        canvas.drawRoundRect(cardRect, 32f, 32f, cardPaint)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = theme.cardStroke }
        canvas.drawRoundRect(cardRect, 32f, 32f, strokePaint)

        if (showQr) {
            val qrBmp = createQrBitmap(qrContent, 256)
            // White quiet-zone card so QR always scans on dark themes
            val qrBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            canvas.drawRoundRect(RectF(102f, 1128f, 330f, 1356f - 14f), 22f, 22f, qrBgPaint)
            canvas.drawBitmap(qrBmp, null, android.graphics.Rect(114, 1140, 318, 1344), null)
            qrBmp.recycle()
            val tx = 362f
            canvas.drawText(L10n.t("随声记 · 离线语音转文字"), tx, 1176f, textPaint(34f, theme.primaryText, true))
            canvas.drawText(L10n.t("中英双语 · 免费无注册 · 音频不上传"), tx, 1228f, textPaint(25f, theme.accent, true))
            canvas.drawText(L10n.t("100% 本地运行 · 完全开源免费"), tx, 1278f, textPaint(22f, theme.secondaryText, false))
            canvas.drawText("GitHub: yutils/suishengji", tx, 1322f, textPaint(22f, theme.secondaryText, false))
        } else {
            canvas.drawText(L10n.t("把声音留在本机，把文字交给时间"), 112f, 1205f, textPaint(38f, theme.primaryText, true))
            canvas.drawText(L10n.t("随声记 SuiShengJi · 完全免费 · 无需登录 · 离线可用"), 112f, 1268f, textPaint(25f, theme.accent, true))
        }

        val footPaint = textPaint(18f, withAlpha(theme.secondaryText, 165), false)
        val foot = L10n.t("由 随声记 SuiShengJi 本地离线生成")
        drawCenterText(canvas, foot, W / 2f, 1406f, footPaint)

        return bmp
    }

    private fun drawBrandMark(canvas: Canvas, x: Float, y: Float, size: Float, bgColor: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = bgColor
        val s = size / 68f
        canvas.drawRoundRect(RectF(x, y, x + size, y + size), 18f * s, 18f * s, p)
        p.color = Color.WHITE
        val cx = x + size / 2f
        val bars = listOf(-16f to 18f, -5f to 32f, 6f to 25f, 17f to 13f)
        for ((dx, halfH) in bars) {
            canvas.drawRoundRect(RectF(cx + dx * s - 2.8f * s, y + size / 2f - halfH * s, cx + dx * s + 2.8f * s, y + size / 2f + halfH * s), 3f, 3f, p)
        }
    }

    private fun createQrBitmap(content: String, size: Int): Bitmap {
        val safe = content.ifBlank { "suishengji" }
        val hints = HashMap<EncodeHintType, Any>().apply {
            put(EncodeHintType.CHARACTER_SET, "UTF-8")
            put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M)
            put(EncodeHintType.MARGIN, 1)
        }
        val matrix = try {
            QRCodeWriter().encode(safe, BarcodeFormat.QR_CODE, size, size, hints)
        } catch (e: Exception) {
            QRCodeWriter().encode("https://github.com/yutils/suishengji", BarcodeFormat.QR_CODE, size, size, hints)
        }
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (yy in 0 until h) {
            for (xx in 0 until w) {
                pixels[yy * w + xx] = if (matrix[xx, yy]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun wrapChinese(paint: Paint, text: String, maxWidth: Float): List<String> {
        val lines = ArrayList<String>()
        for (rawLine in text.split("\n")) {
            val src = rawLine.trim()
            if (src.isEmpty()) continue
            val cur = StringBuilder()
            var width = 0f
            for (ch in src) {
                val cw = paint.measureText(ch.toString())
                if (cur.isNotEmpty() && width + cw > maxWidth) {
                    // Avoid starting a line with closing punctuation
                    if ("，。！？、；：）】》”’".contains(ch) && lines.isNotEmpty() || cur.length > 1) {
                        cur.append(ch)
                        lines.add(cur.toString())
                        cur.clear()
                        width = 0f
                        continue
                    }
                    lines.add(cur.toString())
                    cur.clear()
                    width = 0f
                }
                cur.append(ch)
                width += cw
            }
            if (cur.isNotEmpty()) lines.add(cur.toString())
        }
        return lines.ifEmpty { listOf(text) }
    }

    private fun ellipsizeToWidth(paint: Paint, text: String, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val sb = StringBuilder()
        for (ch in text) {
            if (paint.measureText(sb.toString() + ch + "…") > maxWidth) break
            sb.append(ch)
        }
        return sb.toString() + "…"
    }

    private fun textPaint(size: Float, color: Int, bold: Boolean, serif: Boolean = false): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (serif) Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            else Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun drawRightText(canvas: Canvas, text: String, rightX: Float, baseline: Float, paint: Paint) {
        canvas.drawText(text, rightX - paint.measureText(text), baseline, paint)
    }

    private fun drawCenterText(canvas: Canvas, text: String, centerX: Float, baseline: Float, paint: Paint) {
        canvas.drawText(text, centerX - paint.measureText(text) / 2f, baseline, paint)
    }

    private fun withAlpha(color: Int, alpha: Int): Int = Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    /** Saves to Pictures/随声记 on Android 10+ without storage permission. Returns Uri or null on older APIs/failure. */
    fun saveToGallery(context: Context, bitmap: Bitmap): Uri? {
        if (Build.VERSION.SDK_INT < 29) return null
        return try {
            val resolver = context.contentResolver
            val name = L10n.t("随声记_{0}.png", System.currentTimeMillis())
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + L10n.t("/随声记"))
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: return null
            resolver.openOutputStream(uri)?.use { os ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, os)) {
                    resolver.delete(uri, null, null)
                    return null
                }
            } ?: run {
                resolver.delete(uri, null, null)
                return null
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (e: Exception) {
            null
        }
    }

    fun writeToShareCache(context: Context, bitmap: Bitmap): File {
        val dir = File(context.cacheDir, "share_posters").apply { mkdirs() }
        dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 3600_000L }?.forEach { it.delete() }
        val file = File(dir, "poster_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.flush()
        }
        return file
    }

    suspend fun writeBitmapToSaf(context: Context, uri: Uri, bitmap: Bitmap) {
        val os = context.contentResolver.openOutputStream(uri) ?: throw java.io.IOException(L10n.t("无法写入文件"))
        os.use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw java.io.IOException(L10n.t("PNG 编码失败"))
        }
    }
}
