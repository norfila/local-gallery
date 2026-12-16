package com.luma.gallery.ui

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.luma.gallery.R
import com.luma.gallery.data.Photo
import com.luma.gallery.image.rememberThumbnailRequest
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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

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

/** Between the map's buttons. */
private val MapButtonGap = 10.dp
private val MapKindCardWidth = 236.dp
// How long a map type chosen in the card shows as chosen before the card closes.
private const val MapKindShowChosenMillis = 250

/** How long the credits show in the map's corner before they fold into their button. */
private const val MapCreditsShownMillis = 5_000L

/** The compass below the map's buttons at the top, a little narrower than they are. */
private val MapCompassSize = 36.dp

/**
 * Photo locations come exclusively from photo metadata; device location is never requested. The online map loads
 * only once the user agreed ([onlineMap] true). Until then a placeholder drawn on the device asks first, and no map
 * code runs, so nothing is downloaded.
 *
 * Every place on the map is a bubble with its number of photos, a single photo too, and a tap shows its photos in a
 * sheet. A photo opened there comes with the photos of its place, [onPhotoGroupClick], so the viewer pages through
 * those. [viewerPhotoUri] is the photo the viewer shows while it is open: the place's sheet stays open beneath it and
 * keeps that photo in view. With [shown] false the map is kept but put away: stopped, not placed, and with nothing of
 * it open, so it is back at once, where it was left.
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
    onMaximizedChange: (Boolean) -> Unit = {},
    shown: Boolean = true,
) {
    if (onlineMap == true) OnlineMap(photos, hasLocationPermission, onRequestLocationPermission,
        onPhotoClick = { photo, place -> onPhotoGroupClick?.invoke(photo, place) ?: onPhotoClick(photo) },
        viewerPhotoUri = viewerPhotoUri, onTurnOff = { onOnlineMapChange(false) }, modifier = modifier,
        onMaximizedChange = onMaximizedChange, shown = shown)
    else if (shown) MapConsent(asked = onlineMap == false, onAllow = { onOnlineMapChange(true) }, onDecline = { onOnlineMapChange(false) },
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
    onMaximizedChange: (Boolean) -> Unit = {},
    shown: Boolean = true,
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
    // The app is told, so the full-screen map can turn with the phone as an open photo does.
    val maximizedChange by rememberUpdatedState(onMaximizedChange)
    LaunchedEffect(maximized) { maximizedChange(maximized) }
    DisposableEffect(Unit) { onDispose { maximizedChange(false) } }
    // See the credits' LaunchedEffect further down: whether they show, and whether they fold away by themselves.
    var creditsOpen by remember { mutableStateOf(true) }
    var creditsFold by remember { mutableStateOf(true) }
    // The map type button, grown into its card of map types.
    var mapMenuOpen by remember { mutableStateOf(false) }
    val mapView = remember(context) {
        MapLibre.getInstance(context)
        // A TextureView composes with AndroidView clipping and captures with the rest of the UI.
        MapView(context, MapLibreMapOptions().textureMode(true)).apply { onCreate(Bundle()) }
    }

    // Full screen is not a move: the map lies at the size of the whole window where its card is and is seen only
    // through the card, and full screen widens what is seen to the window's edges ([fullness], 0 the card, 1 the whole
    // window). The map stays where it is meanwhile, so it neither draws itself afresh nor shows its bubbles twice.
    var cardPlace by remember { mutableStateOf<MapCardPlace?>(null) }
    val fullness by animateFloatAsState(if (maximized) 1f else 0f, mapGrowMotion(animations, maximized), label = "map full screen")
    fun showMaximized(full: Boolean) {
        if (full == maximized) return
        mapMenuOpen = false
        maximized = full
    }
    BackHandler(enabled = maximized) { showMaximized(false) }

    // Hidden ([shown] false), the map is kept as it is but stopped, as if the app were in the background: it neither
    // draws nor loads, and comes back at once where it was left.
    val shownNow by rememberUpdatedState(shown)
    val followLifecycle = remember { arrayOfNulls<() -> Unit>(1) }
    // Compose can enter a screen after ON_RESUME, so synchronize current state as well as events.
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
        fun currentState() = lifecycleOwner.lifecycle.currentState.let { if (shownNow) it else minOf(it, Lifecycle.State.CREATED) }
        val observer = LifecycleEventObserver { _, _ -> synchronize(currentState()) }
        followLifecycle[0] = { synchronize(currentState()) }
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
        synchronize(currentState())
        mapView.getMapAsync { readyMap ->
            if (!destroyed) {
                readyMap.uiSettings.apply {
                    isLogoEnabled = false
                    isAttributionEnabled = false // The app shows the credits itself, see MapCredits.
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
                            creditsOpen = false
                            mapMenuOpen = false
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
            followLifecycle[0] = null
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

    // Put away, the map closes what it had open over the page: full screen, the map types and a place's photos.
    LaunchedEffect(shown) {
        followLifecycle[0]?.invoke()
        if (!shown) {
            maximized = false
            mapMenuOpen = false
            selectedUris = emptyList()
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
                fitPhotoLocations(it, locatedPhotos, density, cardPlace?.hidden(fullness), animate = false)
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

    // Embedded, the map is a card inside the already inset library; only full screen reaches under the system bars.
    val safeDrawing = WindowInsets.safeDrawing
    val composeDensity = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val insetTop = safeDrawing.getTop(composeDensity)
    val insetLeft = safeDrawing.getLeft(composeDensity, layoutDirection)
    val insetRight = safeDrawing.getRight(composeDensity, layoutDirection)
    // The map's middle, and what "show all" fits, is the middle of what is seen: around the card the map keeps that much
    // room, which shrinks to nothing as the map widens to full screen, so the view glides along with the edges.
    LaunchedEffect(map) {
        val readyMap = map ?: return@LaunchedEffect
        snapshotFlow { cardPlace?.hidden(fullness) }.collect { hidden ->
            if (hidden != null) readyMap.moveCamera(CameraUpdateFactory.paddingTo(hidden[0], hidden[1], hidden[2], hidden[3]))
        }
    }
    // The compass (shown once the map is turned) sits below the buttons at the top, centred on them.
    LaunchedEffect(map, maximized, cardPlace, insetTop, insetLeft, insetRight) {
        val side = ((MapButtonInset + (MapButtonSize - MapCompassSize) / 2).value * density).roundToInt()
        val top = ((MapButtonInset + MapButtonSize * 2 + MapButtonGap + 10.dp).value * density).roundToInt()
        val around = if (maximized) intArrayOf(insetLeft, insetTop, insetRight, 0)
            else cardPlace?.hidden(0f)?.map { it.roundToInt() }?.toIntArray() ?: IntArray(4)
        map?.uiSettings?.setCompassMargins(around[0] + side, around[1] + top, around[2] + side, 0)
    }
    // The question before loading already explained the map; the shield button reopens it and turns the map off.
    var privacyNoteVisible by remember { mutableStateOf(false) }
    // The map's credits show in its corner when it has loaded, or loaded another kind, and fold into an (i) button after
    // five seconds or once the map is touched, as OpenStreetMap's attribution guidelines allow. Opened again from that
    // button, they stay until closed or the map is touched.
    LaunchedEffect(selectedMapStyle) { creditsOpen = true; creditsFold = true }
    LaunchedEffect(creditsOpen, creditsFold, loading) {
        if (creditsOpen && creditsFold && !loading) {
            delay(MapCreditsShownMillis)
            creditsOpen = false
        }
    }
    val loadingLabel = stringResource(R.string.map_loading)
    val mapDescription = stringResource(R.string.map_description)
    val mapState = stringResource(when {
        error != null -> R.string.map_unavailable
        loading -> R.string.map_loading_state
        else -> R.string.map_ready
    })
    // The card on the page holds the map's place; the map itself lies over the whole window, laid out once at the
    // window's size, and is seen through the part that [fullness] opens: the card, then more of the window, with the
    // card's rounded corners straightening. Touches outside that part pass to the page, as the clip takes them too.
    // Hidden, the map is not placed at all, so it is neither seen nor touched nor read out, and keeps its last place.
    Box(modifier.fillMaxSize()
        .then(if (shown) Modifier else Modifier.clearAndSetSemantics { })
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { if (shownNow) placeable.place(0, 0) }
        }
        .onGloballyPositioned { coordinates ->
        if (!shownNow) return@onGloballyPositioned
        val origin = coordinates.positionInRoot()
        cardPlace = MapCardPlace(origin.x, origin.y, coordinates.size.width.toFloat(), coordinates.size.height.toFloat(),
            coordinates.findRootCoordinates().size.width.toFloat(), coordinates.findRootCoordinates().size.height.toFloat())
    }) {
        val place = cardPlace
        val cardCorner = with(composeDensity) { MapCardCorner.toPx() }
        Box(Modifier
            .layout { measurable, constraints ->
                val width = place?.windowWidth?.roundToInt() ?: constraints.maxWidth
                val height = place?.windowHeight?.roundToInt() ?: constraints.maxHeight
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(-(place?.left?.roundToInt() ?: 0), -(place?.top?.roundToInt() ?: 0))
                }
            }
            .graphicsLayer {
                val seen = place?.seen(fullness) ?: Rect(0f, 0f, size.width, size.height)
                shape = SeenPart(seen, androidx.compose.ui.util.lerp(cardCorner, 0f, fullness))
                clip = true
            }
            .background(MaterialTheme.colorScheme.background)) {
            AndroidView(factory = {
                (mapView.parent as? ViewGroup)?.removeView(mapView)
                mapView
            }, modifier = Modifier.fillMaxSize())
            // The map's own buttons, laid out over the part that is seen; full screen they keep clear of the system bars.
            val edges = with(composeDensity) {
                PaddingValues(start = (insetLeft * fullness).toDp(), top = (insetTop * fullness).toDp(),
                    end = (insetRight * fullness).toDp(), bottom = (safeDrawing.getBottom(this) * fullness).toDp())
            }
            Box(Modifier
                .layout { measurable, constraints ->
                    val seen = place?.seen(fullness) ?: Rect(0f, 0f, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
                    val placeable = measurable.measure(Constraints.fixed(seen.width.roundToInt(), seen.height.roundToInt()))
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(seen.left.roundToInt(), seen.top.roundToInt()) }
                }
                .then(if (maximized) Modifier.testTag("full-screen-map") else Modifier)) {
            Box(Modifier.fillMaxSize().testTag("photo-map").semantics {
                contentDescription = mapDescription
                stateDescription = mapState
            }) {
            // The map's own buttons float on it, as on other maps: full screen and the map's kind at the top, showing all
            // photos at the bottom. Nothing takes a strip of the map for itself.
            Column(Modifier.align(Alignment.TopEnd).padding(edges).padding(MapButtonInset),
                verticalArrangement = Arrangement.spacedBy(MapButtonGap), horizontalAlignment = Alignment.End) {
                MapButton(if (maximized) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                    stringResource(if (maximized) R.string.map_restore else R.string.map_maximize), "map-maximize") { showMaximized(!maximized) }
                MapKindChoice(open = mapMenuOpen, onOpenChange = { mapMenuOpen = it }, selected = selectedMapStyle,
                    onSelect = { option ->
                        selectedMapStyle = option
                        mapPreferences.edit().putString("basemap", option.name).apply()
                    })
            }
            if (loading && error == null) Surface(Modifier.align(Alignment.TopStart).padding(edges).padding(MapButtonInset)
                .size(36.dp).semantics { contentDescription = loadingLabel }, shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f), shadowElevation = 2.dp) {
                Box(contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }
            }

            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .padding(edges).padding(MapButtonInset),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              // Notes keep a readable width on a wide screen instead of stretching across the whole map.
              Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
              }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.weight(1f)) {
                        // Opened from (i), the credits also lead to what the map means for photo locations.
                        MapCredits(creditsOpen, selectedMapStyle, onOpen = { creditsOpen = true; creditsFold = false },
                            onClose = { creditsOpen = false },
                            onPrivacy = if (creditsFold) null else ({ creditsOpen = false; privacyNoteVisible = true }))
                    }
                    Spacer(Modifier.width(MapButtonGap))
                    // How many photos the map holds is said here for TalkBack; on screen the bubbles show it.
                    MapButton(Icons.Outlined.ZoomOutMap, pluralStringResource(R.plurals.map_fit_all, locatedPhotos.size, locatedPhotos.size),
                        "map-fit", enabled = map != null && locatedPhotos.isNotEmpty()) {
                        map?.let { fitPhotoLocations(it, locatedPhotos, density, cardPlace?.hidden(fullness)) }
                    }
                }
            }
            }
            }
        }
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

/** One of the map's floating buttons: square with round corners, on a light layer so it reads on any map. */
@Composable
private fun MapButton(icon: ImageVector, description: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
        FilledTonalIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(MapButtonSize).testTag(tag),
            shape = RoundedCornerShape(14.dp)) {
            Icon(icon, description, Modifier.size(22.dp))
        }
    }
}

