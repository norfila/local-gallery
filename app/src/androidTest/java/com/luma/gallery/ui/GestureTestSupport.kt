package com.luma.gallery.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput

/** Two fingers side by side on the list [tag]. The fractions are each finger's distance from the midpoint, relative to its width. */
internal fun ComposeTestRule.pinchColumns(tag: String, startRadius: Float, endRadius: Float) {
    onNodeWithTag(tag).performTouchInput {
        val midpoint = Offset(centerX, minOf(centerY, width * .45f))
        down(0, midpoint - Offset(width * startRadius, 0f))
        down(1, midpoint + Offset(width * startRadius, 0f))
        repeat(12) { step ->
            val radius = width * (startRadius + (endRadius - startRadius) * (step + 1) / 12f)
            updatePointerTo(0, midpoint - Offset(radius, 0f))
            updatePointerTo(1, midpoint + Offset(radius, 0f))
            move(delayMillis = 20)
        }
        up(0)
        up(1)
    }
}
