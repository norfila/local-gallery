package com.luma.gallery.image

import androidx.test.platform.app.InstrumentationRegistry
import coil.memory.MemoryCache
import coil.transition.CrossfadeTransition
import coil.transition.Transition
import com.luma.gallery.data.Photo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** How a thumbnail that is not in memory appears: softly, or at one stroke with Animations off. */
class ThumbnailRequestTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val photo = Photo(1L, "content://media/external/images/media/1", "a.jpg", "Test", "Test/", 1_700_000_000_000, dateModified = 5, size = 9)

    @Test fun aThumbnailThatHasToBeReadAppearsSoftly() {
        val fade = thumbnailRequest(context, photo).transitionFactory
        assertTrue("$fade", fade is CrossfadeTransition.Factory)
        assertEquals(ThumbnailFadeMillis, (fade as CrossfadeTransition.Factory).durationMillis)
    }

    @Test fun withAnimationsOffAThumbnailAppearsAtOneStroke() {
        assertSame(Transition.Factory.NONE, thumbnailRequest(context, photo, fade = false).transitionFactory)
    }

    @Test fun untilALargerOneIsReadAThumbnailShowsTheOneInMemory() {
        val request = thumbnailRequest(context, photo)
        assertEquals(MemoryCache.Key(thumbnailMemoryCacheKey(photo)), request.placeholderMemoryCacheKey)
        assertEquals(request.memoryCacheKey, request.placeholderMemoryCacheKey)
    }
}
