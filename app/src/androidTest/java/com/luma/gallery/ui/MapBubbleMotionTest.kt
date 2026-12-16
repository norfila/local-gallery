package com.luma.gallery.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.luma.gallery.data.Photo
import com.luma.gallery.data.ThemeMode
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.geojson.Point

/**
 * The bubbles on the real online map as the zoom passes the step at which two places stop sharing one: with Animations
 * on they fly apart and, zooming out again, together; with it off they change at once.
 */
class MapBubbleMotionTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    // Three photos at one place in Berlin and two some 2 km east of it: one bubble up to zoom 11, two from there on.
    private val west = 13.405
    private val east = 13.435
    private val photos = (1..5).map {
        Photo(
            id = it.toLong(), uri = "content://com.luma.gallery.test/bubble/$it", name = "bubble-$it.jpg", folder = "Map test",
            folderKey = "map-test/", dateTaken = 0, latitude = 52.52, longitude = if (it <= 3) west else east, metadataLoaded = true,
        )
    }

    /** A bubble as the map has drawn it. */
    private class Seen(val label: String, val size: Float, val clear: Float, val longitude: Double)

    @Test fun aBubbleSplitsIntoBubblesThatFlyApartAndTheyFlyTogetherToMerge() {
        compose.setContent { GalleryTheme(ThemeMode.LIGHT) { PhotoMapScreen(photos, true, {}, {}, onlineMap = true, onOnlineMapChange = {}) } }
        awaitRenderedMap()
        zoomTo(10.5)
        await("one bubble of five") { it.size == 1 && it[0].label == "5" && it[0].size == 1f }

        // Zooming in past 11, with the clock held halfway through the split.
        compose.mainClock.autoAdvance = false
        zoomTo(11.3)
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.mainClock.advanceTimeBy(BubbleSplitMillis / 2L)
        val apart = awaitSettled("two bubbles under way from the one that split") { seen ->
            seen.size == 2 && seen.all { it.clear == 1f && it.size > .6f && it.size < 1f }
        }
        assertEquals(setOf("3", "2"), apart.map { it.label }.toSet())
        val under = abs(apart[0].longitude - apart[1].longitude)
        assertTrue("Halfway they are most of the way apart, not all of it: $under of ${east - west}", under > .02 && under < .029)
        capture("bubbles-splitting")
        compose.mainClock.autoAdvance = true
        val split = await("two bubbles at rest") { seen -> seen.size == 2 && seen.all { it.clear == 1f && it.size == 1f } }
        assertEquals(setOf("3", "2"), split.map { it.label }.toSet())
        assertEquals(east - west, abs(split[0].longitude - split[1].longitude), .002)
        capture("bubbles-split")

        // Zooming out again, held halfway through their flight together.
        compose.mainClock.autoAdvance = false
        zoomTo(10.7)
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.mainClock.advanceTimeBy(BubbleMergeMillis / 2L)
        val together = awaitSettled("two bubbles under way to the one taking them in") { seen ->
            seen.size == 2 && seen.all { it.clear == 1f && it.size > .6f && it.size < 1f }
        }
        assertEquals(setOf("3", "2"), together.map { it.label }.toSet())
        val left = abs(together[0].longitude - together[1].longitude)
        assertTrue("Halfway they have set off but are not there: $left of ${east - west}", left > .015 && left < .029)
        capture("bubbles-merging")
        compose.mainClock.autoAdvance = true
        await("one bubble of five again") { it.size == 1 && it[0].label == "5" && it[0].size == 1f && it[0].clear == 1f }
    }

    @Test fun withAnimationsOffBubblesChangeAtOnce() {
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT, animations = false) { PhotoMapScreen(photos, true, {}, {}, onlineMap = true, onOnlineMapChange = {}) }
        }
        awaitRenderedMap()
        zoomTo(10.5)
        await("one bubble of five") { it.size == 1 && it[0].label == "5" && it[0].size == 1f }
        zoomTo(11.3)
        // Watched closely for a second and a half and at least 30 frames (480 ms of the test's clock, well past a
        // split's 280 ms): never a bubble under way. A slow emulator takes fewer looks in the time, so the frames count.
        val until = SystemClock.uptimeMillis() + 1_500
        var looks = 0
        while (SystemClock.uptimeMillis() < until || looks < 30) {
            val seen = bubblesOnTheMap()
            assertTrue("A bubble under way: ${seen.map { "${it.label} size ${it.size} clear ${it.clear}" }}", seen.all { it.size == 1f && it.clear == 1f })
            looks++
            compose.mainClock.advanceTimeByFrame()
            SystemClock.sleep(10)
        }
        val split = await("two bubbles") { it.size == 2 }
        assertEquals(setOf("3", "2"), split.map { it.label }.toSet())
    }

    /**
     * The map is handed the bubbles around the view, not a whole library's: moved far on, it gets the ones there.
     */
    @Test fun aPlaceFarFromTheViewHasItsBubbleOnceTheMapIsMovedThere() {
        // Potsdam, some 25 km and many views away at this zoom.
        val far = Photo(
            id = 6, uri = "content://com.luma.gallery.test/bubble/6", name = "bubble-6.jpg", folder = "Map test",
            folderKey = "map-test/", dateTaken = 0, latitude = 52.40, longitude = 13.06, metadataLoaded = true,
        )
        compose.setContent { GalleryTheme(ThemeMode.LIGHT) { PhotoMapScreen(photos + far, true, {}, {}, onlineMap = true, onOnlineMapChange = {}) } }
        awaitRenderedMap()
        zoomTo(12.5)
        // Not the two the whole library starts as, Berlin's five and Potsdam's one.
        await("Berlin's two bubbles") { seen -> seen.map { it.label }.toSet() == setOf("3", "2") && seen.all { it.size == 1f } }
        zoomTo(12.5, LatLng(far.latitude!!, far.longitude!!))
        await("Potsdam's bubble") { seen -> seen.size == 1 && seen[0].size == 1f && seen[0].clear == 1f && abs(seen[0].longitude - far.longitude!!) < .001 }
        // And back again.
        zoomTo(12.5)
        await("Berlin's two bubbles again") { seen -> seen.map { it.label }.toSet() == setOf("3", "2") && seen.all { it.size == 1f } }
    }

    private fun zoomTo(zoom: Double, place: LatLng = LatLng(52.52, (west + east) / 2)) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            resumedMapView().getMapAsync { it.moveCamera(CameraUpdateFactory.newLatLngZoom(place, zoom)) }
        }
    }

    /** The bubbles the map has drawn, each once. */
    private fun bubblesOnTheMap(): List<Seen> {
        var seen = emptyList<Seen>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val mapView = resumedMapView()
            // Ready by now, so this answers at once.
            mapView.getMapAsync { map ->
                seen = map.queryRenderedFeatures(RectF(0f, 0f, mapView.width.toFloat(), mapView.height.toFloat()), "luma-photo-bubbles")
                    .map {
                        Seen(it.getStringProperty("bubble_label"), it.getNumberProperty("bubble_size").toFloat(),
                            it.getNumberProperty("bubble_clear").toFloat(), (it.geometry() as Point).longitude())
                    }
                    .distinctBy { "${it.label} ${it.size} ${it.clear} ${(it.longitude * 1_000).toInt()}" }
            }
        }
        return seen
    }

    /**
     * Waits until the map has drawn what [wanted] describes. The map draws in real time; the app's own clock moves on
     * meanwhile only where the test has not stopped it.
     */
    private fun await(what: String, wanted: (List<Seen>) -> Boolean): List<Seen> {
        val until = SystemClock.uptimeMillis() + 10_000
        var seen = bubblesOnTheMap()
        while (!wanted(seen)) {
            if (SystemClock.uptimeMillis() > until) {
                throw AssertionError("No $what; the map shows ${seen.map { "${it.label} size ${it.size} clear ${it.clear} at ${it.longitude}" }}")
            }
            if (compose.mainClock.autoAdvance) compose.mainClock.advanceTimeByFrame()
            SystemClock.sleep(20)
            seen = bubblesOnTheMap()
        }
        return seen
    }

    /**
     * Like [await], for a moment the test's clock is held at: the map draws a little behind the clock, so the first
     * drawing that passes can be one from just before. Waits until two looks a moment apart show the same bubbles.
     */
    private fun awaitSettled(what: String, wanted: (List<Seen>) -> Boolean): List<Seen> {
        fun key(seen: List<Seen>) = seen.map { "${it.label} ${it.size} ${it.clear} ${it.longitude}" }.sorted()
        val until = SystemClock.uptimeMillis() + 10_000
        var seen = await(what, wanted)
        while (true) {
            SystemClock.sleep(300)
            val again = bubblesOnTheMap()
            if (key(again) == key(seen) && wanted(seen)) return seen
            if (SystemClock.uptimeMillis() > until) return again
            seen = again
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
        // What the map has drawn reaches the screen a moment later.
        SystemClock.sleep(400)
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
