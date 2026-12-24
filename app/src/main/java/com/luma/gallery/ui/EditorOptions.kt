package com.luma.gallery.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeviceThermostat
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LineWeight
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.RotateLeft
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.ScreenRotationAlt
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luma.gallery.R
import com.luma.gallery.image.Adjustment
import com.luma.gallery.image.CropRatio
import com.luma.gallery.image.CropRect
import com.luma.gallery.image.EditGeometry
import com.luma.gallery.image.HideKind
import com.luma.gallery.image.InkKind
import com.luma.gallery.image.PhotoAdjust
import com.luma.gallery.image.PhotoEdits
import com.luma.gallery.image.PhotoLook
import com.luma.gallery.image.centeredCrop
import com.luma.gallery.image.drawPhotoEdits
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

internal class EditorColor(@StringRes val nameRes: Int, val value: Int)

/** The colours for drawing and writing. */
internal val EditorColors = listOf(
    EditorColor(R.string.ink_white, 0xFFFFFFFF.toInt()), EditorColor(R.string.ink_black, 0xFF151515.toInt()), EditorColor(R.string.ink_red, 0xFFF44336.toInt()),
    EditorColor(R.string.ink_orange, 0xFFFFB300.toInt()), EditorColor(R.string.ink_green, 0xFF43A047.toInt()), EditorColor(R.string.ink_blue, 0xFF1E88E5.toInt()),
    EditorColor(R.string.ink_pink, 0xFFE040FB.toInt()))

/** The options of the chosen tool: two rows below the photo, or with [sideways] a column beside it. */
@Composable
internal fun ColumnScope.EditorOptions(state: EditorState, sideways: Boolean) {
    when (state.tool) {
        EditorTool.CROP -> CropOptions(state, sideways)
        EditorTool.ADJUST -> AdjustOptions(state, sideways)
        EditorTool.FILTERS -> FilterOptions(state, sideways)
        EditorTool.DRAW -> DrawOptions(state, sideways)
        EditorTool.TEXT -> TextOptions(state, sideways)
        EditorTool.HIDE -> HideOptions(state, sideways)
    }
}

@Composable
private fun CropOptions(state: EditorState, sideways: Boolean) {
    val edits = state.edits
    val enabled = !state.busy && state.bitmap != null
    val whole = state.geometry(edits) ?: return
    fun lock(ratio: CropRatio) {
        // Locking a shape starts from the largest centred crop; Free keeps the current one.
        val crop = if (ratio == CropRatio.FREE) edits.crop
            else centeredCrop(ratio.pixelRatio(whole.rotatedWidth, whole.rotatedHeight), whole.rotatedWidth, whole.rotatedHeight)
        state.change(edits.copy(ratio = ratio, crop = crop))
    }
    if (state.shapesOpen) OptionRow(sideways) {
        IconButton(onClick = { state.shapesOpen = false }, modifier = Modifier.testTag("editor-shapes-close")) {
            Icon(Icons.Outlined.ChevronLeft, stringResource(R.string.editor_back))
        }
        // One of 4:3 and 3:4 is offered, the one that lies or stands as the chosen shape or else the photo does.
        val upright = when (edits.ratio) {
            CropRatio.THREE_FOUR, CropRatio.TALL -> true
            CropRatio.FOUR_THREE, CropRatio.WIDE -> false
            else -> whole.rotatedHeight > whole.rotatedWidth
        }
        val swap = stringResource(R.string.editor_swap)
        listOf(CropRatio.FREE, CropRatio.ORIGINAL, CropRatio.SQUARE, if (upright) CropRatio.THREE_FOUR else CropRatio.FOUR_THREE, if (upright) CropRatio.TALL else CropRatio.WIDE).forEach { ratio ->
            val chosen = edits.ratio == ratio
            val swaps = chosen && ratio.turned != ratio
            FilterChip(selected = chosen, onClick = { lock(if (swaps) ratio.turned else ratio) }, label = { Text(stringResource(ratio.labelRes)) }, enabled = enabled,
                trailingIcon = if (swaps) ({ Icon(Icons.Outlined.ScreenRotationAlt, swap, Modifier.size(16.dp)) }) else null,
                modifier = Modifier.testTag("editor-ratio-${ratio.name}"))
        }
    } else OptionRow(sideways, end = { ResetButton(state, edits.copy(quarterTurns = 0, mirrored = false, crop = CropRect(), ratio = CropRatio.FREE)) }) {
        IconButton(onClick = { state.change(edits.turned(clockwise = false)) }, enabled = enabled, modifier = Modifier.testTag("editor-rotate-left")) {
            Icon(Icons.Outlined.RotateLeft, stringResource(R.string.editor_rotate_left))
        }
        IconButton(onClick = { state.change(edits.turned()) }, enabled = enabled, modifier = Modifier.testTag("editor-rotate")) {
            Icon(Icons.Outlined.RotateRight, stringResource(R.string.editor_rotate))
        }
        IconButton(onClick = { state.change(edits.flipped()) }, enabled = enabled, modifier = Modifier.testTag("editor-mirror")) {
            Icon(Icons.Outlined.Flip, stringResource(R.string.editor_mirror))
        }
        val locked = edits.ratio != CropRatio.FREE
        FilterChip(selected = locked, onClick = { state.shapesOpen = true }, enabled = enabled,
            label = { Text(stringResource(if (locked) edits.ratio.labelRes else R.string.editor_shape)) },
            trailingIcon = { Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp)) }, modifier = Modifier.testTag("editor-shapes"))
    }
}

