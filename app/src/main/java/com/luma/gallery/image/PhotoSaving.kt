package com.luma.gallery.image

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.system.Os
import android.system.OsConstants
import androidx.annotation.RequiresApi
import com.luma.gallery.R
import com.luma.gallery.data.Photo
import com.luma.gallery.data.UserMessageException
import com.luma.gallery.data.isHiddenMediaPath
import com.luma.gallery.data.mediaStoreUri
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal fun editedCopyName(photo: Photo): String {
    val mark = if (photo.isVideo) "cut" else "edited"
    val stem = photo.name.substringBeforeLast('.').take(70).map { if (it.isLetterOrDigit() || it in "-_ ") it else '_' }.joinToString("").ifBlank { if (photo.isVideo) "Video" else "Photo" }
    return "${stem}_${mark}_${System.currentTimeMillis()}.${if (photo.isVideo) "mp4" else "jpg"}"
}

/**
 * Whether the phone has the free memory to edit the photo at [uri] in full size: the photo and the result are both in
 * memory for a moment, four bytes per pixel each, and an Ultra HDR photo's brightness map with them.
 */
internal suspend fun fitsInFullSize(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
    val (width, height) = imageSize(context, uri) ?: return@withContext false
    if (max(width, height) <= WORKING_SIDE) return@withContext true
    val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    width.toLong() * height * 4 * 5 / 2 < memory.availMem - memory.threshold
}

private fun imageSize(context: Context, uri: Uri): Pair<Int, Int>? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } }
    return if (bounds.outWidth > 0 && bounds.outHeight > 0) bounds.outWidth to bounds.outHeight else null
}

/**
 * Draws [edits] on [photo] and writes the finished JPEG with the photo's details to [file]. [working] is the editor's
 * picture; a larger photo is read again in full size, unless it does not fit into the memory. With [exact] (to replace
 * the photo) nothing may be missing: neither the full size nor the details. Otherwise a photo that Android cannot unpack in
 * full size is saved smaller. Returns whether the result has the full size.
 */
internal suspend fun writeEditedPhoto(context: Context, photo: Photo, working: Bitmap, edits: PhotoEdits, file: File, exact: Boolean): Boolean = withContext(Dispatchers.IO) {
    val uri = Uri.parse(photo.uri)
    val details = readPhotoDetails(context, photo, needsLocation = exact)
    if (exact && details == null) throw UserMessageException(R.string.replace_failed)
    val size = imageSize(context, uri)
    val larger = size != null && max(size.first, size.second) > max(working.width, working.height)
    val full = larger && fitsInFullSize(context, uri)
    if (exact && (size == null || larger && !full)) throw UserMessageException(R.string.replace_not_memory)
    val width: Int
    val height: Int
    val fullSize: Boolean
    try {
        val whole = if (!full) null else try { loadEditingBitmap(context, uri, Int.MAX_VALUE) } catch (failure: IOException) {
            // Also too little memory after all, which comes as an EditException.
            if (exact) throw UserMessageException(R.string.replace_not_memory)
            null
        }
        fullSize = !larger || whole != null
        val source = whole ?: working
        val output = try {
            currentCoroutineContext().ensureActive()
            renderPhotoEdits(source, edits, exact, if (edits.hidden.isEmpty()) null else coarsePhoto(working))
        } finally { if (source !== working) source.recycle() }
        width = output.width
        height = output.height
        try {
            currentCoroutineContext().ensureActive()
            file.outputStream().use { stream ->
                if (!output.compress(Bitmap.CompressFormat.JPEG, 95, stream)) throw EditException(R.string.edit_error_encode)
                stream.fd.sync()
            }
        } finally {
            if (Build.VERSION.SDK_INT >= 34) output.gainmap?.gainmapContents?.recycle()
            output.recycle()
        }
    } catch (memory: OutOfMemoryError) { throw EditException(R.string.edit_error_memory_save, memory) }
    currentCoroutineContext().ensureActive()
    if (details != null) try { writePhotoDetails(file, details, width, height) } catch (failure: Exception) {
        if (exact) throw UserMessageException(R.string.replace_failed)
    }
    // Read back to the end, small: a file that was cut short or is damaged must not get any further.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val whole = bounds.outWidth == width && bounds.outHeight == height &&
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 8 })?.recycle() != null
    if (!whole) throw EditException(R.string.edit_error_encode)
    fullSize
}

private const val EDITED_FILE = "edited-"

/** Runs [use] with a file of the app that is gone afterwards. */
internal suspend fun <T> withEditedFile(context: Context, ending: String = ".jpg", use: suspend (File) -> T): T {
    val file = withContext(Dispatchers.IO) { File.createTempFile(EDITED_FILE, ending, context.cacheDir) }
    try { return use(file) } finally { file.delete() }
}

/**
 * Removes the files of [withEditedFile] that stayed in [cache] because the app was closed in the middle of a save; a long
 * video's can be very large. Only those last written before [started], when the app started: a later one is in use.
 */
internal fun removeUnfinishedEdits(cache: File, started: Long) {
    cache.listFiles { file -> file.isFile && file.name.startsWith(EDITED_FILE) && file.lastModified() < started }?.forEach(File::delete)
}

