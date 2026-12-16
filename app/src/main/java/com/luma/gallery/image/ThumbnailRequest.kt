package com.luma.gallery.image

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import com.luma.gallery.data.Photo
import com.luma.gallery.ui.LocalAnimations

internal const val MEDIASTORE_THUMBNAIL = "gallery#media-store-thumbnail"
internal const val THUMBNAIL_ASPECT_RATIO = "gallery#thumbnail-aspect-ratio"
/**
 * A cover, with the key its own copy is kept under: when Android's stored preview is smaller than the tile, the photo
 * itself is read once at the tile's size and that copy is used from then on.
 */
internal const val SHARP_COVER = "gallery#sharp-cover"

internal fun thumbnailMemoryCacheKey(photo: Photo): String =
    "thumbnail-v1:${photo.uri}:${photo.dateModified}:${photo.size}"

/** How long a thumbnail that was not in memory takes to appear. */
internal const val ThumbnailFadeMillis = 150

/**
 * Keep thumbnails separate from full-screen images and invalidate them when a file changes.
 *
 * With [fade], a thumbnail that has to be read first appears softly instead of at one stroke: beside the ones that
 * are in memory and there from the first moment, a late one is otherwise seen as a flicker. One from memory is shown
 * as it is, never faded.
 */
internal fun thumbnailRequest(context: Context, photo: Photo, fade: Boolean = true, cover: Boolean = false): ImageRequest = ImageRequest.Builder(context)
    .data(photo.uri)
    .setParameter(MEDIASTORE_THUMBNAIL, true)
    .setParameter(THUMBNAIL_ASPECT_RATIO, if (photo.width > 0 && photo.height > 0) photo.width.toDouble() / photo.height else 0.0)
    // Videos keep their preview frame: reading one anew costs far more than a photo.
    .setParameter(SHARP_COVER, if (cover && !photo.isVideo) "cover-v1:" + thumbnailMemoryCacheKey(photo) else null)
    // A cover kept apart, so a sharper one read from the photo is not taken for the grid's small one or the other way round.
    .memoryCacheKey(if (cover) "cover-v1:" + thumbnailMemoryCacheKey(photo) else thumbnailMemoryCacheKey(photo))
    // A place larger than the thumbnail in memory was made for has it read again: until then it shows that one.
    .placeholderMemoryCacheKey(thumbnailMemoryCacheKey(photo))
    // Fades were off here once: many at a time keep redrawing the grid while a fast fling is already busy. On the
    // test emulator a fling through 300 unread thumbnails drew the same with and without them, which a phone has yet
    // to confirm. If fast scrolling feels heavier, this is the first thing to take out again.
    .crossfade(if (fade) ThumbnailFadeMillis else 0)
    .build()

@Composable
internal fun rememberThumbnailRequest(photo: Photo): ImageRequest {
    val context = LocalContext.current
    val fade = LocalAnimations.current
    return remember(context, photo.uri, photo.dateModified, photo.size, photo.width, photo.height, fade) { thumbnailRequest(context, photo, fade) }
}

/**
 * The large cover of a folder, album or country. Android stores a preview of each photo no longer than about 571
 * pixels whatever size is asked for; a cover half the screen wide would stretch it and look soft.
 */
@Composable
internal fun rememberCoverRequest(photo: Photo): ImageRequest {
    val context = LocalContext.current
    val fade = LocalAnimations.current
    return remember(context, photo.uri, photo.dateModified, photo.size, photo.width, photo.height, fade) { thumbnailRequest(context, photo, fade, cover = true) }
}
