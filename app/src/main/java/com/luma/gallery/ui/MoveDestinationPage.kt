package com.luma.gallery.ui

import android.app.Activity
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luma.gallery.R
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoBatchMoveResult
import com.luma.gallery.data.PhotoCopyResult
import com.luma.gallery.data.PhotoMoveLocation
import com.luma.gallery.data.PhotoMovePaths
import com.luma.gallery.data.PhotoMoveService
import com.luma.gallery.data.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Moves or copies one item (from the viewer) or a whole selection: a page of folders in the Folders page's [arrangement].
 * It opens for moving: a tap on a folder moves the items there, as a tap on an album adds them. For copying, taps tick
 * folders and the button below copies into all of them; closing the page while it does stops and removes what was
 * copied. The caller offers to undo either, copying through [onCopied]. For a move, the
 * page closes as soon as anything has moved and reports through [onMoved] what moved and how many items
 * stayed, and whether Android's approval window interrupted it; it stays open, with the reason, when nothing did.
 */
@Composable
internal fun MoveDestinationPage(photos: List<Photo>, availablePhotos: List<Photo>, arrangement: CoverArrangement,
    onColumnsChange: (Int) -> Unit, onDismiss: () -> Unit,
    onMoved: (result: PhotoBatchMoveResult.Done, androidAsked: Boolean) -> Unit, onCopied: (PhotoCopyResult) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val service = remember(context) { PhotoMoveService(context) }
    val scope = rememberCoroutineScope()
    val single = photos.singleOrNull()
    val key = single?.uri ?: photos.size
    // One item is looked up, so a file that is gone or was opened from another app is refused before a folder is
    // picked. A selection comes from the library, whose folder keys already hold each item's volume and path.
    var location by remember(key) { mutableStateOf<PhotoMoveLocation?>(null) }
    val currentPath = if (single != null) location?.relativePath
        else remember(photos) { photos.map { it.folderKey.substringAfter(':') }.distinct().singleOrNull() }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var loading by remember(key) { mutableStateOf(single != null) }
    var busy by remember { mutableStateOf(false) }
    var creating by rememberSaveable(key) { mutableStateOf(false) }
    var folderName by rememberSaveable(key) { mutableStateOf("") }
    var copying by rememberSaveable(key) { mutableStateOf(false) }
    // The folders to copy into, and those of them that do not exist yet: Android creates one with its first file.
    var ticked by rememberSaveable(key) { mutableStateOf(emptyList<String>()) }
    var added by rememberSaveable(key) { mutableStateOf(emptyList<String>()) }
    var pendingDestination by rememberSaveable(key) { mutableStateOf<String?>(null) }
    var requestedSender by remember { mutableStateOf<android.content.IntentSender?>(null) }
    var requestedUris by remember { mutableStateOf(emptySet<String>()) }
    var consented by remember { mutableStateOf(emptySet<String>()) }
    val currentOnMoved by rememberUpdatedState(onMoved)
    val currentOnCopied by rememberUpdatedState(onCopied)
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    fun performMove(destination: String) {
        busy = true
        error = null
        scope.launch(Dispatchers.Main.immediate) {
            when (val result = service.moveAll(photos, destination, consented)) {
                is PhotoBatchMoveResult.NeedsPermission -> {
                    pendingDestination = destination
                    requestedUris = result.uris
                    requestedSender = result.intentSender
                }
                is PhotoBatchMoveResult.Done -> {
                    busy = false
                    pendingDestination = null
                    if (result.moved > 0) { currentOnMoved(result, consented.isNotEmpty()); currentOnDismiss() }
                    else error = resources.getString(result.firstFailure ?: R.string.move_not_possible)
                }
            }
        }
    }

    fun performCopy() {
        busy = true
        error = null
        scope.launch(Dispatchers.Main.immediate) {
            val result = service.copyAll(photos, ticked)
            busy = false
            if (result.copies.isNotEmpty()) { currentOnCopied(result); currentOnDismiss() }
            else error = resources.getString(result.firstFailure ?: R.string.copy_failed_storage)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val destination = pendingDestination
        pendingDestination = null
        if (result.resultCode == Activity.RESULT_OK && destination != null) { consented = consented + requestedUris; performMove(destination) }
        else { busy = false; error = resources.getString(R.string.move_cancelled) }
    }
    LaunchedEffect(requestedSender) {
        val sender = requestedSender ?: return@LaunchedEffect
        requestedSender = null
        try { permissionLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
        catch (_: Exception) { pendingDestination = null; busy = false; error = resources.getString(R.string.move_request_failed) }
    }
    LaunchedEffect(key) {
        val photo = single ?: return@LaunchedEffect
        try { location = service.location(photo) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.userMessage(resources, R.string.move_not_possible) }
        finally { loading = false }
    }
    val ready = !loading && (single == null || location != null)
    val existing = remember(location, availablePhotos, photos, copying) {
        if (single == null) PhotoMovePaths.sharedDestinations(availablePhotos, photos, withCurrent = copying)
        else location?.let { PhotoMovePaths.destinations(availablePhotos, it.volume, if (copying) "" else it.relativePath, single.isVideo) }.orEmpty()
    }
    val destinations = if (copying) added + existing.filter { it !in added } else existing
    val mixed = remember(photos) { photos.any { it.isVideo } && photos.any { !it.isVideo } }
    // Covers and counts come from what the library holds in each folder, on the volumes the items are on.
    val volumes = remember(location, photos) { location?.let { setOf(it.volume) } ?: photos.mapTo(hashSetOf()) { it.folderKey.substringBefore(':', "") } }
    val folderContents = remember(availablePhotos, volumes) {
        availablePhotos.filter { !it.hidden && it.folderKey.substringBefore(':', "") in volumes }.groupBy { it.folderKey.substringAfter(':') }
    }
    val newFolder = PhotoMovePaths.newFolder(folderName, photos)
    // The phone's storage does not tell "Trip" from "trip".
    val newIsCurrent = newFolder != null && newFolder.equals(currentPath, ignoreCase = true)

    fun useNewFolder(path: String) {
        creating = false
        if (!copying) return performMove(path)
        val known = destinations.firstOrNull { it.equals(path, ignoreCase = true) }
        if (known == null) added = listOf(path) + added
        ticked = (ticked + (known ?: path)).distinct()
        folderName = ""
    }

    DestinationPage(stringResource(R.string.viewer_move), "move-photo-dialog", onDismiss, closeEnabled = !busy || copying) {
        Column(Modifier.padding(start = 22.dp, end = 22.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(single?.name ?: pluralStringResource(R.plurals.item_count, photos.size, photos.size), maxLines = 2,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("move-subject"))
            currentPath?.takeIf { it.trimEnd('/').isNotEmpty() }?.let { Text(stringResource(R.string.move_from, it.trimEnd('/')), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            SegmentedChoice(listOf(
                Segment(false, stringResource(R.string.move_action), Icons.AutoMirrored.Outlined.DriveFileMove, "move-choice-move"),
                Segment(true, stringResource(R.string.copy_action), Icons.Outlined.ContentCopy, "move-choice-copy"),
            ), copying, { if (it != copying) { copying = it; error = null; ticked = emptyList(); added = emptyList() } }, Modifier.padding(vertical = 6.dp), enabled = !busy)
            Text(transferHint(photos, currentPath, copying), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("move-hint"))
            if (mixed) Text(stringResource(R.string.move_mixed_note), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("move-mixed-note"))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("move-error")) }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (ready) CoverCollection(destinations, key = { it }, arrangement, stringResource(R.string.view_folders),
            entry = { path ->
                folderEntry(path, folderContents[path].orEmpty(), if (copying) path in ticked else null, here = path.equals(currentPath, ignoreCase = true))
            }, onOpen = { path -> if (!copying) performMove(path) else ticked = if (path in ticked) ticked - path else ticked + path },
            modifier = Modifier.weight(1f), testTag = "move-folder-grid", top = 14.dp, bottomContentPadding = 24.dp, enabled = !busy, picking = true, onColumnsChange = onColumnsChange,
            first = { shape ->
                NewDestination(stringResource(R.string.move_new_folder), arrangement, shape, Modifier.testTag("move-new-folder"), enabled = !busy) {
                    error = null
                    creating = true
                }
            })
        else Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { if (loading) CircularProgressIndicator() }
        if (copying) FooterButton(copyLabel(photos, ticked), ::performCopy, Modifier.testTag("copy-to-folders"), enabled = ready && !busy && ticked.isNotEmpty())
    }
    // A new folder is named in a small dialog. Its button moves the items there, or ticks the folder for copying.
    if (creating) GalleryAlertDialog(
        onDismissRequest = { creating = false },
        title = { Text(stringResource(R.string.move_new_folder)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(folderName, { folderName = it }, label = { Text(stringResource(R.string.move_folder_name)) }, singleLine = true,
                    isError = folderName.isNotBlank() && newFolder == null,
                    supportingText = { Text(stringResource(R.string.move_folder_in, PhotoMovePaths.newFolderRoot(photos))) },
                    modifier = Modifier.fillMaxWidth().testTag("move-folder-name"))
                if (newIsCurrent) Text(stringResource(R.string.move_same_folder), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { newFolder?.let(::useNewFolder) },
            enabled = newFolder != null && !newIsCurrent, modifier = Modifier.testTag("confirm-new-folder")) {
            Text(stringResource(if (copying) R.string.copy_add_folder else R.string.move_action)) } },
        dismissButton = { TextButton(onClick = { creating = false }) { Text(stringResource(R.string.action_cancel)) } },
        modifier = Modifier.testTag("move-new-folder-dialog"),
    )
}

/** What a tap on a folder does, and for a move out of another app's own folder, that this app loses sight of the item. */
@Composable
private fun transferHint(photos: List<Photo>, currentPath: String?, copying: Boolean): String {
    if (copying) return pluralStringResource(R.plurals.copy_hint, photos.size)
    val move = pluralStringResource(R.plurals.move_hint, photos.size)
    val fromApp = photos.any { PhotoMovePaths.inAppFolder(currentPath ?: it.folderKey.substringAfter(':')) }
    return if (fromApp) "$move ${pluralStringResource(R.plurals.move_hint_app, photos.size)}" else move
}

/** "Copy to 3 folders · 12 MB": how many folders are ticked and the storage the copies take, when it is known. */
@Composable
private fun copyLabel(photos: List<Photo>, folders: List<String>): String {
    if (folders.isEmpty()) return stringResource(R.string.copy_action)
    val label = pluralStringResource(R.plurals.copy_to_folders, folders.size, folders.size)
    if (photos.any { it.size <= 0 }) return label
    val bytes = photos.sumOf { photo -> photo.size * folders.count { it != photo.folderKey.substringAfter(':') } }
    return stringResource(R.string.copy_button_size, label, Formatter.formatShortFileSize(LocalContext.current, bytes))
}

/**
 * A folder to move or copy into: its cover and number when the library has media there, its name, and its path below.
 * [ticked] is null for a move. The folder the items are in ([here], only shown for copying) cannot be ticked.
 */
@Composable
private fun folderEntry(path: String, contents: List<Photo>, ticked: Boolean?, here: Boolean): CoverEntry {
    val folder = path.trimEnd('/')
    val name = folder.substringAfterLast('/')
    // Names repeat (Camera, Screenshots), so the path tells two folders apart; a top-level folder is its own path.
    return CoverEntry("move-folder-$path", name, contents.firstOrNull(), contents.size.takeIf { it > 0 },
        pluralStringResource(R.plurals.item_count, contents.size, contents.size),
        detail = if (here) stringResource(R.string.copy_already_here) else folder.takeIf { it != name }, ticked = ticked, locked = here)
}
