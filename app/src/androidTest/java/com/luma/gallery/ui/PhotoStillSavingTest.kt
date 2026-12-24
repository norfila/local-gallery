package com.luma.gallery.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luma.gallery.MainActivity
import com.luma.gallery.data.ExternalPhotoContract
import com.luma.gallery.data.ExternalPhotoReader
import com.luma.gallery.data.ExternalPhotoRequest
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A camera asks to show a photo that it is still saving: the file is missing, empty or only partly there. */
@RunWith(AndroidJUnit4::class)
class PhotoStillSavingTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val file = File(context.cacheDir, "still-saving-${SystemClock.uptimeMillis()}.jpg")
    private val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    private val reader = ExternalPhotoReader(context)
    private val request = ExternalPhotoRequest(uri, "image/jpeg")
    private val jpeg = ByteArrayOutputStream().also { out ->
        val bitmap = Bitmap.createBitmap(IntArray(600 * 400) { (it * 7919) or (0xFF shl 24) }, 600, 400, Bitmap.Config.ARGB_8888)
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        bitmap.recycle()
    }.toByteArray()

    @After fun removeFile() { file.delete() }

    @Test fun waitsForAFileThatIsMissingThenEmptyThenHalfThere() = runBlocking {
        val photo = async { reader.readWhenSaved(request, limitMillis = 10_000) }
        delay(500)
        assertFalse("Missing", photo.isCompleted)
        file.writeBytes(ByteArray(0))
        delay(500)
        assertFalse("Empty", photo.isCompleted)
        file.writeBytes(jpeg.copyOf(jpeg.size / 2))
        delay(700)
        assertFalse("Half there", photo.isCompleted)
        file.writeBytes(jpeg)
        assertEquals(600, photo.await()?.width)
    }

    @Test fun givesUpOnAFileThatNeverComesAndDoesNotWaitForAnOldBrokenOne() = runBlocking {
        assertNull(reader.readWhenSaved(request, limitMillis = 600))
        file.writeText("not a picture")
        assertTrue(file.setLastModified(System.currentTimeMillis() - 60_000))
        val start = SystemClock.elapsedRealtime()
        assertNull(reader.readWhenSaved(request, limitMillis = 10_000))
        assertTrue("An old file is not being saved any more", SystemClock.elapsedRealtime() - start < 3_000)
    }

    @Test fun thePhotoOpensByItselfOnceItIsSaved() {
        ActivityScenario.launch<MainActivity>(cameraIntent()).use {
            waitFor("opening-photo")
            compose.onNodeWithText("The photo is still being saved…", useUnmergedTree = true).assertExistsWithin()
            compose.onNodeWithTag("photo-viewer-image").assertDoesNotExist()
            file.writeBytes(jpeg)
            waitFor("photo-viewer-image")
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("opening-photo").fetchSemanticsNodes().isEmpty() }
        }
    }

    @Test fun cancelStopsWaitingForGood() {
        ActivityScenario.launch<MainActivity>(cameraIntent()).use { scenario ->
            waitFor("opening-photo")
            compose.waitUntil(5_000) { runCatching { compose.onNodeWithText("Cancel").assertExists() }.isSuccess }
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithTag("opening-photo").assertDoesNotExist()
            file.writeBytes(jpeg)
            SystemClock.sleep(1_000)
            compose.onNodeWithTag("photo-viewer-image").assertDoesNotExist()
            scenario.onActivity {
                assertNull(it.intent.data)
                // ActivityScenario knows the activity by the intent it was started with, which cancelling used up.
                it.intent = cameraIntent()
            }
        }
    }

    private fun cameraIntent() = Intent(context, MainActivity::class.java).setAction(ExternalPhotoContract.CAMERA_REVIEW_ACTION)
        .setDataAndType(uri, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    private fun waitFor(tag: String) = compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsWithin() =
        compose.waitUntil(5_000) { runCatching { assertExists() }.isSuccess }
}
