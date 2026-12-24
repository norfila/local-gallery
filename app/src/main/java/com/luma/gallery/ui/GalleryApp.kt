@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.luma.gallery.ui

import android.content.ComponentCallbacks2
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.luma.gallery.GalleryViewModel
import com.luma.gallery.R
import com.luma.gallery.data.*
import com.luma.gallery.image.folderElsewhere
import com.luma.gallery.widget.AlbumWidgetProvider
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Destination { LIBRARY, ALBUMS, PLACES }

/**
 * [source] is the library the lists were made from: they are made on a worker, so they can lag behind it. [scope]
 * says whose photos they are (see [photoListingScope]): an album's, a folder's, a page's.
 */
private data class PhotoListing(val source: List<Photo> = emptyList(), val base: List<Photo> = emptyList(), val filtered: List<Photo> = emptyList(),
    val scope: String = "")

/**
 * Whose photos a page lists, as a name that differs wherever the photos do: those of the album [albumId] when one is
 * open; on the library page ([library]) those of Hidden, Favorites or the chosen [shortcut], within [folder] when one
 * is open; everywhere else (map, countries, statistics, the list of albums) all that are not hidden. In an album
 * [albumView] and [albumFolder] narrow it down as [shortcut] and [folder] do in the library.
 */
internal fun photoListingScope(albumId: Long?, library: Boolean, shortcut: LibraryShortcut, folder: String?, hidden: Boolean, favorites: Boolean,
                               albumView: LibraryShortcut = LibraryShortcut.ALL, albumFolder: String? = null): String {
    val page = when {
        hidden -> "hidden"
        favorites -> "favorites"
        shortcut == LibraryShortcut.PHOTOS -> "photos"
        shortcut == LibraryShortcut.VIDEOS -> "videos"
        else -> "all"
    }
    return when {
        // An album's Folders view lists all its photos, to sort them into folders, as All does.
        albumId != null -> "album:$albumId/" + when {
            albumFolder != null -> "folder/$albumFolder"
            albumView == LibraryShortcut.PHOTOS -> "photos"
            albumView == LibraryShortcut.VIDEOS -> "videos"
            else -> "all"
        }
        library && folder != null -> "$page/$folder"
        library -> page
        else -> "all"
    }
}

