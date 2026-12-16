package com.luma.gallery.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.annotation.StringRes
import com.luma.gallery.R
import org.json.JSONArray

enum class ThemeMode(@StringRes val labelRes: Int) { SYSTEM(R.string.theme_system), LIGHT(R.string.theme_light), DARK(R.string.theme_dark) }
/**
 * The app's colours, in the order Settings shows them. SYSTEM takes Android's colours (wallpaper or its settings)
 * on Android 12+ and comes first, as on the phone's own colour pages; SAGE is Gallery's own and the default. The
 * others are tonal palettes in the same recipe. Stored by name, so the order can change. See ui/Palettes.kt.
 */
enum class ColorPalette(@StringRes val labelRes: Int) {
    SYSTEM(R.string.palette_system), SAGE(R.string.palette_sage), TEAL(R.string.palette_teal), BLUE(R.string.palette_blue),
    PURPLE(R.string.palette_purple), PINK(R.string.palette_pink), RED(R.string.palette_red), ORANGE(R.string.palette_orange),
    OLIVE(R.string.palette_olive), GRAY(R.string.palette_gray),
}
/**
 * The cards of the statistics page below the overview. The general ones are shown at first; the photography ones
 * (exposure, lenses, ratings) wait until someone turns them on. Stored by name, so the order can change.
 */
enum class StatisticsSection(@StringRes val labelRes: Int, val photography: Boolean = false) {
    YEARS(R.string.stats_section_years), PLACES(R.string.stats_section_places), FAVORITES(R.string.nav_favorites),
    CAMERAS(R.string.stats_section_cameras), FOLDERS(R.string.stats_section_folders), FILE_TYPES(R.string.stats_section_file_types),
    RATINGS(R.string.section_ratings, photography = true), LENSES(R.string.stats_section_lenses, photography = true),
    ISO(R.string.field_iso, photography = true), APERTURE(R.string.field_aperture, photography = true),
    FOCAL_LENGTH(R.string.field_focal_length, photography = true), RESOLUTION(R.string.field_resolution, photography = true),
    ;

    companion object {
        val defaults: Set<StatisticsSection> get() = entries.filterNot { it.photography }.toSet()
    }
}
/**
 * The pages the floating bar at the bottom can hold, in the bar's order. Library always comes first: a second tap
 * on it opens its views (photos, videos, folders), and Back from the other pages returns there. Stored by name.
 */
enum class NavigationItem(@StringRes val labelRes: Int) {
    LIBRARY(R.string.nav_library), ALBUMS(R.string.nav_albums), FAVORITES(R.string.nav_favorites), MAP(R.string.nav_places),
    COUNTRIES(R.string.nav_countries), STATISTICS(R.string.nav_statistics),
    ;

    companion object {
        /** The bar as it has always been. */
        val defaults: List<NavigationItem> = listOf(LIBRARY, ALBUMS, MAP)
        /** Five fit side by side on a phone, labels included. */
        const val MAX = 5

        /**
         * The pages in the order the user put them, Library always among them (first, when it was missing), and at
         * least one other page, at most [MAX] in all; anything else is the default bar.
         */
        fun normalized(items: Collection<NavigationItem>): List<NavigationItem> {
            val ordered = (if (LIBRARY in items) items.toList() else listOf(LIBRARY) + items).distinct()
            return if (ordered.size !in 2..MAX) defaults else ordered
        }

        /** [items] with [item] moved [by] places along the bar, Library too; a page stops at either end. */
        fun moved(items: List<NavigationItem>, item: NavigationItem, by: Int): List<NavigationItem> {
            val from = items.indexOf(item)
            if (from < 0) return items
            val to = (from + by).coerceIn(0, items.lastIndex)
            return items.toMutableList().apply { add(to, removeAt(from)) }
        }

        /** Reads what Settings stored (names, comma separated); names it does not know are skipped. */
        fun parse(stored: String?): List<NavigationItem> =
            stored?.split(',')?.mapNotNull { name -> entries.firstOrNull { it.name == name.trim() } }?.let(::normalized) ?: defaults
    }
}

