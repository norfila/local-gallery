package com.luma.gallery.ui

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.LayoutInflater
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.luma.gallery.R
import com.luma.gallery.data.MediaBin
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoReplaceService
import com.luma.gallery.data.UserMessageException
import com.luma.gallery.image.EditException
import com.luma.gallery.image.editedCopyName
import com.luma.gallery.image.withEditedFile
import com.luma.gallery.video.CutSide
import com.luma.gallery.video.VideoCut
import com.luma.gallery.video.requireSpace
import com.luma.gallery.video.saveCutCopy
import com.luma.gallery.video.writeCutVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How far saving is, from 0 to 1. While the original is being replaced it can no longer be [cancelable]. */
private data class Saving(val progress: Float = 0f, val cancelable: Boolean = true)

/** Cuts the start and the end off a video. Saving makes a new video or replaces it; [onSaved] tells which. */
@Composable
fun VideoCutter(video: Photo, onDismiss: () -> Unit, onSaved: (Uri, PhotoSaved) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val currentOnSaved by rememberUpdatedState(onSaved)
    val state = rememberCutterState(video)
    var saving by remember(video.uri) { mutableStateOf<Saving?>(null) }
    var job by remember(video.uri) { mutableStateOf<Job?>(null) }
    // Android is asked for a place or a yes: nothing else starts meanwhile.
    var asking by remember(video.uri) { mutableStateOf(false) }
    var pending by remember(video.uri) { mutableStateOf<VideoCut?>(null) }
    val busy = saving != null || asking

    fun work(@StringRes failed: Int, block: suspend () -> Unit) {
        state.error = null
        state.rest()
        saving = Saving()
        job = scope.launch(Dispatchers.Main.immediate) {
            try { block() } catch (failure: Exception) {
                if (failure !is CancellationException) {
                    if (failure !is UserMessageException) Log.w("VideoCutter", "Saving failed", failure)
                    state.error = resources.getString((failure as? EditException)?.messageRes ?: (failure as? UserMessageException)?.messageRes ?: failed)
                }
                saving = null
                state.show(state.position)
                if (failure is CancellationException) throw failure
            }
        }
    }
    val report: (Float) -> Unit = { done -> saving = saving?.copy(progress = done) }
    fun saveCopy(document: Uri?, cut: VideoCut) = work(R.string.cut_error_save) {
        val copy = saveCutCopy(context, video, cut, state.duration, document, report)
        saving = null
        currentOnSaved(copy.uri, if (copy.fullSize) PhotoSaved.COPY else PhotoSaved.SMALLER_COPY)
    }
    val createCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        val cut = pending
        pending = null
        asking = false
        if (uri != null && cut != null) saveCopy(uri, cut)
    }
    fun saveCopy() {
        if (Build.VERSION.SDK_INT >= 29) saveCopy(null, state.cut) else {
            pending = state.cut
            asking = true
            createCopy.launch(editedCopyName(video))
        }
    }

    val replacing = remember(context) { PhotoReplaceService(context) }
    @RequiresApi(Build.VERSION_CODES.R)
    fun replace(cut: VideoCut) = work(R.string.replace_failed) {
        // The original goes to the bin as a second file before it is written over.
        requireSpace(context, video, cut, state.duration, copies = 1, more = video.size)
        val uri = withEditedFile(context, ".mp4") { file ->
            writeCutVideo(context, video, cut, state.duration, file, exact = true, report)
            saving = Saving(1f, cancelable = false)
            replacing.replace(video, file)
        }
        saving = null
        currentOnSaved(uri, PhotoSaved.REPLACED)
    }
    val askAndroid = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { answer ->
        val cut = pending
        pending = null
        asking = false
        if (Build.VERSION.SDK_INT >= 30 && cut != null && answer.resultCode == Activity.RESULT_OK) replace(cut)
    }
    @RequiresApi(Build.VERSION_CODES.R)
    fun replace() {
        val cut = state.cut
        asking = true
        state.error = null
        scope.launch(Dispatchers.Main.immediate) {
            try {
                val question = replacing.permission(video)
                if (question == null) { asking = false; replace(cut) } else {
                    pending = cut
                    askAndroid.launch(IntentSenderRequest.Builder(question).build())
                }
            } catch (failure: Exception) {
                asking = false
                if (failure is CancellationException) throw failure
                state.error = resources.getString((failure as? UserMessageException)?.messageRes ?: R.string.replace_failed)
            }
        }
    }

    // As for photos: without Android's bin there is only the copy, and no question.
    var choice by remember(video.uri) { mutableStateOf<SaveChoice?>(null) }
    fun save() {
        state.pause()
        if (!MediaBin.supported) { saveCopy(); return }
        asking = true
        state.error = null
        scope.launch(Dispatchers.Main.immediate) {
            try { choice = SaveChoice(replacing.hindrance(video), fullSize = true) } finally { asking = false }
        }
    }

    var confirmDiscard by remember(video.uri) { mutableStateOf(false) }
    fun close() {
        if (busy) return
        state.pause()
        if (state.isCut) confirmDiscard = true else onDismiss()
    }

    GalleryDialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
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
            // Saving a long video takes a while, and the phone may stop the work once the screen is off.
            view.keepScreenOn = saving != null || state.playing
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).testTag("video-cutter")) {
                val canSave = state.isCut && state.live == null && !busy
                // Sideways the buttons stand beside the video, which then has nearly the full height.
                if (sideways) Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Box(Modifier.width(116.dp).padding(start = 4.dp, top = 4.dp)) { CloseButton(!busy, ::close) }
                        CutterStage(state, video, busy, Modifier.weight(1f).fillMaxHeight())
                        Column(Modifier.widthIn(min = 116.dp).padding(top = 8.dp, end = 12.dp), horizontalAlignment = Alignment.End) {
                            SaveButton(canSave, ::save)
                            Row(Modifier.padding(top = 4.dp)) { StepsBackAndForward(state, !busy) }
                        }
                    }
                    CutError(state)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CutTime(state, CutSide.START, !busy, Modifier.width(164.dp))
                        CutStrip(state, video.uri, !busy, Modifier.weight(1f))
                        CutTime(state, CutSide.END, !busy, Modifier.width(164.dp))
                    }
                    Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.cut_length), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        Text(formatCutTime(state.shown.length), Modifier.testTag("cut-length"), style = timeStyle(), fontWeight = FontWeight.Medium)
                    }
                } else Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CloseButton(!busy, ::close)
                        Spacer(Modifier.weight(1f))
                        StepsBackAndForward(state, !busy)
                        Spacer(Modifier.width(4.dp))
                        SaveButton(canSave, ::save)
                    }
                    CutterStage(state, video, busy, Modifier.weight(1f).fillMaxWidth())
                    CutError(state)
                    CutStrip(state, video.uri, !busy, Modifier.fillMaxWidth().padding(top = 12.dp))
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                        CutTime(state, CutSide.START, !busy, Modifier.weight(1.25f))
                        TimeText(R.string.cut_length, state.shown.length, "cut-length", Modifier.weight(.6f), strong = true)
                        CutTime(state, CutSide.END, !busy, Modifier.weight(1.25f))
                    }
                }
            }
        }
        SaveSheet(choice, video = true, onDismiss = { choice = null }, onCopy = { choice = null; saveCopy() },
            onReplace = { choice = null; if (Build.VERSION.SDK_INT >= 30) replace() })
        saving?.let { SavingDialog(it, onCancel = { job?.cancel() }) }
        if (confirmDiscard) DiscardEditsDialog(onKeep = { confirmDiscard = false }, onDiscard = { confirmDiscard = false; onDismiss() })
    }
}

