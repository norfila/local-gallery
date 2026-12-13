package com.luma.gallery.data

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryStampTest {
    private val fullAccess = setOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    private val phone = mapOf("external_primary" to LibraryStamp.Volume("version-1", 100L))

    @Test
    fun theSameReportIsTheSameStamp() {
        assertEquals(LibraryStamp(phone, fullAccess), LibraryStamp(HashMap(phone), HashSet(fullAccess)))
    }

    @Test
    fun everyChangeAndroidReportsMakesAnotherStamp() {
        val stamp = LibraryStamp(phone, fullAccess)
        // A photo added, changed or deleted.
        assertNotEquals(stamp, LibraryStamp(mapOf("external_primary" to LibraryStamp.Volume("version-1", 101L)), fullAccess))
        // Android rebuilt its index, which starts the counter again.
        assertNotEquals(stamp, LibraryStamp(mapOf("external_primary" to LibraryStamp.Volume("version-2", 100L)), fullAccess))
        // A memory card came.
        assertNotEquals(stamp, LibraryStamp(phone + ("1234-5678" to LibraryStamp.Volume("version-1", 7L)), fullAccess))
        // Photo locations were allowed or taken away, or all files access.
        assertNotEquals(stamp, LibraryStamp(phone, fullAccess - Manifest.permission.ACCESS_MEDIA_LOCATION))
        assertNotEquals(stamp, LibraryStamp(phone, fullAccess + LibraryStamp.ALL_FILES))
    }

    @Test
    fun accessToSelectedPhotosOnlyIsRecognised() {
        assertTrue(LibraryStamp.selectedPhotosOnly(setOf(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)))
        assertTrue(LibraryStamp.selectedPhotosOnly(setOf(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            Manifest.permission.ACCESS_MEDIA_LOCATION)))
        assertFalse(LibraryStamp.selectedPhotosOnly(fullAccess))
        // Android 13, which has no partial access.
        assertFalse(LibraryStamp.selectedPhotosOnly(setOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)))
        // Android 11 and 12.
        assertFalse(LibraryStamp.selectedPhotosOnly(setOf(Manifest.permission.READ_EXTERNAL_STORAGE)))
        assertFalse(LibraryStamp.selectedPhotosOnly(emptySet()))
    }
}
