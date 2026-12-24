package com.luma.gallery.data

import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoMoveServiceTest {
    @Test fun moveRetainsUriAndOriginalBytesAndDoesNotOverwriteSameNamedFile() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val directory = "Pictures/GalleryMoveTest-${UUID.randomUUID()}/"
        val created = mutableListOf<Uri>()
        fun jpeg(color: Int): ByteArray = ByteArrayOutputStream().use { output ->
            Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).let { bitmap ->
                bitmap.eraseColor(color)
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)
                bitmap.recycle()
            }
            output.toByteArray()
        }
        fun create(path: String, bytes: ByteArray): Uri {
            val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "same-name.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, path)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }))
            created += uri
            requireNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            return uri
        }
        try {
            val sourceBytes = jpeg(android.graphics.Color.RED)
            val existingBytes = jpeg(android.graphics.Color.BLUE)
            val source = create("${directory}Source/", sourceBytes)
            val existing = create("${directory}Target/", existingBytes)
            val photo = Photo(1, source.toString(), "same-name.jpg", "Source", "external_primary:${directory}Source/", 0)
            val service = PhotoMoveService(context)

            assertEquals(PhotoMoveResult.Moved, service.move(photo, "${directory}Target/"))
            val location = service.location(photo)
            assertEquals("${directory}Target/", location.relativePath)
            assertNotEquals("same-name.jpg", location.displayName)
            assertArrayEquals(sourceBytes, resolver.openInputStream(source)!!.use { it.readBytes() })
            assertArrayEquals(existingBytes, resolver.openInputStream(existing)!!.use { it.readBytes() })
            assertEquals(PhotoMoveResult.Moved, service.move(photo, "${directory}Target/"))
            assertArrayEquals(sourceBytes, resolver.openInputStream(source)!!.use { it.readBytes() })
        } finally {
            created.forEach { resolver.delete(it, null, null) }
        }
    }

    /** Android itself, not only the path rules, must accept a video beside a photo in Pictures. */
    @Test fun aPhotoAndAVideoMoveTogetherIntoOneNewPicturesFolder() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val name = "GalleryMixedMove-${UUID.randomUUID()}"
        val created = mutableListOf<Uri>()
        try {
            val clip = createVideoFixture(context).also { created += it }
            val video = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY, android.content.ContentUris.parseId(clip))
            val videoBytes = resolver.openInputStream(video)!!.use { it.readBytes() }
            val image = requireNotNull(resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/$name/")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            })).also { created += it }
            resolver.openOutputStream(image)!!.use { output ->
                Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).let { it.compress(Bitmap.CompressFormat.JPEG, 92, output); it.recycle() }
            }
            resolver.update(image, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            val items = listOf(
                Photo(1, image.toString(), "$name.jpg", name, "external_primary:DCIM/$name/", 0),
                Photo(2, video.toString(), "clip.mp4", "GalleryVideoQA", "external_primary:Movies/GalleryVideoQA/", 0, mimeType = "video/mp4"),
            )
            val service = PhotoMoveService(context)
            val target = PhotoMovePaths.newFolder(name, items)
            assertEquals("Pictures/$name/", target)

            assertEquals(PhotoBatchMoveResult.Done(moved = 2, failed = 0, firstFailure = null), service.moveAll(items, target!!))
            items.forEach { assertEquals(target, service.location(it).relativePath) }
            assertArrayEquals(videoBytes, resolver.openInputStream(video)!!.use { it.readBytes() })
            // The other way round stays closed: a photo is not sent to Movies, and the video alone still is.
            assertEquals(PhotoBatchMoveResult.Done(moved = 1, failed = 1, firstFailure = com.luma.gallery.R.string.move_incompatible_folder),
                service.moveAll(items, "Movies/$name/"))
            assertEquals(target, service.location(items[0]).relativePath)
            assertEquals("Movies/$name/", service.location(items[1]).relativePath)
        } finally {
            created.forEach { resolver.delete(it, null, null) }
        }
    }

    /**
     * What a photo in another app's own folder gets, where Android refuses the move (Android/media/com.whatsapp). Such a
     * photo needs the user's approval in Android's window, so this copies one of the test's own.
     */
    @Test fun aPhotoAndroidWillNotMoveIsCopiedUnchangedAndCanBePutBackUntilTheOriginalIsDeleted() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val resolver = context.contentResolver
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.ACCESS_MEDIA_LOCATION)
        val directory = "Pictures/GalleryMoveTest-${UUID.randomUUID()}/"
        val images = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val picture = java.io.File(context.cacheDir, "copy-out-${UUID.randomUUID()}.jpg")
        var source: Uri? = null
        var copy: Uri? = null
        fun number(uri: Uri, column: String) = resolver.query(uri, arrayOf(column), null, null, null)!!.use { if (it.moveToFirst()) it.getLong(0) else null }
        try {
            picture.outputStream().use { output ->
                Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).let { it.compress(Bitmap.CompressFormat.JPEG, 92, output); it.recycle() }
            }
            androidx.exifinterface.media.ExifInterface(picture).apply { setLatLong(48.137, 11.575); saveAttributes() }
            val bytes = picture.readBytes()
            source = requireNotNull(resolver.insert(images, ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "chat.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${directory}App/")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }))
            resolver.openOutputStream(source)!!.use { it.write(bytes) }
            val path = resolver.query(source, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)!!.use { it.moveToFirst(); it.getString(0) }
            assertTrue(java.io.File(path).setLastModified(1_600_000_000_000))
            resolver.update(source, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0); put(MediaStore.Images.Media.IS_FAVORITE, 1) }, null, null)
            assertEquals(1_600_000_000L, number(source, MediaStore.MediaColumns.DATE_MODIFIED))

            val service = PhotoMoveService(context)
            val photo = Photo(1, source.toString(), "chat.jpg", "App", "external_primary:${directory}App/", 0)
            val result = service.copyOut(source, service.location(photo), "${directory}Target/", video = false)
            assertTrue("$result", result is PhotoMoveResult.Copied)
            copy = Uri.parse((result as PhotoMoveResult.Copied).uri)

            assertEquals("${directory}Target/", service.location(photo.copy(uri = copy.toString())).relativePath)
            assertArrayEquals("Location and all", bytes, resolver.openInputStream(MediaStore.setRequireOriginal(copy))!!.use { it.readBytes() })
            assertEquals(1L, number(copy, MediaStore.MediaColumns.IS_FAVORITE))
            assertEquals("The original is in the bin", 1L, number(source, MediaStore.MediaColumns.IS_TRASHED))
            // It has no capture date, so the file's date is what keeps it from jumping to today in the library.
            assertEquals(1_600_000_000_000L, MediaRepository(context).loadPhotos().single { it.uri == copy.toString() }.dateTaken)

            assertTrue(service.putBack(photo, copy.toString()))
            assertNull(number(copy, MediaStore.MediaColumns._ID))
            assertEquals(0L, number(source, MediaStore.MediaColumns.IS_TRASHED))
            assertEquals("${directory}App/", service.location(photo).relativePath)
            assertArrayEquals(bytes, resolver.openInputStream(MediaStore.setRequireOriginal(source))!!.use { it.readBytes() })
            // An original that is not in the bin is never deleted.
            service.deleteOriginals(mapOf(photo to copy.toString()))
            assertEquals(0L, number(source, MediaStore.MediaColumns.IS_TRASHED))

            // Moved again and not undone: the original goes, but only while its copy is there.
            copy = Uri.parse((service.copyOut(source, service.location(photo), "${directory}Target/", video = false) as PhotoMoveResult.Copied).uri)
            service.deleteOriginals(mapOf(photo to "$images/${Long.MAX_VALUE}"))
            assertEquals(1L, number(source, MediaStore.MediaColumns.IS_TRASHED))
            service.deleteOriginals(mapOf(photo to copy.toString()))
            assertNull("The original is gone", number(source, MediaStore.MediaColumns._ID))
            assertArrayEquals(bytes, resolver.openInputStream(MediaStore.setRequireOriginal(copy))!!.use { it.readBytes() })
        } finally {
            picture.delete()
            listOfNotNull(source, copy).forEach { uri ->
                resolver.delete(uri, android.os.Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) })
            }
        }
    }

    /** Files made by [addPicture], and whatever the tests below copy from them, all under one folder of their own. */
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val images get() = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val everything get() = android.os.Bundle().apply {
        putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
    }

    private fun addPicture(path: String, name: String, bytes: ByteArray, favorite: Boolean = false): Photo {
        val uri = requireNotNull(context.contentResolver.insert(images, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, path)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }))
        context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
        context.contentResolver.update(uri, ContentValues().apply {
            put(MediaStore.Images.Media.IS_PENDING, 0)
            if (favorite) put(MediaStore.Images.Media.IS_FAVORITE, 1)
        }, null, null)
        return Photo(1, uri.toString(), name, path.trimEnd('/').substringAfterLast('/'), "external_primary:$path", 0, size = bytes.size.toLong())
    }

    private data class Row(val uri: Uri, val path: String, val name: String, val favorite: Boolean, val trashed: Boolean, val pending: Boolean)

    /** Every file below [directory], finished or not, in the bin or not. */
    private fun rows(directory: String): List<Row> = context.contentResolver.query(images, arrayOf(MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.IS_FAVORITE,
        MediaStore.MediaColumns.IS_TRASHED, MediaStore.MediaColumns.IS_PENDING), everything, null)!!.use { cursor ->
        buildList {
            while (cursor.moveToNext()) if (cursor.getString(1).orEmpty().startsWith(directory)) add(Row(
                android.content.ContentUris.withAppendedId(images, cursor.getLong(0)), cursor.getString(1), cursor.getString(2),
                cursor.getInt(3) == 1, cursor.getInt(4) == 1, cursor.getInt(5) == 1))
        }
    }

    private fun bytes(uri: Uri) = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }

    @Test fun copyingIntoSeveralFoldersLeavesTheOriginalsAloneAndUndoRemovesOnlyTheCopies() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.ACCESS_MEDIA_LOCATION)
        val directory = "Pictures/GalleryCopyTest-${UUID.randomUUID()}/"
        try {
            val red = byteArrayOf(1, 2, 3, 4)
            val blue = byteArrayOf(5, 6, 7)
            val first = addPicture("${directory}A/", "same.jpg", red, favorite = true)
            val second = addPicture("${directory}B/", "other.jpg", blue)
            val taken = addPicture("${directory}B/", "same.jpg", byteArrayOf(9))
            val before = rows(directory).toSet()
            val service = PhotoMoveService(context)

            // B holds the second item already, so it gets only the first; the new folder gets both.
            val result = service.copyAll(listOf(first, second), listOf("${directory}B/", "${directory}New/"))
            assertEquals(3, result.copies.size)
            assertEquals(listOf(2, 0, null), listOf(result.folders, result.failed, result.firstFailure))
            val made = rows(directory).filter { it.uri.toString() in result.copies }
            assertEquals("Only the copies are new", before, rows(directory).toSet() - made.toSet())
            assertEquals(listOf("${directory}B/", "${directory}New/", "${directory}New/"), made.map { it.path }.sorted())
            made.forEach { assertFalse("$it", it.favorite || it.trashed || it.pending) }
            val inB = made.single { it.path == "${directory}B/" }
            assertNotEquals("same.jpg", inB.name)
            assertArrayEquals(red, bytes(inB.uri))
            assertArrayEquals("The file with that name", byteArrayOf(9), bytes(Uri.parse(taken.uri)))
            assertArrayEquals(red, bytes(made.single { it.path == "${directory}New/" && it.name == "same.jpg" }.uri))
            assertArrayEquals(blue, bytes(made.single { it.name == "other.jpg" }.uri))

            assertEquals(0, service.removeCopies(result.copies))
            assertEquals(before, rows(directory).toSet())
            assertArrayEquals(red, bytes(Uri.parse(first.uri)))

            // One folder that cannot take a photo does not stop the others.
            val partly = service.copyAll(listOf(first), listOf("Movies/GalleryCopyTest/", "${directory}New/"))
            assertEquals(listOf(1, 1, 1, com.luma.gallery.R.string.move_incompatible_folder), listOf(partly.copies.size, partly.folders, partly.failed, partly.firstFailure))
        } finally {
            rows(directory).forEach { context.contentResolver.delete(it.uri, everything) }
        }
    }

    @Test fun aPhotoAndAVideoAreCopiedTogetherAndAVideoAloneIntoMovies() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.ACCESS_MEDIA_LOCATION)
        val name = "GalleryCopyTest-${UUID.randomUUID()}"
        val service = PhotoMoveService(context)
        val copies = mutableListOf<String>()
        val clip = createVideoFixture(context)
        try {
            val video = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY, android.content.ContentUris.parseId(clip))
            val film = Photo(2, video.toString(), "clip.mp4", "GalleryVideoQA", "external_primary:Movies/GalleryVideoQA/", 0, mimeType = "video/mp4")
            val from = service.location(film)
            val original = bytes(video)
            val photo = addPicture("Pictures/$name/A/", "photo.jpg", byteArrayOf(1, 2, 3))

            val both = service.copyAll(listOf(photo, film), listOf("Pictures/$name/Both/")).also { copies += it.copies }
            val alone = service.copyAll(listOf(film), listOf("Movies/$name/")).also { copies += it.copies }
            assertEquals(listOf(2, 0, 1, 0), listOf(both.copies.size, both.failed, alone.copies.size, alone.failed))
            listOf(both.copies[1] to "Pictures/$name/Both/", alone.copies.single() to "Movies/$name/").forEach { (copy, path) ->
                assertEquals(path, service.location(film.copy(uri = copy)).relativePath)
                assertEquals("video/mp4", context.contentResolver.getType(Uri.parse(copy)))
                assertArrayEquals(original, bytes(Uri.parse(copy)))
            }
            assertEquals("The video is where it was, not in the bin", from, service.location(film))
            assertArrayEquals(original, bytes(video))
        } finally {
            copies.forEach { context.contentResolver.delete(Uri.parse(it), everything) }
            context.contentResolver.delete(clip, null, null)
            rows("Pictures/$name/").forEach { context.contentResolver.delete(it.uri, everything) }
        }
    }

    @Test fun copyingThatIsCancelledRemovesWhatItMade() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.ACCESS_MEDIA_LOCATION)
        val directory = "Pictures/GalleryCopyTest-${UUID.randomUUID()}/"
        try {
            val big = addPicture("${directory}A/", "big.jpg", ByteArray(4 * 1024 * 1024) { (it * 31).toByte() })
            val before = rows(directory).toSet()
            val copying = launch(Dispatchers.Default) { PhotoMoveService(context).copyAll(listOf(big), (1..20).map { "${directory}T$it/" }) }
            withTimeout(30_000) { while (rows(directory).count { !it.pending } < 2) delay(10) }
            assertTrue("Still copying", copying.isActive)
            copying.cancelAndJoin()
            assertEquals(before, rows(directory).toSet())
        } finally {
            rows(directory).forEach { context.contentResolver.delete(it.uri, everything) }
        }
    }

    @Test fun invalidDestinationIsRejectedBeforeProviderAccess() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Validation happens before accessing the URI; no user media is needed for this boundary check.
        val photo = Photo(1, "content://media/external_primary/images/media/0", "fixture.jpg", "Source", "external_primary:Pictures/Source/", 0)
        assertTrue(PhotoMoveService(context).move(photo, "Pictures/../DCIM/") is PhotoMoveResult.Failure)
    }
}