@Composable
private fun AdjustOptions(state: EditorState, sideways: Boolean) {
    val chosen = state.adjustment
    val adjust = state.shown.adjust
    SliderRow(stringResource(chosen.labelRes), chosen.of(adjust), -100..100, sideways, !state.busy,
        // Zero is easy to hit again.
        onChange = { state.live = state.edits.copy(adjust = chosen.set(state.edits.adjust, if (abs(it) <= 3) 0 else it)) }, onDone = state::settle)
    OptionRow(sideways, spacing = 0, end = { ResetButton(state, state.edits.copy(adjust = PhotoAdjust())) }) {
        Adjustment.entries.forEach { adjustment ->
            val value = adjustment.of(adjust)
            val selected = adjustment == chosen
            val colors = MaterialTheme.colorScheme
            val touches = remember { MutableInteractionSource() }
            Column(Modifier.width(if (sideways) 66.dp else 68.dp)
                .selectable(selected, touches, indication = null, enabled = !state.busy, role = Role.RadioButton) { state.adjustment = adjustment }
                .semantics { stateDescription = "$value" }.testTag("editor-adjust-${adjustment.name}").padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(40.dp, 32.dp)) {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(if (selected) colors.primaryContainer else Color.Transparent).indication(touches, ripple()), contentAlignment = Alignment.Center) {
                        Icon(adjustment.icon, null, Modifier.size(22.dp), tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
                    }
                    // Outside the pill's clip, which would cut it off; the ring keeps it apart from the sign.
                    if (value != 0) Box(Modifier.align(Alignment.TopEnd).padding(end = 1.dp).size(11.dp).background(colors.background, CircleShape).padding(2.dp).background(colors.primary, CircleShape))
                }
                SmallLabel(stringResource(adjustment.labelRes), selected)
            }
        }
    }
}

private val Adjustment.icon: ImageVector get() = when (this) {
    Adjustment.BRIGHTNESS -> Icons.Outlined.LightMode
    Adjustment.CONTRAST -> Icons.Outlined.Contrast
    Adjustment.SATURATION -> Icons.Outlined.InvertColors
    Adjustment.WARMTH -> Icons.Outlined.DeviceThermostat
    Adjustment.TINT -> Icons.Outlined.ColorLens
}

