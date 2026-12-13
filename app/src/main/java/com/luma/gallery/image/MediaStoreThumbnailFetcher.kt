package com.luma.gallery.image

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.MediaStore
import android.provider.DocumentsContract
import android.util.Size
import androidx.annotation.RequiresApi
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.Dimension
import coil.size.Scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Grid images use MediaStore's persisted thumbnails instead of reopening every original.
 * Coil still owns size-aware memory caching, lifecycle cancellation, and older-device decoding.
 */
internal class MediaStoreThumbnailFetcher(
    private val uri: Uri,
    private val options: Options,
    private val size: Size,
    /** The tile the thumbnail is for. */
    private val tile: Size,
    private val permits: Semaphore,
) : Fetcher {
    @RequiresApi(29)
    override suspend fun fetch(): FetchResult? = permits.withPermit {
        try {
            val bitmap = coroutineScope {
                val signal = CancellationSignal()
                // Awaiting a child lets cancellation signal the provider even while its blocking
                // call is still running. Rapid scrolling cancels thumbnails that leave the grid.
                val loading = async(Dispatchers.IO) {
                    options.context.contentResolver.loadThumbnail(uri, size, signal)
                }
                try {
                    loading.await()
                } catch (cancelled: CancellationException) {
                    signal.cancel()
                    throw cancelled
                }
            }
            val mayHaveMore = thumbnailMayHaveMore(bitmap.width, bitmap.height, size.width)
            // Kept no larger than the tile needs, so that many more of them fit in the memory for pictures.
            val keep = thumbnailSizeToKeep(bitmap.width, bitmap.height, tile.width, tile.height, fill = options.scale == Scale.FILL)
            val kept = if (keep == null) bitmap else Bitmap.createScaledBitmap(bitmap, keep.first, keep.second, true).also { smaller ->
                if (smaller !== bitmap) bitmap.recycle()
            }
            DrawableResult(BitmapDrawable(options.context.resources, kept), isSampled = mayHaveMore || keep != null, dataSource = DataSource.DISK)
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            // Some providers/devices cannot generate a thumbnail. Returning null lets Coil's
            // normal image/video fetcher decode the original at the requested view size.
            null
        }
    }

    /**
     * Whether a larger request could bring a larger thumbnail, which Coil calls sampled. loadThumbnail only scales
     * down to fit inside its square [bound]; a thumbnail that comes back smaller already has every pixel Android
     * offers: the original is small, or Android keeps its thumbnails no larger (a panorama's 571 x 171).
     *
     * Coil reads a cached image again when it is smaller than its tile and was sampled. Reporting every thumbnail as
     * sampled made these read again each time a grid was rebuilt, such as on returning from Albums, for the same
     * pixels: they blinked in one by one while the rest came from memory.
     */
    internal companion object {
        fun thumbnailMayHaveMore(width: Int, height: Int, bound: Int): Boolean = max(width, height) >= bound

        /**
         * The size to keep a thumbnail of [width] x [height] at for a tile of [tileWidth] x [tileHeight]: just enough
         * to cover the tile ([fill]) or to fit inside it, or null to keep it as it is.
         *
         * Android hands a thumbnail back up to twice as wide and as high as asked for. Kept at that size, the memory
         * for pictures held about two screens of them; the others were read again whenever a page was shown anew, and
         * appeared late beside those still in memory.
         */
        fun thumbnailSizeToKeep(width: Int, height: Int, tileWidth: Int, tileHeight: Int, fill: Boolean): Pair<Int, Int>? {
            if (width <= 0 || height <= 0 || tileWidth <= 0 || tileHeight <= 0) return null
            val wide = tileWidth.toDouble() / width
            val high = tileHeight.toDouble() / height
            val scale = if (fill) max(wide, high) else min(wide, high)
            // Not for the sake of a few pixels.
            if (scale > .85) return null
            // Never a pixel short of the tile: Coil would read a thumbnail again that does not cover it.
            return ceil(width * scale).toInt().coerceIn(1, width) to ceil(height * scale).toInt().coerceIn(1, height)
        }
    }

    class Factory : Fetcher.Factory<Uri> {
        // Avoid launching dozens of video-frame/thumbnail requests during a quick fling.
        private val permits = Semaphore(3)

        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (Build.VERSION.SDK_INT < 29 || data.scheme != "content" ||
                (data.authority != MediaStore.AUTHORITY && !DocumentsContract.isDocumentUri(options.context, data)) ||
                options.parameters.value<Boolean>(MEDIASTORE_THUMBNAIL) != true) return null
            val width = (options.size.width as? Dimension.Pixels)?.px ?: return null
            val height = (options.size.height as? Dimension.Pixels)?.px ?: return null
            // loadThumbnail fits inside its bounding box. Ask for enough pixels to cover a
            // cropped tile, otherwise a 160x107 landscape preview cannot satisfy a 160x160
            // FILL request and Coil rereads it on every return. A square bound also covers
            // EXIF rotations, while the long-edge cap limits work on extreme panoramas.
            val ratio = options.parameters.value<Double>(THUMBNAIL_ASPECT_RATIO) ?: 0.0
            val longEdge = if (ratio > 0 && ratio.isFinite()) {
                max(max(width, height).toDouble(), max(height * ratio, width / ratio))
            } else max(width, height) * 2.0
            val bound = ceil(longEdge).toInt().coerceIn(1, 2048)
            return MediaStoreThumbnailFetcher(data, options, Size(bound, bound), Size(width, height), permits)
        }
    }
}
