package com.luma.gallery.video

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.math.PI
import kotlin.math.sin

/**
 * A video whose pictures say their own number: eight upright bars, light for 1 and dark for 0. So a cut can be checked to
 * the picture. A complete picture comes only every [keySeconds], as with a phone's camera.
 */
internal class CountingVideo(val mime: String = MediaFormat.MIMETYPE_VIDEO_AVC, val seconds: Int = 6, val rotation: Int = 90, val sounds: Int = 1, val keySeconds: Int = 2, val likeACamera: Boolean = true, tall: Boolean = false,
    /** Pictures left out, as a recording of the screen does while nothing moves: the one before them stays. */ private val still: IntRange = IntRange.EMPTY) {
    // Tall: kept upright, as recordings of the screen are, not lying and turned.
    private val width = if (tall) HEIGHT else WIDTH
    private val height = if (tall) WIDTH else HEIGHT
    // Finished pictures may only be taken out up to a complete one; the others build on those before them.
    private val untilComplete = (still.last + 1) % (keySeconds * RATE) == 0

    private class Sample(val track: Int, val bytes: ByteArray, val info: MediaCodec.BufferInfo)

    fun file(context: Context): File {
        val file = File(context.cacheDir, "counting-${UUID.randomUUID()}.mp4")
        val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer.setOrientationHint(rotation)
        muxer.setLocation(48.137f, 11.575f)
        val samples = mutableListOf<Sample>()
        val formats = mutableListOf<MediaFormat>()
        encode(mime, MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 1_500_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, RATE)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, keySeconds)
            if (likeACamera && mime == MediaFormat.MIMETYPE_VIDEO_AVC) {
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel41)
            }
            if (likeACamera) {
                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            }
        }, seconds * RATE, { it * 1_000_000L / RATE }, formats, samples) { frame, input ->
            for (y in 0 until height) for (x in 0 until width) input.put(if (frame shr (if (height > width) y * 8 / height else x * 8 / width) and 1 == 1) 200.toByte() else 50.toByte())
            repeat(width * height / 2) { input.put(128.toByte()) }
        }
        repeat(sounds) {
            encode(MediaFormat.MIMETYPE_AUDIO_AAC, MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SOUND_RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
            }, seconds * SOUND_RATE / 1024, { it * 1024L * 1_000_000 / SOUND_RATE }, formats, samples) { frame, input ->
                repeat(1024) { input.putShort((sin((frame * 1024 + it) * 2 * PI * 440 / SOUND_RATE) * 9000).toInt().toShort()) }
            }
        }
        val tracks = formats.map(muxer::addTrack)
        muxer.start()
        samples.filterNot { untilComplete && formats[it.track].getString(MediaFormat.KEY_MIME) == mime && (it.info.presentationTimeUs * RATE / 1_000_000 + .5).toInt() in still }.sortedBy { it.info.presentationTimeUs }.forEach { muxer.writeSampleData(tracks[it.track], ByteBuffer.wrap(it.bytes), it.info) }
        muxer.stop()
        muxer.release()
        return file
    }

    private fun encode(mime: String, format: MediaFormat, frames: Int, time: (Int) -> Long, formats: MutableList<MediaFormat>, samples: MutableList<Sample>, fill: (Int, ByteBuffer) -> Unit) {
        val encoder = MediaCodec.createEncoderByType(mime)
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val info = MediaCodec.BufferInfo()
            val track = formats.size
            var frame = 0
            var ended = false
            while (!ended) {
                if (mime.startsWith("video/") && !untilComplete) while (frame in still) frame++
                if (frame <= frames) encoder.dequeueInputBuffer(5_000).takeIf { it >= 0 }?.let { index ->
                    if (frame == frames) encoder.queueInputBuffer(index, 0, 0, time(frame), MediaCodec.BUFFER_FLAG_END_OF_STREAM) else {
                        val input = encoder.getInputBuffer(index)!!.apply { clear(); order(java.nio.ByteOrder.nativeOrder()) }
                        fill(frame, input)
                        encoder.queueInputBuffer(index, 0, input.position(), time(frame), 0)
                    }
                    frame++
                }
                val index = encoder.dequeueOutputBuffer(info, 5_000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) formats += encoder.outputFormat
                else if (index >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val bytes = ByteArray(info.size).also { encoder.getOutputBuffer(index)!!.apply { position(info.offset) }.get(it) }
                        samples += Sample(track, bytes, MediaCodec.BufferInfo().apply { set(0, bytes.size, info.presentationTimeUs, info.flags) })
                    }
                    ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    encoder.releaseOutputBuffer(index, false)
                }
            }
        } finally { encoder.release() }
    }

    /** In the library, taken on 14 November 2023 as far as the library knows. */
    fun create(context: Context, folder: String, name: String? = null): Uri {
        val file = file(context)
        try {
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name ?: file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            })!!
            resolver.openOutputStream(uri)!!.use { output -> file.inputStream().use { it.copyTo(output) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return uri
        } finally { file.delete() }
    }

    companion object {
        const val WIDTH = 320
        const val HEIGHT = 240
        const val RATE = 30
        const val SOUND_RATE = 44_100

        /** Removes this app's test videos from Android's bin, where replacing puts the originals. */
        @RequiresApi(30)
        fun emptyBin(context: Context) {
            val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val binned = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE 'counting-%' OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE 'gallery-actions-%-video%'")
            }
            context.contentResolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), binned, null)!!.use { cursor ->
                while (cursor.moveToNext()) runCatching {
                    context.contentResolver.delete(ContentUris.withAppendedId(collection, cursor.getLong(0)), Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) })
                }
            }
        }

        /** The number the picture shown at [millis] says. */
        fun numberAt(retriever: MediaMetadataRetriever, millis: Long, rotation: Int): Int {
            val picture = retriever.getFrameAtTime(millis * 1000, MediaMetadataRetriever.OPTION_CLOSEST)!!
            return number(picture, rotation).also { picture.recycle() }
        }

        /** Turned with the video, the bars lie across and are read from top to bottom, or the other way round. */
        fun number(picture: Bitmap, rotation: Int, across: Float = .5f): Int = (0 until 8).sumOf { bit ->
            val along = ((if (rotation >= 180) 7 - bit else bit) + .5f) / 8
            val upright = picture.height > picture.width
            val light = Color.green(if (upright) picture.getPixel((picture.width * across).toInt(), (picture.height * along).toInt()) else picture.getPixel((picture.width * along).toInt(), (picture.height * across).toInt()))
            if (light > 120) 1 shl bit else 0
        }
    }
}
