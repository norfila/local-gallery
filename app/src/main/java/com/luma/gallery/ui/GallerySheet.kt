package com.luma.gallery.ui

import android.view.WindowManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The app's bottom sheet. Every sheet is built with it, so they all behave alike where Material's own sheet does not
 * do what the app wants:
 *
 * - **A swipe moves the sheet or its content, not both.** A scroll that reaches the start of the content ends there
 *   instead of dragging the sheet down or closing it. A swipe that lifts the sheet from half height ends where the
 *   sheet stops. Material scrolled the content with what was left and set it sliding, so a quick tap right after only
 *   stopped it. Scrolling then takes a swipe of its own (see [SheetScrollGuard]).
 * - **It stops below the status bar.** Material lets a tall sheet slide under the status bar and pads its content by
 *   however much of the bar it covers. That padding changes with the sheet's position, so a sheet that nearly fills
 *   the screen changed height while it was dragged and jumped up and down. Here the room for the status bar is kept
 *   outside the sheet, where it does not depend on the position.
 * - **One dark layer.** Material draws its scrim on top of the dialog window's own dimming. The window's dimming only
 *   goes when the window does, some time after the sheet has left the screen. Here the window is not dimmed, and the
 *   scrim, which fades as the sheet leaves, is as dark as both were together.
 * - **Closed means closed at once.** Material reports a tap outside, a swipe down or Back only once the sheet has
 *   finished sliding away, 0.3 to 0.6 s later, and its invisible window takes every tap until then: the row that
 *   opened the sheet seemed not to react. Here [onDismiss] comes as the slide starts, and the sliding sheet lets
 *   touches through to the page beneath. That is why the sheet takes [open] rather than being left out when closed:
 *   it finishes sliding away by itself, and opening it again in that time brings it back.
 * - **A swipe down works from the start.** Material only lets the sheet be dragged once it has finished opening,
 *   about half a second, and ignores a swipe before that. Here a swipe down while it opens sends it away.
 * - **A tap counts while the sheet settles.** After a drag Material lets the sheet spring into place, up to half a
 *   second, and takes any touch on it meanwhile as the start of a new drag: a quick tap on what it shows did nothing.
 *   Here it cannot be caught while it settles. A tap presses what it hits, and a swipe down takes the sheet a step
 *   down: to half height from full height where it has one, otherwise away.
 * - **Swiped away as quickly as closed.** Material lets a swiped sheet settle with the slow spring it opens with, about
 *   half a second; here it leaves with the quick motion of the close button and Back.
 * - **A double tap opens it.** The second tap of a double tap on what opens the sheet arrives as the sheet comes up:
 *   outside it, it closed the sheet again at once; on it, it pressed whatever lay beneath the finger. Taps count only
 *   from the double-tap timeout on.
 *
 * [skipPartiallyExpanded] false lets a tall sheet open at half height first, as on the map.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GallerySheet(
    open: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    skipPartiallyExpanded: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    // On screen from [open] until the sheet has slid away, which ends after [open] has turned false.
    val presence = remember { SheetPresence() }
    if (open) presence.onScreen = true
    if (!presence.onScreen) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    val currentOpen by rememberUpdatedState(open)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    // Each opening is closed once, whichever of the ways below notices it first.
    SideEffect {
        if (open && !presence.open) presence.dismissed = false
        presence.open = open
    }
    val dismiss = {
        if (currentOpen && !presence.dismissed) {
            presence.dismissed = true
            currentOnDismiss()
        }
    }
    // A tap outside, a swipe down or Back: Material starts sliding the sheet away. A drag that merely passes the
    // closing point is not one yet (no animation runs until the finger lifts).
    LaunchedEffect(sheetState) {
        snapshotFlow { sheetState.targetValue == SheetValue.Hidden && sheetState.isAnimationRunning }
            .collect { leaving -> if (leaving) dismiss() }
    }
    LaunchedEffect(open) {
        if (open) {
            // Opened again while it slid away, or just as it had gone. (On first opening Material shows it itself,
            // once it knows its size.)
            if (presence.leaving || sheetState.hasExpandedState && !sheetState.isVisible) {
                presence.leaving = false
                sheetState.show()
            }
        } else {
            presence.leaving = true
            // Closed by the caller (its close button, an action in it): slide away as after a tap outside. After the
            // user's own dismissal Material is already doing so, after a swipe with its slow spring: the quick motion
            // takes over from where the sheet is. Should anything send it back up on the way, it goes again: a closed
            // sheet must not stay on screen, where it no longer takes taps.
            while (true) {
                // Material taking over the slide (Back) cancels this one; the wait below covers both.
                try { sheetState.hide() } catch (_: CancellationException) { currentCoroutineContext().ensureActive() }
                // Closed while still opening, it never counted as visible: wait for the slide all the same.
                snapshotFlow { sheetState.isAnimationRunning }.first { !it }
                if (!sheetState.isVisible) break
            }
            presence.leaving = false
            presence.onScreen = false
        }
    }
    // A tap before the double-tap timeout is the second tap of one that opened the sheet: it neither closes the sheet
    // (outside it) nor presses anything in it.
    var justOpened by remember { mutableStateOf(true) }
    val doubleTapTimeout = LocalViewConfiguration.current.doubleTapTimeoutMillis
    LaunchedEffect(open) {
        justOpened = open
        if (open) {
            delay(doubleTapTimeout)
            justOpened = false
        }
    }
    val guard = remember { SheetScrollGuard() }
    val scope = rememberCoroutineScope()
    // On the handle and the content: the modifier given to Material stays where the sheet rests, not where it slides.
    // Settling at full height, a sheet that also rests at half height goes there, as a short swipe down at rest takes it.
    val swipeDown = Modifier.swipeDownWhileSettling(sheetState, ignoreTaps = { justOpened }) {
        val halfway = sheetState.isVisible && sheetState.targetValue == SheetValue.Expanded && sheetState.hasPartiallyExpandedState
        scope.launch { if (halfway) sheetState.partialExpand() else sheetState.hide() }
    }
    // Until the window's own dimming is off, the scrim keeps Material's strength, so the two never add up to more.
    var windowDimmed by remember { mutableStateOf(true) }
    ModalBottomSheet(
        // Only for a dismissal the watch above missed. Material also calls this whenever an animation of its own is
        // broken off before the sheet had finished opening, for example when it is opened again while sliding away:
        // only a sheet that comes to rest hidden counts.
        onDismissRequest = {
            scope.launch {
                withFrameNanos { }
                snapshotFlow { sheetState.isAnimationRunning }.first { !it }
                if (!sheetState.isVisible) dismiss()
            }
        },
        // Material's own handling of scrolls comes after the modifier given to it: from outside it, the guard learns
        // how much of a swipe moved the sheet.
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).then(modifier)
            .nestedScroll(guard.sheetConnection),
        sheetState = sheetState,
        // Material takes any touch on a moving sheet as the start of a drag: a tap while it sprang into place after a
        // drag pressed nothing. Its gestures rest for that moment; [swipeDownWhileSettling] answers a swipe down instead.
        sheetGesturesEnabled = !sheetState.isSettling,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = true, shouldDismissOnClickOutside = !justOpened),
        containerColor = containerColor,
        tonalElevation = 0.dp,
        scrimColor = if (windowDimmed) BottomSheetDefaults.ScrimColor else BottomSheetDefaults.ScrimColor.copy(alpha = SheetScrimAlpha),
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
        dragHandle = { Box(swipeDown) { BottomSheetDefaults.DragHandle() } },
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        // Right after the first composition, which runs while the window is being attached: before its first frame,
        // so the window's dimming never shows. A frame later it would flash dark, clear and darken again.
        SideEffect {
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                windowDimmed = false
            }
        }
        // While it slides away, taps and keys go to the page beneath; Back then closes what is under the sheet.
        LaunchedEffect(window, open) {
            val flags = if (open) 0 else SlidingAwayFlags
            if (window != null && (window.attributes.flags and SlidingAwayFlags) != flags) window.setFlags(flags, SlidingAwayFlags)
        }
        Column(swipeDown.nestedScroll(guard.connection), content = content)
    }
}

