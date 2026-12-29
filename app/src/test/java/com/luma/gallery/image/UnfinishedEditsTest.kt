package com.luma.gallery.image

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UnfinishedEditsTest {
    @get:Rule val cache = TemporaryFolder()

    private fun file(name: String, written: Long) = File(cache.root, name).apply { writeText("x"); check(setLastModified(written)) }

    @Test fun onlyWhatAnEarlierStartLeftIsRemoved() {
        file("edited-1.jpg", 1_000_000)
        file("edited-2.mp4", 1_990_000)
        file("edited-3.mp4", 2_010_000)
        file("other.jpg", 1_000_000)
        cache.newFolder("edited-folder").setLastModified(1_000_000)
        removeUnfinishedEdits(cache.root, started = 2_000_000)
        assertEquals(setOf("edited-3.mp4", "other.jpg", "edited-folder"), cache.root.list()!!.toSet())
    }

    @Test fun aMissingFolderIsNoProblem() = removeUnfinishedEdits(File(cache.root, "gone"), started = 2_000_000)
}
