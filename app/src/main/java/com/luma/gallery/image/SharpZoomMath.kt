package com.luma.gallery.image

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Sharp zoom: the math. The viewer shows each photo as a picture the size of the page, so zooming in only enlarges that
 * picture and it turns soft. Sharp zoom reads the part of the photo on screen from the file at the detail the zoom needs
 * and draws it over the picture, with a wider part at half the detail under it for moves and zoom-outs. This file decides
 * which parts, at what detail, and how far a photo may be zoomed; the reading is in SharpPartReader.kt, the drawing in
 * ui/SharpZoomLayer.kt.
 */

/** A rectangle of whole pixels: [left] and [top] inside it, [right] and [bottom] just outside. */
internal data class PixelRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isEmpty: Boolean get() = width <= 0 || height <= 0
    fun contains(other: PixelRect): Boolean =
        left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom
}

/**
 * Moves points from one plane to another by scaling, quarter turns, mirroring and shifting:
 * x' = a·x + b·y + tx and y' = c·x + d·y + ty.
 */
internal data class PlaneMap(val a: Double, val b: Double, val c: Double, val d: Double, val tx: Double, val ty: Double) {
    fun x(x: Double, y: Double): Double = a * x + b * y + tx
    fun y(x: Double, y: Double): Double = c * x + d * y + ty

    /** [first], then this map. */
    fun after(first: PlaneMap): PlaneMap = PlaneMap(
        a = a * first.a + b * first.c,
        b = a * first.b + b * first.d,
        c = c * first.a + d * first.c,
        d = c * first.b + d * first.d,
        tx = a * first.tx + b * first.ty + tx,
        ty = c * first.tx + d * first.ty + ty,
    )

    fun inverse(): PlaneMap {
        val det = a * d - b * c
        val ia = d / det
        val ib = -b / det
        val ic = -c / det
        val id = a / det
        return PlaneMap(ia, ib, ic, id, -(ia * tx + ib * ty), -(ic * tx + id * ty))
    }

    /** Where a rectangle goes, as left, top, right and bottom. Exact for quarter turns, mirroring and scaling. */
    fun mapRect(left: Double, top: Double, right: Double, bottom: Double): DoubleArray {
        val x1 = x(left, top)
        val y1 = y(left, top)
        val x2 = x(right, bottom)
        val y2 = y(right, bottom)
        return doubleArrayOf(min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2))
    }

    companion object {
        val IDENTITY = PlaneMap(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        fun scaleThenShift(scaleX: Double, scaleY: Double, shiftX: Double, shiftY: Double) = PlaneMap(scaleX, 0.0, 0.0, scaleY, shiftX, shiftY)
    }
}

/**
 * How a photo's stored pixels are turned for showing, as its camera noted (the EXIF orientation): first mirrored left
 * to right when [flipped], then turned clockwise by [degrees], 0, 90, 180 or 270. These are Coil's own steps
 * (`ExifUtils.reverseTransformations`), so a part read from the file lands exactly on Coil's picture of it.
 */
internal data class PhotoTurn(val degrees: Int = 0, val flipped: Boolean = false) {
    val swapsSides: Boolean get() = degrees == 90 || degrees == 270

    /** From the stored pixels of a [width] × [height] photo to the pixels it is shown with. */
    fun toShown(width: Int, height: Int): PlaneMap {
        val w = width.toDouble()
        val h = height.toDouble()
        val mirror = if (flipped) PlaneMap(-1.0, 0.0, 0.0, 1.0, w, 0.0) else PlaneMap.IDENTITY
        val turn = when (degrees) {
            90 -> PlaneMap(0.0, -1.0, 1.0, 0.0, h, 0.0) // (x, y) to (h - y, x)
            180 -> PlaneMap(-1.0, 0.0, 0.0, -1.0, w, h) // (w - x, h - y)
            270 -> PlaneMap(0.0, 1.0, -1.0, 0.0, 0.0, w) // (y, w - x)
            else -> PlaneMap.IDENTITY
        }
        return turn.after(mirror)
    }
}

