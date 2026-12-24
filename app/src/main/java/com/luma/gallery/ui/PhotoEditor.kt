package com.luma.gallery.ui

import android.app.Activity
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.PhotoFilter
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.scale
import androidx.core.view.WindowCompat
import com.luma.gallery.R
import com.luma.gallery.data.MediaBin
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoReplaceService
import com.luma.gallery.data.UserMessageException
import com.luma.gallery.image.EditException
import com.luma.gallery.image.PhotoEdits
import com.luma.gallery.image.coarsePhoto
import com.luma.gallery.image.editedCopyName
import com.luma.gallery.image.fitsInFullSize
import com.luma.gallery.image.loadEditingBitmap
import com.luma.gallery.image.saveEditedCopy
import com.luma.gallery.image.withEditedFile
import com.luma.gallery.image.writeEditedPhoto
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What became of the edited photo or the cut video. SMALLER_COPY: with less than the original, because of this phone. */
enum class PhotoSaved { COPY, SMALLER_COPY, REPLACED }

/** What saving can do with the open photo: [hindrance] says why it cannot be replaced, null when it can. */
internal class SaveChoice(@StringRes val hindrance: Int?, val fullSize: Boolean)

/** Edits an oriented working image. Saving makes a new JPEG or replaces the photo; [onSaved] tells which. */
@Composable
fun PhotoEditor(photo: Photo, onDismiss: () -> Unit, onSaved: (Uri, PhotoSaved) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val currentOnSaved by rememberUpdatedState(onSaved)
    val state = remember(photo.uri) { EditorState() }
    var loadError by remember(photo.uri) { mutableStateOf<String?>(null) }
    var pendingEdits by remember { mutableStateOf<PhotoEdits?>(null) }

    LaunchedEffect(photo.uri) {
        try {
            val bitmap = loadEditingBitmap(context, Uri.parse(photo.uri))
            state.bitmap = bitmap
            state.coarse = withContext(Dispatchers.Default) { coarsePhoto(bitmap) }
            state.thumbnail = withContext(Dispatchers.Default) { bitmap.thumbnail() }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { loadError = resources.getString((failure as? EditException)?.messageRes ?: R.string.edit_error_open) }
    }

    fun saving(@StringRes failed: Int, block: suspend () -> Unit) {
        state.busy = true
        state.error = null
        scope.launch(Dispatchers.Main.immediate) {
            try { block() } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if (failure !is UserMessageException) Log.w("PhotoEditor", "Saving failed", failure)
                state.busy = false
                state.error = resources.getString((failure as? EditException)?.messageRes ?: (failure as? UserMessageException)?.messageRes ?: failed)
            }
        }
    }
    fun saveCopy(document: Uri?, snapshot: PhotoEdits) {
        val source = state.bitmap ?: return
        saving(R.string.edit_error_save) {
            val copy = saveEditedCopy(context, photo, source, snapshot, document)
            state.busy = false
            currentOnSaved(copy.uri, if (copy.fullSize) PhotoSaved.COPY else PhotoSaved.SMALLER_COPY)
        }
    }
    val createCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        val snapshot = pendingEdits
        pendingEdits = null
        if (uri == null || snapshot == null) state.busy = false else saveCopy(uri, snapshot)
    }
    fun saveCopy() {
        if (Build.VERSION.SDK_INT >= 29) saveCopy(null, state.edits) else {
            pendingEdits = state.edits
            state.busy = true
            state.error = null
            createCopy.launch(editedCopyName(photo))
        }
    }

    val replacing = remember(context) { PhotoReplaceService(context) }
    @RequiresApi(Build.VERSION_CODES.R)
    fun replace(snapshot: PhotoEdits) {
        val source = state.bitmap ?: return
        saving(R.string.replace_failed) {
            val uri = withEditedFile(context) { file ->
                writeEditedPhoto(context, photo, source, snapshot, file, exact = true)
                replacing.replace(photo, file)
            }
            state.busy = false
            currentOnSaved(uri, PhotoSaved.REPLACED)
        }
    }
    val askAndroid = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { answer ->
        val snapshot = pendingEdits
        pendingEdits = null
        state.busy = false
        if (Build.VERSION.SDK_INT >= 30 && snapshot != null && answer.resultCode == Activity.RESULT_OK) replace(snapshot)
    }
    @RequiresApi(Build.VERSION_CODES.R)
    fun replace() {
        val snapshot = state.edits
        saving(R.string.replace_failed) {
            val question = replacing.permission(photo)
            if (question == null) replace(snapshot) else {
                pendingEdits = snapshot
                askAndroid.launch(IntentSenderRequest.Builder(question).build())
            }
        }
    }

    // Copy or replace is asked each time. Without Android's bin (before Android 11) there is only the copy, and no question.
    var choice by remember(photo.uri) { mutableStateOf<SaveChoice?>(null) }
    var choosing by remember(photo.uri) { mutableStateOf(false) }
    fun save() {
        if (!MediaBin.supported) saveCopy() else if (!choosing) {
            choosing = true
            state.error = null
            scope.launch(Dispatchers.Main.immediate) {
                try { choice = SaveChoice(replacing.hindrance(photo), fitsInFullSize(context, Uri.parse(photo.uri))) } finally { choosing = false }
            }
        }
    }

    // Back or ✕ with unsaved edits asks first: a slip into the system back gesture must not lose work.
    var confirmDiscard by remember(photo.uri) { mutableStateOf(false) }
    fun close() {
        if (state.busy) return
        if (state.isEdited) confirmDiscard = true else onDismiss()
    }

    // Back ends the typing first and keeps the text.
    GalleryDialog(onDismissRequest = { if (state.typing != null) state.endTyping() else close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val dark = LocalGalleryDarkTheme.current
        val screen = LocalConfiguration.current
        val sideways = screen.screenWidthDp > screen.screenHeightDp
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).testTag("photo-editor")) {
                // Sideways the options stand beside the photo, which then has the full height.
                if (sideways) Row(Modifier.fillMaxSize()) {
                    EditorStage(state, loadError, sideways = true, Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.width(332.dp).fillMaxHeight()) {
                        EditorTopBar(state, ::close, ::save)
                        Row(Modifier.weight(1f)) {
                            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SaveError(state)
                                EditorOptions(state, sideways = true)
                            }
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Column(Modifier.width(84.dp).fillMaxHeight().selectableGroup()) {
                                EditorTool.entries.forEach { ToolButton(state, it, Modifier.weight(1f).fillMaxWidth()) }
                            }
                        }
                    }
                } else Column(Modifier.fillMaxSize()) {
                    EditorTopBar(state, ::close, ::save)
                    EditorStage(state, loadError, sideways = false, Modifier.weight(1f).fillMaxWidth())
                    SaveError(state)
                    // The same height for every tool, so the photo does not jump.
                    val textScale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
                    Column(Modifier.fillMaxWidth().height(126.dp * textScale).padding(top = 6.dp), verticalArrangement = Arrangement.Center) { EditorOptions(state, sideways = false) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().height(64.dp * textScale).selectableGroup()) {
                        EditorTool.entries.forEach { ToolButton(state, it, Modifier.weight(1f).fillMaxHeight()) }
                    }
                }
            }
        }
        SaveSheet(choice, onDismiss = { choice = null }, onCopy = { choice = null; saveCopy() },
            onReplace = { choice = null; if (Build.VERSION.SDK_INT >= 30) replace() })
        if (confirmDiscard) DiscardEditsDialog(onKeep = { confirmDiscard = false }, onDiscard = { confirmDiscard = false; onDismiss() })
    }
}

