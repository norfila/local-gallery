@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.luma.gallery.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How long the pictures take to come to rest once the fingers let go. */
private const val SettleMillis = 260

/** How long the bar with the numbers stays after that. */
private const val NumbersStayMillis = 700L

/** Where the entry [key], the one at [index], is in its list, in pixels from the list's own corner. */
internal class ListPlace(val key: Any, val index: Int, val bounds: Rect)

/** What [ListResizing] has to know about a kind of list, a grid or a masonry. */
internal abstract class ListKind<S : ScrollableState>(val saver: Saver<S, *>) {
    /** A list that opens with the entry at [index] [offset] pixels above its upper edge, or below it if negative. */
    abstract fun open(index: Int, offset: Int): S

    /** The space above the first entry, in pixels. */
    abstract fun above(state: S): Int

    /** The entries on the screen, in a list whose entries begin [side] pixels from its edge. */
    abstract fun places(state: S, side: Float): List<ListPlace>
}

internal object GridLists : ListKind<LazyGridState>(LazyGridState.Saver) {
    override fun open(index: Int, offset: Int) = LazyGridState(index, offset)
    override fun above(state: LazyGridState) = state.layoutInfo.beforeContentPadding
    override fun places(state: LazyGridState, side: Float) = state.layoutInfo.let { info ->
        info.visibleItemsInfo.map { ListPlace(it.key, it.index, Rect(Offset(it.offset.x + side, it.offset.y + info.beforeContentPadding.toFloat()),
            Size(it.size.width.toFloat(), it.size.height.toFloat()))) }
    }
}

internal object MasonryLists : ListKind<LazyStaggeredGridState>(LazyStaggeredGridState.Saver) {
    override fun open(index: Int, offset: Int) = LazyStaggeredGridState(index, offset)
    override fun above(state: LazyStaggeredGridState) = state.layoutInfo.beforeContentPadding
    override fun places(state: LazyStaggeredGridState, side: Float) = state.layoutInfo.let { info ->
        info.visibleItemsInfo.map { ListPlace(it.key, it.index, Rect(Offset(it.offset.x + side, it.offset.y + info.beforeContentPadding.toFloat()),
            Size(it.size.width.toFloat(), it.size.height.toFloat()))) }
    }
}

/** One arrangement of a page: its list, and how many are in a row in it. */
internal class ArrangedList<S>(val state: S, val columns: Int)

/**
 * The picture between two fingers: the entry [key] at [index]. The fingers are at [x], and [y] is where the point of
 * the picture they are on, [part] of its height down, was when they began. [ratio] is its height for a width of 1.
 */
internal class HeldPicture(val key: Any, val index: Int, val x: Float, val y: Float, val part: Float, val ratio: Float, val width: Float, val columns: Int)

/**
 * Two fingers resize the pictures of a page, and the page goes over from one number in a row to the next.
 *
 * At rest there is one list, [rest]. While fingers resize, there are two: the one with the next smaller and the one
 * with the next larger number in a row. Neither is laid out again for a movement; they are only drawn larger or
 * smaller, so that the pictures have the same size in both, and shifted by less than a picture, so that the pictures
 * of both lie exactly over each other. The one with more in a row is underneath and the other fades out above it:
 * each place changes its picture, and nothing else moves. Only the picture between the fingers is drawn on its own
 * and goes from its place in the one to its place in the other (see [ResizedLists]).
 *
 * Let go, the list of the number taken is the one that stays. It is not built anew, so nothing flashes.
 */
@Stable
internal class ListResizing<S : ScrollableState>(private val kind: ListKind<S>, state: S) {
    /** The list there is while no finger resizes. Its number in a row is whatever the page asks for. */
    var rest by mutableStateOf(ArrangedList(state, 0))
        private set

    /** The picture between the fingers, from the first movement until the page has come to rest. */
    var held by mutableStateOf<HeldPicture?>(null)
        private set

    /** The number in a row the page will have when the fingers let go now. */
    var taken by mutableIntStateOf(0)
        private set

    /** How far the held picture is raised above the others, 0 to 1. */
    val lift = Animatable(0f)
    var sizes by mutableStateOf(RowSizes(1f, 0f) { 0f })
        private set
    private var width by mutableFloatStateOf(0f)
    private val lists = mutableMapOf<Int, ArrangedList<S>>()
    private var settling: Job? = null

