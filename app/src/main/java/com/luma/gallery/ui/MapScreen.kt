package com.luma.gallery.ui

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.TextureView
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.SatelliteAlt
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.outlined.PrivacyTip
import com.luma.gallery.R
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.luma.gallery.data.Photo
import com.luma.gallery.image.rememberThumbnailRequest
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val PHOTO_SOURCE = "luma-photo-locations"
private const val PHOTO_BUBBLES = "luma-photo-bubbles"
private const val PHOTO_COUNTS = "luma-photo-counts"
/** On the bubble of a single photo: that photo. */
private const val PHOTO_URI = "photo_uri"
/** On every bubble: whose photos a tap shows (zoom step and place in it), its number, and its size and clearness (0 to 1). */
private const val BUBBLE_LEVEL = "bubble_level"
private const val BUBBLE_INDEX = "bubble_index"
private const val BUBBLE_LABEL = "bubble_label"
private const val BUBBLE_SIZE = "bubble_size"
private const val BUBBLE_CLEAR = "bubble_clear"

/** The photos with a place, and which of them share a bubble at each zoom step; a bubble's photos are places in [photos]. */
private class PhotoBubbles(val photos: List<Photo>, val groups: BubbleGroups)

/**
 * What the map's bubbles were last set to, and whether they have come to rest there. At rest the map holds the
 * bubbles of [part] of the world: the view and one view further on every side, not a whole library's.
 */
private class ShownBubbles {
    var style: Style? = null
    var bubbles: PhotoBubbles? = null
    var level = -1
    var atRest = false
    var part: WorldPart? = null
}

/** The zoom step whose bubbles are to show, and how often the map has moved on past the bubbles it holds. */
private data class BubbleStep(val level: Int, val moves: Int)

/** From this many bubbles on, they are made ready for the map off the main thread. */
private const val ManyBubbles = 1_000

/** The full-screen button: its distance from the map's corner and its size. */
private val MapButtonInset = 14.dp
private val MapButtonSize = 44.dp

/** The compass below the full-screen button, a little narrower than it. */
private val MapCompassSize = 36.dp

/**
 * Photo locations come exclusively from photo metadata; device location is never requested. The online map loads
 * only once the user agreed ([onlineMap] true). Until then a placeholder drawn on the device asks first, and no map
 * code runs, so nothing is downloaded.
 *
 * Every place on the map is a bubble with its number of photos, a single photo too, and a tap shows its photos in a
 * sheet. A photo opened there comes with the photos of its place, [onPhotoGroupClick], so the viewer pages through
 * those. [viewerPhotoUri] is the photo the viewer shows while it is open: the place's sheet stays open beneath it and
 * keeps that photo in view.
 */
