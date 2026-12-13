package com.luma.gallery.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * How [GallerySheet] differs from Material's sheet: a swipe moves the sheet or its content, not both, closing is
 * reported as the sheet starts to slide away, a swipe down works while it opens, and a tap counts while it settles. The
 * scrolling tests fail with a plain `ModalBottomSheet`.
 */
class GallerySheetTest {
    @get:Rule val compose = createComposeRule()

    @Composable
    private fun Sheet(onDismiss: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) =
        GallerySheet(open = true, onDismiss, content = content)

    @Test fun scrollingBackToTheStartKeepsTheSheetAndASwipeOfItsOwnClosesIt() {
        var dismissed = false
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                Sheet(onDismiss = { dismissed = true }) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("content")) {
                        repeat(40) { Text("Row $it", Modifier.padding(16.dp)) }
                    }
                }
            }
        }
        val content = compose.onNodeWithTag("content")
        // A flick back that coasts into the start with speed to spare.
        content.performTouchInput { swipeUp(durationMillis = 300) }
        compose.waitForIdle()
        content.performTouchInput { swipeDown(durationMillis = 80) }
        compose.waitForIdle()
        assertFalse("A flick back to the start closed the sheet", dismissed)
        compose.onNodeWithText("Row 0").assertIsDisplayed()

        // One slow drag that reaches the start and carries on.
        content.performTouchInput { swipeUp(startY = centerY, endY = top, durationMillis = 300) }
        compose.waitForIdle()
        content.performTouchInput { swipeDown(durationMillis = 1500) }
        compose.waitForIdle()
        assertFalse("A drag past the start closed the sheet", dismissed)
        compose.onNodeWithText("Row 0").assertIsDisplayed()

        // Now nothing is left to scroll back, so a short flick moves the sheet itself.
        content.performTouchInput { swipe(center, center + Offset(0f, 100f), durationMillis = 80) }
        compose.waitForIdle()
        assertTrue("A swipe at the start did not close the sheet", dismissed)
    }

    /**
     * Material reports a swipe down only once the sheet has stopped moving, up to 0.6 s later; a tap on the row that
     * opened the sheet was lost until then. Here the caller hears of it as the slide starts, and opening the sheet again
     * at any moment of the slide, including its last part off screen, brings it back.
     */
    @Test fun aSwipeDownIsReportedAtOnceAndTheSheetCanBeOpenedAgainWhileItSlidesAway() {
        var open by mutableStateOf(true)
        var dismissals = 0
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                GallerySheet(open, onDismiss = { dismissals++; open = false }) {
                    Text("Sheet", Modifier.fillMaxWidth().padding(48.dp).testTag("content"))
                }
            }
        }
        for (reopenAfter in listOf(48L, 160L, 320L, 480L, 640L)) {
            compose.waitForIdle()
            compose.onNodeWithTag("content").assertIsDisplayed()
            compose.mainClock.autoAdvance = false
            compose.onNodeWithTag("content").performTouchInput { swipeDown(startY = top, endY = top + 300f, durationMillis = 50) }
            compose.mainClock.advanceTimeBy(32)
            assertFalse("Closing was not reported as the sheet started to slide away", open)
            compose.onNodeWithTag("content").assertExists()
            compose.mainClock.advanceTimeBy(reopenAfter)
            open = true
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            assertTrue("Opened again ${reopenAfter + 32} ms into the slide, the sheet closed by itself", open)
            compose.onNodeWithTag("content").assertIsDisplayed()
        }
        assertEquals("Each swipe is one dismissal", 5, dismissals)
    }

    /**
     * Material lets a sheet be dragged only once it has finished opening, about half a second, and ignores a swipe down
     * before that. Here such a swipe closes it, and the list beneath the finger does not send it back up.
     */
    @Test fun aSwipeDownWhileTheSheetOpensClosesIt() {
        var open by mutableStateOf(false)
        var dismissals = 0
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                GallerySheet(open, onDismiss = { dismissals++; open = false }) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("content")) {
                        repeat(40) { Text("Row $it", Modifier.padding(16.dp)) }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        open = true
        // Swipe as soon as the sheet has come into view, well before it has finished opening. Its window is laid out
        // in real time, so each frame of the test clock waits for that as well.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var frames = 0
        while (runCatching { compose.onNodeWithTag("content").assertIsDisplayed() }.isFailure) {
            check(++frames < 120) { "The sheet did not come into view" }
            compose.mainClock.advanceTimeByFrame()
            instrumentation.waitForIdleSync()
        }
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithTag("content").performTouchInput { swipeDown(startY = top + 40f, endY = top + 340f, durationMillis = 60) }
        compose.mainClock.advanceTimeBy(32)
        assertFalse("A swipe down while the sheet opened did not close it", open)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("content").assertDoesNotExist()
        assertEquals(1, dismissals)
    }

    /**
     * Material settles a swiped sheet with the slow spring it opens with: it took about half a second to go, and its
     * window took every tap until then. Here it leaves as quickly as a sheet closed by its button.
     */
    @Test fun aSwipedAwaySheetLeavesAsQuicklyAsOneClosedByItsButton() {
        var open by mutableStateOf(true)
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                GallerySheet(open, onDismiss = { open = false }) {
                    Text("Sheet", Modifier.fillMaxWidth().padding(48.dp).testTag("content"))
                }
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fun millisUntilGone(): Long {
            val start = compose.mainClock.currentTime
            while (compose.onAllNodesWithTag("content").fetchSemanticsNodes().isNotEmpty()) {
                check(compose.mainClock.currentTime - start < 3_000) { "The sheet did not go" }
                compose.mainClock.advanceTimeByFrame()
                instrumentation.waitForIdleSync()
            }
            return compose.mainClock.currentTime - start
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        open = false
        val closed = millisUntilGone()

        open = true
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("content").performTouchInput { swipeDown(startY = top, endY = top + 300f, durationMillis = 50) }
        val swiped = millisUntilGone()
        assertTrue("A swiped sheet took $swiped ms to go, one closed by its button $closed ms", swiped <= closed + 48)
    }

    /**
     * A double tap on what opens a sheet: the sheet is coming up as the second tap arrives. Outside it, the tap closed
     * it again at once; on it, the tap pressed whatever was beneath the finger. A moment later both work as usual.
     */
    @Test fun theSecondTapOfADoubleTapThatOpenedTheSheetIsIgnored() {
        var open by mutableStateOf(false)
        var dismissals = 0
        var clicks = 0
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                GallerySheet(open, onDismiss = { dismissals++; open = false }) {
                    Text("Sheet", Modifier.fillMaxWidth().clickable { clicks++ }.padding(48.dp).testTag("content"))
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        open = true
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var frames = 0
        while (runCatching { compose.onNodeWithTag("content").assertIsDisplayed() }.isFailure) {
            check(++frames < 120) { "The sheet did not come into view" }
            compose.mainClock.advanceTimeByFrame()
            instrumentation.waitForIdleSync()
        }
        val shownAt = compose.mainClock.currentTime
        // Well above the sheet, on the dimmed page.
        fun tapOutside() = compose.onNodeWithTag("content").performTouchInput { click(Offset(centerX, -400f)) }
        fun tapInside() = compose.onNodeWithTag("content").performTouchInput { click(center) }
        tapInside()
        compose.mainClock.advanceTimeBy(32)
        assertEquals("The second tap of a double tap pressed what lay beneath it in the sheet", 0, clicks)
        tapOutside()
        compose.mainClock.advanceTimeBy(32)
        assertTrue("The second tap of a double tap closed the sheet it opened", open)
        assertTrue("Both taps came within the double-tap timeout", compose.mainClock.currentTime - shownAt < 300)

        compose.mainClock.advanceTimeBy(400)
        tapInside()
        compose.mainClock.advanceTimeBy(32)
        assertEquals("A tap on the sheet a moment later did not press what lay beneath it", 1, clicks)
        tapOutside()
        compose.mainClock.advanceTimeBy(64)
        assertFalse("A tap outside did not close the sheet", open)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("content").assertDoesNotExist()
        assertEquals(1, dismissals)
    }

    /**
     * After a drag Material lets the sheet spring back into place and took any touch on it meanwhile as the start of a
     * new drag: a quick tap on what the sheet showed pressed nothing. Here the tap counts.
     */
    @Test fun aTapWhileTheSheetSettlesAfterADragPressesWhatItHits() {
        var clicks = 0
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                Sheet {
                    Text("Sheet", Modifier.fillMaxWidth().clickable { clicks++ }.padding(48.dp).testTag("content"))
                }
            }
        }
        compose.waitForIdle()
        val content = compose.onNodeWithTag("content")
        val restingTop = content.fetchSemanticsNode().boundsInRoot.top
        compose.mainClock.autoAdvance = false
        // A short, slow drag down, too little to close the sheet: it springs back.
        content.performTouchInput { swipeDown(startY = centerY, endY = centerY + 100f, durationMillis = 600) }
        // A few frames into the spring back, once the sheet has redrawn as settling.
        compose.mainClock.advanceTimeBy(48)
        assertTrue("The drag did not move the sheet", content.fetchSemanticsNode().boundsInRoot.top > restingTop + 10f)
        content.performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(32)
        assertEquals("A tap while the sheet settled pressed nothing", 1, clicks)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("The sheet did not settle where it rests", restingTop, content.fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    /** While the sheet settles Material's own dragging is off: a swipe down still sends the sheet away. */
    @Test fun aSwipeDownWhileTheSheetSettlesClosesIt() {
        var open by mutableStateOf(true)
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                GallerySheet(open, onDismiss = { open = false }) {
                    Text("Sheet", Modifier.fillMaxWidth().padding(48.dp).testTag("content"))
                }
            }
        }
        compose.waitForIdle()
        val content = compose.onNodeWithTag("content")
        compose.mainClock.autoAdvance = false
        content.performTouchInput { swipeDown(startY = centerY, endY = centerY + 100f, durationMillis = 600) }
        compose.mainClock.advanceTimeBy(48)
        content.performTouchInput { swipeDown(startY = centerY, endY = centerY + 300f, durationMillis = 60) }
        compose.mainClock.advanceTimeBy(32)
        assertFalse("A swipe down while the sheet settled did not close it", open)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("content").assertDoesNotExist()
    }

    /**
     * A sheet that rests at half height as well, settling at full height: a swipe down takes it to half height, as a
     * short swipe down at rest does, rather than closing it.
     */
    @Test fun aSwipeDownWhileATallSheetSettlesAtFullHeightTakesItToHalfHeight() {
        var open by mutableStateOf(true)
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                GallerySheet(open, onDismiss = { open = false }, skipPartiallyExpanded = false) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("content")) {
                        repeat(40) { Text("Row $it", Modifier.padding(16.dp)) }
                    }
                }
            }
        }
        compose.waitForIdle()
        val content = compose.onNodeWithTag("content")
        val halfTop = content.fetchSemanticsNode().boundsInRoot.top
        compose.mainClock.autoAdvance = false
        // From half height the sheet goes up with the finger, well past the point from which it settles at full height.
        content.performTouchInput { swipeUp(startY = top + 600f, endY = top + 200f, durationMillis = 200) }
        compose.mainClock.advanceTimeBy(48)
        assertTrue("The swipe up did not move the sheet", content.fetchSemanticsNode().boundsInRoot.top < halfTop - 100f)
        content.performTouchInput { swipeDown(startY = top + 200f, endY = top + 500f, durationMillis = 60) }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertTrue("A swipe down while the sheet settled at full height closed it", open)
        assertEquals("The sheet did not come to rest at half height", halfTop, content.fetchSemanticsNode().boundsInRoot.top, 2f)
    }

    /**
     * A sheet that rests at half height as well: one long, quick swipe up lifts it to full height and ends there.
     * Material scrolled the content with what was left and set it sliding, so a quick tap right after only stopped it.
     * Scrolling takes a swipe of its own.
     */
    @Test fun aSwipeThatLiftsATallSheetLeavesItsContentStill() {
        val scroll = ScrollState(0)
        var tapped: Int? = null
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                GallerySheet(open = true, onDismiss = {}, skipPartiallyExpanded = false) {
                    Column(Modifier.fillMaxWidth().verticalScroll(scroll).testTag("content")) {
                        repeat(40) { row -> Text("Row $row", Modifier.fillMaxWidth().clickable { tapped = row }.padding(16.dp)) }
                    }
                }
            }
        }
        compose.waitForIdle()
        val content = compose.onNodeWithTag("content")
        val halfTop = content.fetchSemanticsNode().boundsInRoot.top
        compose.mainClock.autoAdvance = false
        // From just below the sheet's top to the top of the screen: much further than the sheet can go.
        content.performTouchInput { swipeUp(startY = top + 300f, endY = top - halfTop + 50f, durationMillis = 150) }
        compose.mainClock.advanceTimeBy(48)
        assertTrue("The swipe did not lift the sheet", content.fetchSemanticsNode().boundsInRoot.top < halfTop - 500f)
        assertEquals("What was left of the swipe scrolled the content", 0, scroll.value)
        compose.onNodeWithText("Row 2").performClick()
        compose.mainClock.advanceTimeBy(32)
        assertEquals("A tap right after the swipe pressed nothing", 2, tapped)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("The content slid on after the swipe", 0, scroll.value)
        // At full height a swipe scrolls the content.
        content.performTouchInput { swipeUp(startY = top + 900f, endY = top + 300f, durationMillis = 300) }
        compose.waitForIdle()
        assertTrue("A swipe at full height did not scroll the content", scroll.value > 0)
    }

    /** Closed by the caller, as by its close button: the sheet slides away showing what it showed, then goes. */
    @Test fun aSheetClosedByTheCallerSlidesAwayWithItsLastContent() {
        var album by mutableStateOf<String?>("Holidays")
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                GallerySheet(album, onDismiss = { album = null }) { name ->
                    Text(name, Modifier.fillMaxWidth().padding(48.dp).testTag("content"))
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        album = null
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithText("Holidays").assertExists()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("content").assertDoesNotExist()
    }
}