/** How tall the floating bar is; without labels it is lower still (see ui/FloatingNavigation.kt). */
enum class NavigationSize(@StringRes val labelRes: Int) {
    SMALL(R.string.navigation_size_small), MEDIUM(R.string.navigation_size_medium), LARGE(R.string.navigation_size_large),
}

enum class StartPage(@StringRes val labelRes: Int) {
    LIBRARY(R.string.nav_library), PHOTOS(R.string.view_photos), VIDEOS(R.string.view_videos), FOLDERS(R.string.view_folders),
    ALBUMS(R.string.nav_albums), PLACES(R.string.nav_places), COUNTRIES(R.string.nav_countries),
}

class AppPreferences(context: Context) {
    private val resources = context.applicationContext.resources
    private val preferences = context.applicationContext.getSharedPreferences("gallery_preferences", Context.MODE_PRIVATE)
    fun themeMode(): ThemeMode = runCatching {
        ThemeMode.valueOf(preferences.getString("theme_mode", ThemeMode.SYSTEM.name)!!)
    }.getOrDefault(ThemeMode.SYSTEM)
    fun setThemeMode(mode: ThemeMode) { preferences.edit().putString("theme_mode", mode.name).apply() }
    fun colorPalette(): ColorPalette = runCatching {
        ColorPalette.valueOf(preferences.getString("color_palette", ColorPalette.SAGE.name)!!)
    }.getOrDefault(ColorPalette.SAGE)
    fun setColorPalette(palette: ColorPalette) { preferences.edit().putString("color_palette", palette.name).apply() }
    /** The statistics cards someone chose to see; the general ones until they choose. */
    fun statisticsSections(): Set<StatisticsSection> = runCatching {
        preferences.getString("statistics_sections", null)?.split(',')?.filter { it.isNotBlank() }
            ?.mapNotNull { name -> StatisticsSection.entries.firstOrNull { it.name == name } }?.toSet()
    }.getOrNull() ?: StatisticsSection.defaults
    fun setStatisticsSections(sections: Set<StatisticsSection>) {
        preferences.edit().putString("statistics_sections", sections.joinToString(",") { it.name }).apply()
    }
    fun navigationItems(): List<NavigationItem> =
        runCatching { NavigationItem.parse(preferences.getString("navigation_items", null)) }.getOrDefault(NavigationItem.defaults)
    fun setNavigationItems(items: List<NavigationItem>) {
        preferences.edit().putString("navigation_items", NavigationItem.normalized(items).joinToString(",") { it.name }).apply()
    }
    /** Labels under the bar's icons; without them the bar is lower. */
    fun navigationLabels(): Boolean = runCatching { preferences.getBoolean("navigation_labels", true) }.getOrDefault(true)
    fun setNavigationLabels(labels: Boolean) { preferences.edit().putBoolean("navigation_labels", labels).apply() }
    /** Animations in the app; off, everything appears at once. On, Android's own animation speed applies. */
    fun animations(): Boolean = runCatching { preferences.getBoolean("animations", true) }.getOrDefault(true)
    fun setAnimations(animations: Boolean) { preferences.edit().putBoolean("animations", animations).apply() }
    /** Sharp zoom in the photo viewer: zoomed in, the part on screen is read from the file at full detail. */
    fun sharpZoom(): Boolean = runCatching { preferences.getBoolean("sharp_zoom", true) }.getOrDefault(true)
    fun setSharpZoom(sharp: Boolean) { preferences.edit().putBoolean("sharp_zoom", sharp).apply() }
    fun navigationSize(): NavigationSize = runCatching {
        NavigationSize.valueOf(preferences.getString("navigation_size", null) ?: NavigationSize.MEDIUM.name)
    }.getOrDefault(NavigationSize.MEDIUM)
    fun setNavigationSize(size: NavigationSize) { preferences.edit().putString("navigation_size", size.name).apply() }
    /** In dark mode, a black page instead of the palette's darkest tone (for OLED screens). */
    fun pureBlack(): Boolean = runCatching { preferences.getBoolean("pure_black", false) }.getOrDefault(false)
    fun setPureBlack(black: Boolean) { preferences.edit().putBoolean("pure_black", black).apply() }
    fun startPage(): StartPage = runCatching {
        StartPage.valueOf(preferences.getString("start_page", StartPage.LIBRARY.name)!!)
    }.getOrDefault(StartPage.LIBRARY)
    fun setStartPage(page: StartPage) { preferences.edit().putString("start_page", page.name).apply() }
    fun photoColumns(): Int = runCatching { preferences.getInt("photo_columns", 3).coerceIn(1, 6) }.getOrDefault(3)
    fun setPhotoColumns(columns: Int) { preferences.edit().putInt("photo_columns", columns.coerceIn(1, 6)).apply() }
    /** On phones: the library stays upright and only the photo viewer and editor turn with the phone. */
    fun rotateOnlyInViewer(): Boolean = runCatching { preferences.getBoolean("rotate_only_in_viewer", true) }.getOrDefault(true)
    fun setRotateOnlyInViewer(only: Boolean) { preferences.edit().putBoolean("rotate_only_in_viewer", only).apply() }
    /** The online map loads only after the user agreed; null means Gallery has not asked yet. */
    fun onlineMap(): Boolean? = runCatching { if (preferences.contains("online_map")) preferences.getBoolean("online_map", false) else null }.getOrNull()
    fun setOnlineMap(allowed: Boolean) { preferences.edit().putBoolean("online_map", allowed).apply() }
    /** Gallery offers "move and delete without asking" once, after Android's question has interrupted a move or delete. */
    fun mediaManagementOffered(): Boolean = runCatching { preferences.getBoolean("media_management_offered", false) }.getOrDefault(false)
    fun setMediaManagementOffered(offered: Boolean) { preferences.edit().putBoolean("media_management_offered", offered).apply() }
    /** Test fixtures restore "not asked yet" with this. */
    fun forgetOnlineMapChoice() { preferences.edit().remove("online_map").apply() }
    fun roundedPhotoCorners(): Boolean = runCatching { preferences.getBoolean("rounded_photo_corners", false) }.getOrDefault(false)
    fun setRoundedPhotoCorners(rounded: Boolean) { preferences.edit().putBoolean("rounded_photo_corners", rounded).apply() }
    fun folderColumns(): Int = runCatching { preferences.getInt("folder_columns", 2).coerceIn(1, 6) }.getOrDefault(2)
    fun setFolderColumns(columns: Int) { preferences.edit().putInt("folder_columns", columns.coerceIn(1, 6)).apply() }
    /** Folders offer grid or list; an older saved "masonry" falls back to the grid. */
    fun folderLayout(): PhotoLayout = runCatching {
        PhotoLayout.valueOf(preferences.getString("folder_layout", PhotoLayout.GRID.name)!!).takeIf { it in PhotoLayout.folderChoices } ?: PhotoLayout.GRID
    }.getOrDefault(PhotoLayout.GRID)
    fun setFolderLayout(layout: PhotoLayout) { preferences.edit().putString("folder_layout", layout.name).apply() }
    fun roundedFolderCorners(): Boolean = runCatching { preferences.getBoolean("rounded_folder_corners", true) }.getOrDefault(true)
    fun setRoundedFolderCorners(rounded: Boolean) { preferences.edit().putBoolean("rounded_folder_corners", rounded).apply() }
    fun showCoverCounts(): Boolean = runCatching { preferences.getBoolean("show_cover_counts", true) }.getOrDefault(true)
    fun setShowCoverCounts(show: Boolean) { preferences.edit().putBoolean("show_cover_counts", show).apply() }
    fun photoLayout(): PhotoLayout = runCatching {
        PhotoLayout.valueOf(preferences.getString("photo_layout", PhotoLayout.GRID.name)!!)
    }.getOrDefault(PhotoLayout.GRID)
    fun setPhotoLayout(layout: PhotoLayout) { preferences.edit().putString("photo_layout", layout.name).apply() }
    private fun defaultFavorites() = FavoriteFilterCodec.defaults(resources.getString(R.string.quick_four_stars),
        resources.getString(R.string.quick_unrated), resources.getString(R.string.quick_with_gps))
    fun favoriteFilters(): List<FavoriteFilter> = runCatching {
        val saved = preferences.getString("favorite_filters", null) ?: return@runCatching defaultFavorites()
        mergeQuickFilters(FavoriteFilterCodec.decode(saved))
    }.getOrDefault(defaultFavorites())
    fun setFavoriteFilters(filters: List<FavoriteFilter>) {
        preferences.edit().putString("favorite_filters", FavoriteFilterCodec.encode(filters)).putBoolean("quick_filters_merged", true).apply()
    }

