package com.luma.gallery.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.IntSize
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.EventListener
import coil.ImageLoader
import coil.decode.DataSource
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.luma.gallery.data.Photo
import com.luma.gallery.data.ThemeMode
import com.luma.gallery.image.viewerMemoryCacheKey
import com.luma.gallery.image.viewerNeighbors
import com.luma.gallery.image.viewerNeighborsPerSide
import com.luma.gallery.image.viewerPictureBytes
import com.luma.gallery.image.viewerPreparationBudget
import java.io.File
import java.util.Collections
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Once the photo on screen is sharp, the viewer reads the photos beside it, nearest first and only as many as fit in
 * its share of memory, and a swipe finds the next one ready instead of reading it again.
 */
class ViewerPreparationTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = mutableListOf<File>()
    private var original: ImageLoader? = null
    private lateinit var loader: ImageLoader
    private val reads = Collections.synchronizedList(mutableListOf<Read>())

    /** A picture Coil delivered: its key, whether a page asked for it (not the preparing), and whether it came from memory. */
    private data class Read(val key: String, val byPage: Boolean, val fromMemory: Boolean)

    @Before fun listen() {
        loader = Coil.imageLoader(context).also { original = it }.newBuilder()
            .eventListener(object : EventListener {
                override fun onSuccess(request: ImageRequest, result: SuccessResult) {
                    // Only the viewer's pictures; thumbnails have keys of their own.
                    val key = request.memoryCacheKey?.key?.takeIf { it.startsWith("viewer-") } ?: return
                    // A page shows the thumbnail meanwhile; the preparing has nothing to show.
                    reads += Read(key, byPage = request.placeholderMemoryCacheKey != null, fromMemory = result.dataSource == DataSource.MEMORY_CACHE)
                }
            })
            .build()
        loader.memoryCache?.clear()
        Coil.setImageLoader(loader)
    }

    @After fun restore() {
        original?.let(Coil::setImageLoader)
        files.forEach(File::delete)
    }

    @Test fun thePhotosBesideTheOneOnScreenAreReadAfterItAndASwipeFindsTheNextReady() {
        val photos = (0 until 5).map { photo(it, 1600, 1200) }
        val prepared = openThirdAndAwaitPreparing(photos)
        assertEquals("The next photo was not prepared first", photos[3], prepared.firstOrNull())

        compose.onNodeWithTag("photo-viewer").performTouchInput { swipeLeft() }
        val next = viewerMemoryCacheKey(photos[3])
        compose.waitUntil(5_000) { reads.toList().any { it.key == next && it.byPage } }
        assertTrue("The next photo's page did not find it in memory", reads.toList().any { it.key == next && it.byPage && it.fromMemory })
        assertEquals("The next photo was read from its file again", 1, reads.toList().count { it.key == next && !it.fromMemory })
    }

    /** Pictures as tall as the screen take the most memory: the preparing stops at its share of it. */
    @Test fun largePicturesArePreparedOnlyAsFarAsTheirShareOfMemory() {
        val photos = (0 until 5).map { photo(it, 1200, 2700) }
        val prepared = openThirdAndAwaitPreparing(photos)
        val page = compose.onNodeWithTag("photo-viewer").fetchSemanticsNode().size
        val budget = viewerPreparationBudget(context)
        val kept = prepared.sumOf { keptBytes(it) }
        Log.i(TAG, "page=$page memoryForPictures=${loader.memoryCache?.maxSize} share=$budget each=${viewerPictureBytes(photos[0], page)} prepared=${prepared.size} kept=$kept")
        assertTrue("The prepared pictures take $kept bytes, more than their share of $budget", kept <= budget)

        // A second later still nothing further is read.
        val until = SystemClock.uptimeMillis() + 1_000
        compose.waitUntil(5_000) { SystemClock.uptimeMillis() >= until }
        val expected = (listOf(photos[2]) + prepared).map(::viewerMemoryCacheKey)
        assertEquals("More was read than fits", expected, reads.toList().filter { !it.fromMemory }.map { it.key })
    }

    /**
     * Opens the third of [photos] and waits until Coil has delivered it and the photos the viewer prepares beside it,
     * checking the order and that each prepared picture takes no more memory than estimated. Returns the prepared ones.
     */
    private fun openThirdAndAwaitPreparing(photos: List<Photo>): List<Photo> {
        val shown = photos[2]
        compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoViewer(photos, shown.uri, {}, {}) } }
        compose.waitForIdle()
        val page: IntSize = compose.onNodeWithTag("photo-viewer").fetchSemanticsNode().size
        val prepared = viewerNeighbors(photos, 2, viewerNeighborsPerSide(context), page, viewerPreparationBudget(context))
        val expected = (listOf(shown) + prepared).map(::viewerMemoryCacheKey)
        // Coil reports each picture after keeping it, one after the other on the main thread.
        compose.waitUntil(10_000) { expected.all { key -> reads.toList().any { it.key == key } } }
        val firstReads = reads.toList().filter { !it.fromMemory }
        assertEquals("Not the photo on screen first and then the ones beside it, nearest first", expected, firstReads.map { it.key })
        assertTrue("The photo on screen was not read by its page", firstReads.first().byPage)
        assertTrue("A photo beside it was read by its page rather than prepared", firstReads.drop(1).none { it.byPage })
        for (photo in prepared) {
            val estimate = viewerPictureBytes(photo, page)
            assertTrue("${photo.name} takes ${keptBytes(photo)} bytes, more than the estimated $estimate", keptBytes(photo) <= estimate)
        }
        return prepared
    }

    private fun keptBytes(photo: Photo): Long {
        val bitmap = loader.memoryCache?.get(MemoryCache.Key(viewerMemoryCacheKey(photo)))?.bitmap
        assertNotNull("${photo.name} is not in memory", bitmap)
        return bitmap!!.width.toLong() * bitmap.height * 4
    }

    private fun photo(index: Int, width: Int, height: Int): Photo {
        val file = File.createTempFile("gallery-viewer-$index-", ".jpg", context.cacheDir).also(files::add)
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawColor(Color.rgb(40 * index, 90, 160 - 20 * index))
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()
        }
        return Photo(index + 1L, Uri.fromFile(file).toString(), file.name, "Test", "Test/", 1_700_000_000_000 - index, width = width, height = height)
    }

    private companion object {
        const val TAG = "ViewerPreparationTest"
    }
}
