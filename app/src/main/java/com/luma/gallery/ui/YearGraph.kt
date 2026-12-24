package com.luma.gallery.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.luma.gallery.R
import com.luma.gallery.data.PhotoQuery
import com.luma.gallery.data.YearStat
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What is picked in the graph and how far it is zoomed in. Kept by the caller, so Back from a tapped filter finds it as it was. */
@Stable
internal class YearGraphState(picked: Int? = null, open: Int? = null, month: Int? = null, months: Boolean = false) {
    /** The year picked among the years. */
    var picked by mutableStateOf(picked)
    /** The year whose months are shown, or would be. */
    var open by mutableStateOf(open)
    /** The month picked in it, from 0. */
    var month by mutableStateOf(month)
    /** From 0, all years, to 1, the months of [open]. */
    var zoom by mutableFloatStateOf(if (months) 1f else 0f)
    /** The months still on their way out while an arrow changes the year, and how far that is. */
    var before by mutableStateOf<GraphYear?>(null)
    var turned by mutableFloatStateOf(1f)
    private var motion: Job? = null

    fun stop() { motion?.cancel() }

    fun zoomTo(months: Boolean, scope: CoroutineScope) {
        stop()
        before = null
        if (months) { if (zoom == 0f && picked != null) open = picked } else picked = open ?: picked
        val target = if (months) 1f else 0f
        motion = scope.launch {
            animate(zoom, target, animationSpec = tween((ZOOM_MILLIS * abs(target - zoom)).roundToInt().coerceAtLeast(120), easing = FastOutSlowInEasing)) { value, _ -> zoom = value }
            if (!months) month = null
        }
    }

    fun turnTo(year: Int, from: GraphYear, scope: CoroutineScope) {
        stop()
        zoom = 1f
        before = from
        turned = 0f
        open = year
        picked = year
        month = null
        motion = scope.launch {
            animate(0f, 1f, animationSpec = tween(TURN_MILLIS, easing = FastOutSlowInEasing)) { value, _ -> turned = value }
            before = null
        }
    }

    companion object {
        private const val ZOOM_MILLIS = 420
        private const val TURN_MILLIS = 300
        val Saver = Saver<YearGraphState, List<Int>>(
            save = { listOf(it.picked ?: -1, it.open ?: -1, it.month ?: -1, if (it.zoom > .5f) 1 else 0) },
            restore = { (picked, open, month, months) ->
                YearGraphState(picked.takeIf { it >= 0 }, open.takeIf { it >= 0 }, month.takeIf { it >= 0 }, months == 1)
            },
        )
    }
}

@Composable
internal fun rememberYearGraphState(): YearGraphState = rememberSaveable(saver = YearGraphState.Saver) { YearGraphState() }

/** What the row below the graph offers to show. */
private data class GraphChoice(val label: String, val count: Int, val filter: PhotoQuery)

/**
 * The library over the years as one rounded line. A tap, or a finger sliding along it, picks the nearest year; below, its
 * filter opens the library. Two fingers, a double tap or the switch zoom into the months of a year.
 */