/**
 * [GallerySheet] about a [value]: open while there is one. While the sheet slides away it goes on showing the last
 * one, so its content does not empty out on the way.
 */
@Composable
internal fun <T : Any> GallerySheet(
    value: T?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    skipPartiallyExpanded: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.(T) -> Unit,
) {
    val shown = rememberLastNonNull(value) ?: return
    GallerySheet(value != null, onDismiss, modifier, skipPartiallyExpanded, containerColor) { content(shown) }
}

/** [value], or while it is null, the last value that was not. */
@Composable
internal fun <T : Any> rememberLastNonNull(value: T?): T? {
    val last = remember { arrayOfNulls<Any>(1) }
    SideEffect { if (value != null) last[0] = value }
    @Suppress("UNCHECKED_CAST")
    return value ?: last[0] as T?
}

/**
 * Open and moving to a place where it stays open: springing into place after a drag, or opened again while it slid
 * away. (While it first opens it does not count as visible yet.)
 */
@OptIn(ExperimentalMaterial3Api::class)
private val SheetState.isSettling: Boolean
    get() = isAnimationRunning && targetValue != SheetValue.Hidden && isVisible

/**
 * A swipe down calls [onSwipeDown] while Material's own dragging is off: while the sheet opens (Material lets it be
 * dragged only once it has finished opening) and while it settles into place (see [GallerySheet]). Nothing else answers
 * it then. From that point the gesture belongs to the sheet: the content neither scrolls with it nor counts it as a
 * tap. (A fling of the content would also reach Material, which settles it as if from closed and sends the sheet
 * back up.) A tap that starts while [ignoreTaps] is true presses nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
private fun Modifier.swipeDownWhileSettling(sheetState: SheetState, ignoreTaps: () -> Boolean, onSwipeDown: () -> Unit) =
    pointerInput(sheetState) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        // Material drags an open sheet that is not settling; one that slides away is past swiping.
        val leaving = sheetState.targetValue == SheetValue.Hidden && sheetState.isAnimationRunning
        if (sheetState.isVisible && !sheetState.isSettling || leaving) return@awaitEachGesture
        val ignoredTap = ignoreTaps()
        var travelled = 0f
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                ?: return@awaitEachGesture
            // A quick flick can arrive whole with the lift of the finger.
            travelled += change.position.y - change.previousPosition.y
            if (travelled > viewConfiguration.touchSlop) break
            if (!change.pressed) {
                // A lift the content does not see as one is no tap.
                if (ignoredTap) change.consume()
                return@awaitEachGesture
            }
            if (travelled < -viewConfiguration.touchSlop) return@awaitEachGesture
        }
        onSwipeDown()
        var event = currentEvent
        while (true) {
            event.changes.forEach { it.consume() }
            if (event.changes.none { it.pressed }) break
            event = awaitPointerEvent(PointerEventPass.Initial)
        }
    }
}

/** Whether a [GallerySheet] is on screen, which it stays while sliding away after being closed. */
@Stable
private class SheetPresence {
    var onScreen by mutableStateOf(false)
    /** Closed and sliding away. */
    var leaving = false
    /** [GallerySheet]'s `open` at the last composition. */
    var open = false
    /** This opening has been reported closed. */
    var dismissed = false
}

