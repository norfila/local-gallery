package com.luma.gallery.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a tap on a page that still runs out opens the photo under the finger, and when it only stops the page. */
class PageCoastingTest {
    @Test fun aTapOpensAPhotoOnlyCloseToThePagesRest() {
        val page = PageCoasting()
        assertFalse("a page that stands still is left to its small pictures", page.nearlyAtRest(170f))

        // Thrown hard, upwards: 4,000 pixels to go.
        page.thrown(-4_000f)
        assertTrue(page.coasting)
        assertFalse("fast: a tap only stops it", page.nearlyAtRest(170f))
        page.moved(-3_000f)
        assertEquals(1_000f, page.left, 0f)
        assertFalse(page.nearlyAtRest(170f))
        page.moved(-830f)
        assertTrue("the last stretch: a tap opens the photo under the finger", page.nearlyAtRest(170f))
        page.moved(-400f)
        assertEquals("never less than nothing left", 0f, page.left, 0f)
        assertTrue(page.nearlyAtRest(170f))

        page.rests()
        assertFalse(page.coasting)
        assertFalse(page.nearlyAtRest(170f))

        // Moved just a little and let go: it has hardly anywhere to go, so a tap opens a photo at once.
        page.thrown(60f)
        assertTrue(page.nearlyAtRest(170f))
    }
}