@Composable
fun GalleryApp(
    model: GalleryViewModel,
    hasPhotoAccess: Boolean,
    hasFullPhotoAccess: Boolean,
    hasLocationAccess: Boolean,
    onRequestPhotos: () -> Unit,
    onRequestLocation: () -> Unit,
    requestedAlbumId: Long? = null,
    onAlbumRequestHandled: () -> Unit = {},
    requestedPhoto: Photo? = null,
    onPhotoRequestHandled: () -> Unit = {},
    hasAllFilesAccess: Boolean = false,
) {
    var tab by rememberSaveable { mutableStateOf(when (model.startPage) { StartPage.ALBUMS -> Destination.ALBUMS; StartPage.PLACES -> Destination.PLACES; else -> Destination.LIBRARY }) }
    var countryView by rememberSaveable { mutableStateOf(model.startPage == StartPage.COUNTRIES) }
    var statsView by rememberSaveable { mutableStateOf(false) }
    // A tap on the statistics page opens the library or a country; Back then returns to the statistics with the
    // search and filters they had.
    var statsReturn by rememberSaveable { mutableStateOf(false) }
    var statsReturnQuery by rememberSaveable(stateSaver = PhotoQuerySaver) { mutableStateOf(PhotoQuery()) }
    var countryFocus by remember { mutableStateOf<String?>(null) }
    val statsListState = rememberLazyListState()
    val statsGraph = rememberYearGraphState()
    var hiddenPageOpen by rememberSaveable { mutableStateOf(false) }
    val hiddenView = hiddenPageOpen && tab == Destination.LIBRARY
    var favoritesPageOpen by rememberSaveable { mutableStateOf(false) }
    val favoritesView = favoritesPageOpen && tab == Destination.LIBRARY
    var selectedAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var libraryShortcut by rememberSaveable { mutableStateOf(when (model.startPage) {
        StartPage.PHOTOS -> LibraryShortcut.PHOTOS
        StartPage.VIDEOS -> LibraryShortcut.VIDEOS
        StartPage.FOLDERS -> LibraryShortcut.FOLDERS
        else -> LibraryShortcut.ALL
    }) }
    var libraryMenuOpen by remember { mutableStateOf(false) }
    var selectedFolderKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Inside an album: All, Photos, Videos or Folders, as in the library, and the folder opened from Folders. Each album
    // opens at the view last chosen in it.
    var albumView by rememberSaveable(selectedAlbumId) { mutableStateOf(model.albums.firstOrNull { it.id == selectedAlbumId }?.view
        ?.let { saved -> LibraryShortcut.entries.firstOrNull { it.name == saved } } ?: LibraryShortcut.ALL) }
    val chooseAlbumView: (LibraryShortcut) -> Unit = { view ->
        albumView = view
        selectedAlbumId?.let { model.setAlbumView(it, view.name.takeIf { view != LibraryShortcut.ALL }) }
    }
    var albumFolderKey by rememberSaveable(selectedAlbumId) { mutableStateOf<String?>(null) }
    var query by rememberSaveable(stateSaver = PhotoQuerySaver) { mutableStateOf(PhotoQuery()) }
    var order by rememberSaveable { mutableStateOf(PhotoOrder.NEWEST) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var fullFiltersInitially by rememberSaveable { mutableStateOf(false) }
    // Saved, so Settings stays open when choosing a language rebuilds the screen.
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var layoutOpen by remember { mutableStateOf(false) }
    var albumOptions by remember { mutableStateOf<Album?>(null) }
    var widgetAlbum by remember { mutableStateOf<Album?>(null) }
    var newAlbum by remember { mutableStateOf(false) }
    var renameAlbum by remember { mutableStateOf<Album?>(null) }
    var deleteAlbum by remember { mutableStateOf<Album?>(null) }
    var folderAlbum by remember { mutableStateOf<Album?>(null) }
    var coverAlbum by remember { mutableStateOf<Album?>(null) }
    var pickingForAlbum by remember { mutableStateOf<Long?>(null) }
    var addingUris by remember { mutableStateOf(setOf<String>()) }
    // The open photo survives a rebuilt activity (language change, process death); the list beside it is
    // rebuilt from the page instead, since thousands of URIs could exceed Android's saved-state limit.
    var viewerUri by rememberSaveable { mutableStateOf<String?>(null) }
    var editingPhoto by remember { mutableStateOf<Photo?>(null) }
    var mapMaximized by remember { mutableStateOf(false) }
    // The map once opened, kept while other pages are shown (see where it is laid out), with the photos it last showed.
    var mapKept by remember { mutableStateOf(false) }
    val mapPhotos = remember { arrayOfNulls<List<Photo>>(1) }
    val mapOnScreen = remember { BooleanArray(1) }
    var movingPhotos by remember { mutableStateOf<List<Photo>>(emptyList()) }
    var moveNote by remember { mutableStateOf<MoveNote?>(null) }
    var copyNote by remember { mutableStateOf<CopyNote?>(null) }
    // Items a move gave a new URI, old to new, until the library has them: an open photo stays open across it.
    var replacedUris by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var editedPhoto by remember { mutableStateOf<Photo?>(null) }
    var viewerUris by remember { mutableStateOf<List<String>>(emptyList()) }
    // The photo the viewer shows now, after paging; the map keeps it in view in the place it was opened from.
    var viewerShownUri by remember { mutableStateOf<String?>(null) }
    // Counts the photos opened from a page. Each gets a viewer of its own, so that one tapped while the photo before
    // it is still on its way out is not closed along with that one.
    var viewerOpenings by remember { mutableIntStateOf(0) }
    var externalAlbumNotice by remember { mutableStateOf(false) }
    var binOpen by rememberSaveable { mutableStateOf(false) }
    var folderLayoutOpen by remember { mutableStateOf(false) }
    // Folders, albums and countries share one arrangement.
    val coverArrangement = CoverArrangement(model.folderColumns, model.folderLayout, model.roundedFolderCorners, model.showCoverCounts)
    var folderInfoOpen by remember { mutableStateOf(false) }
    var hiddenAccessOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val hiddenActions = rememberHiddenAccessActions(model, snackbar)
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val context = LocalContext.current
    // When Android runs short of memory, or the app waits in the background, a map out of sight is let go; it loads
    // again the next time it is opened.
    DisposableEffect(context) {
        val callbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java") override fun onLowMemory() = onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
            override fun onTrimMemory(level: Int) {
                val short = level in ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW..ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                    level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
                if (short && !mapOnScreen[0]) { mapKept = false; mapPhotos[0] = null }
            }
        }
        context.applicationContext.registerComponentCallbacks(callbacks)
        onDispose { context.applicationContext.unregisterComponentCallbacks(callbacks) }
    }
    val dark = LocalGalleryDarkTheme.current
    val resources = LocalResources.current
    // Android's approval window before a move or delete can be switched off (Android 12+), but only in Android's
    // settings. Gallery says so once, right after that window has interrupted the user; later it is in Settings.
    val preferences = remember(context) { AppPreferences(context) }
    var offerMediaManagement by remember { mutableStateOf(false) }
    fun androidAsked() {
        if (MediaManagement.supported && !MediaManagement.granted(context) && !preferences.mediaManagementOffered()) offerMediaManagement = true
    }
    // Photos deleted one after another share one note that counts them, rather than a queue of notes. Its Undo puts
    // back those that went to Android's bin.
    val restoreFromBin = rememberBinRestore(onRestored = model::restoreToLibrary,
        onMessage = { message -> scope.launch { snackbar.showNote(message, icon = NoteIcons.Problem) } })
    val deleteNote = rememberCountingNote<Photo>(snackbar, Icons.Outlined.DeleteOutline, onAction = restoreFromBin)
    // A photo opened afterwards would cover the note, which then showed again on the way back; it goes away instead.
    val viewerOpen = viewerUri != null
    LaunchedEffect(viewerOpen) { if (viewerOpen) deleteNote.dismiss() }
    val deletePhotos = rememberDeleteAction(
        onDeleted = { uris ->
            if (uris.isNotEmpty()) {
                val binned = model.photos.filter { it.uri in uris && MediaBin.supported && mediaStoreUri(it) != null }
                // Library items go to the bin through Android's window; hidden files are deleted without it.
                if (MediaBin.supported && model.photos.any { it.uri in uris && !it.hidden }) androidAsked()
                model.removeFromLibrary(uris)
                selected = selected - uris
                val current = viewerUri
                if (current != null) {
                    val remaining = viewerUris.filterNot { it in uris }
                    if (remaining.isEmpty()) {
                        viewerUri = null
                        if (requestedPhoto != null) onPhotoRequestHandled()
                    } else if (current in uris) {
                        val index = viewerUris.indexOf(current)
                        viewerUri = viewerUris.drop(index + 1).firstOrNull { it !in uris } ?: viewerUris.take(index).lastOrNull { it !in uris }
                    }
                    viewerUris = remaining
                }
                deleteNote.add(uris.size, resources.getString(R.string.action_undo), binned) { total ->
                    resources.getQuantityString(if (MediaBin.supported) R.plurals.moved_to_bin else R.plurals.deleted_count, total, total)
                }
            }
        },
        onMessage = { message -> scope.launch { snackbar.showNote(message, icon = NoteIcons.Problem) } },
    )
    // Hearts go to Gallery's own list at once; only Settings sends them to Android (see PhotoFavorites).
    val markFavorite: (List<Photo>, Boolean) -> Unit = { photos, favorite -> model.markFavorites(photos.filter { it.favorite != favorite }, favorite) }
    val selectionAllFavorite = remember(selected, model.photos) {
        selected.isNotEmpty() && model.photos.filter { it.uri in selected }.let { chosen -> chosen.isNotEmpty() && chosen.all { it.favorite } }
    }
    val album = model.albums.firstOrNull { it.id == selectedAlbumId }
    val library = model.photos
    val destination = tab
    val shortcut = libraryShortcut
    val folderScope = selectedFolderKey
    val activeQuery = query
    val activeOrder = order
    // Metadata arrives while the user scrolls. Scope, filter and sort snapshots on a worker,
    // rather than repeatedly doing whole-library work in the frame that draws the grid.
    val hiddenPage = hiddenView
    val favoritesPage = favoritesView
    val inAlbumView = albumView
    val inAlbumFolder = albumFolderKey.takeIf { inAlbumView == LibraryShortcut.FOLDERS }
    val listingScope = photoListingScope(album?.id.takeIf { destination == Destination.ALBUMS }, destination == Destination.LIBRARY, shortcut,
        folderScope, hiddenPage, favoritesPage, inAlbumView, inAlbumFolder)
    val listed by produceState(initialValue = PhotoListing(), library, destination, album, shortcut, folderScope, activeQuery, activeOrder, hiddenPage, favoritesPage,
        inAlbumView, inAlbumFolder) {
        value = withContext(Dispatchers.Default) {
            // Hidden media appears only on the Hidden page, and in albums or favorites it was added to on purpose.
            val visible = library.filterNot { it.hidden }
            val pageLibrary = if (hiddenPage) library.filter { it.hidden } else if (favoritesPage) library.filter { it.favorite } else when (shortcut) {
                LibraryShortcut.PHOTOS -> visible.filterNot { it.isVideo }
                LibraryShortcut.VIDEOS -> visible.filter { it.isVideo }
                LibraryShortcut.ALL, LibraryShortcut.FOLDERS -> visible
            }
            val scoped = when {
                destination == Destination.ALBUMS && album != null -> album.photos(library).let { photos ->
                    when (inAlbumView) {
                        LibraryShortcut.PHOTOS -> photos.filterNot { it.isVideo }
                        LibraryShortcut.VIDEOS -> photos.filter { it.isVideo }
                        LibraryShortcut.FOLDERS -> if (inAlbumFolder != null) photos.filter { it.folderKey == inAlbumFolder } else photos
                        LibraryShortcut.ALL -> photos
                    }
                }
                destination == Destination.LIBRARY && folderScope != null -> pageLibrary.filter { it.folderKey == folderScope }
                destination == Destination.LIBRARY -> pageLibrary
                else -> visible
            }
            val matching = activeQuery.apply(scoped)
            val ordered = when (activeOrder) {
                PhotoOrder.NEWEST -> matching.sortedByDescending { it.dateTaken }
                PhotoOrder.OLDEST -> matching.sortedBy { it.dateTaken }
                PhotoOrder.RATING -> matching.sortedWith(compareByDescending<Photo> { it.rating }.thenByDescending { it.dateTaken })
                PhotoOrder.NAME -> matching.sortedBy { it.name.lowercase(Locale.ROOT) }
            }
            PhotoListing(library, scoped, ordered, listingScope)
        }
    }
    // The list is kept until the next one is made, which takes a moment on a worker. Kept from another page, it is
    // not this page's: an album just opened showed the first photos of the whole library until its own were listed,
    // and Hidden or Favorites could show for a moment what the page before had. Such a page shows nothing meanwhile.
    // A list of the same photos searched or sorted differently stays, so typing in the search does not blank the page.
    val listingStale = listed.scope != listingScope
    val listing = if (listingStale) PhotoListing() else listed
    val base = listing.base
    val filtered = listing.filtered
    // Right after a start the library is not read yet, or its list is still being sorted: an empty page then only
    // means "not ready", so it shows nothing rather than "no photos" for a moment.
    val listingPending = !model.libraryListed || (listing.source.isEmpty() && library.isNotEmpty())
    // The library itself, not one of the pages that share its search: Countries, Statistics and Hidden.
    val plainLibrary = tab == Destination.LIBRARY && !countryView && !statsView && !hiddenView && !favoritesView
    val showingAlbumFolders = tab == Destination.ALBUMS && album != null && albumView == LibraryShortcut.FOLDERS && albumFolderKey == null
    val showingFolders = showingAlbumFolders || !countryView && !statsView && !favoritesView && tab == Destination.LIBRARY && (hiddenView || libraryShortcut == LibraryShortcut.FOLDERS) && selectedFolderKey == null
    // A folder opened from an album's Folders view, shown with the album's photos in it.
    val openAlbumFolder = albumFolderKey.takeIf { album != null && albumView == LibraryShortcut.FOLDERS }
    val needsHiddenSetup = hiddenView && !hasAllFilesAccess && model.hiddenMediaFolders.isEmpty()
    // The floating bar holds the pages chosen in Settings, in their order. The open page is shown as chosen. Pages
    // that sit on the library (Favorites, Statistics, Countries) show Library when they are not in the bar, as
    // before; Albums and Map are pages of their own, so without them in the bar nothing is shown as chosen.
    val barItems = model.navigationItems
    val currentBarItem = when {
        tab == Destination.ALBUMS -> NavigationItem.ALBUMS
        tab == Destination.PLACES -> NavigationItem.MAP
        favoritesView -> NavigationItem.FAVORITES
        statsView -> NavigationItem.STATISTICS
        countryView -> NavigationItem.COUNTRIES
        else -> NavigationItem.LIBRARY
    }
    val barIndex = barItems.indexOf(currentBarItem).let { index ->
        if (index >= 0 || currentBarItem == NavigationItem.ALBUMS || currentBarItem == NavigationItem.MAP) index
        else barItems.indexOf(NavigationItem.LIBRARY)
    }
    // Lists, the map and notes keep clear of the floating bar at its chosen height, or of the selection bar
    // (always the standard height) while it takes the bar's place.
    val barClearance = if (selected.isNotEmpty()) navigationBarClearance(NavigationSize.MEDIUM, labels = true)
        else navigationBarClearance(model.navigationSize, model.navigationLabels)
    fun showPhoto(photo: Photo) { libraryMenuOpen = false; focus.clearFocus(); keyboard?.hide(); viewerUris = filtered.map { it.uri }; viewerShownUri = null; viewerOpenings++; viewerUri = photo.uri }
    BackHandler(!drawer.isOpen && (selected.isNotEmpty() || album != null || selectedFolderKey != null)) {
        if (selected.isNotEmpty()) selected = emptySet()
        else if (openAlbumFolder != null) albumFolderKey = null
        else { selectedAlbumId = null; selectedFolderKey = null; query = PhotoQuery() }
    }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    LaunchedEffect(drawer.isOpen) { if (drawer.isOpen) libraryMenuOpen = false }
    LaunchedEffect(requestedAlbumId, model.libraryReady) {
        if (requestedAlbumId != null && model.libraryReady) {
            libraryMenuOpen = false
            tab = Destination.ALBUMS
            countryView = false
            statsView = false
            statsReturn = false
            favoritesPageOpen = false
            selectedFolderKey = null
            query = PhotoQuery()
            selected = emptySet()
            viewerUri = null
            selectedAlbumId = model.albums.firstOrNull { it.id == requestedAlbumId }?.id
            onAlbumRequestHandled()
            if (selectedAlbumId == null && requestedAlbumId > 0) snackbar.showNote(resources.getString(R.string.album_missing), icon = NoteIcons.Problem)
        }
    }
    LaunchedEffect(requestedPhoto?.uri) {
        requestedPhoto?.let { photo ->
            libraryMenuOpen = false
            focus.clearFocus(); keyboard?.hide()
            viewerUris = listOf(photo.uri)
            viewerUri = photo.uri
        }
    }
    // "Rotate only when viewing photos" (phones): the library stays upright; an open photo, the editor or the
    // full-screen map follows the phone and Android's auto-rotate setting again. Tablets always turn freely.
    val activity = LocalActivity.current
    val phone = LocalConfiguration.current.smallestScreenWidthDp < 600
    val holdUpright = phone && model.rotateOnlyInViewer && viewerUri == null && editingPhoto == null && !mapMaximized
    LaunchedEffect(activity, holdUpright) {
        activity?.requestedOrientation = if (holdUpright) ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    // Short screens (a phone turned sideways, split screen): the header and the floating navigation step aside
    // while the photos scroll on, and return with any scroll back. Tall screens keep them in place.
    val bars = rememberScrollAwayBars()
    val shortScreen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp
    val touchExploration = rememberTouchExplorationEnabled()
    val barsMayHide = shortScreen && !touchExploration && selected.isEmpty() && !libraryMenuOpen && tab != Destination.PLACES
    SideEffect { bars.enabled = barsMayHide }
    LaunchedEffect(barsMayHide, tab, countryView, statsView, hiddenView, favoritesView, libraryShortcut, selectedAlbumId, selectedFolderKey, query) { bars.show() }
    val barsShown = !barsMayHide || !bars.hidden
    LaunchedEffect(model.error) {
        model.error?.let { snackbar.showNote(it, icon = NoteIcons.Problem); model.clearError() }
    }
    // Notes from opening other apps, the wallpaper and photos other apps send.
    LaunchedEffect(Unit) { GalleryNotes.notes.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(model.photos) {
        if (selected.isNotEmpty()) {
            val available = withContext(Dispatchers.Default) { library.mapTo(hashSetOf()) { it.uri } }
            selected = selected.intersect(available)
        }
    }

    val chooseLibraryView: (LibraryShortcut) -> Unit = { shortcut ->
        libraryShortcut = shortcut; libraryMenuOpen = false
        selectedFolderKey = null; selected = emptySet()
    }
    fun navigate(destination: Destination, countries: Boolean = false, library: LibraryShortcut = LibraryShortcut.ALL, clearQuery: Boolean = true,
                 hidden: Boolean = false, stats: Boolean = false, favorites: Boolean = false) {
        focus.clearFocus(); keyboard?.hide()
        libraryMenuOpen = false
        tab = destination; countryView = countries; statsView = stats; hiddenPageOpen = hidden; favoritesPageOpen = favorites
        statsReturn = false; countryFocus = null
        libraryShortcut = library
        selectedAlbumId = null; selectedFolderKey = null; selected = emptySet()
        if (clearQuery) query = PhotoQuery()
        scope.launch { drawer.close() }
    }
    /** From a statistics line to the library with its filter added, or to one country on the Countries page. */
    fun openFromStatistics(criteria: PhotoQuery? = null, country: String? = null) {
        val before = query
        navigate(Destination.LIBRARY, countries = country != null, clearQuery = false)
        if (criteria != null) query = before.addFilterCriteria(criteria, replaceConflicts = true)
        countryFocus = country
        statsReturnQuery = before; statsReturn = true
    }
    // The Hidden page is a side trip: Back returns to the library, as does switching the page off.
    BackHandler(!drawer.isOpen && hiddenView && selected.isEmpty() && selectedFolderKey == null) { navigate(Destination.LIBRARY) }
    // Favorites is a side trip too, like Hidden.
    BackHandler(!drawer.isOpen && favoritesView && selected.isEmpty() && !statsReturn) { navigate(Destination.LIBRARY) }
    BackHandler(!drawer.isOpen && statsReturn && !statsView && tab == Destination.LIBRARY && selected.isEmpty() && selectedFolderKey == null) {
        val earlier = statsReturnQuery
        navigate(Destination.LIBRARY, stats = true, clearQuery = false)
        query = earlier
    }
    LaunchedEffect(model.showHiddenMedia) { if (!model.showHiddenMedia && hiddenPageOpen) navigate(Destination.LIBRARY) }
    // While the drawer slides open, its drag takes a new touch as catching the drawer and keeps it from the items, so a
    // quick tap on an item did nothing. The drag is off until the drawer is open; such a tap then reaches the item.
    // (Meanwhile a tap on the page beside the drawer closes it; see the Box around the Scaffold.)
    val drawerOpening by remember { derivedStateOf { drawer.isAnimationRunning && drawer.targetValue == DrawerValue.Open } }
    // Without that drag, a swipe to close it waited for the opening to end; such a swipe now closes it at once.
    val closeDrawer: () -> Unit = { scope.launch { drawer.close() } }
    val closingSign = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -1f else 1f
    val drawerSheet = remember { DrawerSheetPlace() }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !drawerOpening && viewerUri == null && (drawer.isOpen || tab != Destination.PLACES),
        drawerContent = {
            ModalDrawerSheet(Modifier.widthIn(max = 320.dp).testTag("navigation-drawer")
                .then(if (drawerOpening) Modifier.swipeClosedWhileOpening(closingSign, page = false, sheet = drawerSheet, onClose = closeDrawer) else Modifier)
                .then(if (drawer.isClosed) Modifier.clearAndSetSemantics {} else Modifier)) {
              Column(Modifier.verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(20.dp))
                DrawerLink(stringResource(R.string.nav_library), Icons.Outlined.GridView, plainLibrary && libraryShortcut == LibraryShortcut.ALL) { navigate(Destination.LIBRARY) }
                DrawerLink(stringResource(R.string.view_photos), Icons.Outlined.PhotoLibrary, plainLibrary && libraryShortcut == LibraryShortcut.PHOTOS) { navigate(Destination.LIBRARY, library = LibraryShortcut.PHOTOS) }
                DrawerLink(stringResource(R.string.view_videos), Icons.Outlined.PlayCircle, plainLibrary && libraryShortcut == LibraryShortcut.VIDEOS) { navigate(Destination.LIBRARY, library = LibraryShortcut.VIDEOS) }
                DrawerLink(stringResource(R.string.view_folders), Icons.Outlined.FolderOpen, plainLibrary && libraryShortcut == LibraryShortcut.FOLDERS) { navigate(Destination.LIBRARY, library = LibraryShortcut.FOLDERS) }
                // Library views above the line, collections and places below.
                HorizontalDivider(Modifier.padding(16.dp).testTag("drawer-divider-library"))
                DrawerLink(stringResource(R.string.nav_albums), Icons.Outlined.CollectionsBookmark, tab == Destination.ALBUMS) { navigate(Destination.ALBUMS) }
                DrawerLink(stringResource(R.string.nav_favorites), Icons.Outlined.FavoriteBorder, favoritesView) { navigate(Destination.LIBRARY, favorites = true) }
                DrawerLink(stringResource(R.string.nav_places), Icons.Outlined.Map, tab == Destination.PLACES) { navigate(Destination.PLACES) }
                DrawerLink(stringResource(R.string.nav_countries), Icons.Outlined.Public, countryView) { navigate(Destination.LIBRARY, countries = true) }
                DrawerLink(stringResource(R.string.nav_statistics), Icons.Outlined.BarChart, statsView) { navigate(Destination.LIBRARY, stats = true) }
                if (model.showHiddenMedia) DrawerLink(stringResource(R.string.hidden_title), Icons.Outlined.VisibilityOff, hiddenView) {
                    navigate(Destination.LIBRARY, hidden = true)
                }
                // Bin and Settings open with the tap and the drawer closes behind them, as for the pages above; waiting
                // for the drawer to close first kept them about a quarter of a second behind the tap.
                if (MediaBin.supported) DrawerLink(stringResource(R.string.bin_title), Icons.Outlined.DeleteOutline, false) {
                    libraryMenuOpen = false
                    binOpen = true
                    scope.launch { drawer.close() }
                }
                HorizontalDivider(Modifier.padding(16.dp))
                DrawerLink(stringResource(R.string.nav_settings), Icons.Outlined.Settings, false) {
                    libraryMenuOpen = false
                    settingsOpen = true
                    scope.launch { drawer.close() }
                }
              }
            }
        },
    ) {
      val appearanceState = stringResource(if (dark) R.string.appearance_dark_state else R.string.appearance_light_state)
      // While the drawer slides open, a tap beside it would reach the page underneath: the drawer's dimmed area only
      // takes taps once the drawer is open. Until then the page ignores touches, and a tap or a swipe toward closing on
      // it closes the drawer, as they do once the drawer is open.
      Box(Modifier.fillMaxSize().then(if (drawerOpening) Modifier.swipeClosedWhileOpening(closingSign, page = true, sheet = null, onClose = closeDrawer) else Modifier)) {
      Scaffold(
        modifier = Modifier.testTag("gallery-shell").semantics { stateDescription = appearanceState }
            .then(if (libraryMenuOpen) Modifier.clearAndSetSemantics {} else Modifier),
    ) { padding ->
        // Photos, folders and albums run to the bottom edge, under Android's navigation strip, instead of stopping
        // at an empty band above it. Each list adds the strip's height to its own bottom space, so its last row
        // still clears the floating navigation.
        val layoutDirection = LocalLayoutDirection.current
        val systemBottom = padding.calculateBottomPadding()
        Column(Modifier.fillMaxSize().padding(start = padding.calculateStartPadding(layoutDirection), top = padding.calculateTopPadding(),
            end = padding.calculateEndPadding(layoutDirection)).nestedScroll(bars.connection)) {
            if (model.readingDetails) {
                LinearProgressIndicator(
                    progress = { if (model.photos.isEmpty()) 0f else model.loaded.toFloat() / model.photos.size },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                )
            }

            AnimatedVisibility(barsShown) { Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 2.dp)) {
                if (selected.isEmpty()) CompactSearchAndFilter(query, onQuery = { query = it },
                    onFilter = { libraryMenuOpen = false; focus.clearFocus(); keyboard?.hide(); fullFiltersInitially = true; searchOpen = true },
                    onMenu = { libraryMenuOpen = false; focus.clearFocus(); keyboard?.hide(); scope.launch { drawer.open() } },
                    showFilter = tab != Destination.ALBUMS || album != null,
                    placeholder = stringResource(if (tab == Destination.ALBUMS && album == null) R.string.search_albums else R.string.search_placeholder),
                    onSearchOpen = if (tab == Destination.ALBUMS && album == null) null else ({
                        libraryMenuOpen = false; focus.clearFocus(); keyboard?.hide(); fullFiltersInitially = false; searchOpen = true
                    }),
                )
                // The 48 dp button centres a 24 dp icon whose cross starts 5 dp further in; shifting the row by both
                // lines the cross itself up with the text below it.
                else Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).offset(x = (-17).dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Outlined.Close, stringResource(R.string.selection_cancel)) }
                    // What to do with the selection sits in the bar at the bottom, in the navigation's place.
                    Text(pluralStringResource(R.plurals.selected_count, selected.size, selected.size), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                }
            } }

            var mapShown = false
            if (!hasPhotoAccess && !hiddenView && tab != Destination.ALBUMS) {
                WelcomeScreen(onRequestPhotos, Modifier.padding(bottom = systemBottom))
            } else if (tab == Destination.ALBUMS && album == null) {
                AlbumList(model.albums.filter { it.name.contains(query.search, ignoreCase = true) }, model.photos,
                    onOpen = { selectedAlbumId = it.id; query = PhotoQuery() },
                    onNew = { newAlbum = true }, arrangement = coverArrangement, onArrange = { folderLayoutOpen = true },
                    bottomContentPadding = barClearance + 18.dp + systemBottom, onColumnsChange = model::changeFolderColumns,
                )
            } else {
                AnimatedVisibility(barsShown) { Column(Modifier.padding(horizontal = 22.dp)) {
                    // Back, name and (for folders) an info button share one row, spaced away from the search field.
                    // The shift (12 dp of button, 4 dp inside the icon) starts the arrow itself on the text's line.
                    if (album != null || selectedFolderKey != null) Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp).offset(x = (-16).dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            when {
                                selected.isNotEmpty() -> selected = emptySet()
                                openAlbumFolder != null -> albumFolderKey = null
                                album != null -> { selectedAlbumId = null; query = PhotoQuery() }
                                else -> selectedFolderKey = null
                            }
                        }, modifier = Modifier.testTag("collection-back")) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(if (album != null && openAlbumFolder == null) R.string.back_to_albums else R.string.back_to_folders))
                        }
                        val folderKey = openAlbumFolder ?: selectedFolderKey
                        Text((if (openAlbumFolder == null) album?.name else null) ?: base.firstOrNull()?.folder
                            ?: folderKey!!.substringAfter(':').trimEnd('/').substringAfterLast('/'),
                            Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (album == null) IconButton(onClick = { folderInfoOpen = true }, modifier = Modifier.offset(x = 28.dp).testTag("folder-info")) {
                            Icon(Icons.Outlined.Info, stringResource(R.string.folder_info))
                        }
                        // An album's actions sit beside its name rather than in a row of their own: adding photos, and the
                        // options, which also link folders.
                        else if (openAlbumFolder == null) Row(Modifier.offset(x = 28.dp)) {
                            IconButton(onClick = { pickingForAlbum = album.id }, modifier = Modifier.testTag("album-add-photos")) {
                                Icon(Icons.Outlined.AddPhotoAlternate, stringResource(R.string.album_add_photos))
                            }
                            IconButton(onClick = { albumOptions = album }) { Icon(Icons.Outlined.MoreHoriz, stringResource(R.string.album_options)) }
                        }
                    }
                    if (!countryView && !statsView && tab != Destination.PLACES && !needsHiddenSetup) {
                        val folderCount = remember(showingFolders, filtered) { if (showingFolders) filtered.map { it.folderKey }.distinct().size else 0 }
                        CompactLibraryContext(
                            view = if (tab == Destination.LIBRARY && selectedFolderKey == null) stringResource(if (hiddenView) R.string.hidden_title
                                else if (favoritesView) R.string.nav_favorites else libraryShortcut.labelRes)
                                else if (album != null && openAlbumFolder == null) stringResource(albumView.labelRes) else null,
                            // The name opens the choice of view, in an album as in the library (there also in the bar and the side menu).
                            onViewSelect = if (album != null && openAlbumFolder == null) ({ chooseAlbumView(it); selected = emptySet() })
                                else if (plainLibrary && selectedFolderKey == null) chooseLibraryView else null,
                            currentView = if (album != null) albumView else libraryShortcut,
                            inAlbum = album != null,
                            count = (if (listingPending && filtered.isEmpty()) ""
                                else if (model.readingDetails) stringResource(R.string.reading_metadata, model.loaded, model.photos.size)
                                else if (showingFolders) pluralStringResource(R.plurals.folder_count, folderCount, folderCount)
                                else pluralStringResource(if (filtered.any { it.isVideo }) R.plurals.item_count else R.plurals.photo_count, filtered.size, filtered.size))
                                .uppercase(Locale.getDefault()),
                            order = order, onOrderChange = { order = it },
                            onLayout = { if (showingFolders) folderLayoutOpen = true else layoutOpen = true },
                            showSort = !showingFolders,
                            onManageHidden = if (hiddenView && selectedFolderKey == null) ({ hiddenAccessOpen = true }) else null,
                        )
                    }
                    ActiveFilterChips(query, onQuery = { query = it }, modifier = Modifier.testTag("active-filter-chips"))
                    if (!hasFullPhotoAccess && !hiddenView) {
                        TextButton(onClick = onRequestPhotos, contentPadding = PaddingValues(0.dp)) {
                            Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.manage_media_access), fontSize = 12.sp)
                        }
                    }
                } }
                // Until this page's own list is made, nothing is shown in its place: not another page's photos, and
                // not this page's "nothing here" either (Hidden, Countries and the map each have one for an empty list).
                if (listingStale) Unit
                else if (countryView) {
                    CountriesScreen(filtered, hasLocationAccess, onRequestLocation, ::showPhoto, Modifier.weight(1f),
                        onPhotoGroupClick = { photo, group -> if (selected.isNotEmpty()) selected = selected.toggle(photo.uri) else { showPhoto(photo); viewerUris = group.map { it.uri } } },
                        backHandlingEnabled = !drawer.isOpen && selected.isEmpty(), columns = model.photoColumns, layout = model.photoLayout,
                        selectedUris = selected, onSelectionChange = { selected = it },
                        onColumnsChange = model::changePhotoColumns, bottomContentPadding = barClearance + 18.dp + systemBottom, initialCountry = countryFocus,
                        arrangement = coverArrangement, onArrange = { folderLayoutOpen = true }, onCoverColumnsChange = model::changeFolderColumns)
                } else if (hiddenView && selectedFolderKey == null && (needsHiddenSetup || base.isEmpty())) {
                    if (needsHiddenSetup) HiddenSetup(hiddenActions, onStorageAccess = onRequestPhotos, modifier = Modifier.weight(1f), bottomContentPadding = barClearance + 24.dp + systemBottom)
                    else HiddenEmpty(model.scanningHidden, onManage = { hiddenAccessOpen = true })
                } else if (showingFolders && filtered.isNotEmpty()) {
                    FoldersScreen(filtered, onOpen = { if (showingAlbumFolders) albumFolderKey = it else selectedFolderKey = it; selected = emptySet() }, modifier = Modifier.weight(1f),
                        arrangement = coverArrangement, bottomContentPadding = barClearance + 18.dp + systemBottom, onColumnsChange = model::changeFolderColumns)
                } else if (tab == Destination.PLACES) {
                    mapShown = true
                } else {
                    if (filtered.isEmpty()) {
                        if (listingPending && base.isEmpty()) Unit
                        else if (favoritesView && base.isEmpty()) EmptyState(Icons.Outlined.FavoriteBorder,
                            stringResource(R.string.photo_favorites_empty_title), stringResource(R.string.photo_favorites_empty_message))
                        // An album that has photos, just none of this view's kind: back to all of them, not "add photos".
                        else if (album != null && base.isEmpty() && albumView != LibraryShortcut.ALL && album.photos(library).isNotEmpty()) EmptyState(
                            Icons.Outlined.FilterAltOff, stringResource(R.string.empty_filter_title), stringResource(R.string.album_view_empty_message),
                            action = stringResource(R.string.album_view_show_all), onAction = { chooseAlbumView(LibraryShortcut.ALL) })
                        else EmptyState(
                            icon = if (base.isEmpty()) Icons.Outlined.PhotoLibrary else Icons.Outlined.FilterAltOff,
                            title = stringResource(if (base.isEmpty()) if (album != null) R.string.empty_album_title else R.string.empty_library_title else R.string.empty_filter_title),
                            message = stringResource(if (album != null && base.isEmpty()) R.string.empty_album_message
                                else if (base.isEmpty()) R.string.empty_library_message
                                else R.string.empty_filter_message),
                            action = stringResource(if (base.isNotEmpty()) R.string.filters_clear else if (album != null) R.string.album_add_photos else R.string.library_refresh),
                            onAction = { if (base.isNotEmpty()) query = PhotoQuery() else if (album != null) pickingForAlbum = album.id else model.refresh() },
                        )
                    } else if (statsView) StatisticsScreen(filtered, hasLocationAccess, onRequestLocation,
                        onFilter = { openFromStatistics(criteria = it) }, onCountry = { openFromStatistics(country = it) },
                        modifier = Modifier.weight(1f), bottomContentPadding = barClearance + 18.dp + systemBottom, listState = statsListState, graph = statsGraph,
                        sections = model.statisticsSections, onSectionShown = model::showStatisticsSection)
                    else PhotoGrid(filtered, selected,
                        onClick = { photo -> if (selected.isNotEmpty()) selected = selected.toggle(photo.uri) else showPhoto(photo) },
                        onLongClick = { selected = selected.toggle(it.uri) },
                        modifier = Modifier.weight(1f), groupByMonth = order == PhotoOrder.NEWEST || order == PhotoOrder.OLDEST,
                        columns = model.photoColumns, layout = model.photoLayout, onSelectionChange = { selected = it },
                        onColumnsChange = model::changePhotoColumns, bottomContentPadding = barClearance + 18.dp + systemBottom,
                    )
                }
            }
            // Once opened, the map is kept while other pages are shown, put away (stopped and not placed), so going
            // back to it is at once and finds it where it was left. It is the page's last part, outside the choice
            // of page, so it keeps its place on every page and with it everything it loaded.
            mapOnScreen[0] = mapShown
            if (mapShown) SideEffect { mapKept = true }
            if (mapShown || mapKept) {
                if (mapShown) mapPhotos[0] = filtered
                PhotoMapScreen(mapPhotos[0] ?: filtered, hasLocationAccess, onRequestLocation, ::showPhoto, model.onlineMap, model::changeOnlineMap,
                    if (mapShown) Modifier.weight(1f).padding(start = 22.dp, top = 14.dp, end = 22.dp, bottom = barClearance + 6.dp + systemBottom)
                        else Modifier.height(0.dp),
                    onPhotoGroupClick = { photo, place -> showPhoto(photo); viewerUris = place.map { it.uri } },
                    viewerPhotoUri = if (mapShown) viewerUri?.let { viewerShownUri ?: it } else null,
                    onMaximizedChange = { mapMaximized = it }, shown = mapShown)
            }
        }
      }
      val closeLibraryMenu = stringResource(R.string.nav_close_library_menu)
      if (libraryMenuOpen) Box(Modifier.fillMaxSize().testTag("dismiss-library-shortcuts").semantics { contentDescription = closeLibraryMenu }
          .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
              onClickLabel = closeLibraryMenu, onClick = { libraryMenuOpen = false }))
      // The full-screen map widens over the page; the bar steps aside meanwhile, as it would sit on top of the map.
      AnimatedVisibility(barsShown && !mapMaximized, Modifier.align(Alignment.BottomCenter),
          enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
      if (selected.isNotEmpty()) SelectionActionBar(buildList {
          fun chosen() = model.photos.filter { it.uri in selected }
          add(SelectionAction(stringResource(R.string.selection_bar_share), stringResource(R.string.selection_share), Icons.Outlined.Share, "selection-share") {
              sharePhotos(context, chosen())
          })
          // A heart for the whole selection: filled when every selected item is a favorite, which a tap then removes.
          val allFavorite = selectionAllFavorite
          add(SelectionAction(stringResource(R.string.photo_favorite), stringResource(if (allFavorite) R.string.photo_favorite_remove else R.string.photo_favorite_add),
              if (allFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "selection-favorite") {
              markFavorite(chosen(), !allFavorite)
              selected = emptySet()
          })
          // One album action, by where you are: inside an album its photos can leave it, everywhere else they can
          // join one. (An opened photo keeps "add to album", also inside an album.)
          if (album != null) add(SelectionAction(stringResource(R.string.selection_bar_remove), stringResource(R.string.album_remove_links),
              Icons.Outlined.BookmarkRemove, "selection-remove") {
              val folderLinks = album.copy(photoUris = emptySet())
              val staying = model.photos.count { it.uri in selected && folderLinks.contains(it) }
              model.removePhotos(album.id, selected)
              selected = emptySet()
              // Photos that came in through a linked folder stay; the note says why and leads to the folder links.
              if (staying > 0) scope.launch {
                  val result = snackbar.showNote(resources.getQuantityString(R.plurals.album_linked_photos_stay, staying),
                      title = resources.getQuantityString(R.plurals.album_linked_photos_stay_title, staying, staying),
                      icon = Icons.Outlined.Link, action = resources.getString(R.string.album_linked_folders), millis = LONGER_NOTE_MILLIS)
                  if (result == SnackbarResult.ActionPerformed) folderAlbum = album
              }
          })
          else add(SelectionAction(stringResource(R.string.selection_bar_album), stringResource(R.string.selection_add_to_album),
              Icons.Outlined.BookmarkAdd, "selection-album") { addingUris = selected })
          // Hidden files have no MediaStore entry to move; the Hidden page offers the other actions only.
          if (!hiddenView) add(SelectionAction(stringResource(R.string.selection_bar_move), stringResource(R.string.selection_move),
              Icons.Outlined.DriveFileMove, "selection-move") { movingPhotos = chosen() })
          add(SelectionAction(stringResource(R.string.action_delete), stringResource(R.string.action_delete), Icons.Outlined.DeleteOutline, "selection-delete") {
              deletePhotos(chosen())
          })
      })
      else FloatingGalleryNavigation(barIndex, onSelect = { index ->
          focus.clearFocus(); keyboard?.hide()
          // Library and Albums start without the search; the map keeps it (unless coming from an album), and the
          // other pages behave like their links in the side menu.
          when (barItems[index]) {
              NavigationItem.LIBRARY -> if (plainLibrary) libraryMenuOpen = !libraryMenuOpen else navigate(Destination.LIBRARY)
              NavigationItem.ALBUMS -> navigate(Destination.ALBUMS)
              NavigationItem.MAP -> navigate(Destination.PLACES, clearQuery = tab == Destination.ALBUMS)
              NavigationItem.FAVORITES -> navigate(Destination.LIBRARY, favorites = true)
              NavigationItem.COUNTRIES -> navigate(Destination.LIBRARY, countries = true)
              NavigationItem.STATISTICS -> navigate(Destination.LIBRARY, stats = true)
          }
      }, items = barItems, showLabels = model.navigationLabels, size = model.navigationSize,
          libraryMenuExpanded = libraryMenuOpen, libraryMenuAvailable = plainLibrary,
          currentLibraryView = libraryShortcut, onLibraryMenuDismiss = { libraryMenuOpen = false },
          onLibraryViewSelect = chooseLibraryView)
      }
      // Keep ordinary map panning free; the left edge still opens the navigation drawer.
      if (tab == Destination.PLACES && viewerUri == null && !mapMaximized) Box(Modifier.width(18.dp).fillMaxHeight().pointerInput(drawer) {
          var dragged = 0f
          detectHorizontalDragGestures(onDragStart = { dragged = 0f }, onDragEnd = {
              if (dragged > 40.dp.toPx()) scope.launch { drawer.open() }
          }, onDragCancel = { dragged = 0f }) { change, amount -> change.consume(); dragged += amount }
      })
      }
    }

    if (searchOpen) GallerySearchWorkspace(query, base, onQuery = { query = it }, favorites = model.favoriteFilters,
        onSaveFavorite = model::saveFavoriteFilter, onRenameFavorite = model::renameFavoriteFilter,
        onRemoveFavorite = model::removeFavoriteFilter, onDismiss = { searchOpen = false }, initialAllFilters = fullFiltersInitially)
    if (binOpen) GalleryDialog(onDismissRequest = { binOpen = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        slideUp = true, returnsAfterRestart = { binOpen }) {
        PageBarsFollowTheme()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            BinScreen(model.photoColumns, model::changePhotoColumns, onChanged = model::refresh, onBack = { binOpen = false },
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing))
        }
    }
    if (settingsOpen) GallerySettingsPage(model, hasFullPhotoAccess, hasPhotoAccess, hasLocationAccess, hasAllFilesAccess,
        onScan = model::rescan,
        onPhotos = onRequestPhotos, onLocation = onRequestLocation, isOpen = { settingsOpen }, onDismiss = { settingsOpen = false })
    FolderLayoutDialog(folderLayoutOpen, coverArrangement, model::changeFolderColumns, model::changeFolderLayout,
        model::changeRoundedFolderCorners, model::changeShowCoverCounts) { folderLayoutOpen = false }
    HiddenAccessSheet(hiddenAccessOpen, model, hasAllFilesAccess) { hiddenAccessOpen = false }
    if (folderInfoOpen) selectedFolderKey?.let { key -> FolderInfoDialog(key, base) { folderInfoOpen = false } }
    PhotoLayoutDialog(layoutOpen, model.photoColumns, model.photoLayout, model.roundedPhotoCorners, model::changePhotoColumns,
        model::changePhotoLayout, model::changeRoundedPhotoCorners) { layoutOpen = false }
    AlbumOptionsSheet(albumOptions, onDismiss = { albumOptions = null },
        onRename = { albumOptions = null; renameAlbum = it }, onCover = { albumOptions = null; coverAlbum = it },
        onFolders = { albumOptions = null; folderAlbum = it }, onWidget = { albumOptions = null; widgetAlbum = it },
        onDelete = { albumOptions = null; deleteAlbum = it })
    widgetAlbum?.let { target -> WidgetSizeDialog(onDismiss = { widgetAlbum = null }, onChoose = { size ->
        widgetAlbum = null
        if (!AlbumWidgetProvider.pinAlbum(context, target.id, size)) scope.launch { snackbar.showNote(resources.getString(R.string.widget_pin_manually, size.label), icon = Icons.Outlined.Widgets) }
    }) }
    if (newAlbum) AlbumNameDialog(stringResource(R.string.album_new_title), stringResource(R.string.album_create), onDismiss = { newAlbum = false }, onSave = { name ->
        model.createAlbum(name, onCreated = { newAlbum = false; tab = Destination.ALBUMS; selectedAlbumId = it; query = PhotoQuery() })
    })
    renameAlbum?.let { changing -> AlbumNameDialog(stringResource(R.string.album_rename_title), stringResource(R.string.action_save), changing.name, onDismiss = { renameAlbum = null }, onSave = { name ->
        model.renameAlbum(changing.id, name); renameAlbum = null
    }) }
    deleteAlbum?.let { deleting ->
        GalleryAlertDialog(onDismissRequest = { deleteAlbum = null }, title = { Text(stringResource(R.string.album_delete_title, deleting.name)) },
            text = { Text(stringResource(R.string.album_delete_message)) },
            confirmButton = { TextButton(onClick = { model.deleteAlbum(deleting.id); selectedAlbumId = null; deleteAlbum = null }) { Text(stringResource(R.string.album_delete)) } },
            dismissButton = { TextButton(onClick = { deleteAlbum = null }) { Text(stringResource(R.string.album_keep)) } },
        )
    }
    folderAlbum?.let { linking -> LinkedFoldersPage(model.albums.firstOrNull { it.id == linking.id } ?: linking, remember(model.photos) { model.photos.filterNot(Photo::hidden) },
        onLinksChange = { keys -> model.updateFolders(linking.id, keys) },
        onClose = { folderAlbum = null },
    ) }
    pickingForAlbum?.let { id -> PhotoPickerDialog(remember(model.photos) { model.photos.filterNot(Photo::hidden) }, model.photoColumns, model.photoLayout, model::changePhotoColumns, onDismiss = { pickingForAlbum = null }, onAdd = { uris -> model.addPhotos(id, uris); pickingForAlbum = null }) }
    coverAlbum?.let { choosing -> AlbumCoverDialog(model.albums.firstOrNull { it.id == choosing.id } ?: choosing, model.photos,
        columns = model.photoColumns, layout = model.photoLayout, onColumnsChange = model::changePhotoColumns,
        onDismiss = { coverAlbum = null }, onChoose = { uri -> model.setAlbumCover(choosing.id, uri) }) }
    LaunchedEffect(viewerUri, filtered, model.indexing, model.libraryReady) {
        val open = viewerUri ?: return@LaunchedEffect
        if (viewerUris.isNotEmpty()) return@LaunchedEffect
        when {
            filtered.any { it.uri == open } -> viewerUris = filtered.map { it.uri }
            model.indexing -> Unit // The library is still loading after the rebuild.
            model.photos.isNotEmpty() -> viewerUris = listOf(open)
            model.libraryReady -> viewerUri = null
        }
    }
    viewerUri?.takeIf { viewerUris.isNotEmpty() }?.let { uri ->
        val lookup = model.photos.associateBy { it.uri }.toMutableMap()
        editedPhoto?.let { copy -> if (copy.uri !in lookup) lookup[copy.uri] = copy }
        requestedPhoto?.let { external ->
            val member = external.libraryUri?.let { lookup[it] } ?: lookup[external.uri]
            lookup[external.uri] = member ?: external
        }
        val libraryUris = remember(model.photos) { model.photos.mapTo(HashSet(model.photos.size)) { it.uri } }
        // A moved item that got a new URI takes the old one's place as soon as the library has it.
        fun current(shown: String) = replacedUris[shown]?.takeIf { it in lookup } ?: shown
        val viewing = viewerUris.mapNotNull { lookup[current(it)] }.distinctBy { it.uri }
        LaunchedEffect(model.photos, replacedUris) {
            if (viewerUris.any { current(it) != it }) { viewerUris = viewerUris.map(::current); viewerUri = viewerUri?.let(::current) }
        }
        // The shown items can disappear (deleted elsewhere, access revoked); never keep an invisible viewer open.
        if (viewing.isEmpty()) LaunchedEffect(Unit) { viewerUri = null; if (requestedPhoto != null) onPhotoRequestHandled() }
        else key(viewerOpenings) { PhotoViewer(viewing, current(uri), { photo ->
            if (model.photos.any { it.uri == photo.uri }) addingUris = setOf(photo.uri)
            else externalAlbumNotice = true
        }, { viewerUri = null; if (requestedPhoto != null) onPhotoRequestHandled() },
            onEdit = { editingPhoto = it }, onMove = { movingPhotos = listOf(it) }, onDelete = { deletePhotos(listOf(it)) },
            onFavorite = { markFavorite(listOf(it), !it.favorite) },
            // A photo opened from another app that is not in the library has no place for a heart.
            canFavorite = { it.uri in libraryUris },
            onPhotoShown = { viewerShownUri = it.uri },
            sharpZoom = model.sharpZoom,
            // Turned on its side, a phone's page turns back upright as the viewer closes: its small pictures move.
            landInPlace = !(phone && model.rotateOnlyInViewer &&
                LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)) }
    }
    editingPhoto?.let { original ->
        val onSaved = { savedUri: Uri, result: PhotoSaved ->
            val replaced = result == PhotoSaved.REPLACED
            editingPhoto = null
            model.refresh()
            scope.launch(Dispatchers.Main.immediate) {
                // A replaced photo keeps its place among the others in the viewer; the library brings its new picture.
                var elsewhere: String? = null
                if (!replaced || editedPhoto?.uri == savedUri.toString()) {
                    val saved = ExternalPhotoReader(context).read(ExternalPhotoRequest(savedUri, if (original.isVideo) "video/mp4" else "image/jpeg"))
                    if (saved != null) editedPhoto = saved
                    if (saved != null && !replaced) elsewhere = folderElsewhere(context, original, saved)
                    if (saved != null && !replaced) {
                        // Next to its original, where the library has it too: the others stay a swipe away.
                        viewerUris = viewerUris.withCopy(original.uri, saved.uri)
                        viewerUri = saved.uri
                    }
                }
                snackbar.showNote(resources.getString(when (result) {
                    PhotoSaved.REPLACED -> if (original.isVideo) R.string.cut_replaced else R.string.editor_replaced
                    PhotoSaved.SMALLER_COPY -> if (original.isVideo) R.string.cut_copy_saved_lower else R.string.editor_copy_saved_smaller
                    PhotoSaved.COPY -> if (original.isVideo) R.string.cut_copy_saved else R.string.editor_copy_saved
                }) + elsewhere?.let { "\n" + resources.getString(R.string.copy_saved_elsewhere, it) }.orEmpty(), icon = NoteIcons.Done)
            }
            Unit
        }
        if (original.isVideo) VideoCutter(original, onDismiss = { editingPhoto = null }, onSaved)
        else PhotoEditor(original, onDismiss = { editingPhoto = null }, onSaved)
    }
    // One tap on a folder moves the files, so the note that follows offers to put them back.
    val undoMove = rememberMoveUndo { _, failed, putBack ->
        replacedUris = putBack
        model.photosReplaced(putBack)
        model.refresh()
        scope.launch {
            if (failed == 0) snackbar.showNote(resources.getString(R.string.move_undone), icon = NoteIcons.Done, millis = QUICK_NOTE_MILLIS)
            else snackbar.showNote(resources.getQuantityString(R.plurals.move_undo_failed, failed, failed), icon = NoteIcons.Problem)
        }
    }
    if (movingPhotos.isNotEmpty()) MoveDestinationPage(movingPhotos, model.photos, coverArrangement, model::changeFolderColumns, onDismiss = { movingPhotos = emptyList() }, onMoved = { result, asked ->
        if (asked) androidAsked()
        val one = movingPhotos.size == 1
        val origins = moveOrigins(movingPhotos)
        val copied = movingPhotos.mapNotNull { photo -> result.replaced[photo.uri]?.let { photo to it } }.toMap()
        replacedUris = result.replaced
        model.photosReplaced(result.replaced)
        movingPhotos = emptyList()
        selected = emptySet()
        model.refresh()
        copyNote = null
        moveNote = MoveNote(when {
            result.failed > 0 -> resources.getString(R.string.move_partial, result.moved, result.failed)
            one -> resources.getString(R.string.move_done)
            else -> resources.getQuantityString(R.plurals.move_done_count, result.moved, result.moved)
        }, origins, copied)
    }, onCopied = { result ->
        movingPhotos = emptyList()
        selected = emptySet()
        model.refresh()
        moveNote = null
        copyNote = CopyNote(when {
            result.failed > 0 -> resources.getString(R.string.copy_partial, result.copies.size, result.failed)
            result.folders == 1 -> resources.getString(R.string.copy_done)
            else -> resources.getQuantityString(R.plurals.copy_done_folders, result.folders, result.folders)
        }, result.copies)
    })
    // Notes sit in a small window of their own, above the floating navigation or, over an open photo, above its bar.
    GallerySnackbarHost(snackbar, window = true, bottom = if (viewerUri == null) barClearance + 6.dp else 100.dp)
    moveNote?.let { note ->
        // Keyed, so that a second move with the same message gets its full time.
        key(note) {
            ActionNote(note.message, stringResource(R.string.action_undo), onAction = { note.undone = true; moveNote = null; undoMove(note) }, onDismiss = { moveNote = null },
                millis = if (note.copied.isEmpty()) QUICK_NOTE_MILLIS else LONGER_NOTE_MILLIS,
                bottom = if (viewerUri == null) barClearance + 6.dp else 100.dp)
            DisposableEffect(Unit) { onDispose { if (!note.undone) model.deleteMovedOriginals(note.copied) } }
        }
    }
    val copyService = remember(context) { PhotoMoveService(context) }
    copyNote?.let { note ->
        key(note) {
            ActionNote(note.message, stringResource(R.string.action_undo), onAction = {
                copyNote = null
                scope.launch {
                    val failed = copyService.removeCopies(note.copies)
                    model.refresh()
                    if (failed == 0) snackbar.showNote(resources.getQuantityString(R.plurals.copy_undone, note.copies.size), icon = NoteIcons.Done, millis = QUICK_NOTE_MILLIS)
                    else snackbar.showNote(resources.getQuantityString(R.plurals.copy_undo_failed, failed, failed), icon = NoteIcons.Problem)
                }
            }, onDismiss = { copyNote = null }, bottom = if (viewerUri == null) barClearance + 6.dp else 100.dp, icon = Icons.Outlined.ContentCopy)
        }
    }
    // After the Undo note, so the two do not compete.
    if (offerMediaManagement && moveNote == null) {
        val close = { preferences.setMediaManagementOffered(true); offerMediaManagement = false }
        GalleryAlertDialog(onDismissRequest = close,
            title = { Text(stringResource(R.string.media_management_offer_title)) },
            text = { Text(stringResource(R.string.media_management_offer_message)) },
            confirmButton = { TextButton(onClick = {
                close()
                MediaManagement.settingsIntents(context).firstOrNull { intent -> runCatching { context.startActivity(intent) }.isSuccess }
            }, modifier = Modifier.testTag("media-management-offer-open")) { Text(stringResource(R.string.media_management_offer_open)) } },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.media_management_offer_later)) } },
            modifier = Modifier.testTag("media-management-offer"))
    }
    if (externalAlbumNotice) GalleryAlertDialog(onDismissRequest = { externalAlbumNotice = false },
        title = { Text(stringResource(R.string.external_album_title)) },
        text = { Text(stringResource(R.string.external_album_message)) },
        confirmButton = { TextButton(onClick = { externalAlbumNotice = false }) { Text(stringResource(R.string.action_done)) } })
    if (addingUris.isNotEmpty()) {
        // The page closes on the tap that chooses an album, so a short note says where the photos went.
        fun added(album: String) {
            addingUris = emptySet(); selected = emptySet()
            scope.launch { snackbar.showNote(resources.getString(R.string.album_added, album), icon = Icons.Outlined.BookmarkAdded) }
        }
        AlbumDestinationPage(model.albums, model.photos, addingUris.size, coverArrangement, model::changeFolderColumns,
            onChoose = { model.addPhotos(it.id, addingUris); added(it.name) },
            onCreate = { name -> model.createAlbum(name, addingUris, onCreated = { added(name) }) },
            onDismiss = { addingUris = emptySet() })
    }
}

