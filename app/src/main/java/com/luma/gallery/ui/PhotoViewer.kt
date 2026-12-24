package com.luma.gallery.ui

import android.content.Context
import android.view.LayoutInflater
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.luma.gallery.R
import com.luma.gallery.data.MetadataDetail
import com.luma.gallery.data.MetadataSection
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoMetadataDetails
import com.luma.gallery.data.PhotoMetadataDetailsReader
import com.luma.gallery.image.PictureBounds
import com.luma.gallery.image.fittedPicture
import com.luma.gallery.image.prepareViewerPictures
import com.luma.gallery.image.rememberThumbnailRequest
import com.luma.gallery.image.thumbnailMemoryCacheKey
import com.luma.gallery.image.viewerMemoryCacheKey
import com.luma.gallery.image.viewerNeighbors
import com.luma.gallery.image.viewerNeighborsPerSide
import com.luma.gallery.image.viewerPreparationBudget
import com.luma.gallery.image.viewerRequest
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import android.app.WallpaperManager
import android.view.WindowManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val ViewerWhite = Color(0xFFF5F3ED)
private val ViewerMuted = Color(0xFFB9BFC5)
/** Follows the chosen colours (Settings / Appearance); the viewer is always dark, so it is the dark-mode accent. */
private val ViewerAccent: Color @Composable get() = LocalViewerAccent.current

/**
 * Full-screen viewer modelled on Google Photos and Aves:
 * - a tap shows or hides all controls (and the system bars); the choice stays while swiping,
 * - a slim top bar keeps secondary actions in an overflow menu, the bottom bar keeps the frequent ones,
 * - swiping up reveals the details list below the photo; swiping down closes the viewer, the photo going back into
 *   the place of its small picture on the page beneath where that is in view (see [ThumbnailPlaces]),
 * - zoomed in, the part on screen is read from the file at full detail (sharp zoom, as in Fossify Gallery and Aves), so
 *   a large photo stays sharp up to twice its real size,
 * - once the photo on screen is sharp, the photos beside it are read too (up to two on each side, as many as fit in half
 *   of the memory kept for pictures; one on a low-memory phone), so swiping to them shows them sharp at once, as
 *   Fossify Gallery does.
 */