@Composable
internal fun DiscardEditsDialog(onKeep: () -> Unit, onDiscard: () -> Unit) {
    GalleryAlertDialog(onDismissRequest = onKeep, modifier = Modifier.testTag("editor-discard-dialog"),
        title = { Text(stringResource(R.string.editor_discard_title)) },
        text = { Text(stringResource(R.string.editor_discard_message)) },
        confirmButton = { TextButton(onClick = onDiscard, modifier = Modifier.testTag("editor-discard")) { Text(stringResource(R.string.editor_discard)) } },
        dismissButton = { TextButton(onClick = onKeep, modifier = Modifier.testTag("editor-keep")) { Text(stringResource(R.string.editor_keep)) } })
}

/** ✕, undo, redo and saving. While a text is typed, ✕ drops what was typed and the button on the right keeps it. */
@Composable
private fun EditorTopBar(state: EditorState, onClose: () -> Unit, onSave: () -> Unit) {
    val typing = state.typing != null
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { if (typing) state.endTyping(keep = false) else onClose() }, enabled = !state.busy, modifier = Modifier.testTag("editor-close")) {
            Icon(Icons.Outlined.Close, stringResource(if (typing) R.string.editor_cancel_text else R.string.editor_close))
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = state::undo, enabled = state.history.canUndo && !typing && !state.busy, modifier = Modifier.testTag("editor-undo")) {
            Icon(Icons.Outlined.Undo, stringResource(R.string.editor_undo))
        }
        IconButton(onClick = state::redo, enabled = state.history.canRedo && !typing && !state.busy, modifier = Modifier.testTag("editor-redo")) {
            Icon(Icons.Outlined.Redo, stringResource(R.string.editor_redo))
        }
        Spacer(Modifier.width(4.dp))
        if (typing) Button(onClick = { state.endTyping() }, modifier = Modifier.testTag("editor-text-done")) { Text(stringResource(R.string.action_done)) }
        else Button(onClick = onSave, enabled = state.isEdited && state.live == null && !state.busy,
            contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.testTag("editor-save")) {
            if (state.busy) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(if (state.busy) R.string.editor_saving else if (MediaBin.supported) R.string.action_save else R.string.editor_save_copy), maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = 0.sp)
        }
    }
}