private fun Set<String>.toggle(uri: String) = if (uri in this) this - uri else this + uri

/** Where a folder lives and what it holds; kept out of the header so the name stays clear. */
@Composable
private fun FolderInfoDialog(key: String, photos: List<Photo>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val volume = key.substringBefore(':')
    val path = key.substringAfter(':').trimEnd('/')
    val location = if (volume == "external_primary") stringResource(R.string.storage_internal_path, path) else "$volume · $path"
    val videos = photos.count { it.isVideo }
    val totalSize = remember(photos) { photos.sumOf { it.size } }
    GalleryAlertDialog(onDismissRequest = onDismiss, icon = { Icon(Icons.Outlined.FolderOpen, null) },
        title = { Text(photos.firstOrNull()?.folder ?: path.substringAfterLast('/'), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FolderInfoLine(stringResource(R.string.folder_info_location), location) {
                    IconButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(path)) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.ContentCopy, stringResource(R.string.details_copy, stringResource(R.string.folder_info_location)), Modifier.size(16.dp))
                    }
                }
                val photoText = pluralStringResource(R.plurals.photo_count, photos.size - videos, photos.size - videos)
                val videoText = pluralStringResource(R.plurals.video_count, videos, videos)
                FolderInfoLine(stringResource(R.string.folder_info_contents), when {
                    videos == 0 -> photoText
                    videos == photos.size -> videoText
                    else -> stringResource(R.string.album_summary, photoText, videoText)
                })
                if (totalSize > 0) FolderInfoLine(stringResource(R.string.meta_size), android.text.format.Formatter.formatShortFileSize(context, totalSize))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } },
        modifier = Modifier.testTag("folder-info-dialog"),
    )
}

