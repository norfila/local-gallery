package com.luma.gallery.video

import com.luma.gallery.ui.formatCutTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoCutTest {
    private val whole = VideoCut(0, 12_155)

    @Test fun anEndStaysInTheVideoAndASecondFromTheOther() {
        assertEquals(VideoCut(3_000, 12_155), whole.moved(CutSide.START, 3_000, 12_155))
        assertEquals(VideoCut(0, 12_155), whole.moved(CutSide.START, -500, 12_155))
        assertEquals(VideoCut(11_155, 12_155), whole.moved(CutSide.START, 20_000, 12_155))
        assertEquals(VideoCut(0, 1_000), whole.moved(CutSide.END, 200, 12_155))
        assertEquals(VideoCut(0, 12_155), VideoCut(0, 5_000).moved(CutSide.END, 13_000, 12_155))
    }

    @Test fun aVideoShorterThanASecondStaysWhole() {
        val short = VideoCut(0, 700)
        assertEquals(short, short.moved(CutSide.START, 400, 700))
        assertEquals(short, short.moved(CutSide.END, 100, 700))
    }

    @Test fun timesAreSaidToTheTenthInTheLanguagesOwnWay() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            assertEquals("0:00.0", formatCutTime(0))
            assertEquals("0:03.7", formatCutTime(3_690))
            assertEquals("1:00.0", formatCutTime(59_990))
            assertEquals("1:02:03.4", formatCutTime(3_723_400))
            Locale.setDefault(Locale.GERMAN)
            assertEquals("1:04,5", formatCutTime(64_500))
        } finally { Locale.setDefault(before) }
    }
}