    /** Where the page is between two numbers in a row: 3.4 is 40 % of the way from 3 to 4. */
    val position: Float get() = if (held == null) taken.toFloat() else sizes.position(width)

    /** The lists to show, the one underneath first. */
    val shown: List<ArrangedList<S>> by derivedStateOf {
        if (held == null) listOf(rest) else numbers(sizes.position(width)).mapNotNull(lists::get)
    }

    private fun numbers(position: Float): List<Int> {
        val fewer = floor(position).toInt()
        return if (position > fewer) listOf(fewer + 1, fewer) else listOf(fewer)
    }

    /** Fingers around [center] begin to resize a page with [columns] in a row. False if there is no picture to hold; [mayHold] says which entries are one. */
    fun begin(center: Offset, columns: Int, sizes: RowSizes, squarePictures: Boolean, mayHold: (Any) -> Boolean): Boolean {
        finish()
        val place = kind.places(rest.state, sizes.side).filter { mayHold(it.key) }.minByOrNull { it.bounds.distanceTo(center) } ?: return false
        val height = if (squarePictures) place.bounds.width else place.bounds.height
        if (place.bounds.width <= 0f || height <= 0f) return false
        val part = ((center.y - place.bounds.top) / height).coerceIn(0f, 1f)
        this.sizes = sizes
        lists.clear()
        lists[columns] = ArrangedList(rest.state, columns)
        width = sizes.width(columns)
        taken = columns
        held = HeldPicture(place.key, place.index, center.x, place.bounds.top + part * height, part, height / place.bounds.width, width, columns)
        return true
    }

    /** The fingers are [zoom] times as far apart as when they began. True when that takes another number in a row. */
    fun resize(zoom: Float): Boolean {
        val held = held ?: return false
        show(sizes.give(held.width * zoom))
        val next = sizes.taken(sizes.position(width), held.columns, taken)
        return (next != taken).also { taken = next }
    }

    private fun show(newWidth: Float) {
        val held = held ?: return
        // Made here and not while composing: a list is to be there before the page asks for it.
        numbers(sizes.position(newWidth)).forEach { count ->
            lists.getOrPut(count) {
                val before = kind.above(rest.state)
                ArrangedList(kind.open(held.index, (held.part * held.ratio * sizes.width(count) - (held.y - before)).roundToInt()), count)
            }
        }
        width = newWidth
    }

    /** The fingers raise the held picture. */
    fun raise(scope: CoroutineScope) { scope.launch { lift.animateTo(1f, tween(140)) } }

    /** The fingers let go: the pictures go on to the size of the number taken. */
    fun settle(scope: CoroutineScope) {
        if (held == null) return
        settling = scope.launch {
            launch { lift.animateTo(0f, tween(SettleMillis * 3 / 4)) }
            val from = ln(width)
            val to = ln(sizes.width(taken))
            Animatable(0f).animateTo(1f, tween(SettleMillis, easing = FastOutSlowInEasing)) { show(exp(lerp(from, to, value))) }
            settling = null
            finish()
        }
    }

    /** The page is at rest at once, with the number taken. */
    fun finish() {
        settling?.cancel()
        settling = null
        if (held == null) return
        show(sizes.width(taken))
        lists[taken]?.let { rest = it }
        lists.clear()
        held = null
    }

    /**
     * Scrolls a list that was just opened until the held picture is at the height of the fingers. A grid opens there;
     * a masonry only finds out where its pictures go while it lays them out. The list is hardly to be seen yet then:
     * it is under the other one, or has not faded in.
     */
    suspend fun align(list: ArrangedList<S>) {
        val held = held ?: return
        snapshotFlow { placeIn(list.columns) }.filterNotNull().first()
        repeat(3) {
            val place = placeIn(list.columns) ?: return
            val apart = place.bounds.top + held.part * held.ratio * place.bounds.width - held.y
            if (abs(apart) < 1f || abs(list.state.dispatchRawDelta(apart)) < 1f) return
            withFrameNanos { }
        }
    }

