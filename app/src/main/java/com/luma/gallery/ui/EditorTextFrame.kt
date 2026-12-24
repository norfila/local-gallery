package com.luma.gallery.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** The frame around the chosen text on the screen: [halfWidth] and [halfHeight] to each side of [center], turned by [angle] degrees. */
internal data class TextFrame(val center: Offset, val angle: Float, val halfWidth: Float, val halfHeight: Float) {
    private val radians = Math.toRadians(angle.toDouble())
    private val cos = cos(radians).toFloat()
    private val sin = sin(radians).toFloat()

    private fun corner(x: Float, y: Float) = center + Offset(x * cos - y * sin, x * sin + y * cos)

    /** From the top left, clockwise as the text stands. */
    val corners: List<Offset> = listOf(corner(-halfWidth, -halfHeight), corner(halfWidth, -halfHeight), corner(halfWidth, halfHeight), corner(-halfWidth, halfHeight))

    /** The lowest point on the screen. */
    val bottom: Float get() = corners.maxOf { it.y }

    operator fun contains(point: Offset): Boolean {
        val d = point - center
        return abs(d.x * cos + d.y * sin) <= halfWidth && abs(d.y * cos - d.x * sin) <= halfHeight
    }

    /** The two buttons sit on opposite corners, but never outside the [stage], where no finger could reach them. */
    fun removeButton(stage: Size, margin: Float) = corners[0].inside(stage, margin)
    fun sizeButton(stage: Size, margin: Float) = corners[2].inside(stage, margin)

    companion object {
        /** A text of [width] × [height] with [gap] around it, at least as large as the two buttons need. */
        fun around(center: Offset, angle: Float, width: Float, height: Float, gap: Float) =
            TextFrame(center, angle, max(width / 2f + gap, 6f * gap), max(height / 2f + gap, 3.5f * gap))
    }
}

private fun Offset.inside(stage: Size, margin: Float) =
    Offset(x.coerceIn(margin, max(margin, stage.width - margin)), y.coerceIn(margin, max(margin, stage.height - margin)))

/** [angle], or the nearest quarter turn when it is almost one, so a text is easily level again. */
internal fun levelled(angle: Float): Float {
    val quarter = (angle / 90f).roundToInt() * 90f
    return if (abs(angle - quarter) < 5f) quarter else angle
}
