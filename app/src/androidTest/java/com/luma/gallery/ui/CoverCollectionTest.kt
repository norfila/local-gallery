package com.luma.gallery.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luma.gallery.data.PhotoLayout
import com.luma.gallery.data.ThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The tiles that folders, albums, countries and the pages for choosing one of them share. */
@RunWith(AndroidJUnit4::class)
class CoverCollectionTest {
    @get:Rule val compose = createComposeRule()

    private val arrangement = mutableStateOf(CoverArrangement(columns = 2))
    private val opened = mutableListOf<Int>()
    private val changes = mutableListOf<Int>()

    private fun show() = compose.setContent { GalleryTheme(ThemeMode.LIGHT) {
        CoverCollection((0..29).toList(), key = { it }, arrangement.value, "Folders", entry = { CoverEntry("tile-$it", "Folder $it", null, it, "$it items") },
            onOpen = { opened += it }, testTag = "covers", onColumnsChange = { changes += it; arrangement.value = arrangement.value.copy(columns = it) })
    } }

    @Test fun twoFingersChangeHowManyAreInARowWithoutOpeningOne() {
        show()
        val before = compose.onNodeWithTag("tile-0").fetchSemanticsNode().boundsInRoot.width
        compose.pinchColumns("covers", .30f, .20f)
        compose.runOnIdle { assertEquals(3, arrangement.value.columns) }
        assertTrue(compose.onNodeWithTag("tile-0").fetchSemanticsNode().boundsInRoot.width < before)
        compose.pinchColumns("covers", .40f, .06f)
        compose.runOnIdle { assertEquals(6, arrangement.value.columns) }
        compose.pinchColumns("covers", .06f, .40f)
        compose.runOnIdle {
            assertEquals(1, arrangement.value.columns)
            assertTrue(changes.all { it in 1..6 })
            assertEquals(emptyList<Int>(), opened)
        }
        // The cover between the fingers is in view now, not the first one.
        compose.onNodeWithTag("covers").performScrollToIndex(0)
        compose.onNodeWithTag("tile-0").performTouchInput { click() }
        compose.runOnIdle { assertEquals("A tap still opens one", listOf(0), opened) }
    }

    @Test fun theListHasOnePerRowAndIgnoresTwoFingers() {
        arrangement.value = CoverArrangement(columns = 3, layout = PhotoLayout.LIST)
        show()
        compose.pinchColumns("covers", .40f, .06f)
        compose.runOnIdle {
            assertEquals(emptyList<Int>(), changes)
            assertEquals(3, arrangement.value.columns)
        }
    }
}