@Composable
private fun FilterOptions(state: EditorState, sideways: Boolean) {
    val edits = state.edits
    val none = edits.look == PhotoLook.NONE
    SliderRow(stringResource(R.string.editor_strength), state.shown.lookStrength, 0..100, sideways, !state.busy && !none,
        onChange = { state.live = edits.copy(lookStrength = it) }, onDone = state::settle)
    OptionRow(sideways, spacing = 6) {
        PhotoLook.entries.forEach { look ->
            val selected = look == edits.look
            val touches = remember { MutableInteractionSource() }
            Column(Modifier.width(62.dp)
                .selectable(selected, touches, indication = null, enabled = !state.busy, role = Role.RadioButton) { state.change(edits.copy(look = look, lookStrength = 100)) }
                .testTag("editor-look-${look.name}"), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(58.dp, 44.dp).border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
                    .padding(3.dp).clip(RoundedCornerShape(9.dp)).indication(touches, ripple())) {
                    LookPreview(state, look)
                }
                SmallLabel(stringResource(look.labelRes), selected)
            }
        }
    }
}

/** The photo as it is now, with this look, cut to fill the small box. */
@Composable
private fun LookPreview(state: EditorState, look: PhotoLook) {
    val small = state.thumbnail ?: return
    val edits = PhotoEdits(quarterTurns = state.edits.quarterTurns, mirrored = state.edits.mirrored, crop = state.edits.crop, adjust = state.edits.adjust, look = look)
    Canvas(Modifier.size(52.dp, 38.dp)) {
        val crop = EditGeometry(small.width, small.height, edits).crop
        val scale = max(size.width / crop.width(), size.height / crop.height())
        val width = crop.width() * scale
        val height = crop.height() * scale
        val left = (size.width - width) / 2f
        val top = (size.height - height) / 2f
        drawPhotoEdits(drawContext.canvas.nativeCanvas, small, edits, android.graphics.RectF(left, top, left + width, top + height))
    }
}

@Composable
private fun DrawOptions(state: EditorState, sideways: Boolean) {
    OptionRow(sideways, spacing = 2, end = { ResetButton(state, state.edits.copy(strokes = emptyList())) }) {
        InkKind.entries.forEach { kind ->
            KindButton(kind.icon, stringResource(kind.labelRes), state.ink == kind, !state.busy, "editor-ink-${kind.name}") { state.ink = kind }
        }
        KindButton(EditorIcons.Eraser, stringResource(R.string.ink_eraser), state.ink == null, !state.busy, "editor-ink-ERASER") { state.ink = null }
    }
    InkRow(state, sideways, state.inkColor, state.inkSize, 2f..24f, Icons.Outlined.LineWeight, dot = true, enabled = !state.busy && state.ink != null,
        onColor = { state.inkColor = it }, onSize = { state.inkSize = it }, onSized = {})
}

private val InkKind.icon: ImageVector get() = when (this) {
    InkKind.PEN -> Icons.Outlined.Gesture
    InkKind.MARKER -> Icons.Outlined.BorderColor
    InkKind.ARROW -> Icons.Outlined.NorthEast
    InkKind.RECTANGLE -> Icons.Outlined.CheckBoxOutlineBlank
    InkKind.CIRCLE -> Icons.Outlined.RadioButtonUnchecked
}

@Composable
private fun TextOptions(state: EditorState, sideways: Boolean) {
    OptionRow(sideways, end = { if (state.typing == null) ResetButton(state, state.edits.copy(texts = emptyList())) }) {
        Row {
            KindButton(EditorIcons.PlainText, stringResource(R.string.editor_text_plain), !state.textBoxed, !state.busy, "editor-text-plain") { state.styleText(boxed = false) }
            KindButton(EditorIcons.BoxedText, stringResource(R.string.editor_text_boxed), state.textBoxed, !state.busy, "editor-text-boxed") { state.styleText(boxed = true) }
        }
        IconButton(onClick = state::removeText, enabled = !state.busy && state.currentText != null, modifier = Modifier.testTag("editor-remove-text")) {
            Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.editor_remove_text))
        }
    }
    InkRow(state, sideways, state.textColor, state.textSize, TextSizes, Icons.Outlined.FormatSize, dot = false, enabled = !state.busy,
        onColor = { state.styleText(color = it) }, onSize = state::sizeText, onSized = state::settle)
}

