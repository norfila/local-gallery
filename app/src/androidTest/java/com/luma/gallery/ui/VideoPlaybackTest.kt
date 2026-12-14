package com.luma.gallery.ui

import android.content.Context
import android.os.Build
import android.view.Choreographer
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.ExternalPhotoReader
import com.luma.gallery.data.ExternalPhotoRequest
import com.luma.gallery.data.ThemeMode
import com.luma.gallery.data.createVideoFixture
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class VideoPlaybackTest {
    @get:Rule val compose = createComposeRule()

    /** Controls hide themselves during playback; a tap on the video brings them back. */
    private fun showControls() {
        if (compose.onAllNodesWithTag("viewer-more").fetchSemanticsNodes().isEmpty()) compose.onNodeWithTag("video-viewer-player").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("viewer-more").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun realVideoCanPlayPauseAndShowContainerDetails(): Unit = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uri = createVideoFixture(context)
        try {
            val photo = ExternalPhotoReader(context).read(ExternalPhotoRequest(uri, "video/mp4"))!!
            compose.setContent {
                GalleryTheme(ThemeMode.LIGHT) {
                    PhotoViewer(listOf(photo), photo.uri, { }, { })
                }
            }
            // Media3 starts the video automatically.
            compose.waitUntil(15_000) {
                compose.onAllNodes(hasTestTag("video-viewer-player") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Playing video"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            showControls()
            compose.onAllNodesWithContentDescription("Pause video").onFirst().performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasTestTag("video-viewer-player") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Paused video"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodesWithContentDescription("Play video").onFirst().performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasTestTag("video-viewer-player") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Playing video"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            showControls()
            compose.onAllNodesWithContentDescription("Pause video").onFirst().performClick()
            showControls()
            compose.onNodeWithTag("viewer-more").performClick()
            compose.onNodeWithTag("viewer-menu-details").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("photo-details-list").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("photo-details-list").performScrollToNode(hasContentDescription("Expand Image"))
            compose.onNodeWithContentDescription("Expand Image").performClick()
            compose.onNodeWithTag("photo-details-list").performScrollToNode(hasText("Duration"))
            compose.onNodeWithText("Duration").assertExists()
        } finally { context.contentResolver.delete(uri, null, null) }
    }

    /**
     * The view a video plays in starts as large as the page and is fitted to the video a moment after the first
     * picture is there. Until then that picture must not be seen: it flashed stretched over the whole page.
     */
    @Test fun aVideoIsNeverSeenStretchedOverThePage(): Unit = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uri = createVideoFixture(context)
        // The size of the video's view at every screen refresh at which one of its pictures showed.
        val seen = java.util.concurrent.CopyOnWriteArrayList<Pair<Int, Int>>()
        val watching = java.util.concurrent.atomic.AtomicBoolean(true)
        fun surfaceIn(view: View): TextureView? = when (view) {
            is TextureView -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { surfaceIn(view.getChildAt(it)) }
            else -> null
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val choreographer = Choreographer.getInstance()
            choreographer.postFrameCallback(object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (!watching.get()) return
                    // What the last refresh drew: the view's size then, and whether a picture of the video was on it.
                    val surface = WindowInspector.getGlobalWindowViews().firstNotNullOfOrNull(::surfaceIn)
                    if (surface != null && surface.alpha > 0f && (surface.surfaceTexture?.timestamp ?: 0L) != 0L) seen += surface.width to surface.height
                    choreographer.postFrameCallback(this)
                }
            })
        }
        try {
            val photo = ExternalPhotoReader(context).read(ExternalPhotoRequest(uri, "video/mp4"))!!
            var page = IntSize.Zero
            compose.setContent {
                GalleryTheme(ThemeMode.LIGHT) {
                    Box(Modifier.fillMaxSize().onSizeChanged { page = it })
                    PhotoViewer(listOf(photo), photo.uri, { }, { })
                }
            }
            compose.waitUntil(15_000) {
                compose.onAllNodes(hasTestTag("video-viewer-player") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Playing video"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitUntil(10_000) { seen.size >= 5 }
            watching.set(false)
            val fitted = seen.last()
            assertTrue("The video is fitted into the page, not stretched over it: $fitted in $page",
                fitted.first <= page.width && fitted.second <= page.height && fitted != page.width to page.height)
            assertEquals("Every picture of the video showed in a view of the video's shape: $seen", emptyList<Pair<Int, Int>>(), seen.filter { it != fitted })
        } finally {
            watching.set(false)
            context.contentResolver.delete(uri, null, null)
        }
    }
}