@Composable
fun PhotoViewer(
    photos: List<Photo>,
    initialUri: String,
    onAddToAlbum: (Photo) -> Unit,
    onDismiss: () -> Unit,
    onEdit: ((Photo) -> Unit)? = null,
    onMove: ((Photo) -> Unit)? = null,
    onDelete: ((Photo) -> Unit)? = null,
    /** Adds or removes the heart; the viewer shows it only where [canFavorite] allows. */
    onFavorite: ((Photo) -> Unit)? = null,
    canFavorite: (Photo) -> Boolean = { true },
    /** Each photo paged to, the first one included. */
    onPhotoShown: (Photo) -> Unit = {},
    /** Sharp zoom (Settings / Appearance): zoomed in, the part on screen is read from the file at full detail. */
    sharpZoom: Boolean = true,
    /** False where the page beneath will not look the same once the viewer has closed, such as when it turns back upright. */
    landInPlace: Boolean = true,
) {
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The pager asks for the number of pages and for each page at different moments. Both come from here: a list that has
    // just become longer or shorter, by a saved copy or a deleted photo, would crash it otherwise.
    val pages by rememberUpdatedState(photos)
    val pager = rememberPagerState(initialPage = photos.indexOfFirst { it.uri == initialUri }.coerceAtLeast(0)) { pages.size }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var detailsProgress by remember { mutableFloatStateOf(0f) }
    // How far the photo is pulled down, and sideways with the finger meanwhile.
    var dismissOffset by remember { mutableFloatStateOf(0f) }
    var dismissX by remember { mutableFloatStateOf(0f) }
    // Where the finger took hold of it, measured from the middle of the page: the photo shrinks around that point.
    var grab by remember { mutableStateOf(Offset.Zero) }
    // How far the photo has got on its way out after a swipe down: 0 where it was let go, 1 where it is going. On its
    // way into its small picture a spring drives it, a little past 1 and back.
    var closeProgress by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    // Where the photo leaves from and to, set as it is let go.
    var leaving by remember { mutableStateOf<ViewerLeaving?>(null) }
    // The size of the picture on the page, for fitting it to the place it goes back into.
    var shownPicture by remember { mutableStateOf<IntSize?>(null) }
    // The one motion that moves the photo after a swipe down ended: back into place, or away.
    var dismissJob by remember { mutableStateOf<Job?>(null) }
    val animations by rememberUpdatedState(LocalAnimations.current)
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var overflowOpen by remember { mutableStateOf(false) }
    // Set when the phone has no wallpaper crop screen, so the viewer asks where to set it itself.
    var wallpaperChoice by remember { mutableStateOf<Photo?>(null) }
    val photo = photos.getOrNull(pager.currentPage) ?: photos.first()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val video = rememberViewerVideo(context)
    // The small picture of the photo on screen steps aside on the page beneath, and says where it is.
    val places = LocalThumbnailPlaces.current
    val inPlace = landInPlace && LocalAnimations.current
    // Come to rest there, the photo hands over to its small picture: that one is back on the page beneath while the
    // photo above it fades (handOver, 0 to 1), so its darker lower edge and its icons come in softly. The viewer's
    // window then goes with nothing left in it. Closed with the photo still showing, the window faded and slid away
    // with it (Android's animation for a closing window) and the small picture's edge and icons came in at one
    // stroke, which showed as a short jitter on arrival.
    var arrived by remember { mutableStateOf(false) }
    var handOver by remember { mutableFloatStateOf(0f) }
    DisposableEffect(places, photo.uri, inPlace) {
        if (inPlace) places.show(photo.uri)
        onDispose { places.done(photo.uri) }
    }

    LaunchedEffect(initialUri) {
        val index = photos.indexOfFirst { it.uri == initialUri }
        if (index >= 0 && index != pager.currentPage) pager.scrollToPage(index)
    }
    LaunchedEffect(photos.size) {
        if (pager.currentPage > photos.lastIndex) pager.scrollToPage(photos.lastIndex)
    }
    val currentOnPhotoShown by rememberUpdatedState(onPhotoShown)
    LaunchedEffect(photo.uri) {
        currentOnPhotoShown(photo)
        overflowOpen = false
    }
    // Also when the video has been replaced by a cut one.
    LaunchedEffect(photo.uri, photo.dateModified, photo.size) { video.load(photo.takeIf { it.isVideo }) }
    // Once the photo on screen is sharp, the photos beside it are read as well, so a swipe shows them sharp at once rather
    // than their thumbnails first. Not while a swipe is under way: on older phones the reading would compete with it.
    var loadedUri by remember { mutableStateOf<String?>(null) }
    var pageSize by remember { mutableStateOf(IntSize.Zero) }
    val currentPhotos by rememberUpdatedState(photos)
    LaunchedEffect(pager, context) {
        val perSide = viewerNeighborsPerSide(context)
        val budget = viewerPreparationBudget(context)
        // Read here rather than in composition, so a swipe starting or ending does not recompose the viewer.
        snapshotFlow {
            val index = pager.currentPage
            val shown = currentPhotos.getOrNull(index)
            val ready = shown != null && shown.uri == loadedUri && !pager.isScrollInProgress && pageSize.width > 0 && pageSize.height > 0
            if (ready) viewerNeighbors(currentPhotos, index, perSide, pageSize, budget) to pageSize else null
        }
            // News about a photo (a rating, its details) does not start the reading over.
            .distinctUntilChangedBy { target -> target?.let { (neighbors, size) -> neighbors.map(::viewerMemoryCacheKey) to size } }
            // A swipe stops the reading; it starts again, from the new photo, once that one is sharp.
            .collectLatest { target -> target?.let { (neighbors, size) -> prepareViewerPictures(context, neighbors, size) } }
    }
    // Like Google Photos, controls step aside shortly after a video starts playing.
    LaunchedEffect(chromeVisible, video.playing, detailsProgress == 0f, overflowOpen) {
        if (chromeVisible && video.playing && detailsProgress == 0f && !overflowOpen) {
            delay(3_000)
            chromeVisible = false
        }
    }

    GalleryDialog(
        onDismissRequest = {
            if (detailsProgress > 0f) {
                settleJob?.cancel()
                settleJob = scope.launch { animate(detailsProgress, 0f) { value, _ -> detailsProgress = value } }
            } else currentOnDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        val window = (view.parent as? DialogWindowProvider)?.window
        val pageDark = LocalGalleryDarkTheme.current
        // The viewer darkens the page beneath itself (see ViewerDimming), so that the dark goes with the photo when
        // it is swiped away. Android's own dimming of the window would only go some time after it.
        SideEffect { window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND) }
        LaunchedEffect(window, chromeVisible) {
            val target = window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(target, view).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (chromeVisible) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        // Where the viewer is on the screen: places on the page beneath are told as places on the screen.
        var viewerOrigin by remember { mutableStateOf(Offset.Zero) }
        BoxWithConstraints(Modifier.fillMaxSize().testTag("photo-viewer").onGloballyPositioned { viewerOrigin = it.positionOnScreen() }) {
            val density = LocalDensity.current
            val sheetHeight = maxHeight * .64f
            val sheetHeightPx = with(density) { sheetHeight.toPx() }
            val dismissThresholdPx = with(density) { 110.dp.toPx() }

            fun animateDetails(target: Float, velocity: Float = 0f) {
                settleJob?.cancel()
                settleJob = scope.launch { animate(detailsProgress, target, velocity) { value, _ -> detailsProgress = value } }
            }
            fun dragDetails(dy: Float): Float {
                val next = (detailsProgress - dy / sheetHeightPx).coerceIn(0f, 1f)
                val consumed = -(next - detailsProgress) * sheetHeightPx
                detailsProgress = next
                return consumed
            }
            var detailsDragStart by remember { mutableFloatStateOf(0f) }
            fun settleDetails(velocityY: Float) {
                val progressVelocity = -velocityY / sheetHeightPx
                animateDetails(detailsSettleTarget(detailsProgress, progressVelocity, opening = detailsDragStart < .5f), progressVelocity)
            }
            val onTap: () -> Unit = { if (detailsProgress > 0f) animateDetails(0f) else chromeVisible = !chromeVisible }
            val viewerSize = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
            // How far the photo is pulled is read while drawing only, here and below: a swipe down then redraws the
            // photo, the dark behind it and the controls without composing the viewer again on every move.
            val chromeAlpha = { (1f - dismissOffset / dismissThresholdPx).coerceIn(0f, 1f) * (1f - closeProgress).coerceIn(0f, 1f) }
            // A photo on its way into its small picture goes to where that is now: with the page scrolled beneath
            // it meanwhile, its small picture moves, and the photo would otherwise end up beside it, in the air.
            val followed = remember { FollowedPlace() }
            // Scrolled out of view on the way (less than half of it left, or gone from the page), its small picture is
            // no place to arrive in: the photo fades out where it is (awayFade, 0 to 1) and the small picture shows.
            var awayFade by remember { mutableFloatStateOf(0f) }
            LaunchedEffect(leaving) {
                if (leaving?.place == null) return@LaunchedEffect
                val uri = photo.uri
                snapshotFlow { places.placeOf(uri)?.inView == true }.first { inView -> !inView }
                places.handBack(uri)
                animate(0f, 1f, animationSpec = tween(ViewerScrolledAwayMillis, easing = LinearEasing)) { gone, _ -> awayFade = gone }
            }
            val pose = {
                val going = leaving
                if (going == null) viewerPulled(Offset(dismissX, dismissOffset), grab, viewerSize, dismissThresholdPx) else {
                    val now = if (going.place != null) places.placeOf(photo.uri) else null
                    if (now != null && now !== followed.reported) {
                        followed.reported = now
                        followed.going = going.to(now.from(viewerOrigin))
                    }
                    viewerLeft(closeProgress, max(handOver, awayFade), followed.going ?: going, viewerSize)
                }
            }
            // The clock and the icons at the top are white over the dark. Once more of the page than of the dark
            // shows, while the photo is pulled or on its way out, they take the page's colours: white ones would be
            // lost on a light page.
            val pageShows by remember(viewerSize, dismissThresholdPx) { derivedStateOf { pose().dark < .5f } }
            LaunchedEffect(window, pageShows, pageDark) {
                val target = window ?: return@LaunchedEffect
                WindowCompat.getInsetsController(target, view).apply {
                    isAppearanceLightStatusBars = pageShows && !pageDark
                    isAppearanceLightNavigationBars = pageShows && !pageDark
                }
            }
            // Let go far enough down: the photo springs back into the place of its small picture on the page beneath,
            // a little past it and back, or where that is not in view goes on down and fades; the dark behind it
            // clears. Then the viewer closes, with nothing left of it to see. From the moment it is let go, a touch
            // is the page's: the viewer's window, still there for the photo's way out, takes none.
            fun closeWithMotion(velocity: Offset) {
                val shown = if (photo.isVideo) video.player.videoSize.let { IntSize(it.width, it.height) } else shownPicture
                // It goes there if at least half of its small picture is in view as it is let go.
                val place = if (inPlace) places.placeOf(photo.uri)?.takeIf { it.inView } else null
                val going = ViewerLeaving(
                    from = viewerPulled(Offset(dismissX, dismissOffset), grab, viewerSize, dismissThresholdPx),
                    picture = pictureOnPage(shown, viewerSize),
                    place = place?.from(viewerOrigin),
                    velocity = velocity,
                )
                leaving = going
                closing = true
                window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                dismissJob = scope.launch {
                    if (going.place == null) {
                        animate(0f, 1f, animationSpec = tween(ViewerCloseMillis, easing = LinearEasing)) { progress, _ -> closeProgress = progress }
                    } else {
                        animate(0f, 1f, viewerSetOffSpeed(going, viewerSize), viewerSpring(going, viewerSize)) { way, _ -> closeProgress = way }
                        arrived = true
                        // Its small picture is drawn again and goes on saying where it is: the fading photo stays
                        // on it if the page is scrolled meanwhile.
                        places.handBack(photo.uri)
                        animate(0f, 1f, animationSpec = tween(ViewerHandOverMillis, easing = LinearEasing)) { over, _ -> handOver = over }
                    }
                    currentOnDismiss()
                }
            }

            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = pose().dark) })
            val cut = remember { Path() }
            Box(
                // The swipe is watched here, outside the photo's own moving and shrinking layer, so that the finger's
                // way is measured on the screen: inside that layer every move counted for more the smaller the photo
                // was, and it ran ahead of the finger.
                Modifier.fillMaxSize().testTag("photo-viewer-photo").semantics { this[ViewerArrivedKey] = arrived }
                    .pointerInput(sheetHeightPx) {
                        // Watch before the pager and the photo (Initial pass) and claim only a clearly
                        // vertical single-finger drag; horizontal swipes and pinches stay with them.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (zoomed || closing) return@awaitEachGesture
                            val slop = viewConfiguration.touchSlop
                            val tracker = VelocityTracker()
                            tracker.addPointerInputChange(down)
                            var total = Offset.Zero
                            var claimed = false
                            var details = false
                            fun apply(moved: Offset) {
                                if (details) dragDetails(moved.y) else {
                                    dismissOffset = (dismissOffset + moved.y).coerceAtLeast(0f)
                                    dismissX += moved.x
                                }
                            }
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed || event.changes.count { it.pressed } > 1) break
                                val delta = change.position - change.previousPosition
                                tracker.addPointerInputChange(change)
                                if (!claimed) {
                                    if (zoomed || change.isConsumed) return@awaitEachGesture
                                    total += delta
                                    if (abs(total.x) > slop && abs(total.x) >= abs(total.y)) return@awaitEachGesture
                                    if (abs(total.y) > slop && abs(total.y) > abs(total.x) * 1.2f) {
                                        claimed = true
                                        settleJob?.cancel()
                                        // A photo caught on its way back goes on from where it is, held where it was.
                                        dismissJob?.cancel()
                                        if (dismissOffset == 0f && dismissX == 0f) grab = down.position - Offset(size.width / 2f, size.height / 2f)
                                        // Upward motion (or an open sheet) drives details; downward motion closes the viewer.
                                        details = detailsProgress > 0f || total.y < 0f
                                        detailsDragStart = detailsProgress
                                        apply(total)
                                        change.consume()
                                    }
                                } else {
                                    apply(delta)
                                    change.consume()
                                }
                            }
                            if (!claimed) return@awaitEachGesture
                            val speed = tracker.calculateVelocity()
                            val velocity = speed.y
                            when {
                                details -> settleDetails(velocity)
                                // With Animations off (Settings), the viewer closes and the photo returns at once.
                                shouldDismissViewer(dismissOffset, velocity, dismissThresholdPx) ->
                                    if (animations) closeWithMotion(Offset(speed.x, speed.y)) else currentOnDismiss()
                                // Back into place, setting off at the finger's speed rather than from a standstill.
                                animations -> dismissJob = scope.launch {
                                    val fromX = dismissX
                                    val fromY = dismissOffset
                                    animate(fromY, 0f, velocity) { value, _ ->
                                        dismissOffset = value.coerceAtLeast(0f)
                                        dismissX = if (fromY > 0f) fromX * (dismissOffset / fromY).coerceIn(0f, 1f) else 0f
                                    }
                                }
                                else -> { dismissOffset = 0f; dismissX = 0f }
                            }
                        }
                    }
                    // On its way into the place of its small picture, the photo is cut to that shape little by little.
                    .drawWithContent {
                        val now = pose()
                        val clip = now.clip
                        if (clip == null) drawContent() else {
                            cut.rewind()
                            cut.addRoundRect(RoundRect(clip, CornerRadius(now.corner)))
                            // And to the list its small picture is in, so that it goes under the bar above that list
                            // where its small picture does, rather than over it.
                            val within = now.within ?: Rect(Offset.Zero, size)
                            clipRect(within.left, within.top, within.right, within.bottom) { clipPath(cut) { this@drawWithContent.drawContent() } }
                        }
                    }
            ) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val now = pose()
                        translationX = now.x
                        translationY = now.y - detailsProgress * sheetHeightPx / 2f
                        scaleX = now.scale
                        scaleY = now.scale
                        alpha = now.alpha
                    },
            ) {
                HorizontalPager(
                    state = pager,
                    key = { pages.getOrNull(it)?.uri ?: it },
                    userScrollEnabled = !zoomed,
                    // Each page fills the pager, so this is the size a page asks Coil for.
                    modifier = Modifier.fillMaxSize().onSizeChanged { pageSize = it },
                ) { index ->
                    val page = pages.getOrNull(index) ?: return@HorizontalPager
                    val active = index == pager.currentPage
                    if (page.isVideo) {
                        // Its button in the middle fades as the video is pulled and is gone once it is let go: flicked away
                        // after a short pull, it would otherwise shrink into the small picture with the video.
                        VideoPage(page, active, video, showControls = chromeVisible && detailsProgress == 0f,
                            controlsAlpha = { if (closing) 0f else chromeAlpha() }, onTap = onTap)
                        LaunchedEffect(active) { if (active) zoomed = false }
                    } else {
                        ZoomablePhoto(page, active, sharpZoom, onZoomChanged = { zoomed = it }, onTap = onTap, onLoaded = { loadedUri = page.uri },
                            onPicture = { shownPicture = it })
                    }
                }
            }
            }

            // Top bar: back, date and position, share and the overflow menu.
            AnimatedVisibility(
                visible = chromeVisible || detailsProgress > 0f,
                enter = fadeIn() + slideInVertically { -it / 2 }, exit = fadeOut() + slideOutVertically { -it / 2 },
                modifier = Modifier.align(Alignment.TopCenter).graphicsLayer { alpha = chromeAlpha() },
            ) {
                ViewerTopBar(
                    photo = photo, position = pager.currentPage + 1, count = photos.size,
                    overflowOpen = overflowOpen, onOverflow = { overflowOpen = it },
                    onClose = { currentOnDismiss() },
                    onDetails = { overflowOpen = false; animateDetails(1f) },
                    onAddToAlbum = { overflowOpen = false; onAddToAlbum(photo) },
                    onMove = onMove?.takeIf { Uri.parse(photo.libraryUri ?: photo.uri).authority == MediaStore.AUTHORITY }
                        ?.let { move -> { overflowOpen = false; move(photo) } },
                    onOpenWith = { overflowOpen = false; openWith(context, photo) },
                    onSetWallpaper = if (photo.isVideo) null else ({
                        overflowOpen = false
                        if (!openWallpaperCrop(context, photo)) wallpaperChoice = photo
                    }),
                    onUseAs = if (photo.isVideo) null else ({ overflowOpen = false; useAs(context, photo) }),
                )
            }

            // Bottom bar: playback controls for videos, then share, edit, rate and delete.
            AnimatedVisibility(
                visible = chromeVisible && detailsProgress < .02f,
                enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = chromeAlpha() },
            ) {
                ViewerBottomBar(
                    video = video.takeIf { photo.isVideo },
                    onShare = { sharePhotos(context, listOf(photo)) },
                    favorite = photo.favorite,
                    onFavorite = onFavorite?.takeIf { canFavorite(photo) }?.let { mark -> { mark(photo) } },
                    // The editor plays the video itself and needs the phone's decoder; the last picture stays here.
                    onEdit = onEdit?.let { edit -> { if (photo.isVideo) video.player.stop(); edit(photo) } },
                    onDelete = onDelete?.let { delete -> { delete(photo) } },
                    onDetails = { animateDetails(1f) },
                )
            }

            if (detailsProgress > 0f) {
                val nestedScroll = remember(sheetHeightPx) {
                    object : NestedScrollConnection {
                        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                            if (available.y < 0 && detailsProgress < 1f) Offset(0f, dragDetails(available.y)) else Offset.Zero

                        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                            if (available.y <= 0 || source != NestedScrollSource.UserInput) return Offset.Zero
                            if (detailsProgress >= 1f) detailsDragStart = 1f
                            return Offset(0f, dragDetails(available.y))
                        }

                        override suspend fun onPreFling(available: Velocity): Velocity {
                            if (detailsProgress > 0f && detailsProgress < 1f) { settleDetails(available.y); return available }
                            return Velocity.Zero
                        }
                    }
                }
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(sheetHeight)
                        .graphicsLayer { translationY = (1f - detailsProgress) * sheetHeightPx }
                        .testTag("photo-metadata-sheet"),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    // The app's own colours, light or dark as the app is, like its other windows; only the viewer stays dark.
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    DetailsPanel(
                        photo = photo,
                        onClose = { animateDetails(0f) },
                        handleModifier = Modifier.draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { dy -> dragDetails(dy) },
                            onDragStarted = { detailsDragStart = detailsProgress },
                            onDragStopped = { velocity -> settleDetails(velocity) },
                        ),
                        listModifier = Modifier.nestedScroll(nestedScroll),
                    )
                }
            }
        }
    }
    wallpaperChoice?.let { target ->
        WallpaperTargetDialog(onDismiss = { wallpaperChoice = null }, onChoose = { which ->
            wallpaperChoice = null
            scope.launch {
                val done = applyWallpaper(context, target, which)
                GalleryNotes.show(context, if (done) R.string.wallpaper_done else R.string.wallpaper_failed, if (done) NoteIcons.Done else NoteIcons.Problem)
            }
        })
    }
}

