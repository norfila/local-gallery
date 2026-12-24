package com.luma.gallery.ui

import android.content.IntentSender
import android.view.Gravity
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoBatchMoveResult
import com.luma.gallery.data.PhotoMovePaths
import com.luma.gallery.data.PhotoMoveService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What a finished move leaves on screen: the message, where each item came from so it can be put back, and the items
 * that were copied because Android does not let them be moved, each with its copy's URI. Their originals are deleted
 * when the note goes, unless the move was [undone].
 */
internal class MoveNote(val message: String, val origins: Map<String, List<Photo>>, val copied: Map<Photo, String> = emptyMap()) {
    var undone = false
}

/** What finished copying leaves on screen: the message and the [copies], by URI, which Undo deletes. */
internal class CopyNote(val message: String, val copies: List<String>)

/** Groups items by the folder they are in now, as far as that is a folder a move can return them to. */
internal fun moveOrigins(photos: List<Photo>): Map<String, List<Photo>> = photos
    .mapNotNull { photo -> PhotoMovePaths.normalize(photo.folderKey.substringAfter(':'), photo.isVideo)?.let { it to photo } }
    .groupBy({ it.first }, { it.second })

/**
 * A note with one action at the bottom of the screen, for [millis], in the app's note design ([GalleryNote]). It is
 * its own small window, so it also shows above an open photo (itself a window above the library). Touches beside it and
 * the Back button go to whatever is underneath; a swipe puts it away.
 */
@Composable
internal fun ActionNote(message: String, action: String, onAction: () -> Unit, onDismiss: () -> Unit, millis: Long = QUICK_NOTE_MILLIS, bottom: Dp = 100.dp,
    icon: ImageVector = Icons.AutoMirrored.Outlined.DriveFileMove) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(message) { delay(accessibility.noteMillis(millis, action = true)); currentOnDismiss() }
    NoteWindow(bottom, onDismiss) {
        Box(Modifier.testTag("action-note")) { GalleryNote(message, icon = icon, action = action, onAction = onAction, onDismiss = onDismiss) }
    }
}

/**
 * Puts moved items back into the folders they came from. Android's approval for the move normally still holds;
 * if it does not, it is asked for once more, and items it refuses stay where they are and are counted in `failed`.
 * [onDone] also gets the copies that made way for their originals, by URI.
 */
@Composable
internal fun rememberMoveUndo(onDone: (restored: Int, failed: Int, putBack: Map<String, String>) -> Unit): (MoveNote) -> Unit {
    val context = LocalContext.current
    val service = remember(context) { PhotoMoveService(context) }
    val scope = rememberCoroutineScope()
    val currentOnDone by rememberUpdatedState(onDone)
    var origins by remember { mutableStateOf<Map<String, List<Photo>>>(emptyMap()) }
    var copied by remember { mutableStateOf<Map<Photo, String>>(emptyMap()) }
    var consented by remember { mutableStateOf(emptySet<String>()) }
    var asked by remember { mutableStateOf(emptySet<String>()) }
    var sender by remember { mutableStateOf<IntentSender?>(null) }

    // Each pass starts over: items already back in place count as moved again without being touched.
    fun run() {
        scope.launch(Dispatchers.Main.immediate) {
            var restored = 0
            var failed = 0
            for ((path, items) in origins) {
                when (val result = service.moveAll(items, path, consented)) {
                    is PhotoBatchMoveResult.NeedsPermission -> { asked = result.uris; sender = result.intentSender; return@launch }
                    is PhotoBatchMoveResult.Done -> { restored += result.moved; failed += result.failed }
                }
            }
            val putBack = mutableMapOf<String, String>()
            for ((photo, copy) in copied) if (service.putBack(photo, copy)) { restored++; putBack[copy] = photo.uri } else failed++
            origins = emptyMap()
            copied = emptyMap()
            consented = emptySet()
            currentOnDone(restored, failed, putBack)
        }
    }
    // Whatever the answer, the items asked about are not asked about again: a refusal ends as a failure.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        consented = consented + asked
        run()
    }
    LaunchedEffect(sender) {
        val request = sender ?: return@LaunchedEffect
        sender = null
        try { permission.launch(IntentSenderRequest.Builder(request).build()) }
        catch (_: Exception) { consented = consented + asked; run() }
    }
    return remember { { note: MoveNote -> origins = note.origins; copied = note.copied; consented = emptySet(); run() } }
}
