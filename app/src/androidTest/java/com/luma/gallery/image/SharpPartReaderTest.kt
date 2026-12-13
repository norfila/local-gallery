package com.luma.gallery.image

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.SuccessResult
import coil.size.Precision
import coil.size.Scale
import com.luma.gallery.data.Photo
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A sharp part lands exactly where the viewer's picture shows that part of the photo: for every way a camera can store a
 * photo turned or mirrored, and only for formats Android reads in parts. The picture is Coil's, read as the viewer reads it.
 */
@RunWith(AndroidJUnit4::class)
class SharpPartReaderTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = mutableListOf<File>()

    @After fun cleanUp() {
        files.forEach(File::delete)
    }

    /** Lossless, so every pixel of a part must equal the picture's: no pixel may be off by one, for any of the 8 turns. */
    @Test fun everyPixelOfAPartMatchesThePictureForEveryCameraOrientation() = runBlocking {
        for (orientation in 1..8) {
            val photo = photo("webp", Bitmap.CompressFormat.WEBP_LOSSLESS, orientation)
            val picture = coilPicture(photo)
            val opened = SharpPartReader.open(context, Uri.parse(photo.uri))
            assertNotNull("orientation $orientation", opened)
            val reader = opened!!
            try {
                // Both really turned it: the turn read is the orientation's, and Coil's picture has the stored top-left
                // cell where that turn puts it.
                assertEquals("orientation $orientation", TURNS[orientation - 1], reader.turn)
                val corner = reader.turn.toShown(640, 480)
                assertEquals("orientation $orientation: the top-left cell", Color.rgb(20, 20, 128),
                    picture.getPixel(floor(corner.x(40.0, 40.0)).toInt(), floor(corner.y(40.0, 40.0)).toInt()))
                assertEquals("orientation $orientation: shown size", picture.width to picture.height, reader.shownWidth to reader.shownHeight)
                // An odd area in the middle, read at full detail.
                val area = PixelRect(reader.shownWidth / 5, reader.shownHeight / 7, reader.shownWidth * 4 / 5, reader.shownHeight * 6 / 7)
                val part = reader.read(SharpPlan(1, area, area))!!
                try {
                    // A part starts at an even pixel of the file, so it may reach one pixel further.
                    assertTrue("orientation $orientation: ${part.area} for $area", part.area.contains(area) &&
                        part.area.width <= area.width + 1 && part.area.height <= area.height + 1)
                    assertSameAsPicture("orientation $orientation", part, picture, tolerance = 2)
                } finally {
                    part.release()
                }
            } finally {
                reader.close()
                picture.recycle()
            }
        }
    }

    /** JPEG: the camera's own format. Coil turns it by its EXIF data and so must the part, at a lower detail too. */
    @Test fun aJpegPartIsTurnedLikeThePictureAtEveryOrientationAndDetail() = runBlocking {
        for (orientation in 1..8) {
            val photo = photo("jpg", Bitmap.CompressFormat.JPEG, orientation)
            val picture = coilPicture(photo)
            val reader = SharpPartReader.open(context, Uri.parse(photo.uri))!!
            try {
                assertEquals("orientation $orientation", TURNS[orientation - 1], reader.turn)
                for (step in listOf(1, 2)) {
                    val area = PixelRect(reader.shownWidth / 4, reader.shownHeight / 4, reader.shownWidth * 3 / 4, reader.shownHeight * 3 / 4)
                    val part = reader.read(SharpPlan(step, area, area))!!
                    try {
                        assertTrue("orientation $orientation, step $step: ${part.area} misses $area", part.area.contains(area))
                        assertEquals(step, part.sampleSize)
                        // Compression blurs the cells' edges, so compare their middles.
                        assertSameAsPicture("orientation $orientation, step $step", part, picture, tolerance = 14, cellMiddlesOnly = true)
                    } finally {
                        part.release()
                    }
                }
            } finally {
                reader.close()
                picture.recycle()
            }
        }
    }

    /** Coil ignores the EXIF turn of PNG files, and so must the parts: both show it as stored. */
    @Test fun aPngIsShownAsStoredEvenWithATurnInItsExifData() = runBlocking {
        val photo = photo("png", Bitmap.CompressFormat.PNG, ExifInterface.ORIENTATION_ROTATE_90)
        val picture = coilPicture(photo)
        val reader = SharpPartReader.open(context, Uri.parse(photo.uri))!!
        try {
            assertEquals(PhotoTurn(), reader.turn)
            val area = PixelRect(0, 0, reader.shownWidth, reader.shownHeight)
            val part = reader.read(SharpPlan(1, area, area))!!
            try { assertSameAsPicture("png", part, picture, tolerance = 0) } finally { part.release() }
        } finally {
            reader.close()
            picture.recycle()
        }
    }

    /** Phones that cannot read parts into hardware pictures get plain ones, with the same pixels. */
    @Test fun withoutHardwarePicturesThePartIsAPlainPictureWithTheSamePixels() = runBlocking {
        val photo = photo("webp", Bitmap.CompressFormat.WEBP_LOSSLESS, ExifInterface.ORIENTATION_TRANSVERSE)
        val picture = coilPicture(photo)
        val hardware = SharpPartReader.open(context, Uri.parse(photo.uri))!!
        val plain = SharpPartReader.open(context, Uri.parse(photo.uri), hardware = false)!!
        try {
            val area = PixelRect(10, 20, hardware.shownWidth - 30, hardware.shownHeight - 40)
            val fast = hardware.read(SharpPlan(1, area, area))!!
            val slow = plain.read(SharpPlan(1, area, area))!!
            try {
                assertEquals(Bitmap.Config.HARDWARE, fast.picture.config)
                assertEquals(Bitmap.Config.ARGB_8888, slow.picture.config)
                assertSameAsPicture("plain", slow, picture, tolerance = 2)
            } finally {
                fast.release()
                slow.release()
            }
        } finally {
            hardware.close()
            plain.close()
            picture.recycle()
        }
    }

    /**
     * A read leaves the last pixels of a photo whose sides are not whole steps to the picture underneath: less than one
     * of the part's pixels. The part still counts as reaching the photo's edges, on whichever side they end up once
     * turned, so a view at the edge does not read it again each time it stops.
     */
    @Test fun aPartReachesThePhotosEdgesWhenItsSidesAreNotWholeSteps() = runBlocking {
        for (orientation in listOf(ExifInterface.ORIENTATION_NORMAL, ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_TRANSPOSE)) {
            val photo = photo("jpg", Bitmap.CompressFormat.JPEG, orientation, width = 643, height = 483)
            val reader = SharpPartReader.open(context, Uri.parse(photo.uri))!!
            try {
                val whole = PixelRect(0, 0, reader.shownWidth, reader.shownHeight)
                val plan = SharpPlan(4, whole, whole)
                val part = reader.read(plan)!!
                try {
                    assertEquals("orientation $orientation", reader.shownWidth / 4 * 4 to reader.shownHeight / 4 * 4, part.area.width to part.area.height)
                    assertTrue("orientation $orientation: ${part.area} is all of the photo", part.area != whole)
                    assertEquals("orientation $orientation", whole, part.reach)
                    assertTrue("orientation $orientation", part.serves(plan))
                } finally {
                    part.release()
                }
            } finally {
                reader.close()
            }
        }
    }

    /** GIF and BMP cannot be read in parts; HEIC is left out until a turned one has been checked on a phone. Such photos keep today's zoom. */
    @Test fun formatsThatCannotBeReadInPartsAreNotOpened() {
        val gif = file("gif").apply { writeBytes(Base64.decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7", Base64.DEFAULT)) }
        assertNull(SharpPartReader.open(context, Uri.fromFile(gif)))
        assertNull(SharpPartReader.open(context, Uri.fromFile(bmp())))
        assertNull(SharpPartReader.open(context, Uri.fromFile(file("missing"))))
    }

    /** Each pixel of [part] against the picture's pixel it lands on, sampled on a grid; [cellMiddlesOnly] skips the cells' edges and lines. */
    private fun assertSameAsPicture(label: String, part: SharpPart, picture: Bitmap, tolerance: Int, cellMiddlesOnly: Boolean = false) {
        val pixels = part.picture.copy(Bitmap.Config.ARGB_8888, false)
        val shown = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
        try {
            val toPart = part.toShown.inverse()
            var compared = 0
            for (y in part.area.top until part.area.bottom) for (x in part.area.left until part.area.right) {
                if (cellMiddlesOnly && !inCellMiddle(x, y, shown, picture.width, picture.height)) continue
                // The shown pixel's middle, in the part's own pixels.
                val partX = floor(toPart.x(x + .5, y + .5)).toInt()
                val partY = floor(toPart.y(x + .5, y + .5)).toInt()
                if (partX !in 0 until pixels.width || partY !in 0 until pixels.height) continue
                val expected = picture.getPixel(x, y)
                val actual = pixels.getPixel(partX, partY)
                val difference = maxOf(abs(Color.red(expected) - Color.red(actual)), abs(Color.green(expected) - Color.green(actual)),
                    abs(Color.blue(expected) - Color.blue(actual)))
                if (difference > tolerance) {
                    throw AssertionError("$label: at ($x, $y) the picture has ${Integer.toHexString(expected)} but the part " +
                        "${Integer.toHexString(actual)} (part pixel $partX, $partY of ${pixels.width} x ${pixels.height}, area ${part.area})")
                }
                compared++
            }
            assertTrue("$label: only $compared pixels compared", compared > 1_000)
        } finally {
            pixels.recycle()
        }
    }

    /**
     * Whether the shown pixel lies in the middle of one of the pattern's cells, at least 5 pixels from its edges and lines,
     * judged by the picture's own colours: every pixel up to 5 away across, down and diagonally shares its colour. The
     * pattern's edges and lines all run across or down, so they cannot slip between these.
     */
    private fun inCellMiddle(x: Int, y: Int, shown: IntArray, width: Int, height: Int): Boolean {
        val color = shown[y * width + x]
        for (d in -5..5) for ((dx, dy) in listOf(d to 0, 0 to d, d to d, d to -d)) {
            val nx = x + dx
            val ny = y + dy
            if (nx !in 0 until width || ny !in 0 until height || !close(shown[ny * width + nx], color)) return false
        }
        return true
    }

    private fun close(a: Int, b: Int) = abs(Color.red(a) - Color.red(b)) <= 6 && abs(Color.green(a) - Color.green(b)) <= 6 && abs(Color.blue(a) - Color.blue(b)) <= 6

    /** The viewer's picture of [photo], read by Coil as a page does, here at full size and as a plain picture whose pixels can be read. */
    private suspend fun coilPicture(photo: Photo): Bitmap {
        val result = context.imageLoader.execute(
            viewerRequest(context, photo).size(4000, 4000).scale(Scale.FIT).precision(Precision.INEXACT)
                .allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build(),
        )
        assertTrue("Coil could not read ${photo.name}: $result", result is SuccessResult)
        return ((result as SuccessResult).drawable as BitmapDrawable).bitmap
    }

    /**
     * A 640 x 480 photo (or [width] x [height]) of cells 80 pixels square, each its own colour, crossed by lines one pixel
     * wide at odd places, so a part turned, mirrored or moved by a single pixel shows; saved as [extension] with
     * [orientation] in its EXIF data.
     */
    private fun photo(extension: String, format: Bitmap.CompressFormat, orientation: Int, width: Int = 640, height: Int = 480): Photo {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            when {
                x == 101 || y == 77 -> Color.BLACK
                x == 333 && y in 200..260 -> Color.WHITE
                else -> Color.rgb(20 + x / 80 * 30, 20 + y / 80 * 40, 128)
            }
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        val file = file(extension)
        file.outputStream().use { bitmap.compress(format, 100, it) }
        bitmap.recycle()
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            saveAttributes()
        }
        return Photo(files.size.toLong(), Uri.fromFile(file).toString(), file.name, "Test", "Test/", 1_700_000_000_000, width = width,
            height = height, mimeType = "image/$extension")
    }

    /** A 4 x 4 BMP: Android reads it whole, but not in parts. */
    private fun bmp(): File {
        val width = 4
        val height = 4
        val rowBytes = width * 3
        val size = 54 + rowBytes * height
        val bytes = ByteArray(size)
        fun put(offset: Int, value: Int, length: Int) { for (i in 0 until length) bytes[offset + i] = (value shr (8 * i)).toByte() }
        bytes[0] = 'B'.code.toByte(); bytes[1] = 'M'.code.toByte()
        put(2, size, 4); put(10, 54, 4); put(14, 40, 4); put(18, width, 4); put(22, height, 4); put(26, 1, 2); put(28, 24, 2)
        put(34, rowBytes * height, 4)
        for (i in 54 until size) bytes[i] = 0x7f
        return file("bmp").apply { writeBytes(bytes) }
    }

    private fun file(extension: String) = File.createTempFile("sharp-part-", ".$extension", context.cacheDir).also(files::add)

    private companion object {
        /** EXIF orientations 1 to 8 as degrees clockwise and mirroring, as Android's ExifInterface defines them. */
        val TURNS = listOf(PhotoTurn(0, false), PhotoTurn(0, true), PhotoTurn(180, false), PhotoTurn(180, true),
            PhotoTurn(270, true), PhotoTurn(90, false), PhotoTurn(90, true), PhotoTurn(270, false))
    }
}