/** Where to put the wallpaper, for phones without Android's own crop-and-set screen. */
@Composable
private fun WallpaperTargetDialog(onDismiss: () -> Unit, onChoose: (Int) -> Unit) {
    GalleryAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.wallpaper_target_title)) },
        text = {
            Column(Modifier.testTag("wallpaper-targets")) {
                listOf(R.string.wallpaper_home to WallpaperManager.FLAG_SYSTEM, R.string.wallpaper_lock to WallpaperManager.FLAG_LOCK,
                    R.string.wallpaper_both to (WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)).forEach { (label, which) ->
                    TextButton(onClick = { onChoose(which) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(label), Modifier.fillMaxWidth()) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } })
}

/**
 * Snap to open or closed. A flick decides first; otherwise a short drag (a quarter of the panel)
 * is enough to open the details, and closing likewise needs only a quarter of the way down.
 */
internal fun detailsSettleTarget(progress: Float, progressVelocity: Float, opening: Boolean): Float = when {
    progressVelocity > .5f -> 1f
    progressVelocity < -.5f -> 0f
    opening -> if (progress >= .25f) 1f else 0f
    else -> if (progress > .75f) 1f else 0f
}

/** A long enough pull or a quick downward fling closes the viewer. */
internal fun shouldDismissViewer(offset: Float, velocityY: Float, threshold: Float): Boolean =
    offset >= threshold || (offset > threshold / 4 && velocityY > 1_800f)

