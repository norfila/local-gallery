package com.luma.gallery.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.luma.gallery.R
import com.luma.gallery.image.CropRect
import com.luma.gallery.image.HiddenPart
import com.luma.gallery.image.InkKind
import com.luma.gallery.image.InkPoint
import com.luma.gallery.image.InkStroke
import com.luma.gallery.image.PhotoEdits
import com.luma.gallery.image.PhotoText
import com.luma.gallery.image.TEXT_REFERENCE
import com.luma.gallery.image.TextBlock
import com.luma.gallery.image.cropHandleAt
import com.luma.gallery.image.dragCrop
import com.luma.gallery.image.drawPhotoEdits
import com.luma.gallery.image.lettersOn
import com.luma.gallery.image.lineWidth
import com.luma.gallery.image.shownAngle
import com.luma.gallery.image.sourceAngle
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The photo with its edits, and everything a finger does on it. */
@Composable
internal fun EditorStage(state: EditorState, loadError: String?, sideways: Boolean, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val view = LocalView.current
    val ime = WindowInsets.ime.getBottom(density)
    var stageBottom by remember { mutableFloatStateOf(0f) }
    var stageHeight by remember { mutableFloatStateOf(0f) }
    SideEffect { state.density = density.density }
    // Hiding the keyboard, for example with Back, ends the typing. It has to stay hidden for a moment: while it opens,
    // it can report no height for a few frames.
    var keyboardSeen by remember(state.typing?.text?.id) { mutableStateOf(false) }
    LaunchedEffect(ime > 0, state.typing?.text?.id) {
        if (ime > 0) keyboardSeen = true else if (keyboardSeen) {
            delay(200)
            state.endTyping()
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerLow).clipToBounds()
        // Keep the photo, its crop corners and pen strokes clear of the system's edge back gesture.
        .windowInsetsPadding(WindowInsets.systemGestures.only(if (sideways) WindowInsetsSides.Left else WindowInsetsSides.Horizontal))
        .onGloballyPositioned { stageBottom = it.boundsInWindow().bottom; stageHeight = it.size.height.toFloat() },
        contentAlignment = Alignment.Center) {
        if (state.bitmap != null) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                // The text being typed stays above the keyboard.
                val text = state.typing?.text ?: return@graphicsLayer
                val visible = stageHeight - (stageBottom - (view.height - ime)).coerceAtLeast(0f)
                val lowest = (state.frameOf(text)?.bottom ?: 0f) + 28.dp.toPx()
                translationY = -(lowest - visible).coerceIn(0f, max(0f, stageHeight - visible))
            }.padding(12.dp).onSizeChanged { state.stage = it }) {
                EditorCanvas(state)
                state.typing?.let { TypingField(state, it) }
            }
            val hint = when {
                state.comparing -> R.string.editor_original
                state.tool == EditorTool.TEXT && state.typing == null && state.shown.texts.isEmpty() -> R.string.editor_text_hint
                state.tool == EditorTool.HIDE && state.shown.hidden.isEmpty() -> R.string.editor_hide_hint
                state.tool == EditorTool.CROP && state.shown.crop.isFull -> R.string.editor_crop_hint
                else -> null
            }
            // A photo as high as the window has no room above it: there the crop hint lies inside the frame, not on its edge.
            val above = state.geometry(state.onStage(state.edits))?.let { state.viewport(it).top / density.density } ?: 0f
            if (hint != null) Text(stringResource(hint), Modifier.align(Alignment.TopCenter)
                .padding(top = if (hint == R.string.editor_crop_hint && above < 30f) 30.dp else 10.dp)
                .background(Color(0xB8111713), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp).testTag("editor-hint"),
                color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
            // Not with Crop: it would lie on the corner of the frame.
            if (state.isEdited && state.typing == null && state.tool != EditorTool.CROP) CompareButton(state, Modifier.align(Alignment.BottomEnd).padding(8.dp))
        } else if (loadError != null) Text(loadError, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
        else CircularProgressIndicator()
    }
}

