package com.luma.gallery.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ColorSpace
import android.graphics.Gainmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.exifinterface.media.ExifInterface
import com.luma.gallery.R
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** An editing failure with a message for the user, in the user's language. */
internal class EditException(@StringRes val messageRes: Int, cause: Throwable? = null) : IOException(null, cause)

/**
 * The image is turned by [quarterTurns], then [mirrored]; the crop is a part of the result. [ratio] only locks its shape
 * while it is adjusted. Colours go under the [hidden] parts, the strokes on top of those, the texts on top of all.
 */
internal data class PhotoEdits(
    val quarterTurns: Int = 0,
    val crop: CropRect = CropRect(),
    val ratio: CropRatio = CropRatio.FREE,
    val strokes: List<InkStroke> = emptyList(),
    val mirrored: Boolean = false,
    val adjust: PhotoAdjust = PhotoAdjust(),
    val look: PhotoLook = PhotoLook.NONE,
    val lookStrength: Int = 100,
    val texts: List<PhotoText> = emptyList(),
    val hidden: List<HiddenPart> = emptyList(),
) {
    /** Turns 90° as seen on the screen; the crop follows the photo and a locked shape turns with it. */
    fun turned(clockwise: Boolean = true) = copy(quarterTurns = (quarterTurns + if (clockwise != mirrored) 1 else 3) % 4,
        crop = if (clockwise) crop.turnedClockwise() else crop.turnedCounterclockwise(), ratio = ratio.turned)

    /** Swaps left and right as seen on the screen; the crop stays on the same part of the photo. */
    fun flipped() = copy(mirrored = !mirrored, crop = CropRect(1f - crop.right, crop.top, 1f - crop.left, crop.bottom))
}

internal class EditGeometry(val width: Int, val height: Int, edits: PhotoEdits) {
    private val turns = ((edits.quarterTurns % 4) + 4) % 4
    val rotatedWidth = if (turns % 2 == 0) width.toFloat() else height.toFloat()
    val rotatedHeight = if (turns % 2 == 0) height.toFloat() else width.toFloat()
    val rotation = Matrix().apply {
        setValues(when (turns) {
            1 -> floatArrayOf(0f, -1f, height.toFloat(), 1f, 0f, 0f, 0f, 0f, 1f)
            2 -> floatArrayOf(-1f, 0f, width.toFloat(), 0f, -1f, height.toFloat(), 0f, 0f, 1f)
            3 -> floatArrayOf(0f, 1f, 0f, -1f, 0f, width.toFloat(), 0f, 0f, 1f)
            else -> floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        })
        if (edits.mirrored) postConcat(Matrix().apply { setScale(-1f, 1f, rotatedWidth / 2f, 0f) })
    }
    val crop = RectF(edits.crop.left * rotatedWidth, edits.crop.top * rotatedHeight,
        edits.crop.right * rotatedWidth, edits.crop.bottom * rotatedHeight)

    fun viewport(canvasWidth: Float, canvasHeight: Float): RectF {
        val scale = min(canvasWidth / crop.width(), canvasHeight / crop.height())
        val viewWidth = crop.width() * scale
        val viewHeight = crop.height() * scale
        return RectF((canvasWidth - viewWidth) / 2f, (canvasHeight - viewHeight) / 2f,
            (canvasWidth + viewWidth) / 2f, (canvasHeight + viewHeight) / 2f)
    }

    /** Where a point of the source is in the [viewport]. */
    fun viewPoint(point: InkPoint, viewport: RectF): InkPoint {
        val rotated = floatArrayOf(point.x * width, point.y * height)
        rotation.mapPoints(rotated)
        return InkPoint(viewport.left + (rotated[0] - crop.left) / crop.width() * viewport.width(),
            viewport.top + (rotated[1] - crop.top) / crop.height() * viewport.height())
    }

    fun sourcePoint(x: Float, y: Float, viewport: RectF): InkPoint {
        val rotated = floatArrayOf(
            crop.left + (x - viewport.left) / viewport.width() * crop.width(),
            crop.top + (y - viewport.top) / viewport.height() * crop.height(),
        )
        Matrix().apply { rotation.invert(this) }.mapPoints(rotated)
        return InkPoint((rotated[0] / width).coerceIn(0f, 1f), (rotated[1] / height).coerceIn(0f, 1f))
    }
}