/**
 * The map type button, which grows into a card of the map types when tapped: the card opens out of the button towards
 * the map, the button's icon turns into a cross that closes it again, and the map types fade in once there is room.
 * A chosen type shows as chosen for a moment before the card shrinks back. Back or a touch on the map closes it too.
 */
@Composable
private fun MapKindChoice(open: Boolean, onOpenChange: (Boolean) -> Unit, selected: GalleryMapStyle, onSelect: (GalleryMapStyle) -> Unit) {
    val animations = LocalAnimations.current
    // Closed by a choice, the card waits a moment, still showing what was chosen, before it shrinks.
    var closedByChoice by remember { mutableStateOf(false) }
    LaunchedEffect(open) { if (open) closedByChoice = false }
    val progress by animateFloatAsState(if (open) 1f else 0f, label = "map kind",
        animationSpec = mapCardMotion(animations, open, closingDelay = if (closedByChoice) MapKindShowChosenMillis else 0))
    BackHandler(enabled = open) { onOpenChange(false) }
    val corner = lerp(14.dp, 24.dp, progress)
    Surface(shape = RoundedCornerShape(corner), color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 2.dp) {
        // Laid out at its full size and shown as much as the growing card allows, held at its top end, where the button is.
        Box(Modifier.layout { measurable, _ ->
            val placeable = measurable.measure(Constraints())
            val button = MapButtonSize.roundToPx()
            val width = androidx.compose.ui.util.lerp(button, placeable.width, progress)
            val height = androidx.compose.ui.util.lerp(button, placeable.height, progress)
            layout(width, height) { placeable.place(width - placeable.width, 0) }
        }) {
            if (progress > 0f) Column(Modifier.width(MapKindCardWidth).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)
                .graphicsLayer { alpha = ((progress - 0.45f) / 0.55f).coerceIn(0f, 1f) }.testTag("map-kind-menu"),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.map_kind), Modifier.heightIn(min = 20.dp).padding(end = MapButtonSize - 12.dp),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GalleryMapStyle.entries.forEach { option ->
                        MapKindTile(option, option == selected, Modifier.weight(1f)) {
                            onSelect(option)
                            closedByChoice = true
                            onOpenChange(false)
                        }
                    }
                }
            }
            // The whole button lights up when touched, as the other map buttons do, not only a circle inside it.
            // Rounded like the button, so the light stays a rounded square while the card shrinks around it.
            Box(Modifier.align(Alignment.TopEnd).size(MapButtonSize).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { onOpenChange(!open) }
                .testTag("map-kind"), contentAlignment = Alignment.Center) {
                val tint = MaterialTheme.colorScheme.onSecondaryContainer
                Icon(Icons.Outlined.Layers, if (open) null else stringResource(R.string.map_kind), Modifier.size(22.dp).graphicsLayer {
                    alpha = (1f - progress * 2f).coerceIn(0f, 1f); rotationZ = progress * 90f
                }, tint = tint)
                Icon(Icons.Outlined.Close, if (open) stringResource(R.string.map_kind_close) else null, Modifier.size(20.dp).graphicsLayer {
                    alpha = (progress * 2f - 1f).coerceIn(0f, 1f); rotationZ = (progress - 1f) * 90f
                }, tint = tint)
            }
        }
    }
}

