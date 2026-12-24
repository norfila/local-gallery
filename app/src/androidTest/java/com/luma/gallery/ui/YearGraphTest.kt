package com.luma.gallery.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoQuery
import com.luma.gallery.data.StatisticsSection
import com.luma.gallery.data.ThemeMode
import com.luma.gallery.data.libraryStats
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The graph on the statistics page: picking years and months, zooming between them, and the filter it opens. */
class YearGraphTest {
    @get:Rule val compose = createComposeRule()
    private val restoring by lazy { StateRestorationTester(compose) }
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.systemDefault()
    private val opened = mutableListOf<PhotoQuery>()
    private val shown = mutableStateOf(emptyList<Photo>())

    /** [amounts] of photos per year, spread over the months; 2020 of [longLibrary] has none. */
    private fun photos(amounts: Map<Int, Int>): List<Photo> = amounts.flatMap { (year, amount) ->
        (0 until amount).map { index ->
            val month = listOf(1, 3, 6, 6, 7, 8, 8, 8, 8, 12)[index % 10]
            val taken = LocalDate.of(year, month, 1 + index % 28).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            Photo(year * 10_000L + index, "content://photo/$year/$index", "$index", "Test", "Test/", taken, metadataLoaded = true)
        }
    }

    private val fiveYears = mapOf(2019 to 20, 2021 to 70, 2022 to 130, 2023 to 90)

    private fun showGraph(amounts: Map<Int, Int> = fiveYears, dark: Boolean = false) {
        shown.value = photos(amounts)
        restoring.setContent { GalleryTheme(if (dark) ThemeMode.DARK else ThemeMode.LIGHT) { Surface { Box(Modifier.fillMaxSize().testTag("page")) {
            StatisticsScreen(shown.value, true, {}, { opened += it }, {}, sections = setOf(StatisticsSection.YEARS))
        } } } }
        waitForTitle("${amounts.keys.min()}–${amounts.keys.max()}".takeIf { amounts.size > 1 } ?: "${amounts.keys.single()}")
    }

    private fun waitForTitle(title: String) = compose.waitUntil(15_000) {
        runCatching { compose.onNodeWithTag("statistics-screen").performScrollToNode(hasTestTag("year-graph")) }
        compose.onAllNodesWithTag("year-graph-title").fetchSemanticsNodes().singleOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") == title
    }

    /** Where point [index] of [count] lies, as in GraphPlaces with everything in view. */
    private fun place(index: Int, count: Int): Offset {
        val size = compose.onNodeWithTag("year-graph").fetchSemanticsNode().size
        val side = 26 * context.resources.displayMetrics.density
        return Offset(side + (size.width - 2 * side) * index / (count - 1), size.height / 2f)
    }

    private fun tap(index: Int, count: Int) {
        val at = place(index, count)
        compose.onNodeWithTag("year-graph").performTouchInput { advanceEventTime(1_000); down(at); up() }
        compose.waitForIdle()
    }

    private fun pinch(center: Offset, from: Float, to: Float) {
        compose.onNodeWithTag("year-graph").performTouchInput {
            advanceEventTime(1_000)
            down(0, center - Offset(from, 0f)); down(1, center + Offset(from, 0f))
            repeat(12) { step ->
                val radius = from + (to - from) * (step + 1) / 12f
                updatePointerTo(0, center - Offset(radius, 0f)); updatePointerTo(1, center + Offset(radius, 0f))
                move(delayMillis = 16)
            }
            up(0); up(1)
        }
        compose.waitForIdle()
    }

    private fun filter(year: Int, month: Int? = null): PhotoQuery = libraryStats(shown.value, null, zone).years.first { it.year == year }
        .let { found -> if (month == null) found.filter else found.months.first { it.month == month }.filter }

    private fun spoken() = compose.onNodeWithTag("year-graph").fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    private fun title(text: String) = compose.onNodeWithTag("year-graph-title").assertTextEquals(text)