@Composable
private fun FolderInfoLine(label: String, value: String, action: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
        action?.invoke()
    }
}

/**
 * For the drawer while it slides open, when Material's drag is off: a swipe toward closing ([closingSign] is the sign of
 * that direction along x) calls [onClose] as soon as it passes the touch slop, and the rest of it goes nowhere. On the
 * drawer ([page] false) a tap still reaches its items and an upright swipe still scrolls them. On the [page] beside it,
 * which must not be touched until the drawer is open, every touch stops here and a tap closes the drawer too.
 *
 * The drawer moves under the finger, so on it the finger's way is measured on the screen ([sheet] holds where the
 * drawer is): a finger held still would otherwise seem to move against the drawer's way in, and a tap read as a swipe.
 */
private fun Modifier.swipeClosedWhileOpening(closingSign: Float, page: Boolean, sheet: DrawerSheetPlace?, onClose: () -> Unit) =
    (if (sheet != null) onGloballyPositioned { sheet.coordinates = it } else this).pointerInput(closingSign, page, sheet) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (page) down.consume()
        val startX = sheet?.x() ?: 0f
        val slop = viewConfiguration.touchSlop
        var moved = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            val travel = change.position - down.position + Offset((sheet?.x() ?: 0f) - startX, 0f)
            // A quick flick can arrive whole with the lift of the finger.
            if (travel.x * closingSign > slop && abs(travel.x) >= abs(travel.y)) {
                // Taken before the item below sees the move, so it does not count the swipe as a tap.
                event.changes.forEach { it.consume() }
                onClose()
                if (!change.pressed) return@awaitEachGesture
                break
            }
            if (page) event.changes.forEach { it.consume() }
            if (travel.getDistance() > slop) {
                moved = true
                if (!page) return@awaitEachGesture
            }
            if (!change.pressed) {
                if (page && !moved) onClose()
                return@awaitEachGesture
            }
        }
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
            if (event.changes.none { it.pressed }) break
        }
    }
}

