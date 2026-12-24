package com.luma.gallery.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * The way without motion, for when Animations is off (Settings); with it, see [ResizedLists].
 *
 * Two fingers change how many tiles are in a row: pinched, more and smaller ones; spread, fewer and larger ones, from
 * 1 to 6. Once a second finger joins, the gesture is only that until both lift, also when a limit is reached, so it
 * neither scrolls nor taps nor selects. Without [onColumnsChange] nothing is listened for.
 */
@Composable
internal fun Modifier.pinchColumns(columns: Int, onColumnsChange: ((Int) -> Unit)?): Modifier {
    val currentColumns by rememberUpdatedState(columns.coerceIn(1, 6))
    val changeColumns by rememberUpdatedState(onColumnsChange)
    if (onColumnsChange == null) return this
    // Not keyed on the columns: a new arrangement must not cancel the gesture that made it.
    return pointerInput(Unit) {
        awaitEachGesture {
            // Observed before scrolling and selection.
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var pinching = false
            var zoom = 1f
            var gestureColumns = currentColumns
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.count { it.pressed }
                if (pressed > 1) {
                    pinching = true
                    val scale = event.calculateZoom()
                    if (scale.isFinite() && scale > 0f) zoom = (zoom * scale).coerceIn(.05f, 20f)
                    while (zoom <= 1f / 1.25f) {
                        val next = (gestureColumns + 1).coerceAtMost(6)
                        if (next != gestureColumns) { gestureColumns = next; changeColumns?.invoke(next) }
                        zoom *= 1.25f
                    }
                    while (zoom >= 1.25f) {
                        val next = (gestureColumns - 1).coerceAtLeast(1)
                        if (next != gestureColumns) { gestureColumns = next; changeColumns?.invoke(next) }
                        zoom /= 1.25f
                    }
                }
                if (pinching) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}
