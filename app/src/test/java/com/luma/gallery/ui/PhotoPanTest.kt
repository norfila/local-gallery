package com.luma.gallery.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

/** How far a drag may move a zoomed photo in the viewer: never past its edges, and in the middle where it is smaller. */
class PhotoPanTest {
    private val page = IntSize(1080, 2424)

    /** A 4:3 photo's picture: as wide as the page and 810 tall, from 807 to 1617. */
    private val wide = IntSize(1080, 810)

    @Test fun notZoomedThePhotoStaysPut() {
        assertEquals(Offset.Zero, boundedPan(Offset(300f, -200f), 1f, page, wide))
    }

    @Test fun aWidePhotoStaysInTheMiddleUntilItIsTallerThanTheScreen() {
        // 2.5x: 2700 wide and 2025 tall. Sideways up to its edges, 810 either way; up and down not at all.
        assertPan(810f, 0f, boundedPan(Offset(5000f, 5000f), 2.5f, page, wide))
        assertPan(-810f, 0f, boundedPan(Offset(-5000f, -5000f), 2.5f, page, wide))
        assertPan(120f, 0f, boundedPan(Offset(120f, 300f), 2.5f, page, wide))
        // 5x: 4050 tall, so 813 up or down before an edge would show.
        assertPan(0f, 813f, boundedPan(Offset(0f, 5000f), 5f, page, wide))
        assertPan(0f, -813f, boundedPan(Offset(0f, -5000f), 5f, page, wide))
    }

    @Test fun aTallPhotoStaysInTheMiddleUntilItIsWiderThanTheScreen() {
        // 1:4: 606 wide, from 237, and as tall as the page.
        val tall = IntSize(1000, 4000)
        assertPan(0f, 606f, boundedPan(Offset(5000f, 5000f), 1.5f, page, tall)) // 909 wide: in the middle
        assertPan(66f, -1212f, boundedPan(Offset(5000f, -5000f), 2f, page, tall)) // 1212 wide: 66 either way
    }

    @Test fun anUnevenPictureIsCentredExactly() {
        // 809 tall: placed from 808, since Coil rounds 807.5 up, so its middle is half a pixel low until moved.
        val pan = boundedPan(Offset.Zero, 2.5f, page, IntSize(1080, 809))
        val top = 1212f + (808f - 1212f) * 2.5f + pan.y
        val bottom = 1212f + (1617f - 1212f) * 2.5f + pan.y
        assertEquals(1212f, (top + bottom) / 2f, .001f)
    }

    @Test fun withoutAPictureThePageEdgesCount() {
        // Until the picture is known, the limits are the earlier ones: half of the zoomed page's overhang.
        assertPan(810f, 1818f, boundedPan(Offset(5000f, 5000f), 2.5f, page, null))
    }

    private fun assertPan(x: Float, y: Float, pan: Offset) {
        assertEquals("sideways", x, pan.x, .01f)
        assertEquals("up and down", y, pan.y, .01f)
    }
}
