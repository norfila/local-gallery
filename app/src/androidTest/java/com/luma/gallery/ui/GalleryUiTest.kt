package com.luma.gallery.ui

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.MainActivity
import com.luma.gallery.data.LibraryStore
import com.luma.gallery.data.AppPreferences
import com.luma.gallery.data.ColorPalette
import com.luma.gallery.data.ThemeMode
import com.luma.gallery.data.StartPage
import com.luma.gallery.data.PhotoLayout
import com.luma.gallery.data.FavoriteFilterCodec
import com.luma.gallery.data.StatisticsSection
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotEnabled
import com.luma.gallery.data.NavigationSize
import com.luma.gallery.data.NavigationItem
import androidx.compose.ui.test.swipe
import java.io.File
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.compose.ui.unit.dp

/** Exercises real MediaStore photos through the activity, gallery, viewer, filters and albums. */
class GalleryUiTest {
    val compose = createAndroidComposeRule<MainActivity>()
    private val preferencesRule = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val preferences = AppPreferences(context)
            val originalTheme = preferences.themeMode()
            val originalPalette = preferences.colorPalette()
            val originalPureBlack = preferences.pureBlack()
            val originalSharpZoom = preferences.sharpZoom()
            val originalStartPage = preferences.startPage()
            val originalLayout = preferences.photoLayout()
            val originalColumns = preferences.photoColumns()
            val originalFolderLayout = preferences.folderLayout()
            val originalFavorites = preferences.favoriteFilters()
            val originalStatistics = preferences.statisticsSections()
            val originalNavigation = Triple(preferences.navigationItems(), preferences.navigationLabels(), preferences.navigationSize())
            // The ViewModel reads these during activity launch, before @Before runs.
            preferences.setThemeMode(ThemeMode.SYSTEM)
            preferences.setColorPalette(ColorPalette.SAGE)
            preferences.setPureBlack(false)
            preferences.setSharpZoom(true)
            preferences.setStartPage(StartPage.LIBRARY)
            preferences.setPhotoLayout(PhotoLayout.GRID)
            preferences.setPhotoColumns(3)
            preferences.setFolderLayout(PhotoLayout.GRID)
            preferences.setFavoriteFilters(FavoriteFilterCodec.defaults())
            preferences.setStatisticsSections(StatisticsSection.defaults)
            preferences.setNavigationItems(NavigationItem.defaults)
            preferences.setNavigationLabels(true)
            preferences.setNavigationSize(NavigationSize.MEDIUM)
            val originalOnlineMap = preferences.onlineMap()
            preferences.setOnlineMap(true)
            // Hearts left on other photos (from trying the app on this emulator) would change the counts the
            // favorites tests read, so they are set aside until the test is over.
            val (originalHearts, originalMarks) = LibraryStore(context).use { store ->
                (store.favorites() to store.markedInAndroid()).also { (hearts, marks) ->
                    store.setFavorites(hearts, false); store.setMarkedInAndroid(marks, false)
                }
            }
            try { base.evaluate() } finally {
                LibraryStore(context).use { store ->
                    store.setFavorites(originalHearts, true); store.setMarkedInAndroid(originalMarks, true)
                }
                if (originalOnlineMap == null) preferences.forgetOnlineMapChoice() else preferences.setOnlineMap(originalOnlineMap)
                preferences.setThemeMode(originalTheme)
                preferences.setColorPalette(originalPalette)
                preferences.setPureBlack(originalPureBlack)
                preferences.setSharpZoom(originalSharpZoom)
                preferences.setStartPage(originalStartPage)
                preferences.setPhotoLayout(originalLayout)
                preferences.setPhotoColumns(originalColumns)
                preferences.setFolderLayout(originalFolderLayout)
                preferences.setFavoriteFilters(originalFavorites)
                preferences.setStatisticsSections(originalStatistics)
                preferences.setNavigationItems(originalNavigation.first)
                preferences.setNavigationLabels(originalNavigation.second)
                preferences.setNavigationSize(originalNavigation.third)
                // AppPreferences saves in the background. Write the restored values out now: a run that ends with this
                // test can stop the process first and leave the test's choices (such as a bar without labels) behind.
                context.getSharedPreferences("gallery_preferences", Context.MODE_PRIVATE).edit().commit()
            }
        }
    } }
    @get:Rule val rules: TestRule = RuleChain.outerRule(preferencesRule).around(compose)
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val images = mutableListOf<Uri>()
    private val albumName = "Gallery QA collection"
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
    @Before fun seedLibrary() {
        context.getSharedPreferences("luma-map", Context.MODE_PRIVATE).edit().putString("basemap", "SIMPLE").commit()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        if (Build.VERSION.SDK_INT >= 33) automation.grantRuntimePermission(context.packageName, Manifest.permission.READ_MEDIA_IMAGES)
        else automation.grantRuntimePermission(context.packageName, Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT >= 29) automation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_MEDIA_LOCATION)
        // A run stopped from outside never reached @After; its photos would make Android rename the new ones.
        if (Build.VERSION.SDK_INT >= 29) runCatching {
            context.contentResolver.delete(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                "${MediaStore.Images.Media.RELATIVE_PATH} = ?", arrayOf("Pictures/Gallery QA/"))
        }
        images += seedImage("gallery-qa-alpine.jpg", 5, 0)
        images += seedImage("gallery-qa-coast.jpg", 2, 1)
        compose.activityRule.scenario.recreate()
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("gallery-qa-alpine.jpg").fetchSemanticsNodes().isNotEmpty() }
        searchQaPhotos()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("2 PHOTOS").fetchSemanticsNodes().isNotEmpty() }
    }

    @After fun cleanLibrary() {
        LibraryStore(context).use { store ->
            store.albums().filter { it.name == albumName }.forEach { store.deleteAlbum(it.id) }
            images.forEach { store.setRating(it.toString(), null) }
            store.setFavorites(images.mapTo(HashSet()) { it.toString() }, false)
            store.setMarkedInAndroid(images.mapTo(HashSet()) { it.toString() }, false)
        }
        images.forEach { context.contentResolver.delete(it, null, null) }
    }

    @Test fun embeddedRatingFiltersViewerAndVirtualAlbumsWorkTogether() {
        // Wait until GPS/rating indexing has reached the first photo.
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Has GPS location").fetchSemanticsNodes().isNotEmpty() }
        capture("library")
        applyFourStarFavorite()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("1 PHOTO").fetchSemanticsNodes().isNotEmpty() }
        // The rating and the GPS pin share one line at the bottom of the tile.
        val rating = compose.onNodeWithTag("tile-rating", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val gps = compose.onNodeWithContentDescription("Has GPS location", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(gps.center.y, rating.center.y, 3f)
        // The library header shows the active filter as a pill with its count.
        compose.onNodeWithTag("library-filter-button").assert(hasText("1"))
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("viewer-more").fetchSemanticsNodes().isNotEmpty() }
        // Gallery no longer sets its own ratings; the file's rating is shown read-only in the details.
        compose.onNodeWithTag("viewer-rate").assertDoesNotExist()
        capture("viewer")
        compose.onNodeWithTag("viewer-details-handle").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("details-rating").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("5 / 5 · stored in the file").assertExists()
        compose.onNodeWithContentDescription("Close details").performClick()
        compose.onNodeWithTag("viewer-more").performClick()
        compose.onNodeWithTag("viewer-menu-album").performClick()
        compose.onNodeWithText("Create new album").performClick()
        compose.onNode(hasSetTextAction() and hasText("Album name")).performTextInput(albumName)
        compose.onNodeWithText("Create & add").performClick()
        compose.waitUntil(10_000) { LibraryStore(context).use { store -> store.albums().any { it.name == albumName && images[0].toString() in it.photoUris } } }
        compose.onNodeWithContentDescription("Close photo").performClick()
        bottomNavigation("Albums").performClick()
        compose.onNodeWithText(albumName).performClick()
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").assertExists()
        capture("album")
    }

    @Test fun searchFiltersAndMapAreReachable() {
        compose.onNodeWithTag("search-open").performClick()
        compose.onNodeWithTag("all-filters-button").performClick()
        compose.onNodeWithTag("all-filters-page").assertIsDisplayed()
        capture("filters")
        androidx.test.espresso.Espresso.pressBack()
        chooseFourStarFavorite()
        compose.showSearchResults()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("1 PHOTO").fetchSemanticsNodes().isNotEmpty() }
        bottomNavigation("Map").performClick()
        compose.onNodeWithText("Your photo atlas").assertDoesNotExist()
        compose.waitUntil(35_000) { compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Map ready")).fetchSemanticsNodes().isNotEmpty() }
        capture("map")
        // The embedded map is a card set apart from the search field and aligned with its edges.
        val search = compose.onNodeWithTag("library-search").fetchSemanticsNode().boundsInRoot
        val map = compose.onNodeWithTag("photo-map").fetchSemanticsNode().boundsInRoot
        with(compose.density) {
            assertTrue("The map must not touch the search field", map.top - search.bottom >= 12.dp.toPx())
            assertEquals(search.left, map.left, 1.dp.toPx())
            assertEquals(search.right, map.right, 1.dp.toPx())
        }
        // A tap on the photo's bubble shows the place's sheet; the photo opens from there.
        compose.onNodeWithTag("photo-map").performTouchInput { click(center) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("1 photo around this location").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasContentDescription("gallery-qa-alpine.jpg") and hasAnyAncestor(hasTestTag("map-place-photos"))).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("viewer-more").fetchSemanticsNodes().isNotEmpty() }
    }

    /**
     * A photo swiped away leaves the page free from the moment it is let go: another photo tapped while the first is
     * still on its way back into its small picture opens, and is not closed when the first one's way out ends.
     */
    @Test fun aPhotoTappedWhileTheOneBeforeItIsStillLeavingOpensAndStaysOpen() {
        val other = compose.onNodeWithContentDescription("gallery-qa-coast.jpg").fetchSemanticsNode()
        val tile = Offset(other.positionOnScreen.x + other.size.width / 2f, other.positionOnScreen.y + other.size.height / 2f)
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("viewer-more").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("photo-viewer").performTouchInput { swipeDown(startY = centerY, endY = centerY + 500f, durationMillis = 200) }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("photo-viewer").assertExists()
        capture("viewer-landing-in-library")
        // A tap as a finger makes it: it goes to whichever window takes touches there.
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val down = android.os.SystemClock.uptimeMillis()
        listOf(android.view.MotionEvent.ACTION_DOWN to down, android.view.MotionEvent.ACTION_UP to down + 40).forEach { (action, time) ->
            val event = android.view.MotionEvent.obtain(down, time, action, tile.x, tile.y, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
            automation.injectInputEvent(event, true)
            event.recycle()
        }
        // Well past the end of the first photo's way out.
        compose.mainClock.advanceTimeBy(1_500)
        compose.mainClock.autoAdvance = true
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasContentDescription("gallery-qa-coast.jpg") and hasAnyAncestor(hasTestTag("photo-viewer"))).fetchSemanticsNodes().isNotEmpty()
        }
        android.os.SystemClock.sleep(800)
        compose.waitForIdle()
        compose.onNode(hasContentDescription("gallery-qa-coast.jpg") and hasAnyAncestor(hasTestTag("photo-viewer"))).assertExists()
        compose.onNodeWithTag("viewer-more").assertExists()
        capture("viewer-reopened")
    }

    /**
     * A photo swiped down arrives in the place of its small picture and from then on nothing moves. Its small picture,
     * with its darker lower edge and icons, has taken over by the time it arrives, and the viewer's window then goes
     * with nothing left in it. Before, that window faded and slid away with the photo still showing and the small
     * picture came back a moment after: a short jitter on arrival.
     */
    @Test fun aPhotoThatHasArrivedInItsSmallPictureDoesNotMoveAgain() {
        val node = compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").fetchSemanticsNode()
        val tile = android.graphics.Rect(node.positionOnScreen.x.toInt(), node.positionOnScreen.y.toInt(),
            node.positionOnScreen.x.toInt() + node.size.width, node.positionOnScreen.y.toInt() + node.size.height)
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("viewer-more").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        android.os.SystemClock.sleep(600)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shot(): Bitmap = automation.takeScreenshot().let { taken -> taken.copy(Bitmap.Config.ARGB_8888, false).also { taken.recycle() } }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("photo-viewer").performTouchInput { swipeDown(startY = centerY, endY = centerY + 500f, durationMillis = 200) }
        // Across the hand-over: the photo has just come to rest, opaque still; then partly faded; then all but gone.
        var onItsWay = 0
        while (!viewerPhotoArrived()) {
            compose.mainClock.advanceTimeByFrame()
            assertTrue("The photo has not come to rest after ${onItsWay * 16} ms", ++onItsWay < 120)
        }
        compose.mainClock.advanceTimeByFrame()
        android.os.SystemClock.sleep(300)
        val standing = shot()
        compose.mainClock.advanceTimeBy(ViewerHandOverMillis / 2L - 16L)
        android.os.SystemClock.sleep(300)
        val fading = shot()
        compose.mainClock.advanceTimeBy(ViewerHandOverMillis / 2L - 8L)
        android.os.SystemClock.sleep(300)
        val arrived = shot()
        // The next frame closes the viewer. From here in real time: its window goes.
        var steps = 0
        while (compose.onAllNodesWithTag("photo-viewer").fetchSemanticsNodes().isNotEmpty() && steps++ < 30) compose.mainClock.advanceTimeByFrame()
        val started = android.os.SystemClock.uptimeMillis()
        val after = List(8) { (android.os.SystemClock.uptimeMillis() - started) to shot() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        android.os.SystemClock.sleep(1_000)
        val settled = shot()
        compose.onNodeWithTag("photo-viewer").assertDoesNotExist()
        // How far a frame is from the settled page: the share of pixels that differ clearly, inside the small
        // picture's place and in the band around it.
        fun differing(frame: Bitmap, inside: Boolean): Float {
            val band = android.graphics.Rect(tile).apply { inset(-90, -90) }
            var count = 0; var all = 0
            for (y in band.top.coerceAtLeast(0) until band.bottom.coerceAtMost(frame.height) step 2)
                for (x in band.left.coerceAtLeast(0) until band.right.coerceAtMost(frame.width) step 2) {
                    if (tile.contains(x, y) != inside) continue
                    all++
                    val a = frame.getPixel(x, y); val b = settled.getPixel(x, y)
                    val off = maxOf(kotlin.math.abs(Color.red(a) - Color.red(b)), kotlin.math.abs(Color.green(a) - Color.green(b)), kotlin.math.abs(Color.blue(a) - Color.blue(b)))
                    if (off > 24) count++
                }
            return count.toFloat() / all.coerceAtLeast(1)
        }
        val report = buildString {
            append("standing: inside ${differing(standing, true)}, around ${differing(standing, false)}; ")
            append("fading: inside ${differing(fading, true)}, around ${differing(fading, false)}; ")
            append("arrived: inside ${differing(arrived, true)}, around ${differing(arrived, false)}; ")
            after.forEach { (at, frame) -> append("$at ms: inside ${differing(frame, true)}, around ${differing(frame, false)}; ") }
        }
        File(context.getExternalFilesDir(null), "qa").mkdirs()
        (listOf(0L to standing, 0L to fading, 0L to arrived) + after + listOf(9_999L to settled)).forEachIndexed { index, (_, frame) ->
            File(context.getExternalFilesDir(null), "qa/arrival-$index.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertTrue("The viewer never closed", steps < 30)
        assertTrue("While the photo hands over, nothing of it shows beside its small picture: $report",
            differing(standing, false) < .01f && differing(fading, false) < .01f)
        assertTrue("The small picture comes through little by little: $report",
            differing(standing, true) >= differing(fading, true) && differing(fading, true) >= differing(arrived, true))
        assertTrue("The small picture has taken over by the time the viewer goes: $report",
            differing(arrived, true) < .03f && differing(arrived, false) < .01f)
        assertTrue("Nothing moves or changes while the viewer's window goes: $report",
            after.all { (_, frame) -> differing(frame, true) < .03f && differing(frame, false) < .01f })
    }

    /** A GIF from the library plays in the viewer and, swiped down, goes back into its small picture as a photo does. */
    @Test fun anAnimatedPictureGoesBackIntoItsSmallPictureInTheLibrary() {
        val resolver = context.contentResolver
        val published = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "gallery-qa-moving.gif")
            put(MediaStore.Images.Media.MIME_TYPE, "image/gif")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Gallery QA/")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        })!!.also { images += it }
        resolver.openOutputStream(published)!!.use { it.write(android.util.Base64.decode(gif, android.util.Base64.DEFAULT)) }
        resolver.update(published, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        compose.waitUntil(30_000) { compose.onAllNodesWithContentDescription("gallery-qa-moving.gif").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        val node = compose.onNodeWithContentDescription("gallery-qa-moving.gif").fetchSemanticsNode()
        val tile = android.graphics.Rect(node.positionOnScreen.x.toInt(), node.positionOnScreen.y.toInt(),
            node.positionOnScreen.x.toInt() + node.size.width, node.positionOnScreen.y.toInt() + node.size.height)
        compose.onNodeWithContentDescription("gallery-qa-moving.gif").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("viewer-more").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        android.os.SystemClock.sleep(800)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shot(name: String): Bitmap = automation.takeScreenshot().let { taken -> taken.copy(Bitmap.Config.ARGB_8888, false).also { taken.recycle() } }.also { frame ->
            File(context.getExternalFilesDir(null), "qa").mkdirs()
            File(context.getExternalFilesDir(null), "qa/$name.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // Where the GIF is on a screenshot: the box around everything in one of its three colours.
        val colours = listOf(Color.rgb(40, 110, 160), Color.rgb(40, 150, 110), Color.rgb(150, 60, 110))
        fun where(frame: Bitmap): android.graphics.Rect? {
            var box: android.graphics.Rect? = null
            for (y in 0 until frame.height step 3) for (x in 0 until frame.width step 3) {
                val pixel = frame.getPixel(x, y)
                if (colours.any { kotlin.math.abs(Color.red(it) - Color.red(pixel)) < 14 && kotlin.math.abs(Color.green(it) - Color.green(pixel)) < 14 && kotlin.math.abs(Color.blue(it) - Color.blue(pixel)) < 14 })
                    box = (box ?: android.graphics.Rect(x, y, x, y)).apply { union(x, y) }
            }
            return box
        }
        val open = where(shot("library-gif-open"))
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("photo-viewer").performTouchInput { swipeDown(startY = centerY, endY = centerY + 500f, durationMillis = 200) }
        compose.mainClock.advanceTimeBy(64)
        android.os.SystemClock.sleep(300)
        val onItsWay = where(shot("library-gif-landing"))
        var frames = 0
        while (!viewerPhotoArrived()) {
            compose.mainClock.advanceTimeByFrame()
            assertTrue("The GIF has not come to rest after ${frames * 16} ms", ++frames < 120)
        }
        compose.mainClock.advanceTimeByFrame()
        android.os.SystemClock.sleep(300)
        val nearlyThere = where(shot("library-gif-landed"))
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val report = "tile $tile, open $open, on its way $onItsWay, nearly there $nearlyThere"
        assertTrue("Open, it fills the width of the screen: $report", open != null && open.width() > tile.width() * 2)
        assertTrue("On its way it is smaller than open and larger than its small picture: $report",
            onItsWay != null && onItsWay.width() < open!!.width() && onItsWay.width() > tile.width() + 12)
        assertTrue("It ends in the place of its small picture: $report", nearlyThere != null &&
            kotlin.math.abs(nearlyThere.left - tile.left) <= 12 && kotlin.math.abs(nearlyThere.right - tile.right) <= 12 &&
            kotlin.math.abs(nearlyThere.top - tile.top) <= 12 && kotlin.math.abs(nearlyThere.bottom - tile.bottom) <= 12)
    }

    @Test fun foldersOpenTheirPhotosAndSwipeUpOpensMetadata() {
        bottomNavigation("Library").performClick()
        compose.onNodeWithTag("library-shortcut-folders").performClick()
        compose.onNodeWithTag("folder-grid").assertExists()
        compose.onNodeWithText("Gallery QA").performClick()
        compose.onNodeWithContentDescription("Back to folders").assertExists()
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performClick()
        android.os.SystemClock.sleep(450)
        // Swiping up reveals the details below the photo.
        compose.onNodeWithTag("photo-viewer-image").performTouchInput { swipeUp(startY = height * .75f, endY = height * .25f) }
        compose.waitUntil(8_000) { compose.onAllNodesWithText("Photo details").fetchSemanticsNodes().isNotEmpty() }
        // Every category starts collapsed.
        compose.onNodeWithTag("photo-details-list").performScrollToNode(hasContentDescription("Expand Exposure"))
        compose.onNodeWithText("Photo details").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Collapse", substring = true).assertCountEquals(0)
        compose.onNodeWithText("ISO").assertDoesNotExist()
        capture("metadata-collapsed")
        compose.onNodeWithContentDescription("Expand Exposure").performClick()
        compose.onNodeWithTag("photo-details-list").performScrollToNode(hasText("ISO"))
        compose.onNodeWithText("ISO").assertExists()
        capture("metadata-exposure")
        compose.onNodeWithContentDescription("Close details").performClick()
        compose.onNodeWithContentDescription("Close photo").performClick()
        compose.onNodeWithContentDescription("Back to folders").performClick()
        capture("folders")
    }

    @Test fun appearanceChoicesApplyAndPersistWithoutAnAppTitle() {
        compose.onNodeWithText("luma").assertDoesNotExist()
        compose.onNodeWithText("Your library.").assertDoesNotExist()
        openSettings()
        compose.onNodeWithTag("appearance-dark").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("gallery-shell").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Dark appearance"))
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("gallery-shell").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Dark appearance"))
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("gallery-qa-alpine.jpg").fetchSemanticsNodes().isNotEmpty() }
        searchQaPhotos()
        capture("theme-dark")
        openSettings()
        compose.onNodeWithTag("appearance-light").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("gallery-shell").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Light appearance"))
        capture("theme-light")
        openSettings()
        compose.onNodeWithTag("appearance-system").performScrollTo().performClick()
        // Colours: the choice applies at once, survives a restart and can go back to Sage.
        compose.onNodeWithTag("palette-sage").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("palette-blue").performScrollTo().performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(ColorPalette.BLUE, AppPreferences(context).colorPalette()) }
        capture("settings-blue")
        compose.activityRule.scenario.recreate()
        openSettings()
        compose.onNodeWithTag("palette-blue").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("palette-sage").performScrollTo().performClick().assertIsSelected()
        // Pure black: switched on and off again, and remembered.
        compose.onNodeWithTag("pure-black").performScrollTo().assertIsOff().performClick().assertIsOn()
        compose.runOnIdle { assertTrue(AppPreferences(context).pureBlack()) }
        compose.onNodeWithTag("pure-black").performClick().assertIsOff()
        // Light mode has no dark page to make black, so the switch cannot be used there.
        compose.onNodeWithTag("appearance-light").performScrollTo().performClick()
        compose.onNodeWithTag("pure-black").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("appearance-system").performScrollTo().performClick()
        compose.onNodeWithTag("pure-black").performScrollTo().assertIsEnabled()
        // Sharp zoom: on at first, switched off and on again, and remembered.
        compose.onNodeWithTag("sharp-zoom").performScrollTo().assertIsOn().performClick().assertIsOff()
        compose.runOnIdle { assertEquals(false, AppPreferences(context).sharpZoom()) }
        compose.onNodeWithTag("sharp-zoom").performClick().assertIsOn()
        compose.runOnIdle { assertTrue(AppPreferences(context).sharpZoom()) }
        capture("settings")
        compose.onNodeWithContentDescription("Back").performClick()
    }

    @Test fun aSwipeWhileTheDrawerOpensClosesItAtOnceAndATapStillReachesItsItems() {
        val menu = compose.onNodeWithContentDescription("Open navigation menu")
        menu.performClick()
        val countriesY = drawerItem("Countries").getBoundsInRoot().let { (it.top + it.bottom) / 2 }
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithTag("navigation-drawer").assertIsNotDisplayed()
        compose.mainClock.autoAdvance = false
        try {
            /** Starts opening the drawer and returns where its right edge is, still short of where it ends. */
            fun startOpening(): androidx.compose.ui.unit.Dp {
                menu.performClick()
                compose.mainClock.advanceTimeBy(64)
                val bounds = compose.onNodeWithTag("navigation-drawer").getBoundsInRoot()
                assertTrue("The drawer is still on its way in (left ${bounds.left})", bounds.left < (-8).dp)
                return bounds.right
            }
            val edge = startOpening()
            compose.onRoot().performTouchInput { click(Offset(edge.toPx() - 60.dp.toPx(), countriesY.toPx())) }
            compose.mainClock.advanceTimeBy(1_000)
            // The item took the tap: the drawer has closed behind the page it opened.
            compose.onNodeWithTag("navigation-drawer").assertIsNotDisplayed()
            compose.onNodeWithTag("countries-screen").assertExists()
            // A swipe that starts on the drawer, and one that starts on the page beside it.
            for (onDrawer in listOf(true, false)) {
                val edge = startOpening()
                compose.onRoot().performTouchInput {
                    val startX = if (onDrawer) edge.toPx() - 12.dp.toPx() else edge.toPx() + 80.dp.toPx()
                    swipe(Offset(startX, height * .6f), Offset(startX - 48.dp.toPx(), height * .6f), durationMillis = 48)
                }
                compose.mainClock.advanceTimeBy(1_000)
                compose.onNodeWithTag("navigation-drawer").assertIsNotDisplayed()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun swipeDrawerOpensCountriesAndCountryPhotosStayTogether() {
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Has GPS location").fetchSemanticsNodes().size >= 2 }
        compose.onNodeWithTag("gallery-shell").performTouchInput {
            swipe(start = Offset(width * .04f, height * .4f), end = Offset(width * .85f, height * .4f), durationMillis = 450)
        }
        compose.onNodeWithTag("navigation-drawer").assertIsDisplayed()
        capture("navigation-drawer")
        drawerItem("Countries").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("countries-screen").fetchSemanticsNodes().isNotEmpty() }
        // Switching destinations clears the previous query, so restrict the new view again.
        searchQaPhotos()
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("country-AT").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("country-AT").performClick()
        compose.onNodeWithText("Austria").assertExists()
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").assertExists()
        compose.onNodeWithContentDescription("gallery-qa-coast.jpg").assertDoesNotExist()
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onNodeWithTag("navigation-drawer").assertIsDisplayed()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithTag("navigation-drawer").assertIsNotDisplayed()
        // Android Back closes the drawer without leaving the selected country.
        compose.onNodeWithTag("countries-back").assertIsDisplayed()
        compose.onNodeWithText("Austria").assertExists()
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").assertExists()
        compose.onNodeWithContentDescription("gallery-qa-coast.jpg").assertDoesNotExist()
        capture("country-austria")
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("viewer-more").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("1 of 1").assertExists()
        compose.onNodeWithTag("photo-viewer-image").performTouchInput { swipeLeft() }
        // The viewer must not leave Austria and advance to the German coast fixture.
        compose.onNodeWithText("1 of 1").assertExists()
        compose.onAllNodesWithContentDescription("gallery-qa-coast.jpg").assertCountEquals(0)
        compose.onNodeWithContentDescription("Close photo").performClick()
        compose.onNodeWithTag("countries-back").performClick()
        compose.onNodeWithTag("country-DE").assertExists()
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        drawerItem("Library").performClick()
        searchQaPhotos()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("2 PHOTOS").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun anAlbumShowsAllPhotosVideosOrItsFoldersAndOpensAtTheViewLastChosen() {
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performTouchInput { longClick() }
        compose.onNodeWithContentDescription("gallery-qa-coast.jpg").performClick()
        compose.onNodeWithContentDescription("Add selection to album").performClick()
        compose.onNodeWithText("Create new album").performClick()
        compose.onNode(hasSetTextAction() and hasText("Album name")).performTextInput(albumName)
        compose.onNodeWithText("Create & add").performClick()
        compose.waitUntil(10_000) { LibraryStore(context).use { store -> store.albums().any { it.name == albumName && it.photoUris.size == 2 } } }
        bottomNavigation("Albums").performClick()
        compose.onNodeWithText(albumName).performClick()
        // Its actions sit beside its name; no row of their own.
        compose.onNodeWithTag("album-add-photos").assertIsDisplayed()
        compose.onNodeWithContentDescription("Album options").assertIsDisplayed()
        compose.onNodeWithTag("album-view-choice").assert(hasText("All items"))
        capture("album-header")
        // Adding photos opens a page that slides up, as the bin and Settings do.
        compose.onNodeWithTag("album-add-photos").performClick()
        assertSlidesUp("photo-picker")
        compose.onNodeWithContentDescription("Cancel").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("photo-picker").fetchSemanticsNodes().isEmpty() }

        // Videos: the album has none, so the page offers all items again rather than adding photos.
        compose.onNodeWithTag("album-view-choice").performClick()
        compose.onNodeWithTag("album-view-videos").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Nothing in this album fits this view.").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Show all items").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("gallery-qa-coast.jpg").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("album-view-choice").assert(hasText("All items"))

        // Folders: the album's photos by folder; a folder shows its photos from the album, and Back returns to the folders.
        compose.onNodeWithTag("album-view-choice").performClick()
        compose.onNodeWithTag("album-view-folders").performClick()
        val qaFolder = hasText("Gallery QA", substring = true) and hasAnyAncestor(hasTestTag("folder-grid"))
        compose.waitUntil(10_000) { compose.onAllNodes(qaFolder).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("1 FOLDER").assertExists()
        capture("album-folders")
        compose.onNode(qaFolder).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("gallery-qa-alpine.jpg").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("gallery-qa-coast.jpg").assertExists()
        compose.onNodeWithTag("album-view-choice").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back to folders").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(qaFolder).fetchSemanticsNodes().isNotEmpty() }

        // Closed and opened again, the album opens at the view last chosen in it, which is saved with the album.
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithText(albumName).performClick()
        compose.onNodeWithTag("album-view-choice").assert(hasText("Folders"))
        compose.waitUntil(10_000) { compose.onAllNodes(qaFolder).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { LibraryStore(context).use { store -> store.albums().single { it.name == albumName }.view == "FOLDERS" } }
        compose.onNodeWithTag("album-view-choice").performClick()
        compose.onNodeWithTag("album-view-all").performClick()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithText(albumName).performClick()
        compose.onNodeWithTag("album-view-choice").assert(hasText("All items"))
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("gallery-qa-alpine.jpg").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun aTapOnTheLinkedFoldersPageLinksAndUnlinksAFolderAtOnce() {
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performTouchInput { longClick() }
        compose.onNodeWithContentDescription("Add selection to album").performClick()
        compose.onNodeWithText("Create new album").performClick()
        compose.onNode(hasSetTextAction() and hasText("Album name")).performTextInput(albumName)
        compose.onNodeWithText("Create & add").performClick()
        compose.waitUntil(10_000) { LibraryStore(context).use { store -> store.albums().any { it.name == albumName } } }
        bottomNavigation("Albums").performClick()
        compose.onNodeWithText(albumName).performClick()
        compose.onNodeWithContentDescription("Album options").performClick()
        compose.onNodeWithText("Linked folders").performClick()
        compose.onNodeWithTag("linked-folders-page").assertIsDisplayed()
        assertSlidesUp("linked-folders-page")
        compose.onNode(hasContentDescription("Back") and hasAnyAncestor(hasTestTag("linked-folders-page"))).assertIsDisplayed()
        // The test photos are in Pictures/Gallery QA, which may sit inside a Pictures folder that is still closed.
        val folder = hasText("Gallery QA") and hasAnyAncestor(hasTestTag("linked-folders-page"))
        if (compose.onAllNodes(folder).fetchSemanticsNodes().isEmpty()) compose.onNodeWithContentDescription("Show the subfolders of Pictures").performClick()
        compose.onNode(folder).assertIsOff().performClick()
        compose.onNode(folder).assertIsOn()
        compose.waitUntil(10_000) { linkedKeys().any { it.endsWith("Pictures/Gallery QA/") } }
        capture("linked-folders")
        // Back in the album, a photo the folder brings in stays when it is taken out: a note says why, leads to the
        // folder links and is swiped away.
        compose.onNode(hasContentDescription("Back") and hasAnyAncestor(hasTestTag("linked-folders-page"))).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("gallery-qa-alpine.jpg").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performTouchInput { longClick() }
        compose.onNodeWithTag("selection-remove").performClick()
        // The note is a small window of its own, so it also shows above an open photo.
        compose.waitUntil(10_000) { compose.onAllNodesWithText("1 photo stays in the album", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("gallery-note-action").assert(hasText("Linked folders"))
        capture("album-linked-note")
        compose.onNodeWithTag("gallery-note").performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("gallery-note").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").assertExists()
        compose.onNodeWithContentDescription("Album options").performClick()
        compose.onNodeWithText("Linked folders").performClick()
        if (compose.onAllNodes(folder).fetchSemanticsNodes().isEmpty()) compose.onNodeWithContentDescription("Show the subfolders of Pictures").performClick()
        // The page stays open, and a second tap unlinks the folder again.
        compose.onNode(folder).performClick()
        compose.onNode(folder).assertIsOff()
        compose.waitUntil(10_000) { linkedKeys().isEmpty() }
        compose.onNode(hasContentDescription("Back") and hasAnyAncestor(hasTestTag("linked-folders-page"))).performClick()
        compose.onNodeWithTag("linked-folders-page").assertDoesNotExist()
    }

    /** One more in a row and back to what it was, kept in the setting that folders, albums and countries share. */
    private fun twoFingersArrange(tag: String) {
        val before = AppPreferences(context).folderColumns()
        assertTrue("Room for one more", before < 6)
        compose.pinchColumns(tag, .30f, .20f)
        compose.runOnIdle { assertEquals(before + 1, AppPreferences(context).folderColumns()) }
        compose.pinchColumns(tag, .20f, .30f)
        compose.runOnIdle { assertEquals(before, AppPreferences(context).folderColumns()) }
    }

    private fun linkedKeys(): Set<String> = LibraryStore(context).use { store -> store.albums().firstOrNull { it.name == albumName }?.folderKeys.orEmpty() }

    @Test fun albumCoverIsMarkedAndATapChangesItAndItPersists() {
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performTouchInput { longClick() }
        compose.onNodeWithContentDescription("gallery-qa-coast.jpg").performClick()
        compose.onNodeWithContentDescription("Add selection to album").performClick()
        compose.onNodeWithText("Create new album").performClick()
        compose.onNode(hasSetTextAction() and hasText("Album name")).performTextInput(albumName)
        compose.onNodeWithText("Create & add").performClick()
        compose.waitUntil(10_000) {
            LibraryStore(context).use { store -> store.albums().any { it.name == albumName && it.photoUris.containsAll(images.map(Uri::toString)) } }
        }
        // Choosing an existing album happens on a page of album tiles: one tap adds and closes the page.
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performTouchInput { longClick() }
        compose.onNodeWithContentDescription("Add selection to album").performClick()
        compose.onNodeWithTag("album-destination-page").assertIsDisplayed()
        compose.onNodeWithTag("album-destination-new").assertIsDisplayed()
        capture("album-destination")
        twoFingersArrange("album-destination-grid")
        compose.onNodeWithTag("album-destination-page").assertIsDisplayed()
        compose.onNode(hasText(albumName) and hasAnyAncestor(hasTestTag("album-destination-page"))).performClick()
        compose.onNodeWithTag("album-destination-page").assertDoesNotExist()
        compose.onNodeWithContentDescription("Cancel selection").assertDoesNotExist()
        bottomNavigation("Albums").performClick()
        twoFingersArrange("album-grid")
        compose.onNodeWithText(albumName).performClick()
        // Inside an album the one album action is "From album"; "To album" belongs to every other page.
        compose.onNodeWithContentDescription("gallery-qa-coast.jpg").performTouchInput { longClick() }
        compose.onNodeWithTag("selection-remove").assertIsDisplayed()
        compose.onNodeWithTag("selection-album").assertDoesNotExist()
        capture("album-selection")
        compose.onNodeWithContentDescription("Cancel selection").performClick()
        compose.onNodeWithContentDescription("Album options").performClick()
        compose.onNodeWithText("Add home-screen widget").performClick()
        compose.onNodeWithText("Album widget size").assertIsDisplayed()
        // Each size is drawn as the shape it takes on the home screen, and says its size.
        val shapes = listOf("1x1", "2x1", "1x2", "2x2").associateWith { compose.onNodeWithTag("widget-size-$it").assertIsDisplayed().fetchSemanticsNode().size }
        listOf("1x1" to "1 × 1", "2x1" to "2 × 1", "1x2" to "1 × 2", "2x2" to "2 × 2").forEach { (tag, label) -> compose.onNodeWithTag("widget-size-$tag").assertTextEquals(label) }
        assertEquals("1 × 1 is a square", shapes.getValue("1x1").width, shapes.getValue("1x1").height)
        assertEquals("2 × 2 is a square", shapes.getValue("2x2").width, shapes.getValue("2x2").height)
        assertTrue("2 × 1 is twice as wide as high", shapes.getValue("2x1").width > shapes.getValue("2x1").height * 2 && shapes.getValue("2x1").height == shapes.getValue("1x1").height)
        assertTrue("1 × 2 is twice as high as wide", shapes.getValue("1x2").height > shapes.getValue("1x2").width * 2 && shapes.getValue("1x2").width == shapes.getValue("1x1").width)
        assertEquals("2 × 2 is as wide as 2 × 1", shapes.getValue("2x1").width, shapes.getValue("2x2").width)
        capture("widget-sizes")
        compose.onNodeWithText("Cancel").performClick()
        openThumbnailPicker()
        // Before one is chosen the cover is the album's newest photo, and it is marked as the cover. (A tile is clickable, so
        // its picture's name and its mark belong to one node.)
        val markedCover = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Album cover") and hasAnyAncestor(isDialog())
        compose.onAllNodes(markedCover).assertCountEquals(1)
        // A tap makes a photo the cover at once, marks it and leaves the page open.
        compose.onNode(hasContentDescription("gallery-qa-coast.jpg") and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(10_000) { LibraryStore(context).use { it.albums().first { album -> album.name == albumName }.coverUri == images[1].toString() } }
        compose.waitUntil(5_000) { compose.onAllNodes(markedCover and hasContentDescription("gallery-qa-coast.jpg")).fetchSemanticsNodes().size == 1 }
        compose.onAllNodes(markedCover).assertCountEquals(1)
        compose.onAllNodesWithTag("album-cover-picker").assertCountEquals(1)
        compose.onNode(hasContentDescription("Back") and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("album-cover-picker").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Back to albums").performClick()
        capture("album-custom-cover")
        compose.onNodeWithText(albumName).performClick()
        // A restart closes the page for choosing a cover; opened again below, it slides up as if for the first time.
        openThumbnailPicker()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Album options").fetchSemanticsNodes().isNotEmpty() }
        LibraryStore(context).use { assertEquals(images[1].toString(), it.albums().first { album -> album.name == albumName }.coverUri) }
        openThumbnailPicker()
        val markedAfterRestart = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Album cover") and hasAnyAncestor(isDialog())
        compose.waitUntil(5_000) { compose.onAllNodes(markedAfterRestart and hasContentDescription("gallery-qa-coast.jpg")).fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("Reset automatic cover").assertDoesNotExist()
        // Both photos have stars, but while choosing a cover only the cover's label shows on them.
        compose.onAllNodes(hasTestTag("tile-rating") and hasAnyAncestor(isDialog()), useUnmergedTree = true).assertCountEquals(0)
        capture("album-cover-picker")
        compose.onNode(hasContentDescription("Back") and hasAnyAncestor(isDialog())).performClick()
    }

    @Test fun foregroundLibraryAutomaticallyAddsAndRemovesMediaStoreImages() {
        compose.onNodeWithContentDescription("Refresh library").assertDoesNotExist()
        compose.onNodeWithText("2 PHOTOS").assertExists()
        val added = seedImage("gallery-qa-new.jpg", 4, 2)
        images += added
        // No refresh, activity recreation, or navigation: the foreground MediaStore observer
        // must pick up this newly published image and retain the current search.
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("gallery-qa-new.jpg").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("3 PHOTOS").fetchSemanticsNodes().isNotEmpty() }
        capture("library-auto-refresh")
        context.contentResolver.delete(added, null, null)
        images.remove(added)
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("gallery-qa-new.jpg").fetchSemanticsNodes().isEmpty() }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("2 PHOTOS").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun statisticsFollowTheSearchAndOpenTheirPhotos() {
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Has GPS location").fetchSemanticsNodes().size >= 2 }
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        drawerItem("Statistics").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("statistics-screen").fetchSemanticsNodes().isNotEmpty() }
        // Like Countries, the page follows the search, so only the two QA photos count.
        searchQaPhotos()
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Photos") and hasText("2") and hasAnyAncestor(hasTestTag("statistics-overview"))).fetchSemanticsNodes().isNotEmpty() }
        // Both photos' details were read before the page opened, so it has nothing left to fill in.
        compose.onAllNodesWithTag("statistics-reading").assertCountEquals(0)
        capture("statistics")
        // The page builds only the lines on screen; lines further down are reached by scrolling.
        val page = compose.onNodeWithTag("statistics-screen")
        page.performScrollToNode(hasTestTag("stat-camera-gallery test camera"))
        compose.onNodeWithTag("stat-camera-gallery test camera").assert(hasText("Gallery Test Camera")).assert(hasText("2"))
        // Ratings and exposure are for photographers: off at first, one switch away.
        page.performScrollToNode(hasTestTag("statistics-more-sections"))
        compose.onAllNodesWithTag("stat-rating-rating-5").assertCountEquals(0)
        compose.onAllNodesWithTag("stat-aperture-APERTURE-2.8").assertCountEquals(0)
        compose.onNodeWithTag("statistics-more-sections").performClick()
        compose.onNodeWithTag("statistics-section-ratings").performScrollTo().assertIsOff().performClick().assertIsOn()
        compose.onNodeWithTag("statistics-section-aperture").performScrollTo().assertIsOff().performClick().assertIsOn()
        capture("statistics-sections")
        androidx.test.espresso.Espresso.pressBack()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("statistics-sections-sheet").fetchSemanticsNodes().isEmpty() }
        assertEquals(StatisticsSection.defaults + StatisticsSection.RATINGS + StatisticsSection.APERTURE, AppPreferences(context).statisticsSections())
        page.performScrollToNode(hasTestTag("stat-rating-rating-2"))
        compose.onNodeWithTag("stat-rating-rating-5").assert(hasText("5 stars")).assert(hasText("1"))
        compose.onNodeWithTag("stat-rating-rating-2").assert(hasText("2 stars")).assert(hasText("1"))

        // A line opens the library with its filter; the chip reads like one set by hand.
        page.performScrollToNode(hasTestTag("stat-aperture-APERTURE-2.8"))
        compose.onNodeWithTag("stat-aperture-APERTURE-2.8").assert(hasText("f/2.8")).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Aperture = f/2.8").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("2 PHOTOS").fetchSemanticsNodes().isNotEmpty() }
        // Back returns to the statistics, with the search but without the line's filter.
        androidx.test.espresso.Espresso.pressBack()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("statistics-screen").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Aperture = f/2.8").assertCountEquals(0)
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Photos") and hasText("2") and hasAnyAncestor(hasTestTag("statistics-overview"))).fetchSemanticsNodes().isNotEmpty() ||
            compose.onAllNodesWithTag("stat-aperture-APERTURE-2.8").fetchSemanticsNodes().isNotEmpty() }

        // The graph opens the newest month (or year, around New Year's Day) the same way, and is found again as it was.
        fun graph() = compose.onNodeWithTag("statistics-screen").performScrollToNode(hasTestTag("year-graph"))
            .let { compose.onNodeWithTag("year-graph").fetchSemanticsNode().config[SemanticsProperties.StateDescription] }
        // A finger sliding along the graph picks and does not pull the side menu open.
        val before = graph()
        compose.onNodeWithTag("year-graph").performTouchInput { swipe(centerLeft + Offset(width * .1f, 0f), centerRight - Offset(width * .1f, 0f), 400) }
        compose.waitForIdle()
        val picked = graph()
        assertTrue("$before, then $picked", picked != before)
        compose.onAllNodesWithTag("navigation-drawer").fetchSemanticsNodes().forEach { assertTrue(it.positionInRoot.x + it.size.width <= 0f) }
        compose.onNodeWithTag("year-graph-filter").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("statistics-screen").fetchSemanticsNodes().isEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("gallery-qa-alpine.jpg").fetchSemanticsNodes().isNotEmpty() }
        // From the first day to the last: two conditions.
        compose.onNodeWithTag("library-filter-button").assert(hasText("2"))
        capture("graph-filter")
        androidx.test.espresso.Espresso.pressBack()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("statistics-screen").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(picked, graph())
        capture("graph")

        // From below: reached from above, the line would stop under the bar at the bottom.
        compose.onNodeWithTag("statistics-screen").performScrollToNode(hasTestTag("stat-aperture-APERTURE-2.8"))
        compose.onNodeWithTag("statistics-screen").performScrollToNode(hasTestTag("stat-rating-rating-5"))
        compose.onNodeWithTag("stat-rating-rating-5").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("1 PHOTO").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").assertExists()
        compose.onNodeWithContentDescription("gallery-qa-coast.jpg").assertDoesNotExist()
    }

    @Test fun heartsMarkPhotosForTheFavoritesPage() {
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Has GPS location").fetchSemanticsNodes().size >= 2 }
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("viewer-favorite").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("viewer-favorite").assert(hasContentDescription("Add to favorites")).performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("viewer-favorite") and hasContentDescription("Remove from favorites")).fetchSemanticsNodes().isNotEmpty() }
        // The heart lives in Gallery's own list; Android's mark only changes from Settings.
        assertEquals(false, androidFavorite(images[0]))
        capture("viewer-favorite")
        compose.onNodeWithContentDescription("Close photo").performClick()
        // The tile shows the heart as well.
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Favorite", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        drawerItem("Favorites").performClick()
        searchQaPhotos()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("1 PHOTO").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").assertExists()
        compose.onNodeWithContentDescription("gallery-qa-coast.jpg").assertDoesNotExist()
        capture("favorites")

        // A selection removes the heart again, and the photo leaves the page.
        compose.onNodeWithContentDescription("gallery-qa-alpine.jpg").performTouchInput { longClick() }
        compose.onNodeWithTag("selection-favorite").assert(hasContentDescription("Remove from favorites")).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("gallery-qa-alpine.jpg").fetchSemanticsNodes().isEmpty() }
        // Back leaves Favorites for the library, like the Hidden page.
        androidx.test.espresso.Espresso.pressBack()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("All items").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun settingsSyncFavoritesWithAndroidsOwnMark() {
        if (Build.VERSION.SDK_INT < 30) return
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Has GPS location").fetchSemanticsNodes().size >= 2 }
        toggleFavorite("gallery-qa-coast.jpg", hearts = 1)
        assertEquals(false, androidFavorite(images[1]))
        // Android opens its request screen for the mark. With "Media management" allowed (as in Settings) it closes
        // again at once instead of asking, so the test never has to answer it.
        val previousManageMedia = shell("appops get ${context.packageName} MANAGE_MEDIA")
        shell("appops set ${context.packageName} MANAGE_MEDIA allow")
        try {
            openSettings()
            syncRow().assert(hasText("Sync favorites with Android")).assert(hasText("1 change not in Android yet", substring = true)).performClick()
            // The row opens a sheet that explains the sync; only its button starts it.
            compose.onNodeWithTag("settings-favorites-sheet").assertExists()
            compose.onNodeWithText("1 favorite gets Android's mark.").assertExists()
            compose.onNodeWithText("Marks from other apps").assertExists()
            assertEquals(false, androidFavorite(images[1]))
            capture("settings-favorites-sheet")
            syncNow()
            compose.waitUntil(15_000) { androidFavorite(images[1]) == true }
            waitThroughAndroidScreen(hasText("1 change synced with Android"))
            // Once: the library's notes show above every page, so Settings must not show the same note again.
            compose.onAllNodesWithText("1 change synced with Android").assertCountEquals(1)
            compose.waitUntil(10_000) { runCatching { syncRow().assert(hasText("Your favorite is marked in Android")) }.isSuccess }
            // With nothing to sync, the sheet only explains. The note sits over the bottom rows, so it is swiped away
            // first: its own 4 s run on the test's clock, which falls behind real time on a busy emulator.
            compose.onNodeWithTag("gallery-note").performTouchInput { swipeLeft() }
            compose.waitUntil(5_000) { compose.onAllNodesWithText("1 change synced with Android").fetchSemanticsNodes().isEmpty() }
            syncRow().performClick()
            compose.onNodeWithText("Nothing to sync: your favorite is marked in Android.").assertExists()
            compose.onAllNodesWithTag("settings-favorites-sync-now").assertCountEquals(0)
            compose.onNodeWithContentDescription("Close Sync favorites with Android").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("settings-favorites-sheet").fetchSemanticsNodes().isEmpty() }

            // Removing a heart leaves Android's mark until the next sync. One press then adds the new heart's mark and
            // takes the old one away: two of Android's requests, one after the other.
            leaveSettings()
            toggleFavorite("gallery-qa-coast.jpg", hearts = 0)
            toggleFavorite("gallery-qa-alpine.jpg", hearts = 1)
            assertEquals(true, androidFavorite(images[1]))
            openSettings()
            syncRow().assert(hasText("2 changes not in Android yet", substring = true)).performClick()
            compose.onNodeWithText("1 favorite gets Android's mark.", substring = true).assertExists()
            compose.onNodeWithText("1 photo loses the mark Gallery added, because its heart is gone.", substring = true).assertExists()
            syncNow()
            compose.waitUntil(20_000) { androidFavorite(images[0]) == true && androidFavorite(images[1]) == false }
            waitThroughAndroidScreen(hasText("2 changes synced with Android"))
            compose.waitUntil(10_000) { runCatching { syncRow().assert(hasText("Your favorite is marked in Android")) }.isSuccess }

            // The last heart removed: the sync still has its mark to take away.
            leaveSettings()
            toggleFavorite("gallery-qa-alpine.jpg", hearts = 0)
            openSettings()
            syncRow().assert(hasText("1 change not in Android yet", substring = true)).performClick()
            syncNow()
            compose.waitUntil(15_000) { androidFavorite(images[0]) == false }
            waitThroughAndroidScreen(hasText("1 change synced with Android"))
            compose.waitUntil(10_000) { runCatching { syncRow().assert(hasText("No favorites yet")).assertIsEnabled() }.isSuccess }
        } finally {
            if (!previousManageMedia.contains("allow")) shell("appops set ${context.packageName} MANAGE_MEDIA default")
        }
    }

    private fun syncRow() = compose.onNodeWithTag("settings-favorites-android").performScrollTo()

    /** Taps the sheet's button; the sheet closes and the sync starts (Android's screen may be in front meanwhile). */
    private fun syncNow() {
        compose.onNodeWithTag("settings-favorites-sync-now").performScrollTo().performClick()
        compose.waitUntil(15_000) {
            runCatching { compose.onAllNodesWithTag("settings-favorites-sheet").fetchSemanticsNodes().isEmpty() }.getOrDefault(false)
        }
    }

    @Test fun theNavigationBarHoldsThePagesAndLookChosenInSettings() {
        openSettings()
        compose.onNodeWithTag("settings-navigation").performScrollTo().assert(hasText("Library, Albums, Map")).performClick()
        compose.onNodeWithTag("settings-navigation-sheet").assertExists()
        // Library is always there, though it can move; Favorites joins the bar at its end, and the labels go.
        compose.onNodeWithTag("navigation-remove-library", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("navigation-handle-library", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("navigation-item-favorites").performScrollTo().performClick()
        compose.onNode(hasText("Favorites") and hasAnyAncestor(hasTestTag("navigation-preview")), useUnmergedTree = true).assertExists()
        compose.runOnIdle { assertEquals(listOf(NavigationItem.LIBRARY, NavigationItem.ALBUMS, NavigationItem.MAP, NavigationItem.FAVORITES),
            AppPreferences(context).navigationItems()) }
        compose.onNodeWithTag("navigation-labels").performScrollTo().performClick()
        compose.onNodeWithTag("navigation-size").performScrollTo().performClick()
        compose.onNodeWithText("Small").performClick()
        // Five pages fill the bar: the last one waits until another goes.
        compose.onNodeWithTag("navigation-item-countries").performScrollTo().performClick()
        compose.onNodeWithTag("navigation-item-statistics").performScrollTo().assertIsNotEnabled().assert(hasText("Up to 5 pages fit in the bar"))
        compose.onNodeWithTag("navigation-remove-countries", useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithTag("navigation-remove-map", useUnmergedTree = true).performScrollTo().performClick()
        // Dragged by its handle, Favorites moves up past Albums and Library to the front.
        compose.onNodeWithTag("navigation-handle-favorites", useUnmergedTree = true).performScrollTo().performTouchInput {
            swipe(center, center - Offset(0f, 200.dp.toPx()), durationMillis = 600)
        }
        compose.runOnIdle { assertEquals(listOf(NavigationItem.FAVORITES, NavigationItem.LIBRARY, NavigationItem.ALBUMS),
            AppPreferences(context).navigationItems()) }
        capture("settings-navigation-sheet")
        compose.onNodeWithContentDescription("Close Navigation bar").performClick()
        // Back waits for a window with focus; while the sheet's own window is still closing, it can wait in vain.
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("settings-navigation-sheet").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("settings-navigation").assert(hasText("Favorites, Library, Albums"))
        leaveSettings()

        // The bar is lower without labels, and its pages are named for screen readers.
        val bar = compose.onNodeWithTag("floating-navigation").fetchSemanticsNode().boundsInRoot
        assertEquals(with(compose.density) { 60.dp.toPx() }, bar.height, 1.5f)
        compose.onAllNodes(hasText("Albums") and hasAnyAncestor(hasTestTag("floating-navigation")), useUnmergedTree = true).assertCountEquals(0)
        compose.onNode(hasContentDescription("Favorites") and hasAnyAncestor(hasTestTag("floating-navigation"))).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("No favorites yet").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasContentDescription("Favorites") and hasAnyAncestor(hasTestTag("floating-navigation"))).assertIsSelected()
        capture("navigation-favorites")
        compose.onNode(hasContentDescription("Library") and hasAnyAncestor(hasTestTag("floating-navigation"))).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("All items").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(NavigationItem.FAVORITES, NavigationItem.LIBRARY, NavigationItem.ALBUMS), AppPreferences(context).navigationItems())
        // Second in the bar, Library still opens its views with another tap.
        compose.onNode(hasContentDescription("Library") and hasAnyAncestor(hasTestTag("floating-navigation"))).performClick()
        compose.onNodeWithTag("library-shortcut-strip").assertExists()
        capture("navigation-library-second")
        compose.onNode(hasContentDescription("Library") and hasAnyAncestor(hasTestTag("floating-navigation"))).performClick()

        // Map left the bar but still opens from the side menu; it is a page of its own, so nothing in the bar is chosen.
        val barItem = hasAnyAncestor(hasTestTag("floating-navigation"))
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        drawerItem("Map").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(isSelected() and barItem).fetchSemanticsNodes().isEmpty() }
        compose.onAllNodes(isSelected() and barItem).assertCountEquals(0)
        // Countries sits on the library, so Library is shown as chosen for it, as before.
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        drawerItem("Countries").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("Library") and barItem and isSelected()).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun scanLibraryStartsFromItsSheet() {
        openSettings()
        compose.onNodeWithTag("settings-scan").performScrollTo().assert(hasText("Scan library")).performClick()
        // The row explains the scan first; only the sheet's button starts it.
        compose.onNodeWithTag("settings-scan-sheet").assertExists()
        compose.onNodeWithText("What a scan does").assertExists()
        compose.onNodeWithTag("settings-scan").assertIsEnabled()
        capture("settings-scan-sheet")
        compose.onNodeWithTag("settings-scan-now").performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("settings-scan-sheet").fetchSemanticsNodes().isEmpty() }
        // The row shows the scan until it has read the library again.
        compose.waitUntil(30_000) { runCatching { compose.onNodeWithTag("settings-scan").assert(hasText("Photos, videos and metadata")).assertIsEnabled() }.isSuccess }
    }

    /** Selects one photo, taps the selection's heart and waits until [hearts] tiles show one. */
    private fun toggleFavorite(name: String, hearts: Int) {
        compose.onNodeWithContentDescription(name).performTouchInput { longClick() }
        compose.onNodeWithTag("selection-favorite").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Favorite", useUnmergedTree = true).fetchSemanticsNodes().size == hearts }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("selection-favorite").fetchSemanticsNodes().isEmpty() }
    }

    private fun leaveSettings() {
        // Espresso chooses the window for Back once and then waits for that one. Right after a sheet closed, Settings may
        // not have the focus back yet; Espresso then chose the library's window behind it, which never gets the focus.
        compose.waitUntil("Settings has the focus again", 10_000) {
            (compose.onNodeWithTag("settings-page").fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view.hasWindowFocus()
        }
        // Should it fail again, the failure names the windows and the one with focus.
        try {
            androidx.test.espresso.Espresso.pressBack()
        } catch (failure: RuntimeException) {
            throw AssertionError("No window took Back. ${windowFocus()}", failure)
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("gallery-qa-coast.jpg").fetchSemanticsNodes().isNotEmpty() }
    }

    /** The windows on screen and the one with focus, as the window manager sees them. */
    private fun windowFocus() = shell("dumpsys window").lines()
        .filter { "mCurrentFocus" in it || "mFocusedApp" in it || "Window #" in it }.joinToString(" / ") { it.trim() }

    /** Android's own favorite mark for a photo, or null when it cannot be read. */
    private fun androidFavorite(uri: Uri): Boolean? = context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.IS_FAVORITE), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) == 1 else null }

    /** While Android's request screen is briefly in front, the app has no screen to look at; keep waiting. */
    private fun waitThroughAndroidScreen(matcher: SemanticsMatcher) = compose.waitUntil(15_000) {
        runCatching { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    }

    private fun shell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }

    private fun drawerItem(label: String): SemanticsNodeInteraction =
        compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("navigation-drawer")))

    private fun bottomNavigation(label: String): SemanticsNodeInteraction =
        compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("floating-navigation")), useUnmergedTree = true)

    private fun openSettings() {
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        drawerItem("Settings").performClick()
        compose.onNodeWithTag("language-dropdown").assertExists()
    }

    /** Whether the photo swiped down in the viewer has come to rest in the place of its small picture. */
    private fun viewerPhotoArrived(): Boolean = compose.onAllNodesWithTag("photo-viewer-photo", useUnmergedTree = true).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrElse(ViewerArrivedKey) { false } == true

    private fun searchQaPhotos() {
        compose.onNodeWithTag("search-open").performClick()
        compose.onNodeWithTag("search-text").performTextReplacement("gallery-qa-")
        compose.showSearchResults()
    }

    private fun chooseFourStarFavorite() {
        compose.onNode(hasText("4+ stars") and hasAnyAncestor(hasTestTag("search-favorites")))
            .performScrollTo().performClick()
    }

    private fun applyFourStarFavorite() {
        compose.onNodeWithTag("search-open").performClick()
        chooseFourStarFavorite()
        compose.showSearchResults()
    }

    private fun openThumbnailPicker() {
        compose.onNodeWithContentDescription("Album options").performClick()
        capture("album-settings")
        compose.onNodeWithText("Choose album cover").performClick()
        compose.onAllNodesWithText("Album cover").onFirst().assertExists()
        assertSlidesUp("album-cover-picker")
    }

    /** The page with [tag] is a window that slides up and down, as the bin and Settings do. */
    private fun assertSlidesUp(tag: String) {
        val root = compose.onNodeWithTag(tag).fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest
        val window = (root.view.parent as androidx.compose.ui.window.DialogWindowProvider).window
        compose.runOnIdle { assertEquals("$tag slides up", com.luma.gallery.R.style.PageSlideAnimation, window.attributes.windowAnimations) }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        // Compose settles before Android finishes animating dialog windows.
        android.os.SystemClock.sleep(450)
        val dark = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val output = File(context.getExternalFilesDir(null), "qa/$name-${if (dark) "dark" else "light"}.png")
        output.parentFile!!.mkdirs()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try { output.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        finally { screenshot.recycle() }
    }

    private fun seedImage(name: String, rating: Int, variant: Int): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Gallery QA/")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis() - variant * 86_400_000L)
        }
        val collection = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values)!!
        val bitmap = Bitmap.createBitmap(900, 1100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, 1100f,
            if (variant == 0) intArrayOf(Color.rgb(111, 161, 174), Color.rgb(230, 225, 189)) else intArrayOf(Color.rgb(223, 171, 130), Color.rgb(89, 154, 169)), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 900f, 1100f, paint)
        paint.shader = null
        paint.color = Color.rgb(247, 233, 184)
        canvas.drawCircle(680f, 230f, 75f, paint)
        for (layer in 0..3) {
            paint.color = if (variant == 0) Color.rgb(95 - layer * 15, 128 - layer * 15, 117 - layer * 9) else Color.rgb(77 - layer * 10, 130 - layer * 10, 133 - layer * 8)
            val path = Path().apply {
                moveTo(0f, 650f + layer * 120)
                lineTo(200f + layer * 35, 350f + layer * 140)
                lineTo(470f, 650f + layer * 90)
                lineTo(740f - layer * 45, 410f + layer * 125)
                lineTo(900f, 610f + layer * 130)
                lineTo(900f, 1100f); lineTo(0f, 1100f); close()
            }
            canvas.drawPath(path, paint)
        }
        resolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        bitmap.recycle()
        resolver.openFileDescriptor(uri, "rw")!!.use { descriptor ->
            ExifInterface(descriptor.fileDescriptor).apply {
                setAttribute(ExifInterface.TAG_XMP, """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description xmlns:xmp="http://ns.adobe.com/xap/1.0/" xmp:Rating="$rating"/></rdf:RDF></x:xmpmeta>""")
                setAttribute(ExifInterface.TAG_MAKE, "Gallery")
                setAttribute(ExifInterface.TAG_MODEL, "Test Camera")
                setAttribute(ExifInterface.TAG_F_NUMBER, "2.8")
                setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, "200")
                setLatLong(47.2692 + variant, 11.4041 + variant)
                saveAttributes()
            }
        }
        if (Build.VERSION.SDK_INT >= 29) resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        return uri
    }
}

