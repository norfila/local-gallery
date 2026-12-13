package com.luma.gallery.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore

/**
 * What Android reports about the photo library and Gallery's access to it. Coming back to the app with the stamp its
 * latest scan started with, nothing Gallery lists can have changed, so the library is not scanned again.
 *
 * Android's change counter ([MediaStore.getGeneration]) moves with every photo or video added, changed, trashed or
 * deleted, also by other apps; its version ([MediaStore.getVersion]) changes when Android rebuilds its index. Both are
 * kept per storage volume, so a memory card that comes or goes changes the stamp too.
 */
internal data class LibraryStamp(val volumes: Map<String, Volume>, val access: Set<String>) {
    data class Volume(val version: String, val generation: Long)

    companion object {
        /** Marks all files access in [access]; it decides whether hidden folders can be read. */
        const val ALL_FILES = "all-files"

        /** Permissions that change what Gallery may list or read, such as photo locations. */
        private val PERMISSIONS = listOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            Manifest.permission.ACCESS_MEDIA_LOCATION,
        )

        /**
         * The stamp now, or null where Android can't vouch for an unchanged library: before Android 11, which has no
         * change counter, and with access to selected photos only (see [selectedPhotosOnly]).
         */
        fun read(context: Context): LibraryStamp? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            val access = PERMISSIONS.filterTo(HashSet()) { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
            if (AllFilesAccess.granted(context)) access += ALL_FILES
            if (selectedPhotosOnly(access)) return null
            return try {
                LibraryStamp(MediaStore.getExternalVolumeNames(context).associateWith { volume ->
                    Volume(MediaStore.getVersion(context, volume), MediaStore.getGeneration(context, volume))
                }, access)
            } catch (failure: Exception) {
                null // For example a memory card removed while it was being asked about: then scan as before.
            }
        }

        /**
         * Access to selected photos only (Android 14 and newer). Choosing more photos changes what Gallery may list
         * without moving Android's change counter.
         */
        fun selectedPhotosOnly(access: Set<String>): Boolean = Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED in access &&
            !(Manifest.permission.READ_MEDIA_IMAGES in access && Manifest.permission.READ_MEDIA_VIDEO in access)
    }
}