/** One map type in the card: a small drawing of how that map looks, with its name below, marked while chosen. */
@Composable
private fun MapKindTile(option: GalleryMapStyle, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Column(modifier.clip(RoundedCornerShape(12.dp)).selectable(chosen, role = Role.RadioButton, onClick = onClick)
        .testTag("map-style-${option.name.lowercase()}"), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val shape = RoundedCornerShape(12.dp)
        val picture = Modifier.fillMaxWidth().height(64.dp).then(if (chosen) Modifier.border(2.dp, primary, shape) else Modifier)
            .padding(if (chosen) 4.dp else 0.dp).clip(RoundedCornerShape(if (chosen) 8.dp else 12.dp))
        // A made-up aerial picture of fields, woods and a river (made for the app, not taken from the satellite map).
        if (option == GalleryMapStyle.SATELLITE) Image(painterResource(R.drawable.map_preview_satellite), null, picture, contentScale = ContentScale.Crop)
        else Canvas(picture) {
            drawRect(Color(0xFFF3F1EA))
            drawLine(Color(0xFFA9C3F2), Offset(0f, size.height * 0.8f), Offset(size.width, size.height * 0.55f), 5.dp.toPx())
            drawLine(Color(0xFFF2CF77), Offset(0f, size.height * 0.25f), Offset(size.width, size.height * 0.4f), 3.dp.toPx())
            drawLine(Color(0xFFF2CF77), Offset(size.width * 0.35f, 0f), Offset(size.width * 0.6f, size.height), 3.dp.toPx())
        }
        Text(stringResource(option.labelRes), style = MaterialTheme.typography.labelMedium,
            color = if (chosen) primary else MaterialTheme.colorScheme.onSecondaryContainer,
            fontWeight = if (chosen) FontWeight.SemiBold else null)
    }
}

