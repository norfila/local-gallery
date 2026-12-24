package com.luma.gallery.image

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.annotation.StringRes
import com.luma.gallery.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class HideKind(@StringRes val labelRes: Int) {
    COVER(R.string.hide_cover), BLUR(R.string.hide_blur), PIXELATE(R.string.hide_pixelate)
}

/**
 * A part of the photo that nobody should recognise. [points] are fractions of the source's width and height: two corners
 * of an area or, with a [brush] (its thickness as a fraction of the shorter side), the way the finger went.
 */
internal data class HiddenPart(val kind: HideKind, val points: List<InkPoint>, val brush: Float? = null)

internal const val COVER_COLOR = 0xFF151515.toInt()

/** How many blocks a pixelated photo has along its shorter side. */
internal const val HIDE_BLOCKS = 24
private const val SOFT_SIDE = 96

/**
 * The whole photo so small that details are gone, once as [blocks] and once [soft]. Hidden parts are filled from here and
 * never from the photo itself. The window and the saved file use the same one, so the file hides as much as was seen.
 */
internal class CoarsePhoto(val blocks: Bitmap, val soft: Bitmap)

/** See-through places get the [background], so that nothing below a hidden part shows. [paint] colours a picture that is only a mask. */
internal fun coarsePhoto(bitmap: Bitmap, background: Int = Color.WHITE, paint: Paint = Paint(Paint.FILTER_BITMAP_FLAG)): CoarsePhoto {
    val small = averaged(bitmap, SOFT_SIDE, background, paint)
    val blocks = averaged(small, HIDE_BLOCKS, background, paint)
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    // Three rounds with this reach blur about as far as one block is wide.
    val reach = max(1, min(small.width, small.height) / 32)
    small.setPixels(blurred(pixels, small.width, small.height, reach), 0, small.width, 0, 0, small.width, small.height)
    return CoarsePhoto(blocks, small)
}

/** Halves the picture until its shorter side has [side] pixels: in one jump, most pixels would be skipped, not averaged. */
private fun averaged(bitmap: Bitmap, side: Int, background: Int, paint: Paint): Bitmap {
    val scale = min(1f, side.toFloat() / min(bitmap.width, bitmap.height))
    val width = max(1, (bitmap.width * scale).roundToInt())
    val height = max(1, (bitmap.height * scale).roundToInt())
    var now = bitmap
    do {
        val next = Bitmap.createBitmap(max(width, (now.width + 1) / 2), max(height, (now.height + 1) / 2), Bitmap.Config.ARGB_8888)
        next.eraseColor(background)
        Canvas(next).drawBitmap(now, null, Rect(0, 0, next.width, next.height), paint)
        if (now !== bitmap) now.recycle()
        now = next
    } while (now.width > width || now.height > height)
    return now
}

/** Every pixel becomes the mean of its neighbours up to [reach] away, three times over. Opaque pixels only. */
internal fun blurred(pixels: IntArray, width: Int, height: Int, reach: Int): IntArray {
    var now = pixels
    repeat(3) {
        now = blurredLines(now, lines = height, length = width, step = 1, nextLine = width, reach)
        now = blurredLines(now, lines = width, length = height, step = width, nextLine = 1, reach)
    }
    return now
}

private fun blurredLines(from: IntArray, lines: Int, length: Int, step: Int, nextLine: Int, reach: Int): IntArray {
    val to = IntArray(from.size)
    val count = 2 * reach + 1
    for (line in 0 until lines) {
        var red = 0
        var green = 0
        var blue = 0
        fun add(place: Int, sign: Int) {
            val pixel = from[line * nextLine + place.coerceIn(0, length - 1) * step]
            red += sign * (pixel shr 16 and 0xFF)
            green += sign * (pixel shr 8 and 0xFF)
            blue += sign * (pixel and 0xFF)
        }
        for (place in -reach..reach) add(place, 1)
        for (place in 0 until length) {
            fun mean(sum: Int) = (sum + count / 2) / count
            to[line * nextLine + place * step] = (0xFF shl 24) or (mean(red) shl 16) or (mean(green) shl 8) or mean(blue)
            add(place + reach + 1, 1)
            add(place - reach, -1)
        }
    }
    return to
}

/** Draws the [parts] on a [canvas] in the pixels of a photo of [width] × [height]. [colors] is what Adjust and Filters do to the photo. */
internal fun drawHidden(canvas: Canvas, parts: List<HiddenPart>, coarse: CoarsePhoto, width: Int, height: Int, colors: ColorFilter?, cover: Int = COVER_COLOR) {
    parts.forEach { part ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        if (part.kind == HideKind.COVER) paint.color = cover else {
            val small = if (part.kind == HideKind.BLUR) coarse.soft else coarse.blocks
            paint.isFilterBitmap = part.kind == HideKind.BLUR
            paint.shader = BitmapShader(small, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(width.toFloat() / small.width, height.toFloat() / small.height) })
            }
            paint.colorFilter = colors
        }
        val points = part.points.map { InkPoint(it.x * width, it.y * height) }
        if (part.brush != null) {
            paint.strokeWidth = part.brush * min(width, height)
            canvas.drawInk(points, paint)
        } else if (points.size > 1) {
            val (from, to) = points
            canvas.drawRect(min(from.x, to.x), min(from.y, to.y), max(from.x, to.x), max(from.y, to.y), paint)
        }
    }
}
