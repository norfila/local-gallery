package com.luma.gallery.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.unit.IntSize
import com.luma.gallery.data.Photo
import com.luma.gallery.image.PLAIN_ZOOM_LIMIT
import com.luma.gallery.image.PixelRect
import com.luma.gallery.image.PlaneMap
import com.luma.gallery.image.SharpPart
import com.luma.gallery.image.SharpPartReader
import com.luma.gallery.image.SharpPlan
import com.luma.gallery.image.fittedPicture
import com.luma.gallery.image.planAroundPart
import com.luma.gallery.image.planSharpPart
import com.luma.gallery.image.sameProportions
import com.luma.gallery.image.sharpPartBudget
import com.luma.gallery.image.sharpZoomLimit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Sharp zoom on one photo page (Settings / Appearance): the part of the photo on screen, read from the file at the detail
 * the zoom needs and drawn in place of Coil's page-sized picture, which turns soft when enlarged; a wider part at half the
 * detail around it, so that moves and zoom-outs show detail at once; and how far the photo may be zoomed. The math is in
 * image/SharpZoomMath.kt, the reading in image/SharpPartReader.kt.
 *
 * Parts are replaced and released on the main thread: off the screen by then, as the next frame draws the new state, and
 * a frame being drawn keeps its own hold on the old picture.
 */
@Stable
internal class SharpDetail {
    private var shown by mutableStateOf<Shown?>(null)
    private var shownAround by mutableStateOf<Shown?>(null)

    /** The sharp part on screen, if any. */
    val part: SharpPart? get() = shown?.part

    /** The part around it at half the detail, if any, drawn where the sharp part does not reach. */
    val around: SharpPart? get() = shownAround?.part

    /** How far a pinch may zoom: [PLAIN_ZOOM_LIMIT] until the photo's parts can be read, then up to twice its real size. */
    var maxZoom by mutableFloatStateOf(PLAIN_ZOOM_LIMIT)

    /** Puts [next] on screen as the sharp part, placed by [toPage] (from the shown photo's pixels to the page's), and releases the one it replaces. */
    fun show(next: SharpPart, toPage: PlaneMap) {
        val previous = shown
        shown = Shown(next, toPage)
        previous?.part?.release()
    }

    /** Puts [next] on screen as the part around the sharp one, and releases the one it replaces. */
    fun showAround(next: SharpPart, toPage: PlaneMap) {
        val previous = shownAround
        shownAround = Shown(next, toPage)
        previous?.part?.release()
    }

    /** Makes the part around the sharp one the sharp part, once it covers the view in enough detail, as after a zoom-out. */
    fun promoteAround() {
        val next = shownAround ?: return
        val previous = shown
        shown = next
        shownAround = null
        previous?.part?.release()
    }

    fun clearAround() {
        val previous = shownAround ?: return
        shownAround = null
        previous.part.release()
    }

    fun clear() {
        clearAround()
        val previous = shown ?: return
        shown = null
        previous.part.release()
    }

    /**
     * Draws the photo, in the page's pixels: Coil's picture with [drawPicture] where no part covers it, the part around
     * where the sharp part does not, and the sharp part. So each pixel shows one of them, and see-through pixels of a PNG
     * or WebP do not add up where they would be drawn twice. Each clip stops a page pixel short of the part's edges: the
     * two overlap there, so that no gap opens between them.
     */
    fun draw(canvas: android.graphics.Canvas, drawPicture: () -> Unit) {
        val sharp = shown?.takeUnless { it.part.picture.isRecycled }
        val around = shownAround?.takeUnless { it.part.picture.isRecycled }
        canvas.save()
        sharp?.let { canvas.clipOutRect(it.inner) }
        around?.let { canvas.clipOutRect(it.inner) }
        drawPicture()
        canvas.restore()
        if (around != null) {
            canvas.save()
            sharp?.let { canvas.clipOutRect(it.inner) }
            canvas.drawBitmap(around.part.picture, around.matrix, SharpPaint)
            canvas.restore()
        }
        sharp?.let { canvas.drawBitmap(it.part.picture, it.matrix, SharpPaint) }
    }

