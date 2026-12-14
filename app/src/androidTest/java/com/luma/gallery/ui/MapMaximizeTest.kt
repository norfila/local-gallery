package com.luma.gallery.ui

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.Photo
import com.luma.gallery.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The map moving between its card and the whole screen, in real time and with real touches: the window's own motion and
 * the map drawing itself afresh take the time they take on a device, which a test clock would hide. Uses the online map.
 */
class MapMaximizeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation = instrumentation.uiAutomation
    private val photo = Photo(id = 1, uri = "content://com.luma.gallery.test/map-photo/1", name = "map-pin-test.jpg", folder = "Map test",
        folderKey = "map-test/", dateTaken = 0, latitude = 52.52, longitude = 13.405, metadataLoaded = true)

    /** What the pages of all the app's windows say about themselves, with where each window is on the screen. */
    private fun <T> nodes(read: (List<Pair<SemanticsNode, Offset>>) -> T): T {
        var result: T? = null
        instrumentation.runOnMainSync {
            val found = mutableListOf<Pair<SemanticsNode, Offset>>()
            fun visit(view: View) {
                if (view is ViewRootForTest) {
                    val place = IntArray(2).also(view.rootView::getLocationOnScreen)
                    view.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true).forEach { found += it to Offset(place[0].toFloat(), place[1].toFloat()) }
                }
                if (view is ViewGroup) for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
            WindowInspector.getGlobalWindowViews().forEach(::visit)
            result = read(found)
        }
        @Suppress("UNCHECKED_CAST") return result as T
    }

    private fun tagged(tag: String): Int = nodes { all -> all.count { it.first.config.getOrNull(SemanticsProperties.TestTag) == tag } }

    private fun waitFor(what: String, millis: Long = 10_000, done: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + millis
        while (!done()) {
            assertTrue("Waited for: $what", SystemClock.uptimeMillis() < until)
            SystemClock.sleep(50)
        }
    }

    /** The middle of the button named [label], on the screen. */
    private fun button(label: String): Offset = nodes { all ->
        all.first { label in it.first.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            .let { (node, window) -> node.boundsInWindow.center + window }
    }

    private fun tap(at: Offset) {
        val down = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN to down, MotionEvent.ACTION_UP to down + 40).forEach { (action, time) ->
            SystemClock.sleep((time - SystemClock.uptimeMillis()).coerceAtLeast(0))
            val event = MotionEvent.obtain(down, time, action, at.x, at.y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            automation.injectInputEvent(event, true)
            event.recycle()
        }
    }

    /** Whether the middle of the screen shows nothing: one flat colour, where a map has streets and names. */
    private fun Bitmap.emptyInTheMiddle(): Boolean {
        var low = intArrayOf(255, 255, 255)
        var high = intArrayOf(0, 0, 0)
        for (x in width / 2 - 160..width / 2 + 160 step 8) for (y in height / 2 - 160..height / 2 + 160 step 8) {
            val pixel = getPixel(x, y)
            listOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF).forEachIndexed { channel, value ->
                low[channel] = minOf(low[channel], value)
                high[channel] = maxOf(high[channel], value)
            }
        }
        return (0..2).all { high[it] - low[it] < 12 }
    }

    /** Photographs the screen as fast as it can for [millis] while [action] runs; when the middle was empty, and of how many. */
    private fun emptyMomentsDuring(millis: Long, action: () -> Unit): Pair<List<Long>, Int> {
        val empty = mutableListOf<Long>()
        var taken = 0
        val camera = Thread {
            val start = SystemClock.uptimeMillis()
            while (SystemClock.uptimeMillis() - start < millis) {
                val at = SystemClock.uptimeMillis() - start
                val shot = automation.takeScreenshot()
                if (shot.emptyInTheMiddle()) empty += at
                shot.recycle()
                taken++
            }
        }.apply { start() }
        SystemClock.sleep(100)
        action()
        camera.join()
        return empty to taken
    }

    /**
     * The map draws itself afresh in the place it moves to and is empty until it has. A picture of it stands in
     * meanwhile, so neither the card nor the whole screen is seen without a map, and the picture goes once the map is
     * back.
     */
    @Test fun theMapIsNeverSeenEmptyWhileItIsMaximizedAndRestored() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    GalleryTheme(ThemeMode.LIGHT) {
                        Box(Modifier.fillMaxWidth().height(880.dp).padding(top = 96.dp)) {
                            PhotoMapScreen(listOf(photo), true, {}, {}, onlineMap = true, onOnlineMapChange = {},
                                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 102.dp))
                        }
                    }
                }
            }
            waitFor("the map to be drawn", 35_000) {
                nodes { all -> all.any { it.first.config.getOrNull(SemanticsProperties.StateDescription) == "Map ready" } }
            }
            SystemClock.sleep(1_000)

            val (opening, openingShots) = emptyMomentsDuring(1_200) { tap(button("Maximize map")) }
            assertTrue("Photographed often enough while maximizing: $openingShots", openingShots >= 15)
            assertEquals("Maximizing, the middle of the map is never empty (milliseconds it was)", emptyList<Long>(), opening)
            waitFor("the full-screen map") { tagged("full-screen-map") == 1 }
            waitFor("the picture to go once the map is drawn") { tagged("map-still") == 0 }

            val (closing, closingShots) = emptyMomentsDuring(1_200) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK) }
            assertTrue("Photographed often enough while restoring: $closingShots", closingShots >= 15)
            assertEquals("Restoring with Back, the middle of the map is never empty (milliseconds it was)", emptyList<Long>(), closing)
            waitFor("the card to be back") { tagged("full-screen-map") == 0 && tagged("photo-map") == 1 }
            waitFor("the picture to go once the map is drawn") { tagged("map-still") == 0 }

            // And with the button, as it was maximized.
            tap(button("Maximize map"))
            waitFor("the full-screen map") { tagged("full-screen-map") == 1 && tagged("map-still") == 0 }
            SystemClock.sleep(600)
            val (restoring, _) = emptyMomentsDuring(1_200) { tap(button("Restore map")) }
            assertEquals("Restoring with the button, the middle of the map is never empty (milliseconds it was)", emptyList<Long>(), restoring)
            waitFor("the card to be back") { tagged("full-screen-map") == 0 && tagged("map-still") == 0 }
        }
    }
}
