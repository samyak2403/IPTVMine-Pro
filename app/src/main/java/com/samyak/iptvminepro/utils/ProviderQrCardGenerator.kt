package com.samyak.iptvminepro.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.google.gson.JsonObject
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.Provider
import java.io.File
import java.io.IOException

object ProviderQrCardGenerator {

    private const val CARD_WIDTH = 1080
    private const val OUTER_MARGIN = 48f
    private const val CARD_PADDING = 56f
    private const val FOLDER_NAME = "IPTVMine Pro"

    /**
     * Builds a JSON payload directly compatible with ProviderDetectionEngine.parseProviderQrPayload.
     */
    fun buildPayload(provider: Provider): String {
        val json = JsonObject().apply {
            addProperty("title", provider.title)
            addProperty("url", provider.url)
            provider.userAgent?.trim()?.takeIf { it.isNotEmpty() }?.let { ua ->
                addProperty("userAgent", ua)
            }
        }
        return json.toString()
    }

    fun generateQrBitmap(
        context: Context,
        payload: String,
        sizePx: Int = 560
    ): Bitmap {
        val hints = mapOf(
            // High error correction (~30%) keeps the QR reliably scannable with a centered app icon
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        val qrBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }

        // Overlay centered app icon on a clean white rounded tile
        val appIcon = loadAppIconBitmap(context, (minOf(width, height) * 0.18f).toInt())
        if (appIcon != null) {
            val canvas = Canvas(qrBitmap)
            val iconSize = appIcon.width.toFloat()
            val pad = iconSize * 0.14f
            val left = (width - iconSize) / 2f
            val top = (height - iconSize) / 2f
            val bgRect = RectF(left - pad, top - pad, left + iconSize + pad, top + iconSize + pad)
            val radius = bgRect.width() * 0.24f

            canvas.drawRoundRect(bgRect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            canvas.drawRoundRect(
                bgRect,
                radius,
                radius,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#E2E8F0")
                    style = Paint.Style.STROKE
                    strokeWidth = (sizePx * 0.004f).coerceAtLeast(1.5f)
                }
            )
            drawRoundedBitmap(canvas, appIcon, left, top, iconSize, iconSize * 0.2f)
            appIcon.recycle()
        }

        return qrBitmap
    }

    private fun loadAppIconBitmap(context: Context, sizePx: Int): Bitmap? {
        if (sizePx <= 0) return null
        val drawable: Drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
            ?: return null
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    private fun drawRoundedBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        left: Float,
        top: Float,
        size: Float,
        cornerRadius: Float
    ) {
        val rect = RectF(left, top, left + size, top + size)
        val clipPath = Path().apply { addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW) }
        val saveCount = canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawBitmap(bitmap, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        canvas.restoreToCount(saveCount)
    }

    fun renderQrCardBitmap(
        context: Context,
        provider: Provider,
        badgeText: String,
        typeLabel: String,
        badgeColorInt: Int,
        statusText: String,
        accentColorInt: Int
    ): Bitmap {
        val contentWidth = (CARD_WIDTH - (OUTER_MARGIN + CARD_PADDING) * 2).toInt()
        val infoInnerWidth = contentWidth - 64

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 52f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleLayout = StaticLayout.Builder.obtain(provider.title, 0, provider.title.length, titlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(6f, 1.0f)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

        val uaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 27f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val userAgent = provider.userAgent?.trim().orEmpty()
        val uaLayout = if (userAgent.isNotEmpty()) {
            StaticLayout.Builder.obtain(userAgent, 0, userAgent.length, uaPaint, infoInnerWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f, 1.0f)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
        } else null

        val qrBoxSize = 600f
        val qrBitmapSize = 528
        val headerHeight = 110f
        val badgesHeight = 58f
        val infoLabelHeight = 28f
        val uaSectionHeight = if (uaLayout != null) infoLabelHeight + 8f + uaLayout.height + 24f else 0f
        val metaLineHeight = 46f
        val infoBoxHeight = 28f + uaSectionHeight + metaLineHeight + 22f
        val footerHeight = 76f

        val totalCardHeight = CARD_PADDING +
            headerHeight +
            28f + qrBoxSize +
            40f + titleLayout.height +
            24f + badgesHeight +
            36f + infoBoxHeight +
            32f + footerHeight +
            16f
        val cardHeight = (totalCardHeight + OUTER_MARGIN * 2).toInt()

        val bitmap = Bitmap.createBitmap(CARD_WIDTH, cardHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Outer soft canvas background
        canvas.drawColor(Color.parseColor("#F1F5F9"))

        val cardRect = RectF(
            OUTER_MARGIN,
            OUTER_MARGIN,
            CARD_WIDTH - OUTER_MARGIN,
            cardHeight - OUTER_MARGIN
        )
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRoundRect(cardRect, 48f, 48f, cardPaint)
        canvas.drawRoundRect(cardRect, 48f, 48f, cardBorderPaint)

        val left = OUTER_MARGIN + CARD_PADDING
        val right = CARD_WIDTH - OUTER_MARGIN - CARD_PADDING
        var y = OUTER_MARGIN + CARD_PADDING

        // Header brand bar with app icon
        val headerIcon = loadAppIconBitmap(context, 64)
        if (headerIcon != null) {
            drawRoundedBitmap(canvas, headerIcon, left, y + 4f, 64f, 16f)
            headerIcon.recycle()
        } else {
            val accentDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColorInt }
            val accentBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accentColorInt, 32) }
            val headerBadgeRect = RectF(left, y + 4f, left + 64f, y + 68f)
            canvas.drawRoundRect(headerBadgeRect, 18f, 18f, accentBgPaint)
            canvas.drawCircle(headerBadgeRect.centerX(), headerBadgeRect.centerY(), 14f, accentDotPaint)
        }

