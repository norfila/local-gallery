package com.luma.gallery.video

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.Mp4OrientationData
import androidx.media3.container.Mp4TimestampData
import androidx.media3.exoplayer.MetadataRetriever
import androidx.media3.muxer.MuxerUtil
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.InAppMp4Muxer
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.luma.gallery.R
import com.luma.gallery.data.Photo
import com.luma.gallery.data.UserMessageException
import com.luma.gallery.image.SavedCopy
import com.luma.gallery.image.editedCopyName
import com.luma.gallery.image.storeCopy
import com.luma.gallery.image.withEditedFile
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** What a video file holds, as far as a cut must not lose it. */
internal data class VideoTracks(val pictures: Int, val sounds: Int, val width: Int, val height: Int, val hdr: Boolean)

/** Reads what the video at [uri] holds; null when it cannot be read. */
internal suspend fun videoTracks(context: Context, uri: Uri): VideoTracks? = withContext(Dispatchers.IO) {
    readTracks { it.setDataSource(context, original(context, uri), null) }
}

private fun readTracks(open: (MediaExtractor) -> Unit): VideoTracks? = runCatching {
    val extractor = MediaExtractor()
    try {
        open(extractor)
        val formats = (0 until extractor.trackCount).map(extractor::getTrackFormat)
        val pictures = formats.filter { it.mime.startsWith("video/") }
        val picture = pictures.first()
        VideoTracks(pictures.size, formats.count { it.mime.startsWith("audio/") },
            picture.getInteger(MediaFormat.KEY_WIDTH), picture.getInteger(MediaFormat.KEY_HEIGHT),
            hdr = picture.containsKey(MediaFormat.KEY_COLOR_TRANSFER) &&
                picture.getInteger(MediaFormat.KEY_COLOR_TRANSFER) in setOf(MediaFormat.COLOR_TRANSFER_ST2084, MediaFormat.COLOR_TRANSFER_HLG))
    } finally { extractor.release() }
}.getOrNull()

private val MediaFormat.mime: String get() = getString(MediaFormat.KEY_MIME).orEmpty()

/** The file as it is: without "require original" Android takes the location out of what it hands over. */
private fun original(context: Context, uri: Uri): Uri {
    if (Build.VERSION.SDK_INT < 29 || uri.authority != MediaStore.AUTHORITY ||
        context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED) return uri
    val original = MediaStore.setRequireOriginal(uri)
    return if (runCatching { context.contentResolver.openFileDescriptor(original, "r")!!.close() }.isSuccess) original else uri
}

/**
 * Writes the part [cut] of [video], which is [duration] long, to [file], an MP4 with the video's place, date and rotation.
 * What was cut off is not in it. The pictures are copied as they are, only those from the new beginning to the next
 * complete picture of the video are encoded anew; where the phone's encoder does not fit the video, all are, with the
 * bitrate the video had. Returns whether size and HDR are the video's own. With [exact] (to replace the video) nothing
 * else is good enough. [onProgress] goes from 0 to 1.
 */
@OptIn(UnstableApi::class)
internal suspend fun writeCutVideo(context: Context, video: Photo, cut: VideoCut, duration: Long, file: File, exact: Boolean, onProgress: (Float) -> Unit): Boolean {
    val source = withContext(Dispatchers.IO) { original(context, Uri.parse(video.uri)) }
    val before = videoTracks(context, Uri.parse(video.uri)) ?: throw UserMessageException(R.string.cut_error_open)
    val bytes = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.openFileDescriptor(source, "r")?.use { it.statSize } }.getOrNull()?.takeIf { it > 0 } ?: video.size
    }
    // A cut that keeps the very end names none: the video's length in whole milliseconds could miss its last picture.
    val item = MediaItem.Builder().setUri(source).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
        .setStartPositionMs(cut.start).apply { if (cut.end < duration) setEndPositionMs(cut.end) }.build()).build()
    val encoder = DefaultEncoderFactory.Builder(context).apply {
        // Left to itself the encoder takes far less than a phone's camera does.
        if (bytes > 0 && duration > 0) setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder()
            .setBitrate((bytes * 8_000 / duration).coerceIn(500_000, 200_000_000).toInt()).build())
    }.build().let { wished ->
        // A wished bitrate would otherwise count as a reason to encode everything.
        object : Codec.EncoderFactory by wished { override fun videoNeedsEncoding() = false }
    }
    // Read from the video itself: what is encoded anew comes without it.
    val details = withContext(Dispatchers.IO) { fileDetails(context, source) }
    val muxer = InAppMp4Muxer.Factory { entries ->
        entries.removeAll { it !is Mp4OrientationData }
        entries += details
        // Without a date of its own the video would get today's.
        if (details.none { it is Mp4TimestampData } && video.dateTaken > 0) {
            val seconds = Mp4TimestampData.unixTimeToMp4TimeSeconds(video.dateTaken)
            entries += Mp4TimestampData(seconds, seconds)
        }
    }
    // A recording of the screen has no new pictures while nothing moves: the last one stays until the chosen end.
    muxer.setVideoDurationUs(cut.length * 1000)
    val continued = withContext(Dispatchers.IO) { !beginsStandingStill(context, source, cut.start) }
    withContext(Dispatchers.Main) {
        coroutineScope {
            var transformer: Transformer? = null
            val watching = launch {
                val progress = ProgressHolder()
                while (true) {
                    if (transformer?.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(progress.progress / 100f)
                    delay(150)
                }
            }
            try {
                suspendCancellableCoroutine { done ->
                    val running = Transformer.Builder(context).setEncoderFactory(encoder).setMuxerFactory(muxer)
                        // Not the faster edit list: with it the cut-off beginning would stay in the file.
                        .experimentalSetTrimOptimizationEnabled(continued)
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                Log.i(TAG, "Cut: optimization ${exportResult.optimizationResult}, encoder ${exportResult.videoEncoderName}")
                                if (done.isActive) done.resume(Unit)
                            }
                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                if (done.isActive) done.resumeWithException(exportException)
                            }
                        }).build()
                    transformer = running
                    running.start(EditedMediaItem.Builder(item).build(), file.path)
                }
            } finally {
                watching.cancel()
                // Also lets go of the phone's decoder and encoder after a cancelled cut.
                transformer?.cancel()
            }
        }
    }
    val after = withContext(Dispatchers.IO) { finished(file, cut) } ?: throw IOException("The cut video is not complete")
    if (after.sounds == 0 && before.sounds > 0) throw IOException("The cut video has lost its sound")
    // An upright video that is encoded anew is kept lying, with a note to turn it.
    val whole = setOf(after.width, after.height) == setOf(before.width, before.height) && after.hdr == before.hdr
    if (exact && !whole) throw UserMessageException(R.string.replace_not_quality)
    return whole
}

