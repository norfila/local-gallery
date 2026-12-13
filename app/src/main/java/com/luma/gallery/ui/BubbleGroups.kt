package com.luma.gallery.ui

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

/** The closest zoom step at which photos still share a bubble; closer in, every photo has its own. */
internal const val BubbleMaxLevel = 18

/** How close two places lie, in dp on the map at a whole zoom step, to share a bubble. */
private const val BubbleReach = 56.0

/** The side of the whole world at zoom 0, in dp. */
private const val WorldSide = 512.0

/**
 * The bubbles of one zoom step. Places are on the square world map: [x] from 0 at its left edge to 1 at its right,
 * [y] from 0 at its top to 1 at its bottom. [count] is the number of photos in a bubble, [photo] one of them (the
 * only one where the count is 1), and [parent] the bubble it belongs to one zoom step further out (-1 at step 0).
 */
internal class BubbleLevel(val x: DoubleArray, val y: DoubleArray, val count: IntArray, val photo: IntArray) {
    val parent = IntArray(count.size) { -1 }
    val size: Int get() = count.size
}

/**
 * Which photos share a bubble on the map, for every zoom step. The map itself could do the grouping, but it would not
 * say which bubble a bubble came from, and the app needs that to show them splitting and merging (see [BubbleMotion]).
 * The rule follows the one the map library uses (its "supercluster"), with the same reach, so the bubbles should be
 * where they were with it; the two have not been compared bubble by bubble. Going from the closest step outwards, a
 * bubble takes in every bubble within reach of it that is still free, and the new bubble sits at their middle, each
 * weighed by its photos.
 */
internal class BubbleGroups private constructor(private val levels: Array<BubbleLevel>) {
    /** The bubbles at zoom step [level]; past [BubbleMaxLevel], every photo by itself. */
    fun level(level: Int): BubbleLevel = levels[level.coerceIn(0, levels.lastIndex)]

    /** The photos of a bubble, as their places in the list the groups were made from, in that list's order. */
    fun photos(level: Int, bubble: Int): List<Int> {
        val step = level.coerceIn(0, levels.lastIndex)
        val at = levels[step]
        if (bubble !in 0 until at.size) return emptyList()
        if (at.count[bubble] == 1) return listOf(at.photo[bubble])
        val photos = ArrayList<Int>(at.count[bubble])
        for (photo in 0 until levels.last().size) {
            var index = photo
            for (finer in levels.lastIndex downTo step + 1) index = levels[finer].parent[index]
            if (index == bubble) photos += photo
        }
        return photos
    }

    companion object {
        fun of(longitudes: DoubleArray, latitudes: DoubleArray): BubbleGroups {
            val photos = longitudes.size
            var level = BubbleLevel(DoubleArray(photos) { worldX(longitudes[it]) }, DoubleArray(photos) { worldY(latitudes[it]) },
                IntArray(photos) { 1 }, IntArray(photos) { it })
            val levels = arrayOfNulls<BubbleLevel>(BubbleMaxLevel + 2)
            levels[BubbleMaxLevel + 1] = level
            for (step in BubbleMaxLevel downTo 0) {
                level = merged(level, step)
                levels[step] = level
            }
            return BubbleGroups(levels.requireNoNulls())
        }

        /** The bubbles of zoom step [step], made from those one step closer in, [finer], whose parents it fills in. */
        private fun merged(finer: BubbleLevel, step: Int): BubbleLevel {
            val reach = BubbleReach / (WorldSide * (1L shl step))
            val size = finer.size
            // Every bubble in a square as wide as the reach: those within reach of one are in its square or the ones around.
            val first = HashMap<Long, Int>(size * 2)
            val next = IntArray(size)
            fun square(x: Double, y: Double, right: Int = 0, down: Int = 0): Long =
                ((floor(x / reach).toLong() + right) shl 32) xor ((floor(y / reach).toLong() + down) and 0xFFFFFFFFL)
            for (index in size - 1 downTo 0) {
                val key = square(finer.x[index], finer.y[index])
                next[index] = first[key] ?: -1
                first[key] = index
            }
            val taken = BooleanArray(size)
            val x = DoubleArray(size)
            val y = DoubleArray(size)
            val count = IntArray(size)
            val photo = IntArray(size)
            var made = 0
            for (index in 0 until size) {
                if (taken[index]) continue
                taken[index] = true
                val own = finer.count[index]
                var total = own
                var sumX = finer.x[index] * own
                var sumY = finer.y[index] * own
                for (right in -1..1) for (down in -1..1) {
                    var other = first[square(finer.x[index], finer.y[index], right, down)] ?: -1
                    while (other >= 0) {
                        if (!taken[other]) {
                            val dx = finer.x[other] - finer.x[index]
                            val dy = finer.y[other] - finer.y[index]
                            if (dx * dx + dy * dy <= reach * reach) {
                                taken[other] = true
                                finer.parent[other] = made
                                total += finer.count[other]
                                sumX += finer.x[other] * finer.count[other]
                                sumY += finer.y[other] * finer.count[other]
                            }
                        }
                        other = next[other]
                    }
                }
                finer.parent[index] = made
                // A bubble that took in no other stays exactly where it was.
                x[made] = if (total == own) finer.x[index] else sumX / total
                y[made] = if (total == own) finer.y[index] else sumY / total
                count[made] = total
                photo[made] = finer.photo[index]
                made++
            }
            return BubbleLevel(x.copyOf(made), y.copyOf(made), count.copyOf(made), photo.copyOf(made))
        }
    }
}

/** A part of the square world map (see [BubbleLevel]), from its [west] and [north] edges to its [east] and [south] ones. */
internal class WorldPart(val west: Double, val north: Double, val east: Double, val south: Double) {
    fun holds(x: Double, y: Double): Boolean = x >= west && x <= east && y >= north && y <= south

    fun holds(part: WorldPart): Boolean = part.west >= west && part.east <= east && part.north >= north && part.south <= south

    /** With [views] times its own width and height more on every side. */
    fun grown(views: Double): WorldPart {
        val wider = (east - west) * views
        val higher = (south - north) * views
        return WorldPart(west - wider, north - higher, east + wider, south + higher)
    }

    companion object {
        val Whole = WorldPart(Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)
    }
}

/** The zoom step whose bubbles show at the map's [zoom]: they change at every whole number. */
internal fun bubbleLevelAt(zoom: Double): Int = floor(zoom).toInt().coerceIn(0, BubbleMaxLevel + 1)

/** A bubble's number: from a thousand on, shortened as the map library shortens it (1.2k, 12k). */
internal fun bubbleLabel(count: Int): String = when {
    count >= 10_000 -> "${(count / 1_000.0).roundToInt()}k"
    count >= 1_000 -> (count / 100.0).roundToInt().let { tenths -> if (tenths % 10 == 0) "${tenths / 10}k" else "${tenths / 10}.${tenths % 10}k" }
    else -> count.toString()
}

internal fun worldX(longitude: Double): Double = longitude / 360.0 + .5

internal fun worldY(latitude: Double): Double {
    val sine = sin(latitude * PI / 180.0)
    return (.5 - .25 * ln((1 + sine) / (1 - sine)) / PI).coerceIn(0.0, 1.0)
}

internal fun longitudeAt(x: Double): Double = (x - .5) * 360.0

internal fun latitudeAt(y: Double): Double = 360.0 / PI * atan(exp((.5 - y) * 2 * PI)) - 90.0
