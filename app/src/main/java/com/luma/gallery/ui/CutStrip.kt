package com.luma.gallery.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.luma.gallery.R
import com.luma.gallery.video.CutSide
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Room beside the small pictures: for the ends, which lie outside what stays, and for a finger clear of the screen's edge. */
private val SIDE = 44.dp
private val GRIP = 18.dp
private val RIM = 4.dp
internal val CutStripHeight = 72.dp
/** So long an end is held still until the strip shows only what is around it. */
private const val HOLD_MILLIS = 450L

/** The whole video in small pictures, with an end to drag on each side and the moment shown between them. */
@Composable
internal fun CutStrip(state: CutterState, uri: String, enabled: Boolean, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val animations by rememberUpdatedState(LocalAnimations.current)
    val colors = MaterialTheme.colorScheme
    var size by remember { mutableStateOf(IntSize.Zero) }
    val inset = with(density) { SIDE.toPx() }
    val width = (size.width - 2 * inset).coerceAtLeast(1f)
    val tiles = with(density) { max(4, (width / (56.dp.toPx() * (state.shape.takeIf { it > 0 } ?: 1f).coerceIn(.6f, 1.1f))).roundToInt()) }
    val pictures = rememberStripPictures(state, uri, if (size.width == 0) 0 else tiles, with(density) { 100.dp.roundToPx() })

    // The finger, from the left edge of the small pictures, and how far beside the end it was put down.
    var finger by remember { mutableFloatStateOf(0f) }
    var beside by remember { mutableFloatStateOf(0f) }
    var glide by remember { mutableStateOf<Job?>(null) }
    val currentWidth by rememberUpdatedState(width)
    val currentEnabled by rememberUpdatedState(enabled)
    fun timeAt(x: Float): Long = (state.strip.start + x / currentWidth * state.strip.length).roundToLong()
    fun follow() {
        val end = state.held
        if (end == null) state.show(timeAt(finger)) else state.move(end, timeAt(finger - beside))
    }
    fun glideTo(target: ClosedFloatingPointRange<Float>, then: suspend () -> Unit = {}) {
        glide?.cancel()
        glide = scope.launch {
            val from = state.strip
            if (animations) animate(0f, 1f, animationSpec = tween(220, easing = FastOutSlowInEasing)) { done, _ ->
                state.strip = (from.start + (target.start - from.start) * done)..(from.endInclusive + (target.endInclusive - from.endInclusive) * done)
            }
            state.strip = target
            then()
        }
    }
    /** Zoomed in, a finger at the edge of the strip pushes it on. */
    suspend fun push() {
        val edge = with(density) { 16.dp.toPx() }
        fun over() = if (finger < edge) finger - edge else if (finger > currentWidth - edge) finger - currentWidth + edge else 0f
        var before = 0L
        while (true) {
            if (over() == 0f) { snapshotFlow { over() }.first { it != 0f }; before = 0L }
            val now = withFrameNanos { it }
            val passed = if (before == 0L) 0f else ((now - before) / 1e9f).coerceAtMost(.1f)
            before = now
            val over = over()
            val by = (over / (2.5f * edge)).coerceIn(-1f, 1f) * state.strip.length * .7f * passed
            val at = state.held?.let(state.shown::at) ?: return
            if (at + by <= 0 || at + by >= state.duration) continue
            state.strip = (state.strip.start + by)..(state.strip.endInclusive + by)
            follow()
        }
    }
    fun zoom() {
        val end = state.held ?: return
        val span = min(state.duration / 4f, 10_000f).coerceAtLeast(4_000f)
        if (!state.whole || span >= state.duration * .8f) return
        val at = state.shown.at(end)
        val part = (finger - beside) / currentWidth
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        // The end stays under the finger.
        glideTo((at - part * span)..(at + (1 - part) * span)) { push() }
    }

    Box(modifier.height(CutStripHeight).onSizeChanged { size = it }.systemGestureExclusion().testTag("cut-strip").pointerInput(state) {
        val still = 4.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown()
            if (!currentEnabled || !state.ready) return@awaitEachGesture
            down.consume()
            finger = down.position.x - inset
            val start = state.xOf(state.cut.start, currentWidth)
            val end = state.xOf(state.cut.end, currentWidth)
            // A finger reaches a little into what stays; the rest of it is for looking around.
            val into = min(12.dp.toPx(), (end - start) / 3)
            val out = 40.dp.toPx()
            val held = if (finger < start + into && finger > start - out) CutSide.START else if (finger > end - into && finger < end + out) CutSide.END else null
            beside = if (held == null) 0f else finger - state.xOf(state.cut.at(held), currentWidth)
            state.held = held
            follow()
            var rested = finger
            var waited = held == null
            try {
                while (true) {
                    val event = if (waited) awaitPointerEvent() else withTimeoutOrNull(HOLD_MILLIS) { awaitPointerEvent() }
                    if (event == null) { zoom(); waited = true; continue }
                    val change = event.changes.find { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                    finger = change.position.x - inset
                    if (abs(finger - rested) > still) { rested = finger; waited = held == null || !state.whole }
                    follow()
                }
            } finally {
                state.held = null
                state.settle()
                if (!state.whole) glideTo(state.wholeStrip)
            }
        }
    }) {
        Canvas(Modifier.fillMaxSize()) {
            if (size.width == 0) return@Canvas
            drawStrip(state, pictures, tiles, inset, colors.background, colors.primary, colors.onPrimary, if (state.whole) null else colors.outline)
        }
        if (state.ready) for (end in CutSide.entries) {
            val moment = state.shown.at(end)
            val label = stringResource(if (end == CutSide.START) R.string.cut_start else R.string.cut_end)
            Box(Modifier.align(Alignment.CenterStart).offset {
                val x = inset + state.xOf(state.shown.at(end), currentWidth)
                IntOffset((if (end == CutSide.START) x - 48.dp.toPx() else x).roundToInt(), 0)
            }.size(48.dp, 64.dp).testTag("cut-${end.name.lowercase()}")
                .progressSemantics(moment.toFloat(), 0f..state.duration.toFloat())
                .semantics {
                    contentDescription = label
                    stateDescription = formatCutTime(moment)
                    if (enabled) setProgress { state.move(end, it.roundToLong()); state.settle(); true } else disabled()
                })
        }
    }
}

