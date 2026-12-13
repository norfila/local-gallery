package com.luma.gallery.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.toSize

/** Where a photo's small picture is on a page: [bounds] on the screen, in pixels, its corners rounded by [corner]. */
internal class ThumbnailPlace(val bounds: Rect, val corner: Float)

/**
 * What the viewer and the page beneath it tell each other, so that a photo swiped away can go back into the place of
 * its small picture. The viewer says which photo it shows ([show]); on the page, that photo's small picture reports
 * where it is and steps aside meanwhile (see [viewedInPlace]), so that the photo and its small picture are never
 * both to be seen.
 *
 * With Animations off (Settings) the viewer says nothing, and no small picture steps aside.
 */
@Stable
internal class ThumbnailPlaces {
    /** The photo the viewer shows. */
    var shownUri by mutableStateOf<String?>(null)
        private set
    private var placeUri: String? = null
    private var place: ThumbnailPlace? = null

    fun show(uri: String) {
        if (uri != placeUri) { placeUri = null; place = null }
        shownUri = uri
    }

    /** The viewer shows [uri] no longer; its small picture comes back. */
    fun done(uri: String) {
        if (shownUri == uri) shownUri = null
    }

    fun report(uri: String, place: ThumbnailPlace?) {
        if (uri != shownUri) return
        placeUri = uri
        this.place = place
    }

    /** No small picture of [uri] is on the page any longer. */
    fun gone(uri: String) {
        if (placeUri == uri) { placeUri = null; place = null }
    }

    /** Where the small picture of [uri] is, if the page has one in view. */
    fun placeOf(uri: String): ThumbnailPlace? = place.takeIf { placeUri == uri }
}

/** One for the whole app unless a test provides its own: the viewer is in a window of its own above the pages. */
internal val LocalThumbnailPlaces = staticCompositionLocalOf { ThumbnailPlaces() }

/**
 * On the small picture of the photo at [uri], whose corners are rounded by [corner]: while the viewer shows that
 * photo, it reports where it is and is not drawn. A small picture less than half in view reports no place.
 */
@Composable
internal fun Modifier.viewedInPlace(uri: String, corner: Dp): Modifier {
    val places = LocalThumbnailPlaces.current
    // Only the two small pictures concerned are composed again when the viewer moves on to another photo.
    val viewed by remember(places, uri) { derivedStateOf { places.shownUri == uri } }
    if (!viewed) return this
    val cornerPx = with(LocalDensity.current) { corner.toPx() }
    DisposableEffect(places, uri) { onDispose { places.gone(uri) } }
    return onGloballyPositioned { coordinates ->
        val whole = Rect(coordinates.positionOnScreen(), coordinates.size.toSize())
        val inView = coordinates.boundsInWindow()
        val enough = inView.width * inView.height >= whole.width * whole.height / 2f
        places.report(uri, if (enough && coordinates.isAttached) ThumbnailPlace(whole, cornerPx) else null)
    }.graphicsLayer { alpha = 0f }
}