@Composable
internal fun YearGraph(years: List<YearStat>, locale: Locale, number: (Int) -> String, onFilter: (PhotoQuery) -> Unit, state: YearGraphState) {
    val points = remember(years) { graphYears(years) }
    if (points.isEmpty()) return
    val scope = rememberCoroutineScope()
    val counts = remember(points) { IntArray(points.size) { points[it].count } }
    val only = points.size == 1
    // Only one year: its months are all there is to show.
    fun zoom() = if (only) 1f else state.zoom
    val inMonths by remember(state, only) { derivedStateOf { zoom() > .5f } }
    // The search can take away a year that was picked.
    fun indexOf(year: Int?) = year?.let { points.indexOfFirst { point -> point.year == it } }?.takeIf { it >= 0 && counts[it] > 0 }
    val open = indexOf(state.open) ?: indexOf(state.picked) ?: points.lastIndex
    val picked = indexOf(state.picked)
    val opened = points[open]
    val month = state.month?.takeIf { opened.months[it] > 0 }

    val monthName = remember(locale) { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "LLLLyyyy"), locale) }
    val choice = when {
        inMonths && month != null -> opened.month(month)?.let { GraphChoice(YearMonth.of(opened.year, month + 1).format(monthName), it.count, it.filter) }
        inMonths -> opened.stat?.let { GraphChoice(opened.year.toString(), it.count, it.filter) }
        else -> picked?.let { points[it].stat }?.let { GraphChoice(it.year.toString(), it.count, it.filter) }
    }

    // With very large text the switch goes below the years.
    FlowRow(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.heightIn(min = 52.dp).padding(start = if (inMonths && !only) 0.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val title = MaterialTheme.typography.titleMedium
            if (inMonths && !only) {
                val previous = nextWithPhotos(open, -1, counts)
                val next = nextWithPhotos(open, 1, counts)
                IconButton(onClick = { previous?.let { state.turnTo(points[it].year, opened, scope) } }, Modifier.size(44.dp).testTag("year-graph-previous"), enabled = previous != null) {
                    Icon(Icons.Outlined.ChevronLeft, stringResource(R.string.stats_year_before))
                }
                Text(opened.year.toString(), Modifier.testTag("year-graph-title").semantics { liveRegion = LiveRegionMode.Polite }, style = title, maxLines = 1)
                IconButton(onClick = { next?.let { state.turnTo(points[it].year, opened, scope) } }, Modifier.size(44.dp).testTag("year-graph-next"), enabled = next != null) {
                    Icon(Icons.Outlined.ChevronRight, stringResource(R.string.stats_year_after))
                }
            } else Text(if (only) opened.year.toString() else "${points.first().year}–${points.last().year}", Modifier.testTag("year-graph-title"), style = title, maxLines = 1)
        }
        if (!only) SegmentedChoice(listOf(Segment(false, stringResource(R.string.stats_graph_years), null, "year-graph-years"),
            Segment(true, stringResource(R.string.stats_graph_months), null, "year-graph-months")),
            inMonths, { state.open = opened.year; state.zoomTo(it, scope) }, Modifier.padding(start = 12.dp).width(IntrinsicSize.Max))
    }
    Graph(points, counts, open, picked, month, only, inMonths, choice, locale, number, state, scope)
    AnimatedContent(choice, contentKey = { it?.label }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp), contentAlignment = Alignment.CenterStart, label = "graph filter",
        transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(220)) { -it / 8 }) togetherWith fadeOut(snap()) }) { shown ->
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            val colors = MaterialTheme.colorScheme
            if (shown == null) Text(stringResource(R.string.stats_tap_year), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            else {
                val label = stringResource(R.string.stats_open_photos)
                Surface(onClick = { onFilter(shown.filter) }, shape = CircleShape, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
                    modifier = Modifier.testTag("year-graph-filter").semantics { onClick(label, null) }) {
                    Row(Modifier.heightIn(min = 40.dp).padding(start = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(20.dp))
                        Text(shown.label, style = MaterialTheme.typography.labelLarge)
                    }
                }
                Text(pluralStringResource(R.plurals.stats_items, shown.count, number(shown.count)), Modifier.padding(start = 12.dp).testTag("year-graph-count"),
                    style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
        }
    }
}

@Composable
private fun Graph(
    points: List<GraphYear>, counts: IntArray, open: Int, picked: Int?, month: Int?, only: Boolean, inMonths: Boolean, choice: GraphChoice?,
    locale: Locale, number: (Int) -> String, state: YearGraphState, scope: CoroutineScope,
) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val small = MaterialTheme.typography.bodySmall
    val quiet = small.copy(color = colors.onSurfaceVariant)
    val strong = small.copy(color = colors.onSurface, fontWeight = FontWeight.SemiBold)
    val yearNames = remember(points, quiet, density) { points.map { measurer.measure(it.year.toString(), quiet) } }
    val monthNames = remember(locale, quiet, density) { Month.entries.map { measurer.measure(it.getDisplayName(TextStyle.NARROW_STANDALONE, locale), quiet) } }
    val chosenYear = remember(picked, points, strong, density) { picked?.let { measurer.measure(points[it].year.toString(), strong) } }
    val chosenMonth = remember(month, locale, strong, density) { month?.let { measurer.measure(Month.of(it + 1).getDisplayName(TextStyle.NARROW_STANDALONE, locale), strong) } }
    val busiestYear = remember(counts) { counts.max() }
    val opened = points[open]
    fun line(most: Int) = roundNumberBelow(most)?.let { it to measurer.measure(number(it), quiet) }
    val yearLine = remember(busiestYear, quiet, density, locale) { line(busiestYear) }
    val monthLine = remember(opened, quiet, density, locale) { line(opened.months.max()) }

    // The gesture outlives a change of the numbers or of the choice.
    val current by rememberUpdatedState(GraphNow(points, counts, open, picked, month, only))
    val description = stringResource(R.string.stats_graph)
    val spoken = choice?.let { "${it.label}, ${pluralStringResource(R.plurals.stats_items, it.count, number(it.count))}" } ?: stringResource(R.string.stats_graph_nothing)

    Box(Modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(BASE + with(density) { yearNames[0].size.height.toDp() } + 16.dp).testTag("year-graph")
            .semantics {
                contentDescription = description
                stateDescription = spoken
                // Read out and moved like a slider, from one year or month with photos to the next.
                val places = if (inMonths) 12 else points.size
                val at = (if (inMonths) month else picked) ?: (places - 1)
                progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..(places - 1).coerceAtLeast(1).toFloat(), (places - 2).coerceAtLeast(0))
                setProgress { wanted ->
                    val now = current
                    val amounts = if (inMonths) now.points[now.open].months else now.counts
                    val target = wanted.roundToInt().coerceIn(amounts.indices)
                    val next = if (amounts[target] > 0) target else nextWithPhotos(target, if (target < at) -1 else 1, amounts)
                    if (next != null) state.pick(next, inMonths, now)
                    next != null
                }
            }
            .pointerInput(state) {
                var tapAt = 0L
                var tapPlace = Offset.Zero
                fun places() = with(current) { GraphPlaces(points.size, this.open, if (this.only) 1f else state.zoom, size.width.toFloat(), SIDE.toPx()) }
                fun showsMonths() = current.only || state.zoom > .5f
                fun nearest(x: Float): Int? = with(current) {
                    if (showsMonths()) nearestWithPhotos(x, places().months, points[this.open].months) else nearestWithPhotos(x, places().years, counts)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val slop = viewConfiguration.touchSlop
                    // A tap into a movement finishes it.
                    state.stop()
                    state.before = null
                    if (state.zoom != 0f && state.zoom != 1f) state.zoom = if (state.zoom > .5f) 1f else 0f
                    val pickedBefore = if (showsMonths()) current.month else current.picked
                    var sliding = false
                    var pinchedFrom: Float? = null
                    var spread = 1f
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size > 1 && !current.only) {
                            if (pinchedFrom == null) {
                                pinchedFrom = state.zoom
                                if (state.zoom == 0f) nearest(event.calculateCentroid(useCurrent = false).x)?.let { state.pick(it, false, current) }
                            }
                            val scale = event.calculateZoom()
                            if (scale.isFinite() && scale > 0f) spread *= scale
                            state.zoom = (pinchedFrom + ln(spread) / ln(FULL_SPREAD)).coerceIn(0f, 1f)
                        }
                        if (pinchedFrom != null) {
                            // Until every finger is off, the gesture is only that: it neither scrolls the page nor picks.
                            event.changes.forEach { it.consume() }
                            if (pressed.isEmpty()) {
                                state.zoomTo(if (pinchedFrom == 0f) state.zoom > .3f else state.zoom >= .7f, scope)
                                break
                            }
                            continue
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val way = change.position - down.position
                        if (!change.pressed) {
                            if (sliding) { change.consume(); break }
                            if (change.isConsumed) break
                            change.consume()
                            val index = nearest(change.position.x) ?: break
                            val again = change.uptimeMillis - tapAt < viewConfiguration.doubleTapTimeoutMillis &&
                                hypot(change.position.x - tapPlace.x, change.position.y - tapPlace.y) < viewConfiguration.touchSlop * 4
                            if (again && !current.only) {
                                tapAt = 0L
                                val months = showsMonths()
                                if (!months) state.pick(index, false, current)
                                state.zoomTo(!months, scope)
                            } else {
                                tapAt = change.uptimeMillis
                                tapPlace = change.position
                                state.pick(index.takeIf { it != pickedBefore }, showsMonths(), current)
                            }
                            break
                        }
                        if (!sliding) {
                            // Up or down is for the page; across is the graph's, also where it would open the side menu.
                            if (change.isConsumed || abs(way.y) > slop && abs(way.y) >= abs(way.x)) break
                            sliding = abs(way.x) > slop
                        }
                        if (sliding) {
                            change.consume()
                            nearest(change.position.x)?.let { state.pick(it, showsMonths(), current) }
                        }
                    }
                }
            }) {
            val zoom = if (only) 1f else state.zoom
            val base = BASE.toPx()
            val top = TOP.toPx()
            val places = GraphPlaces(points.size, open, zoom, size.width, SIDE.toPx())
            val from = state.before
            val months = FloatArray(12) { if (from == null) opened.months[it].toFloat() else mix(from.months[it].toFloat(), opened.months[it].toFloat(), state.turned) }
            val busiestMonth = if (from == null) opened.months.max().toFloat() else mix(from.months.max().toFloat(), opened.months.max().toFloat(), state.turned)
            val scale = graphTop(busiestYear.toFloat(), busiestMonth, zoom)
            fun height(value: Float) = base - (base - top) * value / scale
            val edge = 16.dp.toPx()
            val across = if (zoom == 0f) yearLine else if (zoom == 1f && from == null) monthLine else null
            across?.let { (value, _) -> height(value.toFloat()).let { drawLine(colors.outlineVariant, Offset(edge, it), Offset(size.width - edge, it), 1.dp.toPx()) } }
            drawLine(colors.outline, Offset(edge, base), Offset(size.width - edge, base), 1.dp.toPx())
            val every = ceil((yearNames[0].size.width + 10.dp.toPx()) / places.step).toInt().coerceAtLeast(1)
            if (!only) curve(places.years, FloatArray(points.size) { height(counts[it].toFloat()) }, 1f - zoom * 1.7f, picked, yearNames, chosenYear, every, colors.primary, colors.surfaceVariant)
            curve(places.months, FloatArray(12) { height(months[it]) }, zoom * 2f - .6f, month, monthNames, chosenMonth, 1, colors.primary, colors.surfaceVariant)
            // Above the line, with a rim that keeps the number readable where the line runs through it.
            across?.let { (value, text) ->
                val place = Offset(edge, height(value.toFloat()) - text.size.height - 1.dp.toPx())
                drawText(text, colors.surfaceVariant, place, drawStyle = Stroke(4.dp.toPx(), join = StrokeJoin.Round))
                drawText(text, topLeft = place, drawStyle = Fill)
            }
        }
    }
}

