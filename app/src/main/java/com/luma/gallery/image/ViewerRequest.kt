package com.luma.gallery.image

import android.app.ActivityManager
import android.content.Context
import androidx.compose.ui.unit.IntSize
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.luma.gallery.data.Photo
import kotlin.math.min

/** A photo's picture in the viewer, kept apart from its thumbnail and renewed when the file changes. */
internal fun viewerMemoryCacheKey(photo: Photo): String = "viewer-v1:${photo.uri}:${photo.dateModified}:${photo.size}"

/** The original, read for a viewer page. The page sizes it to itself; [prepareViewerPictures] asks for the same. */
internal fun viewerRequest(context: Context, photo: Photo): ImageRequest.Builder = ImageRequest.Builder(context)
    .data(photo.uri)
    .memoryCacheKey(viewerMemoryCacheKey(photo))

/**
 * The photos a viewer showing the one at [index] prepares, nearest first and the next one before the previous one: at
 * most [perSide] on each side, and no more than fit in [budgetBytes] at the size of a page, [pageSize].
 */
internal fun viewerNeighbors(photos: List<Photo>, index: Int, perSide: Int, pageSize: IntSize, budgetBytes: Long): List<Photo> {
    val chosen = mutableListOf<Photo>()
    var left = budgetBytes
    for (step in 1..perSide) for (neighbor in intArrayOf(index + step, index - step)) {
        val photo = photos.getOrNull(neighbor)?.takeIf(::keepsStillPicture) ?: continue
        val bytes = viewerPictureBytes(photo, pageSize)
        if (bytes > left) return chosen
        left -= bytes
        chosen += photo
    }
    return chosen
}

/** A video has no picture to prepare, and Coil keeps only still pictures in memory, so a GIF would be read for nothing. */
private fun keepsStillPicture(photo: Photo): Boolean = !photo.isVideo && !photo.mimeType.equals("image/gif", ignoreCase = true)

/**
 * At most the memory a photo's picture takes on a page of [pageSize]: fitted into it and never enlarged, whichever way
 * the photo is turned (Android's media list may give the size before turning). A whole page when the size is unknown.
 */
internal fun viewerPictureBytes(photo: Photo, pageSize: IntSize): Long {
    if (photo.width <= 0 || photo.height <= 0) return pageSize.width.toLong() * pageSize.height * BYTES_PER_PIXEL
    return maxOf(fittedPixels(photo.width, photo.height, pageSize), fittedPixels(photo.height, photo.width, pageSize)) * BYTES_PER_PIXEL
}

/** The pixels of a [width] by [height] picture fitted into [page] and never enlarged, rounded up. */
private fun fittedPixels(width: Int, height: Int, page: IntSize): Long {
    val w = width.toLong()
    val h = height.toLong()
    return if (w * page.height >= h * page.width) {
        // Wider than the page in proportion: its width sets the scale.
        val fittedWidth = min(w, page.width.toLong())
        fittedWidth * ceilDiv(h * fittedWidth, w)
    } else {
        val fittedHeight = min(h, page.height.toLong())
        fittedHeight * ceilDiv(w * fittedHeight, h)
    }
}

private fun ceilDiv(dividend: Long, divisor: Long): Long = (dividend + divisor - 1) / divisor

/** Pictures are kept with four bytes for each pixel. */
private const val BYTES_PER_PIXEL = 4L

/** Photos prepared on each side of the one on screen, at most: one on phones Android counts as low on memory, otherwise two. */
internal fun viewerNeighborsPerSide(context: Context): Int =
    if (context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true) 1 else 2

/**
 * Memory the prepared pictures may take: half of what Coil keeps for pictures, so the photo on screen and the grid's
 * thumbnails keep the rest. On a phone with less memory, or for large pictures such as screenshots, fewer are prepared.
 */
internal fun viewerPreparationBudget(context: Context): Long = (context.imageLoader.memoryCache?.maxSize ?: 0) / 2L

/**
 * Reads [photos] into memory at the size of a viewer page, [pageSize], where their pages find them: a photo swiped to
 * is sharp at once instead of showing its thumbnail first. One after the other, so an older phone is not kept busy
 * with several at a time.
 */
internal suspend fun prepareViewerPictures(context: Context, photos: List<Photo>, pageSize: IntSize) {
    val loader = context.imageLoader
    for (photo in photos) {
        // As Coil's AsyncImage asks for it on a page: fitted into the page, and never enlarged past the original.
        loader.execute(
            viewerRequest(context, photo).size(pageSize.width, pageSize.height).scale(Scale.FIT)
                .precision(Precision.INEXACT).build(),
        )
    }
}