    /**
     * Version 0.15 folded the separate quick filters into favorites. Saved favorites get each shortcut the
     * user still had (4+ stars, Unrated, With GPS) once, and the old "On map" default is renamed "With GPS".
     */
    private fun mergeQuickFilters(saved: List<FavoriteFilter>): List<FavoriteFilter> {
        if (preferences.getBoolean("quick_filters_merged", false)) return saved
        val kept = preferences.getString("quick_filters", null)?.split(',')?.map { it.trim() }
        val oldOnMap = setOf("On map", resources.getString(R.string.favorite_on_map))
        val gpsKey = PhotoQuery(hasLocation = true).filterKey()
        var merged = saved.map { if (it.name in oldOnMap && it.query.filterKey() == gpsKey) it.copy(name = resources.getString(R.string.quick_with_gps)) else it }
        defaultFavorites().zip(listOf("FOUR_STARS", "UNRATED", "WITH_GPS")).forEach { (favorite, quick) ->
            if ((kept == null || quick in kept) && merged.none { it.query.filterKey() == favorite.query.filterKey() })
                merged = merged + favorite.copy(id = (merged.maxOfOrNull { it.id } ?: 0L) + 1)
        }
        setFavoriteFilters(merged)
        preferences.edit().remove("quick_filters").apply()
        return merged
    }
    fun showHiddenMedia(): Boolean = runCatching { preferences.getBoolean("show_hidden_media", false) }.getOrDefault(false)
    fun setShowHiddenMedia(show: Boolean) { preferences.edit().putBoolean("show_hidden_media", show).apply() }
    /** Android's .thumbnails caches repeat photos the library already shows, so they are opt-in. */
    fun includeThumbnailCaches(): Boolean = runCatching { preferences.getBoolean("include_thumbnail_caches", false) }.getOrDefault(false)
    fun setIncludeThumbnailCaches(include: Boolean) { preferences.edit().putBoolean("include_thumbnail_caches", include).apply() }
    fun hiddenMediaFolders(): List<String> = runCatching {
        val encoded = preferences.getString("hidden_media_folders", null) ?: return@runCatching emptyList()
        val entries = JSONArray(encoded)
        (0 until entries.length()).mapNotNull { entries.optString(it).takeIf(::isMediaFolderUri) }.distinct()
    }.getOrDefault(emptyList())
    fun setHiddenMediaFolders(folders: List<String>) {
        preferences.edit().putString("hidden_media_folders", JSONArray(folders.filter(::isMediaFolderUri).distinct()).toString()).apply()
    }
    private fun isMediaFolderUri(value: String): Boolean = runCatching {
        val uri = Uri.parse(value)
        uri.scheme == "content" && !uri.authority.isNullOrBlank() && DocumentsContract.isTreeUri(uri)
    }.getOrDefault(false)
}