/** Where a picture is drawn on a page, in page pixels. */
internal data class PictureBounds(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * Where Coil's AsyncImage draws a [pictureWidth] × [pictureHeight] picture on a [pageWidth] × [pageHeight] page, fitted
 * and centred: the same rounding as Coil's `ContentPainterModifier` and Compose's `BitmapPainter`, so a sharp part is
 * drawn to the pixel over the picture even at the highest zoom.
 */
internal fun fittedPicture(pageWidth: Int, pageHeight: Int, pictureWidth: Int, pictureHeight: Int): PictureBounds {
    val factor = min(pageWidth.toFloat() / pictureWidth, pageHeight.toFloat() / pictureHeight)
    val width = (pictureWidth * factor).roundToInt()
    val height = (pictureHeight * factor).roundToInt()
    return PictureBounds(((pageWidth - width) / 2f).roundToInt(), ((pageHeight - height) / 2f).roundToInt(), width, height)
}

/**
 * Whether a photo shown at [photoWidth] × [photoHeight] has the proportions of Coil's [pictureWidth] × [pictureHeight]
 * picture of it, give or take Coil's rounding to whole pixels. When it does not, the file holds something other than
 * what is shown, such as a RAW photo shown through the small preview inside it, and sharp zoom stays off.
 */
internal fun sameProportions(photoWidth: Int, photoHeight: Int, pictureWidth: Int, pictureHeight: Int): Boolean {
    if (photoWidth <= 0 || photoHeight <= 0 || pictureWidth <= 0 || pictureHeight <= 0) return false
    // Rounding each side of the picture moves it by up to a pixel, which moves this product by up to the photo's sides.
    val skew = abs(photoWidth.toLong() * pictureHeight - photoHeight.toLong() * pictureWidth)
    return skew <= photoWidth.toLong() + photoHeight
}

/** Pinching stops here where sharp zoom does not apply: the picture on screen only gets softer past it. */
internal const val PLAIN_ZOOM_LIMIT = 5f

/**
 * How far a photo with sharp zoom may be pinched: up to twice its real size (each of its pixels over 2 × 2 of the
 * screen's), and never less than [PLAIN_ZOOM_LIMIT]. Double tapping still goes to 2.5×.
 */
internal fun sharpZoomLimit(pageWidth: Int, pageHeight: Int, pictureWidth: Int, pictureHeight: Int, photoWidth: Int, photoHeight: Int): Float {
    val bounds = fittedPicture(pageWidth, pageHeight, pictureWidth, pictureHeight)
    if (bounds.width <= 0 || bounds.height <= 0) return PLAIN_ZOOM_LIMIT
    val realSize = max(photoWidth.toFloat() / bounds.width, photoHeight.toFloat() / bounds.height)
    return max(PLAIN_ZOOM_LIMIT, 2f * realSize)
}

/**
 * The most pixels one sharp part may have: about 2.5 pages (about 26 MB on a 1080 × 2424 phone), at most 8 million
 * (32 MB) on larger screens, and half that share on phones Android counts as low on memory. While a new part is read
 * the previous one stays on screen, so for that moment it takes up to twice this.
 */
internal fun sharpPartBudget(pageWidth: Int, pageHeight: Int, lowMemory: Boolean): Long {
    val page = pageWidth.toLong() * pageHeight
    return if (lowMemory) page * 5 / 4 else min(page * 5 / 2, 8_000_000L)
}

/** No side of a part is longer: every phone's graphics can hold a picture this wide. */
internal const val MAX_PART_SIDE = 4096

/**
 * A part to read: every [sampleSize]-th pixel of [read], which includes what is on screen, [visible]. A part already on
 * screen that covers [needed] at [sampleSize] or finer makes the read unnecessary. In the shown photo's pixels.
 */
internal data class SharpPlan(val sampleSize: Int, val visible: PixelRect, val read: PixelRect, val needed: PixelRect = visible)

/**
 * Which part of the photo to read for the view on screen, and at what detail; null when the picture on screen is sharp
 * enough as it is, or nothing of the photo is in view.
 *
 * The page is [pageWidth] × [pageHeight], Coil's picture of the photo is [pictureWidth] × [pictureHeight] and drawn as
 * [fittedPicture] says, zoomed by [scale] around the page's centre and moved by [offsetX] and [offsetY]. The photo itself
 * is [photoWidth] × [photoHeight] as shown.
 *
 * - Detail: every [SharpPlan.sampleSize]-th pixel of the photo, a power of two chosen so that each pixel read covers at
 *   most one of the screen's. Where that would take more than [budgetPixels], or a side longer than [maxSide], the next
 *   power is used, so the photo is a touch less crisp at that zoom (on a phone with the usual budget, each pixel read
 *   then covers at most 1.3 of the screen's).
 * - Area: what is on screen plus up to a quarter of it on each side, as far as [budgetPixels] allows, so that a short
 *   move shows sharp detail at once. Further out, [planAroundPart] reads at half the detail.
 */
internal fun planSharpPart(
    pageWidth: Int, pageHeight: Int,
    pictureWidth: Int, pictureHeight: Int,
    photoWidth: Int, photoHeight: Int,
    scale: Float, offsetX: Float, offsetY: Float,
    budgetPixels: Long, maxSide: Int = MAX_PART_SIDE,
): SharpPlan? {
    if (pageWidth <= 0 || pageHeight <= 0 || pictureWidth <= 0 || pictureHeight <= 0 || photoWidth <= 0 || photoHeight <= 0) return null
    val bounds = fittedPicture(pageWidth, pageHeight, pictureWidth, pictureHeight)
    if (bounds.width <= 0 || bounds.height <= 0 || scale <= 0f) return null
    // Screen pixels each of the picture's pixels is drawn over. Up to a tenth more, the picture is as sharp as needed.
    if (bounds.width.toDouble() * scale / pictureWidth <= ENOUGH_DETAIL) return null
    // The photo's pixels for each of the screen's, in the direction where that is fewest.
    val perScreenPixel = min(photoWidth / (bounds.width.toDouble() * scale), photoHeight / (bounds.height.toDouble() * scale))

    // What is in view: the page through the zoom, in page pixels before zooming...
    val centerX = pageWidth / 2.0
    val centerY = pageHeight / 2.0
    val viewLeft = max(centerX + (0 - centerX - offsetX) / scale, bounds.left.toDouble())
    val viewRight = min(centerX + (pageWidth - centerX - offsetX) / scale, (bounds.left + bounds.width).toDouble())
    val viewTop = max(centerY + (0 - centerY - offsetY) / scale, bounds.top.toDouble())
    val viewBottom = min(centerY + (pageHeight - centerY - offsetY) / scale, (bounds.top + bounds.height).toDouble())
    // ...and in the photo's pixels.
    val toPhotoX = photoWidth.toDouble() / bounds.width
    val toPhotoY = photoHeight.toDouble() / bounds.height
    val left = (viewLeft - bounds.left) * toPhotoX
    val right = (viewRight - bounds.left) * toPhotoX
    val top = (viewTop - bounds.top) * toPhotoY
    val bottom = (viewBottom - bounds.top) * toPhotoY
    // Moved off the photo: nothing of it to read.
    if (right - left < 1.0 || bottom - top < 1.0) return null
    fun covering(marginX: Double, marginY: Double) = PixelRect(
        floor(left - marginX).toInt().coerceAtLeast(0), floor(top - marginY).toInt().coerceAtLeast(0),
        ceil(right + marginX).toInt().coerceAtMost(photoWidth), ceil(bottom + marginY).toInt().coerceAtMost(photoHeight),
    )
    val visible = covering(0.0, 0.0)

    var sampleSize = 1
    while (sampleSize * 2 <= perScreenPixel) sampleSize *= 2
    while (!fits(visible, sampleSize, budgetPixels, maxSide)) {
        if (sampleSize >= MAX_SAMPLE_SIZE) return null
        sampleSize *= 2
    }
    if (!moreDetail(photoWidth, pictureWidth, sampleSize)) return null

    val marginX = (right - left) * MARGIN
    val marginY = (bottom - top) * MARGIN
    val share = largestShare(1.0) { fits(covering(marginX * it, marginY * it), sampleSize, budgetPixels, maxSide) }
    return SharpPlan(sampleSize, visible, covering(marginX * share, marginY * share))
}

/**
 * The part read around a sharp one, so that a move or a zoom-out shows detail at once instead of the soft picture: what
 * [sharp] has in view plus up to a screen more on every side, at half its detail, as far as [budgetPixels] allows. A part
 * on screen still serves while it reaches half as far ([SharpPlan.needed]), so short moves read nothing new. Null when
 * half the detail is no more than the picture on screen has.
 *
 * Measured on the test emulator, such a part takes about as long to read as the sharp part: most of a read is passing
 * through the file down to the part's last row, whatever its detail.
 */
internal fun planAroundPart(sharp: SharpPlan, pictureWidth: Int, photoWidth: Int, photoHeight: Int, budgetPixels: Long, maxSide: Int = MAX_PART_SIDE): SharpPlan? {
    val sampleSize = sharp.sampleSize * 2
    if (sampleSize > MAX_SAMPLE_SIZE || !moreDetail(photoWidth, pictureWidth, sampleSize)) return null
    val view = sharp.visible
    fun around(share: Double) = PixelRect(
        floor(view.left - view.width * share).toInt().coerceAtLeast(0), floor(view.top - view.height * share).toInt().coerceAtLeast(0),
        ceil(view.right + view.width * share).toInt().coerceAtMost(photoWidth), ceil(view.bottom + view.height * share).toInt().coerceAtMost(photoHeight),
    )
    val share = largestShare(AROUND_REACH) { fits(around(it), sampleSize, budgetPixels, maxSide) }
    return SharpPlan(sampleSize, view, around(share), needed = around(share / 2))
}

/** Whether every [sampleSize]-th pixel of the photo is more detail than the picture on screen already has. */
private fun moreDetail(photoWidth: Int, pictureWidth: Int, sampleSize: Int): Boolean = photoWidth.toDouble() / sampleSize > pictureWidth * ENOUGH_DETAIL

/**
 * Whether a part of [rect] read at [sampleSize] stays within [budgetPixels] and has no side longer than [maxSide]. Counted
 * generously: a part's edges are later moved out to whole steps of the sample size.
 */
private fun fits(rect: PixelRect, sampleSize: Int, budgetPixels: Long, maxSide: Int): Boolean {
    val width = rect.width / sampleSize + 2L
    val height = rect.height / sampleSize + 2L
    return width <= maxSide && height <= maxSide && width * height <= budgetPixels
}

/** [most] when [fitsWith] holds for it, otherwise the largest share of it found by halving for which it holds, or 0. */
private fun largestShare(most: Double, fitsWith: (Double) -> Boolean): Double {
    if (fitsWith(most)) return most
    var low = 0.0
    var high = most
    repeat(12) {
        val middle = (low + high) / 2
        if (fitsWith(middle)) low = middle else high = middle
    }
    return low
}

/** Up to this many screen pixels for each pixel of a picture, it looks sharp. */
private const val ENOUGH_DETAIL = 1.1

/** The share of the view added on each side of a sharp part, where memory allows. */
private const val MARGIN = .25

/** How far the part around a sharp one reaches past the view on each side, in views, where memory allows. */
private const val AROUND_REACH = 1.0

/** Past this, a part would have little more detail than the picture on screen. */
private const val MAX_SAMPLE_SIZE = 64
