package com.luma.gallery.video

import android.Manifest
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.R
import com.luma.gallery.data.MediaRepository
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoReplaceService
import com.luma.gallery.data.UserMessageException
import com.luma.gallery.data.VideoMetadataReader
import com.luma.gallery.image.folderElsewhere
import com.luma.gallery.image.withEditedFile
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Cutting real videos: where they begin and end afterwards, what they keep, and replacing them. */
@RunWith(AndroidJUnit4::class)
class VideoCuttingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val resolver get() = context.contentResolver
    private val folder = "Movies/GalleryCutTest-${UUID.randomUUID()}/"
    private val created = mutableListOf<Uri>()

    @Before fun allowed() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_MEDIA_LOCATION)
    }

    @After fun cleanUp() {
        if (Build.VERSION.SDK_INT < 30) return
        (created + rows()).distinctBy { it.lastPathSegment }.forEach { runCatching { resolver.delete(it, everything()) } }
    }

    @Test fun aCutBeginsAndEndsAtTheChosenPictureAndKeepsTheDetails() = runBlocking {
        val video = video(CountingVideo())
        cutAndCheck(video, VideoCut(700, 5_100))
    }

    @Test fun aCutBetweenTwoCompletePicturesOfTheVideoIsExactToo() = runBlocking {
        cutAndCheck(video(CountingVideo()), VideoCut(2_300, 3_500))
    }

    /** Another kind of picture than the phone's encoder makes: the pieces do not fit together, and all is encoded anew. */
    @Test fun aVideoThePhoneCannotContinueIsExactToo() = runBlocking {
        cutAndCheck(video(CountingVideo(likeACamera = false)), VideoCut(700, 5_100))
    }

    /** The library then keeps it lying and turned, which must count neither as smaller nor as turned. */
    @Test fun aTallVideoStaysTallWhenAllOfItIsEncodedAnew() = runBlocking {
        cutAndCheck(video(CountingVideo(likeACamera = false, rotation = 0, tall = true)), VideoCut(700, 5_100))
    }

    @Test fun aScreenRecordingCanEndWhereNothingMoves() = runBlocking {
        val (length, numbers) = cutStandingStill(sounds = 0, VideoCut(700, 3_500))
        assertEquals(2_800f, length.toFloat(), 100f)
        // The last picture before the stillness stays.
        numbers.forEachIndexed { index, number -> assertEquals("$numbers", minOf(21 + index * 6, 60).toFloat(), number.toFloat(), 1.5f) }
    }

    @Test fun aScreenRecordingCanBeginWhereNothingMovesAndItsSoundStaysWithIt() = runBlocking {
        val (length, numbers) = cutStandingStill(sounds = 1, VideoCut(3_000, 5_500))
        assertEquals(2_500f, length.toFloat(), 100f)
        assertEquals(2_500f, soundLength(created.last()).toFloat(), 100f)
        // After a second something moves again; the first new picture is there from the beginning.
        assertEquals(120f, numbers[0].toFloat(), 1.5f)
        for (index in 6 until numbers.size) assertEquals("$numbers", 90f + index * 6, numbers[index].toFloat(), 1.5f)
    }

    private fun soundLength(uri: Uri): Long {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            return (0 until extractor.trackCount).map(extractor::getTrackFormat).single { it.getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
                .getLong(MediaFormat.KEY_DURATION) / 1000
        } finally { extractor.release() }
    }

    /** As above, but what moves first is an ordinary picture, which needs those before it. */
    @Test fun aScreenRecordingCanBeginStandingStillBeforeAnOrdinaryPicture() = runBlocking {
        val (length, numbers) = cutStandingStill(sounds = 1, VideoCut(2_600, 5_500), still = 61..104)
        assertEquals(2_900f, length.toFloat(), 100f)
        assertEquals(2_900f, soundLength(created.last()).toFloat(), 100f)
        for (index in 5 until numbers.size) assertEquals("$numbers", 78f + index * 6, numbers[index].toFloat(), 1.5f)
    }

    /** Nothing new for a while; from 2 to 4 seconds, the first picture after it is a complete one. */
    private suspend fun cutStandingStill(sounds: Int, cut: VideoCut, still: IntRange = 61..119): Pair<Long, List<Int>> {
        val video = video(CountingVideo(sounds = sounds, rotation = 0, tall = true, still = still))
        val copy = saveCutCopy(context, video, cut, video.durationMillis)
        created += copy.uri
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, copy.uri)
            val length = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            return length to (0 until cut.length step 200).map { CountingVideo.numberAt(retriever, it, 0) }
        } finally { retriever.release() }
    }

    @Test fun aCopyLiesInTheFolderOfItsOriginal() = runBlocking {
        val camera = photo(CountingVideo(seconds = 2).create(context, "DCIM/GalleryCutTest/").also(created::add))
        val copy = saveCutCopy(context, camera, VideoCut(0, 1_500), camera.durationMillis).uri.also(created::add)
        assertEquals("DCIM/GalleryCutTest/", folderOf(copy))
        assertNull(folderElsewhere(context, camera, photo(copy)))
    }

    /** Only with access to all files does Android let an app put a video there. */
    @Test fun aCopyOfAVideoInDownloadLiesThereOrInMoviesAndTheAppSaysSo() = runBlocking {
        val file = CountingVideo(seconds = 2).file(context)
        val download = try {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, android.content.ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            })!!.also { uri -> resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } } }
        } finally { file.delete() }
        created += download
        val video = photo(download)
        val copy = saveCutCopy(context, video, VideoCut(0, 1_500), video.durationMillis).uri.also(created::add)
        val allowed = android.os.Environment.isExternalStorageManager()
        Log.i("VideoCuttingTest", "All files: $allowed, copy in ${folderOf(copy)}")
        assertEquals(if (allowed) "Download/" else "Movies/Gallery/", folderOf(copy))
        assertEquals(if (allowed) null else "Movies/Gallery", folderElsewhere(context, video, photo(copy)))
    }

    private fun folderOf(uri: Uri): String = resolver.query(uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)!!.use { it.moveToFirst(); it.getString(0) }

    @Test fun onlyTheEndCanBeCut() = runBlocking {
        cutAndCheck(video(CountingVideo(rotation = 0)), VideoCut(0, 3_000))
    }

    @Test fun aVideoWithoutSoundInTheNewerFormatIsExactToo() = runBlocking {
        cutAndCheck(video(CountingVideo(mime = MediaFormat.MIMETYPE_VIDEO_HEVC, sounds = 0, rotation = 270)), VideoCut(1_400, 6_000))
    }

    @Test fun aReplacedVideoStaysTheSameEntryAndItsOriginalWaitsInTheBin() = runBlocking {
        val video = video(CountingVideo())
        val uri = Uri.parse(video.uri)
        val before = bytes(uri)
        val service = PhotoReplaceService(context)
        assertNull(service.hindrance(video))
        assertNull(service.permission(video))
        withEditedFile(context, ".mp4") { file ->
            assertTrue(writeCutVideo(context, video, VideoCut(1_000, 4_000), video.durationMillis, file, exact = true) {})
            assertEquals(uri, service.replace(video, file))
            assertArrayEquals(file.readBytes(), bytes(uri))
        }
        val after = photo(uri)
        assertEquals(video.name, after.name)
        assertEquals(video.dateTaken, after.dateTaken)
        assertTrue("${after.durationMillis}", abs(after.durationMillis - 3_000) < 100)
        val binned = rows().filter { it.lastPathSegment != uri.lastPathSegment }
        assertEquals(1, binned.size)
        assertArrayEquals(before, bytes(binned.single()))
    }

    @Test fun whatCannotBeReplacedSaysWhyAndACopyOfItStillWorks() = runBlocking {
        val service = PhotoReplaceService(context)
        val twoSounds = video(CountingVideo(sounds = 2, seconds = 3))
        assertEquals(R.string.replace_not_tracks, service.hindrance(twoSounds))
        assertEquals(R.string.replace_not_format, service.hindrance(twoSounds.copy(mimeType = "video/webm")))
        assertEquals(R.string.replace_not_hidden, service.hindrance(twoSounds.copy(hidden = true)))
        cutAndCheck(twoSounds, VideoCut(500, 2_500))
    }

    @Test fun aCancelledCutLeavesNothing() = runBlocking {
        val video = video(CountingVideo(mime = MediaFormat.MIMETYPE_VIDEO_HEVC, seconds = 8))
        val before = context.cacheDir.list()!!.toSet()
        val cutting = launch(Dispatchers.Main) { saveCutCopy(context, video, VideoCut(500, 8_000), video.durationMillis) }
        delay(400)
        assertTrue(cutting.isActive)
        cutting.cancel()
        cutting.join()
        assertTrue(rows().none { it.lastPathSegment != video.uri.substringAfterLast('/') })
        assertTrue(context.cacheDir.list()!!.none { it.startsWith("edited-") && it !in before })
    }

    @Test fun withoutRoomNothingIsTouched() = runBlocking {
        val video = video(CountingVideo(seconds = 2)).copy(size = Long.MAX_VALUE / 100)
        val failure = runCatching { saveCutCopy(context, video, VideoCut(0, 1_500), video.durationMillis) }.exceptionOrNull()
        assertEquals(R.string.cut_error_space, (failure as UserMessageException).messageRes)
    }

    private suspend fun cutAndCheck(video: Photo, cut: VideoCut) {
        var progress = 0f
        val started = System.currentTimeMillis()
        val copy = saveCutCopy(context, video, cut, video.durationMillis) { progress = it }
        created += copy.uri
        Log.i("VideoCuttingTest", "$cut of ${video.durationMillis}: ${System.currentTimeMillis() - started} ms, progress $progress")
        assertTrue(copy.fullSize)
        val before = VideoMetadataReader.read(context, Uri.parse(video.uri), true)!!
        val after = VideoMetadataReader.read(context, copy.uri, true)!!
        // As shown, turned already.
        assertEquals(before.width to before.height, after.width to after.height)
        if (before.rotation != 0) assertEquals(before.rotation, after.rotation)
        assertEquals(before.dateTaken, after.dateTaken)
        assertEquals(before.coordinates!!.first, after.coordinates!!.first, .001)
        assertEquals(before.coordinates!!.second, after.coordinates!!.second, .001)
        assertEquals(before.hasAudio, after.hasAudio)
        assertEquals(video.dateTaken, photo(copy.uri).dateTaken)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, copy.uri)
            val length = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            val expected = minOf(cut.end, video.durationMillis) - cut.start
            val numbers = (0 until expected step 200).map { CountingVideo.numberAt(retriever, it, before.rotation) }
            Log.i("VideoCuttingTest", "length $length for $expected, pictures $numbers")
            assertTrue("$length for $expected", abs(length - expected) <= 100)
            numbers.forEachIndexed { index, number ->
                val wanted = ((cut.start + index * 200) * CountingVideo.RATE / 1000f)
                assertTrue("At ${index * 200} ms picture $number instead of $wanted: $numbers", abs(number - wanted) <= 1.5f)
            }
        } finally { retriever.release() }
    }

    private suspend fun video(source: CountingVideo): Photo = photo(source.create(context, folder).also(created::add))
    /** As the library reads it, with what the file itself says. */
    private suspend fun photo(uri: Uri): Photo = MediaRepository(context).use { repository ->
        val found = repository.loadPhotos().single { it.uri.substringAfterLast('/') == uri.lastPathSegment && it.isVideo }
        VideoMetadataReader.read(context, uri, true)!!.applyTo(found)
    }
    private fun bytes(uri: Uri): ByteArray = resolver.openInputStream(MediaStore.setRequireOriginal(uri))!!.use { it.readBytes() }
    private fun everything() = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE); putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) }
    private fun rows(): List<Uri> {
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val query = everything().apply {
            putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE 'counting-%_cut_%'")
            putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(folder))
        }
        return resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), query, null)!!.use { cursor ->
            buildList { while (cursor.moveToNext()) add(android.content.ContentUris.withAppendedId(collection, cursor.getLong(0))) }
        }
    }
}
