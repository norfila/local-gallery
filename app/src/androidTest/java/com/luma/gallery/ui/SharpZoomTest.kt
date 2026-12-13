package com.luma.gallery.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.Photo
import com.luma.gallery.data.ThemeMode
import com.luma.gallery.image.PLAIN_ZOOM_LIMIT
import com.luma.gallery.image.PixelRect
import com.luma.gallery.image.SharpPart
import com.luma.gallery.image.fittedPicture
import java.io.BufferedOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Sharp zoom in the viewer: zoomed in, the part of the photo on screen is read from the file and drawn where that part
 * of the photo is, with a wider part at half the detail around it for moves and zoom-outs; a see-through photo looks the
 * same once sharp; a pinch goes up to twice the photo's real size; a drag stops at the photo's edges; nothing read
 * outlives the viewer; and with the setting off, or for a file that cannot be read in parts, zoom stops at 5x.
 */
class SharpZoomTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = mutableListOf<File>()

    @Before fun noPartsLeft() = assertEquals("parts left over from an earlier test", 0, SharpPart.live.get())

    @After fun cleanUp() {
        files.forEach(File::delete)
    }

    @Test fun aDoubleTapShowsTheMiddleSharpAndInItsPlace() {
        var sharp by mutableStateOf(false)
        val photo = stripedPhoto()
        compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoViewer(listOf(photo), photo.uri, {}, {}, sharpZoom = sharp) } }
        awaitPicture()
        page().performTouchInput { doubleClick(center) }
        compose.waitUntil(5_000) { zoom().scale == 2.5f }
        // Without sharp zoom nothing is read, and the stripes, finer than the picture's pixels, are a blur.
        waitMillis(800)
        assertEquals(0, zoom().sharpSampleSize)
        val plain = page().captureToImage().asAndroidBitmap()

        compose.runOnIdle { sharp = true }
        compose.waitUntil(10_000) { zoom().sharpSampleSize > 0 }
        val zoom = zoom()
        assertEquals("every pixel of the file", 1, zoom.sharpSampleSize)
        // At 2.5x the middle two fifths of the photo's width are in view, and all of its height.
        val area = zoom.sharpArea!!
        assertTrue("$area does not cover the view", area.left <= 1200 && area.right >= 2800 && area.top == 0 && area.bottom == 3000)
        val shot = page().captureToImage().asAndroidBitmap()

        val plainStripes = stripeEdges(plain)
        val sharpStripes = stripeEdges(shot)
        Log.i(TAG, "stripe edges across the middle: plain $plainStripes, sharp $sharpStripes")
        assertTrue("the stripes are not sharp: $sharpStripes edges against $plainStripes", sharpStripes > 100 && sharpStripes > plainStripes * 3)
        // The red mark at (1500, 1000) to (1512, 1012) is where the picture has it.
        val (markX, markY) = onScreen(1506.0, 1006.0, shot.width, shot.height, scale = 2.5f)
        assertTrue("no mark at ($markX, $markY): ${Integer.toHexString(shot.getPixel(markX, markY))}", red(shot.getPixel(markX, markY)))
        for ((dx, dy) in listOf(-16 to 0, 16 to 0, 0 to -16, 0 to 16)) {
            assertTrue("the mark reaches (${markX + dx}, ${markY + dy})", !red(shot.getPixel(markX + dx, markY + dy)))
        }
        plain.recycle()
        shot.recycle()
    }

    @Test fun aPinchGoesToTwiceTheRealSizeAndAMoveReadsWhereTheViewWent() {
        val photo = stripedPhoto()
        compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoViewer(listOf(photo), photo.uri, {}, {}) } }
        awaitPicture()
        // 4000 pixels across a 1080-pixel page: real size at 3.7x, twice that at 7.4x. Known before any zoom.
        val limit = 2 * 4000f / page().fetchSemanticsNode().size.width
        compose.waitUntil(5_000) { abs(zoom().maxZoom - limit) < .01f }
        pinchOut()
        compose.waitUntil(5_000) { abs(zoom().scale - limit) < .01f }
        compose.waitUntil(10_000) { zoom().sharpSampleSize == 1 }
        val before = zoom().sharpArea!!

        // Drag the view a third of the page to the right: the part read next reaches further left.
        page().performTouchInput { swipe(center, center + Offset(width / 3f, 0f), durationMillis = 400) }
        compose.waitUntil(10_000) { zoom().sharpArea?.let { it.left < before.left } == true }
    }

    /** After a double tap the whole photo is read around the view at half the detail; zoomed out, that part is enough. */
    @Test fun aDoubleTapAlsoReadsTheWholePhotoAtHalfDetailAndAZoomOutUsesIt() {
        val photo = stripedPhoto()
        compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoViewer(listOf(photo), photo.uri, {}, {}) } }
        awaitPicture()
        page().performTouchInput { doubleClick(center) }
        compose.waitUntil(10_000) { zoom().let { it.sharpSampleSize == 1 && it.aroundSampleSize == 2 } }
        val whole = PixelRect(0, 0, 4000, 3000)
        assertEquals("all of the photo, every second pixel", whole, zoom().aroundArea)
        assertEquals(2, SharpPart.live.get())

        // Pinched from 2.5x to 1.7x: every second pixel is as much detail as the screen shows now, and the part around
        // covers the whole view, so it becomes the sharp part and nothing is read.
        page().performTouchInput {
            pinch(center - Offset(250f, 0f), center - Offset(170f, 0f), center + Offset(250f, 0f), center + Offset(170f, 0f), durationMillis = 500)
        }
        compose.waitUntil(5_000) { abs(zoom().scale - 1.7f) < .02f }
        val zoom = zoom()
        assertEquals(2, zoom.sharpSampleSize)
        assertEquals("the part around became the sharp part", whole, zoom.sharpArea)
        assertEquals("every fourth pixel is less than the picture has", 0, zoom.aroundSampleSize)
        // A part read for this view would cover less of the photo than all of it.
        waitMillis(1_000)
        assertEquals(whole, zoom().sharpArea)
        assertEquals(1, SharpPart.live.get())
    }

    /** At twice the real size, a move of more than half a screen stays inside the part read around the view before it. */
    @Test fun aMoveShowsWhatWasReadAroundTheViewBeforeIt() {
        val photo = stripedPhoto()
        compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoViewer(listOf(photo), photo.uri, {}, {}) } }
        awaitPicture()
        val pageSize = page().fetchSemanticsNode().size
        val limit = 2 * 4000f / pageSize.width
        compose.waitUntil(5_000) { abs(zoom().maxZoom - limit) < .01f }
        pinchOut()
        compose.waitUntil(5_000) { abs(zoom().scale - limit) < .01f }
        compose.waitUntil(10_000) { zoom().let { it.sharpSampleSize == 1 && it.aroundSampleSize == 2 } }
        val before = zoom()
        val sharp = before.sharpArea!!
        val around = before.aroundArea!!
        val view = inView(before, pageSize.width, pageSize.height)
        // A screen past the view to each side; up and down, to the photo's edges, which are nearer.
        assertTrue("$around does not reach a screen past $view",
            around.left <= view.left - view.width + 1 && around.right >= view.right + view.width - 1 && around.top == 0 && around.bottom == 3000)

        // Dragged 0.6 screens right and 0.3 down: the view leaves the sharp part, but not the part around.
        page().performTouchInput { swipe(center, center + Offset(width * .6f, height * .3f), durationMillis = 300) }
        val moved = inView(zoom(), pageSize.width, pageSize.height)
        assertTrue("the view $moved is still inside the sharp part $sharp", !sharp.contains(moved))
        assertTrue("the view $moved is outside the part read around it before, $around", around.contains(moved))
        // Then the sharp part is read for the new view, and the part around for it, which now reaches further left.
        compose.waitUntil(10_000) {
            zoom().let { it.sharpArea?.contains(moved) == true && it.aroundArea?.let { next -> next.left < around.left } == true }
        }
        assertEquals(2, SharpPart.live.get())
    }

    /** A dragged photo stops at its edges, so the screen never shows past them; where it is smaller, it stays in the middle. */
    @Test fun aDraggedPhotoStopsAtItsEdges() {
        val photo = stripedPhoto()
        compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoViewer(listOf(photo), photo.uri, {}, {}) } }
        awaitPicture()
        val pageSize = page().fetchSemanticsNode().size
        val bounds = fittedPicture(pageSize.width, pageSize.height, pageSize.width, (pageSize.width * 3000.0 / 4000).roundToInt())
        page().performTouchInput { doubleClick(center) }
        compose.waitUntil(5_000) { zoom().scale == 2.5f }
        // At 2.5x the photo is wider than the screen but less tall: dragged right and down, its left edge stops at the
        // screen's, and it stays in the middle from top to bottom.
        page().performTouchInput { swipe(Offset(width * .05f, height * .4f), Offset(width * .95f, height * .7f), durationMillis = 500) }
        compose.waitForIdle()
        assertEquals("sideways", pageSize.width * 1.5f / 2, zoom().offset.x, 1f)
        assertEquals("up and down", 0f, zoom().offset.y, 2f)

        // Pinched to the limit, it is taller than the screen as well: dragged far down, its top edge stops at the screen's.
        pinchOut()
        compose.waitUntil(5_000) { zoom().scale > 7f }
        repeat(3) { page().performTouchInput { swipe(Offset(width / 2f, height * .2f), Offset(width / 2f, height * .8f), durationMillis = 300) } }
        compose.waitForIdle()
        val zoom = zoom()
        val top = pageSize.height / 2f + (bounds.top - pageSize.height / 2f) * zoom.scale + zoom.offset.y
        assertEquals("the photo's top edge is at the screen's", 0f, top, 1f)
        // Without the limit, the photo would have left the screen by now. (The top bar's shade darkens the very top.)
        val shot = page().captureToImage().asAndroidBitmap()
        for (y in listOf(shot.height / 4, shot.height / 2, shot.height * 3 / 4)) {
            assertTrue("the screen shows the photo at $y", !isBlack(shot.getPixel(shot.width / 2, y)))
        }
    }

    /** A half see-through PNG looks the same once it sharpens: the sharp part is drawn instead of the picture, not over it. */
    @Test fun aSeeThroughPhotoLooksTheSameOnceItIsSharp() {
        val photo = seeThroughPhoto()
        compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoViewer(listOf(photo), photo.uri, {}, {}) } }
        awaitPicture()
        val plain = middleBrightness()
        page().performTouchInput { doubleClick(center) }
        compose.waitUntil(10_000) { zoom().let { it.sharpSampleSize == 1 && it.aroundSampleSize == 2 } }
        // Half see-through white on the viewer's black: about 128 drawn once, about 191 drawn twice.
        val sharp = middleBrightness()
        Log.i(TAG, "see-through photo, middle of the screen: plain $plain, sharp $sharp")
        assertEquals("drawn twice where it is sharp", plain, sharp, 4.0)
    }

    @Test fun withSharpZoomOffAPinchStopsAt5xAndNothingIsRead() {
        val photo = stripedPhoto()
        compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoViewer(listOf(photo), photo.uri, {}, {}, sharpZoom = false) } }
        awaitPicture()
        pinchOut()
        compose.waitUntil(5_000) { zoom().scale == PLAIN_ZOOM_LIMIT }
        waitMillis(1_000)
        assertEquals(PLAIN_ZOOM_LIMIT, zoom().scale)
        assertEquals(0, zoom().sharpSampleSize)
        assertEquals(0, zoom().aroundSampleSize)
    }

    @Test fun aFileThatCannotBeReadInPartsKeepsThePlainZoom() {
        val photo = bmpPhoto()
        compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoViewer(listOf(photo), photo.uri, {}, {}) } }
        awaitPicture()
        pinchOut()
        compose.waitUntil(5_000) { zoom().scale == PLAIN_ZOOM_LIMIT }
        waitMillis(1_000)
        assertEquals(PLAIN_ZOOM_LIMIT, zoom().maxZoom)
        assertEquals(0, zoom().sharpSampleSize)
    }

    /** Closing the viewer while a part is being read: the part is let go when it arrives, and the one on screen at once. */
    @Test fun nothingReadOutlivesTheViewer() {
        var open by mutableStateOf(true)
        val photo = stripedPhoto()
        compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { if (open) PhotoViewer(listOf(photo), photo.uri, {}, {}) } }
        awaitPicture()
        page().performTouchInput { doubleClick(center) }
        compose.waitUntil(10_000) { zoom().let { it.sharpSampleSize > 0 && it.aroundSampleSize > 0 } }
        assertEquals(2, SharpPart.live.get())
        // A move starts the next read, and the viewer closes just after it began.
        page().performTouchInput { swipe(center, center + Offset(width / 3f, 0f), durationMillis = 200) }
        waitMillis(120)
        compose.runOnIdle { open = false }
        compose.waitUntil(5_000) { SharpPart.live.get() == 0 }
    }

    private fun page() = compose.onNodeWithTag("photo-viewer-image")

    private fun zoom(): ViewerZoom = page().fetchSemanticsNode().config[ViewerZoomKey]

    /** Waits until Coil's picture is on the page, beside the spinner in its middle: sharp zoom starts from it. */
    private fun awaitPicture() {
        compose.waitUntil(15_000) { page().captureToImage().asAndroidBitmap().let { shot -> !isBlack(shot.getPixel(shot.width / 4, shot.height / 2)) } }
    }

    /** Spreads two fingers from 60 to 900 pixels apart: fifteen times, more than any limit here. */
    private fun pinchOut() = page().performTouchInput {
        pinch(center - Offset(30f, 0f), center - Offset(450f, 0f), center + Offset(30f, 0f), center + Offset(450f, 0f), durationMillis = 700)
    }

    private fun waitMillis(millis: Long) {
        val until = SystemClock.uptimeMillis() + millis
        compose.waitUntil(millis + 5_000) { SystemClock.uptimeMillis() >= until }
    }

    /** The part of the 4000 x 3000 photo the screen shows at [zoom], on a [width] × [height] page. */
    private fun inView(zoom: ViewerZoom, width: Int, height: Int): PixelRect {
        val bounds = fittedPicture(width, height, width, (width * 3000.0 / 4000).roundToInt())
        // A screen point, through the zoom and the move, on the page and then on the photo.
        fun photoX(x: Int) = (width / 2.0 + (x - width / 2.0 - zoom.offset.x) / zoom.scale - bounds.left) * 4000 / bounds.width
        fun photoY(y: Int) = (height / 2.0 + (y - height / 2.0 - zoom.offset.y) / zoom.scale - bounds.top) * 3000 / bounds.height
        return PixelRect(floor(photoX(0)).toInt().coerceAtLeast(0), floor(photoY(0)).toInt().coerceAtLeast(0),
            ceil(photoX(width)).toInt().coerceAtMost(4000), ceil(photoY(height)).toInt().coerceAtMost(3000))
    }

    /** Where the photo's pixel ([x], [y]) is on a [width] × [height] page zoomed by [scale] around its middle. */
    private fun onScreen(x: Double, y: Double, width: Int, height: Int, scale: Float): Pair<Int, Int> {
        // Coil's picture of a 4000 x 3000 photo fills the page's width.
        val bounds = fittedPicture(width, height, width, (width * 3000.0 / 4000).roundToInt())
        val pageX = bounds.left + x * bounds.width / 4000
        val pageY = bounds.top + y * bounds.height / 3000
        return (width / 2.0 + (pageX - width / 2.0) * scale).roundToInt() to (height / 2.0 + (pageY - height / 2.0) * scale).roundToInt()
    }

    /** Sharp light-dark edges along the middle row of [shot], between the 25 % and 75 % marks: many for sharp stripes. */
    private fun stripeEdges(shot: Bitmap): Int {
        val y = shot.height / 2 + 100
        var edges = 0
        for (x in shot.width / 4 until shot.width * 3 / 4) {
            if (abs(brightness(shot.getPixel(x, y)) - brightness(shot.getPixel(x + 1, y))) > 100) edges++
        }
        return edges
    }

    /** The average brightness of the 40 x 40 pixels in the middle of the page. */
    private fun middleBrightness(): Double {
        val shot = page().captureToImage().asAndroidBitmap()
        var sum = 0.0
        for (y in shot.height / 2 - 20 until shot.height / 2 + 20) for (x in shot.width / 2 - 20 until shot.width / 2 + 20) sum += brightness(shot.getPixel(x, y))
        return sum / 1600
    }

    private fun brightness(color: Int) = (Color.red(color) + Color.green(color) + Color.blue(color)) / 3
    private fun red(color: Int) = Color.red(color) > 180 && Color.green(color) < 90 && Color.blue(color) < 90
    private fun isBlack(color: Int) = Color.red(color) < 8 && Color.green(color) < 8 && Color.blue(color) < 8

    /**
     * A 4000 x 3000 PNG (lossless) of upright stripes three pixels wide, too fine for the page-sized picture to show,
     * with a red 12-pixel mark at (1500, 1000).
     */
    private fun stripedPhoto(): Photo {
        val width = 4000
        val height = 3000
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val row = IntArray(width)
        for (y in 0 until height) {
            for (x in 0 until width) {
                row[x] = if (x in 1500 until 1512 && y in 1000 until 1012) Color.RED else if (x / 3 % 2 == 0) Color.rgb(20, 20, 20) else Color.rgb(235, 235, 235)
            }
            bitmap.setPixels(row, 0, width, 0, y, width, 1)
        }
        val file = file("png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return Photo(1, Uri.fromFile(file).toString(), file.name, "Test", "Test/", 1_700_000_000_000, width = width, height = height, mimeType = "image/png")
    }

    /** A 4000 x 3000 PNG of white, half see-through. */
    private fun seeThroughPhoto(): Photo {
        val bitmap = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.argb(128, 255, 255, 255)) }
        val file = file("png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return Photo(3, Uri.fromFile(file).toString(), file.name, "Test", "Test/", 1_700_000_000_000, width = 4000, height = 3000, mimeType = "image/png")
    }

    /** A 4000 x 3000 BMP: Android shows it, but cannot read it in parts. */
    private fun bmpPhoto(): Photo {
        val width = 4000
        val height = 3000
        val rowBytes = width * 3
        val size = 54 + rowBytes * height
        val header = ByteArray(54)
        fun put(offset: Int, value: Int, length: Int) { for (i in 0 until length) header[offset + i] = (value shr (8 * i)).toByte() }
        header[0] = 'B'.code.toByte(); header[1] = 'M'.code.toByte()
        put(2, size, 4); put(10, 54, 4); put(14, 40, 4); put(18, width, 4); put(22, height, 4); put(26, 1, 2); put(28, 24, 2)
        put(34, rowBytes * height, 4)
        val file = file("bmp")
        BufferedOutputStream(file.outputStream(), 1 shl 16).use { out ->
            out.write(header)
            val row = ByteArray(rowBytes) { index -> if (index / 9 % 2 == 0) 30 else 220.toByte() }
            repeat(height) { out.write(row) }
        }
        return Photo(2, Uri.fromFile(file).toString(), file.name, "Test", "Test/", 1_700_000_000_000, width = width, height = height, mimeType = "image/bmp")
    }

    private fun file(extension: String) = File.createTempFile("sharp-zoom-", ".$extension", context.cacheDir).also(files::add)

    private companion object {
        const val TAG = "SharpZoomTest"
    }
}
