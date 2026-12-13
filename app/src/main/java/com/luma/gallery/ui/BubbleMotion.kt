package com.luma.gallery.ui

/** How long bubbles take to fly apart when one splits. */
internal const val BubbleSplitMillis = 280

/** How long bubbles take to fly together when they merge; the merged bubble's bump follows. */
internal const val BubbleMergeMillis = 220
internal const val BubbleBumpMillis = 200

/** A split bubble is gone this soon. */
private const val BubbleFadeMillis = 110f

/** A bubble on its way out of another, or into one, is this much of its size at that end of the way. */
private const val BubbleSmall = .6f

/** More bubbles than this in view change at once instead: there is no following that many. */
private const val BubbleMotionLimit = 300

/**
 * A bubble as the map draws it at one moment. [level] and [index] say whose photos a tap on it shows, [x] and [y]
 * where it is on the square world map (see [BubbleLevel]), [size] how much of its full size it has and [clear] how
 * much of it shows.
 */
internal class DrawnBubble(
    val level: Int, val index: Int, val x: Double, val y: Double, val count: Int,
    val size: Float = 1f, val clear: Float = 1f,
)

/** The bubbles of zoom step [level] at rest, those in [part] of the world. */
internal fun restingBubbles(groups: BubbleGroups, level: Int, part: WorldPart = WorldPart.Whole): List<DrawnBubble> {
    val at = groups.level(level)
    val resting = ArrayList<DrawnBubble>()
    for (index in 0 until at.size) {
        if (part.holds(at.x[index], at.y[index])) resting += DrawnBubble(level, index, at.x[index], at.y[index], at.count[index])
    }
    return resting
}

/**
 * The bubbles on their way from zoom step [from] to the next one in or out, [to], for those [inView].
 *
 * Zooming in, a bubble splits: it fades where it is, and the bubbles it held come out of its place, small at first,
 * and fly to their own, slowing as they arrive. Zooming out, bubbles merge: they fly to the place of the bubble that
 * takes them in, gaining speed and fading as they arrive, and that bubble then gives one small bump. A bubble that
 * neither splits nor merges stays as it is. The two are different on purpose: flying apart shows where the photos
 * went, and the bump shows which bubble just grew.
 */
internal class BubbleMotion(groups: BubbleGroups, private val from: Int, private val to: Int, inView: (x: Double, y: Double) -> Boolean) {
    private val splitting = to > from
    private val finerStep = maxOf(from, to)
    private val finer = groups.level(finerStep)
    private val coarser = groups.level(finerStep - 1)
    /** Bubbles of the finer step that fly, out of their parent or into it. */
    private val flying: IntArray
    /** The parents that split or take others in. */
    private val changing: IntArray
    /** Bubbles in view that stay as they are, by their place in the step shown at the end. */
    private val still: IntArray

    init {
        require(kotlin.math.abs(from - to) == 1) { "Bubbles move one zoom step at a time" }
        val flies = ArrayList<Int>()
        val stays = ArrayList<Int>()
        val changes = LinkedHashSet<Int>()
        for (index in 0 until finer.size) {
            val parent = finer.parent[index]
            if (!inView(finer.x[index], finer.y[index]) && !inView(coarser.x[parent], coarser.y[parent])) continue
            if (coarser.count[parent] == finer.count[index]) stays += if (splitting) index else parent
            else { flies += index; changes += parent }
        }
        flying = flies.toIntArray()
        changing = changes.toIntArray()
        still = stays.toIntArray()
    }

    /** False when nothing in view splits or merges, or too much does: the new bubbles then show at once. */
    val moves: Boolean get() = flying.isNotEmpty() && flying.size <= BubbleMotionLimit

    val millis: Int get() = if (splitting) BubbleSplitMillis else BubbleMergeMillis + BubbleBumpMillis

    /** The bubbles in view [elapsed] milliseconds into the motion. */
    fun at(elapsed: Float): List<DrawnBubble> {
        val drawn = ArrayList<DrawnBubble>(flying.size + changing.size + still.size)
        val shown = if (splitting) finer else coarser
        for (index in still) drawn += DrawnBubble(to, index, shown.x[index], shown.y[index], shown.count[index])
        if (splitting) {
            val way = slowingDown((elapsed / BubbleSplitMillis).coerceIn(0f, 1f))
            val fade = (elapsed / BubbleFadeMillis).coerceIn(0f, 1f)
            // The bubble that splits lies beneath the ones coming out of it and fades there. Those are clear from the
            // start: fading in over a fading bubble, the place looked washed out for a moment.
            if (fade < 1f) for (parent in changing) {
                drawn += DrawnBubble(from, parent, coarser.x[parent], coarser.y[parent], coarser.count[parent], clear = 1f - fade)
            }
            for (index in flying) {
                val parent = finer.parent[index]
                drawn += DrawnBubble(to, index, between(coarser.x[parent], finer.x[index], way), between(coarser.y[parent], finer.y[index], way),
                    finer.count[index], size = BubbleSmall + (1f - BubbleSmall) * way)
            }
        } else {
            val time = (elapsed / BubbleMergeMillis).coerceIn(0f, 1f)
            val way = time * time
            // Over the last stretch of the way the flying bubbles fade and the one taking them in shows.
            val arriving = ((time - .7f) / .3f).coerceIn(0f, 1f)
            if (arriving < 1f) for (index in flying) {
                val parent = finer.parent[index]
                // A tap on a bubble under way shows the photos of the bubble it is joining.
                drawn += DrawnBubble(to, parent, between(finer.x[index], coarser.x[parent], way), between(finer.y[index], coarser.y[parent], way),
                    finer.count[index], size = 1f - (1f - BubbleSmall) * way, clear = 1f - arriving)
            }
            if (arriving > 0f) {
                val size = bump(((elapsed - BubbleMergeMillis) / BubbleBumpMillis).coerceIn(0f, 1f))
                // Clear twice as soon as the arriving ones fade, so the place never looks washed out between them.
                val clear = (arriving * 2f).coerceAtMost(1f)
                for (parent in changing) {
                    drawn += DrawnBubble(to, parent, coarser.x[parent], coarser.y[parent], coarser.count[parent], size = size, clear = clear)
                }
            }
        }
        return drawn
    }
}

private fun between(start: Double, end: Double, way: Float): Double = start + (end - start) * way

/** Fast at first, then slowing to a stop. */
private fun slowingDown(time: Float): Float = 1f - (1f - time) * (1f - time) * (1f - time)

private fun easing(time: Float): Float = time * time * (3f - 2f * time)

/** A little small, then a little over full size, then full size. */
internal fun bump(time: Float): Float =
    if (time < .4f) .9f + .24f * slowingDown(time / .4f) else 1.14f - .14f * easing((time - .4f) / .6f)
