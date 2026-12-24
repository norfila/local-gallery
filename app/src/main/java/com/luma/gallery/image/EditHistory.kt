package com.luma.gallery.image

/** The edits as they are now, with the steps back and the steps forward again. */
internal data class EditHistory(
    val now: PhotoEdits = PhotoEdits(),
    private val before: List<PhotoEdits> = emptyList(),
    private val after: List<PhotoEdits> = emptyList(),
) {
    val canUndo: Boolean get() = before.isNotEmpty()
    val canRedo: Boolean get() = after.isNotEmpty()

    /** A new step. It ends the way forward; a change that changes nothing is no step. */
    fun change(next: PhotoEdits) = if (next == now) this else EditHistory(next, (before + now).takeLast(STEPS))
    fun undo() = if (canUndo) EditHistory(before.last(), before.dropLast(1), after + now) else this
    fun redo() = if (canRedo) EditHistory(after.last(), before + now, after.dropLast(1)) else this

    private companion object { const val STEPS = 40 }
}