private val ClosedFloatingPointRange<Float>.length: Float get() = endInclusive - start
private fun CutterState.xOf(moment: Long, width: Float): Float = (moment - strip.start) / strip.length * width

private fun DrawScope.drawStrip(state: CutterState, pictures: StripPictures, tiles: Int, side: Float, ground: Color, frame: Color, mark: Color, zoomed: Color?) {
    val rim = RIM.toPx()
    val top = (size.height - 56.dp.toPx()) / 2
    val bottom = size.height - top
    val width = size.width - 2 * side
    val area = RoundRect(side, top, side + width, bottom, CornerRadius(4.dp.toPx()))
    val outline = Path().apply { addRoundRect(area) }
    fun x(moment: Long) = side + state.xOf(moment, width)
    val start = x(state.shown.start)
    val end = x(state.shown.end)
    clipPath(outline) {
        drawRect(frame.copy(alpha = .12f), Offset(side, top), Size(width, bottom - top))
        if (state.ready) {
            val tile = state.strip.length / tiles
            for (index in floor(state.strip.start / tile).toInt()..floor(state.strip.endInclusive / tile).toInt()) {
                val from = index * tile
                if (from < -1f || from >= state.duration - 1f) continue
                val picture = pictures.at(from + tile / 2) ?: continue
                drawFilling(picture, side + (from - state.strip.start) / state.strip.length * width, top, width / tiles + 1f, bottom - top)
            }
            if (start > side) drawRect(ground.copy(alpha = .68f), Offset(side, top), Size(min(start - side, width), bottom - top))
            if (end < side + width) max(side, end).let { drawRect(ground.copy(alpha = .68f), Offset(it, top), Size(side + width - it, bottom - top)) }
        }
    }
    if (zoomed != null) drawPath(outline, zoomed, style = Stroke(2.dp.toPx()))
    if (!state.ready) return
    val left = start.coerceIn(side, side + width)
    val right = end.coerceIn(side, side + width)
    drawRect(frame, Offset(left, top - rim), Size(right - left, rim))
    drawRect(frame, Offset(left, bottom), Size(right - left, rim))
    val grip = GRIP.toPx()
    for ((at, first) in listOf(start to true, end to false)) {
        // Zoomed in, the other end is out of sight.
        if (at < side - 1 || at > side + width + 1) continue
        val box = Rect(if (first) at - grip else at, top - rim, if (first) at else at + grip, bottom + rim)
        val round = CornerRadius(10.dp.toPx())
        drawPath(Path().apply {
            addRoundRect(RoundRect(box, topLeft = if (first) round else CornerRadius.Zero, bottomLeft = if (first) round else CornerRadius.Zero,
                topRight = if (first) CornerRadius.Zero else round, bottomRight = if (first) CornerRadius.Zero else round))
        }, frame)
        val line = Size(3.dp.toPx(), 20.dp.toPx())
        drawRoundRect(mark, Offset(box.center.x - line.width / 2, box.center.y - line.height / 2), line, CornerRadius(line.width / 2))
    }
    val now = x(state.position)
    if (state.held == null && now >= side - 1 && now <= side + width + 1) {
        val line = Size(4.dp.toPx(), bottom - top + 14.dp.toPx())
        val at = Offset(now - line.width / 2, top - 7.dp.toPx())
        drawRoundRect(Color.Black.copy(alpha = .35f), at - Offset(1.dp.toPx(), 1.dp.toPx()), Size(line.width + 2.dp.toPx(), line.height + 2.dp.toPx()), CornerRadius(line.width))
        drawRoundRect(Color.White, at, line, CornerRadius(line.width / 2))
    }
}

