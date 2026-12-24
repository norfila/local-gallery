package com.luma.gallery.data

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import com.luma.gallery.R
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class PhotoMoveLocation(val volume: String, val relativePath: String, val displayName: String)

sealed interface PhotoMoveResult {
    data object Moved : PhotoMoveResult
    /** The item could only be copied: it is now [uri], and the original waits in Android's bin (see [PhotoMoveService.deleteOriginals]). */
    data class Copied(val uri: String) : PhotoMoveResult
    data class NeedsPermission(val intentSender: IntentSender) : PhotoMoveResult
    data class Failure(@StringRes val messageRes: Int) : PhotoMoveResult
}

sealed interface PhotoBatchMoveResult {
    /**
     * [firstFailure] explains why the first of the [failed] items stayed where it was. [replaced] holds the moved items
     * that have a new URI (see [PhotoMoveResult.Copied]), old to new.
     */
    data class Done(val moved: Int, val failed: Int, @StringRes val firstFailure: Int?, val replaced: Map<String, String> = emptyMap()) : PhotoBatchMoveResult
    data class NeedsPermission(val intentSender: IntentSender, val uris: Set<String>) : PhotoBatchMoveResult
}

/**
 * What [PhotoMoveService.copyAll] did: the new files' URIs, how many folders got one, and how many copies failed, with
 * the reason of the first.
 */
data class PhotoCopyResult(val copies: List<String>, val folders: Int, val failed: Int, @StringRes val firstFailure: Int?)

/**
 * A MediaStore move retains the row/URI, original bytes, metadata and direct album membership.
 *
 * The exception are items in another app's own folder (Android/media/<app>, where WhatsApp keeps its photos): Android
 * lets nobody move a file out of there, not even with the user's approval, unless the app has all files access. Those
 * are copied. Once the copy is proven to be the same, the original goes to the bin, only for as long as the move can be
 * undone; [deleteOriginals] then removes it.
 *
 * [copyAll] makes copies on purpose, in one or several folders, and never touches the originals.
 */