/** Where the drawer is on the screen, for [swipeClosedWhileOpening]. */
private class DrawerSheetPlace {
    var coordinates: LayoutCoordinates? = null
    fun x(): Float = coordinates?.takeIf { it.isAttached }?.positionInRoot()?.x ?: 0f
}

@Composable
private fun DrawerLink(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(label = { Text(label) }, selected = selected, onClick = onClick,
        icon = { Icon(icon, null) }, modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp))
}

@Composable
private fun WelcomeScreen(onRequest: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(horizontal = 30.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(156.dp).clip(RoundedCornerShape(48.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.FilterHdr, null, modifier = Modifier.size(86.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Box(Modifier.size(17.dp).offset(x = 31.dp, y = (-34).dp).clip(CircleShape).background(MaterialTheme.colorScheme.onPrimaryContainer))
        }
        Spacer(Modifier.height(34.dp))
        Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.welcome_message), style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(30.dp))
        Button(onClick = onRequest, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 15.dp), shape = RoundedCornerShape(18.dp)) {
            Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(19.dp)); Spacer(Modifier.width(10.dp)); Text(stringResource(R.string.welcome_action))
        }
        Spacer(Modifier.height(15.dp))
        Text(stringResource(R.string.welcome_footer), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun EmptyState(icon: ImageVector, title: String, message: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(12.dp)); TextButton(onClick = onAction) { Text(action) } }
    }
}

