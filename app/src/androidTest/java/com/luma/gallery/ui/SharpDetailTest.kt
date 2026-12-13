package com.luma.gallery.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.image.PixelRect
import com.luma.gallery.image.PlaneMap
import com.luma.gallery.image.SharpPart
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.graphics.Color as ComposeColor

/**
 * How a photo page draws the photo once parts of it are read: each pixel shows the sharp part, the part around it or the
 * picture underneath, never two of them, so see-through pixels look the same everywhere; no gap opens along a part's
 * edges; and each part is let go once it leaves the screen.
 */
class SharpDetailTest {
    @get:Rule val compose = createComposeRule()

    // A 100 x 100 photo shown twice its size on a 200 x 200 page.
    private val toPage = PlaneMap.scaleThenShift(2.0, 2.0, 0.0, 0.0)
    private val seeThroughRed = Color.argb(128, 255, 0, 0)
    private val seeThroughGreen = Color.argb(128, 0, 255, 0)
    private val seeThroughBlue = Color.argb(128, 0, 0, 255)

    private val details = mutableListOf<SharpDetail>()

    @Before fun noPartsLeft() = assertEquals("parts left over from an earlier test", 0, SharpPart.live.get())

    /** Clears what a test left on screen, also after a failure, so that no part outlives it; clearing lets every part go. */
    @After fun everyPartReleased() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { details.forEach(SharpDetail::clear) }
        assertEquals("parts not released", 0, SharpPart.live.get())
    }

    private fun newDetail() = SharpDetail().also(details::add)

    @Test fun eachPixelShowsOneOfThePictureAndThePartsAndNoGapOpens() {
        val detail = newDetail()
        // Around: every second pixel of (10, 10) to (90, 90). Sharp: every pixel of (30, 30) to (60, 60). All half
        // see-through, so that anything drawn twice would show.
        detail.showAround(part(2, PixelRect(10, 10, 90, 90), seeThroughGreen), toPage)
        detail.show(part(1, PixelRect(30, 30, 60, 60), seeThroughRed), toPage)
        val page = draw(detail)
        try {
            // Page pixels are twice the photo's: the sharp part covers 60 to 120, the part around 20 to 180.
            assertColor("the sharp part", seeThroughRed, page.getPixel(90, 90))
            assertColor("the sharp part, near its edge", seeThroughRed, page.getPixel(62, 118))
            assertColor("the part around", seeThroughGreen, page.getPixel(40, 40))
            assertColor("the part around, beside the sharp part", seeThroughGreen, page.getPixel(59, 90))
            assertColor("the part around, below the sharp part", seeThroughGreen, page.getPixel(90, 121))
            assertColor("the picture, past both parts", seeThroughBlue, page.getPixel(190, 190))
            assertColor("the picture, beside the part around", seeThroughBlue, page.getPixel(10, 100))
            // No gap: along a row across both parts' edges, every pixel shows at least one of the three.
            for (x in 5..75) assertTrue("nothing drawn at ($x, 90)", Color.alpha(page.getPixel(x, 90)) >= 120)
        } finally {
            page.recycle()
        }
        detail.clear()
    }

    @Test fun aPartAroundThatCoversAZoomedOutViewBecomesTheSharpPart() {
        val detail = newDetail()
        val around = part(2, PixelRect(10, 10, 90, 90), seeThroughGreen)
        detail.showAround(around, toPage)
        detail.show(part(1, PixelRect(30, 30, 60, 60), seeThroughRed), toPage)
        assertEquals(2, SharpPart.live.get())

        detail.promoteAround()
        assertSame(around, detail.part)
        assertNull(detail.around)
        // The sharp part it replaced is let go at once.
        assertEquals(1, SharpPart.live.get())
        val page = draw(detail)
        try {
            assertColor("where the sharp part was", seeThroughGreen, page.getPixel(90, 90))
            assertColor("further out", seeThroughGreen, page.getPixel(40, 40))
            assertColor("the picture", seeThroughBlue, page.getPixel(190, 190))
        } finally {
            page.recycle()
        }
        detail.clear()
        assertNull(detail.part)
    }

    @Test fun replacingOrClearingAPartLetsItGo() {
        val detail = newDetail()
        detail.show(part(1, PixelRect(30, 30, 60, 60), seeThroughRed), toPage)
        detail.showAround(part(2, PixelRect(10, 10, 90, 90), seeThroughGreen), toPage)
        detail.showAround(part(2, PixelRect(0, 0, 100, 100), seeThroughGreen), toPage)
        assertEquals("the first part around was replaced", 2, SharpPart.live.get())
        detail.clearAround()
        assertNull(detail.around)
        assertEquals(1, SharpPart.live.get())
        detail.clear()
        assertNull(detail.part)
    }

    /** On screen, as a photo page draws it: an even grey photo stays even, with no line along the parts' edges. */
    @Test fun onScreenNoLineShowsAlongThePartsEdges() {
        val grey = Color.rgb(128, 128, 128)
        val shot = onScreen(grey)
        try {
            for (y in 0 until shot.height) for (x in 0 until shot.width) {
                val color = shot.getPixel(x, y)
                assertTrue("a line at ($x, $y): ${Integer.toHexString(color)}", abs(Color.red(color) - 128) <= 3 &&
                    abs(Color.green(color) - 128) <= 3 && abs(Color.blue(color) - 128) <= 3)
            }
        } finally {
            shot.recycle()
        }
    }

    /** On screen: a half see-through photo looks the same in the sharp part, in the part around and beyond them. */
    @Test fun onScreenSeeThroughPixelsLookTheSameEverywhere() {
        val shot = onScreen(Color.argb(128, 255, 255, 255))
        try {
            // On blue: drawn once, about (128, 128, 255); twice, (191, 191, 255).
            val beyond = shot.getPixel(133, 70)
            assertTrue("the picture: ${Integer.toHexString(beyond)}", abs(Color.red(beyond) - 128) <= 4)
            assertColor("the part around", beyond, shot.getPixel(20, 70))
            assertColor("the sharp part", beyond, shot.getPixel(70, 70))
        } finally {
            shot.recycle()
        }
    }

    /**
     * Draws a photo of one [color] as a photo page does, over blue, and captures it: the picture and both parts in that
     * colour, placed so that every edge falls between the screen's pixels. 140 x 140 pixels; the sharp part covers about
     * 39 to 102 across and 38 to 95 down, the part around 2 to 125 and 5 to 128.
     */
    private fun onScreen(color: Int): Bitmap {
        val detail = newDetail()
        // A 100 x 100 photo at 1.37 times its size, moved by a fraction of a pixel, then zoomed by 1.3 like a photo page.
        val toPage = PlaneMap.scaleThenShift(1.37, 1.37, 3.3, 5.7)
        detail.showAround(part(2, PixelRect(10, 10, 80, 80), color), toPage)
        detail.show(part(1, PixelRect(31, 29, 67, 61), color), toPage)
        compose.setContent {
            val side = with(LocalDensity.current) { 140.toDp() }
            Box(Modifier.size(side).background(ComposeColor.Blue)) {
                Box(Modifier.fillMaxSize().testTag("photo").graphicsLayer { scaleX = 1.3f; scaleY = 1.3f }.drawSharpDetail(detail)
                    .background(ComposeColor(color)))
            }
        }
        val shot = compose.onNodeWithTag("photo").captureToImage().asAndroidBitmap()
        compose.runOnIdle { detail.clear() }
        compose.waitForIdle()
        return shot
    }

    /** A part of one colour: every [step]-th pixel of [area] of the photo. */
    private fun part(step: Int, area: PixelRect, color: Int): SharpPart {
        val picture = Bitmap.createBitmap(area.width / step, area.height / step, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return SharpPart(picture, step, area, PlaneMap.scaleThenShift(step.toDouble(), step.toDouble(), area.left.toDouble(), area.top.toDouble()))
    }

    /** Draws [detail] on a 200 x 200 page whose picture is half see-through blue. */
    private fun draw(detail: SharpDetail): Bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).also { page ->
        val canvas = Canvas(page)
        detail.draw(canvas) { canvas.drawColor(seeThroughBlue) }
    }

    /** Colours as read back, give or take the rounding of half see-through ones. */
    private fun assertColor(label: String, expected: Int, actual: Int) {
        val close = abs(Color.alpha(expected) - Color.alpha(actual)) <= 3 && abs(Color.red(expected) - Color.red(actual)) <= 3 &&
            abs(Color.green(expected) - Color.green(actual)) <= 3 && abs(Color.blue(expected) - Color.blue(actual)) <= 3
        assertTrue("$label: ${Integer.toHexString(actual)} instead of ${Integer.toHexString(expected)}", close)
    }
}
