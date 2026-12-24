package com.luma.gallery.ui

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.ExternalPhotoReader
import com.luma.gallery.data.ExternalPhotoRequest
import com.luma.gallery.data.Photo
import com.luma.gallery.data.ThemeMode
import com.luma.gallery.data.VideoMetadataReader
import com.luma.gallery.video.CountingVideo
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The window for cutting a video: the ends of the strip, what is played, and saving. */
class VideoCutterTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val created = mutableListOf<Uri>()
    private var saved: Pair<Uri, PhotoSaved>? = null
    private var dismissed = false

    @Before fun allowed() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_MEDIA_LOCATION)
    }

    @After fun cleanUp() {
        created.forEach { runCatching { context.contentResolver.delete(it, null, null) } }
        if (Build.VERSION.SDK_INT >= 30) CountingVideo.emptyBin(context)
    }

    @Test fun anEndIsDraggedSteppedAndTakenBack() {
        open(seconds = 6)
        compose.onNodeWithTag("cut-save").assertIsNotEnabled()
        compose.onNodeWithTag("cut-hint", useUnmergedTree = true).assertTextEquals("Drag the ends to cut")
        val whole = millis("cut-end")
        drag("cut-start", .5f)
        val start = millis("cut-start")
        assertTrue("$start", start in 2_600..3_400)
        assertEquals(whole, millis("cut-end"))
        compose.onNodeWithTag("cut-hint", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("cut-save").assertIsEnabled()
        compose.onNodeWithTag("cut-start-later").performClick()
        assertEquals(((start + 50) / 100 + 1) * 100, millis("cut-start"))
        compose.onNodeWithTag("cut-undo").performClick()
        assertEquals(start, millis("cut-start"))
        compose.onNodeWithTag("cut-undo").performClick()
        assertEquals(0L, millis("cut-start"))
        compose.onNodeWithTag("cut-save").assertIsNotEnabled()
        compose.onNodeWithTag("cut-redo").performClick()
        assertEquals(start, millis("cut-start"))
        // The other end stops a second away from it.
        drag("cut-end", -2f)
        assertEquals(start + 1_000, millis("cut-end"))
        // As TalkBack does it.
        compose.onNodeWithTag("cut-end").performSemanticsAction(SemanticsActions.SetProgress) { it(5_000f) }
        assertEquals(5_000L, millis("cut-end"))
    }

    @Test fun theWindowShowsThePictureWhereAnUprightVideoWillBegin() = showsTheChosenPicture(rotation = 90)
    @Test fun theWindowShowsThePictureWhereAWideVideoWillBegin() = showsTheChosenPicture(rotation = 0)

    private fun showsTheChosenPicture(rotation: Int) {
        open(seconds = 6, rotation)
        shows(0, rotation)
        val strip = compose.onNodeWithTag("cut-strip")
        val from = compose.onNodeWithTag("cut-start").fetchSemanticsNode().boundsInRoot.right - strip.fetchSemanticsNode().boundsInRoot.left
        strip.performTouchInput { down(Offset(from - 10f, centerY)); moveBy(Offset(width * .2f, 0f)); moveBy(Offset(width * .2f, 0f)) }
        shows(millis("cut-start"), rotation)
        strip.performTouchInput { up() }
        compose.onNodeWithTag("cut-end").performSemanticsAction(SemanticsActions.SetProgress) { it(5_000f) }
        shows(5_000, rotation)
    }

    /** Read off the screen, beside the sign for playing. */
    private fun shows(moment: Long, rotation: Int) {
        val wanted = moment * CountingVideo.RATE / 1000
        var seen = -1
        try {
            compose.waitUntil(8_000) {
                val picture = compose.onNodeWithTag("cut-video", useUnmergedTree = true).captureToImage().asAndroidBitmap()
                seen = CountingVideo.number(picture.copy(Bitmap.Config.ARGB_8888, false), rotation, across = .15f)
                abs(seen - wanted) <= 1
            }
        } catch (_: ComposeTimeoutException) { fail("Picture $seen instead of $wanted at $moment ms") }
    }

    @Test fun anEndHeldStillIsMovedFinelyAndAKeptArrowGoesOn() {
        open(seconds = 24)
        val strip = compose.onNodeWithTag("cut-strip")
        val from = compose.onNodeWithTag("cut-start").fetchSemanticsNode().boundsInRoot
        val origin = strip.fetchSemanticsNode().boundsInRoot
        strip.performTouchInput { down(Offset(from.right - origin.left - 10f, centerY)); moveBy(Offset(width * .3f, 0f)) }
        val coarse = millis("cut-start")
        strip.performTouchInput { advanceEventTime(1_000) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertEquals(coarse, millis("cut-start"))
        // Six seconds instead of 24 across the strip: the same way is a quarter of the time.
        strip.performTouchInput { moveBy(Offset(width * .1f, 0f)) }
        val fine = millis("cut-start") - coarse
        strip.performTouchInput { up() }
        compose.waitForIdle()
        assertTrue("$fine", fine in 400..1_100)
        assertEquals(coarse + fine, millis("cut-start"))

        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("cut-end-earlier").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onNodeWithTag("cut-end-earlier").performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val end = millis("cut-end")
        assertTrue("$end", end in 22_000..23_600)
        compose.onNodeWithTag("cut-undo").performClick()
        assertTrue(millis("cut-end") >= 24_000)
    }

    @Test fun onlyWhatWillBeLeftIsPlayed() {
        open(seconds = 6)
        compose.onNodeWithTag("cut-start").performSemanticsAction(SemanticsActions.SetProgress) { it(2_000f) }
        compose.onNodeWithTag("cut-end").performSemanticsAction(SemanticsActions.SetProgress) { it(3_500f) }
        compose.onNodeWithTag("cut-stage").performClick()
        compose.waitUntil(5_000) { state() == "Playing video" }
        val began = System.currentTimeMillis()
        compose.waitUntil(10_000) { state() == "Paused video" }
        val played = System.currentTimeMillis() - began
        assertTrue("$played", played in 900..4_000)
    }

    @Test fun aCopyIsSavedFromTheWindow() {
        val video = open(seconds = 6)
        compose.onNodeWithTag("cut-start").performSemanticsAction(SemanticsActions.SetProgress) { it(2_000f) }
        compose.onNodeWithTag("cut-save").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("editor-save-as-copy").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Save video").assertExists()
        compose.onNodeWithTag("editor-save-as-copy").performClick()
        compose.waitUntil(30_000) { saved != null }
        val (uri, result) = saved!!
        created += uri
        assertEquals(PhotoSaved.COPY, result)
        assertNotEquals(video.uri, uri.toString())
        assertEquals(4_000f, length(uri).toFloat(), 100f)
        assertEquals(6_000f, length(Uri.parse(video.uri)).toFloat(), 100f)
    }

    @Test fun theOriginalIsReplacedFromTheWindow() {
        val video = open(seconds = 6)
        compose.onNodeWithTag("cut-end").performSemanticsAction(SemanticsActions.SetProgress) { it(3_000f) }
        compose.onNodeWithTag("cut-save").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("editor-replace").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("editor-replace").performClick()
        compose.waitUntil(30_000) { saved != null }
        assertEquals(PhotoSaved.REPLACED, saved!!.second)
        assertEquals(3_000f, length(Uri.parse(video.uri)).toFloat(), 100f)
    }

    @Test fun closingWithACutAsksFirst() {
        open(seconds = 3)
        compose.onNodeWithTag("cut-end-earlier").performClick()
        compose.onNodeWithTag("cut-close").performClick()
        compose.onNodeWithTag("editor-keep").performClick()
        assertFalse(dismissed)
        compose.onNodeWithTag("cut-undo").performClick()
        compose.onNodeWithTag("cut-close").performClick()
        compose.waitForIdle()
        assertTrue(dismissed)
    }

    private fun open(seconds: Int, rotation: Int = 90): Photo {
        val uri = CountingVideo(seconds = seconds, rotation = rotation).create(context, "Movies/GalleryCutterTest-${UUID.randomUUID()}/")
        created += uri
        val video = runBlocking { ExternalPhotoReader(context).read(ExternalPhotoRequest(uri, "video/mp4"))!! }
        compose.setContent { GalleryTheme(ThemeMode.LIGHT) { VideoCutter(video, onDismiss = { dismissed = true }, onSaved = { at, how -> saved = at to how }) } }
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("cut-start").fetchSemanticsNodes().isNotEmpty() }
        return video
    }

    /** By [part] of the small pictures' width. */
    private fun drag(end: String, part: Float) {
        val strip = compose.onNodeWithTag("cut-strip")
        val at = compose.onNodeWithTag(end).fetchSemanticsNode().boundsInRoot
        val origin = strip.fetchSemanticsNode().boundsInRoot
        strip.performTouchInput {
            val way = (width - 88.dp.toPx()) * part
            down(Offset((if (end == "cut-start") at.right - 10f else at.left + 10f) - origin.left, centerY))
            repeat(8) { moveBy(Offset(way / 8, 0f), 16) }
            up()
        }
        compose.waitForIdle()
    }

    private fun millis(end: String): Long = compose.onNodeWithTag(end).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current.toLong()
    private fun state(): String? = compose.onNodeWithTag("cut-stage").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
    private fun length(uri: Uri): Long = VideoMetadataReader.read(context, uri, false)!!.durationMillis
}