@Composable
private fun HideOptions(state: EditorState, sideways: Boolean) {
    val enabled = !state.busy
    SegmentedChoice(HideKind.entries.map { Segment(it, stringResource(it.labelRes), null, "editor-hide-${it.name}") }, state.hideKind, { state.hideKind = it },
        Modifier.padding(horizontal = 12.dp), enabled, shrink = true)
    val shapes = @Composable {
        FilterChip(selected = !state.hideBrush, onClick = { state.hideBrush = false }, label = { Text(stringResource(R.string.hide_area)) }, enabled = enabled, modifier = Modifier.testTag("editor-hide-area"))
        FilterChip(selected = state.hideBrush, onClick = { state.hideBrush = true }, label = { Text(stringResource(R.string.hide_brush)) }, enabled = enabled, modifier = Modifier.testTag("editor-hide-brush"))
    }
    val size = @Composable { modifier: Modifier ->
        EditorSlider(state.hideSize, 12f..60f, stringResource(R.string.editor_size), enabled, { state.hideSize = it }, {}, modifier.padding(horizontal = 8.dp).testTag("editor-size-slider"))
    }
    val reset = @Composable { ResetButton(state, state.edits.copy(hidden = emptyList())) }
    if (sideways) {
        OptionRow(sideways = true, end = reset) { shapes() }
        if (state.hideBrush) size(Modifier.fillMaxWidth())
    } else Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        shapes()
        if (state.hideBrush) size(Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
        reset()
    }
}

/** The colours; a tap on the [sign] in front of them shows the size instead, as a [dot] as thick as the line or as a number. */
@Composable
private fun InkRow(state: EditorState, sideways: Boolean, color: Int, size: Float, range: ClosedFloatingPointRange<Float>, sign: ImageVector, dot: Boolean, enabled: Boolean,
                   onColor: (Int) -> Unit, onSize: (Float) -> Unit, onSized: () -> Unit) {
    val sizeLabel = stringResource(R.string.editor_size)
    val sizeButton = @Composable {
        KindButton(sign, sizeLabel, state.sizing, enabled, "editor-size", role = Role.Switch) { state.sizing = !state.sizing }
    }
    if (state.sizing) Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        sizeButton()
        EditorSlider(size.coerceIn(range), range, sizeLabel, enabled, onSize, onSized, Modifier.weight(1f).padding(horizontal = 8.dp).testTag("editor-size-slider"))
        if (dot) Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(size.dp).background(Color(color), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
        } else ValueLabel("${size.roundToInt()}")
    } else OptionRow(sideways, spacing = 0) {
        sizeButton()
        EditorColors.forEach { option ->
            val selected = color == option.value
            val name = stringResource(option.nameRes)
            Box(Modifier.size(46.dp, 48.dp).clip(CircleShape).alpha(if (enabled) 1f else .38f)
                .selectable(selected, enabled = enabled, role = Role.RadioButton) { onColor(option.value) }
                .semantics { contentDescription = name }.testTag("editor-color-${"%06X".format(option.value and 0xFFFFFF)}"), contentAlignment = Alignment.Center) {
                Box(Modifier.size(27.dp).background(Color(option.value), CircleShape)
                    .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape))
            }
        }
    }
}

/** One row that scrolls below an upright photo, with [end] staying at its right; beside a sideways photo it wraps instead. */
@Composable
private fun OptionRow(sideways: Boolean, spacing: Int = 8, end: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    if (sideways) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(spacing.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) { content(); end() }
    else Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.dp)) { content() }
        end()
    }
}