/** What the graph's gestures work with at the moment they happen. */
private class GraphNow(val points: List<GraphYear>, val counts: IntArray, val open: Int, val picked: Int?, val month: Int?, val only: Boolean)

private fun YearGraphState.pick(index: Int?, months: Boolean, now: GraphNow) {
    if (months) { open = now.points[now.open].year; month = index } else {
        picked = index?.let { now.points[it].year }
        if (index != null) { open = picked; month = null }
    }
}

private fun DrawScope.curve(
    x: FloatArray, y: FloatArray, alpha: Float, chosen: Int?, names: List<TextLayoutResult>, chosenName: TextLayoutResult?, every: Int,
    color: Color, ring: Color,
) {
    val strength = alpha.coerceIn(0f, 1f)
    if (strength == 0f) return
    val base = BASE.toPx()
    val slopes = curveSlopes(x, y)
    val line = Path().apply {
        moveTo(x[0], y[0])
        for (i in 0 until x.lastIndex) {
            val third = (x[i + 1] - x[i]) / 3
            cubicTo(x[i] + third, y[i] + slopes[i] * third, x[i + 1] - third, y[i + 1] - slopes[i + 1] * third, x[i + 1], y[i + 1])
        }
    }
    val area = Path().apply { addPath(line); lineTo(x.last(), base); lineTo(x[0], base); close() }
    clipRect(0f, 0f, size.width, base + 1.5.dp.toPx()) {
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = .42f), color.copy(alpha = .06f)), TOP.toPx(), base), alpha = strength)
        drawPath(line, color, strength, Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        if (chosen != null) drawLine(color, Offset(x[chosen], y[chosen]), Offset(x[chosen], base), 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())), alpha = strength)
    }
    if (chosen != null) {
        drawCircle(ring, 8.dp.toPx(), Offset(x[chosen], y[chosen]), strength)
        drawCircle(color, 5.dp.toPx(), Offset(x[chosen], y[chosen]), strength)
    }
    val gap = names.maxOf { it.size.width } + 10.dp.toPx()
    for (i in x.indices) {
        val text = if (i == chosen && chosenName != null) chosenName else {
            if ((x.lastIndex - i) % every != 0 || every > 1 && chosen != null && abs(x[i] - x[chosen]) < gap) continue
            names[i]
        }
        if (x[i] < 0f || x[i] > size.width) continue
        // Large text at the edge moves in a little instead of being cut.
        val left = (x[i] - text.size.width / 2f).coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f))
        drawText(text, topLeft = Offset(left, base + 6.dp.toPx()), alpha = strength)
    }
}

private val SIDE = 26.dp
private val TOP = 26.dp
private val BASE = 176.dp

/** How far two fingers spread to get from all years into one. */
private const val FULL_SPREAD = 2.4f
