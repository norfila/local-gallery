package com.luma.gallery.image

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import coil.EventListener
import coil.request.ImageRequest
import coil.request.SuccessResult

/**
 * Holds on to the thumbnails shown last, so that the large pictures of opened photos cannot push them out of memory.
 *
 * Coil keeps thumbnails and opened photos in one memory, oldest out first. A few opened photos fill it, and the
 * thumbnails of the page left behind were read again on return: a few still there, the rest appearing a moment later.
 * Coil goes on finding a picture in memory for as long as anything holds it (its weak references), so holding the
 * newest thumbnails here is enough; they are the same bitmaps, not copies.
 */
internal class ThumbnailKeeper(private val maxBytes: Int) : EventListener {
    private val kept = object : LruCache<String, Bitmap>(maxBytes.coerceAtLeast(1)) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    val bytes: Int get() = kept.size()

    override fun onSuccess(request: ImageRequest, result: SuccessResult) {
        if (request.parameters.value<Boolean>(MEDIASTORE_THUMBNAIL) != true) return
        val key = request.memoryCacheKey?.key ?: return
        val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return
        // Also for one that came from memory: shown again, it is among the newest again.
        kept.put(key, bitmap)
    }

    /**
     * Android asks for memory back. In the background half stays, about the page that was left, so that coming back
     * to the app shows its pictures at once; Coil's own memory is emptied there.
     */
    fun trimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level in ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW until ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) kept.trimToSize(maxBytes / 2)
    }

    companion object {
        /** An eighth of the memory Android grants the app; Coil's own memory for pictures is a fifth. */
        fun bytesFor(memoryClassMegabytes: Int): Int = memoryClassMegabytes.coerceIn(16, 512) * 1024 * 1024 / 8
    }
}