/** How long a photo that has come to rest in the place of its small picture takes to fade over it, which is back beneath it. */
internal const val ViewerHandOverMillis = 90

/** How long a photo takes to fade out on its way there once its small picture has been scrolled out of view. */
internal const val ViewerScrolledAwayMillis = 70

/** How long it takes to leave where no small picture of it is in view. */
internal const val ViewerCloseMillis = 230

/** A photo pulled all the way is this much of its size, reached when pulled this much of the page's height. */
internal const val ViewerPullSmallest = .55f
private const val ViewerPullFarthest = .45f

/**
 * The spring that takes a photo into the place of its small picture: it gets there in about a fifth of a second, goes
 * a few hundredths of the way past it and comes back, which is what makes it feel thrown rather than slid.
 */
private const val ViewerSpringDamping = .72f
private const val ViewerSpringStiffness = 450f

/** The most of the finger's speed the photo sets off with, in ways a second: more would throw it far past its place. */
private const val ViewerSetOffFastest = 3f

/** Set on the viewer's photo for tests: whether it has come to rest in the place of its small picture. */
internal val ViewerArrivedKey = SemanticsPropertyKey<Boolean>("ViewerArrived")

/**
 * How the viewer draws its photo at one moment of a pull or of its leaving: moved by [x] and [y], at [scale] of its
 * size, with [alpha] of it showing and [dark] of the black behind it; what shows of it is cut to [clip], a place in
 * the viewer with corners rounded by [corner], or is all of it (null), and besides to what lies [within] a part of
 * the viewer, where there is such a limit.
 */
internal class ViewerPose(val x: Float, val y: Float, val scale: Float, val alpha: Float, val dark: Float, val clip: Rect? = null, val corner: Float = 0f,
    val within: Rect? = null)

/**
 * A photo let go to leave: [from] where it was pulled to, with the [picture] on the page that size, to [place] in the
 * viewer where its small picture is on the page beneath, or with none in view (null) on down; the finger let go at
 * [velocity] (pixels a second).
 */
internal class ViewerLeaving(val from: ViewerPose, val picture: Size, val place: ThumbnailPlace?, val velocity: Offset) {
    /** The same way out, to where its small picture is by [now]. */
    fun to(now: ThumbnailPlace) = ViewerLeaving(from, picture, now, velocity)
}

/** The way out of a photo kept up with its small picture: where that last [reported] to be, and the way [going] there. */
private class FollowedPlace {
    var reported: ThumbnailPlace? = null
    var going: ViewerLeaving? = null
}

/**
 * How dark the viewer is behind a photo pulled [offset] down: all black at rest, and with the page beneath showing
 * through more the further the photo is pulled, until nothing of the dark is left.
 */
internal fun viewerBackgroundAlpha(offset: Float, threshold: Float): Float =
    1f - (offset / (threshold * 2.5f)).coerceIn(0f, 1f)

/**
 * A photo pulled by [pull] on a [page], held at [grab] (measured from the page's middle): it follows the finger, gets
 * smaller down to [ViewerPullSmallest] of its size and lets the page show. It shrinks around the point it is held at,
 * so that point stays under the finger.
 */
internal fun viewerPulled(pull: Offset, grab: Offset, page: Size, threshold: Float): ViewerPose {
    val scale = 1f - (1f - ViewerPullSmallest) * (pull.y / (page.height * ViewerPullFarthest)).coerceIn(0f, 1f)
    return ViewerPose(
        x = pull.x + grab.x * (1f - scale), y = pull.y + grab.y * (1f - scale), scale = scale,
        alpha = 1f, dark = viewerBackgroundAlpha(pull.y, threshold),
    )
}

