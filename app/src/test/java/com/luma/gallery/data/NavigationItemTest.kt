package com.luma.gallery.data

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationItemTest {
    @Test fun nothingStoredIsTheBarAsItHasAlwaysBeen() {
        assertEquals(listOf(NavigationItem.LIBRARY, NavigationItem.ALBUMS, NavigationItem.MAP), NavigationItem.parse(null))
        assertEquals(NavigationItem.defaults, NavigationItem.parse(""))
    }

    @Test fun libraryAlwaysComesFirstAndThePagesKeepTheBarsOrder() {
        assertEquals(listOf(NavigationItem.LIBRARY, NavigationItem.FAVORITES, NavigationItem.STATISTICS),
            NavigationItem.parse("STATISTICS,FAVORITES"))
        assertEquals(listOf(NavigationItem.LIBRARY, NavigationItem.ALBUMS, NavigationItem.MAP),
            NavigationItem.normalized(listOf(NavigationItem.MAP, NavigationItem.ALBUMS, NavigationItem.MAP)))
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
