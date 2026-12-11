package com.luma.gallery.image

import com.luma.gallery.image.MediaStoreThumbnailFetcher.Companion.thumbnailMayHaveMore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sizes measured on the test emulator for a 330 px tile; the bound is what the fetcher asks Android for. */
class ThumbnailSamplingTest {
    @Test fun aThumbnailScaledDownToTheBoundCanGrow() {
        // A 4032 x 3024 photo, asked for 440: Android hands back 576 x 432, cut down from a larger one.
        assertTrue(thumbnailMayHaveMore(576, 432, 440))
        assertTrue(thumbnailMayHaveMore(800, 600, 440))
        assertTrue("Exactly the bound may still have been scaled down", thumbnailMayHaveMore(440, 330, 440))
    }

    @Test fun aThumbnailSmallerThanTheBoundIsAllThereIs() {
        // Originals smaller than the tile.
        assertFalse(thumbnailMayHaveMore(320, 240, 440))
        assertFalse(thumbnailMayHaveMore(200, 600, 990))
        // A 4000 x 1200 panorama: Android keeps no larger thumbnail than this.
        assertFalse(thumbnailMayHaveMore(571, 171, 1100))
    }
}
