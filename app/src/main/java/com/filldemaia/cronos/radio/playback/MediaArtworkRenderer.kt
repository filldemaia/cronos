package com.filldemaia.cronos.radio.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.filldemaia.cronos.radio.data.local.StationLogoDrawables
import com.filldemaia.cronos.radio.data.local.StationLogoStore
import com.filldemaia.cronos.radio.data.model.Station

/**
 * Small deterministic landscape cover for MediaSession consumers. This is
 * station branding, never inferred programme art. Render on a worker thread.
 * A single 384x216 ARGB image is about 324 KiB; the service reuses it.
 */
internal object MediaArtworkRenderer {
    const val WIDTH = 384
    const val HEIGHT = 216
    private val night = Color.rgb(9, 22, 32)
    private val marble = Color.rgb(244, 241, 233)

    suspend fun render(context: Context, station: Station, allowPrivateImages: Boolean): Bitmap {
        val artwork = if (station.isCustom && allowPrivateImages)
            StationLogoStore.decodeArtwork(context, station.artworkFile) else null
        val output = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (artwork != null) {
            try {
                // A coloured backing also covers transparent PNG imports.
                canvas.drawColor(night)
                drawBitmap(canvas, paint, artwork, RectF(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat()), crop = true)
            } finally { artwork.recycle() }
            return output
        }
        val accent = station.colorArgb().toInt() or 0xff000000.toInt()
        paint.shader = LinearGradient(
            0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
            intArrayOf(ColorUtils.blendARGB(night, accent, 0.26f),
                ColorUtils.blendARGB(night, accent, 0.60f), night), null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)
        paint.shader = null
        val centreX = WIDTH * 0.75f
        val centreY = HEIGHT * 0.5f
        val radius = HEIGHT * 0.47f
        paint.color = 0x12ffffff
        canvas.drawCircle(centreX, centreY, radius * 2.15f, paint)
        paint.color = 0x0fffffff
        canvas.drawCircle(centreX, centreY, radius * 1.65f, paint)
        paint.color = 0x29ffffff
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f
        for (i in 1..4) canvas.drawCircle(centreX, centreY, radius * i * 0.63f, paint)
        paint.style = Paint.Style.FILL
        val side = HEIGHT * 0.68f
        val plate = RectF((WIDTH - side) / 2f, (HEIGHT - side) / 2f, (WIDTH + side) / 2f, (HEIGHT + side) / 2f)
        paint.color = marble
        canvas.drawRoundRect(plate, side * 0.24f, side * 0.24f, paint)
        val inner = RectF(plate).apply { inset(side * 0.10f, side * 0.10f) }
        val logo = if (station.isCustom && allowPrivateImages) StationLogoStore.decode(context, station.logoFile) else null
        if (logo != null) {
            try { drawBitmap(canvas, paint, logo, inner, crop = false) } finally { logo.recycle() }
        } else {
            val drawable = StationLogoDrawables[station.logoRes]?.let { ContextCompat.getDrawable(context, it) }
            if (drawable != null) {
                val width = drawable.intrinsicWidth.coerceAtLeast(1)
                val height = drawable.intrinsicHeight.coerceAtLeast(1)
                val fitted = fittedRect(width, height, inner, crop = false)
                drawable.setBounds(fitted.left.toInt(), fitted.top.toInt(), fitted.right.toInt(), fitted.bottom.toInt())
                drawable.draw(canvas)
            } else {
                val initials = station.displayLogo().take(12)
                paint.color = night
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = side * 0.27f
                val width = paint.measureText(initials)
                if (width > inner.width()) paint.textSize *= inner.width() / width
                canvas.drawText(initials, inner.centerX(),
                    inner.centerY() - (paint.ascent() + paint.descent()) / 2, paint)
            }
        }
        return output
    }

    private fun drawBitmap(canvas: Canvas, paint: Paint, bitmap: Bitmap, bounds: RectF, crop: Boolean) {
        val fit = fittedRect(bitmap.width, bitmap.height, bounds, crop)
        canvas.save()
        canvas.clipRect(bounds)
        paint.alpha = 255
        canvas.drawBitmap(bitmap, null, fit, paint)
        canvas.restore()
    }

    private fun fittedRect(width: Int, height: Int, bounds: RectF, crop: Boolean): RectF {
        val x = bounds.width() / width
        val y = bounds.height() / height
        val scale = if (crop) maxOf(x, y) else minOf(x, y)
        val halfWidth = width * scale / 2f
        val halfHeight = height * scale / 2f
        return RectF(bounds.centerX() - halfWidth, bounds.centerY() - halfHeight,
            bounds.centerX() + halfWidth, bounds.centerY() + halfHeight)
    }
}
