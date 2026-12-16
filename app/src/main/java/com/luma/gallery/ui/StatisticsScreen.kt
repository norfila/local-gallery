package com.luma.gallery.ui

import android.text.format.Formatter
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Camera
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Iso
import androidx.compose.material.icons.outlined.Lens
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.luma.gallery.R
import com.luma.gallery.data.CountryResolver
import com.luma.gallery.data.LibraryStats
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoQuery
import com.luma.gallery.data.StatEntry
import com.luma.gallery.data.StatisticsSection
import com.luma.gallery.data.YearStat
import com.luma.gallery.data.formatNumber
import com.luma.gallery.data.libraryStats
import java.text.NumberFormat
import java.time.Instant
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Long lists show their first lines, the rest on request. */
private const val SHORT_LIST = 5

/**
 * Numbers about the photos on screen: the library, or what the search and filters leave of it. Tapping a line opens
 * the library with the matching filter ([onFilter]); a country opens on the Countries page ([onCountry]).
 */
/** How long the page waits on its first look for the countries before it shows everything else without them. */
private const val StatisticsQuickLookMillis = 150L

/** The last statistics counted, with what they were counted from, kept while the app runs. Used on the main thread. */
private object LastStatistics {
    private var photos: List<Photo>? = null
    private var located = false
    var stats: LibraryStats? = null
        private set

    fun isFor(photos: List<Photo>, located: Boolean): Boolean {
        val counted = this.photos ?: return false
        return this.located == located && (counted === photos || counted == photos)
    }

    fun keep(photos: List<Photo>, located: Boolean, stats: LibraryStats) {
        this.photos = photos
        this.located = located
        this.stats = stats
    }
}

