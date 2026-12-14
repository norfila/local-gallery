package com.luma.gallery.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.toSize

/**
 * Where a photo's small picture is on a page: [bounds] on the screen, in pixels, its corners rounded by [corner], and
 * whether at least half of it is [inView]. [area] is the part of the screen the list it is in shows, where the page
 * says so: what is scrolled out of that area is under a bar or off the screen.
 */
internal class ThumbnailPlace(val bounds: Rect, val corner: Float, val inView: Boolean = true, val area: Rect? = null) {
    /** The same place measured from [origin], such as the corner of the viewer's window. */
    fun from(origin: Offset) = ThumbnailPlace(bounds.translate(-origin), corner, inView, area?.translate(-origin))
}

/** The part of the screen a list of small pictures shows, kept by the list (see [photoListArea]) for its small pictures to report. */
internal class PhotoListArea {
    var bounds: Rect? = null
}

/** The list a small picture is in, if that list says where it is. */
internal val LocalPhotoListArea = compositionLocalOf<PhotoListArea?> { null }

/** On a list of small pictures: keeps [area] up with the part of the screen the list shows. */
internal fun Modifier.photoListArea(area: PhotoListArea): Modifier = onGloballyPositioned { coordinates ->
    area.bounds = coordinates.boundsInWindow().translate(coordinates.positionOnScreen() - coordinates.positionInWindow())
}

/**
 * What the viewer and the page beneath it tell each other, so that a photo swiped away can go back into the place of
 * its small picture. The viewer says which photo it shows ([show]); on the page, that photo's small picture reports
 * where it is and steps aside meanwhile (see [viewedInPlace]), so that the photo and its small picture are never
 * both to be seen. It goes on reporting while the page is scrolled, so a photo on its way there can follow it.
 *
 * With Animations off (Settings) the viewer says nothing, and no small picture steps aside.
 */
@Stable
internal class ThumbnailPlaces {
    /** The photo the viewer shows. */
    var shownUri by mutableStateOf<String?>(null)
        private set

    /** Whether that photo has come back into its small picture, which is drawn again from then on and still says where it is. */
    var handedBack by mutableStateOf(false)
        private set
    private var placeUri: String? = null
    // Read by the viewer while it draws a photo on its way there, which is drawn again whenever this changes.
    private var place by mutableStateOf<ThumbnailPlace?>(null)

    fun show(uri: String) {
        if (uri != placeUri) { placeUri = null; place = null }
        shownUri = uri
        handedBack = false
    }

    /** The photo at [uri] has come to rest in the place of its small picture, which takes over while the photo fades. */
    fun handBack(uri: String) {
        if (shownUri == uri) handedBack = true
    }

    /** The viewer shows [uri] no longer; its small picture comes back. */
    fun done(uri: String) {
        if (shownUri == uri) { shownUri = null; handedBack = false }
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

    /** Where the small picture of [uri] is, if the page has one. */
    fun placeOf(uri: String): ThumbnailPlace? = place.takeIf { placeUri == uri }
}

/** One for the whole app unless a test provides its own: the viewer is in a window of its own above the pages. */
internal val LocalThumbnailPlaces = staticCompositionLocalOf { ThumbnailPlaces() }

/**
 * On the small picture of the photo at [uri], whose corners are rounded by [corner]: while the viewer shows that
 * photo, it reports where it is, and whether at least half of it is in view, and is not drawn until the photo has
 * come back into it.
 */
@Composable
internal fun Modifier.viewedInPlace(uri: String, corner: Dp): Modifier {
    val places = LocalThumbnailPlaces.current
    // Only the two small pictures concerned are composed again when the viewer moves on to another photo.
    val viewed by remember(places, uri) { derivedStateOf { places.shownUri == uri } }
    if (!viewed) return this
    val cornerPx = with(LocalDensity.current) { corner.toPx() }
    val list = LocalPhotoListArea.current
    DisposableEffect(places, uri) { onDispose { places.gone(uri) } }
    return onGloballyPositioned { coordinates ->
        val whole = Rect(coordinates.positionOnScreen(), coordinates.size.toSize())
        val inView = coordinates.boundsInWindow()
        val enough = inView.width * inView.height >= whole.width * whole.height / 2f
        places.report(uri, if (coordinates.isAttached) ThumbnailPlace(whole, cornerPx, inView = enough, area = list?.bounds) else null)
    }.graphicsLayer {
        // Unseen only while the viewer has the photo: once the viewer is done with it, it shows at once, without
        // waiting to be composed again.
        alpha = if (places.shownUri == uri && !places.handedBack) 0f else 1f
    }
}
