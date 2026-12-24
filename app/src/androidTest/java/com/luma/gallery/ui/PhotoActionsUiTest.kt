package com.luma.gallery.ui

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.GalleryViewModel
import com.luma.gallery.MainActivity
import com.luma.gallery.data.AppPreferences
import com.luma.gallery.data.PhotoLayout
import com.luma.gallery.data.StartPage
import com.luma.gallery.video.CountingVideo
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

/** Exercises the real activity against this run's own published JPEG, never existing user files. */
@RunWith(AndroidJUnit4::class)
class PhotoActionsUiTest {
    // Resumes on the main thread, as the app does; otherwise the editor's loaded photo now and then never showed (see SearchWorkspaceTest).
    private val compose = createAndroidComposeRule<MainActivity>(effectContext = StandardTestDispatcher())
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val suffix = UUID.randomUUID().toString().take(8)
    private val photoName = "gallery-actions-$suffix.jpg"
    private val sourcePath = "Pictures/GalleryActions-$suffix/Source/"
    private val destinationName = "GalleryActions-$suffix-Moved"
    private val destinationPath = "Pictures/$destinationName/"
    // A second photo in its own folder, so a selection can be moved out of two folders at once.
    private val secondName = "gallery-actions-$suffix-second.jpg"
    private val secondPath = "Pictures/GalleryActions-$suffix/Second/"
    private lateinit var second: Uri
    private val media = mutableListOf<Uri>()
    private lateinit var source: Uri
    private lateinit var originalBytes: ByteArray
    private lateinit var model: GalleryViewModel