@Composable
private fun AlbumList(albums: List<Album>, photos: List<Photo>, onOpen: (Album) -> Unit, onNew: () -> Unit, arrangement: CoverArrangement,
    onArrange: () -> Unit, onColumnsChange: (Int) -> Unit, bottomContentPadding: Dp = 114.dp) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, top = 24.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(pluralStringResource(R.plurals.album_count, albums.size, albums.size), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = onArrange, modifier = Modifier.testTag("album-arrangement-button")) {
                Icon(Icons.Outlined.DashboardCustomize, stringResource(R.string.folder_arrangement_title), Modifier.size(19.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalIconButton(onClick = onNew) { Icon(Icons.Outlined.Add, stringResource(R.string.album_create)) }
        }
        if (albums.isEmpty()) {
            EmptyState(Icons.Outlined.CollectionsBookmark, stringResource(R.string.albums_empty_title), stringResource(R.string.albums_empty_message), stringResource(R.string.albums_empty_action), onNew)
        } else CoverCollection(albums, key = { it.id }, arrangement, stringResource(R.string.nav_albums),
            entry = { album -> albumEntry(album, photos) }, onOpen = onOpen, testTag = "album-grid", top = 12.dp,
            bottomContentPadding = bottomContentPadding, onColumnsChange = onColumnsChange)
    }
}

