package com.luma.gallery.data

import android.Manifest
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.luma.gallery.R
import com.luma.gallery.image.fitsInFullSize
import com.luma.gallery.video.videoTracks
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Puts an edited photo or a cut video in the place of its original. The photo stays the same entry in Android's media list, and with
 * it its name, folder, albums and heart. Android has no way to bin the old version of an entry, so a proven copy of the
 * original goes to the bin first, and only then is the photo's file written. Whatever fails on the way, the original is
 * put back; should even that fail, it is in the bin.
 */
class PhotoReplaceService(context: Context) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val moves = PhotoMoveService(appContext)

    /** Why [photo] can only be edited as a copy, or null when it can be replaced: a text for the user. */
    suspend fun hindrance(photo: Photo): Int? = withContext(Dispatchers.IO) {
        if (!MediaBin.supported) return@withContext R.string.replace_failed
        if (photo.hidden) return@withContext R.string.replace_not_hidden
        val uri = mediaStoreUri(photo) ?: return@withContext R.string.replace_not_library
        if (runCatching { moves.location(photo) }.isFailure) return@withContext R.string.replace_not_library
        // Only a JPEG can be written back as what it was; others would lose transparency, animation or raw data.
        // Of videos an MP4: that is what a cut one is written as.
        if (photo.mimeType.lowercase() !in setOf("image/jpeg", "image/jpg", "video/mp4")) return@withContext R.string.replace_not_format
        if (appContext.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return@withContext R.string.replace_needs_locations
        if (photo.isVideo) {
            val tracks = videoTracks(appContext, uri) ?: return@withContext R.string.replace_not_library
            // A cut video has one of each.
            return@withContext if (tracks.pictures > 1 || tracks.sounds > 1) R.string.replace_not_tracks else null
        }
        val video = runCatching { resolver.openInputStream(uri)?.use(::containsVideo) }.getOrNull() ?: return@withContext R.string.replace_not_library
        when {
            video -> R.string.replace_not_motion
            !fitsInFullSize(appContext, uri) -> R.string.replace_not_memory
            else -> null
        }
    }

    /** What the user has to agree to before Android lets Gallery write to [photo]; null when it already may. */
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun permission(photo: Photo): IntentSender? = withContext(Dispatchers.IO) {
        val uri = mediaStoreUri(photo) ?: throw UserMessageException(R.string.replace_not_library)
        try {
            // Opened without emptying the file.
            resolver.openFileDescriptor(uri, "rw")?.close()
            null
        } catch (_: SecurityException) {
            MediaStore.createWriteRequest(resolver, listOf(uri)).intentSender
        } catch (_: FileNotFoundException) { throw UserMessageException(R.string.move_item_gone) }
    }

    /**
     * Replaces [photo] by the finished file [edited], after [permission]. Returns once Android's media list knows the new
     * file. A failure is thrown as a [UserMessageException] and leaves the photo as it was. [written] runs right after
     * the photo's file has been written, for tests.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun replace(photo: Photo, edited: File, written: () -> Unit = {}): Uri = withContext(Dispatchers.IO) {
        val uri = mediaStoreUri(photo) ?: throw UserMessageException(R.string.replace_not_library)
        val modified = number(uri, MediaStore.MediaColumns.DATE_MODIFIED)
        val original = try { moves.copyToBin(photo) } catch (failure: Exception) {
            // No room for a second file, for example. Nothing has been touched.
            if (failure is CancellationException || failure is UserMessageException) throw failure
            throw UserMessageException(R.string.replace_failed)
        }
        // From here on it runs to the end, also when the editor is closed meanwhile: half a photo is worse than either.
        withContext(NonCancellable) {
            try {
                write(uri) { edited.inputStream() }
                written()
                if (!digest(uri).contentEquals(edited.inputStream().use(::digest))) throw IOException("The photo was not written completely")
            } catch (failure: Throwable) {
                val restored = runCatching {
                    val before = digest(original)
                    if (!digest(uri).contentEquals(before)) write(uri) { resolver.openInputStream(original) ?: throw IOException("The copy in the bin is gone") }
                    digest(uri).contentEquals(before)
                }.getOrDefault(false)
                if (!restored) throw UserMessageException(R.string.replace_failed_in_bin)
                path(uri)?.let { runCatching { File(it).setLastModified(modified * 1000) } }
                runCatching { resolver.delete(original, null, null) }
                announce(uri, null)
                throw UserMessageException(if (failure is SecurityException) R.string.replace_denied else R.string.replace_failed)
            }
            announce(uri, edited.length())
        }
        uri
    }

    private fun write(uri: Uri, source: () -> InputStream) {
        // "t": a file that gets shorter must not keep the end of the old one.
        (resolver.openFileDescriptor(uri, "rwt") ?: throw IOException("The photo could not be opened")).use { file ->
            val output = FileOutputStream(file.fileDescriptor)
            source().use { it.copyTo(output) }
            output.flush()
            file.fileDescriptor.sync()
        }
    }

    /** Has Android read the file again, and waits until its media list has the new [size]: the pictures shown go by it. */
    private suspend fun announce(uri: Uri, size: Long?) {
        path(uri)?.let { path ->
            withTimeoutOrNull(5_000) {
                suspendCancellableCoroutine { done ->
                    MediaScannerConnection.scanFile(appContext, arrayOf(path), null) { _, _ -> if (done.isActive) done.resume(Unit) }
                }
            }
        }
        if (size != null) withTimeoutOrNull(5_000) { while (number(uri, MediaStore.MediaColumns.SIZE) != size) delay(50) }
    }

    private fun number(uri: Uri, column: String): Long = resolver.query(uri, arrayOf(column), null, null, null)
        ?.use { if (it.moveToFirst()) it.getLong(0) else 0 } ?: 0

    private fun path(uri: Uri): String? = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }

    /** Of the real bytes: without "require original" Android could blank the location in what it hands out. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun digest(uri: Uri): ByteArray? = resolver.openInputStream(MediaStore.setRequireOriginal(uri))?.use(::digest)

    private fun digest(input: InputStream): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val block = ByteArray(64 * 1024)
        while (true) { val count = input.read(block); if (count < 0) return digest.digest(); digest.update(block, 0, count) }
    }
}

/**
 * Whether a photo's file has a video in it, as motion photos do, whichever maker's: an MP4 begins with the length of its
 * first box, always below 256 bytes, and the letters "ftyp".
 */
internal fun containsVideo(input: InputStream): Boolean {
    val block = ByteArray(64 * 1024)
    var last = 0L
    while (true) {
        val count = input.read(block)
        if (count < 0) return false
        for (index in 0 until count) {
            last = (last shl 8) or (block[index].toLong() and 0xff)
            // 00 00 00 ?? f t y p
            if (last.toInt() == 0x66747970 && (last ushr 40) == 0L) return true
        }
    }
}
