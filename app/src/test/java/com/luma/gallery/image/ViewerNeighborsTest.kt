package com.luma.gallery.image

import androidx.compose.ui.unit.IntSize
import com.luma.gallery.data.Photo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ViewerNeighborsTest {
    private val page = IntSize(1080, 2400)
    private val photos = (0L until 6L).map {
        Photo(it, "content://media/external/images/media/$it", "$it.jpg", "Test", "Test/", 1_700_000_000_000 - it, width = 4000, height = 3000)
    }
    /** What one of [photos] takes on [page]. */
    private val each = viewerPictureBytes(photos[0], page)

    private fun neighbors(list: List<Photo>, index: Int, perSide: Int, budget: Long = Long.MAX_VALUE) =
        viewerNeighbors(list, index, perSide, page, budget).map { it.id }

    @Test fun nearestFirstAndTheNextBeforeThePrevious() =
        assertEquals(listOf(3L, 1L, 4L, 0L), neighbors(photos, 2, perSide = 2))

    @Test fun oneOnEachSide() = assertEquals(listOf(3L, 1L), neighbors(photos, 2, perSide = 1))

    @Test fun atTheEndsOnlyWhatThereIs() {
        assertEquals(listOf(1L, 2L), neighbors(photos, 0, perSide = 2))
        assertEquals(listOf(4L, 3L), neighbors(photos, 5, perSide = 2))
    }

    @Test fun videosAndGifsHaveNothingToKeep() {
        val mixed = photos.map {
            when (it.id) {
                3L -> it.copy(mimeType = "video/mp4")
                4L -> it.copy(mimeType = "image/gif")
                else -> it
            }
        }
        assertEquals(listOf(1L, 0L), neighbors(mixed, 2, perSide = 2))
    }

    @Test fun aSinglePhotoHasNone() = assertEquals(emptyList<Long>(), neighbors(photos.take(1), 0, perSide = 2))

    @Test fun onlyAsManyAsFitInTheBudget() {
        assertEquals(listOf(3L, 1L, 4L, 0L), neighbors(photos, 2, perSide = 2, budget = each * 4))
        assertEquals(listOf(3L, 1L, 4L), neighbors(photos, 2, perSide = 2, budget = each * 4 - 1))
        assertEquals(listOf(3L), neighbors(photos, 2, perSide = 2, budget = each))
        assertEquals(emptyList<Long>(), neighbors(photos, 2, perSide = 2, budget = each - 1))
        assertEquals(emptyList<Long>(), neighbors(photos, 2, perSide = 2, budget = 0))
    }

    @Test fun aLargeNeighborEndsThePreparingRatherThanBeingPassedOver() {
        // The previous photo fills the page and doesn't fit after the next one; photo 4 would, but is not reached.
        val withScreenshot = photos.map { if (it.id == 1L) it.copy(width = 1080, height = 2400) else it }
        assertEquals(listOf(3L), neighbors(withScreenshot, 2, perSide = 2, budget = each * 2))
    }

    @Test fun aPhotoCountsAtTheLargerFitWhicheverWayItIsTurned() {
        // 4000×3000 on a 1080×2400 page: 1080×810 as it is, 1080×1440 turned.
        assertEquals(1080L * 1440 * 4, viewerPictureBytes(photos[0], page))
        assertEquals(1080L * 1440 * 4, viewerPictureBytes(photos[0].copy(width = 3000, height = 4000), page))
    }

    @Test fun aScreenshotFillsThePage() =
        assertEquals(1080L * 2400 * 4, viewerPictureBytes(photos[0].copy(width = 1080, height = 2400), page))

    @Test fun aTallPanoramaIsFittedByItsHeight() =
        // 1000×5000: 480×2400 upright; turned, 1080×216.
        assertEquals(480L * 2400 * 4, viewerPictureBytes(photos[0].copy(width = 1000, height = 5000), page))

    @Test fun aSmallPhotoIsNotEnlarged() =
        assertEquals(640L * 480 * 4, viewerPictureBytes(photos[0].copy(width = 640, height = 480), page))

    @Test fun partPixelsAreRoundedUp() =
        // 1001×3000 fitted by its height: 801 × 2400 after rounding 800.8 up; turned, 1080×361 after rounding 360.36 up.
        assertEquals(801L * 2400 * 4, viewerPictureBytes(photos[0].copy(width = 1001, height = 3000), page))

    @Test fun anUnknownSizeCountsAsAWholePage() =
        assertEquals(1080L * 2400 * 4, viewerPictureBytes(photos[0].copy(width = 0, height = 0), page))

    @Test fun theKeyChangesWithTheFile() {
        val photo = photos[0]
        assertEquals(viewerMemoryCacheKey(photo), viewerMemoryCacheKey(photo.copy(rating = 4)))
        assertNotEquals(viewerMemoryCacheKey(photo), viewerMemoryCacheKey(photo.copy(dateModified = 1)))
        assertNotEquals(viewerMemoryCacheKey(photo), viewerMemoryCacheKey(photo.copy(size = 2048)))
    }
}