@Composable
private fun CompareButton(state: EditorState, modifier: Modifier) {
    val label = stringResource(R.string.editor_compare)
    Box(modifier.size(48.dp).clip(CircleShape).background(Color(0x9E111713)).testTag("editor-compare")
        .semantics { contentDescription = label; onClick { state.comparing = !state.comparing; true } }
        .pointerInput(Unit) {
            detectTapGestures(onPress = {
                state.comparing = true
                try { tryAwaitRelease() } finally { state.comparing = false }
            })
        }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Compare, null, tint = Color.White) }
}

@Composable
private fun EditorCanvas(state: EditorState) {
    val image = state.bitmap ?: return
    val description = stringResource(R.string.editor_canvas)
    val edits = state.edits
    val geometry = state.geometry(edits.copy(crop = CropRect()))
    val crop = if (edits.crop.isFull || geometry == null) stringResource(R.string.editor_crop_none)
        else stringResource(R.string.editor_crop_size, (edits.crop.width * geometry.rotatedWidth).roundToInt(), (edits.crop.height * geometry.rotatedHeight).roundToInt())
    val summary = stringResource(R.string.editor_canvas_state, edits.strokes.size, edits.texts.size, edits.quarterTurns * 90, crop) +
        (if (edits.mirrored) ", " + stringResource(R.string.editor_mirrored) else "") +
        if (edits.hidden.isNotEmpty()) ", " + stringResource(R.string.editor_hidden_parts, edits.hidden.size) else ""
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val write = stringResource(R.string.editor_add_text)
    Canvas(Modifier.fillMaxSize().testTag("editor-canvas")
        .semantics {
            contentDescription = description
            stateDescription = summary
            // For a screen reader, which cannot aim at an empty place.
            if (state.tool == EditorTool.TEXT && state.typing == null && !state.busy) onClick(write) { state.startText(); true }
        }
        .pointerInput(image, state.tool) {
            when (state.tool) {
                EditorTool.CROP -> cropGestures(state)
                EditorTool.DRAW -> drawGestures(state)
                EditorTool.TEXT -> textGestures(state)
                EditorTool.HIDE -> hideGestures(state)
                else -> Unit
            }
        }) {
        val shown = if (state.comparing) PhotoEdits() else state.onStage(state.shown).withTyped(state.typing)
        val viewport = state.geometry(shown)!!.viewport(size.width, size.height)
        drawPhotoEdits(drawContext.canvas.nativeCanvas, image, shown, viewport, state.coarse)
        if (state.comparing) return@Canvas
        if (state.tool == EditorTool.CROP) drawCropFrame(viewport.left, viewport.top, viewport.width(), viewport.height(), state.shown.crop, density)
        if (state.tool == EditorTool.TEXT && state.typing == null) state.currentText?.let { text ->
            state.frameOf(text)?.let { drawTextFrame(it, accent, onAccent) }
        }
    }
}

private fun PhotoEdits.withTyped(typing: Typing?) = when {
    typing == null -> this
    typing.isNew -> copy(texts = texts + typing.text)
    else -> with(typing.text)
}

/** Where a text is on the screen, with a little room around it. */
internal fun EditorState.frameOf(text: PhotoText): TextFrame? {
    if (stage.width == 0) return null
    val geometry = geometry(edits) ?: return null
    val center = geometry.viewPoint(text.center, viewport(geometry))
    val scale = toDp(text.size) * density / TEXT_REFERENCE
    val block = TextBlock(text)
    return TextFrame.around(Offset(center.x, center.y), edits.shownAngle(text.angle), block.width * scale, block.height * scale, 6 * density)
}

/**
 * The field for typing on the photo. The canvas below draws the letters, so nothing moves when the typing ends; the field
 * itself only shows the cursor. It is set at the same size and line width as [TextBlock] and scaled to the photo.
 */
