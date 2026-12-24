package com.luma.gallery.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoLayout
import com.luma.gallery.data.ThemeMode
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Two fingers resize the pictures of a page: what is between them stays there, and the page comes to rest cleanly. */
class ResizedListsTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val columns = mutableIntStateOf(3)
    private val changes = mutableListOf<Int>()
    private var opened = 0
    private val day = 86_400_000L

    /** Coloured pictures with their number on them, a month for every 25. */
    private fun photos(count: Int = 240): List<Photo> {
        val directory = File(context.cacheDir, "resized-lists").apply { mkdirs() }
        val files = (0 until 24).map { index ->
            val width = if (index % 3 == 0) 200 else 300
            val height = if (index % 3 == 1) 200 else 300
            File(directory, "$index.png").also { file ->
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).apply {
                    drawColor(Color.HSVToColor(floatArrayOf(index * 15f, .55f, .85f)))
                    drawText("$index", 60f, 170f, Paint().apply { textSize = 110f; color = Color.WHITE; isAntiAlias = true })
                }
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Triple(file, width, height)
            }.let { Triple(it, width, height) }
        }
        return (0 until count).map { index ->
            val (file, width, height) = files[index % files.size]
            Photo(index.toLong(), Uri.fromFile(file).toString() + "?$index", "Photo $index", "Test", "Test/", 1_790_000_000_000 - (index / 25) * 31 * day, width = width, height = height)
        }
    }

    private fun showPhotos(layout: PhotoLayout = PhotoLayout.GRID, animations: Boolean = true) {
        val photos = photos()
        compose.setContent { GalleryTheme(ThemeMode.LIGHT, animations = animations) { Surface { Box(Modifier.fillMaxSize().testTag("page")) {
            PhotoGrid(photos, emptySet(), { opened++ }, { opened++ }, Modifier.fillMaxSize(), columns = columns.intValue, layout = layout,
                onColumnsChange = { columns.intValue = it; changes += it })
        } } } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("photo-tile-0").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("photo-grid").performScrollToIndex(90)
        compose.waitForIdle()
    }

    private fun showCovers() {
        columns.intValue = 2
        val photos = photos(60)
        compose.setContent { GalleryTheme(ThemeMode.LIGHT) { Surface { Box(Modifier.fillMaxSize().testTag("page")) {
            CoverCollection(photos, key = { it.uri }, CoverArrangement(columns.intValue), "Folders", entry = { CoverEntry("photo-tile-${it.id}", "Folder ${it.id}", it, 12, "12 items") },
                onOpen = { opened++ }, testTag = "photo-grid", onColumnsChange = { columns.intValue = it; changes += it })
        } } } }
        compose.onNodeWithTag("photo-grid").performScrollToIndex(20)
        compose.waitForIdle()
    }

    private fun bounds(id: Int): Rect? = compose.onAllNodesWithTag("photo-tile-$id").fetchSemanticsNodes().singleOrNull()?.boundsInRoot

    private fun tileAt(point: Offset): Int = (0 until 240).first { bounds(it)?.contains(point) == true }

    /** Two fingers around [center], from [from] to [to] pixels away from it; they stay on the screen with [lift] off. */
    private fun pinch(center: Offset, from: Float, to: Float, lift: Boolean = true) {
        compose.onNodeWithTag("page").performTouchInput {
            down(0, center - Offset(from, 0f)); down(1, center + Offset(from, 0f))
            repeat(12) { step ->
                val radius = from + (to - from) * (step + 1) / 12f
                updatePointerTo(0, center - Offset(radius, 0f)); updatePointerTo(1, center + Offset(radius, 0f))
                move(delayMillis = 16)
            }
            if (lift) { up(0); up(1) }
        }
        compose.waitForIdle()
    }

    private fun lift() { compose.onNodeWithTag("page").performTouchInput { up(0); up(1) }; compose.waitForIdle() }

    private fun capture(name: String) {
        android.os.SystemClock.sleep(400)
        compose.waitForIdle()
        val file = File(context.getExternalFilesDir(null), "qa/resize-$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { compose.onNodeWithTag("page").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The picture between the fingers is there again after the step, at the same height. */
    private fun keepsItsPlace(name: String, zoom: List<Pair<Float, Float>>) {
        val center = Offset(620f, 1100f)
        zoom.forEachIndexed { index, (from, to) ->
            val held = tileAt(center)
            pinch(center, from, to, lift = false)
            capture("$name-$index-held")
            lift()
            capture("$name-$index-rest")
            val after = bounds(held)
            assertTrue("$name: picture $held is still there with ${columns.intValue} in a row", after != null)
            assertTrue("$name: picture $held at $after is still at the height of the fingers", after!!.top - 3f <= center.y && after.bottom + 3f >= center.y)
        }
        compose.runOnIdle { assertEquals("Nothing was opened", 0, opened) }
    }

    @Test fun aPhotoStaysBetweenTheFingers() {
        showPhotos()
        keepsItsPlace("grid", listOf(300f to 215f, 200f to 300f, 150f to 420f, 400f to 40f))
        compose.runOnIdle { assertEquals(6, columns.intValue) }
    }

    @Test fun aPhotoStaysBetweenTheFingersInTheMasonry() {
        showPhotos(PhotoLayout.MASONRY)
        keepsItsPlace("masonry", listOf(300f to 215f, 200f to 300f, 150f to 420f, 400f to 40f))
    }

    @Test fun aCoverStaysBetweenTheFingers() {
        showCovers()
        keepsItsPlace("covers", listOf(300f to 215f, 300f to 200f, 150f to 420f))
    }

    /**
     * The margins are free at rest, and the page underneath reaches into them as soon as the pictures get smaller. It
     * has to come softly: at one stroke, it is seen as a flash. The fingers go so slowly here that nothing else moves
     * much from one look to the next.
     */
    private fun nothingFlashesAtTheSides(name: String) {
        val center = Offset(620f, 1100f)
        val frames = mutableListOf<IntArray>()
        fun look() {
            compose.waitForIdle()
            val shot = compose.onNodeWithTag("page").captureToImage().asAndroidBitmap()
            // Every 8th point down both margins, below the bar with the numbers.
            frames += listOf(12, shot.width - 13).flatMap { x -> (260 until shot.height step 8).map { y -> shot.getPixel(x, y) } }.toIntArray()
        }
        compose.onNodeWithTag("page").performTouchInput { down(0, center - Offset(300f, 0f)); down(1, center + Offset(300f, 0f)) }
        look()
        repeat(40) { step ->
            val radius = 300f - (step + 1) * .75f
            compose.onNodeWithTag("page").performTouchInput {
                updatePointerTo(0, center - Offset(radius, 0f)); updatePointerTo(1, center + Offset(radius, 0f)); move(delayMillis = 16)
            }
            look()
        }
        capture("$name-sides")
        lift()
        fun apart(one: Int, other: Int) = maxOf(abs(Color.red(one) - Color.red(other)), abs(Color.green(one) - Color.green(other)), abs(Color.blue(one) - Color.blue(other)))
        val jumps = frames.zipWithNext { one, other -> one.indices.sumOf { apart(one[it], other[it]) } / one.size }
        android.util.Log.i("ResizedListsTest", "$name $jumps")
        assertTrue("$name: the margins do change, or nothing was looked at: $jumps", jumps.sum() > 10)
        assertTrue("$name: they change by a little at a time: $jumps", jumps.max() < 15)
    }

    @Test fun nothingFlashesAtTheSidesOfPhotos() { showPhotos(); nothingFlashesAtTheSides("grid") }

    @Test fun nothingFlashesAtTheSidesOfTheMasonry() { showPhotos(PhotoLayout.MASONRY); nothingFlashesAtTheSides("masonry") }

    @Test fun nothingFlashesAtTheSidesOfCovers() { showCovers(); nothingFlashesAtTheSides("covers") }

    @Test fun aSmallMovementGoesBackAndChangesNothing() {
        showPhotos()
        val before = tileAt(Offset(500f, 900f)).let { it to bounds(it)!! }
        pinch(Offset(500f, 900f), 300f, 280f)
        compose.runOnIdle { assertEquals(3, columns.intValue); assertTrue(changes.isEmpty()) }
        assertEquals("The page is where it was", before.second, bounds(before.first))
    }

    @Test fun thereIsOneListForAScreenReaderAndTheNumbersComeAndGo() {
        showPhotos()
        pinch(Offset(500f, 900f), 300f, 262f, lift = false)
        compose.onAllNodesWithTag("photo-grid").assertCountEquals(1)
        assertTrue("No photo is there twice", (80..110).all { compose.onAllNodesWithTag("photo-tile-$it").fetchSemanticsNodes().size <= 1 })
        lift()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onAllNodesWithTag("photo-grid").assertCountEquals(1)
        compose.onNodeWithTag("photo-grid").performTouchInput { click(center) }
        compose.runOnIdle { assertEquals("A tap opens a photo again", 1, opened) }
    }

    @Test fun aFingerThatComesBackAtOnceFindsThePageAtRest() {
        showPhotos()
        compose.mainClock.autoAdvance = false
        val center = Offset(500f, 900f)
        compose.onNodeWithTag("page").performTouchInput {
            down(0, center - Offset(300f, 0f)); down(1, center + Offset(300f, 0f))
            repeat(12) { step ->
                val radius = 300f - (step + 1) * 7f
                updatePointerTo(0, center - Offset(radius, 0f)); updatePointerTo(1, center + Offset(radius, 0f)); move(16)
            }
            up(0); up(1)
        }
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithTag("page").performTouchInput { down(center); up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(4, columns.intValue) }
        val width = bounds(tileAt(center))!!.width
        assertEquals("Photos have the size of four in a row", (compose.onNodeWithTag("page").fetchSemanticsNode().size.width - with(compose.density) { 24.dp.toPx() + 15.dp.toPx() }) / 4, width, 2f)
    }

    @Test fun withAnimationsOffTheNumberChangesAtOnce() {
        showPhotos(animations = false)
        pinch(Offset(500f, 900f), 300f, 230f, lift = false)
        compose.runOnIdle { assertEquals("The step comes while the fingers are down", 4, columns.intValue) }
        compose.onAllNodesWithTag("photo-grid").assertCountEquals(1)
        lift()
    }

    @Test fun thePageIsWhereItWasAfterTheScreenIsRebuilt() {
        val restoration = StateRestorationTester(compose)
        val photos = photos()
        restoration.setContent { GalleryTheme(ThemeMode.LIGHT) { Box(Modifier.fillMaxSize().testTag("page")) {
            PhotoGrid(photos, emptySet(), {}, {}, Modifier.fillMaxSize(), groupByMonth = false, columns = columns.intValue, onColumnsChange = { columns.intValue = it })
        } } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("photo-tile-0").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("photo-grid").performScrollToIndex(90)
        pinch(Offset(500f, 900f), 300f, 215f)
        val shown = (0 until 240).first { bounds(it) != null }
        val before = bounds(shown)!!
        restoration.emulateSavedInstanceStateRestore()
        compose.waitUntil(10_000) { bounds(shown) != null }
        assertTrue(abs(before.top - bounds(shown)!!.top) < 2f)
    }
}
