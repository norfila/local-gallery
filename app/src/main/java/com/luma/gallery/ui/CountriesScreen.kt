package com.luma.gallery.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.luma.gallery.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage
import com.luma.gallery.data.CountryGroupKind
import com.luma.gallery.data.CountryPhotoGroup
import com.luma.gallery.data.CountryResolver
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoLayout
import com.luma.gallery.data.groupPhotosByCountry
import com.luma.gallery.image.rememberThumbnailRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CountriesScreen(
    photos: List<Photo>,
    hasLocationPermission: Boolean,
    onRequestLocation: () -> Unit,
    onPhotoClick: (Photo) -> Unit,
    modifier: Modifier = Modifier,
    onPhotoGroupClick: ((Photo, List<Photo>) -> Unit)? = null,
    backHandlingEnabled: Boolean = true,
    columns: Int = 3,
    layout: PhotoLayout = PhotoLayout.GRID,
    selectedUris: Set<String> = emptySet(),
    onSelectionChange: ((Set<String>) -> Unit)? = null,
    onColumnsChange: ((Int) -> Unit)? = null,
    onCoverColumnsChange: ((Int) -> Unit)? = null,
    bottomContentPadding: Dp = 24.dp,
    /** A country to open straight away, for example from the statistics page. */
    initialCountry: String? = null,
    /** How the countries are laid out, shared with folders and albums; [onArrange] opens that choice. */
    arrangement: CoverArrangement = CoverArrangement(),
    onArrange: (() -> Unit)? = null,
) {
    val context = LocalContext.current.applicationContext
    val resources = LocalResources.current
    val resolver = remember(context) { CountryResolver(context) }
    val groups by produceState<List<CountryPhotoGroup>?>(null, photos, hasLocationPermission, resources) {
        value = if (!hasLocationPermission) null else withContext(Dispatchers.Default) {
            // Country names follow the phone's language; collation keeps accented names in order.
            val collator = java.text.Collator.getInstance()
            groupPhotosByCountry(photos, resolver::resolve).map { group ->
                group.copy(title = when (group.kind) {
                    CountryGroupKind.COUNTRY -> group.key.takeIf { it.length == 2 }
                        ?.let { java.util.Locale("", it).getDisplayCountry().takeIf { name -> name.isNotBlank() && name != it } } ?: group.title
                    CountryGroupKind.NO_LOCATION -> resources.getString(R.string.countries_no_location)
                    CountryGroupKind.NOT_SCANNED -> resources.getString(R.string.countries_not_scanned)
                    CountryGroupKind.UNMATCHED -> resources.getString(R.string.countries_unmatched)
                })
            }.sortedWith(compareBy<CountryPhotoGroup> { it.kind.ordinal }.thenComparator { a, b -> collator.compare(a.title, b.title) })
                .also { resolver.saveNewPlaces() }
        }
    }
    var selectedKey by rememberSaveable { mutableStateOf(initialCountry) }
    val selected = groups?.firstOrNull { it.key == selectedKey }
    BackHandler(enabled = selected != null && backHandlingEnabled) { selectedKey = null }

    Column(modifier.fillMaxSize().testTag("countries-screen")) {
        if (selected != null && hasLocationPermission) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 18.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selectedKey = null }, modifier = Modifier.testTag("countries-back")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.countries_all))
                }
                Text(selected.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val explanation = when (selected.kind) {
                CountryGroupKind.NO_LOCATION -> stringResource(R.string.countries_no_location_message)
                CountryGroupKind.NOT_SCANNED -> stringResource(R.string.countries_not_scanned_message)
                CountryGroupKind.UNMATCHED -> stringResource(R.string.countries_unmatched_message)
                CountryGroupKind.COUNTRY -> null
            }
            if (explanation != null) Text(explanation, Modifier.padding(horizontal = 22.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val openPhoto: (Photo) -> Unit = { photo ->
                onPhotoGroupClick?.invoke(photo, selected.photos) ?: onPhotoClick(photo)
            }
            PhotoGrid(selected.photos, selectedUris, openPhoto, { photo ->
                onSelectionChange?.invoke(if (photo.uri in selectedUris) selectedUris - photo.uri else selectedUris + photo.uri) ?: openPhoto(photo)
            }, Modifier.weight(1f), columns = columns, layout = layout, onSelectionChange = onSelectionChange,
                onColumnsChange = onColumnsChange, bottomContentPadding = bottomContentPadding)
        } else {
            Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.nav_countries), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    if (onArrange != null && hasLocationPermission && !groups.isNullOrEmpty()) IconButton(onClick = onArrange,
                        modifier = Modifier.offset(x = 12.dp).testTag("countries-arrangement-button")) {
                        Icon(Icons.Outlined.DashboardCustomize, stringResource(R.string.folder_arrangement_title), Modifier.size(19.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            when {
                !hasLocationPermission -> EmptyState(
                    Icons.Outlined.Public,
                    stringResource(R.string.map_unlock_action),
                    stringResource(R.string.countries_permission_message),
                    stringResource(R.string.map_unlock_action),
                    onRequestLocation,
                )
                groups == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.testTag("countries-loading"))
                }
                photos.isEmpty() -> EmptyState(Icons.Outlined.Public, stringResource(R.string.countries_empty_title), stringResource(R.string.countries_empty_message))
                else -> {
                    CoverCollection(groups.orEmpty(), key = { it.key }, arrangement, stringResource(R.string.nav_countries),
                        entry = { group ->
                            CoverEntry("country-${group.key}", group.title, group.photos.first(), group.photos.size,
                                pluralStringResource(R.plurals.item_count, group.photos.size, group.photos.size), countTag = "country-count-${group.key}")
                        },
                        onOpen = { selectedKey = it.key }, modifier = Modifier.weight(1f), testTag = "countries-grid", top = 12.dp,
                        bottomContentPadding = bottomContentPadding, onColumnsChange = onCoverColumnsChange)
                }
            }
        }
    }
}


