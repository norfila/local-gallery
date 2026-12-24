package com.luma.gallery.data

import android.Manifest
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Gainmap
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.R
import com.luma.gallery.image.CropRect
import com.luma.gallery.image.HiddenPart
import com.luma.gallery.image.HideKind
import com.luma.gallery.image.InkPoint
import com.luma.gallery.image.InkStroke
import com.luma.gallery.image.PhotoEdits
import com.luma.gallery.image.PhotoLook
import com.luma.gallery.image.loadEditingBitmap
import com.luma.gallery.image.rebuilt
import com.luma.gallery.image.saveEditedCopy
import com.luma.gallery.image.withEditedFile
import com.luma.gallery.image.writeEditedPhoto
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Replacing a photo by its edited version, and what the edited file keeps of it. */
@RunWith(AndroidJUnit4::class)
class PhotoReplaceServiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val resolver get() = context.contentResolver
    private val folder = "Pictures/GalleryReplaceTest-${UUID.randomUUID()}/"
    private val created = mutableListOf<Uri>()

    @Before fun allowed() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_MEDIA_LOCATION)
    }

    @After fun cleanUp() {
        if (Build.VERSION.SDK_INT < 30) return
        (created + rows().map { it.uri }).distinct().forEach { uri ->
            runCatching { resolver.delete(uri, Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }) }
        }
    }

    @Test fun aReplacedPhotoStaysTheSameEntryAndItsOriginalWaitsInTheBin() = runBlocking {
        val photo = photo(create(jpeg(900, 600, detail = true)))
        val uri = Uri.parse(photo.uri)
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_FAVORITE, 1) }, null, null)
        val before = bytes(uri)
        val taken = photo.dateTaken
        val service = PhotoReplaceService(context)
        assertNull(service.hindrance(photo))
        assertNull(service.permission(photo))
        // A small part of it: the new file is much shorter and must not keep the end of the old one.
        val written = edit(photo, PhotoEdits(crop = CropRect(0f, 0f, .2f, .2f))) { file ->
            assertEquals(uri, service.replace(photo, file))
            file.readBytes()
        }
        assertTrue(written.size < before.size)
        assertArrayEquals(written, bytes(uri))
        val now = photo(uri)
        assertEquals(photo.name, now.name)
        assertEquals("$folder", rows().single { it.uri.lastPathSegment == uri.lastPathSegment }.path)
        assertEquals("The date stays", taken, now.dateTaken)
        assertEquals("The media list knows the new file", written.size.toLong(), now.size)
        assertEquals(180 to 120, now.width to now.height)
        assertTrue("The heart stays", rows().single { it.uri.lastPathSegment == uri.lastPathSegment }.favorite)
        val binned = rows().single { it.trashed }
        assertArrayEquals("The original is in the bin", before, bytes(binned.uri))
        // Android numbers it, as the photo itself keeps the name.
        assertEquals(photo.name.replace(".jpg", " (1).jpg"), binDisplayName(binned.name))
        val exif = resolver.openInputStream(MediaStore.setRequireOriginal(uri))!!.use(::ExifInterface)
        assertEquals("Replace camera", exif.getAttribute(ExifInterface.TAG_MODEL))
        assertEquals("28", exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM))
        assertEquals(2.8, exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0), .001)
        assertEquals(1 / 120.0, exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0), .0001)
        assertEquals("Lake", exif.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION))
        assertEquals(ExifInterface.ORIENTATION_NORMAL, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
        assertEquals(52.52, exif.latLong!![0], .0001)
        assertEquals(13.405, exif.latLong!![1], .0001)
        assertEquals("The rating stays", 4, MetadataRating.fromXmp(exif.getAttributeBytes(ExifInterface.TAG_XMP)))

        val packet = exif.getAttributeBytes(ExifInterface.TAG_XMP)!!.toString(Charsets.UTF_8)
        listOf(">Morning<", ">M&#252;ritz<", ">Boat<").forEach { assertTrue("$it in $packet", it in packet) }

        // From the bin it comes back as a photo of its own, beside the edited one.
        resolver.update(binned.uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, 0) },
            Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) })
        assertEquals(2, rows().count { !it.trashed })
        assertArrayEquals(written, bytes(uri))
        assertArrayEquals(before, bytes(binned.uri))
    }

    @Test fun aFailureAfterWritingPutsTheOriginalBackAndLeavesNothingInTheBin() = runBlocking {
        val photo = photo(create(jpeg(900, 600, detail = true)))
        val uri = Uri.parse(photo.uri)
        val before = bytes(uri)
        val failure = edit(photo, PhotoEdits(crop = CropRect(0f, 0f, .5f, .5f))) { file ->
            runCatching {
                PhotoReplaceService(context).replace(photo, file) {
                    assertFalse("It was written", before.contentEquals(bytes(uri)))
                    throw java.io.IOException("No room")
                }
            }.exceptionOrNull()
        }
        assertEquals(R.string.replace_failed, (failure as UserMessageException).messageRes)
        assertArrayEquals(before, bytes(uri))
        assertEquals(1, rows().size)
        assertEquals(photo.dateTaken, photo(uri).dateTaken)
        assertEquals("Its day of change is the old one", photo.dateModified, photo(uri).dateModified)
    }

    @Test fun theDateStaysAlsoWithoutOneInTheFileAndWithoutATimeZone() = runBlocking {
        for (date in listOf(null, "2023:08:14 07:05:09")) {
            val photo = photo(create(jpeg(300, 200) { exif ->
                if (date != null) exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, date)
            }, modified = 1_692_000_000))
            edit(photo, PhotoEdits(quarterTurns = 1)) { PhotoReplaceService(context).replace(photo, it) }
            assertEquals("$date", photo.dateTaken, photo(Uri.parse(photo.uri)).dateTaken)
        }
    }

    @Test fun whatCannotBeReplacedSaysWhy() = runBlocking {
        val service = PhotoReplaceService(context)
        val photo = photo(create(jpeg(300, 200)))
        assertNull(service.hindrance(photo))
        assertEquals(R.string.replace_not_hidden, service.hindrance(photo.copy(hidden = true)))
        assertEquals(R.string.replace_not_library, service.hindrance(photo.copy(uri = "file:///sdcard/photo.jpg")))
        for (type in listOf("image/png", "image/heic", "image/x-adobe-dng", "image/gif", "image/webp"))
            assertEquals(type, R.string.replace_not_format, service.hindrance(photo.copy(mimeType = type)))
        val motion = photo(create(jpeg(300, 200) + byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(500)))
        assertEquals(R.string.replace_not_motion, service.hindrance(motion))
    }

    @Test fun aPhotoLargerThanTheEditorsPictureKeepsItsSizeAndLooksAsShown() = runBlocking {
        // 24 megapixels, upright through its orientation only.
        val photo = photo(create(jpeg(6000, 4000, detail = true) { it.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString()) }))
        val edits = PhotoEdits(crop = CropRect(.25f, .25f, 1f, 1f), strokes = listOf(InkStroke(listOf(InkPoint(.5f, .5f), InkPoint(.8f, .5f)), Color.RED, .02f)))
        val working = loadEditingBitmap(context, Uri.parse(photo.uri))
        val shown = com.luma.gallery.image.renderPhotoEdits(working, edits)
        val saved = saveEditedCopy(context, photo, working, edits).also { assertTrue(it.fullSize) }.uri.also(created::add)
        assertEquals(folder, resolver.query(saved, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)!!.use { it.moveToFirst(); it.getString(0) })
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(saved)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        assertEquals(3000 to 4500, bounds.outWidth to bounds.outHeight)
        val result = resolver.openInputStream(saved)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 }) }!!
        for (x in 1..9) for (y in 1..9) {
            val one = shown.getPixel(shown.width * x / 10, shown.height * y / 10)
            val other = result.getPixel(result.width * x / 10, result.height * y / 10)
            assertTrue("$x/$y: ${Integer.toHexString(one)} ${Integer.toHexString(other)}",
                listOf(Color.red(one) - Color.red(other), Color.green(one) - Color.green(other), Color.blue(one) - Color.blue(other)).all { abs(it) < 24 })
        }
        shown.recycle(); result.recycle(); working.recycle()
    }

    /** A flat progressive JPEG of 59 megapixels, whose unpacking takes about 590 MB, more than Android 17 allows by itself. */
    @Test fun aPhotoBeyondAndroidsOwnLimitIsSavedInFullSize() = runBlocking {
        val huge = instrumentation.context.assets.open("progressive-59mp.jpg.gzipped").use { java.util.zip.GZIPInputStream(it).readBytes() }
        val photo = photo(create(huge))
        val uri = Uri.parse(photo.uri)
        // Less memory than that is free on some test devices; then there is nothing to try.
        assumeTrue(com.luma.gallery.image.fitsInFullSize(context, uri))
        val working = loadEditingBitmap(context, uri)
        assertEquals(4096, working.width)
        val copy = saveEditedCopy(context, photo, working, PhotoEdits(quarterTurns = 1))
        created += copy.uri
        assertTrue(copy.fullSize)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(copy.uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        assertEquals(5760 to 10240, bounds.outWidth to bounds.outHeight)
        // Sky above, water below: turned clockwise, the sky is on the right.
        val turned = resolver.openInputStream(copy.uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 16 }) }!!
        assertTrue(Color.blue(turned.getPixel(turned.width - 20, 300)) > 140)
        assertTrue(Color.blue(turned.getPixel(20, 300)) < 110)
        turned.recycle(); working.recycle()
    }

    @Test fun aPhotoThatCannotBeReadInFullSizeIsSavedSmallerAndNeverReplaced() = runBlocking {
        val whole = jpeg(6000, 3375)
        val working = photo(create(whole)).let { loadEditingBitmap(context, Uri.parse(it.uri)) }
        // Its end is missing: the size can be read, the whole picture cannot.
        val broken = photo(create(whole.copyOf(whole.size / 2)))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val smaller = saveEditedCopy(context, broken, working, PhotoEdits(quarterTurns = 1))
        created += smaller.uri
        assertFalse(smaller.fullSize)
        resolver.openInputStream(smaller.uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        assertEquals(2304 to 4096, bounds.outWidth to bounds.outHeight)
        withEditedFile(context) { file ->
            val failure = runCatching { writeEditedPhoto(context, broken, working, PhotoEdits(quarterTurns = 1), file, exact = true) }.exceptionOrNull()
            assertTrue("$failure", failure is UserMessageException)
        }
        working.recycle()
    }

    @Test fun anHdrPhotoStaysOneWithItsBrightnessMapTurnedAndCroppedAlong() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 34)
        // Bright on the left half only.
        val map = Bitmap.createBitmap(150, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK); Canvas(this).drawRect(0f, 0f, 75f, 100f, Paint().apply { color = Color.WHITE })
        }
        val file = File.createTempFile("hdr-", ".jpg", context.cacheDir)
        val source = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.GRAY)
            gainmap = Gainmap(map).apply { setRatioMax(4f, 4f, 4f); displayRatioForFullHdr = 4f }
        }
        val bytes = try { file.outputStream().use { source.compress(Bitmap.CompressFormat.JPEG, 95, it) }; rate(file); file.readBytes() } finally { file.delete() }
        val photo = photo(create(bytes))
        assertTrue("The test photo is one", loadEditingBitmap(context, Uri.parse(photo.uri)).hasGainmap())
        // Turned clockwise, the bright half is on top; a stroke crosses it.
        // The corner on the upper left of the turned photo is blurred, the one beside it covered.
        val edits = PhotoEdits(quarterTurns = 1, strokes = listOf(InkStroke(listOf(InkPoint(.25f, .2f), InkPoint(.25f, .8f)), Color.RED, .2f)),
            hidden = listOf(HiddenPart(HideKind.BLUR, listOf(InkPoint(0f, .8f), InkPoint(.1f, 1f))), HiddenPart(HideKind.COVER, listOf(InkPoint(0f, 0f), InkPoint(.1f, .2f)))))
        edit(photo, edits) { PhotoReplaceService(context).replace(photo, it) }
        val uri = Uri.parse(photo.uri)
        val saved = loadEditingBitmap(context, uri)
        assertEquals(400 to 600, saved.width to saved.height)
        val gain = saved.gainmap ?: throw AssertionError("The brightness map is gone")
        assertEquals(4f, gain.ratioMax[0], .1f)
        // Android 14 and 15 build the map anew.
        val rebuilt = gain.rebuilt(gain.gainmapContents)
        listOf(Gainmap::getRatioMin, Gainmap::getRatioMax, Gainmap::getGamma, Gainmap::getEpsilonSdr, Gainmap::getEpsilonHdr)
            .forEach { assertArrayEquals(it(gain), it(rebuilt), 0f) }
        assertEquals(gain.displayRatioForFullHdr, rebuilt.displayRatioForFullHdr, 0f)
        assertEquals(gain.minDisplayRatioForHdrTransition, rebuilt.minDisplayRatioForHdrTransition, 0f)
        val contents = gain.gainmapContents.let { source -> Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also { copy ->
            Canvas(copy).apply { drawColor(Color.BLACK); drawBitmap(source, 0f, 0f, Paint().apply { color = Color.WHITE }) } } }
        fun light(x: Float, y: Float) = Color.red(contents.getPixel((contents.width * x).toInt(), (contents.height * y).toInt()))
        assertTrue("Bright above: ${light(.05f, .05f)}", light(.05f, .05f) > 200)
        assertTrue("Dark where it is covered: ${light(.95f, .05f)}", light(.95f, .05f) < 40)
        assertTrue("Dark below: ${light(.5f, .9f)}", light(.5f, .9f) < 40)
        assertTrue("Dark under the stroke: ${light(.5f, .25f)}", light(.5f, .25f) < 40)
        assertEquals("The rating is in the same packet", 4, MetadataRating.fromXmp(resolver.openInputStream(uri)!!.use { ExifInterface(it).getAttributeBytes(ExifInterface.TAG_XMP) }))
    }

    /** As phones write it: larger than the window works with, in the wide colours, the brightness map with one channel. */
    @Test fun aLargeHdrPhotoWithAOneChannelMapIsCopiedAndReplacedInFullSize() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= 34)
        val map = Bitmap.createBitmap(1500, 1000, Bitmap.Config.ALPHA_8).apply { Canvas(this).drawRect(0f, 0f, 750f, 1000f, Paint().apply { color = Color.WHITE }) }
        val source = Bitmap.createBitmap(6000, 4000, Bitmap.Config.ARGB_8888, true, ColorSpace.get(ColorSpace.Named.DISPLAY_P3)).apply {
            eraseColor(Color.GRAY)
            gainmap = Gainmap(map).apply { setRatioMax(4f, 4f, 4f); displayRatioForFullHdr = 4f }
        }
        val bytes = ByteArrayOutputStream().also { source.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
        source.recycle()
        val photo = photo(create(bytes))
        val working = loadEditingBitmap(context, Uri.parse(photo.uri))
        assertEquals(4096, working.width)
        assertEquals(Bitmap.Config.ALPHA_8, working.gainmap!!.gainmapContents.config)
        val edits = PhotoEdits(quarterTurns = 1, look = PhotoLook.WARM)
        val copy = saveEditedCopy(context, photo, working, edits)
        working.recycle()
        created += copy.uri
        assertTrue(copy.fullSize)
        edit(photo, edits) { PhotoReplaceService(context).replace(photo, it) }
        for (uri in listOf(copy.uri, Uri.parse(photo.uri))) {
            val saved = loadEditingBitmap(context, uri, Int.MAX_VALUE)
            assertEquals(4000 to 6000, saved.width to saved.height)
            assertTrue("Still an HDR photo: $uri", saved.hasGainmap())
            saved.recycle()
        }
    }

    private suspend fun <T> edit(photo: Photo, edits: PhotoEdits, use: suspend (File) -> T): T {
        val working = loadEditingBitmap(context, Uri.parse(photo.uri))
        try { return withEditedFile(context) { file -> writeEditedPhoto(context, photo, working, edits, file, exact = true); use(file) } } finally { working.recycle() }
    }

    private fun rate(file: File) = ExifInterface(file).apply {
        val rating = """<rdf:Description xmlns:xmp="http://ns.adobe.com/xap/1.0/" xmlns:dc="http://purl.org/dc/elements/1.1/" rdf:about="" xmp:Rating="4"><dc:title><rdf:Alt><rdf:li xml:lang="x-default">Morning</rdf:li></rdf:Alt></dc:title><dc:subject><rdf:Bag><rdf:li>M&#252;ritz</rdf:li><rdf:li>Boat</rdf:li></rdf:Bag></dc:subject></rdf:Description>"""
        val packet = getAttributeBytes(ExifInterface.TAG_XMP)?.toString(Charsets.UTF_8)
            ?: """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"></rdf:RDF></x:xmpmeta>"""
        setAttribute(ExifInterface.TAG_XMP, packet.replace("</rdf:RDF>", "$rating</rdf:RDF>"))
        saveAttributes()
    }

    private fun jpeg(width: Int, height: Int, detail: Boolean = false, more: (ExifInterface) -> Unit = {}): ByteArray {
        val file = File.createTempFile("replace-", ".jpg", context.cacheDir)
        try {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.BLUE)
                for (x in 0 until 10) for (y in 0 until 10) canvas.drawRect(width * x / 10f, height * y / 10f, width * (x + 1) / 10f, height * (y + 1) / 10f,
                    Paint().apply { color = Color.rgb(25 * x, 25 * y, 120) })
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                bitmap.recycle()
            }
            if (detail) ExifInterface(file).apply {
                setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2024:07:05 18:30:12")
                setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, "+09:00")
                setAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, "250")
                setAttribute(ExifInterface.TAG_MODEL, "Replace camera")
                setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, "Lake")
                setAttribute(ExifInterface.TAG_F_NUMBER, "2.8")
                setAttribute(ExifInterface.TAG_EXPOSURE_TIME, (1 / 120.0).toString())
                setAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, "28")
                setLatLong(52.52, 13.405)
                saveAttributes()
                rate(file)
            }
            ExifInterface(file).apply { more(this); saveAttributes() }
            return file.readBytes()
        } finally { file.delete() }
    }

    private fun create(bytes: ByteArray, modified: Long? = null): Uri {
        val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "photo-${created.size}.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        })!!
        created += uri
        resolver.openOutputStream(uri)!!.use { it.write(bytes) }
        if (modified != null) resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)!!.use { it.moveToFirst(); File(it.getString(0)).setLastModified(modified * 1000) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri
    }

    /** As the library reads it. */
    private suspend fun photo(uri: Uri): Photo = MediaRepository(context).use { repository ->
        repository.loadPhotos().single { it.uri.substringAfterLast('/') == uri.lastPathSegment }
    }

    private fun bytes(uri: Uri): ByteArray = resolver.openInputStream(MediaStore.setRequireOriginal(uri))!!.use { it.readBytes() }

    private data class Row(val uri: Uri, val path: String, val name: String, val favorite: Boolean, val trashed: Boolean)

    private fun rows(): List<Row> {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.IS_FAVORITE, MediaStore.MediaColumns.IS_TRASHED), Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
            putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.RELATIVE_PATH} = ?")
            putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(folder))
        }, null)!!.use { cursor -> buildList { while (cursor.moveToNext()) add(Row(android.content.ContentUris.withAppendedId(collection, cursor.getLong(0)),
            cursor.getString(1), cursor.getString(2), cursor.getInt(3) == 1, cursor.getInt(4) == 1)) } }
    }
}