private const val SlidingAwayFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE

/** Material's scrim (32 %) over Android's dialog dimming (60 %) let 27 % of the page through; one layer that does the same. */
private const val SheetScrimAlpha = 0.73f

/**
 * Lets one swipe move a sheet or its content, not first one and then the other. Material's sheet shares a swipe with
 * its content. Content scrolled back to its start drags the sheet down, and what is left of a flick closes it. A swipe
 * that lifts the sheet from half height scrolls the content with what is left once the sheet is up, and sets it
 * coasting. Here a gesture that moved the content ends at the content's edge, and one that lifted the sheet ends where
 * the sheet stops. Closing the sheet takes a swipe of its own, one that starts where nothing is left to scroll back or
 * on the handle, and so does scrolling the content of a sheet just lifted. A sheet whose content does not scroll at
 * all is left as it is.
 *
 * Attach [connection] between the sheet and its content with `Modifier.nestedScroll`, and [sheetConnection] outside
 * the sheet's own handling of scrolls: on the modifier given to Material, which comes before its own.
 */
internal class SheetScrollGuard {
    /** Whether the content has moved since the finger went down. */
    private var contentMoved = false

    /** Whether the sheet has moved with the finger since it went down. */
    private var sheetMoved = false

    /** The finger has lifted and the content may still be coasting. */
    private var coasting = false

    /** What a scroll on its way to the content offered the sheet, until the content's side hears of it. */
    private var offered = Float.NaN

    /** A scroll by [delta] reaches the sheet, which takes its share before the content. */
    fun offered(delta: Float) { offered = delta }

    /**
     * The finger moves, and the sheet has left [left] of what it was [offered]. If the finger caught the content while
     * that was still coasting, a new gesture starts here. Returns how much of [left] is kept from the content: on the
     * way up, all of it once the sheet has moved, so a swipe that lifts the sheet does not scroll the content on.
     */
    fun fingerMoved(left: Float): Float {
        if (coasting) { coasting = false; contentMoved = false; sheetMoved = false }
        // With no word from outside the sheet, it counts as not moved.
        if (!offered.isNaN() && left != offered) sheetMoved = true
        offered = Float.NaN
        return if (sheetMoved && left < 0f) left else 0f
    }

    /** The content took [consumed] of a scroll and left [left]. Returns how much of [left] is kept from the sheet. */
    fun scrolled(consumed: Float, left: Float): Float {
        if (consumed != 0f) contentMoved = true
        return if (contentMoved) left else 0f
    }

    /** The finger lifts with [left] speed the sheet did not take. Returns how much of it is kept from the content. */
    fun fingerLifted(left: Float): Float {
        coasting = true
        return if (sheetMoved && left < 0f) left else 0f
    }

    /**
     * The gesture is over with [left] speed to spare. Returns how much of it is kept from the sheet. Only movement
     * counts, not the speed the content reports as used: content that cannot move still uses up a little.
     */
    fun settled(left: Float): Float {
        val keep = contentMoved
        contentMoved = false
        sheetMoved = false
        coasting = false
        return if (keep) left else 0f
    }

    /** Between the sheet and its content. */
    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput) Offset(0f, fingerMoved(available.y)) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            Offset(0f, scrolled(consumed.y, available.y))

        override suspend fun onPreFling(available: Velocity): Velocity = Velocity(0f, fingerLifted(available.y))

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
            Velocity(0f, settled(available.y))
    }

    /** Outside the sheet's own handling of scrolls: hears of each scroll before the sheet takes its share. */
    val sheetConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            offered(available.y)
            return Offset.Zero
        }
    }
}
