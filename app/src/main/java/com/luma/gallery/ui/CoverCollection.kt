package com.luma.gallery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.luma.gallery.R
import com.luma.gallery.data.Photo
import com.luma.gallery.data.PhotoLayout
import com.luma.gallery.image.rememberCoverRequest
import com.luma.gallery.image.rememberThumbnailRequest
import java.text.NumberFormat

/** How folders, albums and countries are shown: one arrangement for the three pages. */
@Immutable
internal data class CoverArrangement(
    val columns: Int = 2,
    val layout: PhotoLayout = PhotoLayout.GRID,
    val roundedCorners: Boolean = true,
    val showCounts: Boolean = true,
) {
    val list get() = layout == PhotoLayout.LIST
    val perRow get() = if (list) 1 else columns.coerceIn(1, 6)
    val compact get() = perRow >= 4
}

/**
 * One folder, album or country: its cover ([cover] null shows [emptyIcon]), its name, the number under the name in the
 * grid and [countWords] in the list.
 */
internal class CoverEntry(
    val tag: String,
    val name: String,
    val cover: Photo?,
    val count: Int,
    val countWords: String,
    val countTag: String? = null,
    val emptyIcon: ImageVector = Icons.Outlined.FolderOpen,
)

/**
 * Folders, albums or countries as square covers with the name and number under them, or as a list. Nothing lies on the
 * covers and the gaps are narrow, so the pictures stay as large as possible.
 */
@Composable
internal fun <T> CoverCollection(
    items: List<T>,
    key: (T) -> Any,
    arrangement: CoverArrangement,
    pageName: String,
    entry: @Composable (T) -> CoverEntry,
    onOpen: (T) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
    top: Dp = 16.dp,
    bottomContentPadding: Dp = 114.dp,
) {
    val description = if (arrangement.list) stringResource(R.string.layout_list)
        else stringResource(R.string.grid_state, pageName, pluralStringResource(R.plurals.column_count, arrangement.perRow, arrangement.perRow))
    val shape = coverShape(arrangement)
    LazyVerticalGrid(columns = GridCells.Fixed(arrangement.perRow), modifier = modifier.fillMaxSize().testTag(testTag)
        .semantics { stateDescription = description },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (arrangement.list) top / 2 else top, bottom = bottomContentPadding),
        horizontalArrangement = Arrangement.spacedBy(if (arrangement.compact) 4.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (arrangement.list) 2.dp else if (arrangement.compact) 12.dp else 14.dp)) {
        items(items, key = key) { item ->
            val shown = entry(item)
            if (arrangement.list) CoverRow(shown, shape, arrangement.showCounts) { onOpen(item) }
            else CoverTile(shown, shape, arrangement.compact, arrangement.showCounts) { onOpen(item) }
        }
    }
}

internal fun coverShape(arrangement: CoverArrangement): Shape =
    if (arrangement.roundedCorners) RoundedCornerShape(if (arrangement.list || arrangement.compact) 10.dp else 16.dp) else RectangleShape

/** A square cover, the name on one line and, with [showCount], the number of items in grey under it. */
@Composable
internal fun CoverTile(entry: CoverEntry, shape: Shape, compact: Boolean, showCount: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(if (compact) 10.dp else 16.dp)).clickable(onClick = onClick).testTag(entry.tag).padding(bottom = 4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            if (entry.cover != null) AsyncImage(rememberCoverRequest(entry.cover), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(entry.emptyIcon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(if (compact) 28.dp else 45.dp))
        }
        Text(entry.name, Modifier.padding(horizontal = 2.dp).padding(top = 7.dp),
            style = if (compact) MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp) else MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (showCount) Text(NumberFormat.getIntegerInstance().format(entry.count),
            Modifier.padding(horizontal = 2.dp).then(if (entry.countTag != null) Modifier.testTag(entry.countTag) else Modifier),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = if (compact) 11.sp else 13.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** A small cover, the name and, with [showCount], how many items, in a list. */
@Composable
internal fun CoverRow(entry: CoverEntry, shape: Shape, showCount: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).testTag(entry.tag).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(56.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            if (entry.cover != null) AsyncImage(rememberThumbnailRequest(entry.cover), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(entry.emptyIcon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showCount) Text(entry.countWords, (if (entry.countTag != null) Modifier.testTag(entry.countTag) else Modifier),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
