package com.luma.gallery.ui

import android.content.Context
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.luma.gallery.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * What a note says: an optional [title] above the [message], an [icon] and an optional action. With [millis] it stays
 * that long, for which its [duration] has to be indefinite; see [showNote].
 */
internal class GalleryNoteVisuals(
    message: String,
    val title: String? = null,
    val icon: ImageVector = Icons.Outlined.Info,
    actionLabel: String? = null,
    override val duration: SnackbarDuration = if (actionLabel == null) SnackbarDuration.Short else SnackbarDuration.Long,
    val millis: Long? = null,
) : SnackbarVisuals {
    /** The text and the action; a note on screen can be given new ones (see [CountingNote]). */
    var text by mutableStateOf(message)
    var action by mutableStateOf(actionLabel)
    override val message: String get() = text
    override val actionLabel: String? get() = action
    override val withDismissAction: Boolean get() = false
}

/** The icons notes use: something done, something that went wrong, and information. */
internal object NoteIcons {
    val Done = Icons.Outlined.CheckCircle
    val Problem = Icons.Outlined.ErrorOutline
    val Info = Icons.Outlined.Info
}

/** Shows a note in the app's own design (see [GalleryNote]), for [millis] or else as long as Material's notes. */
internal suspend fun SnackbarHostState.showNote(message: String, title: String? = null, icon: ImageVector = NoteIcons.Info,
    action: String? = null, millis: Long? = null): SnackbarResult = showSnackbar(
    if (millis == null) GalleryNoteVisuals(message, title, icon, action)
    else GalleryNoteVisuals(message, title, icon, action, SnackbarDuration.Indefinite, millis))

/** How long the notes after deleting ([CountingNote]), moving ([ActionNote]) and moving back stay. */
internal const val QUICK_NOTE_MILLIS = 2500L

/** How long a note stays that has more to read or whose action cannot be made up for later, such as undoing a move that deletes. */
internal const val LONGER_NOTE_MILLIS = 3000L

/** [millis] for a note, or longer if Android's accessibility settings ask for that. */
internal fun AccessibilityManager?.noteMillis(millis: Long, action: Boolean): Long =
    this?.calculateRecommendedTimeoutMillis(millis, containsIcons = true, containsText = true, containsControls = action) ?: millis

/**
 * A note for something often done several times in a row, such as deleting photos one after another. While it is on
 * screen (or waiting for its turn), the next time adds its count to it instead of queueing a note of its own, and its
 * time starts again; it stays a little shorter than other notes. Its action, if any, gets every item the note has counted
 * that it applies to, such as Undo for the photos that went to the bin.
 */
internal class CountingNote<T>(private val scope: CoroutineScope, private val host: SnackbarHostState, private val icon: ImageVector,
                               private val onAction: (List<T>) -> Unit, private val timeout: (action: Boolean) -> Long) {
    private var visuals: GalleryNoteVisuals? = null
    private var showing: Job? = null
    private var timer: Job? = null
    private var total = 0
    private var actionItems = emptyList<T>()

    /** Puts the note away at once, also while it waits for its turn. */
    fun dismiss() {
        timer?.cancel()
        showing?.cancel()
    }

    /**
     * Adds [count] to the note on screen, or shows a new one; [text] says the total. The note offers [action] once
     * any of the items it counted are [actionItems].
     */
    fun add(count: Int, action: String? = null, items: List<T> = emptyList(), text: (Int) -> String) {
        val shown = visuals
        val note = if (shown != null && showing?.isActive == true) {
            total += count
            actionItems = actionItems + items
            shown.also { it.text = text(total) }
        } else {
            total = count
            actionItems = items
            GalleryNoteVisuals(text(total), icon = icon, duration = SnackbarDuration.Indefinite).also { fresh ->
                visuals = fresh
                showing = scope.launch {
                    if (host.showSnackbar(fresh) == SnackbarResult.ActionPerformed) {
                        timer?.cancel()
                        onAction(actionItems)
                    }
                }
            }
        }
        note.action = action?.takeIf { actionItems.isNotEmpty() }
        timer?.cancel()
        timer = scope.launch {
            // Counted from when it shows, as it may wait behind another note.
            snapshotFlow { host.currentSnackbarData?.visuals === note }.first { it }
            delay(timeout(note.action != null))
            host.currentSnackbarData?.takeIf { it.visuals === note }?.dismiss()
        }
    }
}

@Composable
internal fun <T> rememberCountingNote(host: SnackbarHostState, icon: ImageVector, onAction: (List<T>) -> Unit = {}): CountingNote<T> {
    val scope = rememberCoroutineScope()
    val accessibility by rememberUpdatedState(LocalAccessibilityManager.current)
    val currentOnAction by rememberUpdatedState(onAction)
    return remember(host, icon) {
        CountingNote<T>(scope, host, icon, { items -> currentOnAction(items) }) { action ->
            accessibility.noteMillis(QUICK_NOTE_MILLIS, action)
        }
    }
}