/** The middle of [picture], large enough to fill the box. */
private fun DrawScope.drawFilling(picture: ImageBitmap, left: Float, top: Float, width: Float, height: Float) {
    val scale = max(width / picture.width, height / picture.height)
    val part = IntSize((width / scale).roundToInt().coerceIn(1, picture.width), (height / scale).roundToInt().coerceIn(1, picture.height))
    drawImage(picture, IntOffset((picture.width - part.width) / 2, (picture.height - part.height) / 2), part,
        IntOffset(left.roundToInt(), top.roundToInt()), IntSize(width.roundToInt() + 1, height.roundToInt()), filterQuality = FilterQuality.Medium)
}

/** Small pictures of a video by their moment. */
private class StripPictures {
    val found = mutableStateMapOf<Long, ImageBitmap>()
    /** The nearest one there is, so that the strip never has holes while others are still being read. */
    fun at(moment: Float): ImageBitmap? = found.minByOrNull { abs(it.key - moment) }?.value
}

/** Reads the small pictures the strip shows, first of the whole video, and closer ones while an end is held. */
@Composable
private fun rememberStripPictures(state: CutterState, uri: String, tiles: Int, side: Int): StripPictures {
    val context = LocalContext.current
    val pictures = remember(uri) { StripPictures() }
    LaunchedEffect(uri, tiles, state.duration) {
        if (tiles == 0 || state.duration == 0L) return@LaunchedEffect
        val worker = Dispatchers.IO.limitedParallelism(1)
        val retriever = openRetriever(context, uri, worker) ?: return@LaunchedEffect
        try {
            snapshotFlow {
                val tile = state.strip.length / tiles
                Triple(tile, floor(state.strip.start / tile).toInt(), floor(state.strip.endInclusive / tile).toInt())
            }.distinctUntilChanged().collectLatest { (tile, first, last) ->
                val whole = state.whole
                // Not for every step of the zooming and pushing on.
                if (!whole) delay(80)
                for (index in first..last) {
                    val moment = ((index + .5f) * tile).roundToLong()
                    if (moment < 0 || moment >= state.duration || moment in pictures.found) continue
                    val picture = withContext(worker) { retriever.small(moment, side, exact = tile < 3_000) } ?: continue
                    pictures.found[moment] = picture
                }
                // The closer ones are for one use; a long video would collect them without end.
                if (whole) pictures.found.keys.retainAll((first..last).mapTo(HashSet()) { ((it + .5f) * tile).roundToLong() })
            }
        } finally { withContext(NonCancellable + worker) { retriever.release() } }
    }
    return pictures
}

private suspend fun openRetriever(context: Context, uri: String, worker: CoroutineDispatcher): MediaMetadataRetriever? = withContext(worker) {
    val retriever = MediaMetadataRetriever()
    try { retriever.apply { setDataSource(context, Uri.parse(uri)) } } catch (_: Exception) { retriever.release(); null }
}

/** The complete pictures a video has every second or so are quick to read; only an [exact] one needs those before it. */
private fun MediaMetadataRetriever.small(moment: Long, side: Int, exact: Boolean): ImageBitmap? = runCatching {
    val option = if (exact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
    if (Build.VERSION.SDK_INT >= 27) getScaledFrameAtTime(moment * 1000, option, side, side)
    else getFrameAtTime(moment * 1000, option)?.let { full ->
        val factor = side.toFloat() / max(full.width, full.height)
        Bitmap.createScaledBitmap(full, max(1, (full.width * factor).roundToInt()), max(1, (full.height * factor).roundToInt()), true)
    }
}.getOrNull()?.asImageBitmap()
