package com.luma.gallery.video

/** The shortest video a cut can leave, in milliseconds. */
internal const val SHORTEST_CUT = 1_000L

/** The part of a video that stays, in milliseconds from its beginning. */
internal data class VideoCut(val start: Long, val end: Long) {
    val length: Long get() = end - start

    /** One of the two ends at [to], as far as the video of [duration] and the other end let it. */
    fun moved(side: CutSide, to: Long, duration: Long): VideoCut = when (side) {
        CutSide.START -> copy(start = to.coerceIn(0, (end - SHORTEST_CUT).coerceAtLeast(0)))
        CutSide.END -> copy(end = to.coerceIn((start + SHORTEST_CUT).coerceAtMost(duration), duration))
    }

    fun at(side: CutSide): Long = if (side == CutSide.START) start else end
}

internal enum class CutSide { START, END }
