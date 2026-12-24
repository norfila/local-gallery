package com.luma.gallery.ui

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import com.luma.gallery.image.Adjustment
import com.luma.gallery.image.CoarsePhoto
import com.luma.gallery.image.CropRect
import com.luma.gallery.image.EditGeometry
import com.luma.gallery.image.EditHistory
import com.luma.gallery.image.HideKind
import com.luma.gallery.image.InkKind
import com.luma.gallery.image.PhotoEdits
import com.luma.gallery.image.PhotoText
import com.luma.gallery.image.sourceAngle
import kotlin.math.min

internal enum class EditorTool { CROP, ADJUST, FILTERS, DRAW, TEXT, HIDE }

/** A text while it is being typed; it becomes a step of the history when the typing ends. */
internal data class Typing(val text: PhotoText, val isNew: Boolean, val field: TextFieldValue)

/** Everything the editing window remembers about one photo. */
@Stable
internal class EditorState {
    var bitmap by mutableStateOf<Bitmap?>(null)
    /** The photo at a small size, for the previews of the filters. */
    var thumbnail by mutableStateOf<Bitmap?>(null)
    /** What hidden parts are filled with. */
    var coarse by mutableStateOf<CoarsePhoto?>(null)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var history by mutableStateOf(EditHistory(PhotoEdits()))
        private set
    /** What a finger is just doing; it becomes one step when the finger lifts. */
    var live by mutableStateOf<PhotoEdits?>(null)
    val edits: PhotoEdits get() = history.now
    val shown: PhotoEdits get() = live ?: edits
    val isEdited: Boolean get() = edits != PhotoEdits() || typing?.text?.text?.isNotBlank() == true
    /** True while the original is shown for comparison. */
    var comparing by mutableStateOf(false)

    var tool by mutableStateOf(EditorTool.CROP)
        private set
    var shapesOpen by mutableStateOf(false)
    var adjustment by mutableStateOf(Adjustment.BRIGHTNESS)
    /** Null is the eraser. */
    var ink by mutableStateOf<InkKind?>(InkKind.PEN)
    var inkColor by mutableIntStateOf(EditorColors[2].value)
    var inkSize by mutableFloatStateOf(6f)
    /** The row of colours shows the size instead. */
    var sizing by mutableStateOf(false)

    var hideKind by mutableStateOf(HideKind.COVER)
    /** Hide by painting instead of by pulling up an area. */
    var hideBrush by mutableStateOf(false)
    var hideSize by mutableFloatStateOf(26f)

    var selectedText by mutableLongStateOf(0L)
    var typing by mutableStateOf<Typing?>(null)
        private set
    private var newColor by mutableIntStateOf(EditorColors[0].value)
    private var newBoxed by mutableStateOf(false)
    private var newSize by mutableFloatStateOf(30f)
    /** The text whose colour and size the options show: the one being typed, else the chosen one. */
    val currentText: PhotoText? get() = typing?.text ?: shown.texts.find { it.id == selectedText }
    val textColor: Int get() = currentText?.color ?: newColor
    val textBoxed: Boolean get() = currentText?.boxed ?: newBoxed

    /** The place for the photo, in pixels, and how many pixels a dp has there. */
    var stage by mutableStateOf(IntSize.Zero)
    var density by mutableFloatStateOf(1f)

    fun change(next: PhotoEdits) {
        live = null
        if (next == edits) return
        history = history.change(next)
        error = null
    }

    /** The finger has lifted: what it did becomes a step. */
    fun settle() { live?.let(::change) }

    fun undo() { live = null; history = history.undo(); error = null }
    fun redo() { live = null; history = history.redo(); error = null }

    fun open(next: EditorTool) {
        endTyping()
        tool = next
        selectedText = 0L
        shapesOpen = false
        sizing = false
    }

    /** Crop shows the whole photo, so the frame can grow back over parts that are cropped away. */
    fun onStage(edits: PhotoEdits): PhotoEdits = if (tool == EditorTool.CROP) edits.copy(crop = CropRect()) else edits
    fun geometry(edits: PhotoEdits): EditGeometry? = bitmap?.let { EditGeometry(it.width, it.height, edits) }
    fun viewport(geometry: EditGeometry): RectF = geometry.viewport(stage.width.toFloat(), stage.height.toFloat())

    /** Pixels on the screen for a size of 1, the source's shorter side. */
    private fun unit(): Float {
        val geometry = geometry(edits) ?: return 1f
        return viewport(geometry).width() / geometry.crop.width() * min(geometry.width, geometry.height)
    }

    /** A thickness or size in dp on the screen, as the edits keep it. */
    fun toSource(dp: Float): Float = dp * density / unit()
    fun toDp(size: Float): Float = size * unit() / density
    val textSize: Float get() = currentText?.let { toDp(it.size) } ?: newSize

    fun startText(at: Offset? = null) {
        endTyping()
        val geometry = geometry(edits) ?: return
        val viewport = viewport(geometry)
        val place = at ?: Offset(viewport.centerX(), viewport.centerY())
        val text = PhotoText(id = (edits.texts.maxOfOrNull { it.id } ?: 0L) + 1, text = "", color = newColor, boxed = newBoxed, size = toSource(newSize),
            wrap = (viewport.width() * .84f / (newSize * density)).coerceAtLeast(4f),
            center = geometry.sourcePoint(place.x, place.y, viewport), angle = edits.sourceAngle(0f))
        selectedText = text.id
        typing = Typing(text, isNew = true, TextFieldValue())
    }

    fun type(text: PhotoText) {
        selectedText = text.id
        typing = Typing(text, isNew = false, TextFieldValue(text.text, TextRange(text.text.length)))
    }

    fun typed(field: TextFieldValue) {
        val now = typing ?: return
        val kept = if (field.text.length > TEXT_LIMIT) now.field else field
        typing = now.copy(text = now.text.copy(text = kept.text), field = kept)
    }

    /** Keeps what was typed. A text left empty is taken away. */
    fun endTyping(keep: Boolean = true) {
        val (typed, isNew) = typing ?: return
        typing = null
        val text = typed.copy(text = typed.text.trim())
        when {
            isNew && (!keep || text.text.isEmpty()) -> selectedText = 0L
            !keep -> Unit
            isNew -> change(edits.copy(texts = edits.texts + text))
            text.text.isEmpty() -> { selectedText = 0L; change(edits.copy(texts = edits.texts.filter { it.id != text.id })) }
            else -> change(edits.with(text))
        }
    }

    /** Colour, background and size go to the current text and are kept for the next one. */
    fun styleText(color: Int = textColor, boxed: Boolean = textBoxed) {
        newColor = color
        newBoxed = boxed
        val now = typing
        if (now != null) typing = now.copy(text = now.text.copy(color = color, boxed = boxed))
        else currentText?.let { change(edits.with(it.copy(color = color, boxed = boxed))) }
    }

    fun sizeText(dp: Float) {
        newSize = dp
        val now = typing
        if (now != null) typing = now.copy(text = now.text.copy(size = toSource(dp)))
        else currentText?.let { live = edits.with(it.copy(size = toSource(dp))) }
    }

    fun removeText() {
        val id = currentText?.id ?: return
        endTyping(keep = false)
        selectedText = 0L
        change(edits.copy(texts = edits.texts.filter { it.id != id }))
    }

    private companion object { const val TEXT_LIMIT = 200 }
}

internal fun PhotoEdits.with(text: PhotoText) = copy(texts = texts.map { if (it.id == text.id) text else it })
