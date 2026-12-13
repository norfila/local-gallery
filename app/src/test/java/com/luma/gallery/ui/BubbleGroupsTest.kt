package com.luma.gallery.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which photos share a bubble on the map at each zoom step, and how bubbles move when one splits or several merge. */
class BubbleGroupsTest {
    // Two photos some 70 m apart in Berlin, a third in Potsdam and one alone in Lisbon.
    private val longitudes = doubleArrayOf(13.4050, 13.4060, 13.0645, -9.1393)
    private val latitudes = doubleArrayOf(52.5200, 52.5200, 52.3906, 38.7223)
    private val groups = BubbleGroups.of(longitudes, latitudes)
    private val everywhere = { _: Double, _: Double -> true }

    /** The first zoom step, coming from far out, at which the bubbles are more than at the step before. */
    private fun firstSplit(from: Int = 0): Int = (from + 1..BubbleMaxLevel + 1).first { groups.level(it).size > groups.level(it - 1).size }

    @Test fun everyPhotoIsInOneBubbleAtEveryZoomStep() {
        for (step in 0..BubbleMaxLevel + 1) {
            val level = groups.level(step)
            assertEquals("photos at step $step", 4, level.count.sum())
            val photos = (0 until level.size).flatMap { groups.photos(step, it) }
            assertEquals("each photo once at step $step", listOf(0, 1, 2, 3), photos.sorted())
            for (bubble in 0 until level.size) assertEquals(level.count[bubble], groups.photos(step, bubble).size)
        }
    }

    @Test fun farOutPhotosShareABubbleAndCloseInEachHasItsOwn() {
        assertEquals("The whole world: Berlin, Potsdam and Lisbon are one bubble", 1, groups.level(0).size)
        assertEquals(4, groups.level(BubbleMaxLevel + 1).size)
        // Central Europe apart from Lisbon first, then Potsdam from Berlin, last the two photos 70 m apart.
        val steps = (1..BubbleMaxLevel + 1).filter { groups.level(it).size > groups.level(it - 1).size }
        assertEquals(3, steps.size)
        assertEquals(listOf(0, 1, 2), groups.photos(steps[0], groups.level(steps[0]).count.indexOf(3)))
        assertTrue("70 m apart is one bubble until zoomed in closely: split at step ${steps[2]}", steps[2] >= 15)
    }

    @Test fun aBubbleSitsAtTheMiddleOfItsPhotosAndALoneOneStaysPut() {
        val split = firstSplit()
        val before = groups.level(split - 1)
        assertEquals(1, before.size)
        assertEquals("weighed by photos", (0..3).sumOf { worldX(longitudes[it]) } / 4, before.x[0], 1e-12)
        // Lisbon alone: the same place at every step once it has its own bubble.
        for (step in split..BubbleMaxLevel + 1) {
            val level = groups.level(step)
            val lisbon = (0 until level.size).single { groups.photos(step, it) == listOf(3) }
            assertEquals(worldX(longitudes[3]), level.x[lisbon], 0.0)
            assertEquals(worldY(latitudes[3]), level.y[lisbon], 0.0)
        }
    }

    @Test fun placesOnTheWorldMapAndBackAreTheSame() {
        assertEquals(13.405, longitudeAt(worldX(13.405)), 1e-9)
        assertEquals(52.52, latitudeAt(worldY(52.52)), 1e-9)
        assertEquals(-33.87, latitudeAt(worldY(-33.87)), 1e-9)
        assertEquals(.5, worldX(0.0), 0.0)
        assertEquals(.5, worldY(0.0), 1e-12)
    }

    @Test fun bubblesChangeAtWholeZoomNumbersAndLongNumbersAreShortened() {
        assertEquals(11, bubbleLevelAt(11.99))
        assertEquals(12, bubbleLevelAt(12.0))
        assertEquals(0, bubbleLevelAt(-.4))
        assertEquals(BubbleMaxLevel + 1, bubbleLevelAt(21.5))
        assertEquals("1", bubbleLabel(1))
        assertEquals("999", bubbleLabel(999))
        assertEquals("1.2k", bubbleLabel(1_234))
        assertEquals("2k", bubbleLabel(2_000))
        assertEquals("12k", bubbleLabel(12_345))
    }