/** How the map's cards grow out of their button and shrink back into it: at once with Animations switched off. */
private fun mapCardMotion(animations: Boolean, open: Boolean, closingDelay: Int = 0): AnimationSpec<Float> = when {
    !animations -> snap()
    open -> tween(320, easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f))
    else -> tween(220, delayMillis = closingDelay, easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f))
}

/**
 * Who the map and its data come from, each linked to its source or licence, in the map's corner on a light layer
 * that keeps the small text readable on any map. Folded, they are an (i) in the corner; opened, they grow out of it
 * while the (i) stays where it is. [onClose] folds them again, from their cross or the (i). With [onPrivacy] a line
 * beside the (i) opens the note on photo locations and the map.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapCredits(open: Boolean, mapStyle: GalleryMapStyle, onOpen: () -> Unit, onClose: () -> Unit, onPrivacy: (() -> Unit)? = null) {
    val uriHandler = LocalUriHandler.current
    val credits = if (mapStyle == GalleryMapStyle.SATELLITE) listOf(
        SATELLITE_CREDIT to "https://cloudless.eox.at/",
        SATELLITE_DATA_CREDIT to null,
        "CC BY-NC-SA 4.0" to SATELLITE_LICENSE_URL,
        stringResource(R.string.map_fonts_credit) to "https://openfreemap.org/",
    ) else listOf(
        "OpenFreeMap" to "https://openfreemap.org/",
        "© OpenMapTiles" to "https://openmaptiles.org/",
        "© OpenStreetMap" to "https://www.openstreetmap.org/copyright",
    )
    val progress by animateFloatAsState(if (open) 1f else 0f, label = "map credits", animationSpec = mapCardMotion(LocalAnimations.current, open))
    val showLabel = stringResource(R.string.map_credits)
    val hideLabel = stringResource(R.string.map_credits_hide)
    Surface(shape = RoundedCornerShape(lerp(MapCreditsButtonSize / 2, 12.dp, progress)),
        color = MaterialTheme.colorScheme.surface.copy(alpha = MapCreditsAlpha),
        // Half the difference to the show-all button on both sides: the (i) lines up with its middle and keeps the same
        // distance to the bottom and the side.
        modifier = Modifier.padding(start = (MapButtonSize - MapCreditsButtonSize) / 2, bottom = (MapButtonSize - MapCreditsButtonSize) / 2)) {
        // Laid out at its full size and shown as much as the growing card allows, held at its bottom start, where the (i) is.
        Box(Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(Constraints(maxWidth = minOf(constraints.maxWidth, MapCreditsMaxWidth.roundToPx())))
            val button = MapCreditsButtonSize.roundToPx()
            val width = androidx.compose.ui.util.lerp(button, placeable.width, progress)
            val height = androidx.compose.ui.util.lerp(button, placeable.height, progress)
            layout(width, height) { placeable.place(0, height - placeable.height) }
        }) {
            if (progress > 0f) Row(Modifier.graphicsLayer { alpha = ((progress - 0.45f) / 0.55f).coerceIn(0f, 1f) }.testTag("map-credits"),
                verticalAlignment = Alignment.Bottom) {
                Spacer(Modifier.width(MapCreditsButtonSize))
                Column(Modifier.weight(1f, fill = false)) {
                    FlowRow(Modifier.padding(start = 2.dp, top = 6.5.dp, bottom = 6.5.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        credits.forEach { (label, url) ->
                            Text(label, fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 0.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = (if (url != null) Modifier.clickable { uriHandler.openUri(url) } else Modifier).padding(vertical = 3.dp))
                        }
                    }
                    // As tall as the (i) beside it, so the words sit level with it; the (i) is the line's icon.
                    if (onPrivacy != null) Row(Modifier.clickable(onClick = onPrivacy).height(MapCreditsButtonSize).padding(horizontal = 2.dp)
                        .testTag("map-privacy-info"), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.map_privacy_show), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.align(Alignment.Top).size(32.dp).testTag("map-credits-close")) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.map_credits_hide), Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // The (i) keeps its place in the corner and opens or closes the credits.
            Box(Modifier.align(Alignment.BottomStart).size(MapCreditsButtonSize).clip(CircleShape)
                .clickable(onClickLabel = if (open) hideLabel else showLabel, role = Role.Button, onClick = if (open) onClose else onOpen)
                .testTag(if (open) "map-credits-info-close" else "map-credits-button")
                .semantics { contentDescription = if (open) hideLabel else showLabel }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
/** The credits' layer: light enough to show the map through, solid enough for their small text. */
private const val MapCreditsAlpha = 0.86f
private val MapCreditsButtonSize = 32.dp
private val MapCreditsMaxWidth = 340.dp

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