    /** Everything the drawing of one moment needs, worked out while drawing: nothing is composed again for a movement. */
    private inner class Moment(val held: HeldPicture) {
        val position = sizes.position(width)
        val fewer = floor(position).toInt()
        val way = position - fewer
        val more = if (way > 0f) fewer + 1 else fewer
        val placeFewer = placeIn(fewer)
        val placeMore = placeIn(more)
        // Near the first and the last picture a page cannot be scrolled far enough; the two then meet on the way.
        val y = lerp(pointIn(placeFewer), pointIn(placeMore), way)
        private val apart: Float

        init {
            // Lined up at the middle of the page: the gaps are not equally wide in both, and what that adds up to is
            // least at both sides then.
            val middle = sizes.side + ((fewer - 1) / 2) * (sizes.width(fewer) + sizes.gap(fewer))
            val offset = scale(fewer) * (middle - held.x) - scale(more) * (sizes.side - held.x)
            val pitch = width + scale(more) * sizes.gap(more)
            apart = offset - pitch * (offset / pitch).roundToInt()
        }

        fun scale(count: Int) = width / sizes.width(count)
        fun shift(count: Int) = if (count == fewer) -apart * way else apart * (1f - way)
        fun left(count: Int, x: Float) = held.x + scale(count) * (x - held.x) + shift(count)

        /**
         * The upper list fades out in the middle of the way. The lower one is covered by it until then but for the
         * sides, where it reaches into the margins at once: it comes softly there, or they would flash at every number.
         */
        fun alpha(count: Int) = when {
            way == 0f -> 1f
            count == fewer -> 1f - ease((way - .2f) / .45f)
            else -> ease(way / .2f)
        }
        fun pointIn(place: ListPlace?) = place?.let { it.bounds.top + held.part * held.ratio * it.bounds.width } ?: held.y

        val heldLeft: Float get() {
            val a = placeFewer ?: placeMore
            val b = placeMore ?: placeFewer
            if (a == null || b == null) return held.x - width / 2
            return lerp(left(if (placeFewer != null) fewer else more, a.bounds.left), left(if (placeMore != null) more else fewer, b.bounds.left), ease(way))
        }
        val heldTop: Float get() = y - held.part * held.ratio * width
    }

    private fun placeIn(count: Int): ListPlace? {
        val key = held?.key ?: return null
        return lists[count]?.let { list -> kind.places(list.state, sizes.side).firstOrNull { it.key == key } }
    }

    /** Draws the list with [count] in a row as it is at this moment. */
    fun GraphicsLayerScope.placeList(count: Int) {
        val now = Moment(held ?: return)
        val scale = now.scale(count)
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = scale
        scaleY = scale
        translationX = now.left(count, 0f)
        translationY = now.y - scale * now.pointIn(if (count == now.fewer) now.placeFewer else now.placeMore)
        alpha = now.alpha(count)
        // For [fadeEnds], which takes away from what is drawn here and not from what is underneath.
        if (scale < 1f) compositingStrategy = CompositingStrategy.Offscreen
    }

    /**
     * A list has only the pictures that fill the page at rest. Drawn smaller, it ends before the upper and the lower
     * edge, in the middle of a picture; it runs out softly there, the further it ends from the edge.
     */
    fun DrawScope.fadeEnds(count: Int) {
        val short = 1f - width / sizes.width(count)
        val length = minOf(size.height * short, 120.dp.toPx())
        if (held == null || length < 1f) return
        val end = Size(size.width, length)
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, length), Offset.Zero, end, blendMode = BlendMode.DstIn)
        drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - length, size.height), Offset(0f, size.height - length), end,
            blendMode = BlendMode.DstIn)
    }

    /** Draws the held picture, laid out as with [count] in a row, as it is at this moment. */
    fun GraphicsLayerScope.placeHeld(count: Int, fades: Boolean = true) {
        val now = Moment(held ?: return)
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = now.scale(count)
        scaleY = now.scale(count)
        translationX = now.heldLeft
        translationY = now.heldTop
        if (fades) alpha = now.alpha(count)
    }

    /** The place the held picture has left in the list with [count] in a row, with the gap around it. */
    fun leftPlace(count: Int): Rect? = placeIn(count)?.bounds?.inflate(sizes.gap(count) / 2)
}

private fun ease(part: Float): Float = part.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

private fun Rect.distanceTo(point: Offset): Float =
    Offset(maxOf(left - point.x, 0f, point.x - right), maxOf(top - point.y, 0f, point.y - bottom)).getDistanceSquared()

