package com.luma.gallery.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.Photo
import com.luma.gallery.data.ThemeMode
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import kotlinx.coroutines.runBlocking
import com.luma.gallery.data.ExternalPhotoReader
import com.luma.gallery.data.ExternalPhotoRequest
import com.luma.gallery.data.createVideoFixture
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import org.junit.Rule
import org.junit.Test

/**
 * A photo swiped down to close the viewer. With Animations on it goes back into the place of its small picture on the
 * page beneath, or with none in view goes on down and fades, and the viewer closes once it has left; from the moment
 * it is let go a touch reaches the page. Let go early, it returns and the viewer stays. With Animations off the
 * viewer closes as the finger lifts.
 */
class PhotoViewerCloseTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = mutableListOf<File>()
    private val dismissals = AtomicInteger()
    private val pagePresses = AtomicInteger()
    private val places = ThumbnailPlaces()
    private var video: Uri? = null
    // How far down the page the small picture is; changed by a test to move it as a scroll would.
    private var smallPictureY by mutableStateOf(520.dp)
    // Where the list with the small picture starts on the page; what is above that edge is under a bar.
    private var listTop = 0.dp
    // Three 320 x 200 frames in three colours, 150 ms each, looping.
    private val gif = "R0lGODlhQAHIAIEAAChuoP///wAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQADwAAACwAAAAAQAHIAAAI/wABCBxIsKDBgwgTKlzIsKHDhx" +
        "AjSpxIsaLFixgzatzIsaPHjyBDihxJsqTJkyhTqlzJsqXLlzBjypxJs6bNmzhz6tzJs6fPn0CDCh1KtKjRo0iTKl3KtKnTp1CjSp1KtarVq1iz" +
        "at3KtavXr2DDih1LtqzZs2jTql3Ltq3bt3Djyp1Lt67du3jz6t3Lt6/fv4ADCx5MuLDhw4gTK17MuLHjx5AjS55MubLly5gza97MubPnz6BDix" +
        "5NurTp06hTq17NurXr17Bjy55Nu7bt27hz697Nu7fv38CDCx9OvLjx48iTK1/OvLnz59CjS59Ovbr169iza9/Ovbv37+DDi//PGqC8+fPo06tf" +
        "j348Tfbw48d3P1O+/fvl6cvEzx++/pj9BZjefzAJaGB+BLp0oIEJKrhggA229CCEEa40YX8VWnghfhmqtCGHHaL04X0hijiifCWedCKKKZa04n" +
        "wtkvSifzGONCN7Ndp4o3o5irQjjz2C9OOAQX40ZHtFenTkeUkquSSCTW70JJRRZjRlAFVKOWWWGl3JpZVbfnmRl2JaRGaZFJ2JpkRqrglRm246" +
        "BGecDM1Jp0J23olQnnoaxGefBP0JqECCDmrooYgmquiijDbq6KOQRirppJRWaumlmGaq6aacdurpp6CGKuqopJZq6qmopqrqqqy26uqrsMYyKu" +
        "ustNZq66245qrrrrz26uuvwAYr7LDEFmvsscgmq+yyzDbr7LPQRivttNRWay1wAQEAIfkEAQ8AAgAsAAAAAEAByACBKJZu////AAAAAAAACP8A" +
        "AQgcSLCgwYMIEypcyLChw4cQI0qcSLGixYsYM2rcyLGjx48gQ4ocSbKkyZMoU6pcybKly5cwY8qcSbOmzZs4c+rcybOnz59AgwodSrSo0aNIky" +
        "pdyrSp06dQo0qdSrWq1atYs2rdyrWr169gw4odS7as2bNo06pdy7at27dw48qdS7eu3bt48+rdy7ev37+AAwseTLiw4cOIEytezLix48eQI0ue" +
        "TLmy5cuYM2vezLmz58+gQ4seTbq06dOoU6tezbq169ewY8ueTbu27du4c+vezbu379/AgwsfTry48ePIkytfzry58+fQo0ufTr269evYs2vfzr" +
        "279+/gw4v/zyqgvPnz6NOrX49+PE328OPHdz9Tvv375enLxM8fvv6Y/QWY3n8wCWhgfgS6dKCBCSq4YIANtvQghBGuNGF/FVp4IX4ZqrQhhx2i" +
        "9OF9IYo4onwlnnQiiimWtOJ8LZL0on8xjjQjezXaeKN6OYq0I489gvTjgEF+NGR7RXp05HlJKrkkgk1u9CSUUWY0pQBVSjlllhpdyaWVW355kZ" +
        "diWkRmmRSdiaZEaq4JUZtuOgRnnAzNSadCdt6JUJ56GsRnnwT9CahAgg5q6KGIJqrooow26uijkEYq6aSUVmrppZhmqummnHbq6aeghirqqKSW" +
        "auqpqKaq6qqsturqq7DGMirrrLTWauutuOaq66689urrr8AGK+ywxBZr7LHIJqvsssw26+yz0EYr7bTUVmstcAEBACH5BAEPAAIALAAAAABAAc" +
        "gAgZY8bv///wAAAAAAAAj/AAEIHEiwoMGDCBMqXMiwocOHECNKnEixosWLGDNq3Mixo8ePIEOKHEmypMmTKFOqXMmypcuXMGPKnEmzps2bOHPq" +
        "3Mmzp8+fQIMKHUq0qNGjSJMqXcq0qdOnUKNKnUq1qtWrWLNq3cq1q9evYMOKHUu2rNmzaNOqXcu2rdu3cOPKnUu3rt27ePPq3cu3r9+/gAMLHk" +
        "y4sOHDiBMrXsy4sePHkCNLnky5suXLmDNr3sy5s+fPoEOLHk26tOnTqFOrXs26tevXsGPLnk27tu3buHPr3s27t+/fwIMLH068uPHjyJMrX868" +
        "ufPn0KNLn069uvXr2LNr3869u/fv4MOL/88qoLz58+jTq1+PfjxN9vDjx3c/U779++Xpy8TPH77+mP0FmN5/MAloYH4EunSggQkquGCADbb0II" +
        "QRrjRhfxVaeCF+Gaq0IYcdovThfSGKOKJ8JZ50IooplrTifC2S9KJ/MY40I3s12nijejmKtCOPPYL044BBfjRke0V6dOR5SSq5JIJNbvQklFFm" +
        "NKUAVUo5ZZYaXcmllVt+eZGXYlpEZpkUnYmmRGquCVGbbjoEZ5wMzUmnQnbeiVCeehrEZ58E/QmoQIIOauihiCaq6KKMNuroo5BGKumklFZq6a" +
        "WYZqrpppx26umnoIYq6qiklmrqqaimquqqrLbq6quwxjIq66y01mrrrbjmquuuvPbq66/ABivssMQWa+yxyCar7LLMNuvss9BGK+201FZrLXAB" +
        "AQA7"
    private val pageColour = Color(0xFFE8B04A)
    private val photoColour = Color(0xFF286EA0)

    @Test fun swipedDownThePhotoGoesBackIntoThePlaceOfItsSmallPicture() {
        val photo = show(animations = true, smallPicture = true)
        compose.waitForIdle()
        // While the viewer shows the photo, its small picture has stepped aside and said where it is.
        assertEquals(photo.uri, places.shownUri)
        val place = places.placeOf(photo.uri)!!.bounds
        assertTrue("The small picture's place: $place", place.width > 100f && place.height > 100f)
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        // Frame by frame on its way: how wide the photo is on the screen. A spring takes it there, so it gets a little
        // smaller than its place and comes back to it.
        val widths = mutableListOf<Int>()
        var frames = 0
        while (!arrived()) {
            compose.mainClock.advanceTimeByFrame()
            assertTrue("The photo has not come to rest after ${frames * 16} ms", ++frames < 120)
            assertEquals("The viewer closed while the photo was still on its way", 0, dismissals.get())
            val frame = capture("viewer-landing-$frames", wait = 120)
            widths += (0 until frame.width).count { near(photoColour, frame.getPixel(it, place.center.y.toInt())) }
            frame.recycle()
        }
        assertTrue("It takes a moment, and not long: ${frames * 16} ms", frames * 16 in 250..700)
        assertTrue("It gets smaller all the way to its place: $widths", widths.first() > place.width * 2)
        assertTrue("A little past its place it is a little smaller than that, and not by much: $widths, place ${place.width}",
            widths.min() < place.width - 2 && widths.min() > place.width * .85f)
        assertTrue("It ends as wide as its place: $widths", abs(widths.last() - place.width) <= 2)
        // Come to rest: the photo is over the place of its small picture and nowhere else, the page clear around it.
        compose.mainClock.advanceTimeByFrame()
        assertEquals(0, dismissals.get())
        val nearlyThere = capture("viewer-landed")
        assertColour("in the small picture's place", photoColour, nearlyThere.getPixel(place.center.x.toInt(), place.center.y.toInt()))
        assertColour("beside it", pageColour, nearlyThere.getPixel((place.right + place.width / 2).toInt(), place.center.y.toInt()))
        assertColour("in the middle of the screen", pageColour, nearlyThere.getPixel(nearlyThere.width / 2, nearlyThere.height / 2))
        // Its small picture has taken over by now, before the viewer goes: the photo fades above it.
        assertTrue("The small picture is back while the viewer is still there", places.handedBack)
        compose.onNodeWithTag("photo-viewer").assertExists()
        compose.mainClock.advanceTimeBy(100)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
        assertEquals(null, places.shownUri)
    }

    /**
     * Pulled down, the photo shrinks around the point the finger holds it at, so that point stays under the finger
     * however small the photo gets, and the dark behind it clears until the page shows.
     */
    @Test fun aPulledPhotoStaysUnderTheFingerWhileItShrinksAndThePageShows() {
        show(animations = true, smallPicture = true)
        compose.waitForIdle()
        SystemClock.sleep(600)
        fun photoBox(frame: Bitmap): android.graphics.Rect {
            val box = android.graphics.Rect()
            var found = false
            for (y in 0 until frame.height step 2) for (x in 0 until frame.width step 2) if (near(photoColour, frame.getPixel(x, y))) {
                if (found) box.union(x, y) else { box.set(x, y, x, y); found = true }
            }
            return box
        }
        val viewer = compose.onNodeWithTag("photo-viewer").fetchSemanticsNode()
        val before = photoBox(capture("viewer-pull-before"))
        // Held left of and above its middle, and pulled down and a little to the right.
        val hold = Offset(viewer.size.width * .28f, viewer.size.height * .42f)
        val pull = Offset(90f, 700f)
        compose.onNodeWithTag("photo-viewer").performTouchInput {
            down(hold)
            repeat(14) { moveBy(pull / 14f, delayMillis = 16) }
        }
        compose.waitForIdle()
        val frame = capture("viewer-pulled")
        val pulled = photoBox(frame)
        val finger = viewer.positionOnScreen + hold + pull
        val heldAt = Offset((viewer.positionOnScreen.x + hold.x - before.left) / before.width(), (viewer.positionOnScreen.y + hold.y - before.top) / before.height())
        val nowAt = Offset((finger.x - pulled.left) / pulled.width(), (finger.y - pulled.top) / pulled.height())
        val report = "before $before, pulled $pulled, finger $finger, held at $heldAt of the photo, now at $nowAt"
        val size = pulled.width().toFloat() / before.width()
        assertTrue("It is clearly smaller, and not yet at its smallest: $size; $report", size < .8f && size > ViewerPullSmallest)
        assertEquals("The point it is held at is still under the finger, sideways: $report", heldAt.x, nowAt.x, .02f)
        assertEquals("and up and down: $report", heldAt.y, nowAt.y, .02f)
        assertTrue("The page shows nearly clear of the dark: $report", near(pageColour, frame.getPixel(frame.width - 40, frame.height / 5), .12f))
        compose.onNodeWithTag("photo-viewer").performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
    }

    /**
     * The page is scrolled while the photo is on its way: its small picture moves, and the photo goes to where it is
     * now. It does not end up where the small picture was, in the air.
     */
    @Test fun withThePageScrolledMeanwhileThePhotoFollowsItsSmallPicture() {
        val photo = show(animations = true, smallPicture = true)
        compose.waitForIdle()
        val before = places.placeOf(photo.uri)!!.bounds
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        compose.mainClock.advanceTimeBy(64)
        // The page moves up by well over the small picture's height, in three steps as a scroll does.
        repeat(3) {
            smallPictureY -= 90.dp
            compose.mainClock.advanceTimeByFrame()
        }
        val after = places.placeOf(photo.uri)!!.bounds
        assertTrue("The small picture has moved up, clear of where it was: $before, $after", after.bottom < before.top - 20f)
        val onItsWay = capture("viewer-following")
        assertColour("Nothing of it where its small picture was", pageColour, onItsWay.getPixel(before.center.x.toInt(), (before.bottom - 20).toInt()))
        advanceUntilArrived()
        assertEquals(0, dismissals.get())
        val there = capture("viewer-followed")
        assertColour("in its small picture's place as it is now", photoColour, there.getPixel(after.center.x.toInt(), after.center.y.toInt()))
        assertColour("just above that place", pageColour, there.getPixel(after.center.x.toInt(), (after.top - 12).toInt()))
        assertColour("where its small picture was", pageColour, there.getPixel(before.center.x.toInt(), before.center.y.toInt()))
        // And still on it as the page moves on while it fades.
        smallPictureY -= 60.dp
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        val moved = places.placeOf(photo.uri)?.bounds
        val fading = capture("viewer-followed-fading")
        assertColour("where it was a moment ago, below its small picture now", pageColour, fading.getPixel(after.center.x.toInt(), (after.bottom - 12).toInt()))
        assertTrue("The small picture went on up: $moved", moved == null || moved.top < after.top - 100f)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
    }

    /**
     * The page is scrolled so far while the photo is on its way that its small picture leaves the screen: the photo
     * has no place to arrive in, and fades out at once rather than end up where the small picture was last.
     */
    @Test fun withItsSmallPictureScrolledOutOfViewThePhotoFadesOutOnItsWay() {
        val photo = show(animations = true, smallPicture = true)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        compose.mainClock.advanceTimeBy(48)
        // Up and off the top of the page, all but a strip of it.
        smallPictureY = (-100).dp
        compose.mainClock.advanceTimeByFrame()
        assertTrue("Less than half of it is in view", places.placeOf(photo.uri)?.inView != true)
        compose.mainClock.advanceTimeBy(ViewerScrolledAwayMillis + 48L)
        assertTrue("Its small picture shows again, what is left of it", places.handedBack)
        assertEquals("The viewer is still there for the rest of its time", 0, dismissals.get())
        val frame = capture("viewer-scrolled-away")
        var left = 0
        for (y in 200 until frame.height - 200 step 4) for (x in 0 until frame.width step 4) if (near(photoColour, frame.getPixel(x, y), .3f)) left++
        assertEquals("Pixels of the photo still on the page", 0, left)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
    }

    /**
     * The small picture is partly under the bar above its list, scrolled up there. The photo arrives cut off at that
     * bar's edge as its small picture is, and does not lie over the bar.
     */
    @Test fun aPhotoGoingBackUnderABarIsCutOffAtTheBarsEdge() {
        // The list starts 40 dp below the small picture's top edge.
        listTop = 560.dp
        val photo = show(animations = true, smallPicture = true)
        compose.waitForIdle()
        val place = places.placeOf(photo.uri)!!
        val edge = place.area!!.top
        assertTrue("A third of the small picture is above the list's edge: ${place.bounds}, list from $edge",
            edge > place.bounds.top + 60f && edge < place.bounds.center.y && place.inView)
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        advanceUntilArrived()
        val there = capture("viewer-under-bar")
        val x = place.bounds.center.x.toInt()
        assertColour("below the bar's edge, in its small picture's place", photoColour, there.getPixel(x, (edge + 30).toInt()))
        assertColour("above the bar's edge, where its small picture is hidden too", pageColour, there.getPixel(x, (edge - 12).toInt()))
        assertColour("at the top of its small picture's place", pageColour, there.getPixel(x, (place.bounds.top + 12).toInt()))
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
    }

    @Test fun fromTheMomentThePhotoIsLetGoATouchReachesThePage() {
        show(animations = true, smallPicture = true)
        compose.waitForIdle()
        val display = context.resources.displayMetrics
        val at = Offset(display.widthPixels / 2f, display.heightPixels / 4f)
        // While the viewer is open, a touch is the viewer's.
        tapScreen(at)
        compose.waitForIdle()
        assertEquals(0, pagePresses.get())
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        compose.mainClock.advanceTimeBy(64)
        assertEquals("The photo is still on its way", 0, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertExists()
        tapScreen(at)
        assertEquals("The page beneath got the touch", 1, pagePresses.get())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
    }

    @After fun cleanUp() {
        files.forEach(File::delete)
        video?.let { context.contentResolver.delete(it, null, null) }
    }

    /** A GIF plays in the viewer; swiped down it goes back into the place of its small picture as a still photo does. */
    @Test fun anAnimatedPictureSwipedDownGoesBackIntoThePlaceOfItsSmallPicture() {
        val file = File.createTempFile("gallery-viewer-close-", ".gif", context.cacheDir).also(files::add)
        file.writeBytes(android.util.Base64.decode(gif, android.util.Base64.DEFAULT))
        val animation = Photo(2L, Uri.fromFile(file).toString(), file.name, "Test", "Test/", 1_700_000_000_000, width = 320, height = 200, mimeType = "image/gif")
        show(animations = true, smallPicture = true, photo = animation)
        compose.waitForIdle()
        SystemClock.sleep(600)
        capture("viewer-gif-open")
        assertEquals("Its small picture has stepped aside", animation.uri, places.shownUri)
        val place = places.placeOf(animation.uri)!!.bounds
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        compose.mainClock.advanceTimeBy(64)
        assertEquals(0, dismissals.get())
        val onItsWay = capture("viewer-gif-landing")
        advanceUntilArrived()
        val nearlyThere = capture("viewer-gif-landed")
        // Whichever frame it shows, it shows it in its small picture's place and nowhere else.
        assertTrue("in its place: not the page", !near(pageColour, nearlyThere.getPixel((place.left + 20).toInt(), (place.top + 20).toInt())))
        assertColour("beside it", pageColour, nearlyThere.getPixel((place.right + place.width / 2).toInt(), place.center.y.toInt()))
        assertColour("in the middle of the screen", pageColour, nearlyThere.getPixel(nearlyThere.width / 2, nearlyThere.height / 2))
        assertTrue("on its way it is on the page, between where it was let go and its place", (0 until onItsWay.height step 8).any { y ->
            (0 until onItsWay.width step 8).any { x -> gifColours.any { near(it, onItsWay.getPixel(x, y), .2f) } } })
        compose.mainClock.advanceTimeBy(ViewerHandOverMillis + 100L)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
    }

    /**
     * A video goes back into the place of its small picture as a photo does: smaller, cut to that place's shape with
     * its rounded corners, and nowhere else on the page. (Drawn beside the page's own drawing, as Android does it by
     * default, it stuck out of that place with square corners.)
     */
    @Test fun aVideoSwipedDownGoesBackIntoThePlaceOfItsSmallPicture() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val uri = createVideoFixture(context).also { video = it }
        val clip = runBlocking { ExternalPhotoReader(context).read(ExternalPhotoRequest(uri, "video/mp4"))!! }
        show(animations = true, smallPicture = true, photo = clip)
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasTestTag("video-viewer-player") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Playing video"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("Its small picture has stepped aside", clip.uri, places.shownUri)
        val place = places.placeOf(clip.uri)!!.bounds
        capture("viewer-video-open")
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        compose.mainClock.advanceTimeBy(64)
        assertEquals("The viewer closed while the video was still on its way", 0, dismissals.get())
        val onItsWay = capture("viewer-video-landing")
        // On its way it is one piece with rounding corners, smaller than the screen is wide and larger than its place.
        val across = (0 until onItsWay.height step 4).maxOf { y -> (0 until onItsWay.width).count { x -> !near(pageColour, onItsWay.getPixel(x, y), .2f) && y > 200 } }
        assertTrue("On its way it is $across wide, between its place (${place.width}) and the screen (${onItsWay.width})",
            across > place.width + 12 && across < onItsWay.width - 12)
        advanceUntilArrived()
        assertEquals(0, dismissals.get())
        val there = capture("viewer-video-landed")
        assertTrue("The small picture is back while the viewer is still there", places.handedBack)
        // Nothing of the video shows outside the place of its small picture, the bars at the top and bottom left out.
        var outside = 0
        for (y in 200 until there.height - 200 step 3) for (x in 0 until there.width step 3) {
            val inPlace = x >= place.left - 3 && x <= place.right + 3 && y >= place.top - 3 && y <= place.bottom + 3
            if (!inPlace && !near(pageColour, there.getPixel(x, y))) outside++
        }
        assertEquals("Pixels of the video outside its small picture's place", 0, outside)
        assertColour("the place's corner is rounded off", pageColour, there.getPixel(place.left.toInt() + 3, place.top.toInt() + 3))
        assertTrue("in its place: not the page", !near(pageColour, there.getPixel(place.center.x.toInt(), place.center.y.toInt())))
        compose.mainClock.advanceTimeBy(ViewerHandOverMillis + 100L)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
    }

    @Test fun swipedDownThePhotoGoesOnAndTheViewerClosesOnceItHasLeft() {
        show(animations = true)
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        assertEquals("The viewer closed while the photo was still on its way", 0, dismissals.get())
        compose.mainClock.advanceTimeBy(ViewerCloseMillis / 2L)
        assertEquals("The viewer closed while the photo was still on its way", 0, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertExists()
        capture("viewer-closing")
        compose.mainClock.advanceTimeBy(ViewerCloseMillis.toLong())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
    }

    @Test fun letGoEarlyThePhotoReturnsAndTheViewerStaysOpen() {
        show(animations = true)
        // A slow, short pull: neither far enough nor fast enough to close.
        swipeDownBy(120f, millis = 500)
        compose.waitForIdle()
        assertEquals(0, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertExists()
        // Back in place, it takes the next swipe like the first.
        swipeDownBy(500f, millis = 200)
        compose.waitForIdle()
        assertEquals(1, dismissals.get())
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
    }

    @Test fun withAnimationsOffTheViewerClosesAsTheFingerLifts() {
        show(animations = false)
        compose.mainClock.autoAdvance = false
        swipeDownBy(500f, millis = 200)
        assertEquals("With Animations off nothing is waited for", 1, dismissals.get())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
    }

    private fun show(animations: Boolean, smallPicture: Boolean = false, photo: Photo = photo()): Photo {
        compose.setContent {
            GalleryTheme(ThemeMode.LIGHT, animations = animations) {
                CompositionLocalProvider(LocalThumbnailPlaces provides places) {
                    // The page beneath the viewer, in a colour that shows where the viewer lets it through.
                    Box(Modifier.fillMaxSize().background(pageColour).pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) if (awaitPointerEvent().type == PointerEventType.Press) pagePresses.incrementAndGet()
                        }
                    }) {
                        // The list the small picture is in: it shows what is below its top edge, and says where it is.
                        val list = remember { PhotoListArea() }
                        Box(Modifier.padding(top = listTop).fillMaxSize().clipToBounds().photoListArea(list)) {
                            CompositionLocalProvider(LocalPhotoListArea provides list) {
                                // The photo's small picture, as a page has it: in the photo's colour, cropped square.
                                if (smallPicture) Box(Modifier.offset(40.dp, smallPictureY - listTop).size(120.dp).viewedInPlace(photo.uri, 12.dp)
                                    .background(photoColour, RoundedCornerShape(12.dp)))
                            }
                        }
                    }
                    var open by remember { mutableStateOf(true) }
                    if (open) PhotoViewer(listOf(photo), photo.uri, {}, { dismissals.incrementAndGet(); open = false })
                }
            }
        }
        compose.onNodeWithTag("photo-viewer").assertExists()
        return photo
    }

    /** A tap as a finger makes it, which goes to whichever window takes touches there. */
    private fun tapScreen(at: Offset) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val down = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN to down, MotionEvent.ACTION_UP to down + 40).forEach { (action, time) ->
            val event = MotionEvent.obtain(down, time, action, at.x, at.y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            automation.injectInputEvent(event, true)
            event.recycle()
        }
    }

    /** Whether the photo has come to rest in the place of its small picture. */
    private fun arrived(): Boolean = compose.onAllNodesWithTag("photo-viewer-photo", useUnmergedTree = true).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrElse(ViewerArrivedKey) { false } == true

    /** Lets the held clock run frame by frame until it has, and one frame more for the page to draw its small picture again. */
    private fun advanceUntilArrived() {
        var frames = 0
        while (!arrived()) {
            compose.mainClock.advanceTimeByFrame()
            assertTrue("The photo has not come to rest after ${frames * 16} ms", ++frames < 120)
        }
        compose.mainClock.advanceTimeByFrame()
    }

    private fun assertColour(where: String, wanted: Color, pixel: Int) = assertTrue("$where: ${Color(pixel)}, not near $wanted", near(wanted, pixel))

    private fun near(wanted: Color, pixel: Int, within: Float = .12f): Boolean {
        val got = Color(pixel)
        return maxOf(abs(got.red - wanted.red), abs(got.green - wanted.green), abs(got.blue - wanted.blue)) < within
    }

    private val gifColours = listOf(Color(40, 110, 160), Color(40, 150, 110), Color(150, 60, 110))

    private fun swipeDownBy(distance: Float, millis: Long) {
        compose.onNodeWithTag("photo-viewer").performTouchInput { swipeDown(startY = centerY, endY = centerY + distance, durationMillis = millis) }
    }

    private fun photo(): Photo {
        val file = File.createTempFile("gallery-viewer-close-", ".jpg", context.cacheDir).also(files::add)
        Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawColor(photoColour.toArgb())
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()
        }
        return Photo(1L, Uri.fromFile(file).toString(), file.name, "Test", "Test/", 1_700_000_000_000, width = 1600, height = 1200)
    }

    private fun capture(name: String, wait: Long = 300): Bitmap {
        // What was drawn reaches the screen a moment later.
        SystemClock.sleep(wait)
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val output = File(context.getExternalFilesDir(null), "qa/$name.png")
        output.parentFile!!.mkdirs()
        output.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Read by the test afterwards, so as a plain bitmap.
        return screenshot.copy(Bitmap.Config.ARGB_8888, false).also { screenshot.recycle() }
    }
}
