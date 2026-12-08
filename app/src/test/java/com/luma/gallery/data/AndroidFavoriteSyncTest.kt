package com.luma.gallery.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidFavoriteSyncTest {
    private fun photo(id: Long, heart: Boolean = false, androidMark: Boolean = false, inMediaList: Boolean = true) = Photo(
        id = id, uri = if (inMediaList) "content://media/external/images/media/$id" else "file:///storage/emulated/0/.hidden/$id.jpg",
        name = "$id.jpg", folder = "Camera", folderKey = "external:DCIM/Camera/", dateTaken = id,
        favorite = heart, androidFavorite = androidMark,
    )

    private fun plan(photos: List<Photo>, markedByGallery: Set<String> = emptySet()) =
        androidFavoriteSync(photos, markedByGallery) { photo -> photo.uri.takeIf { it.startsWith("content://") } }

    private fun uri(id: Long) = "content://media/external/images/media/$id"

    @Test fun newHeartsGetTheMarkAndHeartsAlreadyMarkedNeedNothing() {
        val sync = plan(listOf(photo(1, heart = true), photo(2, heart = true, androidMark = true), photo(3)))
        assertEquals(listOf(uri(1)), sync.add)
        assertEquals(emptyList<String>(), sync.remove)
        assertEquals(2, sync.favorites)
        assertEquals(1, sync.changes)
    }

    @Test fun aRemovedHeartLosesTheMarkGalleryAdded() {
        // The last heart is gone: the sync still has the removal to do.
        val sync = plan(listOf(photo(1, androidMark = true), photo(2)), markedByGallery = setOf(uri(1)))
        assertEquals(emptyList<String>(), sync.add)
        assertEquals(listOf(uri(1)), sync.remove)
        assertEquals(0, sync.favorites)
        assertEquals(1, sync.changes)
    }

    @Test fun marksOtherAppsSetAreNeverRemovedOrTakenForGallerys() {
        // Marked elsewhere: without a heart it stays, and with a heart Gallery has nothing to add (so records nothing).
        val sync = plan(listOf(photo(1, androidMark = true), photo(2, heart = true, androidMark = true)))
        assertEquals(AndroidFavoriteSync(favorites = 1), sync)
    }

    @Test fun aMarkGoneElsewhereIsForgottenWithoutARequest() {
        val sync = plan(listOf(photo(1), photo(2, heart = true)), markedByGallery = setOf(uri(1), uri(2)))
        assertEquals(listOf(uri(1)), sync.forget)
        // A heart whose mark was removed in another app gets it again.
        assertEquals(listOf(uri(2)), sync.add)
        assertEquals(emptyList<String>(), sync.remove)
    }

    @Test fun itemsOutsideAndroidsMediaListAndPhotosNoLongerThereAreLeftOut() {
        val sync = plan(listOf(photo(1, heart = true, inMediaList = false)), markedByGallery = setOf(uri(9)))
        assertEquals(AndroidFavoriteSync(), sync)
    }
}