/** Kept as a list's own state is: the page is where it was after the screen was turned. */
@Composable
internal fun <S : ScrollableState> rememberListResizing(kind: ListKind<S>): ListResizing<S> {
    @Suppress("UNCHECKED_CAST") val inner = kind.saver as Saver<S, Any>
    return rememberSaveable(kind, saver = Saver({ with(inner) { save(it.rest.state) } }, { saved -> inner.restore(saved)?.let { ListResizing(kind, it) } })) {
        ListResizing(kind, kind.open(0, 0))
    }
}

/** On an entry of a list: it is not drawn while it is the picture between the fingers, which is drawn above the lists. */
internal fun Modifier.leavesPlaceTo(resizing: ListResizing<*>, key: Any): Modifier =
    drawWithContent { if (resizing.held?.key != key) drawContent() }

/**
 * Two fingers resize the pictures. From the first movement on until all fingers lift, the gesture is only that: it
 * neither scrolls nor taps nor selects.
 */
@Composable
private fun <S : ScrollableState> Modifier.resizesLists(resizing: ListResizing<S>, columns: Int, side: Dp, gap: (Int) -> Dp, squarePictures: Boolean,
    mayHold: (Any) -> Boolean, onColumnsChange: (Int) -> Unit): Modifier {
    val currentColumns by rememberUpdatedState(columns)
    val currentGap by rememberUpdatedState(gap)
    val holds by rememberUpdatedState(mayHold)
    val changeColumns by rememberUpdatedState(onColumnsChange)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    return pointerInput(resizing) {
        awaitEachGesture {
            // Observed before scrolling and selection.
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // A finger that comes back before the page rests finds it at rest.
            resizing.finish()
            var twoFingers = false
            var resizes = false
            var zoom = 1f
            fun letGo() {
                if (!resizes) return
                resizes = false
                // Told at once and not at the end of the motion, so the number is kept also when the page goes away.
                if (resizing.taken != resizing.held?.columns) changeColumns(resizing.taken)
                resizing.settle(scope)
            }
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } > 1) {
                        twoFingers = true
                        val scale = event.calculateZoom()
                        if (scale.isFinite() && scale > 0f) zoom = (zoom * scale).coerceIn(.02f, 50f)
                        if (!resizes && abs(1f - zoom) * event.calculateCentroidSize() > viewConfiguration.touchSlop / 2) {
                            val sizes = RowSizes(size.width.toFloat(), side.toPx()) { currentGap(it).toPx() }
                            resizes = resizing.begin(event.calculateCentroid(), currentColumns, sizes, squarePictures, holds)
                            // From here on, so the pictures do not start with a jump.
                            zoom = 1f
                            if (resizes) resizing.raise(scope)
                        } else if (resizes && resizing.resize(zoom)) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    } else {
                        letGo()
                        zoom = 1f
                    }
                    if (twoFingers) event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            } finally {
                letGo()
            }
        }
    }
}

/**
 * A page of pictures that two fingers resize, from one to six in a row (see [ListResizing]). [list] is the list with a
 * number in a row; its entries use [leavesPlaceTo]. [held] draws the entry with a key as it is with a number in a row,
 * its corners rounded by [corner]. [side] is the margin left and right of the entries, [gap] the space between those of a
 * row, and with [squarePictures] an entry is a square picture with words under it. [mayHold] says which entries are
 * pictures. [touchModifier] is for the page's other gestures, which come after this one.
 *
 * Without [onColumnsChange], two fingers do nothing. With Animations off (Settings) the numbers change at once, step
 * by step (see [pinchColumns]).
 */
