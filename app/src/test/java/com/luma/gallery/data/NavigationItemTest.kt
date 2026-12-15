package com.luma.gallery.data

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationItemTest {
    @Test fun nothingStoredIsTheBarAsItHasAlwaysBeen() {
        assertEquals(listOf(NavigationItem.LIBRARY, NavigationItem.ALBUMS, NavigationItem.MAP), NavigationItem.parse(null))
        assertEquals(NavigationItem.defaults, NavigationItem.parse(""))
    }

    @Test fun libraryIsAlwaysInTheBarAndThePagesKeepTheOrderTheUserGaveThem() {
        assertEquals("Library comes first when it was missing", listOf(NavigationItem.LIBRARY, NavigationItem.STATISTICS, NavigationItem.FAVORITES),
            NavigationItem.parse("STATISTICS,FAVORITES"))
        assertEquals(listOf(NavigationItem.LIBRARY, NavigationItem.MAP, NavigationItem.ALBUMS),
            NavigationItem.normalized(listOf(NavigationItem.MAP, NavigationItem.ALBUMS, NavigationItem.MAP)))
        assertEquals("Library keeps the place the user gave it", listOf(NavigationItem.MAP, NavigationItem.LIBRARY, NavigationItem.ALBUMS),
            NavigationItem.parse("MAP,LIBRARY,ALBUMS"))
    }

    @Test fun aPageMovesAlongTheBarLibraryTooButNotPastEitherEnd() {
        val bar = listOf(NavigationItem.LIBRARY, NavigationItem.ALBUMS, NavigationItem.MAP, NavigationItem.FAVORITES)
        assertEquals(listOf(NavigationItem.LIBRARY, NavigationItem.MAP, NavigationItem.ALBUMS, NavigationItem.FAVORITES),
            NavigationItem.moved(bar, NavigationItem.MAP, -1))
        assertEquals(listOf(NavigationItem.LIBRARY, NavigationItem.MAP, NavigationItem.FAVORITES, NavigationItem.ALBUMS),
            NavigationItem.moved(bar, NavigationItem.ALBUMS, 5))
        assertEquals(listOf(NavigationItem.ALBUMS, NavigationItem.LIBRARY, NavigationItem.MAP, NavigationItem.FAVORITES),
            NavigationItem.moved(bar, NavigationItem.ALBUMS, -1))
        assertEquals(listOf(NavigationItem.ALBUMS, NavigationItem.MAP, NavigationItem.LIBRARY, NavigationItem.FAVORITES),
            NavigationItem.moved(bar, NavigationItem.LIBRARY, 2))
        assertEquals("not past the start", bar, NavigationItem.moved(bar, NavigationItem.LIBRARY, -1))
        assertEquals("a page not in the bar", bar, NavigationItem.moved(bar, NavigationItem.COUNTRIES, 1))
    }

    @Test fun unknownNamesAreSkipped() {
        assertEquals(listOf(NavigationItem.LIBRARY, NavigationItem.COUNTRIES), NavigationItem.parse("LIBRARY, TIMELINE,COUNTRIES"))
    }

    @Test fun aBarWithLibraryAloneOrMoreThanFivePagesIsTheDefaultBar() {
        assertEquals(NavigationItem.defaults, NavigationItem.parse("LIBRARY"))
        assertEquals(NavigationItem.defaults, NavigationItem.normalized(NavigationItem.entries))
        assertEquals(NavigationItem.MAX, NavigationItem.normalized(NavigationItem.entries - NavigationItem.COUNTRIES).size)
    }
}