    @Test fun splittingBubblesFlyOutOfTheirParentsPlaceToTheirOwn() {
        val to = firstSplit()
        val motion = BubbleMotion(groups, to - 1, to, everywhere)
        assertTrue(motion.moves)
        assertEquals(BubbleSplitMillis, motion.millis)
        val parent = groups.level(to - 1)
        val start = motion.at(0f)
        // At the start the bubble that splits is all there, with the new ones small on top of it, in its place.
        val splitting = start.first()
        assertEquals(to - 1, splitting.level)
        assertEquals(1f, splitting.clear, 0f)
        assertEquals(4, splitting.count)
        val leaving = start.filter { it.level == to }
        assertEquals(2, leaving.size)
        leaving.forEach {
            assertEquals(1f, it.clear, 0f)
            assertEquals(parent.x[0], it.x, 0.0)
            assertEquals(parent.y[0], it.y, 0.0)
            assertTrue(it.size < 1f)
        }
        // The bubble that split fades beneath them and is soon gone.
        assertTrue(motion.at(50f).first().clear < 1f)
        assertTrue(motion.at(150f).none { it.level == to - 1 })
        // Halfway they are under way, more than half of it: they slow down as they arrive.
        val level = groups.level(to)
        motion.at(BubbleSplitMillis / 2f).filter { it.level == to }.forEach {
            val whole = level.x[it.index] - parent.x[0]
            assertTrue((it.x - parent.x[0]) / whole > .5 && (it.x - parent.x[0]) / whole < 1.0)
        }
        // At the end only the new bubbles, in place and at full size.
        val end = motion.at(BubbleSplitMillis.toFloat())
        assertEquals(2, end.size)
        end.forEach {
            assertEquals(to, it.level)
            assertEquals(level.x[it.index], it.x, 0.0)
            assertEquals(1f, it.size, 0f)
            assertEquals(1f, it.clear, 0f)
            assertEquals(level.count[it.index], it.count)
        }
    }

    @Test fun mergingBubblesFlyTogetherAndTheMergedOneGivesABump() {
        val from = firstSplit()
        val motion = BubbleMotion(groups, from, from - 1, everywhere)
        assertTrue(motion.moves)
        assertEquals(BubbleMergeMillis + BubbleBumpMillis, motion.millis)
        val level = groups.level(from)
        val merged = groups.level(from - 1)
        // At the start nothing has changed to the eye: the bubbles are where they were, and a tap on one already
        // shows the photos of the bubble it is joining.
        val start = motion.at(0f)
        assertEquals(level.size, start.size)
        assertEquals((0 until level.size).map { level.x[it] }.sorted(), start.map { it.x }.sorted())
        start.forEach {
            assertEquals(1f, it.clear, 0f)
            assertEquals(1f, it.size, 0f)
            assertEquals(from - 1, it.level)
            assertEquals(0, it.index)
        }
        // Once they have arrived, only the merged bubble is left, first a little over its size, then at it.
        val arrived = motion.at(BubbleMergeMillis.toFloat())
        assertEquals(1, arrived.size)
        assertEquals(merged.x[0], arrived[0].x, 0.0)
        assertEquals(4, arrived[0].count)
        assertTrue(motion.at(BubbleMergeMillis + BubbleBumpMillis * .4f).single().size > 1.1f)
        assertEquals(1f, motion.at(motion.millis.toFloat()).single().size, 1e-6f)
    }

    @Test fun whatDoesNotSplitOrMergeStaysAsItIs() {
        // The step after Lisbon left: Lisbon's bubble is the same before and after the next split.
        val second = firstSplit(firstSplit())
        val motion = BubbleMotion(groups, second - 1, second, everywhere)
        val level = groups.level(second)
        val lisbon = (0 until level.size).single { groups.photos(second, it) == listOf(3) }
        for (elapsed in listOf(0f, 100f, 280f)) {
            val still = motion.at(elapsed).single { it.level == second && it.index == lisbon }
            assertEquals(level.x[lisbon], still.x, 0.0)
            assertEquals(1f, still.size, 0f)
            assertEquals(1f, still.clear, 0f)
        }
        // Nothing in view changes: no motion at all. Neither between two steps with the same bubbles.
        assertFalse(BubbleMotion(groups, second - 1, second) { _, _ -> false }.moves)
        val same = (1..BubbleMaxLevel + 1).first { groups.level(it).size == groups.level(it - 1).size }
        assertFalse(BubbleMotion(groups, same - 1, same, everywhere).moves)
    }

    @Test fun theMapIsHandedTheBubblesAroundTheViewOnly() {
        val step = BubbleMaxLevel + 1
        val berlin = WorldPart(worldX(13.3), worldY(52.6), worldX(13.5), worldY(52.4))
        assertEquals(listOf(0, 1), restingBubbles(groups, step, berlin).map { it.index })
        assertEquals(4, restingBubbles(groups, step).size)
        // Two views further on every side takes in Potsdam, a third of a degree to the west, but not Lisbon.
        assertEquals(listOf(0, 1, 2), restingBubbles(groups, step, berlin.grown(2.0)).map { it.index })
        assertTrue(berlin.grown(1.0).holds(berlin))
        assertFalse(berlin.holds(berlin.grown(1.0)))
        assertTrue(WorldPart.Whole.grown(1.0).holds(worldX(-9.1393), worldY(38.7223)))
        assertTrue(WorldPart.Whole.holds(berlin))
    }

    @Test fun aBumpGoesALittleOverFullSizeAndEndsAtIt() {
        assertEquals(.9f, bump(0f), 1e-6f)
        assertEquals(1.14f, bump(.4f), 1e-6f)
        assertEquals(1f, bump(1f), 1e-6f)
    }
}
