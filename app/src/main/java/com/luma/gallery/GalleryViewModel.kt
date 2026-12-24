package com.luma.gallery

import android.app.Application
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.luma.gallery.data.AndroidFavoriteSync
import com.luma.gallery.data.Album
import com.luma.gallery.data.CountryResolver
import com.luma.gallery.data.LibraryStamp
import com.luma.gallery.data.LibraryStore
import com.luma.gallery.data.MediaRepository
import com.luma.gallery.data.Photo
import com.luma.gallery.data.AppPreferences
import com.luma.gallery.data.ColorPalette
import com.luma.gallery.data.ThemeMode
import com.luma.gallery.data.StartPage
import com.luma.gallery.data.NavigationItem
import com.luma.gallery.data.NavigationSize
import com.luma.gallery.data.StatisticsSection
import com.luma.gallery.data.PhotoLayout
import com.luma.gallery.data.PhotoQuery
import com.luma.gallery.data.FavoriteFilter
import com.luma.gallery.data.filterKey
import com.luma.gallery.data.HiddenFileScanner
import com.luma.gallery.data.PhotoFavorites
import com.luma.gallery.data.PhotoMoveService
import com.luma.gallery.data.mediaStoreUri
import com.luma.gallery.data.userMessage
import com.luma.gallery.R
import com.luma.gallery.ui.clearMapTileCache
import com.luma.gallery.widget.AlbumWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val media = MediaRepository(application)
    private val store = LibraryStore(application)
    private val libraryMutex = Mutex()
    private val preferences = AppPreferences(application)
    var themeMode by mutableStateOf(preferences.themeMode())
        private set
    var colorPalette by mutableStateOf(preferences.colorPalette())
        private set
    var pureBlack by mutableStateOf(preferences.pureBlack())
        private set
    var startPage by mutableStateOf(preferences.startPage())
        private set
    var photoColumns by mutableStateOf(preferences.photoColumns())
        private set
    var roundedPhotoCorners by mutableStateOf(preferences.roundedPhotoCorners())
        private set
    var rotateOnlyInViewer by mutableStateOf(preferences.rotateOnlyInViewer())
        private set
    var folderColumns by mutableStateOf(preferences.folderColumns())
        private set
    var folderLayout by mutableStateOf(preferences.folderLayout())
        private set
    var roundedFolderCorners by mutableStateOf(preferences.roundedFolderCorners())
        private set
    /** Whether folders, albums and countries show how many items each holds. */
    var showCoverCounts by mutableStateOf(preferences.showCoverCounts())
        private set
    var photoLayout by mutableStateOf(preferences.photoLayout())
        private set
    var favoriteFilters by mutableStateOf(preferences.favoriteFilters())
        private set
    var showHiddenMedia by mutableStateOf(preferences.showHiddenMedia())
        private set
    var hiddenMediaFolders by mutableStateOf(preferences.hiddenMediaFolders())
        private set
    var includeThumbnailCaches by mutableStateOf(preferences.includeThumbnailCaches())
        private set
    /** True while storage is searched for hidden media, so the Hidden page can say so instead of "none found". */
    var scanningHidden by mutableStateOf(false)
        private set
    var libraryReady by mutableStateOf(false)
        private set
    /**
     * False until the first look at storage has shown its list (or failed). Until then an empty library only means
     * "not read yet", so the pages show nothing rather than "no photos" for a moment after a start.
     */
    var libraryListed by mutableStateOf(false)
        private set
    var photos by mutableStateOf<List<Photo>>(emptyList())
        private set
    var albums by mutableStateOf<List<Album>>(emptyList())
        private set
    var indexing by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(0)
        private set
    /**
     * True while details of shown items are still being read. A refresh that already knows every item's details
     * (after a heart, a move, coming back to the app) runs without it, so the library does not flash a progress note.
     */
    var readingDetails by mutableStateOf(false)
        private set
    /** Until this time, coming back to the app does not reload the library (see [returningFromSystemScreen]). */
    private var skipResumeRefreshUntil = 0L
    var error by mutableStateOf<String?>(null)
        private set
    private var scan: Job? = null
    /**
     * Items just deleted, each with the number of the latest scan at that moment. A scan that read the library before
     * the delete could still show them; they stay out of every list until a scan started after the delete has read it.
     */
    private val removedUris = HashMap<String, Long>()
    /** What Android reported when the latest scan started (see [LibraryStamp]); null makes the next return scan again. */
    private var scanStamp: LibraryStamp? = null
    private var resumeCheck: Job? = null
    private var scanGeneration = 0L
    /** Gallery's favorites (see PhotoFavorites); applied to every published library. */
    private var localFavorites: Set<String> = emptySet()
    /** Photos Gallery itself gave Android's favorite mark (Settings sync), by media URI; see PhotoFavorites. */
    var markedInAndroid by mutableStateOf<Set<String>>(emptySet())
        private set
    private var observerJob: Job? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            observerJob?.cancel()
            observerJob = viewModelScope.launch { delay(700); refresh() }
        }
    }

    init {
        viewModelScope.launch {
            try {
                // App ratings stay in the database for now but are not applied: only ratings stored in the files count.
                libraryMutex.withLock {
                    albums = withContext(Dispatchers.IO) { store.albums() }
                    localFavorites = withContext(Dispatchers.IO) { store.favorites() }
                    markedInAndroid = withContext(Dispatchers.IO) { store.markedInAndroid() }
                }
                // A scan may have published before the app's own favorites were read.
                publishPhotos(photos)
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (failure: Exception) {
                error = application.getString(R.string.error_saved_data)
            } finally { libraryReady = true }
        }
        application.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        application.contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
    }

    fun refresh() = refreshLibrary(forceMetadata = false)

    /**
     * Gallery is about to open one of Android's own screens (syncing favorites with Android). Coming back from it would
     * otherwise reload the whole library; Android's change notice already refreshes what changed.
     */
    fun returningFromSystemScreen() { skipResumeRefreshUntil = SystemClock.uptimeMillis() + 10_000 }

    /** What syncing the hearts with Android's own favorite mark has to do now (Settings, see PhotoFavorites). */
    fun androidFavoriteSync(): AndroidFavoriteSync = PhotoFavorites.androidSync(photos, markedInAndroid)

    /**
     * Android added ([marked]) or removed its favorite mark for [uris] on Gallery's request; null [marked] drops
     * marks from Gallery's record that are already gone. The library shows the new marks at once; Android's change
     * notice then reads them back.
     */
    fun recordAndroidMarks(uris: Collection<String>, marked: Boolean?) {
        if (uris.isEmpty()) return
        val changed = uris.toSet()
        markedInAndroid = if (marked == true) markedInAndroid + changed else markedInAndroid - changed
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { store.setMarkedInAndroid(changed, marked == true) }
                if (marked != null) publishPhotos(photos.map { photo ->
                    if (photo.androidFavorite != marked && mediaStoreUri(photo)?.toString() in changed) photo.copy(androidFavorite = marked) else photo
                })
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (failure: Exception) { error = failure.userMessage(getApplication(), R.string.photo_favorite_failed) }
        }
    }

    /**
     * Coming back to the app: the library may have changed, or access to it, while Gallery was away. When Android
     * reports the same library and access as when the latest scan started, the scan is not repeated: in a large
     * library it is a few hundred milliseconds of work for nothing. Hidden items are always scanned again, because
     * their folders are read from storage, which Android's change counter doesn't cover.
     */
    fun onAppResumed() {
        if (SystemClock.uptimeMillis() < skipResumeRefreshUntil) { skipResumeRefreshUntil = 0L; return }
        if (scanStamp == null || showHiddenMedia) { refresh(); return }
        resumeCheck?.cancel()
        resumeCheck = viewModelScope.launch {
            val now = withContext(Dispatchers.IO) { LibraryStamp.read(getApplication()) }
            // Compared with the latest scan's stamp, which may be newer than when this check began.
            if (now == null || now != scanStamp) refresh()
        }
    }

    fun rescan() = refreshLibrary(forceMetadata = true, forceHiddenScan = true)

    /** Hide deleted items at once; the following refresh confirms the change from storage. */
    fun removeFromLibrary(uris: Set<String>) {
        uris.forEach { removedUris[it] = scanGeneration }
        // The hidden files found earlier may include deleted ones; every later scan looks again.
        HiddenFileScanner.invalidate()
        viewModelScope.launch {
            libraryMutex.withLock {
                val source = photos
                photos = withContext(Dispatchers.Default) { source.filterNot { it.uri in uris || it.libraryUri in uris } }
            }
            refreshLibrary(forceMetadata = false, forceHiddenScan = true)
        }
    }

    /** Items put back from Android's bin (Undo): they may show again at once, and the next scan lists them. */
    fun restoreToLibrary(uris: Set<String>) {
        removedUris.keys.removeAll(uris)
        refresh()
    }

    private var countriesPrepared = false

    /**
     * Once per app start, a moment after the library is in: reads the country borders and looks up the photos'
     * places in the background, so Statistics and Countries do not wait for that when they open. Places looked up
     * before come from the phone's store, so only new ones need the borders.
     */
    private fun prepareCountries() {
        if (countriesPrepared) return
        val located = photos.filter { it.hasLocation }
        if (located.isEmpty()) return
        countriesPrepared = true
        viewModelScope.launch(Dispatchers.Default) {
            delay(COUNTRIES_PREPARE_DELAY_MILLIS)
            val resolver = CountryResolver(getApplication())
            try { located.forEach { photo -> ensureActive(); resolver.resolve(photo.latitude!!, photo.longitude!!) } }
            finally { resolver.saveNewPlaces() }
        }
    }

    private fun refreshLibrary(forceMetadata: Boolean, forceHiddenScan: Boolean = false) {
        val previous = scan
        previous?.cancel()
        val generation = ++scanGeneration
        scan = viewModelScope.launch {
            indexing = true
            loaded = 0
            error = null
            try {
                previous?.cancelAndJoin()
                if (forceMetadata) media.clearMetadataCache()
                // Noted before the library is read: a change during the scan moves Android's counter past it, so the
                // next return scans again.
                scanStamp = withContext(Dispatchers.IO) { LibraryStamp.read(getApplication()) }
                scanningHidden = showHiddenMedia
                val hiddenShown = photos.any { it.hidden }
                // Items whose details came from the cache: they are shown with the first list and not read again.
                val fromCache = HashSet<String>()
                val (visible, hidden) = try {
                    // Details already read stay while the files are unchanged, so neither a fresh start nor a
                    // refresh shows the library without its location pins, ratings and cameras for a moment.
                    val indexed = media.loadPhotos().withCachedDetails(fromCache).withKnownDetails()
                    // Show the library before walking storage for hidden media. While hidden items are
                    // shown, keep the current list until the walk finishes so the Hidden page never empties.
                    if (!hiddenShown) { publishPhotos(indexed, generation); libraryListed = true }
                    indexed to media.loadHiddenPhotos(indexed, forceHiddenScan).withCachedDetails(fromCache).withKnownDetails()
                } finally { scanningHidden = false }
                // This scan read the library after the deletes noted before it started: storage itself leaves them out now.
                removedUris.values.removeAll { it < generation }
                val initial = if (hidden.isEmpty()) visible
                    else (visible + hidden).sortedWith(compareByDescending<Photo> { it.dateTaken }.thenBy { it.uri })
                if (hiddenShown || hidden.isNotEmpty()) publishPhotos(initial, generation)
                val enriched = initial.toMutableList()
                // Newest first, as the grid shows them, and several at a time: most of a read is spent waiting for
                // Android to open the file, so the readers overlap well. Every reader resumes on the main thread, so
                // the list, the counters and the batch below are only ever touched there.
                val pending = initial.indices.filter { initial[it].uri !in fromCache }
                var next = 0
                var done = initial.size - pending.size
                val unsaved = ArrayList<MediaRepository.MetadataRead>()
                var lastPublished = SystemClock.uptimeMillis()
                var unpublished = false
                try {
                    coroutineScope {
                        repeat(METADATA_READERS) {
                            launch {
                                while (next < pending.size) {
                                    val index = pending[next++]
                                    val read = media.readMetadata(initial[index])
                                    enriched[index] = read.photo
                                    unsaved += read
                                    done++
                                    unpublished = true
                                    if (unsaved.size >= METADATA_SAVE_BATCH) {
                                        val batch = unsaved.toList()
                                        unsaved.clear()
                                        // Finished even when a newer scan cancels this one, like the rest below.
                                        withContext(NonCancellable) { media.saveMetadata(batch) }
                                    }
                                    val now = SystemClock.uptimeMillis()
                                    if (now - lastPublished >= 750L) {
                                        loaded = done
                                        lastPublished = now
                                        unpublished = false
                                        // A copy each time: publishing the list that is still being filled in would be
                                        // the same object as last time, so the screen would not notice the newer details.
                                        publishPhotos(enriched.toList(), generation)
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    // Keep what was read, also when a newer scan cancels this one.
                    if (unsaved.isNotEmpty()) withContext(NonCancellable) { media.saveMetadata(unsaved.toList()) }
                }
                loaded = initial.size
                if (unpublished) publishPhotos(enriched.toList(), generation)
                prepareCountries()
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (failure: Exception) {
                scanStamp = null // Tried again on the next return.
                error = getApplication<Application>().getString(if (failure is SecurityException) R.string.error_access_changed else R.string.error_library)
            } finally {
                if (generation == scanGeneration) {
                    indexing = false
                    readingDetails = false
                    libraryListed = true
                    AlbumWidgetProvider.refreshAll(getApplication())
                }
            }
        }
    }

    /**
     * Shows [source] as the library. A scan passes its [generation]: once a newer scan has started, its list is out of
     * date and is dropped, also when it was cancelled at a moment it could not notice.
     */
    private suspend fun publishPhotos(source: List<Photo>, generation: Long? = null) {
        libraryMutex.withLock {
            if (generation != null && generation != scanGeneration) return
            val current = if (removedUris.isEmpty()) source
                else source.filterNot { it.uri in removedUris || it.libraryUri?.let(removedUris::containsKey) == true }
            val shown = current.map { it.withFavorite() }
            photos = shown
            readingDetails = indexing && shown.any { !it.metadataLoaded }
            AlbumWidgetProvider.shareLibrary(shown)
        }
    }

    /** Applies the cached details in one read and notes which items they covered. */
    private suspend fun List<Photo>.withCachedDetails(fromCache: MutableSet<String>): List<Photo> =
        media.withCachedMetadata(this).onEach { if (it.metadataLoaded) fromCache += it.uri }

    /** Carries over the details read earlier for each unchanged file (same row, same date and size). */
    private fun List<Photo>.withKnownDetails(): List<Photo> {
        val known = photos.filter { it.metadataLoaded }.associateBy { it.uri }
        if (known.isEmpty()) return this
        return map { fresh ->
            val old = known[fresh.uri]
            if (old == null || old.dateModified != fresh.dateModified || old.size != fresh.size) fresh
            else fresh.copy(
                width = fresh.width.takeIf { it > 0 } ?: old.width, height = fresh.height.takeIf { it > 0 } ?: old.height,
                // Android's media list keeps its own date; files outside it take theirs from the details.
                dateTaken = if (mediaStoreUri(fresh) == null) old.dateTaken else fresh.dateTaken, rating = old.rating, embeddedRating = old.embeddedRating, camera = old.camera,
                lens = old.lens, iso = old.iso, aperture = old.aperture, focalLength = old.focalLength,
                exposureSeconds = old.exposureSeconds, latitude = old.latitude, longitude = old.longitude,
                durationMillis = old.durationMillis.takeIf { it > 0 } ?: fresh.durationMillis, metadataLoaded = true,
            )
        }
    }

    private fun Photo.withFavorite(): Photo {
        val marked = uri in localFavorites
        return if (marked == favorite) this else copy(favorite = marked)
    }

    /** Adds or removes hearts: Gallery's own list, at once. */
    fun markFavorites(changed: List<Photo>, favorite: Boolean) {
        if (changed.isEmpty()) return
        viewModelScope.launch {
            try {
                val uris = changed.mapTo(HashSet()) { it.uri }
                withContext(Dispatchers.IO) { store.setFavorites(uris, favorite) }
                localFavorites = if (favorite) localFavorites + uris else localFavorites - uris
                publishPhotos(photos)
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (failure: Exception) { error = failure.userMessage(getApplication(), R.string.photo_favorite_failed) }
        }
    }

    fun changeThemeMode(mode: ThemeMode) {
        preferences.setThemeMode(mode)
        themeMode = mode
        AlbumWidgetProvider.refreshAll(getApplication())
    }

    fun changeColorPalette(palette: ColorPalette) { preferences.setColorPalette(palette); colorPalette = palette }
    var statisticsSections by mutableStateOf(preferences.statisticsSections())
        private set
    fun showStatisticsSection(section: StatisticsSection, shown: Boolean) {
        val updated = if (shown) statisticsSections + section else statisticsSections - section
        preferences.setStatisticsSections(updated); statisticsSections = updated
    }
    fun changePureBlack(black: Boolean) { preferences.setPureBlack(black); pureBlack = black }
    /** The floating bar at the bottom: its pages (Library always among them), labels and size, as chosen in Settings. */
    var navigationItems by mutableStateOf(preferences.navigationItems())
        private set
    var navigationLabels by mutableStateOf(preferences.navigationLabels())
        private set
    var navigationSize by mutableStateOf(preferences.navigationSize())
        private set
    fun showNavigationItem(item: NavigationItem, shown: Boolean) {
        val updated = NavigationItem.normalized(if (shown) navigationItems + item else navigationItems - item)
        preferences.setNavigationItems(updated); navigationItems = updated
    }
    /** Moves a page [by] places along the bar (Settings), Library too. */
    fun moveNavigationItem(item: NavigationItem, by: Int) {
        val updated = NavigationItem.moved(navigationItems, item, by)
        if (updated == navigationItems) return
        preferences.setNavigationItems(updated); navigationItems = updated
    }
    fun changeNavigationLabels(labels: Boolean) { preferences.setNavigationLabels(labels); navigationLabels = labels }
    var animations by mutableStateOf(preferences.animations())
        private set
    fun changeAnimations(on: Boolean) { preferences.setAnimations(on); animations = on }
    var sharpZoom by mutableStateOf(preferences.sharpZoom())
        private set
    fun changeSharpZoom(on: Boolean) { preferences.setSharpZoom(on); sharpZoom = on }
    fun changeNavigationSize(size: NavigationSize) { preferences.setNavigationSize(size); navigationSize = size }

    fun changeStartPage(page: StartPage) { preferences.setStartPage(page); startPage = page }
    fun changePhotoColumns(columns: Int) { preferences.setPhotoColumns(columns); photoColumns = columns.coerceIn(1, 6) }
    fun changeRoundedPhotoCorners(rounded: Boolean) { preferences.setRoundedPhotoCorners(rounded); roundedPhotoCorners = rounded }
    fun changeRotateOnlyInViewer(only: Boolean) { preferences.setRotateOnlyInViewer(only); rotateOnlyInViewer = only }
    /** True once the user agreed to load the online map, false after "Not now" or switching it off, null before asking. */
    var onlineMap by mutableStateOf(preferences.onlineMap())
        private set
    fun changeOnlineMap(allowed: Boolean) {
        preferences.setOnlineMap(allowed)
        onlineMap = allowed
        // Map images saved while the map was on (also by earlier versions) go with it.
        if (!allowed) clearMapTileCache(getApplication())
    }
    fun changeFolderColumns(columns: Int) { preferences.setFolderColumns(columns); folderColumns = columns.coerceIn(1, 6) }
    fun changeFolderLayout(layout: PhotoLayout) { preferences.setFolderLayout(layout); folderLayout = preferences.folderLayout() }
    fun changeRoundedFolderCorners(rounded: Boolean) { preferences.setRoundedFolderCorners(rounded); roundedFolderCorners = rounded }
    fun changeShowCoverCounts(show: Boolean) { preferences.setShowCoverCounts(show); showCoverCounts = show }
    fun changePhotoLayout(layout: PhotoLayout) { preferences.setPhotoLayout(layout); photoLayout = layout }
    fun changeShowHiddenMedia(show: Boolean) {
        preferences.setShowHiddenMedia(show)
        showHiddenMedia = show
        HiddenFileScanner.invalidate()
        refreshLibrary(forceMetadata = false, forceHiddenScan = true)
    }
    fun changeIncludeThumbnailCaches(include: Boolean) {
        preferences.setIncludeThumbnailCaches(include)
        includeThumbnailCaches = include
        HiddenFileScanner.invalidate()
        refreshLibrary(forceMetadata = false, forceHiddenScan = true)
    }
    fun addHiddenMediaFolder(uri: String) {
        preferences.setHiddenMediaFolders(hiddenMediaFolders + uri)
        hiddenMediaFolders = preferences.hiddenMediaFolders()
        refresh()
    }
    fun removeHiddenMediaFolder(uri: String) {
        preferences.setHiddenMediaFolders(hiddenMediaFolders - uri)
        hiddenMediaFolders = preferences.hiddenMediaFolders()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { getApplication<Application>().contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        refresh()
    }
    fun saveFavoriteFilter(name: String, query: PhotoQuery) {
        val id = (favoriteFilters.maxOfOrNull { it.id } ?: 0L) + 1
        val updated = favoriteFilters.filterNot { it.query.filterKey() == query.filterKey() } + FavoriteFilter(id, name.trim(), query.copy(search = ""))
        preferences.setFavoriteFilters(updated); favoriteFilters = updated
    }
    fun removeFavoriteFilter(id: Long) {
        val updated = favoriteFilters.filterNot { it.id == id }
        preferences.setFavoriteFilters(updated); favoriteFilters = updated
    }
    fun renameFavoriteFilter(id: Long, name: String) {
        val updated = favoriteFilters.map { if (it.id == id) it.copy(name = name.trim()) else it }
        preferences.setFavoriteFilters(updated); favoriteFilters = updated
    }

    private fun updateLibrary(action: () -> Unit) {
        viewModelScope.launch {
            try {
                libraryMutex.withLock {
                    albums = withContext(Dispatchers.IO) { action(); store.albums() }
                }
                AlbumWidgetProvider.refreshAll(getApplication())
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (failure: Exception) { error = failure.userMessage(getApplication(), R.string.error_change) }
        }
    }

    fun createAlbum(name: String, uris: Set<String> = emptySet(), folders: Set<String> = emptySet(), onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val created = libraryMutex.withLock {
                    val result = withContext(Dispatchers.IO) {
                        val album = store.createAlbum(name)
                        store.addPhotos(album.id, uris)
                        store.addFolders(album.id, folders)
                        album to store.albums()
                    }
                    albums = result.second
                    result.first
                }
                onCreated(created.id)
                AlbumWidgetProvider.refreshAll(getApplication())
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (failure: Exception) { error = failure.userMessage(getApplication(), R.string.error_album_create) }
        }
    }

    fun renameAlbum(id: Long, name: String) = updateLibrary { store.renameAlbum(id, name) }
    fun setAlbumCover(id: Long, uri: String?) = updateLibrary { store.setAlbumCover(id, uri) }
    fun deleteAlbum(id: Long) = updateLibrary { store.deleteAlbum(id) }
    /** Remembers the view chosen inside an album; widgets show the album the same either way, so they are left alone. */
    fun setAlbumView(id: Long, view: String?) {
        albums = albums.map { if (it.id == id) it.copy(view = view) else it }
        viewModelScope.launch {
            try {
                libraryMutex.withLock { withContext(Dispatchers.IO) { store.setAlbumView(id, view) } }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (failure: Exception) { error = failure.userMessage(getApplication(), R.string.error_change) }
        }
    }
    /** Moved items that have a new URI, [replaced] from old to new, keep their albums, covers and hearts. */
    fun photosReplaced(replaced: Map<String, String>) {
        if (replaced.isEmpty()) return
        fun Set<String>.follow() = if (any { it in replaced }) mapTo(LinkedHashSet()) { replaced[it] ?: it } else this
        localFavorites = localFavorites.follow()
        markedInAndroid = markedInAndroid.follow()
        updateLibrary { store.replacePhotos(replaced) }
    }
    /** A move that had to copy can no longer be undone: the originals of [copied] go, see [PhotoMoveService]. */
    fun deleteMovedOriginals(copied: Map<Photo, String>) {
        if (copied.isNotEmpty()) viewModelScope.launch { PhotoMoveService(getApplication()).deleteOriginals(copied) }
    }
    fun addPhotos(id: Long, uris: Set<String>) = updateLibrary { store.addPhotos(id, uris) }
    fun removePhotos(id: Long, uris: Set<String>) = updateLibrary { store.removePhotos(id, uris) }
    fun addFolders(id: Long, keys: Set<String>) = updateLibrary { store.addFolders(id, keys) }
    fun removeFolders(id: Long, keys: Set<String>) = updateLibrary { store.removeFolders(id, keys) }
    fun updateFolders(id: Long, keys: Set<String>) = updateLibrary {
        val previous = store.albums().firstOrNull { it.id == id }?.folderKeys
            ?: throw com.luma.gallery.data.UserMessageException(R.string.error_album_missing)
        store.addFolders(id, keys)
        store.removeFolders(id, previous - keys)
    }

    fun clearError() { error = null }
    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(observer)
        val scopeJob = viewModelScope.coroutineContext[Job]
        scopeJob?.cancel()
        // Native provider/SQLite calls finish before coroutine cancellation is delivered.
        // Wait for those workers, then close both databases off the main thread.
        CoroutineScope(Dispatchers.IO).launch {
            scopeJob?.join()
            runCatching { media.close() }
            runCatching { store.close() }
        }
        super.onCleared()
    }
}

/** Photos whose details a library scan reads at the same time. */
/** How long after the library is in before the country borders are read, so they do not slow down the first screen. */
private const val COUNTRIES_PREPARE_DELAY_MILLIS = 1_500L
private const val METADATA_READERS = 3

/** Read details kept in one transaction. */
private const val METADATA_SAVE_BATCH = 100
