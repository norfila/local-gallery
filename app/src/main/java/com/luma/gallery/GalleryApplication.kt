package com.luma.gallery

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import com.luma.gallery.image.MediaStoreThumbnailFetcher
import com.luma.gallery.image.ThumbnailKeeper
import com.luma.gallery.image.removeUnfinishedEdits
import kotlin.concurrent.thread

/** One bounded thumbnail loader is shared by every photo/video grid. */
class GalleryApplication : Application(), ImageLoaderFactory {
    private val thumbnails by lazy {
        ThumbnailKeeper(ThumbnailKeeper.bytesFor((getSystemService(ACTIVITY_SERVICE) as ActivityManager).memoryClass))
    }

    override fun onCreate() {
        super.onCreate()
        val started = System.currentTimeMillis()
        thread(name = "unfinished-edits", priority = Thread.MIN_PRIORITY) { removeUnfinishedEdits(cacheDir, started) }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        thumbnails.trimMemory(level)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(MediaStoreThumbnailFetcher.Factory())
            add(VideoFrameDecoder.Factory())
            // Animated images play where the file itself is shown (an opened photo). Android 9+ also plays
            // animated WebP; older versions play GIFs only. Grid thumbnails come from MediaStore and stay still.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
        }
        .crossfade(true)
        .eventListener(thumbnails)
        .build()
}
