package com.luma.gallery.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A part of a photo read at the detail a zoom needs: every [sampleSize]-th pixel of [area], an area of the photo as
 * shown, in its pixels. [toShown] takes the picture's own pixels there. [reach] is [area] plus any strip along the
 * photo's edges narrower than one step, which a read leaves to the picture underneath: less than one of the part's
 * pixels, so the part counts as covering it. Whoever holds a part [release]s it once it is no longer drawn.
 */
internal class SharpPart(val picture: Bitmap, val sampleSize: Int, val area: PixelRect, val toShown: PlaneMap, val reach: PixelRect = area) {
    init { live.incrementAndGet() }

    private var released = false

    /** Whether this part shows what [plan] would read for, in as much detail or more: then that read is not needed. */
    fun serves(plan: SharpPlan): Boolean = sampleSize <= plan.sampleSize && reach.contains(plan.needed)

    /** Hands the picture's memory back. Call on the main thread, after the part was taken off the screen. */
    fun release() {
        if (released) return
        released = true
        live.decrementAndGet()
        picture.recycle()
    }

    companion object {
        /** Parts read and not yet released, for tests: none may outlive the page that showed them. */
        val live = AtomicInteger()
    }
}

/**
 * Reads parts of one photo file at the detail a zoom needs, with Android's `BitmapRegionDecoder`. Each read is the whole
 * part in one go, straight into a hardware picture: measured on the test emulator, that is 4 to 13 times faster than
 * reading it in small squares, because every read passes through the file from its start down to its own rows.
 *
 * Reads are slow (up to a quarter of a second for a 108 MP photo), so call [read] and [close] off the main thread, one
 * at a time.
 */
internal class SharpPartReader private constructor(
    private val decoder: BitmapRegionDecoder,
    val turn: PhotoTurn,
    private var hardware: Boolean,
) {
    private val storedWidth = decoder.width
    private val storedHeight = decoder.height
    private val toShown = turn.toShown(storedWidth, storedHeight)
    private val toStored = toShown.inverse()

    /** The photo's size as shown, after turning. */
    val shownWidth: Int get() = if (turn.swapsSides) storedHeight else storedWidth
    val shownHeight: Int get() = if (turn.swapsSides) storedWidth else storedHeight

    /** The part [plan] asks for, or null when the file cannot give it. */
    fun read(plan: SharpPlan): SharpPart? {
        val step = plan.sampleSize
        // WebP parts must start at even pixels, or Android quietly starts them a pixel earlier.
        val start = max(step, 2)
        val (left, top, right, bottom) = toStored.mapRect(plan.read.left.toDouble(), plan.read.top.toDouble(),
            plan.read.right.toDouble(), plan.read.bottom.toDouble()).let { (l, t, r, b) ->
            val left = (floor(l.roundToInt().toDouble() / start) * start).toInt().coerceAtLeast(0)
            val top = (floor(t.roundToInt().toDouble() / start) * start).toInt().coerceAtLeast(0)
            // Whole steps only, so each pixel read stands for exactly step × step pixels of the file; at the photo's
            // edge the last few pixels, less than one step, are left to the picture underneath.
            listOf(
                left, top,
                min((ceil(r.roundToInt().toDouble() / step) * step).toInt(), left + (storedWidth - left) / step * step),
                min((ceil(b.roundToInt().toDouble() / step) * step).toInt(), top + (storedHeight - top) / step * step),
            )
        }
        if (right <= left || bottom <= top) return null
        val picture = decode(Rect(left, top, right, bottom), step) ?: return null
        // Any other size means the decoder moved the part, and it would land beside its place.
        if (picture.width != (right - left) / step || picture.height != (bottom - top) / step) {
            picture.recycle()
            return null
        }
        // From the picture's pixels to the file's, measured from what came back.
        val toFile = PlaneMap.scaleThenShift((right - left).toDouble() / picture.width, (bottom - top).toDouble() / picture.height,
            left.toDouble(), top.toDouble())
        val shown = toShown.mapRect(left.toDouble(), top.toDouble(), right.toDouble(), bottom.toDouble())
        val area = PixelRect(shown[0].roundToInt(), shown[1].roundToInt(), shown[2].roundToInt(), shown[3].roundToInt())
        // The last pixels left out above, less than one step, can be on any side once the photo is turned.
        val reach = PixelRect(
            if (area.left < step) 0 else area.left, if (area.top < step) 0 else area.top,
            if (shownWidth - area.right < step) shownWidth else area.right, if (shownHeight - area.bottom < step) shownHeight else area.bottom,
        )
        return SharpPart(picture, step, area, toShown.after(toFile), reach)
    }

    private fun decode(rect: Rect, sampleSize: Int): Bitmap? {
        if (hardware) {
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize; inPreferredConfig = Bitmap.Config.HARDWARE }
            runCatching { decoder.decodeRegion(rect, options) }.getOrNull()?.let { return it }
            // Some phones cannot read parts into hardware pictures: read them as plain ones from now on.
            hardware = false
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        // Starts handing it to the graphics chip in the background, so the first frame that shows it does not wait.
        return runCatching { decoder.decodeRegion(rect, options) }.getOrNull()?.also { it.prepareToDraw() }
    }

    fun close() = decoder.recycle()

    companion object {
        /**
         * Formats Android reads in parts and that are tested here. HEIC is left out until a turned HEIC photo has been
         * checked on a phone: a part turned the wrong way would be worse than a soft photo.
         */
        private val PART_FORMATS = setOf("image/jpeg", "image/png", "image/webp")

        /** The formats Coil turns as their EXIF says (its default `ExifOrientationPolicy`); the others it shows as stored. */
        private val TURNED_FORMATS = setOf("image/jpeg", "image/webp", "image/heic", "image/heif")

        /**
         * Opens [uri] for reading parts, or null when its format cannot be read in parts (RAW, GIF, HEIC, BMP and others)
         * or the file cannot be opened. [hardware] false reads into plain pictures, for tests.
         */
        fun open(context: Context, uri: Uri, hardware: Boolean = true): SharpPartReader? = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { file ->
                // The format as found in the file, as Coil finds it, rather than as named.
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFileDescriptor(file.fileDescriptor, null, bounds)
                val format = bounds.outMimeType ?: return@use null
                if (format !in PART_FORMATS) return@use null
                // The decoder maps the whole file into memory, so it no longer needs the descriptor.
                val decoder = newDecoder(file)
                if (decoder.width != bounds.outWidth || decoder.height != bounds.outHeight) {
                    decoder.recycle()
                    return@use null
                }
                // Last: reading the EXIF data moves the descriptor's position. Unreadable, the turn is unknown, and a
                // part guessed upright could land turned on the photo: no parts then.
                val turn = if (format in TURNED_FORMATS) {
                    runCatching { ExifInterface(file.fileDescriptor).let { PhotoTurn(it.rotationDegrees, it.isFlipped) } }.getOrNull()
                } else PhotoTurn()
                if (turn == null) {
                    decoder.recycle()
                    return@use null
                }
                SharpPartReader(decoder, turn, hardware)
            }
        }.getOrNull()

        private fun newDecoder(file: ParcelFileDescriptor): BitmapRegionDecoder =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BitmapRegionDecoder.newInstance(file)
            else @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(file.fileDescriptor, false)!!
    }
}