/** The size a picture of [shown] pixels has on a [page] it is fitted into; the page's own while none is known. */
internal fun pictureOnPage(shown: IntSize?, page: Size): Size {
    if (shown == null || shown.width <= 0 || shown.height <= 0) return page
    val fit = minOf(page.width / shown.width, page.height / shown.height)
    return Size(shown.width * fit, shown.height * fit)
}

/**
 * The photo [way] of its way out, [leaving] a viewer of [page] size.
 *
 * Into the place of its small picture, [way] is where a spring has it: 0 where it was let go, 1 in that place, and a
 * little more than 1 while it is past it. It moves and shrinks until it covers that place, as the small picture does,
 * and what shows of it goes from the whole picture to that place's shape, so it ends as the small picture it becomes.
 * Past the place all of that goes on in step, so it is a little smaller there and still shows only picture. Where
 * the place says which area of the screen its list shows, the photo is cut to that area as it arrives. Come to
 * rest it stands still and fades by [handOver] (0 to 1) over the small picture that is back beneath it by then, and
 * ends unseen. The two are never both seen in different places.
 * With no such place, [way] is the part of the time gone (0 to 1): it goes on down, a little smaller, and fades.
 * Either way the dark behind it clears.
 */
internal fun viewerLeft(way: Float, handOver: Float, leaving: ViewerLeaving, page: Size): ViewerPose {
    val from = leaving.from
    val place = leaving.place ?: run {
        val gone = 1f - (1f - way) * (1f - way) * (1f - way)
        val further = max(leaving.velocity.y.coerceIn(0f, 6_000f) * .12f, page.height * .16f)
        return ViewerPose(from.x, from.y + further * gone, from.scale - .12f * gone, alpha = 1f - gone, dark = from.dark * (1f - gone))
    }
    val picture = leaving.picture
    val cover = max(place.bounds.width / picture.width, place.bounds.height / picture.height)
    val whole = Rect(page.center + Offset(from.x, from.y) - Offset(picture.width, picture.height) * (from.scale / 2f), picture * from.scale)
    val within = way.coerceIn(0f, 1f)
    return ViewerPose(
        x = lerp(from.x, place.bounds.center.x - page.center.x, way), y = lerp(from.y, place.bounds.center.y - page.center.y, way),
        scale = lerp(from.scale, cover, way), alpha = 1f - handOver.coerceIn(0f, 1f),
        dark = from.dark * (1f - within),
        clip = lerp(whole, place.bounds, way), corner = place.corner * within,
        // Let go, it is above everything; arrived, it is in the list like its small picture. In between the limit
        // closes in from the whole page to the list's area, so nothing is cut off it at one stroke. It is closed at
        // once where the page is scrolled meanwhile and the small picture goes under a bar: the photo, still on its
        // way, would lie over that bar.
        within = place.area?.let { area -> lerp(Rect(Offset.Zero, page), area, max(within, (viewerPlaceHidden(place.bounds, area) * 4f).coerceAtMost(1f))) },
    )
}

/** How much of a small picture's [place] is outside the [area] its list shows: none of it (0) to all of it (1). */
internal fun viewerPlaceHidden(place: Rect, area: Rect): Float {
    val all = place.width * place.height
    if (all <= 0f) return 0f
    val seen = (min(place.right, area.right) - max(place.left, area.left)).coerceAtLeast(0f) *
        (min(place.bottom, area.bottom) - max(place.top, area.top)).coerceAtLeast(0f)
    return (1f - seen / all).coerceIn(0f, 1f)
}

/** How far, in pixels, a photo [leaving] for the place of its small picture has to go: its middle, or its edges where those go further. */
private fun viewerWayLength(leaving: ViewerLeaving, page: Size): Float {
    val place = leaving.place ?: return 1f
    val middle = (place.bounds.center - page.center - Offset(leaving.from.x, leaving.from.y)).getDistance()
    return max(middle, max(leaving.picture.width, leaving.picture.height) * leaving.from.scale / 2f).coerceAtLeast(1f)
}

/**
 * The speed a photo sets off with into the place of its small picture, in ways a second: the part of the finger's
 * speed that points there. A finger moving away from that place adds none, so the photo never backs off first, and a
 * fast one counts up to a limit.
 */
internal fun viewerSetOffSpeed(leaving: ViewerLeaving, page: Size): Float {
    val place = leaving.place ?: return 0f
    val way = place.bounds.center - page.center - Offset(leaving.from.x, leaving.from.y)
    val length = way.getDistance()
    if (length < 1f) return 0f
    val towards = (leaving.velocity.x * way.x + leaving.velocity.y * way.y) / length
    return (towards / length).coerceIn(0f, ViewerSetOffFastest)
}

/**
 * The spring for that way. It counts as come to rest within three quarters of a pixel of the place, whatever the
 * distance: the usual hundredth of the way would end it with a jump the eye catches.
 */
internal fun viewerSpring(leaving: ViewerLeaving, page: Size): SpringSpec<Float> =
    spring(ViewerSpringDamping, ViewerSpringStiffness, visibilityThreshold = (.75f / viewerWayLength(leaving, page)).coerceAtMost(.01f))

@Composable
private fun ViewerTopBar(
    photo: Photo, position: Int, count: Int,
    overflowOpen: Boolean, onOverflow: (Boolean) -> Unit,
    onClose: () -> Unit, onDetails: () -> Unit, onAddToAlbum: () -> Unit,
    onMove: (() -> Unit)?, onOpenWith: () -> Unit, onSetWallpaper: (() -> Unit)?, onUseAs: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .7f), Color.Transparent)))
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.viewer_close), tint = ViewerWhite) }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(viewerDate(photo), color = ViewerWhite, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.viewer_position, position, count), color = ViewerMuted, style = MaterialTheme.typography.labelSmall)
        }
        Box {
            IconButton(onClick = { onOverflow(true) }, modifier = Modifier.testTag("viewer-more")) {
                Icon(Icons.Outlined.MoreVert, stringResource(R.string.viewer_more), tint = ViewerWhite)
            }
            DropdownMenu(expanded = overflowOpen, onDismissRequest = { onOverflow(false) }, shape = RoundedCornerShape(18.dp)) {
                ViewerMenuItem(R.string.viewer_details, Icons.Outlined.Info, "viewer-menu-details", onDetails)
                ViewerMenuItem(R.string.viewer_add_to_album, Icons.Outlined.AddPhotoAlternate, "viewer-menu-album", onAddToAlbum)
                onMove?.let { ViewerMenuItem(R.string.viewer_move, Icons.Outlined.DriveFileMove, "viewer-menu-move", it) }
                ViewerMenuItem(R.string.viewer_open_with, Icons.AutoMirrored.Outlined.OpenInNew, "viewer-menu-open-with", onOpenWith)
                onSetWallpaper?.let { ViewerMenuItem(R.string.viewer_set_wallpaper, Icons.Outlined.Wallpaper, "viewer-menu-wallpaper", it) }
                onUseAs?.let { ViewerMenuItem(R.string.viewer_use_as, Icons.Outlined.AssignmentInd, "viewer-menu-use-as", it) }
            }
        }
    }
}

