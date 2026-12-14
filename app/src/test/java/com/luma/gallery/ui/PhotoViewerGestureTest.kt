package com.luma.gallery.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoViewerGestureTest {
    @Test fun aShortDragOrAGentleFlickOpensAndClosesDetails() {
        assertEquals(1f, detailsSettleTarget(.3f, 0f, opening = true))
        assertEquals(0f, detailsSettleTarget(.15f, 0f, opening = true))
        assertEquals(1f, detailsSettleTarget(.05f, .8f, opening = true))
        assertEquals(0f, detailsSettleTarget(.7f, 0f, opening = false))
        assertEquals(1f, detailsSettleTarget(.85f, 0f, opening = false))
        assertEquals(0f, detailsSettleTarget(.95f, -.8f, opening = false))
    }

    @Test fun onlyALongPullOrAFastFlingClosesTheViewer() {
        assertTrue(shouldDismissViewer(120f, 0f, 110f))
        assertTrue(shouldDismissViewer(40f, 2_500f, 110f))
        assertFalse(shouldDismissViewer(20f, 2_500f, 110f))
        assertFalse(shouldDismissViewer(80f, 300f, 110f))
    }

    @Test fun aPulledPhotoFollowsTheFingerGetsSmallerAndLetsThePageShow() {
        val page = Size(1_000f, 2_000f)
        val rest = viewerPulled(Offset.Zero, grab = Offset(200f, -300f), page, threshold = 110f)
        assertEquals(1f, rest.scale, 0f)
        assertEquals(0f, rest.x, 0f); assertEquals(0f, rest.y, 0f)
        assertEquals("at rest all black", 1f, rest.dark, 0f)

        // Held in its middle, it moves just as the finger does.
        val pulled = viewerPulled(Offset(40f, 300f), grab = Offset.Zero, page, threshold = 110f)
        assertEquals(40f, pulled.x, 0f)
        assertEquals(300f, pulled.y, 0f)
        assertTrue(pulled.scale < 1f && pulled.scale > ViewerPullSmallest)
        assertTrue(pulled.dark < viewerPulled(Offset(0f, 110f), Offset.Zero, page, 110f).dark)

        // Held elsewhere, the point it is held at stays under the finger while it shrinks.
        for (pull in listOf(Offset(40f, 300f), Offset(-120f, 700f), Offset(0f, 5_000f))) {
            val grab = Offset(200f, -300f)
            val held = viewerPulled(pull, grab, page, threshold = 110f)
            assertEquals(grab.x + pull.x, grab.x * held.scale + held.x, .01f)
            assertEquals(grab.y + pull.y, grab.y * held.scale + held.y, .01f)
        }

        val far = viewerPulled(Offset(0f, 5_000f), Offset.Zero, page, threshold = 110f)
        assertEquals("never smaller than a good half of its size", .55f, far.scale, 1e-6f)
        assertEquals("that small once pulled under half the page's height", .55f, viewerPulled(Offset(0f, 900f), Offset.Zero, page, 110f).scale, 1e-6f)
        assertEquals("nothing of the dark is left", 0f, far.dark, 1e-6f)
        assertEquals(1f, far.alpha, 0f)
    }

    @Test fun aPhotoLetGoGoesBackIntoThePlaceOfItsSmallPicture() {
        val page = Size(1_000f, 2_000f)
        val picture = pictureOnPage(IntSize(4_000, 3_000), page)
        assertEquals(Size(1_000f, 750f), picture)
        val place = ThumbnailPlace(Rect(100f, 400f, 300f, 600f), corner = 24f)
        val from = viewerPulled(Offset(30f, 400f), grab = Offset(-80f, 120f), page, threshold = 110f)
        val leaving = ViewerLeaving(from, picture, place, velocity = Offset(0f, 2_000f))

        // It sets off from where it was let go, all of the picture showing.
        val start = viewerLeft(0f, 0f, leaving, page)
        assertEquals(from.x, start.x, 0f)
        assertEquals(from.y, start.y, 0f)
        assertEquals(from.scale, start.scale, 0f)
        assertEquals(from.dark, start.dark, 0f)
        assertEquals(picture.width * from.scale, start.clip!!.width, .01f)
        assertEquals(picture.height * from.scale, start.clip!!.height, .01f)
        assertEquals(0f, start.corner, 0f)
        assertEquals(1f, start.alpha, 0f)

        // In its place it is its small picture: over that place, covering it as a cropped picture does, cut to its shape.
        val there = viewerLeft(1f, 0f, leaving, page)
        assertEquals("750 high covers a place 200 high", 200f / 750f, there.scale, 1e-5f)
        assertEquals(200f - 500f, there.x, .01f)
        assertEquals(500f - 1_000f, there.y, .01f)
        listOf(place.bounds.left to there.clip!!.left, place.bounds.top to there.clip!!.top, place.bounds.right to there.clip!!.right,
            place.bounds.bottom to there.clip!!.bottom).forEach { (wanted, got) -> assertEquals(wanted, got, .01f) }
        assertEquals(24f, there.corner, 0f)
        assertEquals("the page is clear of the dark", 0f, there.dark, 0f)
        assertEquals("it shows in full until its small picture takes over", 1f, there.alpha, 0f)

        // The spring carries it a little past its place: a little smaller and a little further, in step.
        val past = viewerLeft(1.05f, 0f, leaving, page)
        assertTrue(past.scale < there.scale && past.scale > there.scale * .8f)
        assertTrue(past.clip!!.width < place.bounds.width && past.clip!!.width > place.bounds.width * .8f)
        assertTrue("further along the way it came", past.y < there.y && past.x < there.x)
        assertEquals("the corners are no rounder than its small picture's", 24f, past.corner, 0f)
        assertEquals("and the page no clearer than clear", 0f, past.dark, 0f)

        // On the way and past the place, what shows of it is never more than there is of the picture.
        for (step in 0..12) {
            val now = viewerLeft(step / 10f, 0f, leaving, page)
            val centre = page.center + Offset(now.x, now.y)
            val drawn = Rect(centre - Offset(picture.width, picture.height) * (now.scale / 2f), picture * now.scale)
            val clip = now.clip!!
            assertTrue("step $step shows only picture", clip.left >= drawn.left - .01f && clip.top >= drawn.top - .01f &&
                clip.right <= drawn.right + .01f && clip.bottom <= drawn.bottom + .01f)
        }

        // Its small picture moved meanwhile, with the page scrolled beneath: the photo goes to where it is now, from
        // where it was let go, and is on it wherever that is once it has got there.
        val moved = ThumbnailPlace(place.bounds.translate(0f, -250f), corner = 24f)
        val follows = leaving.to(moved)
        assertEquals(start.x, viewerLeft(0f, 0f, follows, page).x, 0f); assertEquals(start.y, viewerLeft(0f, 0f, follows, page).y, 0f)
        assertEquals(moved.bounds, viewerLeft(1f, 0f, follows, page).clip)
        assertEquals("halfway, it is half the move further", there.y / 2f + start.y / 2f - 125f, viewerLeft(.5f, 0f, follows, page).y, .01f)

        // In a list that starts below a bar, its small picture may be partly under that bar. The photo is cut to the
        // list's area as it arrives: not at all where it is let go, fully in its place and past it.
        val list = Rect(0f, 300f, 1_000f, 2_000f)
        val inList = leaving.to(ThumbnailPlace(place.bounds, corner = 24f, area = list))
        assertEquals(Rect(0f, 0f, 1_000f, 2_000f), viewerLeft(0f, 0f, inList, page).within)
        assertEquals(150f, viewerLeft(.5f, 0f, inList, page).within!!.top, .01f)
        assertEquals(list, viewerLeft(1f, 0f, inList, page).within)
        assertEquals(list, viewerLeft(1.05f, 0f, inList, page).within)
        assertEquals("with no list named, nothing more is cut", null, there.within)
        // The page is thrown upwards right after the photo is let go: a quarter of the small picture is under the bar
        // while the photo has hardly set off. It is cut to the list's area already, and does not lie over the bar.
        val under = Rect(place.bounds.left, list.top - place.bounds.height / 4f, place.bounds.right, list.top + place.bounds.height * 3f / 4f)
        assertEquals(.25f, viewerPlaceHidden(under, list), .001f)
        assertEquals(0f, viewerPlaceHidden(place.bounds, list), .001f)
        assertEquals(list, viewerLeft(.1f, 0f, leaving.to(ThumbnailPlace(under, corner = 24f, area = list)), page).within)
        val halfway = Rect(under.left, under.top + under.height / 8f, under.right, under.bottom + under.height / 8f)
        assertEquals("an eighth under the bar closes it half", 150f, viewerLeft(0f, 0f, leaving.to(ThumbnailPlace(halfway, corner = 24f, area = list)), page).within!!.top, .5f)

        // Come to rest, it stands still and fades over its small picture, and ends unseen: the viewer's window has
        // nothing left in it when it goes, and the two are never seen in different places.
        val fading = viewerLeft(1f, .5f, leaving, page)
        assertEquals(.5f, fading.alpha, 0f)
        assertEquals(there.x, fading.x, 0f); assertEquals(there.y, fading.y, 0f); assertEquals(there.scale, fading.scale, 0f)
        assertEquals(there.clip, fading.clip)
        assertEquals(0f, viewerLeft(1f, 1f, leaving, page).alpha, 0f)
    }

    @Test fun thePhotoSetsOffTowardsItsPlaceAtTheFingersSpeedAndComesToRestWithinAPixel() {
        val page = Size(1_000f, 2_000f)
        val picture = pictureOnPage(IntSize(4_000, 3_000), page)
        // Let go 300 below the middle of the page, with its small picture 400 straight below that.
        val from = viewerPulled(Offset(0f, 300f), Offset.Zero, page, threshold = 110f)
        val place = ThumbnailPlace(Rect(400f, 1_600f, 600f, 1_800f), corner = 0f)
        fun leaving(velocity: Offset) = ViewerLeaving(from, picture, place, velocity)

        assertEquals("400 pixels to go at 800 a second: two ways a second", 2f, viewerSetOffSpeed(leaving(Offset(0f, 800f)), page), .001f)
        assertEquals("moving across the way adds nothing", 0f, viewerSetOffSpeed(leaving(Offset(900f, 0f)), page), .001f)
        assertEquals("moving away from its place it does not back off first", 0f, viewerSetOffSpeed(leaving(Offset(0f, -2_000f)), page), 0f)
        assertEquals("a hard fling counts up to a limit", 3f, viewerSetOffSpeed(leaving(Offset(0f, 9_000f)), page), 0f)
        assertEquals(0f, viewerSetOffSpeed(ViewerLeaving(from, picture, place = null, velocity = Offset(0f, 800f)), page), 0f)

        // The spring goes a little past the place and counts as at rest within a pixel of it.
        val spring = viewerSpring(leaving(Offset.Zero), page)
        assertTrue("it goes past its place and comes back", spring.dampingRatio < 1f && spring.dampingRatio > .6f)
        assertTrue("at rest within a pixel", spring.visibilityThreshold!! * 400f < 1f)
    }

    @Test fun withNoSmallPictureInViewAPhotoLetGoGoesOnDownAndFades() {
        val page = Size(1_000f, 2_000f)
        val from = viewerPulled(Offset(30f, 400f), Offset.Zero, page, threshold = 110f)
        val slow = ViewerLeaving(from, page, place = null, velocity = Offset(0f, 100f))
        val end = viewerLeft(1f, 0f, slow, page)
        assertEquals("it stays where the finger left it sideways", 30f, end.x, 0f)
        assertEquals("slowly let go, it still goes on a good way", 400f + 320f, end.y, .01f)
        assertTrue(end.scale < from.scale)
        assertEquals(0f, end.alpha, 0f)
        assertEquals(0f, end.dark, 0f)
        assertEquals("nothing is cut from it", null, end.clip)
        val fast = viewerLeft(1f, 0f, ViewerLeaving(from, page, place = null, velocity = Offset(0f, 5_000f)), page)
        assertTrue("a fast swipe carries it further", fast.y > end.y)
        val upward = viewerLeft(1f, 0f, ViewerLeaving(from, page, place = null, velocity = Offset(0f, -900f)), page)
        assertEquals("let go while moving up, it still goes down", end.y, upward.y, .01f)
        val half = viewerLeft(.5f, 0f, slow, page)
        assertTrue("it is well on its way by half time", half.alpha < .2f && half.y > 400f + 250f)
    }

    @Test fun aPictureIsFittedIntoThePageUntilItsSizeIsKnown() {
        val page = Size(1_000f, 2_000f)
        assertEquals(page, pictureOnPage(null, page))
        assertEquals(page, pictureOnPage(IntSize(0, 0), page))
        assertEquals("a tall picture fills the height", Size(500f, 2_000f), pictureOnPage(IntSize(100, 400), page))
    }

    @Test fun playbackTimeUsesHoursOnlyWhenNeeded() {
        assertEquals("0:00", formatPlaybackTime(0))
        assertEquals("1:05", formatPlaybackTime(65_000))
        assertEquals("1:01:01", formatPlaybackTime(3_661_000))
    }

    /** A video is shown only in a view of its own shape, so its pictures are never seen stretched. */
    @Test fun aVideoIsShownOnlyInAViewOfItsOwnShape() {
        assertEquals(1f, videoShape(192, 192, 1f), 0f)
        assertEquals(16f / 9f, videoShape(1_920, 1_080, 1f), .0001f)
        assertEquals("pixels that are not square count", 16f / 9f, videoShape(1_440, 1_080, 4f / 3f), .0001f)
        assertEquals("unknown while the player has not said", 0f, videoShape(0, 0, 1f), 0f)

        assertFalse("as large as the page, a square video would be stretched", videoFits(1_080, 2_400, 1f))
        assertTrue(videoFits(1_080, 1_080, 1f))
        assertTrue("a pixel lost in rounding does not matter", videoFits(1_080, 607, 16f / 9f))
        assertTrue("nor the little by which a page differs from a video of nearly its shape", videoFits(1_080, 2_400, .455f))
        assertFalse("not while the shape is unknown", videoFits(1_080, 2_400, 0f))
        assertFalse("not before the view has a size", videoFits(0, 0, 1f))
    }
}
