package com.luma.gallery.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.Photo
import com.luma.gallery.data.ThemeMode
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import kotlinx.coroutines.runBlocking
import com.luma.gallery.data.ExternalPhotoReader
import com.luma.gallery.data.ExternalPhotoRequest
import com.luma.gallery.data.createVideoFixture
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import org.junit.Rule
import org.junit.Test

/**
 * A photo swiped down to close the viewer. With Animations on it goes back into the place of its small picture on the
 * page beneath, or with none in view goes on down and fades, and the viewer closes once it has left; from the moment
 * it is let go a touch reaches the page. Let go early, it returns and the viewer stays. With Animations off the
 * viewer closes as the finger lifts.
 */
class PhotoViewerCloseTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = mutableListOf<File>()
    private val dismissals = AtomicInteger()
    private val pagePresses = AtomicInteger()
    private val places = ThumbnailPlaces()
    private var video: Uri? = null
    private val pageColour = Color(0xFFE8B04A)
    private val photoColour = Color(0xFF286EA0)

    @Test fun swipedDownThePhotoGoesBackIntoThePlaceOfItsSmallPicture() {
        val photo = show(animations = true, smallPicture = true)
        compose.waitForIdle()
        // While the viewer shows the photo, its small picture has stepped aside and said where it is.
        assertEquals(photo.uri, places.shownUri)
        val place = places.placeOf(photo.uri)!!.bounds
        assertTrue("The small picture's place: $place", place.width > 100f && place.height > 100f)
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        compose.mainClock.advanceTimeBy(ViewerLandMillis / 3L)
        assertEquals("The viewer closed while the photo was still on its way", 0, dismissals.get())
        capture("viewer-landing")
        // Nearly there: the photo is over the place of its small picture and nowhere else, the page clear around it.
        compose.mainClock.advanceTimeBy(ViewerLandMillis * 2L / 3 - 20)
        assertEquals(0, dismissals.get())
        val nearlyThere = capture("viewer-landed")
        assertColour("in the small picture's place", photoColour, nearlyThere.getPixel(place.center.x.toInt(), place.center.y.toInt()))
        assertColour("beside it", pageColour, nearlyThere.getPixel((place.right + place.width / 2).toInt(), place.center.y.toInt()))
        assertColour("in the middle of the screen", pageColour, nearlyThere.getPixel(nearlyThere.width / 2, nearlyThere.height / 2))
        // Its small picture has taken over by now, before the viewer goes: the photo fades above it.
        assertEquals("The small picture is back while the viewer is still there", null, places.shownUri)
        compose.onNodeWithTag("photo-viewer").assertExists()
        compose.mainClock.advanceTimeBy(100)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
        assertEquals(null, places.shownUri)
    }

    @Test fun fromTheMomentThePhotoIsLetGoATouchReachesThePage() {
        show(animations = true, smallPicture = true)
        compose.waitForIdle()
        val display = context.resources.displayMetrics
        val at = Offset(display.widthPixels / 2f, display.heightPixels / 4f)
        // While the viewer is open, a touch is the viewer's.
        tapScreen(at)
        compose.waitForIdle()
        assertEquals(0, pagePresses.get())
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        compose.mainClock.advanceTimeBy(ViewerLandMillis / 3L)
        assertEquals("The photo is still on its way", 0, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertExists()
        tapScreen(at)
        assertEquals("The page beneath got the touch", 1, pagePresses.get())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
    }

    @After fun cleanUp() {
        files.forEach(File::delete)
        video?.let { context.contentResolver.delete(it, null, null) }
    }

    /**
     * A video is drawn by Android beside the page's own drawing and is not cut to the place of its small picture, so
     * it does not go there: it goes on down and fades, and its small picture stays on the page all along.
     */
    @Test fun aVideoSwipedDownGoesOnDownAndFadesWhileItsSmallPictureStays() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val uri = createVideoFixture(context).also { video = it }
        val clip = runBlocking { ExternalPhotoReader(context).read(ExternalPhotoRequest(uri, "video/mp4"))!! }
        show(animations = true, smallPicture = true, photo = clip)
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasTestTag("video-viewer-player") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Playing video"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("The small picture has not stepped aside", null, places.shownUri)
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        compose.mainClock.advanceTimeBy(ViewerCloseMillis / 2L)
        assertEquals("The viewer closed while the video was still on its way", 0, dismissals.get())
        capture("viewer-video-closing")
        assertEquals("The small picture is still not asked to step aside", null, places.shownUri)
        compose.mainClock.advanceTimeBy(ViewerCloseMillis.toLong())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
    }

    @Test fun swipedDownThePhotoGoesOnAndTheViewerClosesOnceItHasLeft() {
        show(animations = true)
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        assertEquals("The viewer closed while the photo was still on its way", 0, dismissals.get())
        compose.mainClock.advanceTimeBy(ViewerCloseMillis / 2L)
        assertEquals("The viewer closed while the photo was still on its way", 0, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertExists()
        capture("viewer-closing")
        compose.mainClock.advanceTimeBy(ViewerCloseMillis.toLong())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
    }

    @Test fun letGoEarlyThePhotoReturnsAndTheViewerStaysOpen() {
        show(animations = true)
        // A slow, short pull: neither far enough nor fast enough to close.
        swipeDownBy(120f, millis = 500)
        compose.waitForIdle()
        assertEquals(0, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertExists()
        // Back in place, it takes the next swipe like the first.
        swipeDownBy(500f, millis = 200)
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
    }

    @Test fun withAnimationsOffTheViewerClosesAsTheFingerLifts() {
        show(animations = false)
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        assertEquals("With Animations off nothing is waited for", 1, dismissals.get())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
    }

    private fun show(animations: Boolean, smallPicture: Boolean = false, photo: Photo = photo()): Photo {
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT, animations = animations) {
                CompositionLocalProvider(LocalThumbnailPlaces provides places) {
                    // The page beneath the viewer, in a colour that shows where the viewer lets it through.
                    Box(Modifier.fillMaxSize().background(pageColour).pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) if (awaitPointerEvent().type == PointerEventType.Press) pagePresses.incrementAndGet()
                        }
                    }) {
                        // The photo's small picture, as a page has it: in the photo's colour, cropped square.
                        if (smallPicture) Box(Modifier.offset(40.dp, 520.dp).size(120.dp).viewedInPlace(photo.uri, 12.dp)
                            .background(photoColour, RoundedCornerShape(12.dp)))
                    }
                    var open by remember { mutableStateOf(true) }
                    if (open) PhotoViewer(listOf(photo), photo.uri, {}, { dismissals.incrementAndGet(); open = false })
                }
            }
        }
        compose.onNodeWithTag("photo-viewer").assertExists()
        return photo
    }

    /** A tap as a finger makes it, which goes to whichever window takes touches there. */
    private fun tapScreen(at: Offset) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val down = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN to down, MotionEvent.ACTION_UP to down + 40).forEach { (action, time) ->
            val event = MotionEvent.obtain(down, time, action, at.x, at.y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            automation.injectInputEvent(event, true)
            event.recycle()
        }
    }

    private fun assertColour(where: String, wanted: Color, pixel: Int) {
        val got = Color(pixel)
        val off = maxOf(abs(got.red - wanted.red), abs(got.green - wanted.green), abs(got.blue - wanted.blue))
        assertTrue("$where: $got, not near $wanted", off < .12f)
    }

    private fun swipeDownBy(distance: Float, millis: Long) {
        compose.onNodeWithTag("photo-viewer").performTouchInput { swipeDown(startY = centerY, endY = centerY + distance, durationMillis = millis) }
    }

    private fun photo(): Photo {
        val file = File.createTempFile("gallery-viewer-close-", ".jpg", context.cacheDir).also(files::add)
        Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawColor(photoColour.toArgb())
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()
        }
        return Photo(1L, Uri.fromFile(file).toString(), file.name, "Test", "Test/", 1_700_000_000_000, width = 1600, height = 1200)
    }

    private fun capture(name: String): Bitmap {
        // What was drawn reaches the screen a moment later.
        SystemClock.sleep(300)
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val output = File(context.getExternalFilesDir(null), "qa/$name.png")
        output.parentFile!!.mkdirs()
        output.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Read by the test afterwards, so as a plain bitmap.
        return screenshot.copy(Bitmap.Config.ARGB_8888, false).also { screenshot.recycle() }
    }
}
