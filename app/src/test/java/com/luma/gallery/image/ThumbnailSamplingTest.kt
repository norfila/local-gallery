package com.luma.gallery.image

import com.luma.gallery.image.MediaStoreThumbnailFetcher.Companion.thumbnailMayHaveMore
import com.luma.gallery.image.MediaStoreThumbnailFetcher.Companion.thumbnailSizeToKeep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun aThumbnailIsKeptNoLargerThanItsTileNeeds() {
        // Cropped into a 330 px square tile: the short side is all the tile shows.
        assertEquals(440 to 330, thumbnailSizeToKeep(666, 500, 330, 330, fill = true))
        assertEquals(330 to 440, thumbnailSizeToKeep(500, 666, 330, 330, fill = true))
        assertEquals(330 to 330, thumbnailSizeToKeep(600, 600, 330, 330, fill = true))
        // A panorama stays wide, as high as the tile.
        assertEquals(990 to 330, thumbnailSizeToKeep(1200, 400, 330, 330, fill = true))
        // Shown whole inside a place, the long side counts.
        assertEquals(330 to 248, thumbnailSizeToKeep(666, 500, 330, 330, fill = false))
    }

    @Test fun aThumbnailCloseToItsTileOrSmallerIsKeptAsItIs() {
        assertNull(thumbnailSizeToKeep(440, 330, 330, 330, fill = true))
        assertNull("not for a few pixels", thumbnailSizeToKeep(480, 370, 330, 330, fill = true))
        assertNull("smaller than its tile", thumbnailSizeToKeep(320, 240, 330, 330, fill = true))
        assertNull(thumbnailSizeToKeep(600, 200, 330, 330, fill = true))
        assertNull(thumbnailSizeToKeep(0, 0, 330, 330, fill = true))
    }

    @Test fun aKeptThumbnailIsNeverAPixelShortOfItsTile() {
        for (width in 331..1400 step 7) for (height in 331..1400 step 13) for (tile in listOf(270, 330, 357)) {
            val (keptWidth, keptHeight) = thumbnailSizeToKeep(width, height, tile, tile, fill = true) ?: continue
            assertTrue("$width x $height for $tile: $keptWidth x $keptHeight", keptWidth >= tile && keptHeight >= tile)
            assertTrue(keptWidth == tile || keptHeight == tile || keptWidth == tile + 1 || keptHeight == tile + 1)
        }
    }

    @Test fun aCoverIsReadFromThePhotoOnlyWhenThePreviewWouldBeStretched() {
        // Android's 571 x 428 preview of a 4:3 photo, cropped to a square cover.
        assertTrue("a cover 650 pixels wide on a sharp phone", MediaStoreThumbnailFetcher.previewTooSmall(571, 428, 650, 650))
        assertFalse("a cover the preview covers", MediaStoreThumbnailFetcher.previewTooSmall(571, 428, 420, 420))
        assertFalse("not for a few pixels", MediaStoreThumbnailFetcher.previewTooSmall(571, 428, 460, 460))
        assertFalse(MediaStoreThumbnailFetcher.previewTooSmall(0, 0, 650, 650))
    }

    @Test fun nearbyCoverSizesShareOneKeptCopy() {
        assertEquals(512, MediaStoreThumbnailFetcher.coverSide(487, 487))
        assertEquals(512, MediaStoreThumbnailFetcher.coverSide(488, 500))
        assertEquals(768, MediaStoreThumbnailFetcher.coverSide(650, 650))
        assertEquals(128, MediaStoreThumbnailFetcher.coverSide(0, 0))
    }
}
