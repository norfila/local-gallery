package com.luma.gallery.image

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A text written on the photo. [center] and [angle] belong to the oriented source, as the pen's points do, so the text
 * stays in its place when the photo is turned. [size] is a fraction of the source's shorter side, [wrap] the width of a
 * line in multiples of the size: a text keeps its lines when it is made larger.
 */
internal data class PhotoText(
    val id: Long, val text: String, val color: Int, val boxed: Boolean,
    val size: Float, val wrap: Float, val center: InkPoint, val angle: Float,
)

/** How a text with this [sourceAngle] leans on the screen. A mirrored photo turns the lean round, never the letters. */
internal fun PhotoEdits.shownAngle(sourceAngle: Float): Float = (sourceAngle + quarterTurns * 90f) * if (mirrored) -1f else 1f

/** The angle to keep for a text that should lean by [shownAngle] on the screen. */
internal fun PhotoEdits.sourceAngle(shownAngle: Float): Float = shownAngle * (if (mirrored) -1f else 1f) - quarterTurns * 90f

/** The colour of the letters on a background of [color]. */
internal fun lettersOn(color: Int): Int = if (Color.luminance(color) > .45f) 0xFF151515.toInt() else Color.WHITE

/**
 * A text set into lines at [TEXT_REFERENCE] pixels. It is always set at this one size and then scaled, so the window, the
 * saved photo and the field it is typed in break the lines at the same words.
 */
internal class TextBlock(text: PhotoText) {
    private val layout: StaticLayout = run {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = TEXT_REFERENCE
            color = if (text.boxed) lettersOn(text.color) else text.color
        }
        StaticLayout.Builder.obtain(text.text, 0, text.text.length, paint, text.lineWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
            .apply { if (Build.VERSION.SDK_INT >= 28) setUseLineSpacingFromFallbacks(true) }.build()
    }
    val width: Float = (0 until layout.lineCount).maxOf { layout.getLineWidth(it) }.coerceAtLeast(TEXT_REFERENCE * .3f) + 2 * PAD_X
    val height: Float = layout.height + 2 * PAD_Y
    private val background = if (text.boxed) Paint(Paint.ANTI_ALIAS_FLAG).apply { color = text.color } else null

    /** Draws it around the canvas's origin. */
    fun draw(canvas: Canvas) {
        background?.let { canvas.drawRoundRect(-width / 2f, -height / 2f, width / 2f, height / 2f, CORNER, CORNER, it) }
        canvas.save()
        canvas.translate(-layout.width / 2f, -layout.height / 2f)
        layout.draw(canvas)
        canvas.restore()
    }

    private companion object {
        const val PAD_X = TEXT_REFERENCE * .4f
        const val PAD_Y = TEXT_REFERENCE * .12f
        const val CORNER = TEXT_REFERENCE * .28f
    }
}

internal const val TEXT_REFERENCE = 100f

/** The width of a line at [TEXT_REFERENCE], in whole pixels. */
internal val PhotoText.lineWidth: Int get() = max(1, ceil(wrap * TEXT_REFERENCE).roundToInt())

/** Draws [text] on a canvas that is in source pixels. */
internal fun drawPhotoText(canvas: Canvas, text: PhotoText, imageWidth: Int, imageHeight: Int, mirrored: Boolean) {
    if (text.text.isEmpty()) return
    val scale = text.size * min(imageWidth, imageHeight) / TEXT_REFERENCE
    canvas.save()
    canvas.translate(text.center.x * imageWidth, text.center.y * imageHeight)
    canvas.rotate(text.angle)
    // The mirrored canvas would show the letters the wrong way round; this turns them back.
    canvas.scale(if (mirrored) -scale else scale, scale)
    TextBlock(text).draw(canvas)
    canvas.restore()
}
