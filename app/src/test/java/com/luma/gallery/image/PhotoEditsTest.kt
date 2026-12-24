package com.luma.gallery.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoEditsTest {
    private val cropped = PhotoEdits(crop = CropRect(.1f, .2f, .5f, .9f), ratio = CropRatio.FOUR_THREE)

    private fun assertSame(expected: PhotoEdits, actual: PhotoEdits) {
        assertEquals(expected.quarterTurns, actual.quarterTurns)
        assertEquals(expected.mirrored, actual.mirrored)
        assertEquals(expected.ratio, actual.ratio)
        listOf(expected.crop.left to actual.crop.left, expected.crop.top to actual.crop.top, expected.crop.right to actual.crop.right,
            expected.crop.bottom to actual.crop.bottom).forEach { (a, b) -> assertEquals(a, b, .0001f) }
    }

    @Test fun turningLeftTakesBackTurningRightAlsoWhenMirrored() {
        assertSame(cropped, cropped.turned().turned(clockwise = false))
        val mirrored = cropped.flipped()
        assertSame(mirrored, mirrored.turned().turned(clockwise = false))
        assertSame(cropped, cropped.turned().turned().turned().turned())
        assertEquals(CropRatio.THREE_FOUR, cropped.turned(clockwise = false).ratio)
    }

    @Test fun mirroringTwiceAndMirroringBetweenTurnsKeepTheCrop() {
        assertSame(cropped, cropped.flipped().flipped())
        // On the screen: right, mirror, right, mirror ends where it began.
        assertSame(cropped, cropped.turned().flipped().turned().flipped())
    }

    @Test fun aTextIsLevelOnTheScreenWhateverThePhotoDoes() {
        for (mirrored in listOf(false, true)) for (turns in 0..3) {
            val edits = PhotoEdits(quarterTurns = turns, mirrored = mirrored)
            assertEquals(12f, edits.shownAngle(edits.sourceAngle(12f)), .001f)
        }
    }

    @Test fun undoAndRedoWalkTheStepsAndANewStepEndsTheWayForward() {
        val one = PhotoEdits(quarterTurns = 1)
        val two = PhotoEdits(quarterTurns = 2)
        val history = EditHistory(PhotoEdits()).change(one).change(one).change(two)
        assertEquals(one, history.undo().now)
        assertEquals(PhotoEdits(), history.undo().undo().now)
        assertFalse(history.undo().undo().canUndo)
        assertEquals(two, history.undo().undo().redo().redo().now)
        assertFalse(history.canRedo)
        assertFalse(history.undo().change(PhotoEdits(mirrored = true)).canRedo)
        assertEquals(history, history.redo())
    }

    @Test fun theHistoryKeepsTheLastFortySteps() {
        var history = EditHistory(PhotoEdits())
        repeat(60) { history = history.change(PhotoEdits(lookStrength = it)) }
        var steps = 0
        while (history.canUndo) { history = history.undo(); steps++ }
        assertEquals(40, steps)
    }

    @Test fun coloursAreLeftAloneUntilSomethingChangesThem() {
        assertNull(photoColorMatrix(PhotoAdjust(), PhotoLook.NONE, 100))
        assertNull(photoColorMatrix(PhotoAdjust(), PhotoLook.VIVID, 0))
        assertNotNull(photoColorMatrix(PhotoAdjust(tint = 1), PhotoLook.NONE, 100))
    }

    private fun FloatArray.apply(r: Float, g: Float, b: Float) = (0..2).map { this[it * 5] * r + this[it * 5 + 1] * g + this[it * 5 + 2] * b + this[it * 5 + 4] }

    @Test fun eachSliderDoesWhatItsNameSays() {
        fun colour(adjust: PhotoAdjust) = photoColorMatrix(adjust, PhotoLook.NONE, 100)!!.apply(180f, 120f, 60f)
        assertEquals(listOf(215f, 155f, 95f), colour(PhotoAdjust(brightness = 50)).map { Math.round(it).toFloat() })
        val contrast = colour(PhotoAdjust(contrast = 50))
        assertTrue(contrast[0] > 180f && contrast[2] < 60f)
        val grey = colour(PhotoAdjust(saturation = -100))
        assertEquals(grey[0], grey[1], .01f)
        assertEquals(grey[1], grey[2], .01f)
        val warm = colour(PhotoAdjust(warmth = 50))
        assertTrue(warm[0] > 180f && warm[2] < 60f)
        assertTrue(colour(PhotoAdjust(tint = 50))[1] < 120f)
    }

    @Test fun aLookAtHalfStrengthIsHalfWay() {
        val plain = listOf(180f, 120f, 60f)
        val full = photoColorMatrix(PhotoAdjust(), PhotoLook.SEPIA, 100)!!.apply(180f, 120f, 60f)
        val half = photoColorMatrix(PhotoAdjust(), PhotoLook.SEPIA, 50)!!.apply(180f, 120f, 60f)
        half.forEachIndexed { index, value -> assertEquals((plain[index] + full[index]) / 2f, value, .01f) }
    }

    @Test fun theEraserTouchesLinesNotWhatTheyEnclose() {
        val ends = listOf(InkPoint(.2f, .2f), InkPoint(.8f, .8f))
        fun touched(kind: InkKind, x: Float, y: Float) = InkStroke(ends, 0, .01f, kind).isTouched(x, y, 5f, 1000, 1000)
        assertTrue(touched(InkKind.RECTANGLE, 500f, 203f))
        assertFalse(touched(InkKind.RECTANGLE, 500f, 500f))
        assertTrue(touched(InkKind.CIRCLE, 500f, 200f))
        assertFalse(touched(InkKind.CIRCLE, 210f, 210f))
        assertTrue(touched(InkKind.ARROW, 500f, 505f))
        assertFalse(touched(InkKind.ARROW, 500f, 600f))
        assertTrue(InkStroke(listOf(InkPoint(.5f, .5f)), 0, .01f).isTouched(504f, 500f, 5f, 1000, 1000))
    }
}
