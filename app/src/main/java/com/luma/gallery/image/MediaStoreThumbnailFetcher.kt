package com.luma.gallery.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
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
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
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
    private val imageLoader: ImageLoader,
) : Fetcher {
    @RequiresApi(29)
    override suspend fun fetch(): FetchResult? = permits.withPermit {
        try {
            // A sharp cover made before is read from the app's own copy, as quickly as a preview.
            val coverKey = options.parameters.value<String>(SHARP_COVER)
            val coverSide = coverSide(tile.width, tile.height)
            if (coverKey != null) savedCover(coverKey, coverSide)?.let { return it }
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
            // A cover the preview cannot fill is read from the photo itself once, and a copy of the cover's size is kept.
            if (coverKey != null && previewTooSmall(bitmap.width, bitmap.height, tile.width, tile.height)) {
                bitmap.recycle()
                return coverFromPhoto(coverKey, coverSide)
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

    // Sampled: a cover made for a smaller tile is read again when the tile grows (fewer per row).
    private fun coverResult(bitmap: Bitmap) =
        DrawableResult(BitmapDrawable(options.context.resources, bitmap), isSampled = true, dataSource = DataSource.DISK)

    private suspend fun savedCover(key: String, side: Int): FetchResult? = withContext(Dispatchers.IO) {
        val snapshot = imageLoader.diskCache?.openSnapshot("$key:$side") ?: return@withContext null
        snapshot.use { BitmapFactory.decodeFile(it.data.toFile().path) }?.let(::coverResult)
    }

    /** Reads the photo at just over [side] on its short side, keeps a copy for next time and returns it. */
    @RequiresApi(29)
    private suspend fun coverFromPhoto(key: String, side: Int): FetchResult = withContext(Dispatchers.IO) {
        val photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(options.context.contentResolver, uri)) { decoder, info, _ ->
            val scale = max(side.toDouble() / info.size.width, side.toDouble() / info.size.height).coerceAtMost(1.0)
            decoder.setTargetSize(ceil(info.size.width * scale).toInt().coerceAtLeast(1), ceil(info.size.height * scale).toInt().coerceAtLeast(1))
            // Kept in ordinary memory, so the copy can be written.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        currentCoroutineContext().ensureActive()
        imageLoader.diskCache?.openEditor("$key:$side")?.let { editor ->
            try {
                FileOutputStream(editor.data.toFile()).use { photo.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                editor.commit()
            } catch (failure: Exception) {
                editor.abort()
            }
        }
        coverResult(photo)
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
         * The short side a cover copy is kept at for a tile of [tileWidth] x [tileHeight]: rounded up to a step of 128
         * pixels, so tiles a few pixels apart share one copy and a slightly larger one does not need a new read.
         */
        fun coverSide(tileWidth: Int, tileHeight: Int): Int = (ceil(max(tileWidth, tileHeight) / 128.0).toInt() * 128).coerceAtLeast(128)

        /** Whether a preview of [width] x [height] would be stretched by more than a tenth to cover the tile. */
        fun previewTooSmall(width: Int, height: Int, tileWidth: Int, tileHeight: Int): Boolean =
            width > 0 && height > 0 && max(tileWidth.toDouble() / width, tileHeight.toDouble() / height) > 1.1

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
            return MediaStoreThumbnailFetcher(data, options, Size(bound, bound), Size(width, height), permits, imageLoader)
        }
    }
}