/**
 * Notes from places that have no note area of their own (opening another app, setting the wallpaper, a photo another
 * app sent): the library shows them, above an open photo too. One that comes before the library is there waits for it.
 */
internal object GalleryNotes {
    private val waiting = Channel<GalleryNoteVisuals>(capacity = 8)
    val notes: Flow<GalleryNoteVisuals> = waiting.receiveAsFlow()
    fun show(context: Context, message: Int, icon: ImageVector = NoteIcons.Info) {
        waiting.trySend(GalleryNoteVisuals(context.getString(message), icon = icon))
    }
}

/**
 * The place for notes, drawn as [GalleryNote]; plain messages get the information icon. [window] shows each note in a
 * small window of its own [bottom] above the screen's lower edge, so it also shows above an open photo.
 */
@Composable
internal fun GallerySnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier, window: Boolean = false, bottom: Dp = 16.dp) {
    SnackbarHost(state, if (window) Modifier else modifier.fillMaxWidth()) { data ->
        val visuals = data.visuals as? GalleryNoteVisuals
        visuals?.millis?.let { millis ->
            val accessibility = LocalAccessibilityManager.current
            LaunchedEffect(data) { delay(accessibility.noteMillis(millis, action = visuals.actionLabel != null)); data.dismiss() }
        }
        val note = @Composable {
            GalleryNote(data.visuals.message, title = visuals?.title, icon = visuals?.icon ?: NoteIcons.Info,
                action = data.visuals.actionLabel, onAction = data::performAction, onDismiss = data::dismiss)
        }
        if (window) NoteWindow(bottom, data::dismiss, note)
        else Box(Modifier.fillMaxWidth().padding(bottom = bottom), contentAlignment = Alignment.Center) { note() }
    }
}

/**
 * A note in a small window of its own at the bottom, centred, [bottom] above Android's navigation strip. The window is only as
 * large as the note, so touches beside it and the Back button go to whatever is underneath.
 */
@Composable
internal fun NoteWindow(bottom: Dp, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    // Measured from the screen's lower edge, so Android's navigation strip is added.
    val navigation = WindowInsets.navigationBars.getBottom(LocalDensity.current)
    val offset = with(LocalDensity.current) { bottom.roundToPx() } + navigation
    GalleryDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.apply {
                setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                setLayout(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
                attributes = attributes.apply { y = offset }
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            }
        }
        content()
    }
}

/**
 * A short note near the bottom of the screen, in the app's colours, light or dark: an icon in a soft circle, the text
 * and an action, beside a one-line note or below a note with a title. It is only as wide as its text needs, at most 400 dp and never closer than 24 dp to the
 * screen's sides, so on a tablet it stays a note in the middle rather than a bar. A swipe to either side puts it away;
 * it also goes by itself after a few seconds.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GalleryNote(
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector = NoteIcons.Info,
    action: String? = null,
    onAction: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val dismiss by rememberUpdatedState(onDismiss)
    val swipe = rememberSwipeToDismissBoxState()
    LaunchedEffect(swipe.currentValue) { if (swipe.currentValue != SwipeToDismissBoxValue.Settled) dismiss() }
    val dismissLabel = stringResource(R.string.note_dismiss)
    val widest = min(400.dp, LocalConfiguration.current.screenWidthDp.dp - 48.dp)
    SwipeToDismissBox(swipe, backgroundContent = {}, modifier = modifier.padding(vertical = 6.dp).widthIn(max = widest)
        .testTag("gallery-note")
        .semantics { customActions = listOf(CustomAccessibilityAction(dismissLabel) { dismiss(); true }) }) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 6.dp, tonalElevation = 2.dp) {
            // With a title the action sits below the text; a one-line note keeps it beside the text, so it stays low.
            val actionBelow = action != null && title != null
            Column(Modifier.width(IntrinsicSize.Max).padding(start = 12.dp, end = if (action != null && !actionBelow) 6.dp else 16.dp,
                top = if (action != null && !actionBelow) 6.dp else 12.dp, bottom = if (actionBelow) 4.dp else if (action != null) 6.dp else 12.dp)) {
                Row(verticalAlignment = if (title != null) Alignment.Top else Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(message, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis,
                            color = if (title != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    }
                    if (action != null && !actionBelow) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = onAction, modifier = Modifier.testTag("gallery-note-action")) { Text(action) }
                    }
                }
                if (actionBelow) TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End).offset(x = 8.dp).testTag("gallery-note-action")) {
                    Text(action!!)
                }
            }
        }
    }
}