@Composable
fun PhotoMapScreen(
    photos: List<Photo>,
    hasLocationPermission: Boolean,
    onRequestLocationPermission: () -> Unit,
    onPhotoClick: (Photo) -> Unit,
    onlineMap: Boolean?,
    onOnlineMapChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onPhotoGroupClick: ((Photo, List<Photo>) -> Unit)? = null,
    viewerPhotoUri: String? = null,
) {
    if (onlineMap == true) OnlineMap(photos, hasLocationPermission, onRequestLocationPermission,
        onPhotoClick = { photo, place -> onPhotoGroupClick?.invoke(photo, place) ?: onPhotoClick(photo) },
        viewerPhotoUri = viewerPhotoUri, onTurnOff = { onOnlineMapChange(false) }, modifier = modifier)
    else MapConsent(asked = onlineMap == false, onAllow = { onOnlineMapChange(true) }, onDecline = { onOnlineMapChange(false) },
        modifier = modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OnlineMap(
    photos: List<Photo>,
    hasLocationPermission: Boolean,
    onRequestLocationPermission: () -> Unit,
    onPhotoClick: (Photo, List<Photo>) -> Unit,
    viewerPhotoUri: String?,
    onTurnOff: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val dark = LocalGalleryDarkTheme.current
    val density = LocalDensity.current.density
    val mapPreferences = remember(context) {
        context.applicationContext.getSharedPreferences("luma-map", Context.MODE_PRIVATE)
    }
    var selectedMapStyle by remember(mapPreferences) {
        mutableStateOf(GalleryMapStyle.entries.firstOrNull {
            it.name == mapPreferences.getString("basemap", null)
        } ?: GalleryMapStyle.SIMPLE)
    }
    val locatedPhotos = remember(photos) {
        photos.filter { photo ->
            val latitude = photo.latitude
            val longitude = photo.longitude
            latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite() &&
                latitude in -90.0..90.0 && longitude in -180.0..180.0
        }
    }
    // Which photos share a bubble, for every zoom step. Worked out off the main thread; until a changed library is
    // done, the map keeps the bubbles it has.
    val bubbles by produceState<PhotoBubbles?>(null, locatedPhotos) {
        value = withContext(Dispatchers.Default) {
            PhotoBubbles(locatedPhotos, BubbleGroups.of(
                DoubleArray(locatedPhotos.size) { locatedPhotos[it].longitude!! },
                DoubleArray(locatedPhotos.size) { locatedPhotos[it].latitude!! },
            ))
        }
    }
    val currentBubbles by rememberUpdatedState(bubbles)
    // The zoom step whose bubbles are to show, which follows the map's zoom, and a count that goes up when the map
    // has moved on past the part of the world it holds bubbles for. Not state the page is composed from: zooming and
    // moving the map must not compose it again.
    val bubbleSteps = remember { MutableStateFlow(BubbleStep(-1, 0)) }
    val shownBubbles = remember { ShownBubbles() }
    val animations = LocalAnimations.current
    val photosByUri = remember(locatedPhotos) { locatedPhotos.associateBy { it.uri } }
    val currentPhotos by rememberUpdatedState(photosByUri)
    val currentOnPhotoClick by rememberUpdatedState(onPhotoClick)
    var selectedUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var sourceReady by remember { mutableStateOf(false) }
    var styleRequest by remember { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    var hasFramedPhotos by remember { mutableStateOf(false) }
    var maximized by remember { mutableStateOf(false) }
    // The map draws itself afresh when it moves between the card and the full screen, and is empty until it has. A
    // picture of it, taken as the move begins, stands in: under the map in the place it leaves and in the one it comes
    // to ([still], until the map has drawn itself there), and in the card on the page behind while the map is maximized
    // ([cardStill]).
    var still by remember { mutableStateOf<Bitmap?>(null) }
    var cardStill by remember { mutableStateOf<Bitmap?>(null) }
    val switchScope = rememberCoroutineScope()
    val switching = remember { arrayOfNulls<Job>(1) }

    val mapView = remember(context) {
        MapLibre.getInstance(context)
        // A TextureView composes with AndroidView clipping and captures with the rest of the UI.
        MapView(context, MapLibreMapOptions().textureMode(true)).apply { onCreate(Bundle()) }
    }

    fun showMaximized(full: Boolean) {
        if (full == maximized || switching[0]?.isActive == true) return
        switching[0] = switchScope.launch {
            val picture = (mapView.renderView as? TextureView)?.takeIf { it.isAvailable && it.width > 0 && it.height > 0 }?.bitmap
            still = picture
            if (full) cardStill = picture
            // The place the map leaves is drawn once with the picture under the map before the map is taken out of it:
            // a window that is going keeps what it showed last.
            if (picture != null) repeat(2) { withFrameNanos { } }
            maximized = full
            if (!full) cardStill = null
        }
    }
    // The picture goes once the map has drawn itself at its new size, and after a while in any case.
    DisposableEffect(maximized) {
        val shown = still
        val main = Handler(Looper.getMainLooper())
        val drop = Runnable { if (still === shown) still = null }
        var drawn: MapView.OnDidFinishRenderingFrameListener? = null
        if (shown != null) {
            drawn = MapView.OnDidFinishRenderingFrameListener { _, _, _ ->
                val view = mapView.renderView
                if (view.width != shown.width || view.height != shown.height) {
                    // Only this one frame is waited for; the map draws many while its bubbles move.
                    drawn?.let(mapView::removeOnDidFinishRenderingFrameListener)
                    main.postDelayed(drop, MapStillAfterDrawnMillis)
                }
            }
            mapView.addOnDidFinishRenderingFrameListener(drawn)
            main.postDelayed(drop, MapStillAtMostMillis)
        }
        onDispose {
            drawn?.let(mapView::removeOnDidFinishRenderingFrameListener)
            main.removeCallbacks(drop)
        }
    }

    // Compose can enter a screen after ON_RESUME, so synchronize current state as well as events.
    // Disposal also covers switching tabs while the enclosing activity remains resumed.
    DisposableEffect(mapView, lifecycleOwner) {
        var started = false
        var resumed = false
        var destroyed = false
        fun synchronize(state: Lifecycle.State) {
            if (destroyed) return
            if (!state.isAtLeast(Lifecycle.State.RESUMED) && resumed) {
                mapView.onPause()
                resumed = false
            }
            if (!state.isAtLeast(Lifecycle.State.STARTED) && started) {
                mapView.onStop()
                started = false
            }
            if (state.isAtLeast(Lifecycle.State.STARTED) && !started) {
                mapView.onStart()
                started = true
            }
            if (state.isAtLeast(Lifecycle.State.RESUMED) && !resumed) {
                mapView.onResume()
                resumed = true
            }
        }
        val observer = LifecycleEventObserver { _, _ ->
            synchronize(lifecycleOwner.lifecycle.currentState)
        }
        val memoryCallbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            override fun onLowMemory() { if (!destroyed) mapView.onLowMemory() }
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && !destroyed) mapView.onLowMemory()
            }
        }
        val failureListener = MapView.OnDidFailLoadingMapListener {
            if (!destroyed) {
                error = resources.getString(R.string.map_error_load)
                loading = false
            }
        }
        val renderListener = MapView.OnDidFinishRenderingMapListener { fully ->
            // Only while the map is still to be reported ready. The map finishes a frame for every step of a bubble
            // motion, and asking it each time what it drew made the bubbles stutter.
            if (fully && !destroyed && (loading || error != null)) mapView.post {
                val activeMap = map
                if (!destroyed && sourceReady && style != null && activeMap != null) {
                    // Style JSON can load well before tiles and the asynchronous GeoJSON source.
                    // Only report ready once a complete native frame contains our photo pins.
                    val visibleBounds = activeMap.projection.visibleRegion.latLngBounds
                    val hasVisiblePhotos = currentPhotos.values.any { photo ->
                        visibleBounds.contains(LatLng(photo.latitude!!, photo.longitude!!))
                    }
                    val pinsRendered = !hasVisiblePhotos || activeMap.queryRenderedFeatures(
                        RectF(0f, 0f, mapView.width.toFloat(), mapView.height.toFloat()),
                        PHOTO_BUBBLES,
                    ).isNotEmpty()
                    if (pinsRendered) {
                        loading = false
                        error = null
                    }
                }
            }
        }
        var clickListener: MapLibreMap.OnMapClickListener? = null
        var moveListener: MapLibreMap.OnCameraMoveListener? = null
        var idleListener: MapLibreMap.OnCameraIdleListener? = null
        mapView.addOnDidFailLoadingMapListener(failureListener)
        mapView.addOnDidFinishRenderingMapListener(renderListener)
        context.applicationContext.registerComponentCallbacks(memoryCallbacks)
        lifecycleOwner.lifecycle.addObserver(observer)
        synchronize(lifecycleOwner.lifecycle.currentState)
        mapView.getMapAsync { readyMap ->
            if (!destroyed) {
                readyMap.uiSettings.apply {
                    isLogoEnabled = false
                    isAttributionEnabled = false // Clickable attribution is below the map controls.
                    // MapLibre's compass is 48 dp, wider than the full-screen button above it.
                    compassImage?.let { image ->
                        val size = (MapCompassSize.value * density).roundToInt()
                        setCompassImage(LayerDrawable(arrayOf(image)).apply { setLayerSize(0, size, size) })
                    }
                }
                val firstPhoto = currentPhotos.values.firstOrNull()
                val initialTarget = firstPhoto?.let { LatLng(it.latitude!!, it.longitude!!) } ?: LatLng(0.0, 0.0)
                // Avoid downloading a world of labels before framing a local photo collection.
                readyMap.moveCamera(CameraUpdateFactory.newLatLngZoom(initialTarget, if (firstPhoto == null) 1.0 else 12.0))
                // The bubbles follow the zoom, while the map moves and once it has stopped.
                fun followCamera() {
                    val last = bubbleSteps.value
                    // Moved on past the part of the world the map holds bubbles for: it is handed those around the view.
                    val held = shownBubbles.part
                    val movedOn = shownBubbles.atRest && held != null && !held.holds(viewOf(readyMap))
                    bubbleSteps.value = BubbleStep(bubbleLevelAt(readyMap.zoom), if (movedOn) last.moves + 1 else last.moves)
                }
                moveListener = MapLibreMap.OnCameraMoveListener { followCamera() }
                idleListener = MapLibreMap.OnCameraIdleListener { followCamera() }
                readyMap.addOnCameraMoveListener(moveListener!!)
                readyMap.addOnCameraIdleListener(idleListener!!)
                followCamera()
                // The photos under a point of the map view, all of a bubble's; shows them in the place's sheet, a single
                // photo too. False when there are none.
                fun openPhotosAt(screen: PointF): Boolean {
                    val activeStyle = readyMap.style ?: return false
                    if (activeStyle.getSource(PHOTO_SOURCE) == null) return false
                    val shown = currentBubbles ?: return false
                    val radius = 20 * density
                    val hits = readyMap.queryRenderedFeatures(
                        RectF(screen.x - radius, screen.y - radius, screen.x + radius, screen.y + radius),
                        PHOTO_BUBBLES,
                    ).mapNotNull { hit ->
                        if (!hit.hasProperty(BUBBLE_LEVEL) || !hit.hasProperty(BUBBLE_INDEX)) null
                        else hit.getNumberProperty(BUBBLE_LEVEL).toInt() to hit.getNumberProperty(BUBBLE_INDEX).toInt()
                    }.distinct().filter { (level, index) -> index in 0 until shown.groups.level(level).size }
                    // A bubble of several photos shows its own. At the closest zoom, single photos lying on top of each
                    // other still open as a browsable group.
                    val group = hits.firstOrNull { (level, index) -> shown.groups.level(level).count[index] > 1 }
                    val tappedUris = (group?.let(::listOf) ?: hits)
                        .flatMap { (level, index) -> shown.groups.photos(level, index) }.distinct()
                        .mapNotNull { shown.photos.getOrNull(it)?.uri }.filter { it in currentPhotos }
                    if (tappedUris.isEmpty()) return false
                    selectedUris = tappedUris
                    return true
                }
                // MapLibre reports a tap only once it cannot become a double tap, 0.3 s after the finger lifts. A tap
                // on a photo is answered as the finger lifts instead, and MapLibre's later report of it is skipped.
                val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
                var tapStart: PointF? = null
                var tapStartTime = 0L
                var tapAnswered = false
                mapView.setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            tapStart = PointF(event.x, event.y)
                            tapStartTime = event.eventTime
                            tapAnswered = false
                        }
                        MotionEvent.ACTION_MOVE -> tapStart?.let { start ->
                            if (hypot(event.x - start.x, event.y - start.y) > touchSlop) tapStart = null
                        }
                        MotionEvent.ACTION_UP -> if (tapStart != null &&
                            event.eventTime - tapStartTime < ViewConfiguration.getLongPressTimeout()) {
                            tapAnswered = openPhotosAt(PointF(event.x, event.y))
                        }
                        MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> tapStart = null
                    }
                    false
                }
                clickListener = MapLibreMap.OnMapClickListener { location ->
                    if (tapAnswered) {
                        tapAnswered = false
                        true
                    } else openPhotosAt(readyMap.projection.toScreenLocation(location))
                }
                readyMap.addOnMapClickListener(clickListener!!)
                map = readyMap
            }
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            context.applicationContext.unregisterComponentCallbacks(memoryCallbacks)
            mapView.removeOnDidFailLoadingMapListener(failureListener)
            mapView.removeOnDidFinishRenderingMapListener(renderListener)
            clickListener?.let { map?.removeOnMapClickListener(it) }
            moveListener?.let { map?.removeOnCameraMoveListener(it) }
            idleListener?.let { map?.removeOnCameraIdleListener(it) }
            mapView.setOnTouchListener(null)
            synchronize(Lifecycle.State.CREATED)
            destroyed = true
            mapView.onDestroy()
            map = null
            style = null
            sourceReady = false
            styleRequest++
        }
    }

    LaunchedEffect(map, dark, retry, selectedMapStyle) {
        val activeMap = map ?: return@LaunchedEffect
        error = null
        loading = true
        style = null
        sourceReady = false
        val request = ++styleRequest
        // Changing the style on the same map preserves its camera and gesture state.
        activeMap.setStyle(galleryMapStyle(selectedMapStyle, dark)) { loadedStyle ->
            if (!mapView.isDestroyed && request == styleRequest) {
                addPhotoLayers(loadedStyle, dark)
                style = loadedStyle
                error = null
            }
        }
        delay(30_000)
        if (request == styleRequest && loading) {
            loading = false
            error = resources.getString(R.string.map_error_slow)
        }
    }

    LaunchedEffect(style, locatedPhotos) {
        if (style != null && !hasFramedPhotos && locatedPhotos.isNotEmpty()) {
            map?.let {
                fitPhotoLocations(it, locatedPhotos, density, animate = false)
                bubbleSteps.value = bubbleSteps.value.copy(level = bubbleLevelAt(it.zoom))
            }
            hasFramedPhotos = true
        }
    }

    // The bubbles of the zoom step in view. One step in or out, with Animations on (Settings), they fly apart or
    // together on the way (see BubbleMotion): the map is handed the bubbles anew for every frame of it, and they
    // follow the map meanwhile, being places on it. Everything else shows the new bubbles at once: a changed library,
    // a new map style, a jump over several steps, and a step that comes while bubbles are still under way.
    //
    // The map is handed the bubbles in view and one view further on every side, so a large library costs no more than
    // a small one; when the map has moved on past those, it is handed the ones around the new view.
    LaunchedEffect(style, bubbles, animations) {
        val activeStyle = style ?: return@LaunchedEffect
        val activeMap = map ?: return@LaunchedEffect
        val set = bubbles ?: return@LaunchedEffect
        val source = activeStyle.getSourceAs<GeoJsonSource>(PHOTO_SOURCE) ?: return@LaunchedEffect
        val shown = shownBubbles
        // A new step or move breaks off what the one before it was still doing.
        bubbleSteps.collectLatest { step ->
            val level = step.level
            if (level < 0) return@collectLatest
            val oneStep = shown.atRest && shown.style === activeStyle && shown.bubbles === set && abs(shown.level - level) == 1
            val motion = if (animations && oneStep) {
                val around = viewOf(activeMap).grown(1.0)
                BubbleMotion(set.groups, shown.level, level) { x, y -> around.holds(x, y) }.takeIf { it.moves }
            } else null
            shown.style = activeStyle
            shown.bubbles = set
            shown.level = level
            shown.atRest = false
            if (motion != null) {
                animate(0f, motion.millis.toFloat(), animationSpec = tween(motion.millis, easing = LinearEasing)) { elapsed, _ ->
                    // A new map style takes the source with it.
                    if (style === activeStyle) source.setGeoJson(bubbleFeatures(motion.at(elapsed), set))
                }
            }
            // Around the view as it is now: the map may have moved on while the bubbles did.
            val part = viewOf(activeMap).grown(1.0)
            val atRest = restingBubbles(set.groups, level, part)
            val resting = if (atRest.size < ManyBubbles) bubbleFeatures(atRest, set) else withContext(Dispatchers.Default) { bubbleFeatures(atRest, set) }
            // The map only takes its bubbles on the main thread, wherever this goes on after work elsewhere.
            withContext(Dispatchers.Main.immediate) {
                if (style === activeStyle) {
                    source.setGeoJson(resting)
                    shown.part = part
                    shown.atRest = true
                    sourceReady = true
                }
            }
        }
    }

    // Keep the native view and its lifecycle above both hosts. Moving it into a dialog
    // expands the viewport without reloading the style, resetting the camera, or
    // creating a second map behind the full-screen window.
    // Embedded, the map is a card inside the already inset library; only full screen reaches under the system bars.
    val safeDrawing = WindowInsets.safeDrawing
    val composeDensity = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val insetTop = if (maximized) safeDrawing.getTop(composeDensity) else 0
    val insetLeft = if (maximized) safeDrawing.getLeft(composeDensity, layoutDirection) else 0
    val insetRight = if (maximized) safeDrawing.getRight(composeDensity, layoutDirection) else 0
    // The compass (shown once the map is turned) sits below the full-screen button, centred on it.
    LaunchedEffect(map, insetTop, insetLeft, insetRight) {
        val side = ((MapButtonInset + (MapButtonSize - MapCompassSize) / 2).value * density).roundToInt()
        val top = ((MapButtonInset + MapButtonSize + 8.dp).value * density).roundToInt()
        map?.uiSettings?.setCompassMargins(insetLeft + side, insetTop + top, insetRight + side, 0)
    }
    // The question before loading already explained the map; the shield button reopens it and turns the map off.
    var privacyNoteVisible by remember { mutableStateOf(false) }
    val mapDescription = stringResource(R.string.map_description)
    val mapState = stringResource(when {
        error != null -> R.string.map_unavailable
        loading -> R.string.map_loading_state
        else -> R.string.map_ready
    })
    // [full]: over the whole screen, or else as the card. [live]: with the map itself, or else only its picture, as the
    // card on the page behind the maximized map.
    val mapContent: @Composable (Boolean, Boolean) -> Unit = { full, live ->
        val edgeInsets = if (full) Modifier.windowInsetsPadding(safeDrawing) else Modifier
        // Embedded, the map is a rounded card like the other tiles; full screen it reaches the edges.
        Box((if (full) Modifier.fillMaxSize() else modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)))
            .background(MaterialTheme.colorScheme.background).then(if (live) Modifier.testTag("photo-map").semantics {
            contentDescription = mapDescription
            stateDescription = mapState
        } else Modifier.clearAndSetSemantics { })) {
            (if (live) still else cardStill)?.let { MapStill(it) }
            if (live) AndroidView(factory = {
                (mapView.parent as? ViewGroup)?.removeView(mapView)
                mapView
            }, modifier = Modifier.fillMaxSize())
    
            FilledTonalIconButton(
                onClick = { showMaximized(!full) },
                modifier = Modifier.align(Alignment.TopEnd).then(edgeInsets)
                    .padding(MapButtonInset).size(MapButtonSize).testTag("map-maximize"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    if (full) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                    stringResource(if (full) R.string.map_restore else R.string.map_maximize),
                )
            }
    
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .then(edgeInsets).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (privacyNoteVisible) {
                    MapMessageCard(
                        title = stringResource(R.string.map_privacy_title),
                        message = stringResource(R.string.map_privacy_body),
                        action = stringResource(R.string.action_got_it),
                        onAction = { privacyNoteVisible = false },
                        secondaryAction = stringResource(R.string.map_turn_off),
                        onSecondaryAction = onTurnOff,
                        icon = Icons.Outlined.PrivacyTip,
                        modifier = Modifier.testTag("map-privacy-note"),
                    )
                }
                if (error != null) {
                    MapMessageCard(
                        title = stringResource(R.string.map_unavailable),
                        message = error!!,
                        action = stringResource(R.string.action_retry),
                        onAction = { retry++ },
                        secondaryAction = if (selectedMapStyle == GalleryMapStyle.SATELLITE) stringResource(R.string.map_use_simple) else null,
                        onSecondaryAction = {
                            selectedMapStyle = GalleryMapStyle.SIMPLE
                            mapPreferences.edit().putString("basemap", GalleryMapStyle.SIMPLE.name).apply()
                        },
                    )
                }
                if (!hasLocationPermission) {
                    MapMessageCard(
                        title = stringResource(R.string.map_unlock_title),
                        message = stringResource(R.string.map_unlock_message),
                        action = stringResource(R.string.map_unlock_action),
                        onAction = onRequestLocationPermission,
                    )
                } else if (locatedPhotos.isEmpty()) {
                    MapMessageCard(
                        title = stringResource(R.string.map_no_locations_title),
                        message = stringResource(if (photos.isEmpty()) R.string.map_no_photos_message else R.string.map_no_gps_message),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                    shadowElevation = 3.dp,
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            GalleryMapStyle.entries.forEach { option ->
                                FilterChip(
                                    selected = selectedMapStyle == option,
                                    onClick = {
                                        selectedMapStyle = option
                                        mapPreferences.edit().putString("basemap", option.name).apply()
                                    },
                                    label = { Text(stringResource(option.labelRes), style = MaterialTheme.typography.bodySmall) },
                                    leadingIcon = {
                                        Icon(if (option == GalleryMapStyle.SIMPLE) Icons.Outlined.Map else Icons.Outlined.SatelliteAlt,
                                            null, Modifier.size(17.dp))
                                    },
                                    modifier = Modifier.weight(1f).testTag("map-style-${option.name.lowercase()}"),
                                )
                            }
                            FilledTonalIconButton(
                                onClick = { map?.let { fitPhotoLocations(it, locatedPhotos, density) } },
                                enabled = map != null && locatedPhotos.isNotEmpty(),
                                modifier = Modifier.size(42.dp), shape = RoundedCornerShape(13.dp),
                            ) {
                                Icon(Icons.Outlined.ZoomOutMap, stringResource(R.string.map_fit), Modifier.size(21.dp))
                            }
                            FilledTonalIconButton(
                                onClick = { privacyNoteVisible = !privacyNoteVisible },
                                modifier = Modifier.size(42.dp).testTag("map-privacy-info"), shape = RoundedCornerShape(13.dp),
                            ) {
                                Icon(Icons.Outlined.PrivacyTip, stringResource(R.string.map_privacy_show), Modifier.size(20.dp))
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(pluralStringResource(R.plurals.map_photo_count, locatedPhotos.size, locatedPhotos.size),
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (loading) {
                                Text(stringResource(R.string.map_loading), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(7.dp))
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            }
                        }
                        MapAttribution(selectedMapStyle)
                    }
                }
            }
        }
    }
    if (maximized) {
        // The page behind keeps its card, with the map's picture, while the full-screen map grows in over it.
        mapContent(false, false)
        GalleryDialog(
            onDismissRequest = { showMaximized(false) },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
            grow = true,
        ) {
            Box(Modifier.fillMaxSize().testTag("full-screen-map")) { mapContent(true, true) }
        }
    } else {
        mapContent(false, true)
    }

    val selectedPhotos = selectedUris.mapNotNull { currentPhotos[it] }
    // While the sheet slides away it keeps the photos it showed. A photo opened from it opens the viewer on top, which
    // pages through this place; the sheet stays as it was beneath, so Back returns to it.
    GallerySheet(selectedPhotos.ifEmpty { null }, onDismiss = { selectedUris = emptyList() }, skipPartiallyExpanded = false,
        containerColor = BottomSheetDefaults.ContainerColor) { shownPhotos ->
        val grid = remember(shownPhotos.map { it.uri }) { LazyGridState() }
        // How much of the grid is on screen: at half height the lower part of the sheet, and of the grid with it, lies
        // below the screen's edge.
        val gridOnScreen = remember { mutableIntStateOf(Int.MAX_VALUE) }
        // The photo paged to in the viewer is in view when the viewer closes.
        LaunchedEffect(viewerPhotoUri) {
            val index = shownPhotos.indexOfFirst { it.uri == viewerPhotoUri }
            if (index < 0) return@LaunchedEffect
            val layout = grid.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
            val end = minOf(layout.viewportEndOffset, gridOnScreen.intValue)
            if (item == null || item.offset.y < 0 || item.offset.y + item.size.height > end) grid.scrollToItem(index)
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.map_place_title), style = MaterialTheme.typography.titleLarge)
                Text(pluralStringResource(R.plurals.map_place_count, shownPhotos.size, shownPhotos.size), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { selectedUris = emptyList() }) { Icon(Icons.Outlined.Close, stringResource(R.string.map_place_close)) }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).padding(16.dp).testTag("map-place-photos")
                .onGloballyPositioned { gridOnScreen.intValue = it.boundsInWindow().height.roundToInt() },
            state = grid,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(shownPhotos, key = { it.uri }) { photo ->
                Box(
                    modifier = Modifier.fillMaxWidth().height(116.dp).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable { currentOnPhotoClick(photo, shownPhotos) },
                ) {
                    AsyncImage(model = rememberThumbnailRequest(photo), contentDescription = photo.name, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize())
                    if (photo.rating > 0) {
                        Text("★ ${photo.rating}", color = Color.White, fontSize = 11.sp,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                                .clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 6.dp, vertical = 3.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapMessageCard(
    title: String,
    message: String,
    action: String? = null,
    onAction: () -> Unit = {},
    secondaryAction: String? = null,
    onSecondaryAction: () -> Unit = {},
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp), modifier = modifier) {
        Column(Modifier.padding(17.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                icon?.let { Icon(it, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) }
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(5.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (action != null) {
                Spacer(Modifier.height(8.dp))
                // Two longer labels (for example in German) wrap onto a second line instead of being cut off.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onAction) { Text(action) }
                    if (secondaryAction != null) {
                        TextButton(onClick = onSecondaryAction) { Text(secondaryAction) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapAttribution(mapStyle: GalleryMapStyle) {
    val uriHandler = LocalUriHandler.current
    if (mapStyle == GalleryMapStyle.SATELLITE) {
        Column {
            Text(SATELLITE_CREDIT, fontSize = 9.sp, lineHeight = 12.sp, letterSpacing = 0.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { uriHandler.openUri("https://cloudless.eox.at/") }.padding(vertical = 2.dp))
            Text(SATELLITE_DATA_CREDIT, fontSize = 9.sp, lineHeight = 12.sp, letterSpacing = 0.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("CC BY-NC-SA 4.0", fontSize = 9.sp, lineHeight = 12.sp, letterSpacing = 0.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { uriHandler.openUri(SATELLITE_LICENSE_URL) }.padding(vertical = 3.dp))
                Text(stringResource(R.string.map_fonts_credit), fontSize = 9.sp, lineHeight = 12.sp, letterSpacing = 0.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { uriHandler.openUri("https://openfreemap.org/") }.padding(vertical = 3.dp))
            }
        }
        return
    }
    val sources = listOf(
        "OpenFreeMap" to "https://openfreemap.org/",
        "© OpenMapTiles" to "https://openmaptiles.org/",
        "© OpenStreetMap" to "https://www.openstreetmap.org/copyright",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        sources.forEach { (label, url) ->
            Text(label, fontSize = 9.sp, lineHeight = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { uriHandler.openUri(url) }.padding(vertical = 4.dp))
        }
    }
}

/** The bubbles as the map takes them: each a point with what its two layers draw it from. */
private fun bubbleFeatures(bubbles: List<DrawnBubble>, set: PhotoBubbles): FeatureCollection = FeatureCollection.fromFeatures(
    bubbles.map { bubble ->
        Feature.fromGeometry(Point.fromLngLat(longitudeAt(bubble.x), latitudeAt(bubble.y))).apply {
            addNumberProperty(BUBBLE_LEVEL, bubble.level)
            addNumberProperty(BUBBLE_INDEX, bubble.index)
            addStringProperty(BUBBLE_LABEL, bubbleLabel(bubble.count))
            addNumberProperty(BUBBLE_SIZE, bubble.size)
            addNumberProperty(BUBBLE_CLEAR, bubble.clear)
            val level = set.groups.level(bubble.level)
            if (level.count[bubble.index] == 1) set.photos.getOrNull(level.photo[bubble.index])?.let { addStringProperty(PHOTO_URI, it.uri) }
        }
    },
)

/** The part of the square world map (see [BubbleLevel]) in the map's view. */
private fun viewOf(map: MapLibreMap): WorldPart {
    val bounds = map.projection.visibleRegion.latLngBounds
    val west = worldX(bounds.longitudeWest)
    val east = worldX(bounds.longitudeEast)
    // Zoomed far out the view holds the world more than once, or runs over its edge: all of it counts as in view.
    if (east - west <= 0 || east - west >= 1) return WorldPart.Whole
    return WorldPart(west, worldY(bounds.latitudeNorth), east, worldY(bounds.latitudeSouth))
}

private fun addPhotoLayers(style: Style, dark: Boolean) {
    val sage = android.graphics.Color.parseColor(if (dark) "#BDCEA5" else "#476747")
    val ink = android.graphics.Color.parseColor(if (dark) "#17261E" else "#FFFDF4")
    // The app groups the photos into bubbles itself (see BubbleGroups) and hands the map the bubbles, not the photos.
    style.addSource(GeoJsonSource(PHOTO_SOURCE, FeatureCollection.fromFeatures(emptyList())))
    val size = Expression.get(BUBBLE_SIZE)
    val clear = Expression.get(BUBBLE_CLEAR)
    // A single photo is the same bubble as a group, with the count 1.
    style.addLayer(CircleLayer(PHOTO_BUBBLES, PHOTO_SOURCE).apply {
        setProperties(
            PropertyFactory.circleColor(sage), PropertyFactory.circleRadius(Expression.product(Expression.literal(23f), size)),
            PropertyFactory.circleStrokeColor(ink), PropertyFactory.circleStrokeWidth(3f),
            PropertyFactory.circleOpacity(clear), PropertyFactory.circleStrokeOpacity(clear),
        )
    })
    style.addLayer(SymbolLayer(PHOTO_COUNTS, PHOTO_SOURCE).apply {
        setProperties(
            PropertyFactory.textField(Expression.get(BUBBLE_LABEL)),
            PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
            PropertyFactory.textSize(Expression.product(Expression.literal(13f), size)), PropertyFactory.textColor(ink),
            PropertyFactory.textOpacity(clear),
            PropertyFactory.textAllowOverlap(true), PropertyFactory.textIgnorePlacement(true),
        )
    })
}

private fun fitPhotoLocations(map: MapLibreMap, photos: List<Photo>, density: Float, animate: Boolean = true) {
    if (photos.isEmpty()) return
    val coordinates = photos.map { LatLng(it.latitude!!, it.longitude!!) }.distinctBy { it.latitude to it.longitude }
    val camera = if (coordinates.size == 1) {
        CameraUpdateFactory.newLatLngZoom(coordinates.first(), 12.0)
    } else {
        val bounds = LatLngBounds.Builder().includes(coordinates).build()
        val padding = minOf(100 * density, map.width * 0.15f, map.height * 0.18f).toInt().coerceAtLeast(0)
        CameraUpdateFactory.newLatLngBounds(bounds, padding)
    }
    if (animate) map.animateCamera(camera) else map.moveCamera(camera)
}

/** How long the map's picture stays after the map has drawn itself in its new place, for that to reach the screen. */
private const val MapStillAfterDrawnMillis = 50L

/** The longest the map's picture stays when the map does not draw itself. */
private const val MapStillAtMostMillis = 3_000L

/**
 * The map as it was drawn a moment ago, at its real size around the middle of its place. The map keeps its middle when
 * its size changes, so that is where it draws the same again.
 */
@Composable
private fun MapStill(picture: Bitmap) {
    Image(remember(picture) { picture.asImageBitmap() }, null, Modifier.fillMaxSize().testTag("map-still"),
        alignment = Alignment.Center, contentScale = ContentScale.None)
}
