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
        val rest = viewerPulled(Offset.Zero, height = 2_000f, threshold = 110f)
        assertEquals(1f, rest.scale, 0f)
        assertEquals("at rest all black", 1f, rest.dark, 0f)
        val pulled = viewerPulled(Offset(40f, 300f), height = 2_000f, threshold = 110f)
        assertEquals(40f, pulled.x, 0f)
        assertEquals(300f, pulled.y, 0f)
        assertTrue(pulled.scale < 1f && pulled.scale > .8f)
        assertTrue(pulled.dark < viewerPulled(Offset(0f, 110f), 2_000f, 110f).dark)
        val far = viewerPulled(Offset(0f, 5_000f), height = 2_000f, threshold = 110f)
        assertEquals("never smaller than four fifths", .8f, far.scale, 1e-6f)
        assertEquals("never clearer than a good half", .45f, far.dark, 1e-6f)
        assertEquals(1f, far.alpha, 0f)
    }

    @Test fun aPhotoLetGoGoesBackIntoThePlaceOfItsSmallPicture() {
        val page = Size(1_000f, 2_000f)
        val picture = pictureOnPage(IntSize(4_000, 3_000), page)
        assertEquals(Size(1_000f, 750f), picture)
        val place = ThumbnailPlace(Rect(100f, 400f, 300f, 600f), corner = 24f)
        val from = viewerPulled(Offset(30f, 400f), page.height, threshold = 110f)
        val leaving = ViewerLeaving(from, picture, place, velocityY = 2_000f)

        // It sets off from where it was let go, all of the picture showing.
        val start = viewerLeft(0f, leaving, page)
        assertEquals(from.x, start.x, 0f)
        assertEquals(from.y, start.y, 0f)
        assertEquals(from.scale, start.scale, 0f)
        assertEquals(from.dark, start.dark, 0f)
        assertEquals(picture.width * from.scale, start.clip!!.width, .01f)
        assertEquals(picture.height * from.scale, start.clip!!.height, .01f)
        assertEquals(0f, start.corner, 0f)

        // It ends as its small picture: over that place, covering it as a cropped picture does, cut to its shape.
        val end = viewerLeft(1f, leaving, page)
        assertEquals("750 high covers a place 200 high", 200f / 750f, end.scale, 1e-5f)
        assertEquals(200f - 500f, end.x, .01f)
        assertEquals(500f - 1_000f, end.y, .01f)
        listOf(place.bounds.left to end.clip!!.left, place.bounds.top to end.clip!!.top, place.bounds.right to end.clip!!.right,
            place.bounds.bottom to end.clip!!.bottom).forEach { (wanted, got) -> assertEquals(wanted, got, .01f) }
        assertEquals(24f, end.corner, 0f)
        assertEquals("the page is clear of the dark", 0f, end.dark, 0f)

        // It has arrived when its small picture takes over, and shows in full until then. From there on it stands
        // still and fades over that small picture, and ends unseen: the viewer's window has nothing left in it when
        // it goes, and the two are never seen in different places.
        val handingBack = viewerLeft(ViewerHandBack, leaving, page)
        assertEquals(1f, handingBack.alpha, 0f)
        assertEquals(1f, viewerLeft(ViewerHandBack * .99f, leaving, page).alpha, 0f)
        for (later in listOf(ViewerHandBack, (1f + ViewerHandBack) / 2f, 1f)) {
            val standing = viewerLeft(later, leaving, page)
            assertEquals(end.x, standing.x, 0f); assertEquals(end.y, standing.y, 0f); assertEquals(end.scale, standing.scale, 0f)
            assertEquals(end.clip, standing.clip); assertEquals(end.corner, standing.corner, 0f)
        }
        assertEquals(.5f, viewerLeft((1f + ViewerHandBack) / 2f, leaving, page).alpha, .001f)
        assertEquals(0f, end.alpha, 0f)
        assertEquals("the move itself takes as long as before", 280, ViewerArriveMillis)

        // On the way, what shows of it is never more than there is of the picture, and it slows as it arrives.
        var last = start
        var lastStep = Float.MAX_VALUE
        for (tenth in 1..10) {
            val now = viewerLeft(tenth / 10f, leaving, page)
            val centre = page.center + Offset(now.x, now.y)
            val drawn = Rect(centre - Offset(picture.width, picture.height) * (now.scale / 2f), picture * now.scale)
            val clip = now.clip!!
            assertTrue("step $tenth shows only picture", clip.left >= drawn.left - .01f && clip.top >= drawn.top - .01f &&
                clip.right <= drawn.right + .01f && clip.bottom <= drawn.bottom + .01f)
            val step = (Offset(now.x, now.y) - Offset(last.x, last.y)).getDistance()
            assertTrue("step $tenth is no longer than the one before", step <= lastStep + .001f)
            lastStep = step
            last = now
        }
    }

    @Test fun withNoSmallPictureInViewAPhotoLetGoGoesOnDownAndFades() {
        val page = Size(1_000f, 2_000f)
        val from = viewerPulled(Offset(30f, 400f), page.height, threshold = 110f)
        val slow = ViewerLeaving(from, page, place = null, velocityY = 100f)
        val end = viewerLeft(1f, slow, page)
        assertEquals("it stays where the finger left it sideways", 30f, end.x, 0f)
        assertEquals("slowly let go, it still goes on a good way", 400f + 320f, end.y, .01f)
        assertTrue(end.scale < from.scale)
        assertEquals(0f, end.alpha, 0f)
        assertEquals(0f, end.dark, 0f)
        assertEquals("nothing is cut from it", null, end.clip)
        val fast = viewerLeft(1f, ViewerLeaving(from, page, place = null, velocityY = 5_000f), page)
        assertTrue("a fast swipe carries it further", fast.y > end.y)
        val upward = viewerLeft(1f, ViewerLeaving(from, page, place = null, velocityY = -900f), page)
        assertEquals("let go while moving up, it still goes down", end.y, upward.y, .01f)
        val half = viewerLeft(.5f, slow, page)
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
}