@Composable
private fun ViewerMenuItem(label: Int, icon: ImageVector, tag: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = onClick, leadingIcon = { Icon(icon, null) }, modifier = Modifier.testTag(tag))
}

@Composable
private fun ViewerBottomBar(
    video: ViewerVideo?,
    onShare: () -> Unit, favorite: Boolean, onFavorite: (() -> Unit)?, onEdit: (() -> Unit)?, onDelete: (() -> Unit)?, onDetails: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .8f))))
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (video != null) VideoControls(video)
        // A small handle hints at the swipe-up details, and opens them with a tap.
        Box(Modifier.clip(CircleShape).clickable(onClick = onDetails).padding(horizontal = 18.dp, vertical = 2.dp).testTag("viewer-details-handle")) {
            Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.details_show), tint = ViewerMuted, modifier = Modifier.size(22.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ViewerAction(Icons.Outlined.Share, R.string.viewer_share, "viewer-share", onShare)
            if (onFavorite != null) ViewerAction(if (favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, R.string.photo_favorite,
                "viewer-favorite", onFavorite, tint = if (favorite) ViewerAccent else ViewerWhite,
                description = stringResource(if (favorite) R.string.photo_favorite_remove else R.string.photo_favorite_add))
            if (onEdit != null) ViewerAction(Icons.Outlined.Edit, R.string.viewer_edit, "viewer-edit", onEdit)
            if (onDelete != null) ViewerAction(Icons.Outlined.DeleteOutline, R.string.action_delete, "viewer-delete", onDelete)
        }
    }
}

@Composable
private fun ViewerAction(icon: ImageVector, labelRes: Int, tag: String, onClick: () -> Unit, label: String? = null, tint: Color = ViewerWhite,
                         description: String? = null) {
    val text = label ?: stringResource(labelRes)
    val spoken = description ?: text
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).widthIn(min = 64.dp).padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(tag).semantics { contentDescription = spoken },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(3.dp))
        Text(text, color = ViewerWhite, fontSize = 11.sp, maxLines = 1)
    }
}

private fun viewerDate(photo: Photo): String = if (photo.dateTaken > 0) {
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(photo.dateTaken))
} else photo.name

/** One shared Media3 player for the viewer; only the current page shows it. */
@Stable
private class ViewerVideo(val player: ExoPlayer) {
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var rendered by mutableStateOf(false)
    /** The video's width to its height as it is shown, or 0 while the player has not said. */
    var shape by mutableFloatStateOf(0f)
    /** Whether the video's view has the video's shape, so that its pictures are let be seen. */
    var fitted by mutableStateOf(false)
    var durationMs by mutableLongStateOf(0L)
    var muted by mutableStateOf(false)
    private var current: Triple<String, Long, Long>? = null

    fun load(photo: Photo?) {
        val next = photo?.let { Triple(it.uri, it.dateModified, it.size) }
        if (next == current) return
        current = next
        rendered = false
        shape = 0f
        fitted = false
        failed = false
        durationMs = photo?.durationMillis ?: 0L
        if (photo == null) {
            player.stop()
            player.clearMediaItems()
            return
        }
        player.setMediaItem(MediaItem.fromUri(photo.uri))
        player.prepare()
        player.playWhenReady = true
    }

    fun toggle() {
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }

    fun seekTo(moment: Long) {
        // Stopped for the editor, it would show nothing.
        if (player.playbackState == Player.STATE_IDLE) { player.playWhenReady = false; player.prepare() }
        player.seekTo(moment)
    }

    fun toggleMute() {
        muted = !muted
        player.volume = if (muted) 0f else 1f
    }
}