        val brandTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val brandSubtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 22f
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("IPTVMine Pro", left + 84f, y + 36f, brandTitlePaint)
        canvas.drawText("PROVIDER QR CARD", left + 84f, y + 66f, brandSubtitlePaint)

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 2f
        }
        y += headerHeight - 12f
        canvas.drawLine(left, y, right, y, dividerPaint)
        y += 40f

        // Centered QR box
        val qrLeft = (CARD_WIDTH - qrBoxSize) / 2f
        val qrBoxRect = RectF(qrLeft, y, qrLeft + qrBoxSize, y + qrBoxSize)
        canvas.drawRoundRect(qrBoxRect, 32f, 32f, cardPaint)
        canvas.drawRoundRect(qrBoxRect, 32f, 32f, cardBorderPaint)

        val qrBitmap = generateQrBitmap(context, buildPayload(provider), qrBitmapSize)
        val qrBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val qrInset = (qrBoxSize - qrBitmapSize) / 2f
        canvas.drawBitmap(qrBitmap, qrLeft + qrInset, y + qrInset, qrBitmapPaint)
        qrBitmap.recycle()

        y += qrBoxSize + 40f

        // Provider title
        canvas.save()
        canvas.translate(left, y)
        titleLayout.draw(canvas)
        canvas.restore()
        y += titleLayout.height + 24f

        // Badges row
        val activeLabel = if (provider.isActive) "Active" else "Inactive"
        val activeColor = if (provider.isActive) Color.parseColor("#0F766E") else Color.parseColor("#64748B")
        val pills = listOf(
            Triple(badgeText, badgeColorInt, withAlpha(badgeColorInt, 30)),
            Triple(statusText, accentColorInt, withAlpha(accentColorInt, 28)),
            Triple(activeLabel, activeColor, withAlpha(activeColor, 26))
        )
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pillPadH = 26f
        val pillGap = 14f
        val pillWidths = pills.map { pillTextPaint.measureText(it.first) + pillPadH * 2 }
        val totalPillsWidth = pillWidths.sum() + pillGap * (pills.size - 1)
        var pillX = (CARD_WIDTH - totalPillsWidth) / 2f
        val pillHeight = 52f

        pills.forEachIndexed { index, (text, textColor, bgColor) ->
            val w = pillWidths[index]
            val rect = RectF(pillX, y, pillX + w, y + pillHeight)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            pillTextPaint.color = textColor
            canvas.drawRoundRect(rect, pillHeight / 2f, pillHeight / 2f, bgPaint)
            val fm = pillTextPaint.fontMetrics
            val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(text, pillX + pillPadH, baseline, pillTextPaint)
            pillX += w + pillGap
        }
        y += badgesHeight + 36f

        // Info details box
        val infoBoxRect = RectF(left, y, right, y + infoBoxHeight)
        val infoBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
        canvas.drawRoundRect(infoBoxRect, 26f, 26f, infoBoxPaint)
        canvas.drawRoundRect(infoBoxRect, 26f, 26f, cardBorderPaint)

        val infoLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 20f
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val infoValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val innerLeft = left + 32f
        var iy = y + 28f
        if (uaLayout != null) {
            canvas.drawText("USER AGENT", innerLeft, iy + 18f, infoLabelPaint)
            iy += infoLabelHeight + 8f
            canvas.save()
            canvas.translate(innerLeft, iy)
            uaLayout.draw(canvas)
            canvas.restore()
            iy += uaLayout.height + 24f
            canvas.drawLine(innerLeft, iy, right - 32f, iy, dividerPaint)
            iy += 30f
            canvas.drawText("Type: $typeLabel", innerLeft, iy + 8f, infoValuePaint)
        } else {
            infoValuePaint.textAlign = Paint.Align.CENTER
            canvas.drawText("Type: $typeLabel", CARD_WIDTH / 2f, y + infoBoxHeight / 2f + 9f, infoValuePaint)
        }

        y += infoBoxHeight + 32f

        // Footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 24f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        canvas.drawText(
            "Scan in IPTVMine Pro  →  Add Provider",
            CARD_WIDTH / 2f,
            y + 38f,
            footerPaint
        )

        return bitmap
    }

    fun saveQrCardToGallery(
        context: Context,
        bitmap: Bitmap,
        providerTitle: String
    ): Result<Uri> = runCatching {
        val safeName = providerTitle
            .trim()
            .replace(Regex("[^a-zA-Z0-9._-]+"), "_")
            .trim('_')
            .ifEmpty { "provider" }
            .take(40)
        val fileName = "IPTVMine_${safeName}_${System.currentTimeMillis()}.png"
        val resolver = context.contentResolver

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/$FOLDER_NAME"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    FOLDER_NAME
                )
                if (!dir.exists() && !dir.mkdirs()) {
                    throw IOException("Cannot create Pictures directory")
                }
                @Suppress("DEPRECATION")
                put(MediaStore.Images.Media.DATA, File(dir, fileName).absolutePath)
            }
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val uri = resolver.insert(collection, values)
            ?: throw IOException("Failed to create gallery entry")

        try {
            val out = resolver.openOutputStream(uri)
                ?: throw IOException("Failed to open output stream")
            out.use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw IOException("Failed to compress QR card PNG")
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private fun withAlpha(colorInt: Int, alpha: Int): Int {
        return Color.argb(alpha, Color.red(colorInt), Color.green(colorInt), Color.blue(colorInt))
    }
}
