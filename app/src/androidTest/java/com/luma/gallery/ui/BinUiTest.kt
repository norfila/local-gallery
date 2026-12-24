package com.luma.gallery.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.MediaBin
import com.luma.gallery.data.ThemeMode
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Uses a photo this test inserts and bins itself, so it needs no consent from Android. */
class BinUiTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val suffix = UUID.randomUUID().toString().take(8)
    private val created = mutableListOf<Uri>()

    @After fun clean() {
        created.forEach { runCatching { context.contentResolver.delete(it, null, null) } }
    }

    @Test fun selectedItemsShowTheirCountOnTopAndActionsInTheBarAndDeletingForeverAsksFirst() {
        assumeTrue(MediaBin.supported && com.luma.gallery.data.MediaManagement.supported)
        val name = "bin-ui-$suffix.jpg"
        val uri = insertBinned(name)
        val previous = shell("appops get ${context.packageName} MANAGE_MEDIA")
        // With media management allowed Android deletes without asking, so Gallery has to ask.
        shell("appops set ${context.packageName} MANAGE_MEDIA allow")
        try {
            compose.setContent { GalleryTheme(ThemeMode.LIGHT) { BinScreen(3, {}, {}, {}) } }
            compose.waitUntil(15_000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(name)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("selection-bar").assertDoesNotExist()
            compose.onNodeWithContentDescription(name).performClick()
            compose.onNodeWithText("1 selected").assertExists()
            compose.onNodeWithTag("selection-bar").assertExists()
            compose.onNodeWithTag("bin-restore").assertExists()
            capture("bin-selection")
            compose.onNodeWithTag("bin-delete-forever").performClick()
            compose.onNodeWithText("1 item will be deleted forever.").assertExists()
            capture("bin-delete-forever-question")
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithTag("bin-delete-forever-confirm").assertDoesNotExist()
            compose.onNodeWithContentDescription(name).assertExists()
            compose.onNodeWithTag("bin-delete-forever").performClick()
            compose.onNodeWithTag("bin-delete-forever-confirm").performClick()
            compose.waitUntil(15_000) { !exists(uri) }
            compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag("selection-bar")).fetchSemanticsNodes().isEmpty() }
        } finally {
            if (!previous.contains("allow")) shell("appops set ${context.packageName} MANAGE_MEDIA default")
        }
    }

    /** A photo deleted by mistake a moment ago is the first one, without a number on it; the rest is told on request. */
    @Test fun theLastDeletedPhotoComesFirstAndTheDateIsShownWhenSelected() {
        assumeTrue(MediaBin.supported)
        val before = "bin-before-$suffix.jpg"
        val after = "bin-after-$suffix.jpg"
        insertBinned(before)
        // Android notes the time in whole seconds.
        Thread.sleep(1_100)
        insertBinned(after)
        compose.setContent { GalleryTheme(ThemeMode.LIGHT) { androidx.compose.material3.Surface { BinScreen(3, {}, {}, {}) } } }
        compose.waitUntil(15_000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(before)).fetchSemanticsNodes().isNotEmpty() }
        val first = compose.onNodeWithContentDescription(after).fetchSemanticsNode().positionInRoot
        val second = compose.onNodeWithContentDescription(before).fetchSemanticsNode().positionInRoot
        assertTrue("$first $second", first.y == second.y && first.x < second.x)
        compose.onNodeWithText("Recently deleted").assertExists()
        compose.onNodeWithText("Empty bin").assertExists()
        compose.onNodeWithText("30 days", substring = true).assertDoesNotExist()
        capture("bin")
        compose.onNodeWithTag("bin-info").performClick()
        compose.onNodeWithTag("bin-explanation").assertExists()
        capture("bin-info")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("bin-explanation")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription(after).performClick()
        val day = java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "dMMMM"))
            .format(java.time.LocalDate.now().plusDays(30))
        compose.onNodeWithTag("bin-deletion-date").assertTextEquals("Will be deleted forever on $day")
        capture("bin-selected-date")
    }

    private fun exists(uri: Uri): Boolean {
        val args = android.os.Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
        return context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), args, null).use { (it?.count ?: 0) > 0 }
    }

    private fun insertBinned(name: String): Uri {
        val resolver = context.contentResolver
        val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/GalleryBinUi-$suffix/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        created += uri
        requireNotNull(resolver.openOutputStream(uri)).use { output ->
            Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF4F7D58.toInt()) }.compress(Bitmap.CompressFormat.JPEG, 90, output)
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, 1) }, null, null)
        return uri
    }

    private fun shell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val output = File(context.getExternalFilesDir(null), "qa/$name.png")
        output.parentFile!!.mkdirs()
        try { output.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        finally { screenshot.recycle() }
    }
}