@Composable
private fun rememberViewerVideo(context: Context): ViewerVideo {
    val video = remember { ViewerVideo(ExoPlayer.Builder(context.applicationContext).build()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(video, lifecycle) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { video.playing = isPlaying }
            override fun onPlaybackStateChanged(playbackState: Int) {
                video.buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) video.player.duration.takeIf { it > 0 }?.let { video.durationMs = it }
            }
            override fun onPlayerError(error: PlaybackException) { video.failed = true }
            override fun onRenderedFirstFrame() { video.rendered = true }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                video.shape = videoShape(videoSize.width, videoSize.height, videoSize.pixelWidthHeightRatio)
            }
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) video.player.pause() }
        video.player.addListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            video.player.removeListener(listener)
            video.player.release()
        }
    }
    return video
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPage(photo: Photo, active: Boolean, video: ViewerVideo, showControls: Boolean, controlsAlpha: () -> Float, onTap: () -> Unit) {
    val currentOnTap by rememberUpdatedState(onTap)
    val state = when {
        active && video.failed -> stringResource(R.string.video_state_unavailable)
        active && video.playing && !video.rendered -> stringResource(R.string.video_state_buffering)
        active && video.playing -> stringResource(R.string.video_state_playing)
        active && video.buffering -> stringResource(R.string.video_state_loading)
        else -> stringResource(R.string.video_state_paused)
    }
    Box(
        Modifier.fillMaxSize().testTag("video-viewer-player").semantics { stateDescription = state }
            .pointerInput(photo.uri) { detectTapGestures(onTap = { currentOnTap() }) },
        contentAlignment = Alignment.Center,
    ) {
        if (active) {
            AndroidView(
                factory = { viewContext ->
                    // From a layout, because only there can a video be asked to draw as part of the page. Drawn beside
                    // it, as it is by default, a video swiped down could not be cut to its small picture's shape or
                    // faded. What that gives up: high dynamic range video shows in standard range here.
                    (LayoutInflater.from(viewContext).inflate(R.layout.viewer_video, null) as PlayerView).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        // The video's pictures stay unseen until its view has the video's shape. That view starts as
                        // large as the page and is fitted a screen refresh or two after the first picture is there:
                        // shown at once, the first picture of every video flashed stretched over the whole page,
                        // behind the small picture standing in for it.
                        videoSurfaceView?.let { surface ->
                            surface.alpha = 0f
                            surface.addOnLayoutChangeListener { view, left, top, right, bottom, _, _, _, _ ->
                                video.fitted = videoFits(right - left, bottom - top, video.shape)
                                view.alpha = if (video.fitted) 1f else 0f
                            }
                        }
                    }
                },
                update = { view ->
                    view.player = video.player
                    // Asked here too: a video with the page's own shape is fitted without its view changing size.
                    view.videoSurfaceView?.let {
                        video.fitted = videoFits(it.width, it.height, video.shape)
                        it.alpha = if (video.fitted) 1f else 0f
                    }
                },
                onRelease = { it.player = null },
                // Fitted here, together with taking the small picture away, as soon as the player says the shape.
                modifier = video.shape.let { shape -> if (shape > 0f) Modifier.aspectRatio(shape) else Modifier.fillMaxSize() },
            )
        }
        // The thumbnail covers the surface until the first frame arrives and is let be seen, so swiping never flashes black.
        if (!active || !video.rendered || !video.fitted) {
            AsyncImage(rememberThumbnailRequest(photo), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        when {
            active && video.failed -> Text(stringResource(R.string.video_unavailable), color = ViewerWhite,
                modifier = Modifier.background(Color.Black.copy(alpha = .6f), RoundedCornerShape(12.dp)).padding(12.dp))
            active && video.buffering && !video.rendered -> CircularProgressIndicator(color = ViewerAccent)
            active && (showControls || !video.playing) -> IconButton(
                onClick = { video.toggle() },
                // It goes with the controls as the video is pulled down, rather than shrink into the small picture with it.
                modifier = Modifier.size(68.dp).graphicsLayer { alpha = controlsAlpha() }.background(Color.Black.copy(alpha = .45f), CircleShape),
            ) {
                Icon(if (video.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    stringResource(if (video.playing) R.string.video_pause else R.string.video_play), tint = ViewerWhite, modifier = Modifier.size(38.dp))
            }
            !active -> Icon(Icons.Outlined.PlayCircle, null, tint = ViewerWhite.copy(alpha = .85f), modifier = Modifier.size(56.dp))
        }
    }
}

/** A video's width to its height as it is shown, from its size in pixels and the shape of one pixel; 0 while that is unknown. */
internal fun videoShape(width: Int, height: Int, pixelShape: Float): Float =
    if (width <= 0 || height <= 0) 0f else width * (if (pixelShape > 0f) pixelShape else 1f) / height

/** Whether a view of [width] by [height] has a video's [shape], its width to its height, near enough to show the video unstretched. */
internal fun videoFits(width: Int, height: Int, shape: Float): Boolean =
    shape > 0f && width > 0 && height > 0 && abs(width.toFloat() / height / shape - 1f) <= .03f

@Composable
private fun VideoControls(video: ViewerVideo) {
    var position by remember { mutableLongStateOf(video.player.currentPosition) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(video) {
        while (true) {
            if (dragging == null) position = video.player.currentPosition
            delay(200)
        }
    }
    val duration = video.durationMs.coerceAtLeast(1L)
    val fraction = dragging ?: (position.toFloat() / duration).coerceIn(0f, 1f)
    val seekLabel = stringResource(R.string.video_seek)
    Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { video.toggle() }) {
            Icon(if (video.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                stringResource(if (video.playing) R.string.video_pause else R.string.video_play), tint = ViewerWhite)
        }
        Text(formatPlaybackTime((fraction * duration).toLong()), color = ViewerWhite, fontSize = 12.sp)
        Slider(
            value = fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { video.seekTo((it * duration).toLong()); position = (it * duration).toLong() }
                dragging = null
            },
            colors = SliderDefaults.colors(thumbColor = ViewerWhite, activeTrackColor = ViewerAccent, inactiveTrackColor = ViewerMuted.copy(alpha = .35f)),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).testTag("video-seek").semantics { contentDescription = seekLabel },
        )
        Text(formatPlaybackTime(video.durationMs), color = ViewerMuted, fontSize = 12.sp)
        IconButton(onClick = { video.toggleMute() }) {
            Icon(if (video.muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                stringResource(if (video.muted) R.string.video_unmute else R.string.video_mute), tint = ViewerWhite)
        }
    }
}

internal fun formatPlaybackTime(millis: Long): String {
    val seconds = (millis.coerceAtLeast(0) / 1000)
    val hours = seconds / 3600
    return if (hours > 0) "%d:%02d:%02d".format(hours, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)
}

/**
 * A photo's page. [onLoaded] comes once the page is on screen and its original has been read, or could not be. With
 * [sharpZoom], zooming in reads the part on screen at full detail, and the area around it at half the detail, and allows
 * zooming to twice the photo's real size (see SharpZoomLayer.kt); without it, zoom enlarges the page-sized picture up
 * to 5×.
 */
@Composable
private fun ZoomablePhoto(photo: Photo, active: Boolean, sharpZoom: Boolean, onZoomChanged: (Boolean) -> Unit, onTap: () -> Unit, onLoaded: () -> Unit,
    onPicture: (IntSize?) -> Unit = {}) {
    val context = LocalContext.current
    val request = remember(context, photo.uri, photo.dateModified, photo.size) {
        viewerRequest(context, photo)
            // Reuse the grid's already decoded bitmap immediately, while Coil loads the
            // original at viewer size. This does not start a second thumbnail request.
            .placeholderMemoryCacheKey(thumbnailMemoryCacheKey(photo))
            .crossfade(false)
            .build()
    }
    var scale by remember(photo.uri) { mutableFloatStateOf(1f) }
    var offset by remember(photo.uri) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var loading by remember(photo.uri) { mutableStateOf(true) }
    var failed by remember(photo.uri) { mutableStateOf(false) }
    var settled by remember(photo.uri) { mutableStateOf(false) }
    // The size of Coil's picture once it is a still one; sharp parts are drawn over it.
    var picture by remember(photo.uri) { mutableStateOf<IntSize?>(null) }
    // The size of whatever picture is on the page, the grid's while the photo loads: zoomed, it is kept on screen.
    var shown by remember(photo.uri) { mutableStateOf<IntSize?>(null) }
    val detail = remember(photo.uri) { SharpDetail() }
    ReadSharpParts(detail, photo, enabled = sharpZoom && active, page = size, picture = picture, scale = { scale }, offset = { offset })
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnZoomChanged by rememberUpdatedState(onZoomChanged)
    val currentOnLoaded by rememberUpdatedState(onLoaded)
    LaunchedEffect(active, settled) {
        if (active && settled) currentOnLoaded()
    }
    // The size of the picture on the page, for the viewer: the page that is on screen tells it.
    val currentOnPicture by rememberUpdatedState(onPicture)
    LaunchedEffect(active, shown) {
        if (active) currentOnPicture(shown)
    }

    fun boundedOffset(candidate: Offset, zoom: Float): Offset = boundedPan(candidate, zoom, size, shown)
    // Kept on screen when its place there changes, such as after turning the phone.
    LaunchedEffect(size, shown) {
        if (scale > 1f) offset = boundedOffset(offset, scale)
    }
    LaunchedEffect(active, scale > 1f) {
        if (active) currentOnZoomChanged(scale > 1f)
    }
    // A page is reset after leaving it, keeping a fresh swipe sequence predictable.
    LaunchedEffect(active) {
        if (!active) { scale = 1f; offset = Offset.Zero }
    }

    Box(
        modifier = Modifier.fillMaxSize().testTag("photo-viewer-image").clipToBounds().onSizeChanged { size = it }
            .semantics {
                this[ViewerZoomKey] = ViewerZoom(scale, detail.maxZoom, detail.part?.sampleSize ?: 0, detail.part?.area, offset,
                    detail.around?.sampleSize ?: 0, detail.around?.area)
            }
            .pointerInput(photo.uri) {
                detectTapGestures(
                    onTap = { currentOnTap() },
                    onDoubleTap = { tap ->
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                            val center = Offset(size.width / 2f, size.height / 2f)
                            offset = boundedOffset((center - tap) * (scale - 1), scale)
                        }
                    },
                )
            }
            .pointerInput(photo.uri) {
                // Pinch at any time; pan only while zoomed. Single-finger swipes stay with the pager and the viewer.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val multiTouch = event.changes.count { it.pressed } > 1
                        if (multiTouch || scale > 1f) {
                            val previousScale = scale
                            val nextScale = (previousScale * event.calculateZoom()).coerceIn(1f, detail.maxZoom)
                            val centroid = event.calculateCentroid(useCurrent = false)
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val focalPoint = if (centroid == Offset.Unspecified) Offset.Zero else centroid - center
                            val ratio = nextScale / previousScale
                            offset = boundedOffset((offset - focalPoint) * ratio + focalPoint + event.calculatePan(), nextScale)
                            scale = nextScale
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = request,
            contentDescription = photo.name,
            contentScale = ContentScale.Fit,
            onLoading = { loading = it.painter == null; failed = false; settled = false; picture = null; shown = it.painter.pictureSize() },
            onSuccess = { state ->
                loading = false; failed = false; settled = true
                // An animation (GIF, animated WebP) is not a still picture and keeps the plain zoom.
                picture = (state.result.drawable as? BitmapDrawable)?.bitmap?.let { IntSize(it.width, it.height) }
                shown = state.painter.pictureSize()
            },
            onError = { loading = false; failed = true; settled = true; picture = null; shown = null },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            }.drawSharpDetail(detail),
        )
        if (loading) CircularProgressIndicator(color = ViewerAccent, modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
        if (failed) {
            Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Info, null, tint = ViewerMuted, modifier = Modifier.size(32.dp))
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.viewer_photo_unavailable), color = ViewerWhite, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.viewer_photo_unavailable_message), color = ViewerMuted,
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
        }
    }
}