@Composable
private fun rememberCutterState(video: Photo): CutterState {
    val context = LocalContext.current
    val state = remember(video.uri) { CutterState(ExoPlayer.Builder(context.applicationContext).build()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(state, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) state.pause() }
        lifecycle.addObserver(observer)
        state.player.addListener(state)
        state.player.setMediaItem(MediaItem.fromUri(video.uri))
        state.player.prepare()
        onDispose {
            lifecycle.removeObserver(observer)
            state.player.removeListener(state)
            state.player.release()
        }
    }
    LaunchedEffect(state, state.playing) { while (state.playing) { state.follow(); delay(16) } }
    return state
}

@Composable
private fun CloseButton(enabled: Boolean, onClose: () -> Unit) {
    IconButton(onClick = onClose, enabled = enabled, modifier = Modifier.testTag("cut-close")) { Icon(Icons.Outlined.Close, stringResource(R.string.editor_close)) }
}

@Composable
private fun StepsBackAndForward(state: CutterState, enabled: Boolean) {
    IconButton(onClick = state::undo, enabled = enabled && state.history.canUndo, modifier = Modifier.testTag("cut-undo")) { Icon(Icons.Outlined.Undo, stringResource(R.string.editor_undo)) }
    IconButton(onClick = state::redo, enabled = enabled && state.history.canRedo, modifier = Modifier.testTag("cut-redo")) { Icon(Icons.Outlined.Redo, stringResource(R.string.editor_redo)) }
}

@Composable
private fun SaveButton(enabled: Boolean, onSave: () -> Unit) {
    Button(onClick = onSave, enabled = enabled, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.testTag("cut-save")) {
        Text(stringResource(if (MediaBin.supported) R.string.action_save else R.string.editor_save_copy), maxLines = 1, letterSpacing = 0.sp)
    }
}