/** An album as a cover entry: its cover, name, the number of its items and, in words, its photos and linked folders. */
@Composable
internal fun albumEntry(album: Album, photos: List<Photo>, tag: String = "album-${album.id}"): CoverEntry {
    val contents = remember(album, photos) { album.photos(photos) }
    val cover = remember(album, photos) { album.coverPhoto(photos) }
    val photoCount = pluralStringResource(R.plurals.photo_count, contents.size, contents.size)
    val words = if (album.folderKeys.isEmpty()) photoCount else stringResource(R.string.album_summary, photoCount,
        pluralStringResource(R.plurals.folder_count, album.folderKeys.size, album.folderKeys.size))
    return CoverEntry(tag, album.name, cover, contents.size, words)
}

/** Naming a new album, which also says what an album is, or renaming one ([initial] its name), which needs no saying. */
@Composable
internal fun AlbumNameDialog(title: String, action: String, initial: String = "", onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember(initial) { mutableStateOf(initial) }
    GalleryAlertDialog(onDismissRequest = onDismiss, icon = { Icon(Icons.Outlined.CollectionsBookmark, null) }, title = { Text(title, fontFamily = FontFamily.Serif) },
        text = { Column {
            if (initial.isEmpty()) {
                Text(stringResource(R.string.album_name_explanation), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(18.dp))
            }
            OutlinedTextField(name, { if (it.length <= 120) name = it }, label = { Text(stringResource(R.string.album_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        } },
        confirmButton = { TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun PhotoPickerDialog(photos: List<Photo>, columns: Int, layout: PhotoLayout, onColumnsChange: (Int) -> Unit, onDismiss: () -> Unit, onAdd: (Set<String>) -> Unit) {
    var picked by remember { mutableStateOf(setOf<String>()) }
    // A page of its own, so it slides up and down like the bin and Settings.
    GalleryDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false), slideUp = true) {
        PageBarsFollowTheme()
        Surface(Modifier.fillMaxSize().testTag("photo-picker")) {
            // Edge to edge, as the page behind: the photos scroll on under the navigation bar.
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, stringResource(R.string.action_cancel)) }
                    Text(stringResource(R.string.picker_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { onAdd(picked) }, enabled = picked.isNotEmpty()) { Text(stringResource(R.string.picker_add, picked.size)) }
                }
                if (photos.isEmpty()) EmptyState(Icons.Outlined.PhotoLibrary, stringResource(R.string.picker_empty_title), stringResource(R.string.picker_empty_message))
                else PhotoGrid(photos, picked, { picked = picked.toggle(it.uri) }, { picked = picked.toggle(it.uri) }, Modifier.weight(1f),
                    columns = columns, layout = layout, onSelectionChange = { picked = it }, onColumnsChange = onColumnsChange,
                    bottomContentPadding = 18.dp + navigationBarBottom())
            }
        }
    }
}

/**
 * Inside a full-screen page's window that reaches the screen's edges: the status and navigation bar icons are dark on
 * the light theme and light on the dark one, as on the page behind.
 */
@Composable
private fun PageBarsFollowTheme() {
    val dark = LocalGalleryDarkTheme.current
    val view = LocalView.current
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
}

/** The height of the navigation bar at the bottom of the screen, which a list scrolls on under. */
@Composable
private fun navigationBarBottom(): Dp = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }

/**
 * Choosing an album's cover: the album's photos, the cover ringed and labelled where it is, and the page opens at it.
 * A tap makes a photo the cover at once and the page stays, so another tap changes it again; Back leaves. Until a
 * photo is chosen, and again when the chosen one leaves the album, the cover is the album's newest photo.
 */
@Composable
private fun AlbumCoverDialog(album: Album, photos: List<Photo>, columns: Int, layout: PhotoLayout, onColumnsChange: (Int) -> Unit, onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    val contents = remember(album, photos) { album.photos(photos) }
    val coverUri = remember(album, photos) { album.coverPhoto(photos)?.uri }
    val coverLabel = stringResource(R.string.cover_title)
    // Slides up like adding photos, the bin and Settings.
    GalleryDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false), slideUp = true) {
        PageBarsFollowTheme()
        Surface(Modifier.fillMaxSize().testTag("album-cover-picker")) {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                // The same header as the bin's and Settings'.
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 6.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back)) }
                    Text(stringResource(R.string.cover_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                }
                if (contents.isEmpty()) EmptyState(Icons.Outlined.PhotoLibrary, stringResource(R.string.cover_empty_title), stringResource(R.string.cover_empty_message))
                else PhotoGrid(contents, emptySet(), { onChoose(it.uri) }, { onChoose(it.uri) }, Modifier.weight(1f),
                    columns = columns, layout = layout, onColumnsChange = onColumnsChange, bottomContentPadding = 18.dp + navigationBarBottom(),
                    badge = { if (it.uri == coverUri) coverLabel else null }, markedUri = coverUri, showMarks = false)
            }
        }
    }
}

/** The viewer's photos with [copy] right after its [original]; at the end if that one is listed under another address. */
internal fun List<String>.withCopy(original: String, copy: String): List<String> =
    toMutableList().apply { remove(copy); add(indexOf(original).let { if (it < 0) size else it + 1 }, copy) }