/** The new photo, and whether it has the full size of its original. */
internal class SavedCopy(val uri: Uri, val fullSize: Boolean)

/** A new MediaStore item (or an ACTION_CREATE_DOCUMENT result on Android 8/9) is the only write target. */
internal suspend fun saveEditedCopy(context: Context, photo: Photo, bitmap: Bitmap, edits: PhotoEdits, document: Uri? = null): SavedCopy = withContext(Dispatchers.IO) {
    withEditedFile(context) { file ->
        var fullSize = true
        val uri = storeCopy(context, photo, file, editedCopyName(photo), document) { fullSize = writeEditedPhoto(context, photo, bitmap, edits, file, exact = false) }
        SavedCopy(uri, fullSize)
    }
}

/** Has [write] fill [file] and puts it into the library as [name], in the original's folder where Android allows it, beside no original's name and never over one; or into [document]. */
internal suspend fun storeCopy(context: Context, original: Photo, file: File, name: String, document: Uri?, write: suspend () -> Unit): Uri = withContext(Dispatchers.IO) {
    if (document != null && document == Uri.parse(original.uri)) throw UserMessageException(R.string.edit_error_overwrite)
    val resolver = context.contentResolver
    if (document != null) rejectOriginalDestination(context, Uri.parse(original.uri), document)
    var created: Uri? = document
    try {
        write()
        val uri = document ?: if (Build.VERSION.SDK_INT >= 29) {
            createBeside(context, original, name) ?: throw EditException(R.string.edit_error_create)
        } else throw EditException(R.string.edit_error_location)
        created = uri
        resolver.openOutputStream(uri, "wt")?.use { stream -> file.inputStream().use { it.copyTo(stream) } } ?: throw EditException(R.string.edit_error_write)
        currentCoroutineContext().ensureActive()
        if (document == null && Build.VERSION.SDK_INT >= 29) {
            if (resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) <= 0)
                throw EditException(R.string.edit_error_publish)
        }
        uri
    } catch (failure: Throwable) {
        created?.let { runCatching { resolver.delete(it, null, null) } }
        throw failure
    }
}

/**
 * A new, still empty item in the folder of [original]. Without access to all files Android lets no app create photos or
 * videos in some folders, such as Download or another app's own; and a hidden folder would take the copy out of the library. The copy then belongs to
 * Pictures/Gallery or Movies/Gallery.
 */
@RequiresApi(Build.VERSION_CODES.Q)
private fun createBeside(context: Context, original: Photo, name: String): Uri? {
    val video = original.isVideo
    fun create(volume: String, folder: String): Uri? = context.contentResolver.insert(
        if (video) MediaStore.Video.Media.getContentUri(volume) else MediaStore.Images.Media.getContentUri(volume), ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            if (original.dateTaken > 0) put(MediaStore.MediaColumns.DATE_TAKEN, original.dateTaken)
        })
    val beside = libraryFolder(context, original)?.takeIf { (_, folder) -> folder.isNotEmpty() && !isHiddenMediaPath(folder.trimEnd('/'), name) }
        ?.let { (volume, folder) -> try { create(volume, folder) } catch (_: RuntimeException) { null } }
    return beside ?: create(MediaStore.VOLUME_EXTERNAL_PRIMARY, "${if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES}/Gallery/")
}

/** The storage volume and the folder of [photo] as Android's media list has them; null for one that is not in it. */
@RequiresApi(Build.VERSION_CODES.Q)
private fun libraryFolder(context: Context, photo: Photo): Pair<String, String>? = runCatching {
    val uri = mediaStoreUri(photo) ?: return null
    context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0).orEmpty() to it.getString(1).orEmpty() else null }
}.getOrNull()

/** Where the [copy] of [original] went when it could not be in the same folder, such as "Movies/Gallery"; otherwise null. */
internal suspend fun folderElsewhere(context: Context, original: Photo, copy: Photo): String? = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < 29) return@withContext null
    val there = libraryFolder(context, copy) ?: return@withContext null
    there.second.trimEnd('/').takeIf { there != libraryFolder(context, original) && it.isNotEmpty() }
}

private fun rejectOriginalDestination(context: Context, original: Uri, destination: Uri) {
    // URI aliases can refer to the same file. Open without truncation and compare the
    // underlying files before any write or cleanup is allowed to touch the destination.
    val resolver = context.contentResolver
    val source = resolver.openFileDescriptor(original, "r") ?: throw EditException(R.string.edit_error_verify)
    source.use { sourceDescriptor ->
        val target = resolver.openFileDescriptor(destination, "rw") ?: throw EditException(R.string.edit_error_verify)
        target.use { targetDescriptor ->
            val sourceStat = Os.fstat(sourceDescriptor.fileDescriptor)
            val targetStat = Os.fstat(targetDescriptor.fileDescriptor)
            val sameFile = OsConstants.S_ISREG(sourceStat.st_mode) && OsConstants.S_ISREG(targetStat.st_mode) &&
                sourceStat.st_dev == targetStat.st_dev && sourceStat.st_ino == targetStat.st_ino
            if (sameFile) throw UserMessageException(R.string.edit_error_overwrite)
        }
    }
}
