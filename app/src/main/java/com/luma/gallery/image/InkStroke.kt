package com.luma.gallery.image

import androidx.annotation.StringRes
import com.luma.gallery.R
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Pen coordinates and width belong to the oriented source, so every edit stays aligned. */
internal data class InkPoint(val x: Float, val y: Float)

/** What the Draw tool leaves behind. Freehand lines keep every point; the shapes keep where the finger came down and where it is. */
internal enum class InkKind(@StringRes val labelRes: Int, val freehand: Boolean) {
    PEN(R.string.ink_pen, true), MARKER(R.string.ink_marker, true),
    ARROW(R.string.ink_arrow, false), RECTANGLE(R.string.ink_rectangle, false), CIRCLE(R.string.ink_circle, false),
}

/** Points are fractions of the source's width and height, [width] a fraction of its shorter side. */
internal data class InkStroke(val points: List<InkPoint>, val color: Int, val width: Float, val kind: InkKind = InkKind.PEN) {
    /** The line's thickness in source pixels. The highlighter is broader than a pen of the same size. */
    fun thickness(imageWidth: Int, imageHeight: Int): Float =
        width * min(imageWidth, imageHeight) * if (kind == InkKind.MARKER) 2.6f else 1f

    /** The lines to draw, in source pixels. A shape that has only one point yet has none. */
    fun lines(imageWidth: Int, imageHeight: Int): List<List<InkPoint>> {
        val pixels = points.map { InkPoint(it.x * imageWidth, it.y * imageHeight) }
        if (kind.freehand || pixels.isEmpty()) return listOf(pixels)
        if (pixels.size < 2) return emptyList()
        val from = pixels.first()
        val to = pixels.last()
        return when (kind) {
            InkKind.ARROW -> {
                val direction = atan2(to.y - from.y, to.x - from.x)
                val head = min(hypot(to.x - from.x, to.y - from.y) * .6f, thickness(imageWidth, imageHeight) * 3f + min(imageWidth, imageHeight) * .015f)
                fun side(angle: Float) = InkPoint(to.x - head * cos(direction + angle), to.y - head * sin(direction + angle))
                listOf(listOf(from, to), listOf(side(-.55f), to, side(.55f)))
            }
            InkKind.RECTANGLE -> listOf(listOf(from, InkPoint(to.x, from.y), to, InkPoint(from.x, to.y), from))
            else -> {
                val steps = 180
                listOf((0..steps).map { step ->
                    val angle = 2 * PI.toFloat() * step / steps
                    InkPoint((from.x + to.x) / 2f + (to.x - from.x) / 2f * cos(angle), (from.y + to.y) / 2f + (to.y - from.y) / 2f * sin(angle))
                })
            }
        }
    }

    /** Whether the eraser at [x], [y] (source pixels) with this [reach] touches the drawn line. Only the line counts, not what it encloses. */
    fun isTouched(x: Float, y: Float, reach: Float, imageWidth: Int, imageHeight: Int): Boolean {
        val near = reach + thickness(imageWidth, imageHeight) / 2f
        return lines(imageWidth, imageHeight).any { line ->
            if (line.size == 1) hypot(x - line[0].x, y - line[0].y) <= near
            else line.zipWithNext().any { (a, b) -> distanceToSegment(x, y, a, b) <= near }
        }
    }
}

private fun distanceToSegment(x: Float, y: Float, a: InkPoint, b: InkPoint): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val length = dx * dx + dy * dy
    val along = if (length == 0f) 0f else (((x - a.x) * dx + (y - a.y) * dy) / length).coerceIn(0f, 1f)
    return hypot(x - a.x - along * dx, y - a.y - along * dy)
}