class PhotoMoveService(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    suspend fun location(photo: Photo): PhotoMoveLocation = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw UserMessageException(R.string.move_requires_android_10)
        }
        val uri = mediaUri(photo)
        val volume = MediaStore.getVolumeName(uri)
        if (volume == MediaStore.VOLUME_INTERNAL || volume == MediaStore.VOLUME_EXTERNAL) throw UserMessageException(R.string.move_open_from_library)
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) throw UserMessageException(R.string.move_item_gone)
            PhotoMoveLocation(volume, cursor.getString(0).orEmpty(), cursor.getString(1).orEmpty())
        } ?: throw UserMessageException(R.string.move_item_gone)
    }

    suspend fun move(photo: Photo, destination: String, allowPermissionRequest: Boolean = true): PhotoMoveResult = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext PhotoMoveResult.Failure(R.string.move_requires_android_10)
        }
        val target = PhotoMovePaths.normalize(destination, photo.isVideo)
            ?: return@withContext PhotoMoveResult.Failure(R.string.move_incompatible_folder)
        try {
            val current = location(photo)
            if (current.relativePath == target) return@withContext PhotoMoveResult.Moved
            val uri = mediaUri(photo)
            val changed = try {
                resolver.update(uri, ContentValues().apply {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, target)
                }, null, null)
            } catch (refused: IllegalArgumentException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && PhotoMovePaths.inAppFolder(current.relativePath)) {
                    return@withContext copyOut(uri, current, target, photo.isVideo)
                }
                throw refused
            }
            if (changed != 1) PhotoMoveResult.Failure(R.string.move_failed_removed)
            else PhotoMoveResult.Moved
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (denied: SecurityException) {
            if (!allowPermissionRequest) {
                return@withContext PhotoMoveResult.Failure(R.string.move_write_denied)
            }
            try {
                val sender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    MediaStore.createWriteRequest(resolver, listOf(mediaUri(photo))).intentSender
                } else (denied as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
                if (sender != null) PhotoMoveResult.NeedsPermission(sender)
                else PhotoMoveResult.Failure(R.string.move_write_unavailable)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                PhotoMoveResult.Failure(R.string.move_write_unavailable)
            }
        } catch (failure: UserMessageException) {
            PhotoMoveResult.Failure(failure.messageRes)
        } catch (_: IllegalArgumentException) {
            PhotoMoveResult.Failure(R.string.move_not_allowed)
        } catch (_: Exception) {
            PhotoMoveResult.Failure(R.string.move_failed_storage)
        }
    }

    /** Copies the item at [source] to [target] and puts the original in the bin; on any failure only the original is left. */
    @RequiresApi(Build.VERSION_CODES.R)
    internal suspend fun copyOut(source: Uri, from: PhotoMoveLocation, target: String, video: Boolean): PhotoMoveResult {
        val copy = copyFile(source, from, target, video, keepFavorite = true, R.string.move_needs_locations, R.string.move_failed_storage)
        var finished = false
        try {
            if (!trash(source, true)) return PhotoMoveResult.Failure(R.string.move_failed_removed)
            finished = true
            return PhotoMoveResult.Copied(copy.toString())
        } finally {
            if (!finished) runCatching { resolver.delete(copy, null, null) }
        }
    }

    /**
     * Puts a proven copy of [photo] in the bin and leaves the photo itself alone (see [PhotoReplaceService]). Where
     * Android lets no app create a photo, such as in Download, the copy belongs to Pictures/Gallery instead.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    internal suspend fun copyToBin(photo: Photo): Uri {
        val from = location(photo)
        suspend fun copyTo(folder: String) = copyFile(mediaUri(photo), from, folder, photo.isVideo, keepFavorite = false,
            R.string.replace_needs_locations, R.string.replace_failed)
        val copy = try { copyTo(from.relativePath) } catch (refused: IllegalArgumentException) {
            if (refused is UserMessageException) throw refused
            copyTo("Pictures/Gallery/")
        }
        var finished = false
        try {
            if (!trash(copy, true)) throw UserMessageException(R.string.replace_failed)
            finished = true
            return copy
        } finally {
            if (!finished) runCatching { resolver.delete(copy, null, null) }
        }
    }

    /**
     * Writes a second file with the bytes and the date of the item at [source] into [target] and proves that it is the
     * same. Android numbers its name when the folder has one like it. Anything that goes wrong, or being cancelled,
     * leaves no copy; the reason is thrown as a [UserMessageException].
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun copyFile(source: Uri, from: PhotoMoveLocation, target: String, video: Boolean, keepFavorite: Boolean,
        @StringRes needsLocations: Int, @StringRes failed: Int): Uri {
        // Without access to photo locations Android hands out the file with its location blanked, and says nothing.
        val original = MediaStore.setRequireOriginal(source)
        val opened = try { resolver.openInputStream(original) } catch (_: UnsupportedOperationException) {
            throw UserMessageException(needsLocations)
        } ?: throw UserMessageException(failed)
        var copy: Uri? = null
        var finished = false
        try {
            val modified = opened.use { input ->
                val (type, date) = resolver.query(source, arrayOf(MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DATE_MODIFIED), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) to it.getLong(1) else null } ?: throw UserMessageException(R.string.move_item_gone)
                val collection = if (video) MediaStore.Video.Media.getContentUri(from.volume) else MediaStore.Images.Media.getContentUri(from.volume)
                val created = resolver.insert(collection, ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, from.displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, type)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, target)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }) ?: throw UserMessageException(failed)
                copy = created
                val written = MessageDigest.getInstance("SHA-256")
                (resolver.openFileDescriptor(created, "w") ?: throw UserMessageException(failed)).use { file ->
                    val output = FileOutputStream(file.fileDescriptor)
                    input.forEachBlock { block, count -> written.update(block, 0, count); output.write(block, 0, count) }
                    output.flush()
                    file.fileDescriptor.sync()
                }
                if (!written.digest().contentEquals(digest(MediaStore.setRequireOriginal(created)))) throw UserMessageException(failed)
                date
            }
            val created = copy ?: throw UserMessageException(failed)
            // Android takes a new file's date from the file itself once it is published; see MediaRepository for its use.
            resolver.query(created, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                ?.let { runCatching { File(it).setLastModified(modified * 1000) } }
            val published = resolver.update(created, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
                if (keepFavorite && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) put(MediaStore.MediaColumns.IS_FAVORITE, if (favorite(source)) 1 else 0)
            }, null, null)
            if (published != 1) throw UserMessageException(failed)
            finished = true
            return created
        } finally {
            if (!finished) copy?.let { runCatching { resolver.delete(it, null, null) } }
        }
    }

    /**
     * Copies every item into every folder of [destinations], each on its own volume; the originals are only read. An
     * item that is in one of the folders already is not copied there. A copy is a new item without the original's heart
     * and albums. Being cancelled removes the copies made so far.
     */
    suspend fun copyAll(photos: List<Photo>, destinations: Collection<String>): PhotoCopyResult {
        val copies = mutableListOf<String>()
        try {
            return withContext(Dispatchers.IO) {
                val folders = mutableSetOf<String>()
                var failed = 0
                var firstFailure: Int? = null
                for (photo in photos) for (destination in destinations) try {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) throw UserMessageException(R.string.move_requires_android_10)
                    val target = PhotoMovePaths.normalize(destination, photo.isVideo) ?: throw UserMessageException(R.string.move_incompatible_folder)
                    val from = location(photo)
                    if (from.relativePath.equals(target, ignoreCase = true)) continue
                    copies += copyFile(mediaUri(photo), from, target, photo.isVideo, keepFavorite = false,
                        R.string.copy_needs_locations, R.string.copy_failed_storage).toString()
                    folders += target
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    failed++
                    if (firstFailure == null) firstFailure = (failure as? UserMessageException)?.messageRes ?: R.string.copy_failed_storage
                }
                PhotoCopyResult(copies, folders.size, failed, firstFailure)
            }
        } catch (cancelled: CancellationException) {
            // Also when the last copy was done but nobody is left to hear of it, and so to offer Undo.
            withContext(NonCancellable) { removeCopies(copies) }
            throw cancelled
        }
    }

    /** Undoes [copyAll]: deletes its [copies], which are Gallery's own files, and returns how many could not be deleted. */
    suspend fun removeCopies(copies: List<String>): Int = withContext(Dispatchers.IO) {
        copies.count { copy -> runCatching { resolver.delete(Uri.parse(copy), null, null) }.isFailure }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun favorite(uri: Uri): Boolean = resolver.query(uri, arrayOf(MediaStore.MediaColumns.IS_FAVORITE), null, null, null)
        ?.use { it.moveToFirst() && it.getInt(0) == 1 } == true

    /** Undoes a [PhotoMoveResult.Copied]: the original comes back from the bin, then the copy goes. */
    suspend fun putBack(original: Photo, copy: String): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext false
        try {
            if (!trash(mediaUri(original), false)) return@withContext false
            resolver.delete(Uri.parse(copy), null, null)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { false }
    }

    /**
     * Ends a [PhotoMoveResult.Copied] for good: deletes the originals of [copied] (each with its copy's URI) that are in
     * the bin and whose copy is there. One that cannot be deleted stays in the bin until Android empties it.
     */
    suspend fun deleteOriginals(copied: Map<Photo, String>) = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext
        for ((photo, copy) in copied) try {
            val original = mediaUri(photo)
            if (trashed(original) == true && trashed(Uri.parse(copy)) == false) {
                resolver.delete(original, Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) })
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { }
    }

    /** Whether the item at [uri] is in the bin; null when it is gone. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun trashed(uri: Uri): Boolean? = resolver.query(uri, arrayOf(MediaStore.MediaColumns.IS_TRASHED),
        Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }, null)
        ?.use { if (it.moveToFirst()) it.getInt(0) == 1 else null }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun trash(uri: Uri, trashed: Boolean): Boolean = resolver.update(uri, ContentValues().apply {
        put(MediaStore.MediaColumns.IS_TRASHED, if (trashed) 1 else 0)
    }, Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }) == 1

    private suspend fun digest(uri: Uri): ByteArray? = resolver.openInputStream(uri)?.use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        input.forEachBlock { block, count -> digest.update(block, 0, count) }
        digest.digest()
    }

    /** Reads to the end block by block, and stops between two when cancelled: a long video takes a while. */
    private suspend inline fun InputStream.forEachBlock(use: (block: ByteArray, count: Int) -> Unit) {
        val block = ByteArray(64 * 1024)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = read(block)
            if (count < 0) break
            use(block, count)
        }
    }

    /**
     * Moves every item it can and reports the rest. Items Android protects are asked for together where it allows
     * (Android 11+), otherwise one at a time; [consented] holds the items already asked for, so a refusal that
     * outlives the user's yes ends as a failure instead of a second question.
     */
    suspend fun moveAll(photos: List<Photo>, destination: String, consented: Set<String> = emptySet()): PhotoBatchMoveResult = withContext(Dispatchers.IO) {
        var moved = 0
        var failed = 0
        var firstFailure: Int? = null
        val replaced = mutableMapOf<String, String>()
        val protectedItems = mutableListOf<Photo>()
        photos.forEach { photo ->
            when (val result = move(photo, destination, allowPermissionRequest = false)) {
                PhotoMoveResult.Moved -> moved++
                is PhotoMoveResult.Copied -> { moved++; replaced[photo.uri] = result.uri }
                is PhotoMoveResult.NeedsPermission -> Unit
                is PhotoMoveResult.Failure ->
                    if (result.messageRes == R.string.move_write_denied && photo.uri !in consented) protectedItems += photo
                    else { failed++; if (firstFailure == null) firstFailure = result.messageRes }
            }
        }
        if (protectedItems.isNotEmpty()) {
            val asking = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) protectedItems else protectedItems.take(1)
            val sender = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) MediaStore.createWriteRequest(resolver, asking.map(::mediaUri)).intentSender
                else (move(asking.single(), destination) as? PhotoMoveResult.NeedsPermission)?.intentSender
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
            if (sender != null) return@withContext PhotoBatchMoveResult.NeedsPermission(sender, asking.mapTo(hashSetOf()) { it.uri })
            failed += protectedItems.size
            if (firstFailure == null) firstFailure = R.string.move_write_unavailable
        }
        PhotoBatchMoveResult.Done(moved, failed, firstFailure, replaced)
    }

    private fun mediaUri(photo: Photo): Uri {
        val uri = Uri.parse(photo.libraryUri ?: photo.uri)
        if (uri.scheme != "content" || uri.authority != MediaStore.AUTHORITY || uri.pathSegments.lastOrNull()?.toLongOrNull() == null) {
            throw UserMessageException(R.string.move_open_from_library)
        }
        return uri
    }
}
