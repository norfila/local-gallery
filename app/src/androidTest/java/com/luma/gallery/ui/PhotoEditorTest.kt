package com.luma.gallery.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.centerRight
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.data.Photo
import com.luma.gallery.data.ThemeMode
import com.luma.gallery.image.centeredCrop
import com.luma.gallery.image.EditGeometry
import com.luma.gallery.image.HIDE_BLOCKS
import com.luma.gallery.image.HiddenPart
import com.luma.gallery.image.HideKind
import com.luma.gallery.image.InkPoint
import com.luma.gallery.image.InkStroke
import com.luma.gallery.image.PhotoAdjust
import com.luma.gallery.image.PhotoEdits
import com.luma.gallery.image.PhotoLook
import com.luma.gallery.image.PhotoText
import com.luma.gallery.image.TextBlock
import com.luma.gallery.image.loadEditingBitmap
import com.luma.gallery.image.renderPhotoEdits
import com.luma.gallery.image.saveEditedCopy
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class PhotoEditorTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun penStaysOnItsSourcePixelsWhenRotatedAndCenterCropped() {
        val source = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val ink = InkStroke(listOf(InkPoint(.25f, .25f), InkPoint(.25f, .75f)), Color.RED, .05f)
        val rotated = renderPhotoEdits(source, PhotoEdits(quarterTurns = 1, strokes = listOf(ink)))
        assertEquals(200, rotated.width)
        assertEquals(300, rotated.height)
        assertEquals(Color.RED, rotated.getPixel(100, 75))
        assertEquals(Color.BLUE, rotated.getPixel(100, 225))
        val crop = renderPhotoEdits(source, PhotoEdits(quarterTurns = 1, crop = centeredCrop(1f, 200f, 300f), strokes = listOf(ink)))
        assertEquals(200, crop.width)
        assertEquals(200, crop.height)
        assertEquals(Color.RED, crop.getPixel(100, 25))
        assertEquals(Color.BLUE, source.getPixel(75, 100))
        val geometry = EditGeometry(300, 200, PhotoEdits(quarterTurns = 1, crop = centeredCrop(1f, 200f, 300f)))
        val viewport = geometry.viewport(500f, 300f)
        val mapped = geometry.sourcePoint(viewport.centerX(), viewport.top + viewport.height() * .125f, viewport)
        assertEquals(.25f, mapped.x, .001f)
        assertEquals(.5f, mapped.y, .001f)
        rotated.recycle(); crop.recycle(); source.recycle()
    }

    @Test fun largeExifRotatedJpegIsOrientedAndBoundedWithoutChangingSource() = runBlocking {
        val original = sourceFile(5000, 1000, rotated = true)
        try {
            val before = original.readBytes()
            val bitmap = loadEditingBitmap(context, Uri.fromFile(original))
            assertTrue("EXIF rotation is applied", bitmap.height > bitmap.width)
            assertTrue("Working image is bounded", max(bitmap.width, bitmap.height) <= 4096)
            assertArrayEquals(before, original.readBytes())
            bitmap.recycle()
        } finally { original.delete() }
    }

    @Test fun savePublishesSeparateJpegWithCropInkAndCaptureMetadata() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val original = sourceFile(300, 200)
        var saved: Uri? = null
        try {
            val before = original.readBytes()
            val photo = photo(original)
            val bitmap = loadEditingBitmap(context, Uri.parse(photo.uri))
            saved = saveEditedCopy(context, photo, bitmap, PhotoEdits(crop = centeredCrop(1f, 300f, 200f),
                strokes = listOf(InkStroke(listOf(InkPoint(.5f, .5f)), Color.RED, .2f)))).uri
            assertNotEquals(Uri.parse(photo.uri), saved)
            context.contentResolver.query(saved!!, arrayOf(MediaStore.Images.Media.IS_PENDING, MediaStore.Images.Media.RELATIVE_PATH,
                MediaStore.Images.Media.MIME_TYPE), null, null, null)!!.use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
                assertEquals("Pictures/Gallery/", cursor.getString(1))
                assertEquals("image/jpeg", cursor.getString(2))
            }
            val decoded = context.contentResolver.openInputStream(saved!!).use { BitmapFactory.decodeStream(it) }!!
            assertEquals(200, decoded.width)
            assertEquals(200, decoded.height)
            val center = decoded.getPixel(100, 100)
            assertTrue(Color.red(center) > 220 && Color.blue(center) < 30)
            context.contentResolver.openInputStream(saved!!).use { stream ->
                val exif = ExifInterface(stream!!)
                assertEquals("Editor test camera", exif.getAttribute(ExifInterface.TAG_MODEL))
                assertEquals(ExifInterface.ORIENTATION_NORMAL, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
            }
            assertArrayEquals(before, original.readBytes())
            decoded.recycle(); bitmap.recycle()
        } finally {
            saved?.let { context.contentResolver.delete(it, null, null) }
            original.delete()
        }
    }

    @Test fun originalUriIsNeverAcceptedAsAnExportTarget() = runBlocking {
        val original = sourceFile(100, 100)
        val bitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        try {
            val before = original.readBytes()
            var rejected = false
            try { saveEditedCopy(context, photo(original), bitmap, PhotoEdits(), Uri.fromFile(original)) }
            catch (_: IllegalArgumentException) { rejected = true }
            assertTrue(rejected)
            assertArrayEquals(before, original.readBytes())
        } finally { bitmap.recycle(); original.delete() }
    }

    @Test fun aliasOfOriginalFileIsRejectedBeforeTruncationOrCleanup() = runBlocking {
        val original = sourceFile(100, 100)
        val bitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        try {
            val before = original.readBytes()
            val alias = Uri.fromFile(original).buildUpon().fragment("different-uri-same-file").build()
            assertNotEquals(Uri.fromFile(original), alias)
            var rejected = false
            try { saveEditedCopy(context, photo(original), bitmap, PhotoEdits(), alias) }
            catch (_: IllegalArgumentException) { rejected = true }
            assertTrue(rejected)
            assertTrue(original.exists())
            assertArrayEquals(before, original.readBytes())
        } finally { bitmap.recycle(); original.delete() }
    }

    @Test fun drawingUndoRotationAndSaveCopyWorkInTheEditor() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val original = sourceFile(300, 200)
        val before = original.readBytes()
        val saved = AtomicReference<Uri?>(null)
        try {
            compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoEditor(photo(original), {}, { uri, _ -> saved.set(uri) }) } }
            compose.waitUntil(10_000) { compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "editor-canvas")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("editor-tool-draw").performClick()
            compose.onNodeWithTag("editor-canvas").performTouchInput {
                swipe(center - Offset(width * .1f, 0f), center + Offset(width * .1f, 0f), durationMillis = 250)
            }
            compose.onNodeWithTag("editor-canvas").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Drawings: 1, texts: 0, 0 degrees, not cropped"))
            compose.onNodeWithTag("editor-undo").performClick()
            compose.onNodeWithTag("editor-canvas").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Drawings: 0, texts: 0, 0 degrees, not cropped"))
            compose.onNodeWithTag("editor-tool-crop").performClick()
            compose.onNodeWithTag("editor-rotate").performClick()
            compose.onNodeWithTag("editor-shapes").performClick()
            compose.onNodeWithTag("editor-ratio-SQUARE").performClick()
            compose.onNodeWithTag("editor-canvas").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Drawings: 0, texts: 0, 90 degrees, cropped to 200 × 200 px"))
            captureEditor()
            saveAsCopy()
            compose.waitUntil(15_000) { saved.get() != null }
            assertArrayEquals(before, original.readBytes())
            assertFalse("Original stays present", !original.exists())
        } finally {
            saved.get()?.let { context.contentResolver.delete(it, null, null) }
            original.delete()
        }
    }

    @Test fun cropFrameIsDraggedFreelyLockedToARatioAndReset() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val original = sourceFile(300, 200)
        val saved = AtomicReference<Uri?>(null)
        try {
            compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoEditor(photo(original), {}, { uri, _ -> saved.set(uri) }) } }
            compose.waitUntil(10_000) { compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "editor-canvas")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("editor-hint").assertTextEquals("Drag the edges to crop")
            // Drag the top-left corner 30 % inward: 300 × 200 becomes 210 × 140.
            compose.onNodeWithTag("editor-canvas").performTouchInput {
                val viewport = EditGeometry(300, 200, PhotoEdits()).viewport(width.toFloat(), height.toFloat())
                val corner = Offset(viewport.left + 2f, viewport.top + 2f)
                swipe(corner, corner + Offset(viewport.width() * .3f, viewport.height() * .3f), durationMillis = 300)
            }
            compose.onNodeWithTag("editor-canvas").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Drawings: 0, texts: 0, 0 degrees, cropped to 210 × 140 px"))
            // Whoever has cropped knows how.
            compose.onNodeWithTag("editor-hint").assertDoesNotExist()
            captureEditor()
            compose.onNodeWithTag("editor-shapes").performClick()
            compose.onNodeWithTag("editor-ratio-SQUARE").performClick()
            compose.onNodeWithTag("editor-canvas").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Drawings: 0, texts: 0, 0 degrees, cropped to 200 × 200 px"))
            compose.onNodeWithTag("editor-shapes-close").performClick()
            compose.onNodeWithTag("editor-reset").performClick()
            compose.onNodeWithTag("editor-canvas").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Drawings: 0, texts: 0, 0 degrees, not cropped"))
            // Undo brings the free crop back, and the saved copy has exactly that size.
            compose.onNodeWithTag("editor-undo").performClick()
            compose.onNodeWithTag("editor-undo").performClick()
            compose.onNodeWithTag("editor-canvas").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Drawings: 0, texts: 0, 0 degrees, cropped to 210 × 140 px"))
            saveAsCopy()
            compose.waitUntil(15_000) { saved.get() != null }
            val decoded = context.contentResolver.openInputStream(saved.get()!!).use { BitmapFactory.decodeStream(it) }!!
            assertEquals(210, decoded.width)
            assertEquals(140, decoded.height)
            decoded.recycle()
        } finally {
            saved.get()?.let { context.contentResolver.delete(it, null, null) }
            original.delete()
        }
    }

    @Test fun closingWithUnsavedEditsAsksFirstAndBackDoesNotLoseThem() {
        val original = sourceFile(300, 200)
        val dismissed = AtomicReference(false)
        try {
            compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoEditor(photo(original), { dismissed.set(true) }, { _, _ -> }) } }
            compose.waitUntil(10_000) { compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "editor-canvas")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("editor-tool-draw").performClick()
            compose.onNodeWithTag("editor-canvas").performTouchInput {
                swipe(center - Offset(width * .1f, 0f), center + Offset(width * .1f, 0f), durationMillis = 250)
            }
            compose.onNodeWithTag("editor-close").performClick()
            compose.onNodeWithTag("editor-discard-dialog").assertExists()
            compose.onNodeWithTag("editor-keep").performClick()
            compose.onNodeWithTag("editor-discard-dialog").assertDoesNotExist()
            compose.onNodeWithTag("editor-canvas").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Drawings: 1, texts: 0, 0 degrees, not cropped"))
            assertFalse(dismissed.get())
            // The system back gesture asks too, instead of silently dropping the drawing.
            androidx.test.espresso.Espresso.pressBack()
            compose.onNodeWithTag("editor-discard-dialog").assertExists()
            compose.onNodeWithTag("editor-discard").performClick()
            compose.waitForIdle()
            assertTrue(dismissed.get())
        } finally { original.delete() }
    }

    @Test fun closingWithoutEditsDoesNotAsk() {
        val original = sourceFile(300, 200)
        val dismissed = AtomicReference(false)
        try {
            compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoEditor(photo(original), { dismissed.set(true) }, { _, _ -> }) } }
            compose.waitUntil(10_000) { compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "editor-canvas")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("editor-close").performClick()
            compose.waitForIdle()
            assertTrue(dismissed.get())
            compose.onNodeWithTag("editor-discard-dialog").assertDoesNotExist()
        } finally { original.delete() }
    }

    @Test fun aSecondTapOnAShapeSwapsWidthAndHeight() = editing(300, 200) {
        compose.onNodeWithTag("editor-shapes").performClick()
        compose.onNodeWithTag("editor-ratio-THREE_FOUR").assertDoesNotExist()
        compose.onNodeWithTag("editor-ratio-FOUR_THREE").performClick()
        assertState("Drawings: 0, texts: 0, 0 degrees, cropped to 267 × 200 px")
        compose.onNodeWithTag("editor-ratio-FOUR_THREE").performClick()
        assertState("Drawings: 0, texts: 0, 0 degrees, cropped to 150 × 200 px")
        compose.onNodeWithTag("editor-ratio-THREE_FOUR").assertIsSelected()
    }

    @Test fun mirrorColorsAndLooksReachTheSavedPixels() {
        val source = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(200, 100, 50))
            Canvas(this).drawRect(0f, 0f, 100f, 200f, android.graphics.Paint().apply { color = Color.rgb(20, 20, 200) })
        }
        fun pixel(edits: PhotoEdits, x: Int, y: Int) = renderPhotoEdits(source, edits).let { image -> image.getPixel(x, y).also { image.recycle() } }
        assertTrue("The blue left side is on the right", Color.blue(pixel(PhotoEdits(mirrored = true), 280, 100)) > 150)
        assertTrue(Color.red(pixel(PhotoEdits(mirrored = true), 20, 100)) > 150)
        // Turned to the right and then mirrored: the left side, first on top, stays on top.
        assertTrue(Color.blue(pixel(PhotoEdits().turned().flipped(), 100, 20)) > 150)
        val grey = pixel(PhotoEdits(look = PhotoLook.MONO), 200, 100)
        assertTrue(kotlin.math.abs(Color.red(grey) - Color.blue(grey)) <= 1)
        assertTrue(Color.red(pixel(PhotoEdits(adjust = PhotoAdjust(brightness = 50)), 200, 100)) > 225)
        // Ink keeps its own colour.
        val ink = PhotoEdits(look = PhotoLook.MONO, strokes = listOf(InkStroke(listOf(InkPoint(.5f, .5f)), Color.RED, .2f)))
        assertEquals(Color.RED, pixel(ink, 150, 100))
        source.recycle()
    }

    @Test fun lettersAreNeverMirroredAndPreviewAndCopyBreakLinesAlike() {
        val source = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val text = PhotoText(1, "Fjord", Color.BLACK, false, .2f, 8f, InkPoint(.5f, .5f), 0f)
        val plain = renderPhotoEdits(source, PhotoEdits(texts = listOf(text)))
        val mirrored = renderPhotoEdits(source, PhotoEdits(mirrored = true, texts = listOf(text)))
        var different = 0
        var dark = 0
        for (y in 0 until 400) for (x in 0 until 400) {
            val a = Color.red(plain.getPixel(x, y)); val b = Color.red(mirrored.getPixel(x, y))
            if (a < 128) dark++
            if (kotlin.math.abs(a - b) > 128) different++
        }
        assertTrue("The text is there ($dark)", dark > 1000)
        assertTrue("The letters read the same in the mirrored photo ($different of $dark)", different < dark / 20)
        val long = text.copy(text = "A longer text that needs more than one line", wrap = 5f)
        assertEquals(TextBlock(long).height, TextBlock(long.copy(size = .02f)).height, 0f)
        assertTrue(TextBlock(long).height > TextBlock(text).height * 2)
        plain.recycle(); mirrored.recycle(); source.recycle()
    }

    @Test fun textIsWrittenMovedChangedAndRemovedOnThePhoto() = editing(300, 200) {
        compose.onNodeWithTag("editor-tool-text").performClick()
        compose.onNodeWithTag("editor-canvas").performTouchInput { click(center) }
        compose.onNodeWithTag("editor-text-field").performTextInput("At the lake")
        captureEditor("text-typing")
        compose.onNodeWithTag("editor-text-done").performClick()
        assertState("Drawings: 0, texts: 1, 0 degrees, not cropped")
        compose.onNodeWithTag("editor-text-boxed").performClick().assertIsSelected()
        captureEditor("text")
        // The text goes with the finger, as one step.
        compose.onNodeWithTag("editor-canvas").performTouchInput { swipe(center, center + Offset(0f, 150f), durationMillis = 300) }
        compose.onNodeWithTag("editor-canvas").performTouchInput { click(center + Offset(0f, 150f)) }
        compose.onNodeWithTag("editor-text-field").assertTextEquals("At the lake")
        compose.onNodeWithTag("editor-text-field").performTextInput("!")
        compose.onNodeWithTag("editor-close").performClick()
        compose.onNodeWithTag("editor-text-field").assertDoesNotExist()
        // Drawing's reset leaves the text alone; its own button takes it away and undo brings it back.
        compose.onNodeWithTag("editor-tool-draw").performClick()
        compose.onNodeWithTag("editor-reset").assertDoesNotExist()
        compose.onNodeWithTag("editor-tool-text").performClick()
        compose.onNodeWithTag("editor-canvas").performTouchInput { click(center + Offset(0f, 150f)) }
        compose.onNodeWithTag("editor-remove-text").performClick()
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped")
        compose.onNodeWithTag("editor-undo").performClick()
        assertState("Drawings: 0, texts: 1, 0 degrees, not cropped")
    }

    @Test fun twoFingersMakeATextLargerAsOneStep() = editing(300, 200) {
        compose.onNodeWithTag("editor-tool-text").performClick()
        compose.onNodeWithTag("editor-canvas").performTouchInput { click(center) }
        compose.onNodeWithTag("editor-text-field").performTextInput("Hi")
        compose.onNodeWithTag("editor-text-done").performClick()
        compose.onNodeWithTag("editor-size").performClick()
        fun size() = compose.onNodeWithTag("editor-size-slider").fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        val before = size()
        // The fingers are beside the text, on the photo.
        compose.onNodeWithTag("editor-canvas").performTouchInput {
            pinch(center - Offset(150f, 0f), center - Offset(300f, 0f), center + Offset(150f, 0f), center + Offset(300f, 0f), 300)
        }
        assertEquals(before * 2f, size(), before * .15f)
        compose.onNodeWithTag("editor-undo").performClick()
        assertEquals(before, size(), .5f)
    }

    @Test fun anEmptyTextLeavesNothingBehind() = editing(300, 200) {
        compose.onNodeWithTag("editor-tool-text").performClick()
        // The way a screen reader starts a text.
        compose.onNodeWithTag("editor-canvas").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("editor-text-done").performClick()
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped")
        compose.onNodeWithTag("editor-undo").assertIsNotEnabled()
        compose.onNodeWithTag("editor-save").assertIsNotEnabled()
    }

    @Test fun shapesAreDrawnErasedAndRedone() = editing(300, 200) {
        // The window opens with Crop: a stray touch draws nothing.
        compose.onNodeWithTag("editor-canvas").performTouchInput { click(center) }
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped")
        compose.onNodeWithTag("editor-tool-draw").performClick()
        compose.onNodeWithTag("editor-ink-RECTANGLE").performClick()
        compose.onNodeWithTag("editor-canvas").performTouchInput { swipe(center - Offset(150f, 100f), center + Offset(150f, 100f), durationMillis = 300) }
        compose.onNodeWithTag("editor-canvas").performTouchInput { click(center) }
        assertState("Drawings: 1, texts: 0, 0 degrees, not cropped")
        compose.onNodeWithTag("editor-ink-ERASER").performClick()
        compose.onNodeWithTag("editor-canvas").performTouchInput { click(center) }
        assertState("Drawings: 1, texts: 0, 0 degrees, not cropped")
        compose.onNodeWithTag("editor-canvas").performTouchInput { click(center - Offset(150f, 0f)) }
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped")
        compose.onNodeWithTag("editor-undo").performClick()
        assertState("Drawings: 1, texts: 0, 0 degrees, not cropped")
        compose.onNodeWithTag("editor-redo").performClick()
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped")
    }

    @Test fun adjustingAndFilteringAreStepsWithAReset() = editing(300, 200) {
        compose.onNodeWithTag("editor-tool-adjust").performClick()
        compose.onNodeWithTag("editor-adjust-WARMTH").performClick()
        compose.onNodeWithTag("editor-slider").performTouchInput { swipe(center, centerRight, durationMillis = 300) }
        compose.onNodeWithTag("editor-adjust-WARMTH").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "100"))
        captureEditor("adjust")
        compose.onNodeWithTag("editor-tool-filters").performClick()
        compose.onNodeWithTag("editor-slider").assertIsNotEnabled()
        compose.onNodeWithTag("editor-look-SEPIA").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("editor-slider").assertIsEnabled()
        captureEditor("filters")
        compose.onNodeWithTag("editor-undo").performClick()
        compose.onNodeWithTag("editor-look-NONE").assertIsSelected()
        compose.onNodeWithTag("editor-tool-adjust").performClick()
        compose.onNodeWithTag("editor-reset").performClick()
        compose.onNodeWithTag("editor-reset").assertDoesNotExist()
        compose.onNodeWithTag("editor-adjust-WARMTH").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "0"))
        compose.onNodeWithTag("editor-save").assertIsNotEnabled()
    }

    @Test fun partsAreHiddenByAreaOrBrushAsStepsWithAReset() = editing(300, 200) {
        compose.onNodeWithTag("editor-tool-hide").performClick()
        compose.onNodeWithTag("editor-hint").assertTextEquals("Drag across the photo to hide parts")
        captureEditor("hide-empty")
        // A tap is no area.
        compose.onNodeWithTag("editor-canvas").performTouchInput { click(center) }
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped")
        compose.onNodeWithTag("editor-canvas").performTouchInput { swipe(center - Offset(150f, 100f), center + Offset(150f, 100f), durationMillis = 300) }
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped, hidden parts: 1")
        compose.onNodeWithTag("editor-hint").assertDoesNotExist()
        compose.onNodeWithTag("editor-hide-PIXELATE").performClick().assertIsSelected()
        compose.onNodeWithTag("editor-hide-brush").performClick().assertIsSelected()
        compose.onNodeWithTag("editor-size-slider").assertIsEnabled()
        compose.onNodeWithTag("editor-canvas").performTouchInput { swipe(center - Offset(300f, 150f), center + Offset(300f, -150f), durationMillis = 300) }
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped, hidden parts: 2")
        captureEditor("hide")
        // Drawing knows nothing of it: neither its reset nor its eraser takes a hidden part away.
        compose.onNodeWithTag("editor-tool-draw").performClick()
        compose.onNodeWithTag("editor-reset").assertDoesNotExist()
        compose.onNodeWithTag("editor-ink-ERASER").performClick()
        compose.onNodeWithTag("editor-canvas").performTouchInput { click(center) }
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped, hidden parts: 2")
        compose.onNodeWithTag("editor-tool-hide").performClick()
        compose.onNodeWithTag("editor-reset").performClick()
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped")
        compose.onNodeWithTag("editor-undo").performClick()
        compose.onNodeWithTag("editor-undo").performClick()
        assertState("Drawings: 0, texts: 0, 0 degrees, not cropped, hidden parts: 1")
    }

    /** Stripes two pixels wide: the finest detail there is, and grey once it is gone. */
    private fun striped(width: Int, height: Int) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.WHITE)
        val black = android.graphics.Paint().apply { color = Color.BLACK }
        Canvas(this).run { for (x in 0 until width step 4) drawRect(x.toFloat(), 0f, x + 2f, height.toFloat(), black) }
    }

    /** The difference between the lightest and the darkest pixel in a part of the picture. */
    private fun Bitmap.contrast(left: Int, top: Int, right: Int, bottom: Int): Int {
        var low = 255
        var high = 0
        for (y in top until bottom step 3) for (x in left until right) Color.green(getPixel(x, y)).let { low = minOf(low, it); high = maxOf(high, it) }
        return high - low
    }

    @Test fun nothingOfAHiddenPartIsLeftHoweverThePhotoIsTurned() {
        val source = striped(600, 400)
        // The upper left quarter.
        val area = listOf(InkPoint(0f, 0f), InkPoint(.5f, .5f))
        for (kind in HideKind.entries) {
            val hidden = listOf(HiddenPart(kind, area))
            val plain = renderPhotoEdits(source, PhotoEdits(hidden = hidden))
            assertTrue("$kind: ${plain.contrast(4, 4, 296, 196)}", plain.contrast(4, 4, 296, 196) < 12)
            assertTrue("The rest stays sharp", plain.contrast(310, 4, 590, 196) > 200)
            assertTrue("The rest stays sharp", plain.contrast(4, 210, 296, 390) > 200)
            // Turned clockwise the quarter is on the right, mirrored on the left again; the crop cuts the photo's lower half off.
            val turned = renderPhotoEdits(source, PhotoEdits(hidden = hidden).turned().flipped().copy(crop = com.luma.gallery.image.CropRect(0f, 0f, 1f, .5f)))
            assertEquals(400 to 300, turned.width to turned.height)
            val sides = listOf(turned.sideContrast(4, 196), turned.sideContrast(204, 396))
            assertTrue("$kind: $sides", sides[0] < 12 && sides[1] > 200)
            val brushed = renderPhotoEdits(source, PhotoEdits(hidden = listOf(HiddenPart(kind, listOf(InkPoint(.2f, .5f), InkPoint(.8f, .5f)), .2f))))
            assertTrue("$kind: ${brushed.contrast(130, 165, 470, 235)}", brushed.contrast(130, 165, 470, 235) < 12)
            assertTrue(brushed.contrast(130, 250, 470, 390) > 200)
        }
        val look = renderPhotoEdits(source, PhotoEdits(adjust = PhotoAdjust(brightness = 40), hidden = listOf(HiddenPart(HideKind.BLUR, area))))
        assertTrue("Blurred parts take the photo's colours", Color.green(look.getPixel(100, 100)) > 145)
        source.recycle()
    }

    /** Along the height: turned, the stripes lie. */
    private fun Bitmap.sideContrast(left: Int, right: Int): Int {
        var low = 255
        var high = 0
        for (x in left until right step 7) for (y in 4 until height - 4) Color.green(getPixel(x, y)).let { low = minOf(low, it); high = maxOf(high, it) }
        return high - low
    }

    @Test fun whatWasSeeThroughShowsNothingUnderAHiddenPart() {
        val source = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
        val faint = android.graphics.Paint().apply { color = Color.argb(120, 0, 0, 0) }
        Canvas(source).run { for (x in 0 until 480 step 4) drawRect(x.toFloat(), 0f, x + 2f, 480f, faint) }
        for (kind in HideKind.entries) {
            val image = renderPhotoEdits(source, PhotoEdits(hidden = listOf(HiddenPart(kind, listOf(InkPoint(0f, 0f), InkPoint(1f, 1f))))))
            assertTrue("$kind: ${image.contrast(4, 4, 476, 476)}", image.contrast(4, 4, 476, 476) < 8)
        }
    }

    @Test fun aLargePhotoIsSavedWithItsPartsHiddenAsTheWindowShowedThem() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val file = File.createTempFile("gallery-editor-", ".jpg", context.cacheDir)
        var saved: Uri? = null
        try {
            val large = Bitmap.createBitmap(6000, 4000, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
                val paint = android.graphics.Paint()
                // Patches of about a block's size that do not fit its grid, with fine stripes on them.
                Canvas(this).run {
                    for (x in 0 until 40) for (y in 0 until 27) { paint.color = Color.rgb((x * 53) % 256, (y * 97) % 256, (x * y * 31) % 256); drawRect(x * 150f, y * 150f, x * 150f + 150f, y * 150f + 150f, paint) }
                    paint.color = Color.BLACK
                    for (x in 0 until 6000 step 24) drawRect(x.toFloat(), 0f, x + 12f, 4000f, paint)
                }
            }
            file.outputStream().use { large.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            large.recycle()
            val working = loadEditingBitmap(context, Uri.fromFile(file))
            assertEquals(4096, working.width)
            val edits = PhotoEdits(hidden = listOf(HiddenPart(HideKind.PIXELATE, listOf(InkPoint(0f, 0f), InkPoint(.5f, .5f))),
                HiddenPart(HideKind.BLUR, listOf(InkPoint(.5f, 0f), InkPoint(1f, .5f))), HiddenPart(HideKind.COVER, listOf(InkPoint(0f, .5f), InkPoint(.5f, 1f)))))
            val copy = saveEditedCopy(context, photo(file), working, edits)
            saved = copy.uri
            assertTrue(copy.fullSize)
            val whole = loadEditingBitmap(context, copy.uri, Int.MAX_VALUE)
            assertEquals(6000 to 4000, whole.width to whole.height)
            val shown = renderPhotoEdits(working, edits)
            val block = 4000 / HIDE_BLOCKS
            for (x in 0 until 36) for (y in 0 until 12) {
                val at = (x * block + block / 2) to (y * block + block / 2)
                val a = whole.getPixel(at.first, at.second)
                val b = shown.getPixel(at.first * 4096 / 6000, at.second * working.height / 4000)
                listOf(Color::red, Color::green, Color::blue).forEach { assertEquals("$at", it(b).toFloat(), it(a).toFloat(), 10f) }
            }
            assertTrue("One block is one colour", whole.contrast(block + 12, block + 12, 2 * block - 12, 2 * block - 12) < 10)
            assertTrue("Covered", whole.contrast(20, 2020, 2980, 3980) < 6)
            assertTrue("The rest stays sharp", whole.contrast(3100, 2100, 5900, 3900) > 150)
            context.contentResolver.openInputStream(copy.uri)!!.use { assertFalse("No small picture of the original in the file", ExifInterface(it).hasThumbnail()) }
            whole.recycle(); shown.recycle(); working.recycle()
        } finally {
            saved?.let { context.contentResolver.delete(it, null, null) }
            file.delete()
        }
    }

    /** Presses Save and answers the question, which only comes where the phone has a bin. */
    private fun saveAsCopy() {
        compose.onNodeWithTag("editor-save").assertIsEnabled().performClick()
        if (Build.VERSION.SDK_INT < 30) return
        waitFor("editor-save-as-copy")
        // This photo is a plain file, not one of the library.
        compose.onNodeWithTag("editor-replace").assertIsNotEnabled()
        compose.onNodeWithText("Only possible for photos and videos in your library.", useUnmergedTree = true).assertExists()
        captureEditor("save-choice")
        compose.onNodeWithTag("editor-save-as-copy").performClick()
    }

    private fun waitFor(tag: String) = compose.waitUntil(10_000) {
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, tag)).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun savingCanReplaceTheOriginalOrBeCalledOff() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.ACCESS_MEDIA_LOCATION)
        val resolver = context.contentResolver
        val folder = "Pictures/GalleryEditorReplaceTest/"
        val file = sourceFile(300, 200)
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, android.content.ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "replace-me.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, folder)
        })!!
        val saved = AtomicReference<Pair<Uri, PhotoSaved>?>(null)
        try {
            resolver.openOutputStream(uri)!!.use { it.write(file.readBytes()) }
            val before = resolver.openInputStream(uri)!!.use { it.readBytes() }
            val photo = Photo(1L, uri.toString(), "replace-me.jpg", "Test", "external_primary:$folder", 1_700_000_000_000)
            compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoEditor(photo, {}, { result, how -> saved.set(result to how) }) } }
            waitFor("editor-canvas")
            compose.onNodeWithTag("editor-rotate").performClick()
            compose.onNodeWithTag("editor-save").performClick()
            waitFor("editor-replace")
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            compose.waitUntil(10_000) { compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "editor-replace")).fetchSemanticsNodes().isEmpty() }
            assertNull(saved.get())
            assertState("Drawings: 0, texts: 0, 90 degrees, not cropped")
            assertArrayEquals("Called off, nothing changes", before, resolver.openInputStream(uri)!!.use { it.readBytes() })
            compose.onNodeWithTag("editor-save").performClick()
            waitFor("editor-replace")
            compose.onNodeWithTag("editor-replace").assertIsEnabled().performClick()
            compose.waitUntil(20_000) { saved.get() != null }
            assertEquals(uri to PhotoSaved.REPLACED, saved.get())
            val decoded = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }!!
            assertEquals(200 to 300, decoded.width to decoded.height)
            decoded.recycle()
        } finally {
            file.delete()
            val all = android.os.Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.RELATIVE_PATH} = ?")
                putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(folder))
            }
            resolver.delete(collection, all)
        }
    }

    private fun assertState(expected: String) {
        compose.onNodeWithTag("editor-canvas").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected))
    }

    /** Runs [steps] in the editor, open with a blue photo of this size. */
    private fun editing(width: Int, height: Int, steps: () -> Unit) {
        val original = sourceFile(width, height)
        try {
            compose.setContent { GalleryTheme(ThemeMode.SYSTEM) { PhotoEditor(photo(original), {}, { _, _ -> }) } }
            compose.waitUntil(10_000) { compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "editor-canvas")).fetchSemanticsNodes().isNotEmpty() }
            steps()
        } finally { original.delete() }
    }

    private fun photo(file: File) = Photo(123L, Uri.fromFile(file).toString(), file.name, "Test", "Test/", 1_700_000_000_000)

    private fun captureEditor(name: String = "crop") {
        compose.waitForIdle()
        android.os.SystemClock.sleep(250)
        val dark = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val output = File(context.getExternalFilesDir(null), "qa/photo-editor-$name-${if (dark) "dark" else "light"}.png")
        output.parentFile!!.mkdirs()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try { output.outputStream().use { assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
        finally { screenshot.recycle() }
    }

    private fun sourceFile(width: Int, height: Int, rotated: Boolean = false): File {
        val file = File.createTempFile("gallery-editor-", ".jpg", context.cacheDir)
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawColor(Color.BLUE)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            bitmap.recycle()
        }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_MODEL, "Editor test camera")
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:10:30 12:00:00")
            if (rotated) setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        return file
    }
}