    private fun capture(name: String) {
        compose.waitForIdle()
        val file = File(context.getExternalFilesDir(null), "qa/graph-$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { compose.onNodeWithTag("page").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun aTappedYearShowsItsFilterAndOpensIt() {
        showGraph()
        compose.onNodeWithText("Tap a year").assertExists()
        capture("years")
        tap(3, 5)
        assertEquals("2022, 130 items", spoken())
        compose.onNodeWithTag("year-graph-count", useUnmergedTree = true).assertTextEquals("130 items")
        capture("year-picked")
        compose.onNodeWithTag("year-graph-filter").performClick()
        assertEquals(listOf(filter(2022)), opened)
        // Tapped again, the year is let go.
        tap(3, 5)
        assertEquals("Nothing picked", spoken())
        compose.onNodeWithTag("year-graph-filter").assertDoesNotExist()
    }

    @Test fun aSlidingFingerPicksTheNearestYearWithPhotos() {
        showGraph()
        val from = place(4, 5); val to = place(1, 5)
        compose.onNodeWithTag("year-graph").performTouchInput {
            down(from)
            repeat(10) { step -> moveTo(from + (to - from) * ((step + 1) / 10f) - Offset(20f, 0f)) }
            up()
        }
        compose.waitForIdle()
        // 2020 has no photos, so the year beside it is picked.
        assertEquals("2019, 20 items", spoken())
    }

    @Test fun monthsAreAZoomAwayAndOpenTheirOwnFilter() {
        showGraph()
        val year = place(3, 5)
        compose.onNodeWithTag("year-graph").performTouchInput { advanceEventTime(1_000); doubleClick(year) }
        compose.waitForIdle()
        title("2022")
        compose.onNodeWithTag("year-graph-months").assertIsSelected()
        // Before a month is picked, the filter is the whole year.
        assertEquals("2022, 130 items", spoken())
        capture("months")
        tap(7, 12)
        assertEquals("August 2022, 52 items", spoken())
        capture("month-picked")
        compose.onNodeWithTag("year-graph-filter").performClick()
        assertEquals(listOf(filter(2022, 8)), opened)
        // The arrows skip the year without photos and end at the newest.
        compose.onNodeWithTag("year-graph-previous").performClick()
        title("2021")
        compose.onNodeWithTag("year-graph-previous").performClick()
        title("2019")
        compose.onNodeWithTag("year-graph-previous").assertIsNotEnabled()
        assertEquals("2019, 20 items", spoken())
        // Back among the years, the one just looked at is picked.
        compose.onNodeWithTag("year-graph-years").performClick()
        title("2019–2023")
        assertEquals("2019, 20 items", spoken())
    }

    @Test fun twoFingersZoomInAndOut() {
        showGraph()
        pinch(place(2, 5), 80f, 260f)
        // Between the fingers lies 2021.
        title("2021")
        pinch(place(5, 12), 260f, 80f)
        title("2019–2023")
        assertEquals("2021, 70 items", spoken())
        // A small spread goes back to where it was.
        pinch(place(2, 5), 100f, 115f)
        title("2019–2023")
    }

    @Test fun movingUpAndDownScrollsThePage() {
        showGraph()
        val before = compose.onNodeWithTag("year-graph").fetchSemanticsNode().positionInRoot.y
        compose.onNodeWithTag("statistics-screen").performScrollToNode(hasTestTag("statistics-overview"))
        val top = compose.onNodeWithTag("year-graph").fetchSemanticsNode().positionInRoot.y
        compose.onNodeWithTag("year-graph").performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(0f, -40f)) }
            up()
        }
        compose.waitForIdle()
        val after = compose.onNodeWithTag("year-graph").fetchSemanticsNode().positionInRoot.y
        assertTrue("$before $top $after", after < top || before == top)
        assertEquals("Nothing picked", spoken())
    }

    @Test fun oneYearShowsItsMonthsRightAway() {
        showGraph(mapOf(2024 to 40), dark = true)
        compose.onNodeWithTag("year-graph-months").assertDoesNotExist()
        assertEquals("2024, 40 items", spoken())
        tap(5, 12)
        assertEquals("June 2024, 8 items", spoken())
        capture("one-year")
    }

    @Test fun aLongLibraryKeepsItsLabelsApart() {
        showGraph((2001..2025).associateWith { 5 + (it * 37) % 60 }, dark = true)
        tap(9, 25)
        assertTrue(spoken().startsWith("2010, "))
        capture("long")
        // Read out like a slider: one step further.
        compose.onNodeWithTag("year-graph").performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }
        compose.waitForIdle()
        assertTrue(spoken().startsWith("2011, "))
    }

    @Test fun theChoiceSurvivesTurningThePhoneAndASearch() {
        showGraph()
        tap(3, 5)
        compose.onNodeWithTag("year-graph-months").performClick()
        compose.waitForIdle()
        tap(7, 12)
        restoring.emulateSavedInstanceStateRestore()
        waitForTitle("2022")
        assertEquals("August 2022, 52 items", spoken())
        // A search that leaves other years only: the months of the newest one, and nothing breaks.
        shown.value = photos(mapOf(2019 to 20, 2021 to 70))
        waitForTitle("2021")
        assertEquals("August 2021, 28 items", spoken())
    }
}