    private class Shown(val part: SharpPart, toPage: PlaneMap) {
        val matrix = Matrix().apply {
            val map = toPage.after(part.toShown)
            setValues(floatArrayOf(map.a.toFloat(), map.b.toFloat(), map.tx.toFloat(), map.c.toFloat(), map.d.toFloat(), map.ty.toFloat(), 0f, 0f, 1f))
        }

        /** Where the part lands on the page, a page pixel in from each edge. */
        val inner = RectF(0f, 0f, part.picture.width.toFloat(), part.picture.height.toFloat()).also {
            matrix.mapRect(it)
            it.inset(1f, 1f)
        }
    }
}

/** Smooth when a part is drawn larger or smaller than it was read, like the picture under it. */
private val SharpPaint = Paint(Paint.FILTER_BITMAP_FLAG)

/**
 * Draws [detail]'s parts in place of the picture under them (see [SharpDetail.draw]). Put it after the picture's zoom (its
 * `graphicsLayer`), so the parts are zoomed and moved with the fingers like the picture: pinching enlarges what is there,
 * and new detail comes once the view is still.
 */
internal fun Modifier.drawSharpDetail(detail: SharpDetail): Modifier = drawWithContent {
    drawIntoCanvas { canvas -> detail.draw(canvas.nativeCanvas) { drawContent() } }
}

/**
 * Reads parts of [photo] into [detail] while it is zoomed, as long as [enabled]. The file is opened once, when the photo
 * has been on screen for a moment or zooming starts. Each time the zoomed view has been still for a moment, also with
 * the fingers still down, the sharp part is read for it where needed, then the part around it. [page] is the page's size
 * and [picture] the size of Coil's picture on it, null until that is a still picture.
 *
 * Nothing is read for photos whose files Android cannot read in parts or that hold something other than the picture
 * shows; they keep the plain zoom up to [PLAIN_ZOOM_LIMIT]. Phones Android counts as low on memory get no part around.
 * Everything is let go when the page is left, the photo or the page's size changes, or sharp zoom is switched off.
 */
