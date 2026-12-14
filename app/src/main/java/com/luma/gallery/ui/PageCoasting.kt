package com.luma.gallery.ui

import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * A page that was thrown and now runs out by itself: how far it still has to go before it rests.
 *
 * A touch on such a page stops it, and that is all it does while the page is fast: the photos fly by, and a photo
 * opening under the finger would be a surprise. Close to its rest the page still counts as moving though it hardly
 * does, and a tap that only stopped it looked like a tap that did not work. There the tap also opens the photo under
 * the finger, as on a page that stands still.
 */
internal class PageCoasting {
    /** Whether the page is running out by itself. */
    var coasting = false
        private set

    /** The pixels it still has to go before it rests; 0 when it is not coasting. */
    var left = 0f
        private set

    /** The page is let go and will go on for [distance] pixels, either way. */
    fun thrown(distance: Float) { coasting = true; left = abs(distance) }

    /** It has gone [pixels] of that. */
    fun moved(pixels: Float) { left = (left - abs(pixels)).coerceAtLeast(0f) }

    /** It rests, or something else moves it now. */
    fun rests() { coasting = false; left = 0f }

    /** Whether the page is running out and has no more than [within] pixels to go: a tap now opens what is under it. */
    fun nearlyAtRest(within: Float): Boolean = coasting && left <= within
}

/** How far before its rest a page lets a tap open a photo: about half a small picture in a row of three. */
internal val CoastingTapWithin = 64.dp

/** Throws the page as [inner] does, and keeps [coasting] up with how far it still has to go, worked out with [decay]. */
private class CoastingFling(
    private val inner: FlingBehavior, private val decay: DecayAnimationSpec<Float>, private val coasting: PageCoasting,
) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        coasting.thrown(decay.calculateTargetValue(0f, initialVelocity))
        val page = this
        val watched = object : ScrollScope {
            override fun scrollBy(pixels: Float): Float = page.scrollBy(pixels).also { coasting.moved(pixels) }
        }
        return try {
            with(inner) { watched.performFling(initialVelocity) }
        } finally {
            coasting.rests()
        }
    }
}

/** The usual way a list is thrown, with [coasting] kept up to date. */
@Composable
internal fun rememberCoastingFling(coasting: PageCoasting): FlingBehavior {
    val inner = ScrollableDefaults.flingBehavior()
    val decay = rememberSplineBasedDecay<Float>()
    return remember(inner, decay, coasting) { CoastingFling(inner, decay, coasting) }
}