@Composable
internal fun <S : ScrollableState> ResizedLists(
    resizing: ListResizing<S>,
    columns: Int,
    onColumnsChange: ((Int) -> Unit)?,
    side: Dp,
    gap: (Int) -> Dp,
    corner: (Int) -> Dp,
    modifier: Modifier = Modifier,
    touchModifier: Modifier = Modifier,
    squarePictures: Boolean = false,
    mayHold: (Any) -> Boolean = { true },
    held: @Composable (key: Any, columns: Int) -> Unit,
    list: @Composable (state: S, columns: Int, modifier: Modifier) -> Unit,
) {
    val gesture = when {
        onColumnsChange == null -> Modifier
        LocalAnimations.current -> Modifier.resizesLists(resizing, columns, side, gap, squarePictures, mayHold, onColumnsChange)
        else -> Modifier.pinchColumns(columns, onColumnsChange)
    }
    val page = MaterialTheme.colorScheme.surface
    val picture = resizing.held
    Box(modifier.then(gesture).then(touchModifier).then(if (picture != null) Modifier.clipToBounds() else Modifier), propagateMinConstraints = true) {
        val shown = resizing.shown
        shown.forEachIndexed { index, arranged ->
            key(arranged.state) {
                val count = if (picture == null) columns else arranged.columns
                if (picture != null && count != picture.columns) LaunchedEffect(picture, arranged) { resizing.align(arranged) }
                list(arranged.state, count, if (picture == null) Modifier else Modifier
                    .graphicsLayer { with(resizing) { placeList(count) } }
                    .drawWithContent { drawContent(); with(resizing) { fadeEnds(count) } }
                    .drawBehind {
                        // The upper list lies on a page of its own, or the lower one would show in its gaps. The place
                        // the held picture has left stays open.
                        if (index == 0 && shown.size > 1) return@drawBehind
                        val edge = resizing.sizes.side - resizing.sizes.gap(count) / 2
                        val draw = { drawRect(page, Offset(edge, 0f), Size(size.width - 2 * edge, size.height)) }
                        val open = resizing.leftPlace(count)
                        if (open == null) draw() else clipRect(open.left, open.top, open.right, open.bottom, ClipOp.Difference) { draw() }
                    }
                    // Only one of the lists is there for a screen reader.
                    .then(if (count == resizing.taken) Modifier else Modifier.clearAndSetSemantics { }))
            }
        }
        if (picture != null || onColumnsChange != null) Box(Modifier.matchParentSize()) {
            if (picture != null) Box(Modifier.matchParentSize().clearAndSetSemantics { }) {
                val density = LocalDensity.current
                shown.forEachIndexed { index, arranged ->
                    val count = arranged.columns
                    val width = with(density) { resizing.sizes.width(count).toDp() }
                    key(count) {
                        if (index == 0) Box(Modifier.requiredSize(width, width * picture.ratio).graphicsLayer {
                            with(resizing) { placeHeld(count, fades = false) }
                            shadowElevation = 10.dp.toPx() * resizing.lift.value
                            shape = RoundedCornerShape(corner(count))
                        }.drawBehind {
                            val rim = 2.5.dp.toPx() * resizing.lift.value
                            drawRoundRect(page, Offset(-rim, -rim), Size(size.width + 2 * rim, size.height + 2 * rim), CornerRadius(corner(count).toPx() + rim))
                        })
                        Box(Modifier.requiredWidth(width).graphicsLayer { with(resizing) { placeHeld(count) } }) { held(picture.key, count) }
                    }
                }
            }
            NumbersInRow(resizing, Modifier.align(Alignment.TopCenter).padding(top = 10.dp))
        }
    }
}

/** One to six, with a mark that follows the fingers. It comes with the first movement and goes a moment after the page rests. */
@Composable
private fun NumbersInRow(resizing: ListResizing<*>, modifier: Modifier) {
    val resizes = resizing.held != null
    var stays by remember { mutableStateOf(false) }
    LaunchedEffect(resizes) {
        if (resizes) stays = true else if (stays) { delay(NumbersStayMillis); stays = false }
    }
    val numbers = remember { NumberFormat.getIntegerInstance() }
    AnimatedVisibility(resizes || stays, modifier.clearAndSetSemantics { }, enter = fadeIn(tween(120)), exit = fadeOut(tween(220))) {
        val scheme = MaterialTheme.colorScheme
        Surface(shape = CircleShape, color = scheme.surfaceVariant, shadowElevation = 6.dp) {
            Row(Modifier.padding(horizontal = 6.dp).height(46.dp).testTag("numbers-in-row").drawBehind {
                val cell = size.width / MostInRow
                val at = (resizing.position - .5f) * cell
                drawCircle(scheme.primary, 17.dp.toPx(), Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - at else at, size.height / 2))
            }, verticalAlignment = Alignment.CenterVertically) {
                val marked by remember(resizing) { derivedStateOf { resizing.position.roundToInt() } }
                for (count in FewestInRow..MostInRow) Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) {
                    Text(numbers.format(count), color = if (count == marked) scheme.onPrimary else scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.titleMedium, fontWeight = if (count == marked) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}