/** The highlighter lets the photo show through. */
private const val MARKER_ALPHA = 107

/** The preview and JPEG export use this same transform and renderer. Without [coarse], hidden parts have it made on the spot. */
internal fun drawPhotoEdits(canvas: Canvas, bitmap: Bitmap, edits: PhotoEdits, target: RectF, coarse: CoarsePhoto? = null) = drawEdited(canvas, bitmap, edits, target) {
    val colors = photoColorMatrix(edits.adjust, edits.look, edits.lookStrength)?.let(::ColorMatrixColorFilter)
    canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = colors })
    if (edits.hidden.isNotEmpty()) drawHidden(canvas, edits.hidden, coarse ?: coarsePhoto(bitmap), bitmap.width, bitmap.height, colors)
    drawMarks(canvas, bitmap, edits)
}

/** Calls [draw] with [canvas] in the pixels of [bitmap], turned, mirrored and cropped into [target]. */
private inline fun drawEdited(canvas: Canvas, bitmap: Bitmap, edits: PhotoEdits, target: RectF, draw: () -> Unit) {
    val geometry = EditGeometry(bitmap.width, bitmap.height, edits)
    val save = canvas.save()
    canvas.clipRect(target)
    canvas.translate(target.left, target.top)
    canvas.scale(target.width() / geometry.crop.width(), target.height() / geometry.crop.height())
    canvas.translate(-geometry.crop.left, -geometry.crop.top)
    canvas.concat(geometry.rotation)
    draw()
    canvas.restoreToCount(save)
}

private fun drawMarks(canvas: Canvas, bitmap: Bitmap, edits: PhotoEdits) {
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    edits.strokes.forEach { stroke ->
        ink.color = stroke.color
        if (stroke.kind == InkKind.MARKER) ink.alpha = MARKER_ALPHA
        ink.strokeWidth = stroke.thickness(bitmap.width, bitmap.height)
        stroke.lines(bitmap.width, bitmap.height).forEach { canvas.drawInk(it, ink) }
    }
    edits.texts.forEach { drawPhotoText(canvas, it, bitmap.width, bitmap.height, edits.mirrored) }
}

/** A line as thick as the [paint] says; a single point is a dot of that size. */
internal fun Canvas.drawInk(line: List<InkPoint>, paint: Paint) {
    val first = line.firstOrNull() ?: return
    if (line.size == 1) {
        paint.style = Paint.Style.FILL
        drawCircle(first.x, first.y, paint.strokeWidth / 2f, paint)
    } else {
        paint.style = Paint.Style.STROKE
        drawPath(Path().apply {
            moveTo(first.x, first.y)
            line.drop(1).forEach { lineTo(it.x, it.y) }
            if (line.last() == first) close()
        }, paint)
    }
}

/** With [exact] an Ultra HDR photo that cannot stay one is an error; otherwise it becomes an ordinary picture. */
internal fun renderPhotoEdits(bitmap: Bitmap, edits: PhotoEdits, exact: Boolean = false, coarse: CoarsePhoto? = null): Bitmap {
    val crop = EditGeometry(bitmap.width, bitmap.height, edits).crop
    return Bitmap.createBitmap(max(1, crop.width().roundToInt()), max(1, crop.height().roundToInt()), Bitmap.Config.ARGB_8888).also { output ->
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        drawPhotoEdits(canvas, bitmap, edits, RectF(0f, 0f, output.width.toFloat(), output.height.toFloat()), coarse)
        if (Build.VERSION.SDK_INT >= 34) try { output.gainmap = bitmap.gainmap?.edited(edits) } catch (failure: Exception) {
            if (exact) { output.recycle(); throw failure }
        }
    }
}

/**
 * Ultra HDR photos carry a second, small picture that says where the screen may shine brighter. It takes the same turns
 * and crop as the photo; under strokes and texts it goes dark, so that they do not glow in the shape of what they cover.
 * Hidden parts are hidden here as well, or this picture would still show them.
 */