/**
 * Whether nothing new is shown from [start] until the next complete picture, as in a recording of a screen on which
 * nothing moves. Copying would then begin only at that picture, and the sound until there would be lost.
 */
private fun beginsStandingStill(context: Context, uri: Uri, start: Long): Boolean = runCatching {
    if (start == 0L) return false
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(context, uri, null)
        extractor.selectTrack((0 until extractor.trackCount).first { extractor.getTrackFormat(it).mime.startsWith("video/") })
        extractor.seekTo(start * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        while (extractor.sampleTime >= 0) {
            val moment = extractor.sampleTime / 1000
            if (moment >= start) return moment - start > 100 && extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
            if (!extractor.advance()) break
        }
        false
    } finally { extractor.release() }
}.getOrDefault(false)

/** What the file at [uri] says about the whole video and an MP4 can say again: its place, its date, the speed it was taken with. */
@OptIn(UnstableApi::class)
private fun fileDetails(context: Context, uri: Uri): Set<Metadata.Entry> {
    val groups = MetadataRetriever.retrieveMetadata(context, MediaItem.fromUri(uri)).get(20, TimeUnit.SECONDS)
    val found = LinkedHashSet<Metadata.Entry>()
    for (group in 0 until groups.length) for (track in 0 until groups[group].length) {
        val metadata = groups[group].getFormat(track).metadata ?: continue
        for (index in 0 until metadata.length()) found += metadata[index]
    }
    return found.filterTo(LinkedHashSet()) {
        MuxerUtil.isMetadataSupported(it) && it !is Mp4OrientationData && (it !is Mp4TimestampData || it.creationTimestampSeconds > UNIX_START)
    }
}

/** What the finished [file] holds, or null when it cannot be read or does not have the length of [cut]. */
private fun finished(file: File, cut: VideoCut): VideoTracks? {
    val length = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally { retriever.release() }
    }.getOrNull() ?: return null
    // Pictures and sound rarely end at the same moment.
    if (abs(length - cut.length) > 700) return null
    RandomAccessFile(file, "rw").use { it.fd.sync() }
    return readTracks { it.setDataSource(file.path) }
}

private const val TAG = "VideoCutting"
/** 1970 in seconds since 1904, from where MP4 counts. */
private const val UNIX_START = 2_082_844_800L

/** Saves the part [cut] of [video] as a new video. Returns where, and whether it kept size and HDR. */
internal suspend fun saveCutCopy(context: Context, video: Photo, cut: VideoCut, duration: Long, document: Uri? = null, onProgress: (Float) -> Unit = {}): SavedCopy =
    withEditedFile(context, ".mp4") { file ->
        // Once in the app's own folder and once in the library.
        requireSpace(context, video, cut, duration, copies = 2)
        var whole = true
        val uri = storeCopy(context, video, file, editedCopyName(video), document) { whole = writeCutVideo(context, video, cut, duration, file, exact = false, onProgress) }
        SavedCopy(uri, whole)
    }

/** Says so before the work begins when the phone has no room for [copies] of the cut video and [more] bytes. */
internal suspend fun requireSpace(context: Context, video: Photo, cut: VideoCut, duration: Long, copies: Int, more: Long = 0) = withContext(Dispatchers.IO) {
    val size = if (duration > 0) video.size.toDouble() * cut.length / duration * 1.15 else 0.0
    if (size * copies + more + 20_000_000 > context.cacheDir.usableSpace) throw UserMessageException(R.string.cut_error_space)
}