/**
 * Where a photo zoomed by [zoom] around the page's middle may be moved, given the move [candidate]: never so far that
 * the screen shows past its edge where it is larger than the screen, and in the middle where it is smaller. [picture] is
 * the size of the picture on the [page], drawn fitted and centred as Coil draws it; while unknown, the page's own edges
 * count. Not zoomed, the photo does not move.
 */
internal fun boundedPan(candidate: Offset, zoom: Float, page: IntSize, picture: IntSize?): Offset {
    if (zoom <= 1f) return Offset.Zero
    val bounds = picture?.takeIf { it.width > 0 && it.height > 0 }?.let { fittedPicture(page.width, page.height, it.width, it.height) }
        ?: PictureBounds(0, 0, page.width, page.height)
    return Offset(panAxis(candidate.x, zoom, bounds.left, bounds.width, page.width), panAxis(candidate.y, zoom, bounds.top, bounds.height, page.height))
}

/** One direction of [boundedPan], for a photo from [start] to [start] + [length] along a [page] this long. */
private fun panAxis(candidate: Float, zoom: Float, start: Int, length: Int, page: Int): Float {
    val middle = page / 2f
    // The photo's edges on the screen, zoomed, before any move.
    val near = middle + (start - middle) * zoom
    val far = middle + (start + length - middle) * zoom
    return if (far - near >= page) candidate.coerceIn(page - far, -near) else (page - near - far) / 2f
}

/** A painter's size in whole pixels, or null when it has none (nothing loaded yet). */
private fun Painter?.pictureSize(): IntSize? = this?.intrinsicSize?.takeIf { it.isSpecified && it.width > 0f && it.height > 0f }
    ?.let { IntSize(it.width.roundToInt(), it.height.roundToInt()) }

@Composable
private fun DetailsPanel(
    photo: Photo, onClose: () -> Unit,
    handleModifier: Modifier, listModifier: Modifier,
) {
    val context = LocalContext.current
    val details by produceState<PhotoMetadataDetails?>(null, photo.uri, photo.dateModified, photo.size) {
        value = null
        value = PhotoMetadataDetailsReader.load(context, photo)
    }
    // Every category starts collapsed; the summary above them covers date, place and rating.
    var expanded by rememberSaveable { mutableStateOf(emptySet<String>()) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
        Column(handleModifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .4f)))
            }
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(if (photo.isVideo) R.string.details_video_title else R.string.details_photo_title),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(photo.name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, stringResource(R.string.details_close), tint = MaterialTheme.colorScheme.onSurface) }
            }
        }
        LazyColumn(listModifier.fillMaxWidth().weight(1f).testTag("photo-details-list")) {
            item(key = "summary") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (photo.dateTaken > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.CalendarToday, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Text(DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT).format(Date(photo.dateTaken)),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    val latitude = photo.latitude
                    val longitude = photo.longitude
                    if (latitude != null && longitude != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.Place, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Text("%.5f, %.5f".format(latitude, longitude), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { openLocation(context, latitude, longitude) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
                            Text(stringResource(R.string.details_open_map))
                        }
                    }
                }
            }
            item(key = "rating") {
                if (photo.embeddedRating > 0) {
                    val ratingLabel = stringResource(R.string.details_rating_value, photo.embeddedRating)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp).semantics(mergeDescendants = true) {}
                        .testTag("details-rating"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row {
                            (1..5).forEach { star ->
                                Icon(if (photo.embeddedRating >= star) Icons.Filled.Star else Icons.Outlined.StarBorder, null,
                                    tint = if (photo.embeddedRating >= star) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(ratingLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 22.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            val loaded = details
            if (loaded == null) {
                item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                    }
                }
            } else {
                loaded.notice?.let { notice ->
                    item(key = "notice") { Text(notice, Modifier.padding(horizontal = 22.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                }
                loaded.categories.forEach { category ->
                    val open = category.section.name in expanded
                    item(key = "category-${category.section.name}") {
                        val title = stringResource(category.section.titleRes)
                        val stateLabel = stringResource(if (open) R.string.details_expanded else R.string.details_collapsed)
                        Row(
                            Modifier.fillMaxWidth().semantics { stateDescription = stateLabel }.clickable {
                                expanded = if (open) expanded - category.section.name else expanded + category.section.name
                            }.padding(horizontal = 22.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Text(category.entries.size.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.width(10.dp))
                            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                stringResource(if (open) R.string.details_collapse else R.string.details_expand, title), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (open) {
                        if (category.entries.isEmpty()) {
                            item(key = "empty-${category.section.name}") {
                                Text(stringResource(R.string.details_no_metadata), Modifier.padding(start = 22.dp, end = 22.dp, bottom = 14.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        itemsIndexed(category.entries, key = { index, _ -> "${category.section.name}-$index" }) { _, entry ->
                            MetadataValue(entry)
                        }
                    }
                    item(key = "divider-${category.section.name}") {
                        HorizontalDivider(Modifier.padding(horizontal = 22.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
            item(key = "end") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun MetadataValue(entry: MetadataDetail) {
    val clipboard = LocalClipboardManager.current
    var expanded by remember(entry) { mutableStateOf(false) }
    val longValue = entry.value.length > 300
    Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(entry.label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            IconButton(onClick = { clipboard.setText(AnnotatedString(entry.value)) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.ContentCopy, stringResource(R.string.details_copy, entry.label), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
        }
        SelectionContainer {
            Text(if (longValue && !expanded) entry.value.take(300) + "…" else entry.value,
                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
        }
        if (longValue) {
            TextButton(onClick = { expanded = !expanded }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
                Text(stringResource(if (expanded) R.string.details_show_less else R.string.details_show_all))
            }
        }
    }
}
