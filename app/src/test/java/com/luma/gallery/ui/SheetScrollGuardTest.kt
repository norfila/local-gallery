package com.luma.gallery.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SheetScrollGuardTest {
    @Test fun aPullWhereNothingScrollsGoesToTheSheet() {
        val guard = SheetScrollGuard()
        guard.fingerMoved(left = 40f)
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 40f), 0f)
        guard.fingerLifted(left = 900f)
        assertEquals("A flick on unscrolled content still closes the sheet", 0f, guard.settled(left = 900f), 0f)
    }

    @Test fun aScrollThatReachesTheStartStopsThere() {
        val guard = SheetScrollGuard()
        guard.fingerMoved(left = 30f)
        assertEquals(0f, guard.scrolled(consumed = 30f, left = 0f), 0f)
        assertEquals("The rest of the drag must not move the sheet", 25f, guard.scrolled(consumed = 5f, left = 25f), 0f)
        assertEquals(40f, guard.scrolled(consumed = 0f, left = 40f), 0f)
        guard.fingerLifted(left = 600f)
        assertEquals("Nor may the speed at lifting close it", 600f, guard.settled(left = 600f), 0f)
    }

    @Test fun aFlickThatCoastsToTheStartDoesNotCloseTheSheet() {
        val guard = SheetScrollGuard()
        guard.fingerMoved(left = 12f)
        guard.scrolled(consumed = 12f, left = 0f)
        guard.fingerLifted(left = 1800f)
        guard.scrolled(consumed = 300f, left = 0f)
        assertEquals(1500f, guard.settled(left = 1500f), 0f)
    }

    @Test fun contentThatOnlyMovedWhileCoastingCounts() {
        val guard = SheetScrollGuard()
        guard.fingerLifted(left = 1000f)
        guard.scrolled(consumed = 14f, left = 0f)
        assertEquals(800f, guard.settled(left = 800f), 0f)
    }

    @Test fun aFlickOnContentThatCannotMoveClosesTheSheet() {
        val guard = SheetScrollGuard()
        guard.fingerMoved(left = 18f)
        guard.scrolled(consumed = 0f, left = 18f)
        guard.fingerLifted(left = 1400f)
        // The content tries to coast, cannot move, and hands the scroll on.
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 9f), 0f)
        assertEquals(0f, guard.settled(left = 1400f), 0f)
    }

    @Test fun theNextSwipeAtTheStartMovesTheSheet() {
        val guard = SheetScrollGuard()
        guard.fingerMoved(left = 100f)
        guard.scrolled(consumed = 80f, left = 20f)
        guard.fingerLifted(left = 300f)
        guard.settled(left = 300f)
        guard.fingerMoved(left = 50f)
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 50f), 0f)
        guard.fingerLifted(left = 700f)
        assertEquals(0f, guard.settled(left = 700f), 0f)
    }

    @Test fun catchingCoastingContentStartsANewGesture() {
        val guard = SheetScrollGuard()
        guard.fingerMoved(left = 60f)
        guard.scrolled(consumed = 60f, left = 0f)
        guard.fingerLifted(left = 2000f)
        // The finger comes down again before the coasting ended, so no end of the first gesture was reported.
        guard.fingerMoved(left = 35f)
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 35f), 0f)
    }

    @Test fun scrollingOnAfterPullingTheSheetKeepsTheRestInside() {
        val guard = SheetScrollGuard()
        guard.fingerMoved(left = 30f)
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 30f), 0f)
        guard.scrolled(consumed = -90f, left = 0f)
        assertEquals(45f, guard.scrolled(consumed = 90f, left = 45f), 0f)
    }

    @Test fun aSwipeThatLiftsTheSheetLeavesTheContentStill() {
        val guard = SheetScrollGuard()
        // From half height the sheet goes up with the finger and takes all of the swipe, until it is at full height.
        guard.offered(-80f)
        assertEquals(0f, guard.fingerMoved(left = 0f), 0f)
        guard.offered(-80f)
        assertEquals("What the sheet left at full height scrolled the content", -50f, guard.fingerMoved(left = -50f), 0f)
        guard.offered(-80f)
        assertEquals(-80f, guard.fingerMoved(left = -80f), 0f)
        assertEquals("The content coasted on", -4000f, guard.fingerLifted(left = -4000f), 0f)
        assertEquals(0f, guard.settled(left = 0f), 0f)
    }

    @Test fun theNextSwipeUpScrollsTheContent() {
        val guard = SheetScrollGuard()
        guard.offered(-80f)
        guard.fingerMoved(left = -30f)
        guard.fingerLifted(left = -2000f)
        guard.settled(left = 0f)
        // At full height the sheet takes nothing.
        guard.offered(-60f)
        assertEquals(0f, guard.fingerMoved(left = -60f), 0f)
        guard.scrolled(consumed = -60f, left = 0f)
        assertEquals(0f, guard.fingerLifted(left = -2500f), 0f)
    }

    @Test fun aSwipeBackDownAfterLiftingTheSheetMovesTheSheet() {
        val guard = SheetScrollGuard()
        guard.offered(-80f)
        guard.fingerMoved(left = 0f)
        // Going down, the sheet takes nothing before the content, and content at its start leaves it all to the sheet.
        guard.offered(40f)
        assertEquals(0f, guard.fingerMoved(left = 40f), 0f)
        assertEquals(0f, guard.scrolled(consumed = 0f, left = 40f), 0f)
        assertEquals(0f, guard.fingerLifted(left = 900f), 0f)
        assertEquals(0f, guard.settled(left = 900f), 0f)
    }

    @Test fun withNoWordFromOutsideTheSheetItCountsAsNotMoved() {
        val guard = SheetScrollGuard()
        assertEquals(0f, guard.fingerMoved(left = -80f), 0f)
        // Each word is for one scroll only.
        guard.offered(-80f)
        guard.fingerMoved(left = -80f)
        assertEquals(0f, guard.fingerMoved(left = -20f), 0f)
        assertEquals(0f, guard.fingerLifted(left = -3000f), 0f)
    }
}
