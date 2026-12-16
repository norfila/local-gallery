package com.luma.gallery.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.luma.gallery.R
import com.luma.gallery.data.Photo
import com.luma.gallery.data.ThemeMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/** The count line of the sheet of a place with one photo. */
private const val PLACE_OF_ONE = "1 photo around this location"

/** Uses native online maps, including a real satellite tile, and checks that their photo bubbles work. */
class MapStylesUiTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var previousStyle: String? = null
    private val photo = Photo(
        id = 1,
        uri = "content://com.luma.gallery.test/map-photo/1",
        name = "map-pin-test.jpg",
        folder = "Map test",
        folderKey = "map-test/",
        dateTaken = 0,
        latitude = 52.52,
        longitude = 13.405,
        metadataLoaded = true,
    )

    @Before fun resetMapChoice() {
        val prefs = context.getSharedPreferences("luma-map", Context.MODE_PRIVATE)
        previousStyle = prefs.getString("basemap", null)
        prefs.edit().remove("basemap").commit()
    }

    @After fun restoreMapChoice() {
        val editor = context.getSharedPreferences("luma-map", Context.MODE_PRIVATE).edit()
        previousStyle?.let { editor.putString("basemap", it) } ?: editor.remove("basemap")
        editor.commit()
    }

    @Test fun shieldButtonExplainsTheMapAndTurnsItOff() {
        val choice = AtomicReference<Boolean?>(null)
        compose.setContent { GalleryTheme(ThemeMode.LIGHT) { PhotoMapScreen(listOf(photo), true, {}, {}, onlineMap = true, onOnlineMapChange = { choice.set(it) }) } }
        // The question before loading already explained the map, so the note no longer opens by itself.
        compose.onNodeWithTag("map-privacy-note").assertDoesNotExist()
        openCreditsFromTheirButton()
        compose.onNodeWithTag("map-privacy-info").performClick()
        compose.onNodeWithTag("map-privacy-note").assertExists()
        compose.onNodeWithText("Your places and the map").assertExists()
        compose.onNodeWithText("Got it").performClick()
        compose.onNodeWithTag("map-privacy-note").assertDoesNotExist()
        openCreditsFromTheirButton()
        compose.onNodeWithTag("map-privacy-info").performClick()
        compose.onNodeWithText("Turn off online map").performClick()
        assertEquals(false, choice.get())
    }

    @Test fun simpleAndSatelliteKeepTheSinglePhotoBubbleInteractive() {
        val openedPhoto = AtomicReference<String?>(null)
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                PhotoMapScreen(
                    photos = listOf(photo),
                    hasLocationPermission = true,
                    onRequestLocationPermission = {},
                    onPhotoClick = { openedPhoto.set(it.uri) },
                    onlineMap = true,
                    onOnlineMapChange = {},
                )
            }
        }
        compose.onNodeWithText("Your photo atlas").assertDoesNotExist()
        compose.onNodeWithTag("map-kind").performClick()
        compose.onNodeWithTag("map-style-simple").assertIsSelected()
        androidx.test.espresso.Espresso.pressBack()
        awaitRenderedMap()
        compose.waitUntil("a count on the single photo's bubble", 10_000) { countShownAtCenter() }
        capture("map-simple-light")
        openSinglePhotoFromItsBubble(openedPhoto)

        compose.onNodeWithTag("map-kind").performClick()
        // The button grows into the card of map types; a choice shows as chosen for a moment, then the card closes.
        compose.onNodeWithTag("map-kind-menu").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close map type").assertExists()
        compose.onNodeWithTag("map-style-satellite").performClick()
        compose.onNodeWithTag("map-kind-menu").assertDoesNotExist()
        compose.onNodeWithContentDescription("Map type").assertExists()
        compose.onNodeWithTag("map-kind").performClick()
        compose.onNodeWithTag("map-style-satellite").assertIsSelected()
        capture("map-kind-card-light")
        // Its cross closes it again.
        compose.onNodeWithTag("map-kind").performClick()
        compose.onNodeWithTag("map-kind-menu").assertDoesNotExist()
        awaitRenderedMap()
        showCredits()
        compose.onNodeWithText(SATELLITE_CREDIT).assertExists()
        compose.onNodeWithText(SATELLITE_DATA_CREDIT).assertExists()
        compose.onNodeWithTag("map-credits-close").performClick()
        compose.onNodeWithContentDescription("Show 1 photo on the map").assertExists()
        compose.waitUntil("a count on the single photo's bubble", 10_000) { countShownAtCenter() }
        capture("map-satellite-light")
        openSinglePhotoFromItsBubble(openedPhoto)
    }

    @Test fun creditsShowFirstThenFoldIntoTheirButtonAndStayWhenOpenedAgain() {
        compose.setContent { GalleryTheme(ThemeMode.LIGHT) { PhotoMapScreen(listOf(photo), true, {}, {}, onlineMap = true, onOnlineMapChange = {}) } }
        // Shown while the map loads, folded five seconds after it has; shown by themselves, only the credits.
        compose.onNodeWithText("© OpenStreetMap").assertExists()
        compose.onNodeWithTag("map-privacy-info").assertDoesNotExist()
        awaitRenderedMap()
        // Five seconds on the test clock, which does not move by itself while nothing on screen moves.
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitUntil("the credits folded into their button", 15_000) {
            compose.onAllNodesWithTag("map-credits-button").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("map-credits").assertDoesNotExist()
        capture("map-credits-folded")
        // Opened again, they grow out of the (i), which keeps its place, and stay until closed.
        val folded = compose.onNodeWithTag("map-credits-button").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("map-credits-button").performClick()
        compose.mainClock.advanceTimeBy(8_000)
        capture("map-credits-open")
        // The open card starts at the (i)'s corner, the (i) in its bottom start.
        val opened = compose.onNodeWithTag("map-credits").fetchSemanticsNode().boundsInRoot
        assertEquals("the (i) keeps its corner", folded.left, opened.left, 1f)
        assertEquals("the (i) keeps its corner", folded.bottom, opened.bottom, 1f)
        compose.onNodeWithText("© OpenStreetMap").assertExists()
        // The line on photo locations sits level with the (i), whose middle it shares.
        val info = compose.onNodeWithTag("map-credits-info-close").fetchSemanticsNode().boundsInRoot
        val privacy = compose.onNodeWithTag("map-privacy-info").fetchSemanticsNode().boundsInRoot
        assertEquals("level with the (i)", info.center.y, privacy.center.y, 1f)
        // The map-type menu holds only the map types: the link is the one in the credits.
        compose.onNodeWithTag("map-kind").performClick()
        assertEquals(1, compose.onAllNodesWithText("Map & privacy").fetchSemanticsNodes().size)
        androidx.test.espresso.Espresso.pressBack()
        // The (i) closes them as well as their cross, and opens them again.
        compose.onNodeWithTag("map-credits-info-close").performClick()
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithTag("map-credits").assertDoesNotExist()
        compose.onNodeWithTag("map-credits-button").performClick()
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithTag("map-credits-close").performClick()
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithTag("map-credits").assertDoesNotExist()
    }

    /** Opens the credits from their (i) button, folding them first if they show by themselves. */
    private fun openCreditsFromTheirButton() {
        if (compose.onAllNodesWithTag("map-credits-close").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithTag("map-credits-close").performClick()
        compose.onNodeWithTag("map-credits-button").performClick()
    }

    /** Opens the credits when they have folded into their button. */
    private fun showCredits() {
        if (compose.onAllNodesWithTag("map-credits-button").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithTag("map-credits-button").performClick()
        }
    }

    /**
     * A tap on the single photo's bubble in the middle of the map shows the photo in the place's sheet rather than
     * opening it; a tap there opens it. The sheet is closed again afterwards.
     */
    private fun openSinglePhotoFromItsBubble(openedPhoto: AtomicReference<String?>) {
        openedPhoto.set(null)
        compose.onNodeWithTag("photo-map").performTouchInput { click(center) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText(PLACE_OF_ONE).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("The bubble opened the photo instead of the place's sheet", null, openedPhoto.get())
        compose.onNodeWithContentDescription(photo.name).performClick()
        compose.waitUntil(5_000) { openedPhoto.get() == photo.uri }
        compose.onNodeWithContentDescription("Close photos at this place").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(PLACE_OF_ONE).fetchSemanticsNodes().isEmpty() }
    }

    /** Whether the photo bubble in the middle of the map, a single photo's, shows a count. */
    private fun countShownAtCenter(): Boolean {
        var shown = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val mapView = resumedMapView()
            // Ready by now, so this answers at once.
            mapView.getMapAsync { map ->
                val radius = 20 * mapView.resources.displayMetrics.density
                val x = mapView.width / 2f
                val y = mapView.height / 2f
                shown = map.queryRenderedFeatures(RectF(x - radius, y - radius, x + radius, y + radius), "luma-photo-counts")
                    .any { it.hasProperty("photo_uri") }
            }
        }
        return shown
    }

    @Test fun selectedStyleSurvivesLeavingTheMap() {
        val showMap = mutableStateOf(true)
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                if (showMap.value) {
                    PhotoMapScreen(listOf(photo), true, {}, {}, onlineMap = true, onOnlineMapChange = {})
                }
            }
        }
        compose.onNodeWithTag("map-kind").performClick()
        compose.onNodeWithTag("map-style-satellite").performClick()
        compose.runOnIdle { showMap.value = false }
        compose.waitForIdle()
        compose.runOnIdle { showMap.value = true }
        compose.onNodeWithTag("map-kind").performClick()
        compose.onNodeWithTag("map-style-satellite").assertIsSelected()
    }

    @Test fun maximizeRetainsCameraAndInteractivePhotoBubbleThenBackRestoresEmbeddedMap() {
        val openedPhoto = AtomicReference<String?>(null)
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                Box(Modifier.fillMaxWidth().height(460.dp)) {
                    PhotoMapScreen(listOf(photo), true, {}, { openedPhoto.set(it.uri) }, onlineMap = true, onOnlineMapChange = {},
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 102.dp))
                }
            }
        }
        awaitRenderedMap()
        val embeddedHeight = compose.onNodeWithTag("photo-map").fetchSemanticsNode().boundsInRoot.height
        val nativeMap = AtomicReference<MapLibreMap>()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            fun findMap(view: View): MapView? {
                if (view is MapView) return view
                if (view is ViewGroup) for (index in 0 until view.childCount) {
                    findMap(view.getChildAt(index))?.let { return it }
                }
                return null
            }
            val mapView = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .firstNotNullOf { findMap(it.window.decorView) }
            mapView.getMapAsync {
                it.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(52.522, 13.410), 14.0))
                nativeMap.set(it)
            }
        }
        compose.waitUntil(5_000) { nativeMap.get() != null }
        compose.onNodeWithContentDescription("Maximize map").performClick()
        compose.onNodeWithTag("full-screen-map").assertIsDisplayed()
        compose.onNodeWithContentDescription("Restore map").assertIsDisplayed()
        compose.waitForIdle()
        SystemClock.sleep(450)
        val fullHeight = compose.onNodeWithTag("photo-map").fetchSemanticsNode().boundsInRoot.height
        assertTrue("A maximized map must leave the small embedded viewport", fullHeight > embeddedHeight)
        val mapBounds = compose.onNodeWithTag("photo-map").fetchSemanticsNode().boundsInRoot
        val windowBounds = compose.onNodeWithTag("full-screen-map").fetchSemanticsNode().boundsInRoot
        assertEquals("Embedded navigation spacing must not shrink the full-screen map", windowBounds, mapBounds)
        instrumentation.runOnMainSync {
            val camera = nativeMap.get().cameraPosition
            assertEquals(52.522, camera.target!!.latitude, 0.00001)
            assertEquals(13.410, camera.target!!.longitude, 0.00001)
            assertEquals(14.0, camera.zoom, 0.01)
            nativeMap.get().moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(photo.latitude!!, photo.longitude!!), 14.0))
        }
        // Over the full-screen map the bubble shows the place's sheet; Back closes the sheet, then restores the map.
        compose.onNodeWithTag("photo-map").performTouchInput { click(center) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText(PLACE_OF_ONE).fetchSemanticsNodes().isNotEmpty() }
        capture("map-maximized")
        compose.onNodeWithContentDescription(photo.name).performClick()
        compose.waitUntil(5_000) { openedPhoto.get() == photo.uri }
        Espresso.pressBack()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(PLACE_OF_ONE).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("full-screen-map").assertIsDisplayed()
        Espresso.pressBack()
        compose.onNodeWithTag("full-screen-map").assertDoesNotExist()
        compose.onNodeWithContentDescription("Maximize map").assertIsDisplayed()
        instrumentation.runOnMainSync {
            assertEquals(14.0, nativeMap.get().cameraPosition.zoom, 0.01)
        }
    }

    /**
     * Maximized, what is seen of the map widens from the card to the whole window while the map itself keeps its size
     * and place; with Animations switched off it is there at once.
     */
    @Test fun theMaximizedMapWidensInPlaceUnlessAnimationsAreSwitchedOff() {
        val animations = mutableStateOf(true)
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalAnimations provides animations.value) {
                    Box(Modifier.fillMaxWidth().height(460.dp)) {
                        PhotoMapScreen(listOf(photo), true, {}, {}, onlineMap = true, onOnlineMapChange = {},
                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 102.dp))
                    }
                }
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fun mapSize(): Pair<Int, Int> { var size = 0 to 0; instrumentation.runOnMainSync { resumedMapView().let { size = it.width to it.height } }; return size }
        fun seen() = compose.onNodeWithTag("photo-map").fetchSemanticsNode().boundsInRoot
        val card = seen()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val laidOut = mapSize()
        assertEquals("The map is laid out at the window's size, also as a card", root.width.roundToInt() to root.height.roundToInt(), laidOut)

        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Maximize map").performClick()
        compose.mainClock.advanceTimeBy(160)
        val halfway = seen()
        assertTrue("Halfway it is wider than the card ($card, $halfway)", halfway.width > card.width + 1 && halfway.height > card.height + 1)
        assertTrue("Halfway it is not yet the whole window ($halfway, $root)", halfway.height < root.height - 1)
        compose.mainClock.advanceTimeBy(600)
        assertEquals("Widened to the whole window", root, seen())
        compose.mainClock.autoAdvance = true
        assertEquals("The map itself kept its size", laidOut, mapSize())
        compose.onNodeWithContentDescription("Restore map").performClick()
        compose.waitForIdle()
        assertEquals("Back to the card", card, seen())
        compose.onNodeWithTag("full-screen-map").assertDoesNotExist()

        animations.value = false
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Maximize map").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        assertEquals("Switched off, it is there at once", root, seen())
        compose.mainClock.autoAdvance = true
        compose.onNodeWithContentDescription("Restore map").performClick()
    }

    /**
     * Put away while another page is shown, the map is kept: it is not drawn or touched meanwhile, and back on its page
     * it is the same map, ready at once and where it was left, without loading again.
     */
    @Test fun aMapPutAwayComesBackAtOnceWhereItWasLeft() {
        val shown = mutableStateOf(true)
        val otherPage = Color(0xFF12B34A)
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                Column(Modifier.fillMaxSize()) {
                    if (!shown.value) Box(Modifier.fillMaxWidth().weight(1f).background(otherPage))
                    PhotoMapScreen(listOf(photo), true, {}, {}, onlineMap = true, onOnlineMapChange = {},
                        modifier = if (shown.value) Modifier.weight(1f) else Modifier.height(0.dp), shown = shown.value)
                }
            }
        }
        awaitRenderedMap()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val first = AtomicReference<MapView>()
        instrumentation.runOnMainSync {
            first.set(resumedMapView())
            first.get().getMapAsync { it.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(48.137, 11.575), 9.0)) }
        }
        compose.waitForIdle()

        shown.value = false
        compose.waitForIdle()
        compose.onAllNodesWithTag("photo-map").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Maximize map").assertCountEquals(0)
        val screenshot = instrumentation.uiAutomation.takeScreenshot()
        try {
            val middle = screenshot.getPixel(screenshot.width / 2, screenshot.height / 2)
            assertEquals("The other page shows, not the map", otherPage.toArgb(), middle)
        } finally {
            screenshot.recycle()
        }

        shown.value = true
        compose.waitForIdle()
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Map ready")).assertCountEquals(1)
        instrumentation.runOnMainSync {
            assertSame("The same map comes back", first.get(), resumedMapView())
            first.get().getMapAsync {
                val camera = it.cameraPosition
                assertEquals(48.137, camera.target!!.latitude, 0.0001)
                assertEquals(11.575, camera.target!!.longitude, 0.0001)
                assertEquals(9.0, camera.zoom, 0.01)
            }
        }
        compose.onNodeWithTag("photo-map").assertIsDisplayed()
    }

    @Test fun aPlaceOpensItsOwnPhotosAndStaysOpenBeneathTheViewer() {
        // Thirty photos in one spot: one bubble, more than the place's sheet shows at once. A tablet's sheet shows
        // more in a row, so it gets ninety, or the last would be laid out from the start.
        val tablet = context.resources.configuration.smallestScreenWidthDp >= 600
        val count = if (tablet) 90 else 30
        val place = (1..count).map {
            photo.copy(id = it.toLong(), uri = "content://com.luma.gallery.test/map-place/$it", name = "place-$it.jpg")
        }
        val opened = AtomicReference<Pair<Photo, List<Photo>>?>(null)
        val viewing = mutableStateOf<String?>(null)
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT) {
                PhotoMapScreen(place, true, {}, {}, onlineMap = true, onOnlineMapChange = {},
                    onPhotoGroupClick = { photo, group -> opened.set(photo to group) }, viewerPhotoUri = viewing.value)
            }
        }
        awaitRenderedMap()
        compose.onNodeWithTag("photo-map").performTouchInput { click(center) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("$count photos around this location").fetchSemanticsNodes().isNotEmpty() }

        compose.onAllNodesWithContentDescription("place-", substring = true).onFirst().performClick()
        compose.waitUntil(5_000) { opened.get() != null }
        val (first, group) = opened.get()!!
        assertEquals("The viewer pages through this place only", place.map { it.uri }.toSet(), group.map { it.uri }.toSet())
        assertEquals(first.uri, group.first().uri)

        // The viewer opens on top; the sheet stays beneath it and shows the photo paged to when the viewer closes.
        // First one the grid has laid out but the screen cuts off: the sheet opens at half height, so the lower part
        // of the grid lies below the screen's edge.
        fun wholeOnScreen(name: String) = compose.onAllNodesWithContentDescription(name).fetchSemanticsNodes().singleOrNull()
            ?.let { it.boundsInWindow.height >= it.size.height - 1f } ?: false
        val cutOff = group.firstOrNull {
            compose.onAllNodesWithContentDescription(it.name).fetchSemanticsNodes().isNotEmpty() && !wholeOnScreen(it.name)
        } ?: error("Every photo the grid laid out is whole on screen")
        compose.runOnIdle { viewing.value = cutOff.uri }
        compose.waitForIdle()
        assertTrue("The photo paged to (${cutOff.name}) is not whole on screen", wholeOnScreen(cutOff.name))
        // Then one the grid has not laid out at all. It is in the last row, which no scrolling lifts above the screen's
        // edge at half height: in view, but not necessarily whole.
        val last = group.last()
        compose.onNodeWithContentDescription(last.name).assertDoesNotExist()
        compose.runOnIdle { viewing.value = last.uri }
        compose.onNodeWithContentDescription(last.name).assertIsDisplayed()
        compose.runOnIdle { viewing.value = null }
        compose.onNodeWithText("$count photos around this location").assertIsDisplayed()
        compose.onNodeWithContentDescription(last.name).assertIsDisplayed()
    }

    /** Once the map is turned, the compass shows below the full-screen button, centred on it and no wider. */
    @Test fun compassSitsBelowTheFullScreenButtonWithinItsWidth() {
        compose.setContent { GalleryTheme(ThemeMode.LIGHT) { PhotoMapScreen(listOf(photo), true, {}, {}, onlineMap = true, onOnlineMapChange = {}) } }
        awaitRenderedMap()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val compass = AtomicReference<View>()
        instrumentation.runOnMainSync {
            val mapView = resumedMapView()
            compass.set(mapView.findViewWithTag("compassView"))
            mapView.getMapAsync { it.moveCamera(CameraUpdateFactory.bearingTo(45.0)) }
        }
        compose.waitUntil(5_000) {
            var shown = false
            instrumentation.runOnMainSync { compass.get().let { shown = it.isShown && it.width > 0 && it.alpha > 0.99f } }
            shown
        }
        capture("map-compass")
        val button = compose.onNodeWithTag("map-maximize").fetchSemanticsNode().boundsInWindow
        instrumentation.runOnMainSync {
            val view = compass.get()
            // Where it is laid out: the turned compass's own corner has turned with it.
            val at = IntArray(2).also((view.parent as View)::getLocationInWindow).let { intArrayOf(it[0] + view.left, it[1] + view.top) }
            val density = view.resources.displayMetrics.density
            val measured = "compass ${at[0]}..${at[0] + view.width} x ${at[1]}, button $button"
            assertEquals("Compass size ($measured)", 36 * density, view.width.toFloat(), 1.5f)
            assertTrue("The compass reaches past the button's left edge ($measured)", at[0] >= button.left - 1)
            assertTrue("The compass reaches past the button's right edge ($measured)", at[0] + view.width <= button.right + 1)
            assertEquals("The compass is not centred on the button ($measured)", button.center.x, at[0] + view.width / 2f, 1.5f)
            assertTrue("The compass overlaps the button ($measured)", at[1] >= button.bottom)
        }
    }

    private fun resumedMapView(): MapView {
        fun findMap(view: View): MapView? {
            if (view is MapView) return view
            if (view is ViewGroup) for (index in 0 until view.childCount) {
                findMap(view.getChildAt(index))?.let { return it }
            }
            return null
        }
        return ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            .firstNotNullOf { findMap(it.window.decorView) }
    }

    private fun awaitRenderedMap() {
        compose.waitUntil(35_000) {
            compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Map ready"))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val output = File(context.getExternalFilesDir(null), "qa/$name.png")
        output.parentFile!!.mkdirs()
        try {
            output.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            screenshot.recycle()
        }
    }
}
