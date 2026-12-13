package com.luma.gallery.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharpZoomMathTest {
    // The test phone's page, and a 12 MP and a 108 MP photo fitted into it as Coil reads them.
    private val pageWidth = 1080
    private val pageHeight = 2424
    private val budget = sharpPartBudget(pageWidth, pageHeight, lowMemory = false)

    private fun plan(photoWidth: Int, photoHeight: Int, scale: Float, offsetX: Float = 0f, offsetY: Float = 0f,
                     pictureWidth: Int = 1080, pictureHeight: Int = 810) =
        planSharpPart(pageWidth, pageHeight, pictureWidth, pictureHeight, photoWidth, photoHeight, scale, offsetX, offsetY, budget)

    @Test fun thePictureIsPlacedWithCoilsRounding() {
        assertEquals(PictureBounds(0, 807, 1080, 810), fittedPicture(1080, 2424, 1080, 810))
        // A screen-tall picture: scaled by 1.01, 1077.67 rounds to 1078, leaving one pixel on each side.
        assertEquals(PictureBounds(1, 0, 1078, 2424), fittedPicture(1080, 2424, 1067, 2400))
        // An odd gap of three pixels: Compose rounds the half up.
        assertEquals(2, fittedPicture(1080, 1000, 1077, 1000).left)
    }

    @Test fun everyCameraOrientationTurnsLikeItsExifMeaning() {
        val width = 400
        val height = 300
        // EXIF orientation 1 to 8 as Android's ExifInterface reads them: degrees clockwise, and mirrored or not.
        val turns = listOf(PhotoTurn(0, false), PhotoTurn(0, true), PhotoTurn(180, false), PhotoTurn(180, true),
            PhotoTurn(270, true), PhotoTurn(90, false), PhotoTurn(90, true), PhotoTurn(270, false))
        // Where the stored top-left and top-right corners are shown, for each.
        val topLeft = listOf(0.0 to 0.0, 400.0 to 0.0, 400.0 to 300.0, 0.0 to 300.0, 0.0 to 0.0, 300.0 to 0.0, 300.0 to 400.0, 0.0 to 400.0)
        val topRight = listOf(400.0 to 0.0, 0.0 to 0.0, 0.0 to 300.0, 400.0 to 300.0, 0.0 to 400.0, 300.0 to 400.0, 300.0 to 0.0, 0.0 to 0.0)
        turns.forEachIndexed { index, turn ->
            val map = turn.toShown(width, height)
            val orientation = index + 1
            assertEquals("orientation $orientation, top-left x", topLeft[index].first, map.x(0.0, 0.0), 1e-9)
            assertEquals("orientation $orientation, top-left y", topLeft[index].second, map.y(0.0, 0.0), 1e-9)
            assertEquals("orientation $orientation, top-right x", topRight[index].first, map.x(400.0, 0.0), 1e-9)
            assertEquals("orientation $orientation, top-right y", topRight[index].second, map.y(400.0, 0.0), 1e-9)
            // The whole photo lands on the shown photo, nothing outside it.
            val shownWidth = if (turn.swapsSides) height else width
            val shownHeight = if (turn.swapsSides) width else height
            val shown = map.mapRect(0.0, 0.0, 400.0, 300.0)
            listOf(0.0, 0.0, shownWidth.toDouble(), shownHeight.toDouble()).forEachIndexed { side, expected ->
                assertEquals("orientation $orientation, side $side", expected, shown[side], 1e-9)
            }
            // And back again.
            val back = map.inverse().after(map)
            assertEquals(1.0, back.a, 1e-9); assertEquals(0.0, back.b, 1e-9); assertEquals(0.0, back.c, 1e-9)
            assertEquals(1.0, back.d, 1e-9); assertEquals(0.0, back.tx, 1e-9); assertEquals(0.0, back.ty, 1e-9)
        }
    }

    @Test fun nothingIsReadWhileThePictureOnScreenIsSharpEnough() {
        assertNull(plan(4000, 3000, scale = 1f))
        assertNull(plan(4000, 3000, scale = 1.08f))
        assertNotNull(plan(4000, 3000, scale = 1.2f))
        // A photo no larger than the picture on screen has no more detail to give.
        assertNull(plan(800, 600, scale = 3f, pictureWidth = 800, pictureHeight = 600))
    }

    @Test fun aDoubleTapOnA12MpPhotoReadsTheMiddleAtFullDetailWithSomeMargin() {
        val plan = plan(4000, 3000, scale = 2.5f)!!
        assertEquals(1, plan.sampleSize)
        // The middle 40 % of the photo's width at 2.5x, and its whole height, which fits on the page.
        assertTrue("${plan.visible}", plan.visible.left in 1199..1200 && plan.visible.right in 2800..2801)
        assertEquals(0, plan.visible.top)
        assertEquals(3000, plan.visible.bottom)
        assertTrue(plan.read.contains(plan.visible))
        assertTrue("no margin was added", plan.read.left < 1200 && plan.read.right > 2800)
        assertTrue("${plan.read} is over the budget", plan.read.width.toLong() * plan.read.height <= budget)
    }

    @Test fun moreDetailThanFitsTakesTheNextStepDown() {
        // 108 MP at about 3.2x: every second pixel would be 1890 x 4242 pixels, too many, so every fourth.
        val plan = plan(12000, 9000, scale = 3.175f)!!
        assertEquals(4, plan.sampleSize)
        val perScreenPixel = 12000 / (1080 * 3.175)
        assertTrue("less crisp than promised", perScreenPixel / plan.sampleSize >= .79)
        val readWidth = plan.read.width / plan.sampleSize
        val readHeight = plan.read.height / plan.sampleSize
        assertTrue(readWidth.toLong() * readHeight <= budget && readHeight <= MAX_PART_SIDE)
    }

    @Test fun theReadStopsAtThePhotosEdges() {
        // Zoomed into the photo's top-left corner: its left edge at the page's left, its top at the page's top.
        val scale = 5f
        val pictureTop = 807
        val plan = plan(12000, 9000, scale, offsetX = pageWidth / 2f * (scale - 1),
            offsetY = (pageHeight / 2f - pictureTop) * scale - pageHeight / 2f)!!
        assertEquals(0, plan.visible.left)
        assertEquals(0, plan.visible.top)
        assertEquals(0, plan.read.left)
        assertEquals(0, plan.read.top)
        assertTrue(plan.read.right <= 12000 && plan.read.bottom <= 9000)
    }

    @Test fun aViewMovedOffThePhotoReadsNothing() {
        // A landscape photo can be moved off the page vertically: nothing of it is in view.
        assertNull(plan(4000, 3000, scale = 3f, offsetY = 3000f))
    }

    @Test fun aPhotoMayBeZoomedToTwiceItsRealSize() {
        assertEquals(7.407f, sharpZoomLimit(1080, 2424, 1080, 810, 4000, 3000), .01f)
        assertEquals(22.22f, sharpZoomLimit(1080, 2424, 1080, 810, 12000, 9000), .01f)
        assertEquals(5.556f, sharpZoomLimit(1080, 2424, 1080, 1440, 3000, 4000), .01f)
        // Small photos keep the old limit.
        assertEquals(PLAIN_ZOOM_LIMIT, sharpZoomLimit(1080, 2424, 800, 600, 800, 600))
    }

    @Test fun aPartIsReadOnlyWhenTheFileMatchesThePictureOnScreen() {
        assertTrue(sameProportions(4000, 3000, 1080, 810))
        assertTrue("Coil's rounding", sameProportions(4000, 3000, 1080, 811))
        assertTrue(sameProportions(4000, 3000, 4000, 3000))
        assertFalse("turned the other way", sameProportions(4000, 3000, 810, 1080))
        assertFalse("a 3:2 file shown as 4:3", sameProportions(6000, 4000, 1080, 810))
    }

    @Test fun afterADoubleTapOnA12MpPhotoTheWholePhotoIsReadAroundAtHalfDetail() {
        val sharp = plan(4000, 3000, scale = 2.5f)!!
        val around = planAroundPart(sharp, 1080, 4000, 3000, budget)!!
        assertEquals(2, around.sampleSize)
        // A screen more on each side is past the photo's edges: all of it, 2000 x 1500 pixels.
        assertEquals(PixelRect(0, 0, 4000, 3000), around.read)
        assertEquals(sharp.visible, around.visible)
        // It serves until the view has moved half a screen: the middle 40 % of the width and another 20 % on each side.
        assertTrue("${around.needed}", around.needed.left in 399..400 && around.needed.right in 3600..3601)
        assertEquals(0, around.needed.top)
        assertEquals(3000, around.needed.bottom)
    }

    @Test fun deepInAPhotoTheReadAroundReachesAScreenOnEverySide() {
        // A 108 MP photo at twice its real size, in the middle: every pixel of the file for the view, every second around it.
        val sharp = plan(12000, 9000, scale = sharpZoomLimit(1080, 2424, 1080, 810, 12000, 9000))!!
        assertEquals(1, sharp.sampleSize)
        val around = planAroundPart(sharp, 1080, 12000, 9000, budget)!!
        assertEquals(2, around.sampleSize)
        val view = sharp.visible
        val read = around.read
        assertTrue("$read does not reach a screen past $view",
            read.left <= view.left - view.width && read.right >= view.right + view.width &&
                read.top <= view.top - view.height && read.bottom >= view.bottom + view.height)
        val needed = around.needed
        assertEquals(view.left - view.width / 2.0, needed.left.toDouble(), 1.0)
        assertEquals(view.bottom + view.height / 2.0, needed.bottom.toDouble(), 1.0)
        assertTrue(read.contains(needed) && needed.contains(view))
    }

    @Test fun theReadAroundIsCutToTheBudget() {
        // A 50 MP photo at 5x: its view alone nearly fills the budget at full detail, so the sharp part has almost no
        // margin, and around it, at half the detail, the whole height fits but not a whole screen to each side.
        val sharp = plan(8160, 6120, scale = 5f)!!
        assertEquals(1, sharp.sampleSize)
        val view = sharp.visible
        assertTrue("more than a sliver of margin: ${sharp.read} for $view", view.left - sharp.read.left < view.width / 20)
        val around = planAroundPart(sharp, 1080, 8160, 6120, budget)!!
        assertEquals(2, around.sampleSize)
        val read = around.read
        assertEquals(0, read.top)
        assertEquals(6120, read.bottom)
        val reach = (view.left - read.left) / view.width.toDouble()
        assertTrue("reaches $reach of a screen sideways", reach in .75..1.0)
        assertTrue("over the budget", (read.width / 2 + 2L) * (read.height / 2 + 2L) <= budget)
        assertEquals(reach / 2, (view.left - around.needed.left) / view.width.toDouble(), .01)
    }

    @Test fun nothingIsReadAroundWhenHalfTheDetailIsNoMoreThanThePicture() {
        // A 12 MP photo at 1.5x: the view takes every second pixel, around it every fourth would be 1000 across, less
        // than the picture's 1080.
        val sharp = plan(4000, 3000, scale = 1.5f)!!
        assertEquals(2, sharp.sampleSize)
        assertNull(planAroundPart(sharp, 1080, 4000, 3000, budget))
        // A 3 MP photo at the double tap: full detail in view, but every second pixel is no more than the picture.
        assertNull(planAroundPart(plan(2000, 1500, scale = 2.5f)!!, 1080, 2000, 1500, budget))
    }

    @Test fun theBudgetFollowsThePage() {
        assertEquals(6_544_800L, sharpPartBudget(1080, 2424, lowMemory = false))
        assertEquals(3_272_400L, sharpPartBudget(1080, 2424, lowMemory = true))
        assertEquals(8_000_000L, sharpPartBudget(1440, 3200, lowMemory = false))
    }
}