@Composable
fun StatisticsScreen(
    photos: List<Photo>,
    hasLocationPermission: Boolean,
    onRequestLocation: () -> Unit,
    onFilter: (PhotoQuery) -> Unit,
    onCountry: (String) -> Unit,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 24.dp,
    /** Kept by the caller, so Back from a tapped line returns to the same place on the page. */
    listState: LazyListState = rememberLazyListState(),
    /** The cards to show below the overview, and how to change that choice. */
    sections: Set<StatisticsSection> = StatisticsSection.defaults,
    onSectionShown: (StatisticsSection, Boolean) -> Unit = { _, _ -> },
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    StatisticsSectionsSheet(choosing, sections, onSectionShown, onDismiss = { choosing = false })
    val context = LocalContext.current.applicationContext
    val resolver = remember(context) { CountryResolver(context) }
    // Opened again, the page shows the last counts at once and counts again only when the photos changed.
    val stats by produceState(LastStatistics.stats, photos, hasLocationPermission) {
        if (LastStatistics.isFor(photos, hasLocationPermission)) {
            value = LastStatistics.stats
            return@produceState
        }
        // Details arrive in batches while the library is read; wait for a pause instead of counting each one.
        if (value != null) delay(400)
        coroutineScope {
            val counting = async(Dispatchers.Default) {
                libraryStats(photos, { latitude, longitude -> if (hasLocationPermission) resolver.resolve(latitude, longitude)?.code else null })
                    .also { resolver.saveNewPlaces() }
            }
            // Shown for the first time, the page does not wait for the countries, which take longest after a fresh
            // start: if they are not counted in a blink, everything else shows first and they follow.
            if (value == null && withTimeoutOrNull(StatisticsQuickLookMillis) { counting.await() } == null)
                value = withContext(Dispatchers.Default) { libraryStats(photos, countryOf = null) }
            val counted = counting.await()
            LastStatistics.keep(photos, hasLocationPermission, counted)
            value = counted
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    fun number(value: Int): String = numbers.format(value)

    LazyColumn(
        modifier.fillMaxSize().testTag("statistics-screen"),
        state = listState,
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 18.dp, bottom = bottomContentPadding),
    ) {
        item {
            Column(Modifier.padding(bottom = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.nav_statistics), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    IconButton(onClick = { choosing = true }, modifier = Modifier.testTag("statistics-sections")) {
                        Icon(Icons.Outlined.Tune, stringResource(R.string.stats_choose_sections), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(stringResource(R.string.stats_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val current = stats
        if (current == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.testTag("statistics-loading"))
                }
            }
            return@LazyColumn
        }
        if (current.scanned < current.total) item {
            Text(stringResource(R.string.stats_reading, number(current.scanned), number(current.total)),
                Modifier.padding(top = 6.dp).testTag("statistics-reading"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { StatSection(stringResource(R.string.stats_section_overview)) { Overview(current, locale, ::number) } }
        if (StatisticsSection.YEARS in sections && current.years.isNotEmpty()) item {
            StatSection(stringResource(R.string.stats_section_years)) { Years(current.years, current.undated, locale, ::number, onFilter) }
        }
        if (StatisticsSection.PLACES in sections) item { StatSection(stringResource(R.string.stats_section_places)) { Places(current, hasLocationPermission, onRequestLocation, locale, ::number, onFilter, onCountry) } }
        if (StatisticsSection.FAVORITES in sections && current.favorites.count > 0) item {
            StatSection(stringResource(R.string.nav_favorites)) {
                EntryLines(listOf(current.favorites), "favorites", ::number, onFilter = onFilter, most = current.total) { stringResource(R.string.nav_favorites) }
            }
        }
        if (StatisticsSection.CAMERAS in sections && current.cameras.isNotEmpty()) item {
            StatSection(stringResource(R.string.stats_section_cameras)) { EntryLines(current.cameras, "camera", ::number, onFilter = onFilter) { it.name } }
        }
        if (StatisticsSection.LENSES in sections && current.lenses.isNotEmpty()) item {
            StatSection(stringResource(R.string.stats_section_lenses)) { EntryLines(current.lenses, "lens", ::number) { it.name } }
        }
        if (StatisticsSection.RATINGS in sections && current.ratings.isNotEmpty()) item {
            StatSection(stringResource(R.string.section_ratings)) {
                EntryLines(current.ratings, "rating", ::number, onFilter = onFilter) { entry ->
                    val stars = entry.name.toInt()
                    if (stars == 0) stringResource(R.string.quick_unrated) else pluralStringResource(R.plurals.rating_stars, stars, stars)
                }
            }
        }
        if (StatisticsSection.ISO in sections && current.iso.isNotEmpty()) item {
            StatSection(stringResource(R.string.field_iso)) {
                // ISO values are whole numbers, so a range that ends before 800 ends at 799.
                EntryLines(current.iso, "iso", ::number, onFilter = onFilter) { rangeLabel(it, "") { high -> formatNumber(high - 1) } }
            }
        }
        if (StatisticsSection.APERTURE in sections && current.apertures.isNotEmpty()) item {
            StatSection(stringResource(R.string.field_aperture)) { EntryLines(current.apertures, "aperture", ::number, onFilter = onFilter) { "f/${it.name}" } }
        }
        if (StatisticsSection.FOCAL_LENGTH in sections && current.focalLengths.isNotEmpty()) item {
            StatSection(stringResource(R.string.field_focal_length)) { EntryLines(current.focalLengths, "focal", ::number, onFilter = onFilter) { "${it.name} mm" } }
        }
        if (StatisticsSection.RESOLUTION in sections && current.resolutions.isNotEmpty()) item {
            StatSection(stringResource(R.string.field_resolution)) { EntryLines(current.resolutions, "resolution", ::number, onFilter = onFilter) { rangeLabel(it, " MP") } }
        }
        if (StatisticsSection.FOLDERS in sections && current.folders.isNotEmpty()) item {
            StatSection(stringResource(R.string.stats_section_folders)) {
                // Sorted by size, so the size is the number at the end and the item count sits beside it.
                EntryLines(current.folders, "folder", ::number, onFilter = onFilter, byBytes = true) { it.name }
            }
        }
        if (StatisticsSection.FILE_TYPES in sections && current.fileTypes.isNotEmpty()) item {
            StatSection(stringResource(R.string.stats_section_file_types)) { EntryLines(current.fileTypes, "type", ::number, showBytes = true) { it.name } }
        }
        // Cards someone has not turned on yet are one tap away, without a trip to the top of the page.
        if (StatisticsSection.entries.any { it !in sections }) item {
            TextButton(onClick = { choosing = true }, modifier = Modifier.padding(top = 10.dp).testTag("statistics-more-sections")) {
                Icon(Icons.Outlined.Tune, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.stats_more_sections))
            }
        }
    }
}

/** Switches for the cards below the overview: general ones first, then the photography details. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun StatisticsSectionsSheet(open: Boolean, sections: Set<StatisticsSection>, onSectionShown: (StatisticsSection, Boolean) -> Unit, onDismiss: () -> Unit) {
    GallerySheet(open, onDismiss, Modifier.testTag("statistics-sections-sheet")) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Text(stringResource(R.string.stats_choose_sections), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.stats_sections_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(false, true).forEach { photography ->
                Spacer(Modifier.height(4.dp))
                SettingsSection(stringResource(if (photography) R.string.stats_sections_photography else R.string.stats_sections_general)) {
                    StatisticsSection.entries.filter { it.photography == photography }.forEachIndexed { index, section ->
                        if (index > 0) SettingsRowDivider()
                        SwitchRow(stringResource(section.labelRes), section.icon(), section in sections, "statistics-section-${section.name.lowercase()}",
                            { onSectionShown(section, it) })
                    }
                }
            }
        }
    }
}

private fun StatisticsSection.icon(): ImageVector = when (this) {
    StatisticsSection.YEARS -> Icons.Outlined.CalendarMonth
    StatisticsSection.PLACES -> Icons.Outlined.Public
    StatisticsSection.FAVORITES -> Icons.Outlined.FavoriteBorder
    StatisticsSection.CAMERAS -> Icons.Outlined.PhotoCamera
    StatisticsSection.FOLDERS -> Icons.Outlined.FolderOpen
    StatisticsSection.FILE_TYPES -> Icons.Outlined.Description
    StatisticsSection.RATINGS -> Icons.Outlined.StarOutline
    StatisticsSection.LENSES -> Icons.Outlined.Lens
    StatisticsSection.ISO -> Icons.Outlined.Iso
    StatisticsSection.APERTURE -> Icons.Outlined.Camera
    StatisticsSection.FOCAL_LENGTH -> Icons.Outlined.CenterFocusStrong
    StatisticsSection.RESOLUTION -> Icons.Outlined.AspectRatio
}

@Composable
private fun StatSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 10.dp)) { SettingsSection(title) { content() } }
}

@Composable
private fun Overview(stats: LibraryStats, locale: Locale, number: (Int) -> String) {
    val context = LocalContext.current
    val dates = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    fun date(millis: Long?) = millis?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().format(dates) } ?: "–"
    val items = buildList {
        add(stringResource(R.string.view_photos) to number(stats.photos))
        add(stringResource(R.string.view_videos) to number(stats.videos))
        add(stringResource(R.string.stats_storage) to Formatter.formatShortFileSize(context, stats.bytes))
        if (stats.videos > 0) add(stringResource(R.string.stats_video_length) to duration(stats.videoMillis))
        add(stringResource(R.string.stats_oldest) to date(stats.oldest))
        add(stringResource(R.string.stats_newest) to date(stats.newest))
    }
    Column(Modifier.padding(vertical = 6.dp).testTag("statistics-overview")) {
        items.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth()) {
                pair.forEach { (label, value) ->
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 9.dp)) {
                        Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun duration(millis: Long): String {
    val minutes = (millis + 30_000) / 60_000
    return when {
        minutes >= 60 -> stringResource(R.string.stats_duration_hours, (minutes / 60).toInt(), (minutes % 60).toInt())
        minutes > 0 -> stringResource(R.string.stats_duration_minutes, minutes.toInt())
        else -> stringResource(R.string.stats_duration_seconds, (millis / 1000).toInt())
    }
}

/** Years open to their months; the first line inside opens the whole year in the library. */
@Composable
private fun Years(years: List<YearStat>, undated: Int, locale: Locale, number: (Int) -> String, onFilter: (PhotoQuery) -> Unit) {
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    val most = years.maxOf { it.count }
    years.forEachIndexed { index, year ->
        if (index > 0) SettingsRowDivider()
        val expanded = open == year.year
        StatLine(
            label = year.year.toString(), count = number(year.count), fraction = year.count.toFloat() / most,
            tag = "stat-year-${year.year}", trailing = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            clickLabel = stringResource(if (expanded) R.string.stats_hide_months else R.string.stats_show_months),
            onClick = { open = if (expanded) null else year.year },
        )
        if (expanded) {
            val busiest = year.months.maxOf { it.count }
            StatLine(stringResource(R.string.stats_year_all, year.year.toString()), number(year.count), null, "stat-year-all-${year.year}",
                indent = true, clickLabel = stringResource(R.string.stats_open_photos), onClick = { onFilter(year.filter) })
            year.months.forEach { month ->
                StatLine(Month.of(month.month).getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) },
                    number(month.count), month.count.toFloat() / busiest, "stat-month-${year.year}-${month.month}", indent = true,
                    clickLabel = stringResource(R.string.stats_open_photos), onClick = { onFilter(month.filter) })
            }
        }
    }
    if (undated > 0) {
        SettingsRowDivider()
        StatLine(stringResource(R.string.stats_undated), number(undated), null, "stat-undated")
    }
}

@Composable
private fun Places(
    stats: LibraryStats,
    hasLocationPermission: Boolean,
    onRequestLocation: () -> Unit,
    locale: Locale,
    number: (Int) -> String,
    onFilter: (PhotoQuery) -> Unit,
    onCountry: (String) -> Unit,
) {
    if (!hasLocationPermission) {
        // Without the permission Android hides the GPS in photos, which would read as "no GPS" here.
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)) {
            Text(stringResource(R.string.stats_location_permission), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onRequestLocation, modifier = Modifier.testTag("statistics-location-access")) { Text(stringResource(R.string.map_unlock_action)) }
        }
        return
    }
    val scanned = stats.scanned.coerceAtLeast(1)
    EntryLines(listOf(stats.withLocation), "gps", number, onFilter = onFilter, most = scanned) { stringResource(R.string.quick_with_gps) }
    SettingsRowDivider()
    EntryLines(listOf(stats.withoutLocation), "no-gps", number, onFilter = onFilter, most = scanned) { stringResource(R.string.filter_without_gps) }
    val countries = stats.countries
    if (countries == null && stats.withLocation.count > 0) {
        SettingsRowDivider()
        Text(stringResource(R.string.nav_countries), Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CountingLines()
    }
    if (!countries.isNullOrEmpty()) {
        SettingsRowDivider()
        Text("${stringResource(R.string.nav_countries)} · ${number(countries.size)}",
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        EntryLines(countries, "country", number, onEntry = { onCountry(it.key) }, clickLabel = stringResource(R.string.stats_open_country)) { entry ->
            runCatching { Locale.Builder().setRegion(entry.key).build().getDisplayCountry(locale) }.getOrNull()
                ?.takeIf { it.isNotBlank() && it != entry.key } ?: entry.key
        }
    }
}

/**
 * Three soft, slowly pulsing lines where the countries will be, shaped like the lines that follow, while they are
 * counted. Screen readers hear that they are being counted.
 */
@Composable
private fun CountingLines() {
    val label = stringResource(R.string.stats_counting_countries)
    val pulse = if (LocalAnimations.current) rememberInfiniteTransition(label = "counting countries").animateFloat(0.45f, 1f,
        infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "counting pulse").value else 0.7f
    val shade = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.fillMaxWidth().testTag("statistics-countries-counting").clearAndSetSemantics { contentDescription = label }
        .graphicsLayer { alpha = pulse }) {
        listOf(0.42f, 0.3f, 0.36f).forEachIndexed { index, width ->
            if (index > 0) SettingsRowDivider()
            Column(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(Modifier.fillMaxWidth(width).height(14.dp).clip(CircleShape).background(shade))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(shade))
            }
        }
    }
}

/**
 * A card's lines, longest first, each with a bar against the largest ([most], or the first line). Lines with a
 * filter open the library; [onEntry] handles lines that open something else.
 */
@Composable
private fun EntryLines(
    entries: List<StatEntry>,
    tag: String,
    number: (Int) -> String,
    onFilter: ((PhotoQuery) -> Unit)? = null,
    onEntry: ((StatEntry) -> Unit)? = null,
    clickLabel: String = stringResource(R.string.stats_open_photos),
    showBytes: Boolean = false,
    byBytes: Boolean = false,
    most: Int? = null,
    label: @Composable (StatEntry) -> String,
) {
    val context = LocalContext.current
    var all by rememberSaveable(tag) { mutableStateOf(false) }
    val shown = if (all || entries.size <= SHORT_LIST + 1) entries else entries.take(SHORT_LIST)
    val largest = (if (byBytes) entries.maxOfOrNull { it.bytes }?.toFloat() else (most ?: entries.maxOfOrNull { it.count })?.toFloat())
        ?.takeIf { it > 0 } ?: 1f
    shown.forEachIndexed { index, entry ->
        if (index > 0) SettingsRowDivider()
        val size = Formatter.formatShortFileSize(context, entry.bytes)
        val open: (() -> Unit)? = when {
            onEntry != null -> ({ onEntry(entry) })
            onFilter != null && entry.filter != null -> ({ onFilter(entry.filter!!) })
            else -> null
        }
        StatLine(
            label = label(entry),
            count = if (byBytes) size else number(entry.count),
            fraction = (if (byBytes) entry.bytes.toFloat() else entry.count.toFloat()) / largest,
            tag = "stat-$tag-${entry.key}",
            detail = when {
                byBytes -> pluralStringResource(R.plurals.item_count, entry.count, entry.count)
                showBytes -> size
                else -> null
            },
            clickLabel = clickLabel, onClick = open,
        )
    }
    if (entries.size > shown.size || all && entries.size > SHORT_LIST + 1) {
        SettingsRowDivider()
        TextButton(onClick = { all = !all }, modifier = Modifier.padding(horizontal = 6.dp).testTag("stat-$tag-more")) {
            Text(if (all) stringResource(R.string.stats_show_fewer) else stringResource(R.string.stats_show_all, number(entries.size)))
        }
    }
}

/** "under 200", "200–799", "3200 and higher": a range bounded as low <= value < high. */
@Composable
private fun rangeLabel(entry: StatEntry, unit: String, upper: (Double) -> String = { formatNumber(it) }): String {
    val low = entry.low
    val high = entry.high
    return when {
        low == null && high != null -> stringResource(R.string.stats_range_under, formatNumber(high) + unit)
        high == null && low != null -> stringResource(R.string.stats_range_from, formatNumber(low) + unit)
        low != null && high != null -> "${formatNumber(low)}–${upper(high)}$unit"
        else -> ""
    }
}

@Composable
private fun StatLine(
    label: String,
    count: String,
    fraction: Float?,
    tag: String,
    detail: String? = null,
    indent: Boolean = false,
    trailing: androidx.compose.ui.graphics.vector.ImageVector? = null,
    clickLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClickLabel = clickLabel, role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
            .testTag(tag)
            .heightIn(min = 52.dp)
            .padding(start = if (indent) 32.dp else 16.dp, end = if (onClick != null) 10.dp else 16.dp, top = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
                Spacer(Modifier.width(10.dp))
            }
            Text(count, style = MaterialTheme.typography.labelLarge, color = colors.primary)
            if (onClick != null) Icon(trailing ?: Icons.Outlined.ChevronRight, null, Modifier.padding(start = 4.dp).size(20.dp), tint = colors.onSurfaceVariant)
        }
        if (fraction != null) {
            // The bar only repeats the number beside it, so screen readers skip it.
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.outlineVariant).clearAndSetSemantics {}) {
                Box(Modifier.fillMaxWidth(fraction.coerceIn(.015f, 1f)).fillMaxHeight().clip(CircleShape).background(colors.primary))
            }
        }
    }
}