/** [hidden]: the map's room around what is seen (left, top, right, bottom), which the photos are fitted inside. */
private fun fitPhotoLocations(map: MapLibreMap, photos: List<Photo>, density: Float, hidden: DoubleArray?, animate: Boolean = true) {
    if (photos.isEmpty()) return
    val coordinates = photos.map { LatLng(it.latitude!!, it.longitude!!) }.distinctBy { it.latitude to it.longitude }
    val around = hidden ?: DoubleArray(4)
    val camera = if (coordinates.size == 1) {
        CameraUpdateFactory.newLatLngZoom(coordinates.first(), 12.0)
    } else {
        val bounds = LatLngBounds.Builder().includes(coordinates).build()
        val seenWidth = map.width - around[0] - around[2]
        val seenHeight = map.height - around[1] - around[3]
        val margin = minOf(100.0 * density, seenWidth * 0.15, seenHeight * 0.18).coerceAtLeast(0.0)
        CameraUpdateFactory.newLatLngBounds(bounds, (around[0] + margin).toInt(), (around[1] + margin).toInt(),
            (around[2] + margin).toInt(), (around[3] + margin).toInt())
    }
    if (animate) map.animateCamera(camera) else map.moveCamera(camera)
}

/**
 * Where the map's card is in the window ([left], [top], [width], [height]) and the window's size, in pixels: what the
 * map shows of itself, and the room it keeps around that.
 */