/** Asks what to do with the edited photo or the cut [video]. Where it cannot be replaced, the choice stays and says why. */
@Composable
internal fun SaveSheet(choice: SaveChoice?, video: Boolean = false, onDismiss: () -> Unit, onCopy: () -> Unit, onReplace: () -> Unit) {
    GallerySheet(choice, onDismiss, Modifier.testTag("editor-save-sheet")) { shown ->
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(if (video) R.string.cut_title else R.string.editor_save_title), Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.titleLarge)
            SettingsAction(stringResource(R.string.editor_save_as_copy),
                stringResource(if (shown.fullSize) R.string.editor_save_as_copy_hint else R.string.editor_save_as_copy_smaller),
                Icons.Outlined.FileCopy, Modifier.testTag("editor-save-as-copy"), onClick = onCopy)
            SettingsAction(stringResource(R.string.editor_replace), stringResource(shown.hindrance ?: if (video) R.string.cut_replace_hint else R.string.editor_replace_hint),
                Icons.Outlined.SwapHoriz, Modifier.testTag("editor-replace"), enabled = shown.hindrance == null, onClick = onReplace)
        }
    }
}

@Composable
private fun SaveError(state: EditorState) {
    state.error?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun ToolButton(state: EditorState, tool: EditorTool, modifier: Modifier) {
    val selected = state.tool == tool
    val colors = MaterialTheme.colorScheme
    val (icon, label) = tool.face
    // The whole field can be tapped, but only the pill behind the icon lights up.
    val touches = remember { MutableInteractionSource() }
    Column(modifier.selectable(selected, touches, indication = null, enabled = state.bitmap != null && !state.busy, role = Role.Tab) { state.open(tool) }.testTag("editor-tool-${tool.name.lowercase()}"),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp, 28.dp).clip(CircleShape).background(if (selected) colors.primaryContainer else Color.Transparent).indication(touches, ripple()), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
        }
        // Large system text shrinks to the button's width instead of losing its end.
        Text(stringResource(label), Modifier.padding(horizontal = 2.dp), style = MaterialTheme.typography.labelMedium, lineHeight = 1.33.em, letterSpacing = 0.sp, maxLines = 1,
            autoSize = shrinkingText(), color = if (selected) colors.onSurface else colors.onSurfaceVariant)
    }
}

private val EditorTool.face: Pair<ImageVector, Int> get() = when (this) {
    EditorTool.CROP -> Icons.Outlined.Crop to R.string.editor_crop
    EditorTool.ADJUST -> Icons.Outlined.Tune to R.string.editor_adjust
    EditorTool.FILTERS -> Icons.Outlined.PhotoFilter to R.string.editor_filters
    EditorTool.DRAW -> Icons.Outlined.Draw to R.string.editor_draw
    EditorTool.TEXT -> Icons.Outlined.TextFields to R.string.editor_tool_text
    EditorTool.HIDE -> Icons.Outlined.VisibilityOff to R.string.editor_hide
}

private fun Bitmap.thumbnail(): Bitmap {
    val factor = (240f / max(width, height)).coerceAtMost(1f)
    return scale(max(1, (width * factor).roundToInt()), max(1, (height * factor).roundToInt()))
}
