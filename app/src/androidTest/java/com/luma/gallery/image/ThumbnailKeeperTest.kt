package com.luma.gallery.image

import android.content.ComponentCallbacks2
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import coil.ImageLoader
import coil.decode.DataSource
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import coil.size.Scale
import com.luma.gallery.data.Photo
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * A thumbnail stays in memory when opened photos fill it. Without the keeper it is pushed out and read again, which
 * showed as pictures appearing late on the page one came back to.
 */
class ThumbnailKeeperTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val megabyte = 1024 * 1024
    private var uri: Uri? = null

    @Before fun publishAPhoto() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "gallery-keeper-${SystemClock.uptimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Gallery QA keeper/")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val published = requireNotNull(context.contentResolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values))
        uri = published
        Bitmap.createBitmap(2000, 1500, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawColor(Color.rgb(40, 110, 160))
            context.contentResolver.openOutputStream(published)!!.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()
        }
        context.contentResolver.update(published, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    }

    @After fun removeThePhoto() {
        uri?.let { context.contentResolver.delete(it, null, null) }
    }

    @Test fun aThumbnailStaysInMemoryWhenOpenedPhotosFillIt() {
        // Without the keeper the thumbnail is gone once the large pictures are in and memory was cleaned up. If this
        // device did not clean up when asked, the test cannot tell the two apart.
        assumeTrue("Memory was not cleaned up on request", sourceAfterLargePictures(keeper = null) == DataSource.DISK)
        val keeper = ThumbnailKeeper(megabyte)
        assertEquals(DataSource.MEMORY_CACHE, sourceAfterLargePictures(keeper))
        assertTrue("The keeper holds the thumbnail: ${keeper.bytes}", keeper.bytes in 1..megabyte)
    }

    @Test fun inTheBackgroundHalfIsGivenBack() {
        val keeper = ThumbnailKeeper(megabyte)
        val loader = loader(keeper)
        runBlocking { assertTrue(loader.execute(request()) is SuccessResult) }
        val held = keeper.bytes
        // A 330 px thumbnail of a 4:3 photo is more than half a megabyte.
        assertTrue("$held", held > megabyte / 2)
        keeper.trimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals("Leaving the app alone gives nothing back", held, keeper.bytes)
        keeper.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertEquals(0, keeper.bytes)
        loader.shutdown()
    }

    @Test fun theKeeperTakesAnEighthOfTheAppsMemory() {
        assertEquals(24 * megabyte, ThumbnailKeeper.bytesFor(192))
        assertEquals(32 * megabyte, ThumbnailKeeper.bytesFor(256))
        assertEquals(2 * megabyte, ThumbnailKeeper.bytesFor(0))
    }

    /** Where a thumbnail comes from the second time, after large pictures filled the memory in between. */
    private fun sourceAfterLargePictures(keeper: ThumbnailKeeper?): DataSource {
        val loader = loader(keeper)
        val first = load(loader)
        assertEquals(DataSource.DISK, first)
        // As opened photos do: each takes half of the memory, so the thumbnail is the oldest and goes.
        repeat(4) { index ->
            loader.memoryCache!![MemoryCache.Key("large-$index")] = MemoryCache.Value(Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888))
        }
        repeat(3) { Runtime.getRuntime().gc(); System.runFinalization(); SystemClock.sleep(150) }
        return load(loader).also { loader.shutdown() }
    }

    // In a function of its own, so that nothing here holds the thumbnail once it returns.
    private fun load(loader: ImageLoader): DataSource = runBlocking {
        val result = loader.execute(request()) as SuccessResult
        val bitmap = (result.drawable as BitmapDrawable).bitmap
        assertTrue("Covers its 330 px tile and no more: ${bitmap.width} x ${bitmap.height}", bitmap.width == 440 && bitmap.height == 330)
        result.dataSource
    }

    private fun loader(keeper: ThumbnailKeeper?): ImageLoader = ImageLoader.Builder(context)
        .components { add(MediaStoreThumbnailFetcher.Factory()) }
        .memoryCache { MemoryCache.Builder(context).maxSizeBytes(8 * megabyte).build() }
        .apply { if (keeper != null) eventListener(keeper) }
        .build()

    // As a tile asks: its size, cropped to fill it.
    private fun request(): ImageRequest = thumbnailRequest(context, Photo(1L, uri.toString(), "keeper.jpg", "Test", "Test/", 1_700_000_000_000, width = 2000, height = 1500))
        .newBuilder().size(330, 330).precision(Precision.INEXACT).scale(Scale.FILL).build()
}
