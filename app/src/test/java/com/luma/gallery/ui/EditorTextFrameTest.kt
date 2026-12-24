package com.luma.gallery.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorTextFrameTest {
    @Test fun aTurnedFrameIsTouchedWhereItIsDrawn() {
        val frame = TextFrame(Offset(100f, 100f), 90f, 50f, 10f)
        assertTrue(Offset(100f, 145f) in frame)
        assertFalse(Offset(145f, 100f) in frame)
        assertEquals(150f, frame.bottom, .01f)
    }

    @Test fun theButtonsStayWithinReach() {
        val frame = TextFrame(Offset(20f, 20f), 0f, 300f, 60f)
        assertEquals(Offset(15f, 15f), frame.removeButton(Size(200f, 200f), 15f))
        assertEquals(Offset(185f, 80f), frame.sizeButton(Size(200f, 200f), 15f))
    }

    @Test fun aShortTextStillHasRoomForBothButtons() {
        val frame = TextFrame.around(Offset.Zero, 0f, 4f, 4f, 6f)
        assertEquals(72f, (frame.corners[1] - frame.corners[0]).x, .01f)
    }

    @Test fun almostLevelBecomesLevel() {
        assertEquals(0f, levelled(-4f), 0f)
        assertEquals(90f, levelled(93f), 0f)
        assertEquals(-180f, levelled(-177f), 0f)
        assertEquals(12f, levelled(12f), 0f)
    }
}