@Composable
internal fun ReadSharpParts(detail: SharpDetail, photo: Photo, enabled: Boolean, page: IntSize, picture: IntSize?, scale: () -> Float, offset: () -> Offset) {
    val context = LocalContext.current
    LaunchedEffect(detail, photo.uri, enabled, page, picture) {
        if (!enabled || picture == null || page.width <= 0 || page.height <= 0) return@LaunchedEffect
        // Opened once the photo has been on screen for a moment, or at once when zooming starts, so the photo's own
        // limit is known before a pinch reaches the plain one. Photos swiped past quickly are never opened.
        withTimeoutOrNull(OPEN_AFTER_MILLIS) { snapshotFlow { scale() > 1f }.first { it } }
        val effect = coroutineContext.job
        val lowMemory = lowMemory(context)
        // Two readers of the file, so that reading around the view never holds up the next sharp part. Not abandoned
        // halfway: whatever opens is closed below.
        val (reader, aroundReader) = withContext(NonCancellable + Dispatchers.IO) {
            val uri = Uri.parse(photo.uri)
            val reader = SharpPartReader.open(context, uri)
            val aroundReader = if (reader == null || lowMemory) null else SharpPartReader.open(context, uri)?.let { other ->
                // Unless the file changed in between.
                if (other.turn == reader.turn && other.shownWidth == reader.shownWidth && other.shownHeight == reader.shownHeight) other
                else { other.close(); null }
            }
            reader to aroundReader
        }
        if (reader == null) return@LaunchedEffect
        try {
            ensureActive()
            if (!sameProportions(reader.shownWidth, reader.shownHeight, picture.width, picture.height)) return@LaunchedEffect
            val width = reader.shownWidth
            val height = reader.shownHeight
            detail.maxZoom = sharpZoomLimit(page.width, page.height, picture.width, picture.height, width, height)
            val budget = sharpPartBudget(page.width, page.height, lowMemory)
            val bounds = fittedPicture(page.width, page.height, picture.width, picture.height)
            val toPage = PlaneMap.scaleThenShift(bounds.width.toDouble() / width, bounds.height.toDouble() / height,
                bounds.left.toDouble(), bounds.top.toDouble())
            // The sharp plan of the view once it is served: what the part around is planned from.
            val served = MutableStateFlow<SharpPlan?>(null)
            // Returns only once both are done, every read included, so that the readers are closed after them.
            coroutineScope {
                launch {
                    snapshotFlow { scale() to offset() }.collectLatest { (zoom, moved) ->
                        val plan = planSharpPart(page.width, page.height, picture.width, picture.height, width, height, zoom, moved.x, moved.y, budget)
                        if (plan == null) {
                            served.value = null
                            detail.clear()
                            return@collectLatest
                        }
                        if (detail.part?.serves(plan) != true) {
                            // Zoomed out within the part around: it is as sharp as the view needs, with nothing to read.
                            if (detail.around?.serves(plan) == true) detail.promoteAround() else {
                                delay(SETTLE_MILLIS)
                                // A read once started runs to its end, even when the view moves on meanwhile: what it
                                // brings is still a sharp part of the photo in its right place, shown until the next one
                                // replaces it.
                                withContext(NonCancellable) {
                                    val part = withContext(Dispatchers.IO) { reader.read(plan) } ?: return@withContext
                                    if (effect.isActive) detail.show(part, toPage) else part.release()
                                }
                            }
                        }
                        // Not for a view the fingers have already left.
                        currentCoroutineContext().ensureActive()
                        served.value = plan
                    }
                }
                if (aroundReader != null) launch {
                    served.collectLatest { sharp ->
                        // Let go once the picture alone is enough again, or when it is all behind the sharp part. Kept
                        // otherwise, also where nothing new is read around (zoomed out, it may become the sharp part).
                        val sharpPart = detail.part
                        val aroundPart = detail.around
                        if (aroundPart != null && (sharp == null || sharpPart != null && sharpPart.sampleSize <= aroundPart.sampleSize &&
                                sharpPart.reach.contains(aroundPart.reach))) detail.clearAround()
                        val plan = sharp?.let { planAroundPart(it, picture.width, width, height, budget) } ?: return@collectLatest
                        // The parts on screen already reach far enough, in enough detail.
                        if (detail.part?.serves(plan) == true || detail.around?.serves(plan) == true) return@collectLatest
                        delay(SETTLE_MILLIS)
                        withContext(NonCancellable) {
                            val part = withContext(Dispatchers.IO) { aroundReader.read(plan) } ?: return@withContext
                            if (effect.isActive) detail.showAround(part, toPage) else part.release()
                        }
                    }
                }
            }
        } finally {
            detail.clear()
            detail.maxZoom = PLAIN_ZOOM_LIMIT
            withContext(NonCancellable + Dispatchers.IO) {
                reader.close()
                aroundReader?.close()
            }
        }
    }
}

/** A view is still once it has not changed for this long; a pinch or move in progress changes it every frame. */
private const val SETTLE_MILLIS = 80L

/** How long a photo is on screen before its file is opened for parts, unless zooming starts sooner. */
private const val OPEN_AFTER_MILLIS = 400L

private fun lowMemory(context: Context): Boolean = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true

/**
 * For tests: a photo page's zoom, how far it may go, the sharp part on screen (a sample size of 0 for none), the move, and
 * the part around the sharp one.
 */
internal data class ViewerZoom(
    val scale: Float, val maxZoom: Float, val sharpSampleSize: Int, val sharpArea: PixelRect?, val offset: Offset,
    val aroundSampleSize: Int = 0, val aroundArea: PixelRect? = null,
)

internal val ViewerZoomKey = SemanticsPropertyKey<ViewerZoom>("ViewerZoom")