private data class MapCardPlace(val left: Float, val top: Float, val width: Float, val height: Float,
    val windowWidth: Float, val windowHeight: Float) {
    /** The part of the map that is seen, in the window: the card at 0, the whole window at 1. */
    fun seen(fullness: Float): Rect = Rect(
        androidx.compose.ui.util.lerp(left, 0f, fullness), androidx.compose.ui.util.lerp(top, 0f, fullness),
        androidx.compose.ui.util.lerp(left + width, windowWidth, fullness), androidx.compose.ui.util.lerp(top + height, windowHeight, fullness))

    /** The map's room around what is seen: left, top, right and bottom. */
    fun hidden(fullness: Float): DoubleArray = seen(fullness).let {
        doubleArrayOf(it.left.toDouble(), it.top.toDouble(), (windowWidth - it.right).toDouble(), (windowHeight - it.bottom).toDouble())
    }
}

/** The part of the map that is seen, with rounded corners, as the outline the map is cut to (and takes touches in). */
private class SeenPart(private val seen: Rect, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(seen, CornerRadius(corner)))
}

/** The card's corners, as the other cards on the page; full screen they straighten. */
private val MapCardCorner = 24.dp

/** Widening to full screen and narrowing back to the card; at once with Animations off. */
private fun mapGrowMotion(animations: Boolean, growing: Boolean): AnimationSpec<Float> = when {
    !animations -> snap()
    growing -> tween(380, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
    else -> tween(320, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
}