@Composable
private fun TypingField(state: EditorState, typing: Typing) {
    val density = LocalDensity.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val label = stringResource(R.string.editor_tool_text)
    LaunchedEffect(typing.text.id) { focus.requestFocus(); keyboard?.show() }
    val text = typing.text
    Layout(content = {
        BasicTextField(value = typing.field, onValueChange = state::typed,
            modifier = Modifier.focusRequester(focus).testTag("editor-text-field").semantics { contentDescription = label },
            textStyle = TextStyle(color = Color.Transparent, fontSize = with(density) { TEXT_REFERENCE.toSp() }, fontFamily = FontFamily.Default,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, textMotion = TextMotion.Animated),
            cursorBrush = SolidColor(Color(if (text.boxed) lettersOn(text.color) else text.color)))
    }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val field = measurables.single().measure(Constraints.fixedWidth(text.lineWidth))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val frame = state.frameOf(text) ?: return@layout
            val scale = state.toDp(text.size) * state.density / TEXT_REFERENCE
            field.placeWithLayer((frame.center.x - field.width / 2f).roundToInt(), (frame.center.y - field.height / 2f).roundToInt()) {
                scaleX = scale
                scaleY = scale
                rotationZ = frame.angle
            }
        }
    }
}

private suspend fun PointerInputScope.cropGestures(state: EditorState) {
    val slop = 24.dp.toPx()
    val smallest = 48.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown()
        if (state.busy) return@awaitEachGesture
        val edits = state.edits
        val geometry = state.geometry(state.onStage(edits)) ?: return@awaitEachGesture
        val viewport = state.viewport(geometry)
        val handle = cropHandleAt(edits.crop, (down.position.x - viewport.left) / viewport.width(), (down.position.y - viewport.top) / viewport.height(),
            slop / viewport.width(), slop / viewport.height()) ?: return@awaitEachGesture
        val ratio = edits.ratio.pixelRatio(geometry.rotatedWidth, geometry.rotatedHeight)
        val minPixels = smallest * geometry.rotatedWidth / viewport.width()
        down.consume()
        try {
            do {
                val event = awaitPointerEvent()
                val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                pointer.consume()
                if (pointer.pressed) state.live = edits.copy(crop = dragCrop(edits.crop, handle,
                    (pointer.position.x - down.position.x) / viewport.width(), (pointer.position.y - down.position.y) / viewport.height(),
                    ratio, geometry.rotatedWidth, geometry.rotatedHeight, minPixels))
            } while (event.changes.any { it.id == down.id && it.pressed })
            state.settle()
        } finally { state.live = null }
    }
}

private suspend fun PointerInputScope.drawGestures(state: EditorState) {
    val reach = 8.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown()
        if (state.busy) return@awaitEachGesture
        val edits = state.edits
        val geometry = state.geometry(edits) ?: return@awaitEachGesture
        val viewport = state.viewport(geometry)
        if (!viewport.contains(down.position.x, down.position.y)) return@awaitEachGesture
        val kind = state.ink
        val first = geometry.sourcePoint(down.position.x, down.position.y, viewport)
        var stroke = InkStroke(listOf(first), state.inkColor, state.toSource(state.inkSize), kind ?: InkKind.PEN)
        val sourceReach = reach * geometry.crop.width() / viewport.width()
        fun follow(x: Float, y: Float) {
            val point = geometry.sourcePoint(x, y, viewport)
            if (kind == null) {
                val left = state.shown.strokes.filterNot {
                    it.isTouched(point.x * geometry.width, point.y * geometry.height, sourceReach, geometry.width, geometry.height)
                }
                state.live = edits.copy(strokes = left)
                return
            }
            if (!kind.freehand) stroke = stroke.copy(points = listOf(first, point))
            else if (point != stroke.points.last()) stroke = stroke.copy(points = stroke.points + point)
            state.live = edits.copy(strokes = edits.strokes + stroke)
        }
        down.consume()
        try {
            if (kind == null || kind.freehand) follow(down.position.x, down.position.y)
            followFinger(down) { follow(it.x, it.y) }
            // A tap with a shape would leave a mark too small to see.
            if (kind == null || kind.freehand || (stroke.points.size == 2 && stroke.points.isVisible(geometry.width, geometry.height, sourceReach))) state.settle()
        } finally { state.live = null }
    }
}

/** Calls [moved] with every new place of the finger until it lifts. */
private suspend fun AwaitPointerEventScope.followFinger(down: PointerInputChange, moved: (Offset) -> Unit) {
    do {
        val event = awaitPointerEvent()
        val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
        if (pointer.pressed && pointer.position != pointer.previousPosition) moved(pointer.position)
        pointer.consume()
    } while (event.changes.any { it.id == down.id && it.pressed })
}

