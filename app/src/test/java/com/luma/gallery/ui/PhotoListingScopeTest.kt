package com.luma.gallery.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * A page shows a list of photos only if it was made for that page: a list kept from the page before is told apart by
 * its scope. So wherever two pages list different photos, their scopes differ, and where they list the same, they
 * do not (the page then keeps its photos instead of going blank for a moment).
 */
class PhotoListingScopeTest {
    private fun scope(albumId: Long? = null, library: Boolean = true, shortcut: LibraryShortcut = LibraryShortcut.ALL, folder: String? = null,
        hidden: Boolean = false, favorites: Boolean = false, albumView: LibraryShortcut = LibraryShortcut.ALL, albumFolder: String? = null) =
        photoListingScope(albumId, library, shortcut, folder, hidden, favorites, albumView, albumFolder)

    @Test fun anOpenAlbumListsOtherPhotosThanTheListOfAlbumsOrAnotherAlbum() {
        val albums = scope(library = false)
        assertNotEquals("the album just opened is not the list kept from the page of albums", albums, scope(albumId = 7, library = false))
        assertNotEquals(scope(albumId = 7, library = false), scope(albumId = 8, library = false))
        assertEquals(scope(albumId = 7, library = false), scope(albumId = 7, library = false))
    }

    @Test fun theLibrarysPagesAndFoldersListDifferentPhotos() {
        val all = scope()
        val others = listOf(scope(shortcut = LibraryShortcut.PHOTOS), scope(shortcut = LibraryShortcut.VIDEOS), scope(hidden = true), scope(favorites = true),
            scope(folder = "primary:Pictures/Trip/"), scope(folder = "primary:Pictures/Other/"), scope(hidden = true, folder = "primary:Pictures/Trip/"))
        assertEquals("each differs from the others and from the whole library", others.size + 1, (others + all).toSet().size)
    }

    @Test fun pagesThatListTheSamePhotosKeepThem() {
        val all = scope()
        assertEquals("the folders page lists every photo, to sort them into folders", all, scope(shortcut = LibraryShortcut.FOLDERS))
        assertEquals("the map, countries and the list of albums list every photo", all, scope(library = false))
        assertEquals("whatever the library was last showing", all, scope(library = false, shortcut = LibraryShortcut.VIDEOS, folder = "primary:Pictures/Trip/"))
        assertEquals("Hidden wins over the shortcut it was opened from", scope(hidden = true), scope(hidden = true, shortcut = LibraryShortcut.VIDEOS))
    }

    @Test fun anAlbumsViewsListTheirOwnPhotosAndItsFoldersViewKeepsAll() {
        fun album(view: LibraryShortcut, folder: String? = null) = scope(albumId = 7, library = false, albumView = view, albumFolder = folder)
        val all = album(LibraryShortcut.ALL)
        val others = listOf(album(LibraryShortcut.PHOTOS), album(LibraryShortcut.VIDEOS), album(LibraryShortcut.FOLDERS, "primary:Pictures/Trip/"),
            album(LibraryShortcut.FOLDERS, "primary:Pictures/Other/"), scope(albumId = 8, library = false, albumView = LibraryShortcut.PHOTOS))
        assertEquals("each differs from the others and from the whole album", others.size + 1, (others + all).toSet().size)
        assertEquals("the folders view lists every photo of the album, to sort them into folders", all, album(LibraryShortcut.FOLDERS))
        assertEquals("the library's own view does not change an album", all, scope(albumId = 7, library = false, shortcut = LibraryShortcut.VIDEOS))
    }
}
