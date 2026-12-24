package com.luma.gallery.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BinOrderTest {
    private fun item(uri: String, expires: Long, taken: Long) =
        BinItem(Photo(1, uri, "$uri.jpg", "Camera", "external_primary:DCIM/Camera/", taken), expires)

    @Test fun theLastDeletedComeFirstAndThoseDeletedTogetherNewestFirst() {
        val items = listOf(item("old", 1_000, 90), item("unknown", 0, 99), item("together-1", 5_000, 10), item("last", 9_000, 1), item("together-2", 5_000, 20))
        assertEquals(listOf("last", "together-2", "together-1", "old", "unknown"), items.lastDeletedFirst().map { it.photo.uri })
    }
}