@RequiresApi(34)
private fun Gainmap.edited(edits: PhotoEdits): Gainmap {
    val source = gainmapContents
    val crop = EditGeometry(source.width, source.height, edits).crop
    val contents = Bitmap.createBitmap(max(1, crop.width().roundToInt()), max(1, crop.height().roundToInt()), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(contents)
    canvas.drawColor(Color.BLACK)
    drawEdited(canvas, source, edits, RectF(0f, 0f, contents.width.toFloat(), contents.height.toFloat())) {
        // A map with one channel is drawn as a mask in the colour of the paint.
        val white = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE }
        canvas.drawBitmap(source, 0f, 0f, white)
        if (edits.hidden.isNotEmpty()) drawHidden(canvas, edits.hidden, coarsePhoto(source, Color.BLACK, white), source.width, source.height, colors = null, cover = Color.BLACK)
        if (edits.strokes.isNotEmpty() || edits.texts.isNotEmpty()) {
            canvas.saveLayer(null, Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(0f, 0f, 0f, 1f) }) })
            drawMarks(canvas, source, edits)
            canvas.restore()
        }
    }
    return if (Build.VERSION.SDK_INT >= 36) Gainmap(this, contents) else rebuilt(contents)
}

/** The same map with other [contents], for Android 14 and 15, which cannot copy one. */
@RequiresApi(34)
internal fun Gainmap.rebuilt(contents: Bitmap): Gainmap {
    val original = this
    return Gainmap(contents).apply {
        original.ratioMin.let { setRatioMin(it[0], it[1], it[2]) }
        original.ratioMax.let { setRatioMax(it[0], it[1], it[2]) }
        original.gamma.let { setGamma(it[0], it[1], it[2]) }
        original.epsilonSdr.let { setEpsilonSdr(it[0], it[1], it[2]) }
        original.epsilonHdr.let { setEpsilonHdr(it[0], it[1], it[2]) }
        displayRatioForFullHdr = original.displayRatioForFullHdr
        minDisplayRatioForHdrTransition = original.minDisplayRatioForHdrTransition
    }
}

/** The longest side the editor works with. Saving goes back to the photo in full size (see PhotoSaving.kt). */
internal const val WORKING_SIDE = 4096

/** Decode once, apply EXIF orientation, and bound working memory for large camera JPEGs to [maxSide]. */
internal suspend fun loadEditingBitmap(context: Context, uri: Uri, maxSide: Int = WORKING_SIDE): Bitmap = withContext(Dispatchers.IO) {
    try {
        if (Build.VERSION.SDK_INT < 28) decodeByFactory(context, uri, maxSide)
        else try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                val scale = min(1f, maxSide.toFloat() / max(info.size.width, info.size.height))
                decoder.setTargetSize(max(1, (info.size.width * scale).roundToInt()), max(1, (info.size.height * scale).roundToInt()))
            }
        } catch (refused: IOException) {
            // Android 17 lets ImageDecoder use half a gigabyte and no more, however much is free. A progressive JPEG gets there
            // from about 50 megapixels on in full size, and from about 90 when made smaller. BitmapFactory has no such limit,
            // but it fills the missing part of a damaged file with grey, so a file reported as damaged stays an error.
            if (refused is ImageDecoder.DecodeException || !fitsInFullSize(context, uri)) throw refused
            decodeByFactory(context, uri, maxSide)
        }
    } catch (memory: OutOfMemoryError) {
        throw EditException(R.string.edit_error_memory_open, memory)
    }
}

private fun decodeByFactory(context: Context, uri: Uri, maxSide: Int): Bitmap {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds); true }
        ?: throw EditException(R.string.edit_error_open_file)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw EditException(R.string.edit_error_format)
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    val bitmap = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        })
    } ?: throw EditException(R.string.edit_error_format)
    val orientation = resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
    val transform = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> setValues(floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> setValues(floatArrayOf(0f, -1f, 0f, -1f, 0f, 0f, 0f, 0f, 1f))
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
        }
    }
    return if (transform.isIdentity) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true).also { if (it !== bitmap) bitmap.recycle() }
}
