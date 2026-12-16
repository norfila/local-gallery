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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** What a note says: an optional [title] above the [message], an [icon] and an optional action. */
internal class GalleryNoteVisuals(
    override val message: String,
    val title: String? = null,
    val icon: ImageVector = Icons.Outlined.Info,
    override val actionLabel: String? = null,
    override val duration: SnackbarDuration = if (actionLabel == null) SnackbarDuration.Short else SnackbarDuration.Long,
) : SnackbarVisuals {
    override val withDismissAction: Boolean get() = false
}

/** The icons notes use: something done, something that went wrong, and information. */
internal object NoteIcons {
    val Done = Icons.Outlined.CheckCircle
    val Problem = Icons.Outlined.ErrorOutline
    val Info = Icons.Outlined.Info
}

/** Shows a note in the app's own design; see [GalleryNote]. */
internal suspend fun SnackbarHostState.showNote(message: String, title: String? = null, icon: ImageVector = NoteIcons.Info,
    action: String? = null): SnackbarResult = showSnackbar(GalleryNoteVisuals(message, title, icon, action))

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