/** Whether two points are far enough apart for a shape between them to be seen. */
private fun List<InkPoint>.isVisible(width: Int, height: Int, atLeast: Float) =
    Offset((this[1].x - this[0].x) * width, (this[1].y - this[0].y) * height).getDistance() >= atLeast

/** Pull up an area or paint over the photo; what is hidden shows at once. */
private suspend fun PointerInputScope.hideGestures(state: EditorState) {
    val smallest = 8.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown()
        if (state.busy) return@awaitEachGesture
        val edits = state.edits
        val geometry = state.geometry(edits) ?: return@awaitEachGesture
        val viewport = state.viewport(geometry)
        if (!viewport.contains(down.position.x, down.position.y)) return@awaitEachGesture
        val first = geometry.sourcePoint(down.position.x, down.position.y, viewport)
        val painting = state.hideBrush
        var part = HiddenPart(state.hideKind, listOf(first), if (painting) state.toSource(state.hideSize) else null)
        fun show() { state.live = edits.copy(hidden = edits.hidden + part) }
        down.consume()
        try {
            if (painting) show()
            followFinger(down) {
                val point = geometry.sourcePoint(it.x, it.y, viewport)
                part = part.copy(points = if (painting) part.points + point else listOf(first, point))
                show()
            }
            // A tap would leave an area too small to see.
            if (painting || (part.points.size == 2 && part.points.isVisible(geometry.width, geometry.height, smallest * geometry.crop.width() / viewport.width()))) state.settle()
        } finally { state.live = null }
    }
}

/**
 * Tap the photo to write; tap a text to choose it and once more to change its words. One finger drags a text, its corner or
 * two fingers anywhere make it larger and turn it.
 */
private suspend fun PointerInputScope.textGestures(state: EditorState) {
    val button = 24.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown()
        if (state.busy) return@awaitEachGesture
        down.consume()
        val ended = state.typing != null
        if (ended) state.endTyping()
        val edits = state.edits
        val geometry = state.geometry(edits) ?: return@awaitEachGesture
        val viewport = state.viewport(geometry)
        val stage = Size(size.width.toFloat(), size.height.toFloat())
        val chosen = if (ended) null else edits.texts.find { it.id == state.selectedText }
        val frame = chosen?.let(state::frameOf)
        if (frame != null && (down.position - frame.removeButton(stage, 15.dp.toPx())).getDistance() < button) {
            state.removeText()
            return@awaitEachGesture
        }
        val byCorner = frame != null && (down.position - frame.sizeButton(stage, 15.dp.toPx())).getDistance() < button
        val hit = if (byCorner) chosen else edits.texts.lastOrNull { text -> state.frameOf(text)?.let { down.position in it } == true }
        if (hit != null && hit.id != state.selectedText) state.selectedText = hit.id
        val target = hit ?: chosen
        val center = target?.let { geometry.viewPoint(it.center, viewport) }?.let { Offset(it.x, it.y) } ?: Offset.Zero
        val startAngle = target?.let { edits.shownAngle(it.angle) } ?: 0f
        var pan = Offset.Zero
        var zoom = 1f
        var turn = 0f
        var changed = false
        var twoFingers = false

        fun show() {
            val text = target ?: return
            changed = true
            val place = Offset((center.x + pan.x).coerceIn(viewport.left, viewport.right), (center.y + pan.y).coerceIn(viewport.top, viewport.bottom))
            val size = state.toSource((state.toDp(text.size) * zoom).coerceIn(TextSizes.start, TextSizes.endInclusive))
            state.live = edits.with(text.copy(center = geometry.sourcePoint(place.x, place.y, viewport), size = size,
                angle = if (turn == 0f) text.angle else edits.sourceAngle(levelled(startAngle + turn))))
        }
        try {
            do {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }
                val pressed = event.changes.count { it.pressed }
                if (target == null) continue
                if (pressed >= 2) {
                    twoFingers = true
                    pan += event.calculatePan()
                    zoom *= event.calculateZoom()
                    turn += event.calculateRotation()
                    show()
                } else if (!twoFingers && hit != null) {
                    val pointer = event.changes.firstOrNull { it.id == down.id && it.pressed } ?: continue
                    val moved = pointer.position - down.position
                    if (!changed && moved.getDistance() < viewConfiguration.touchSlop) continue
                    if (byCorner) {
                        val from = down.position - center
                        val to = pointer.position - center
                        zoom = to.getDistance() / from.getDistance().coerceAtLeast(1f)
                        turn = Math.toDegrees((atan2(to.y, to.x) - atan2(from.y, from.x)).toDouble()).toFloat()
                    } else pan = moved
                    show()
                }
            } while (event.changes.any { it.pressed })
            when {
                changed -> state.settle()
                twoFingers || byCorner || ended -> Unit
                hit != null -> if (hit.id == chosen?.id) state.type(hit)
                chosen != null -> state.selectedText = 0L
                viewport.contains(down.position.x, down.position.y) -> state.startText(down.position)
            }
        } finally { state.live = null }
    }
}

