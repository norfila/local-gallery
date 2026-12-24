package com.luma.gallery.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ViewerCopyTest {
    private val shown = listOf("a", "b", "c")

    @Test fun aCopyComesRightAfterItsOriginal() {
        assertEquals(listOf("a", "b", "copy", "c"), shown.withCopy("b", "copy"))
        assertEquals(listOf("a", "b", "c", "copy"), shown.withCopy("c", "copy"))
    }

    @Test fun aSecondCopyKeepsTheFirst() =
        assertEquals(listOf("a", "copy 2", "copy", "b", "c"), shown.withCopy("a", "copy").withCopy("a", "copy 2"))

    /** A photo opened from another app can be listed under that app's address. */
    @Test fun withoutTheOriginalItGoesToTheEnd() = assertEquals(listOf("x", "copy"), listOf("x").withCopy("a", "copy"))
}