/** Takes back everything the tool did, as one step. Only there when the tool did something; a long press shows its name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResetButton(state: EditorState, without: PhotoEdits) {
    if (state.edits == without) return
    val label = stringResource(R.string.editor_reset)
    TooltipBox(TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above), tooltip = { PlainTooltip { Text(label) } }, state = rememberTooltipState()) {
        IconButton(onClick = { state.change(without) }, enabled = !state.busy, modifier = Modifier.testTag("editor-reset")) {
            Icon(Icons.Outlined.SettingsBackupRestore, label)
        }
    }
}

@Composable
private fun KindButton(icon: ImageVector, label: String, selected: Boolean, enabled: Boolean, tag: String, role: Role = Role.RadioButton, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(48.dp).padding(2.dp).clip(RoundedCornerShape(14.dp)).background(if (selected) colors.primaryContainer else Color.Transparent)
        .selectable(selected, enabled = enabled, role = role, onClick = onClick).semantics { contentDescription = label }.testTag(tag)
        .alpha(if (enabled) 1f else .38f), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
    }
}

@Composable
private fun SliderRow(label: String, value: Int, range: IntRange, sideways: Boolean, enabled: Boolean, onChange: (Int) -> Unit, onDone: () -> Unit) {
    val slider = @Composable { modifier: Modifier ->
        EditorSlider(value.toFloat(), range.first.toFloat()..range.last.toFloat(), label, enabled, { onChange(it.roundToInt()) }, onDone, modifier.testTag("editor-slider"))
    }
    val shownValue = if (range.first < 0 && value > 0) "+$value" else "$value"
    if (sideways) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            ValueLabel(shownValue)
        }
        slider(Modifier.fillMaxWidth())
    } else Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.widthIn(min = 78.dp), style = MaterialTheme.typography.labelLarge)
        slider(Modifier.weight(1f).padding(horizontal = 8.dp))
        ValueLabel(shownValue)
    }
}

/** One unbroken line with a round thumb. A [range] with negative values is filled from its middle, which has a small mark. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorSlider(value: Float, range: ClosedFloatingPointRange<Float>, label: String, enabled: Boolean, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val line = colors.onSurface.copy(alpha = if (enabled) .2f else .12f)
    // Not see-through, or the line would show in the thumb.
    val filled = if (enabled) colors.primary else colors.onSurface.copy(alpha = .3f).compositeOver(colors.background)
    Slider(value = value, onValueChange = onChange, onValueChangeFinished = onDone, enabled = enabled, valueRange = range,
        modifier = modifier.semantics { contentDescription = label },
        thumb = { Box(Modifier.size(20.dp).background(filled, CircleShape)) },
        track = {
            Canvas(Modifier.fillMaxWidth().height(20.dp)) {
                fun at(part: Float) = size.width * if (layoutDirection == LayoutDirection.Rtl) 1f - part else part
                val fraction = (value - range.start) / (range.endInclusive - range.start)
                val zero = if (range.start < 0f) .5f else 0f
                val middle = size.height / 2f
                drawLine(line, Offset(0f, middle), Offset(size.width, middle), 4.dp.toPx(), StrokeCap.Round)
                if (zero > 0f) drawLine(colors.onSurfaceVariant, Offset(at(zero), middle - 6.dp.toPx()), Offset(at(zero), middle + 6.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
                drawLine(filled, Offset(at(zero), middle), Offset(at(fraction), middle), 4.dp.toPx(), StrokeCap.Round)
            }
        })
}

@Composable
private fun ValueLabel(value: String) = Text(value, Modifier.widthIn(min = 36.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge)

@Composable
private fun SmallLabel(label: String, selected: Boolean) = Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, fontSize = 11.sp, letterSpacing = 0.sp,
    style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)

/** Signs Material's set does not have. */
internal object EditorIcons {
    val Eraser = line("Eraser", "M8 19L4 15A1.5 1.5 0 0 1 4 13L13 4L20 11L12 19ZM8.5 8.5L15.5 15.5M8 19H20")
    val PlainText = line("PlainText", "M6 19L12 5L18 19M8.2 14H15.8")
    val BoxedText = line("BoxedText", "M7 3H17A4 4 0 0 1 21 7V17A4 4 0 0 1 17 21H7A4 4 0 0 1 3 17V7A4 4 0 0 1 7 3ZM8 17L12 7L16 17M9.5 13.5H14.5")

    private fun line(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
}