    private val fixtures = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            val preferences = AppPreferences(context)
            val start = preferences.startPage()
            val columns = preferences.photoColumns()
            val folderColumns = preferences.folderColumns()
            val folderLayout = preferences.folderLayout()
            val roundedFolders = preferences.roundedFolderCorners()
            val coverCounts = preferences.showCoverCounts()
            val layout = preferences.photoLayout()
            val favorites = preferences.favoriteFilters()
            try {
                preferences.setStartPage(StartPage.LIBRARY)
                preferences.setPhotoColumns(3)
                preferences.setFolderColumns(2)
                preferences.setFolderLayout(PhotoLayout.GRID)
                preferences.setRoundedFolderCorners(true)
                preferences.setShowCoverCounts(true)
                preferences.setPhotoLayout(PhotoLayout.GRID)
                preferences.setFavoriteFilters(emptyList())
                val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
                if (Build.VERSION.SDK_INT >= 33) {
                    automation.grantRuntimePermission(context.packageName, Manifest.permission.READ_MEDIA_IMAGES)
                    automation.grantRuntimePermission(context.packageName, Manifest.permission.READ_MEDIA_VIDEO)
                } else automation.grantRuntimePermission(context.packageName, Manifest.permission.READ_EXTERNAL_STORAGE)
                source = seedPhoto(photoName, sourcePath)
                second = seedPhoto(secondName, secondPath)
                base.evaluate()
            } finally {
                media.forEach { context.contentResolver.delete(it, null, null) }
                // Copies a failed test did not undo.
                (photosIn(secondPath) + photosIn(destinationPath)).forEach { context.contentResolver.delete(it, null, null) }
                media.clear()
                preferences.setStartPage(start)
                preferences.setPhotoColumns(columns)
                preferences.setFolderColumns(folderColumns)
                preferences.setFolderLayout(folderLayout)
                preferences.setRoundedFolderCorners(roundedFolders)
                preferences.setShowCoverCounts(coverCounts)
                preferences.setPhotoLayout(layout)
                preferences.setFavoriteFilters(favorites)
            }
        }
    } }
    @get:Rule val rules: TestRule = RuleChain.outerRule(fixtures).around(compose)

    @Test fun viewerMoveCanBeCancelledThenMovesOriginalIntoNewFolderWithoutChangingBytesOrUri() {
        openFixture()
        compose.onNodeWithContentDescription(photoName).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("viewer-edit").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("viewer-edit").assertIsDisplayed()
        openMoveDialog()
        enterNewDestination()
        capture("move-photo")
        // Cancel in the name dialog returns to the folder page; its cross then leaves without moving anything.
        compose.onNode(hasText("Cancel") and hasAnyAncestor(hasTestTag("move-new-folder-dialog"))).performClick()
        compose.onNodeWithTag("move-new-folder-dialog").assertDoesNotExist()
        compose.onNode(hasContentDescription("Cancel") and hasAnyAncestor(hasTestTag("move-photo-dialog"))).performClick()
        waitForMoveDialogToClose()
        assertEquals(sourcePath, relativePath())
        assertArrayEquals(originalBytes, originalContents())

        openMoveDialog()
        enterNewDestination()
        compose.onNodeWithTag("confirm-new-folder").performClick()
        // The Undo note shows above the open photo too, and goes by itself.
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("action-note").fetchSemanticsNodes().isNotEmpty() }
        capture("move-undo-viewer")
        waitForMoveDialogToClose()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("action-note").fetchSemanticsNodes().isEmpty() }
        compose.waitUntil(20_000) {
            model.photos.any { it.uri == source.toString() && it.folderKey == "external_primary:$destinationPath" }
        }
        assertEquals(destinationPath, relativePath())
        assertArrayEquals(originalBytes, originalContents())
        compose.runOnIdle {
            val moved = model.photos.single { it.uri == source.toString() }
            assertEquals(destinationName, moved.folder)
            assertEquals(photoName, moved.name)
        }

        compose.onNodeWithContentDescription("Close photo").performClick()
        libraryFolders()
        compose.onNodeWithTag("folder-external_primary:$destinationPath").assertIsDisplayed()
        compose.onNodeWithText(destinationName).assertExists()
        compose.onNodeWithTag("folder-external_primary:$sourcePath").assertDoesNotExist()
    }

    @Test fun selectionMovesIntoATappedFolderAndUndoPutsEachPhotoBack() {
        openFixture("gallery-actions-$suffix")
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription(secondName).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(photoName).performTouchInput { longClick() }
        compose.onNodeWithContentDescription(secondName).performClick()
        compose.onNodeWithText("2 selected").assertExists()
        // The actions sit in a labelled bar where the navigation was.
        compose.onNodeWithTag("floating-navigation").assertDoesNotExist()
        listOf("selection-share", "selection-album", "selection-move", "selection-delete").forEach { compose.onNodeWithTag(it).assertIsDisplayed() }
        compose.onNodeWithTag("selection-remove").assertDoesNotExist()
        capture("selection-bar")

        compose.onNodeWithContentDescription("Move or copy selection").performClick()
        compose.onNodeWithTag("move-subject").assertTextEquals("2 items")
        // Coming from two folders, both stay on offer: part of the selection is not there yet.
        compose.onNodeWithTag("move-folder-$sourcePath").assertExists()
        compose.onNodeWithTag("move-folder-$secondPath").assertExists()
        compose.onNodeWithTag("move-mixed-note").assertDoesNotExist()
        // The page shows the folders that hold media as tiles, with "New folder" first: no empty Pictures or
        // DCIM/Camera. One tap on a folder moves the files there, as a tap on an album adds to it.
        compose.onNodeWithTag("move-new-folder").assertIsDisplayed()
        compose.onNodeWithTag("move-folder-Pictures/").assertDoesNotExist()
        compose.onNodeWithTag("move-folder-DCIM/Camera/").assertDoesNotExist()
        capture("move-selection")
        moveFoldersFollowTheFoldersPage()
        compose.onNodeWithTag("move-folder-$secondPath").performScrollTo().performClick()
        waitForMoveDialogToClose()
        // The note that follows offers to undo, for a short time: each file returns to the folder it came from.
        compose.onNode(hasText("2 items moved to folder") and hasAnyAncestor(hasTestTag("action-note"))).assertExists()
        capture("move-undo-note")
        assertEquals(secondPath, relativePath())
        assertEquals(secondPath, relativePath(second))
        assertArrayEquals(originalBytes, originalContents())
        // The move ends the selection and the navigation is back.
        compose.onNodeWithContentDescription("Cancel selection").assertDoesNotExist()
        compose.onNodeWithTag("selection-bar").assertDoesNotExist()
        compose.onNodeWithTag("floating-navigation").assertIsDisplayed()

        compose.onNode(hasTestTag("gallery-note-action") and hasAnyAncestor(hasTestTag("action-note"))).performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Moved back").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Moved back").fetchSemanticsNodes().isEmpty() }
        compose.waitUntil(20_000) {
            relativePath() == sourcePath && model.photos.any { it.uri == source.toString() && it.folderKey == "external_primary:$sourcePath" }
        }
        assertEquals(secondPath, relativePath(second))
        assertArrayEquals(originalBytes, originalContents())
        compose.onNodeWithTag("action-note").assertDoesNotExist()
    }

    @Test fun viewerCopiesIntoSeveralTickedFoldersAndUndoRemovesTheCopies() {
        openFixture()
        compose.onNodeWithContentDescription(photoName).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("viewer-edit").fetchSemanticsNodes().isNotEmpty() }
        openMoveDialog()
        // It opens for moving, without the folder the photo is in and without the copy button.
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("move-folder-$secondPath").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("move-choice-move").assertIsSelected()
        compose.onNodeWithTag("move-folder-$sourcePath").assertDoesNotExist()
        compose.onNodeWithTag("copy-to-folders").assertDoesNotExist()

        compose.onNodeWithTag("move-choice-copy").performClick()
        compose.onNodeWithTag("copy-to-folders").assertIsNotEnabled()
        compose.onNodeWithTag("move-folder-$sourcePath").performScrollTo().assert(hasText("Already here")).assertIsNotEnabled()
        compose.onNodeWithTag("move-folder-$secondPath").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithTag("copy-to-folders").assert(hasText("Copy to 1 folder", substring = true))
        // A new folder comes ticked, and exists only once something is copied into it.
        enterNewDestination()
        compose.onNodeWithTag("confirm-new-folder").performClick()
        compose.onNodeWithTag("move-folder-$destinationPath").performScrollTo().assertIsOn()
        compose.onNodeWithTag("copy-to-folders").assert(hasText("Copy to 2 folders", substring = true))
        assertTrue(photosIn(destinationPath).isEmpty())
        capture("copy-photo")
        compose.onNodeWithTag("move-choice-copy").performClick()
        compose.onNodeWithTag("copy-to-folders").assert(hasText("Copy to 2 folders", substring = true))
        // Two fingers arrange the folders here as well, for the Folders page too, and neither tick nor untick one.
        compose.pinchColumns("move-folder-grid", .30f, .20f)
        compose.runOnIdle { assertEquals(3, AppPreferences(context).folderColumns()) }
        compose.onNodeWithTag("copy-to-folders").assert(hasText("Copy to 2 folders", substring = true))
        capture("copy-photo-three")
        compose.pinchColumns("move-folder-grid", .20f, .30f)
        compose.runOnIdle { assertEquals(2, AppPreferences(context).folderColumns()) }
        // Changing to Move and back starts over.
        compose.onNodeWithTag("move-choice-move").performClick()
        compose.onNodeWithTag("move-folder-$destinationPath").assertDoesNotExist()
        compose.onNodeWithTag("move-choice-copy").performClick()
        compose.onNodeWithTag("copy-to-folders").assertIsNotEnabled()
        enterNewDestination()
        compose.onNodeWithTag("confirm-new-folder").performClick()
        compose.onNodeWithTag("move-folder-$secondPath").performScrollTo().performClick()
        compose.onNodeWithTag("copy-to-folders").performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("action-note").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("Copied to 2 folders") and hasAnyAncestor(hasTestTag("action-note"))).assertExists()
        capture("copy-undo-viewer")
        assertEquals(sourcePath, relativePath())
        assertArrayEquals(originalBytes, originalContents())
        assertEquals(1, photosIn(destinationPath).size)
        assertEquals(2, photosIn(secondPath).size)

        compose.onNode(hasTestTag("gallery-note-action") and hasAnyAncestor(hasTestTag("action-note"))).performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Copies removed").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(photosIn(destinationPath).isEmpty())
        assertEquals(listOf(second), photosIn(secondPath))
        assertArrayEquals(originalBytes, originalContents())
    }

    @Test fun aCopySavedWhileEditingLiesNextToItsOriginalInTheViewer() {
        openFixture("gallery-actions-$suffix")
        val (edited, other) = compose.runOnIdle { model.photos.filter { it.uri == source.toString() || it.uri == second.toString() } }
        compose.onNodeWithContentDescription(edited.name).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("viewer-edit").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("viewer-edit").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("editor-rotate").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("editor-rotate").performClick()
        compose.onNodeWithTag("editor-save").performClick()
        if (Build.VERSION.SDK_INT >= 30) {
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("editor-save-as-copy").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("editor-save-as-copy").performClick()
        }
        val copy = edited.name.removeSuffix(".jpg") + "_edited_"
        fun shows(name: String) = compose.waitUntil(15_000) {
            compose.onAllNodes(hasContentDescription(name, substring = true) and hasAnyAncestor(hasTestTag("photo-viewer"))).let { nodes ->
                nodes.fetchSemanticsNodes().indices.any { nodes[it].isDisplayed() }
            }
        }
        fun swipe(move: TouchInjectionScope.() -> Unit) = compose.onNodeWithTag("photo-viewer-photo").performTouchInput(move)
        try {
            shows(copy)
            compose.waitUntil(20_000) { model.photos.any { it.name.startsWith(copy) } }
            swipe { swipeLeft() }
            shows(other.name)
            swipe { swipeRight() }
            shows(copy)
            swipe { swipeRight() }
            shows(edited.name)
        } finally {
            photosIn(sourcePath).filter { uri ->
                context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)!!.use { it.moveToFirst() && it.getString(0).startsWith(copy) }
            }.forEach { context.contentResolver.delete(it, null, null) }
        }
    }

    @Test fun aVideoCutAndReplacedFromTheViewerIsShownAnew() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_MEDIA_LOCATION)
        val name = "gallery-actions-$suffix-video.mp4"
        val video = CountingVideo(seconds = 6).create(context, sourcePath, name)
        media += video
        openFixture("gallery-actions-$suffix")
        fun shown() = model.photos.find { it.isVideo && it.uri.endsWith("/${video.lastPathSegment}") }
        compose.waitUntil(20_000) { (shown()?.durationMillis ?: 0) > 5_900 }
        val tile = hasContentDescription(name, substring = true)
        compose.waitUntil(20_000) { compose.onAllNodes(tile).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(tile).onFirst().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("viewer-edit").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("viewer-edit").performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("cut-end").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("cut-end").performSemanticsAction(SemanticsActions.SetProgress) { it(3_000f) }
        compose.onNodeWithTag("cut-save").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("editor-replace").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("editor-replace").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("video-cutter").fetchSemanticsNodes().isEmpty() }
        compose.waitUntil(20_000) { shown()?.durationMillis in 2_900L..3_100L }
        // The viewer's own time comes from the video it has loaded.
        compose.waitUntil(10_000) { compose.onAllNodesWithText("0:03", substring = true).fetchSemanticsNodes().isNotEmpty() }
        CountingVideo.emptyBin(context)
    }

    @Test fun folderColumnSettingChangesActualFolderGridAndPersistsAcrossActivityRecreation() {
        openFixture()
        libraryFolders()
        assertFolderColumns(2)
        val before = compose.onNodeWithTag("folder-external_primary:$sourcePath").fetchSemanticsNode().boundsInRoot.width
        // Folders per row are set on the Folders page, in the arrangement beside the folder count (not in Settings).
        compose.onNodeWithTag("arrangement-button").performClick()
        compose.onNodeWithTag("folder-columns-choice-3").performScrollTo().performClick()
        androidx.test.espresso.Espresso.pressBack()
        assertFolderColumns(3)
        capture("folder-columns")
        val after = compose.onNodeWithTag("folder-external_primary:$sourcePath").fetchSemanticsNode().boundsInRoot.width
        assertTrue("Three columns make folder tiles smaller than two columns", after < before * .8f)
        assertEquals(3, AppPreferences(context).folderColumns())
        // Android 12+: Settings shows whether Android still asks before every move and delete, and leads to its switch.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            compose.onNodeWithContentDescription("Open navigation menu").performClick()
            compose.onNode(hasText("Settings") and hasAnyAncestor(hasTestTag("navigation-drawer"))).performClick()
            compose.onNodeWithTag("media-management-access").performScrollTo().assertIsDisplayed()
            compose.onNode(hasText("Move and delete without asking") and hasAnyAncestor(hasTestTag("media-management-access")), useUnmergedTree = true).assertExists()
            capture("settings-media-management")
            compose.onNodeWithContentDescription("Back").performClick()
        }

        // As with photos, two fingers do the same, without opening a folder.
        compose.pinchColumns("folder-grid", .20f, .30f)
        assertFolderColumns(2)
        compose.pinchColumns("folder-grid", .30f, .20f)
        assertFolderColumns(3)

        compose.activityRule.scenario.recreate()
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("folder-grid").fetchSemanticsNodes().isNotEmpty() }
        assertFolderColumns(3)
        compose.onNodeWithTag("arrangement-button").performClick()
        compose.onNodeWithTag("folder-columns-choice-3").performScrollTo().assertIsSelected()
        androidx.test.espresso.Espresso.pressBack()
    }

    @Test fun folderArrangementSwitchesToListAndFolderInfoShowsThePath() {
        openFixture()
        libraryFolders()
        compose.onNodeWithTag("arrangement-button").performClick()
        compose.onNodeWithTag("folder-layout-sheet").assertExists()
        compose.onNodeWithTag("folder-layout-list").performClick()
        // Masonry is not offered for folders, and the per-row choice stays greyed in list mode, so the window keeps its size.
        compose.onNodeWithTag("folder-layout-masonry").assertDoesNotExist()
        compose.onNodeWithTag("folder-columns-choice-3").assertIsNotEnabled()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithTag("folder-grid").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "List"))
        assertEquals(PhotoLayout.LIST, AppPreferences(context).folderLayout())
        // The number of items can be switched off, for folders, albums and countries together.
        val countTag = "folder-count-external_primary:$sourcePath"
        compose.onNodeWithTag(countTag, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("arrangement-button").performClick()
        compose.onNodeWithTag("show-cover-counts").performScrollTo().performClick()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithTag(countTag, useUnmergedTree = true).assertDoesNotExist()
        assertEquals(false, AppPreferences(context).showCoverCounts())
        // The path is not under the folder name any more; the info button shows it.
        compose.onNodeWithText(sourcePath.trimEnd('/')).assertDoesNotExist()
        compose.onNodeWithTag("folder-external_primary:$sourcePath").performClick()
        compose.onNodeWithTag("folder-info").performClick()
        compose.onNodeWithTag("folder-info-dialog").assertExists()
        compose.onNodeWithText("Internal storage · ${sourcePath.trimEnd('/')}").assertExists()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Back to folders").performClick()
    }

    private fun photosIn(path: String): List<Uri> {
        val images = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return context.contentResolver.query(images, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf(path), null)!!
            .use { cursor -> buildList { while (cursor.moveToNext()) add(android.content.ContentUris.withAppendedId(images, cursor.getLong(0))) } }
    }

    private fun openMoveDialog() {
        compose.onNodeWithTag("viewer-more").performClick()
        compose.onNodeWithTag("viewer-menu-move").performClick()
    }

    private fun openFixture(search: String = photoName) {
        compose.runOnIdle { model = ViewModelProvider(compose.activity)[GalleryViewModel::class.java] }
        compose.waitUntil(20_000) {
            model.photos.any { it.uri == source.toString() } && compose.onAllNodesWithTag("search-open").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("search-open").performClick()
        compose.onNodeWithTag("search-text").performTextReplacement(search)
        compose.showSearchResults()
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription(photoName).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun enterNewDestination() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("move-new-folder").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("move-new-folder").performScrollTo().performClick()
        compose.onNodeWithTag("confirm-new-folder").assertIsNotEnabled()
        compose.onNodeWithTag("move-folder-name").performTextReplacement(destinationName)
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        compose.onNodeWithTag("confirm-new-folder").assertIsEnabled()
    }

    private fun waitForMoveDialogToClose() {
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("move-photo-dialog").fetchSemanticsNodes().isEmpty() }
    }

    private fun libraryFolders() {
        compose.onNode(hasText("Library") and hasAnyAncestor(hasTestTag("floating-navigation")), useUnmergedTree = true).performClick()
        compose.onNodeWithTag("library-shortcut-folders").performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("folder-grid").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun assertFolderColumns(columns: Int) = compose.onNodeWithTag("folder-grid")
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Folders, $columns columns"))

    private fun relativePath(uri: Uri = source): String = context.contentResolver.query(uri,
        arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)!!.use { cursor ->
        assertTrue(cursor.moveToFirst()); cursor.getString(0)
    }

    private fun originalContents(): ByteArray = context.contentResolver.openInputStream(source)!!.use { it.readBytes() }

    /** The move page shows folders as the Folders page is arranged: tiles per row, a list, and with or without numbers. */
    private fun moveFoldersFollowTheFoldersPage() {
        fun width() = compose.onNodeWithTag("move-new-folder").fetchSemanticsNode().size.width
        val folder = compose.onNodeWithTag("move-folder-$secondPath")
        val twoPerRow = width()
        folder.performScrollTo().assert(hasText("1") and hasText(secondPath.trimEnd('/')))
        compose.runOnIdle { model.changeFolderColumns(4) }
        compose.waitForIdle()
        assertTrue("Four per row are smaller than two", width() < twoPerRow * 0.6f)
        capture("move-selection-four")
        compose.runOnIdle { model.changeFolderLayout(PhotoLayout.LIST) }
        compose.waitForIdle()
        assertTrue("A list row is wider than a tile", width() > twoPerRow * 1.5f)
        folder.performScrollTo().assert(hasText("1 item") and hasText(secondPath.trimEnd('/')))
        capture("move-selection-list")
        compose.runOnIdle { model.changeShowCoverCounts(false) }
        folder.performScrollTo().assert(!hasText("1 item") and hasText(secondPath.trimEnd('/')))
        compose.runOnIdle { model.changeShowCoverCounts(true); model.changeFolderLayout(PhotoLayout.GRID); model.changeFolderColumns(2) }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        android.os.SystemClock.sleep(450)
        val configuration = context.resources.configuration
        val dark = configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val output = File(context.getExternalFilesDir(null), "qa/$name-${if (dark) "dark" else "light"}.png")
        output.parentFile!!.mkdirs()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try { output.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        finally { screenshot.recycle() }
    }

    private fun seedPhoto(name: String, path: String): Uri {
        originalBytes = ByteArrayOutputStream().use { output ->
            Bitmap.createBitmap(480, 360, Bitmap.Config.ARGB_8888).let { bitmap ->
                bitmap.eraseColor(Color.rgb(82, 132, 106))
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)
                bitmap.recycle()
            }
            output.toByteArray()
        }
        val resolver = context.contentResolver
        val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, path)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }))
        media += uri
        requireNotNull(resolver.openOutputStream(uri)).use { it.write(originalBytes) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        return uri
    }
}