/** The video; a tap plays what will be left of it. */
@OptIn(UnstableApi::class)
@Composable
private fun CutterStage(state: CutterState, video: Photo, busy: Boolean, modifier: Modifier) {
    val label = stringResource(if (state.playing) R.string.video_pause else R.string.video_play)
    val playState = stringResource(if (state.playing) R.string.video_state_playing else R.string.video_state_paused)
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerLow).clipToBounds()
        .clickable(remember { MutableInteractionSource() }, indication = null, enabled = state.ready && !busy, onClickLabel = label, role = Role.Button) { state.toggle() }
        .semantics { stateDescription = playState }.testTag("cut-stage"), contentAlignment = Alignment.Center) {
        // In the video's shape from the start, so that no picture is ever seen stretched.
        val shape = state.shape
        if (shape > 0f) AndroidView(
            factory = { viewContext ->
                (LayoutInflater.from(viewContext).inflate(R.layout.viewer_video, null) as PlayerView).apply {
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    // Taps and the spoken description are the stage's.
                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                }
            },
            update = { it.player = state.player }, onRelease = { it.player = null },
            modifier = Modifier.padding(12.dp).aspectRatio(shape).testTag("cut-video"),
        )
        when {
            state.failed -> Text(stringResource(R.string.cut_error_open), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
            !state.ready -> CircularProgressIndicator()
            !state.playing && state.live == null && !busy -> Box(Modifier.size(68.dp).background(Color.Black.copy(alpha = .45f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.PlayArrow, null, Modifier.size(38.dp), tint = Color.White)
            }
        }
        val text = if (state.live != null) formatCutTime(state.position) else if (state.ready && !state.isCut && !state.playing) stringResource(R.string.cut_hint) else null
        if (text != null) Text(text, Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
            .background(Color(0xB8111713), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp).testTag("cut-hint"),
            color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun CutError(state: CutterState) {
    state.error?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun timeStyle(): TextStyle = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum", letterSpacing = 0.sp)

@Composable
private fun TimeText(@StringRes label: Int, moment: Long, tag: String, modifier: Modifier, strong: Boolean = false) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        // Large system text shrinks to the room there is instead of losing its end.
        Text(formatCutTime(moment), Modifier.testTag(tag), style = timeStyle(), fontWeight = if (strong) FontWeight.Medium else null, maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 15.sp, stepSize = .25.sp))
    }
}

/** One end's moment between the two arrows that move it by a tenth of a second. */
@Composable
private fun CutTime(state: CutterState, side: CutSide, enabled: Boolean, modifier: Modifier) {
    val start = side == CutSide.START
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        StepButton(state, side, -1, if (start) R.string.cut_start_earlier else R.string.cut_end_earlier, enabled)
        TimeText(if (start) R.string.cut_start else R.string.cut_end, state.shown.at(side), "cut-${side.name.lowercase()}-time", Modifier.weight(1f))
        StepButton(state, side, 1, if (start) R.string.cut_start_later else R.string.cut_end_later, enabled)
    }
}

/** Kept pressed it goes on, faster after a while; all of it is one step for undo. */
@Composable
private fun StepButton(state: CutterState, side: CutSide, direction: Int, @StringRes label: Int, enabled: Boolean) {
    val name = stringResource(label)
    val touches = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    val on = enabled && state.ready
    Box(Modifier.size(40.dp, 48.dp).clip(CircleShape).indication(touches, ripple()).alpha(if (on) 1f else .38f)
        .testTag("cut-${side.name.lowercase()}-${if (direction < 0) "earlier" else "later"}")
        .semantics {
            contentDescription = name
            role = Role.Button
            if (on) onClick { state.step(side, direction); state.settle(); true } else disabled()
        }
        .pointerInput(state, on) {
            if (on) detectTapGestures(onPress = { place ->
                val press = PressInteraction.Press(place)
                touches.tryEmit(press)
                val going = scope.launch {
                    state.step(side, direction)
                    delay(420)
                    var count = 0
                    while (true) { state.step(side, if (count++ < 12) direction else direction * 5); delay(90) }
                }
                try { tryAwaitRelease() } finally {
                    going.cancel()
                    state.settle()
                    touches.tryEmit(PressInteraction.Release(press))
                }
            })
        }, contentAlignment = Alignment.Center) {
        Icon(if (direction < 0) Icons.Outlined.ChevronLeft else Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SavingDialog(saving: Saving, onCancel: () -> Unit) {
    // Back and a tap beside it do nothing: minutes of work must not end by a slip.
    GalleryAlertDialog(onDismissRequest = {}, modifier = Modifier.testTag("cut-saving"),
        title = { Text(stringResource(R.string.editor_saving)) },
        text = { LinearProgressIndicator(progress = { saving.progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) },
        confirmButton = { TextButton(onClick = onCancel, enabled = saving.cancelable, modifier = Modifier.testTag("cut-cancel")) { Text(stringResource(R.string.action_cancel)) } })
}