/** How large a text can be on the screen, in dp. */
internal val TextSizes = 12f..150f

/** The frame of the chosen text: ✕ takes it away, the other corner makes it larger and turns it. */
private fun DrawScope.drawTextFrame(frame: TextFrame, accent: Color, onAccent: Color) {
    val outline = Path().apply {
        frame.corners.forEachIndexed { index, corner -> if (index == 0) moveTo(corner.x, corner.y) else lineTo(corner.x, corner.y) }
        close()
    }
    drawPath(outline, Color.Black.copy(alpha = .35f), style = Stroke(3.dp.toPx()))
    drawPath(outline, Color.White, style = Stroke(1.5.dp.toPx()))
    fun button(at: Offset, fill: Color, mark: Color, vararg lines: Pair<Offset, Offset>) {
        drawCircle(fill, 13.dp.toPx(), at)
        drawCircle(Color.Black.copy(alpha = .25f), 13.dp.toPx(), at, style = Stroke(1.dp.toPx()))
        lines.forEach { (from, to) -> drawLine(mark, at + from * density, at + to * density, 2.dp.toPx(), StrokeCap.Round) }
    }
    button(frame.removeButton(size, 15.dp.toPx()), Color.White, Color(0xFF1E2B23), Offset(-4f, -4f) to Offset(4f, 4f), Offset(4f, -4f) to Offset(-4f, 4f))
    button(frame.sizeButton(size, 15.dp.toPx()), accent, onAccent, Offset(-5f, -5f) to Offset(5f, 5f), Offset(-5f, -5f) to Offset(-5f, -1f),
        Offset(-5f, -5f) to Offset(-1f, -5f), Offset(5f, 5f) to Offset(5f, 1f), Offset(5f, 5f) to Offset(1f, 5f))
}

/** Darkens everything outside the crop and draws its frame, a rule-of-thirds grid and the corner handles. */
private fun DrawScope.drawCropFrame(left: Float, top: Float, width: Float, height: Float, crop: CropRect, density: Float) {
    val l = left + crop.left * width
    val t = top + crop.top * height
    val r = left + crop.right * width
    val b = top + crop.bottom * height
    val shade = Color.Black.copy(alpha = .55f)
    drawRect(shade, Offset(left, top), Size(width, t - top))
    drawRect(shade, Offset(left, b), Size(width, top + height - b))
    drawRect(shade, Offset(left, t), Size(l - left, b - t))
    drawRect(shade, Offset(r, t), Size(left + width - r, b - t))
    val grid = Color.White.copy(alpha = .45f)
    for (i in 1..2) {
        val x = l + (r - l) * i / 3f
        val y = t + (b - t) * i / 3f
        drawLine(grid, Offset(x, t), Offset(x, b), strokeWidth = density)
        drawLine(grid, Offset(l, y), Offset(r, y), strokeWidth = density)
    }
    drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(width = 1.5f * density))
    val arm = min(22f * density, min(r - l, b - t) / 3f)
    val thick = 4f * density
    listOf(Offset(l, t) to Offset(1f, 1f), Offset(r, t) to Offset(-1f, 1f), Offset(l, b) to Offset(1f, -1f), Offset(r, b) to Offset(-1f, -1f)).forEach { (corner, inward) ->
        drawLine(Color.White, corner, corner + Offset(arm * inward.x, 0f), strokeWidth = thick)
        drawLine(Color.White, corner, corner + Offset(0f, arm * inward.y), strokeWidth = thick)
    }
}
