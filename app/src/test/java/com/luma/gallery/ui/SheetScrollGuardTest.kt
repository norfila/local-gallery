package com.luma.gallery.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SheetScrollGuardTest {
    @Test fun aPullWhereNothingScrollsGoesToTheSheet() {
        val guard = SheetScrollGuard()
        guard.fingerMoved()
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 40f), 0f)
        guard.fingerLifted()
        assertEquals("A flick on unscrolled content still closes the sheet", 0f, guard.settled(left = 900f), 0f)
    }

    @Test fun aScrollThatReachesTheStartStopsThere() {
        val guard = SheetScrollGuard()
        guard.fingerMoved()
        assertEquals(0f, guard.scrolled(consumed = 30f, left = 0f), 0f)
        assertEquals("The rest of the drag must not move the sheet", 25f, guard.scrolled(consumed = 5f, left = 25f), 0f)
        assertEquals(40f, guard.scrolled(consumed = 0f, left = 40f), 0f)
        guard.fingerLifted()
        assertEquals("Nor may the speed at lifting close it", 600f, guard.settled(left = 600f), 0f)
    }

    @Test fun aFlickThatCoastsToTheStartDoesNotCloseTheSheet() {
        val guard = SheetScrollGuard()
        guard.fingerMoved()
        guard.scrolled(consumed = 12f, left = 0f)
        guard.fingerLifted()
        guard.scrolled(consumed = 300f, left = 0f)
        assertEquals(1500f, guard.settled(left = 1500f), 0f)
    }

    @Test fun contentThatOnlyMovedWhileCoastingCounts() {
        val guard = SheetScrollGuard()
        guard.fingerLifted()
        guard.scrolled(consumed = 14f, left = 0f)
        assertEquals(800f, guard.settled(left = 800f), 0f)
    }

    @Test fun aFlickOnContentThatCannotMoveClosesTheSheet() {
        val guard = SheetScrollGuard()
        guard.fingerMoved()
        guard.scrolled(consumed = 0f, left = 18f)
        guard.fingerLifted()
        // The content tries to coast, cannot move, and hands the scroll on.
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 9f), 0f)
        assertEquals(0f, guard.settled(left = 1400f), 0f)
    }

    @Test fun theNextSwipeAtTheStartMovesTheSheet() {
        val guard = SheetScrollGuard()
        guard.fingerMoved()
        guard.scrolled(consumed = 80f, left = 20f)
        guard.fingerLifted()
        guard.settled(left = 300f)
        guard.fingerMoved()
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 50f), 0f)
        guard.fingerLifted()
        assertEquals(0f, guard.settled(left = 700f), 0f)
    }

    @Test fun catchingCoastingContentStartsANewGesture() {
        val guard = SheetScrollGuard()
        guard.fingerMoved()
        guard.scrolled(consumed = 60f, left = 0f)
        guard.fingerLifted()
        // The finger comes down again before the coasting ended, so no end of the first gesture was reported.
        guard.fingerMoved()
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 35f), 0f)
    }

    @Test fun scrollingOnAfterPullingTheSheetKeepsTheRestInside() {
        val guard = SheetScrollGuard()
        guard.fingerMoved()
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 30f), 0f)
        guard.scrolled(consumed = -90f, left = 0f)
        assertEquals(45f, guard.scrolled(consumed = 90f, left = 45f), 0f)
    }
}
