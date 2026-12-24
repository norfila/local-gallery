package com.luma.gallery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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

    /** The space between the covers of a row. */
    val gap get() = if (compact) 4.dp else 8.dp

    /** The rounding of their corners. */
    val corner get() = if (!roundedCorners) 0.dp else if (list || compact) 10.dp else 16.dp
}

/**
 * One folder, album or country: its cover ([cover] null shows [emptyIcon]), its name, the number under the name in the
 * grid and [countWords] in the list, and [detail] in small print below, for names that repeat. [count] null shows none.
 * With [ticked], a tap ticks it instead of opening it; a [locked] one takes no tick and is shown pale.
 */
internal class CoverEntry(
    val tag: String,
    val name: String,
    val cover: Photo?,
    val count: Int?,
    val countWords: String,
    val countTag: String? = null,
    val detail: String? = null,
    val emptyIcon: ImageVector = Icons.Outlined.FolderOpen,
    val ticked: Boolean? = null,
    val locked: Boolean = false,
)

private fun Modifier.onTap(entry: CoverEntry, enabled: Boolean, onClick: () -> Unit): Modifier =
    if (entry.ticked == null) clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    else toggleable(entry.ticked, enabled = enabled && !entry.locked, role = Role.Checkbox) { onClick() }.alpha(if (entry.locked) .5f else 1f)

/**
 * Folders, albums or countries as square covers with the name and number under them, or as a list. Nothing lies on the
 * covers and the gaps are narrow, so the pictures stay as large as possible. With [first], a tile or row of its own
 * comes before them. [picking] is for choosing one of them: a tap does something at once, so no row has the arrow of
 * one that opens. While not [enabled], they take no taps. In the grid, two fingers change how many are in a row
 * through [onColumnsChange], as with photos.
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
    enabled: Boolean = true,
    picking: Boolean = false,
    onColumnsChange: ((Int) -> Unit)? = null,
    first: (@Composable (Shape) -> Unit)? = null,
) {
    val resizing = rememberListResizing(GridLists)
    fun with(count: Int) = if (arrangement.list) arrangement else arrangement.copy(columns = count)
    ResizedLists(resizing, arrangement.perRow, onColumnsChange.takeUnless { arrangement.list }, CoverSideMargin, { with(it).gap }, { with(it).corner },
        modifier.fillMaxSize(), squarePictures = true, mayHold = { it != FirstKey },
        held = { held, count ->
            // The cover between two fingers, drawn above the lists while they resize the covers.
            items.firstOrNull { key(it) == held }?.let { CoverTile(entry(it), coverShape(with(count)), with(count).compact, arrangement.showCounts) { } }
        }) { state, count, listModifier ->
        val arranged = with(count)
        val description = if (arranged.list) stringResource(R.string.layout_list)
            else stringResource(R.string.grid_state, pageName, pluralStringResource(R.plurals.column_count, count, count))
        val shape = coverShape(arranged)
        LazyVerticalGrid(columns = GridCells.Fixed(count), state = state, modifier = listModifier.testTag(testTag).semantics { stateDescription = description },
            contentPadding = PaddingValues(start = CoverSideMargin, end = CoverSideMargin, top = if (arranged.list) top / 2 else top, bottom = bottomContentPadding),
            horizontalArrangement = Arrangement.spacedBy(arranged.gap),
            verticalArrangement = Arrangement.spacedBy(if (arranged.list) 2.dp else if (arranged.compact) 12.dp else 14.dp)) {
            if (first != null) item(key = FirstKey) { first(shape) }
            items(items, key = key) { item ->
                val shown = entry(item)
                if (arranged.list) CoverRow(shown, shape, arranged.showCounts, enabled = enabled, arrow = !picking) { onOpen(item) }
                else CoverTile(shown, shape, arranged.compact, arranged.showCounts, Modifier.leavesPlaceTo(resizing, key(item)), enabled = enabled) { onOpen(item) }
            }
        }
    }
}

/** The key of the tile of its own that can come before the covers. */
private const val FirstKey = "first"

/** The margin left and right of the covers. */
private val CoverSideMargin = 16.dp

internal fun coverShape(arrangement: CoverArrangement): Shape =
    if (arrangement.roundedCorners) RoundedCornerShape(arrangement.corner) else RectangleShape

/** A square cover, the name on one line and, with [showCount], the number of items in grey under it. */
@Composable
internal fun CoverTile(entry: CoverEntry, shape: Shape, compact: Boolean, showCount: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true,
    onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(if (compact) 10.dp else 16.dp)).onTap(entry, enabled, onClick).testTag(entry.tag).padding(bottom = 4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (entry.ticked == true) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier), contentAlignment = Alignment.Center) {
            if (entry.cover != null) AsyncImage(rememberCoverRequest(entry.cover), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(entry.emptyIcon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(if (compact) 28.dp else 45.dp))
            if (entry.ticked != null && !entry.locked) TickMark(entry.ticked, Modifier.align(Alignment.TopEnd).padding(if (compact) 5.dp else 8.dp),
                size = if (compact) 20.dp else 28.dp)
        }
        Text(entry.name, Modifier.padding(horizontal = 2.dp).padding(top = 7.dp),
            style = if (compact) MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp) else MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (showCount && entry.count != null) Text(NumberFormat.getIntegerInstance().format(entry.count),
            Modifier.padding(horizontal = 2.dp).then(if (entry.countTag != null) Modifier.testTag(entry.countTag) else Modifier),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = if (compact) 11.sp else 13.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        if (entry.detail != null) Text(entry.detail, Modifier.padding(horizontal = 2.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = if (compact) 11.sp else 12.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A small cover, the name and, with [showCount], how many items, in a list. */
@Composable
internal fun CoverRow(entry: CoverEntry, shape: Shape, showCount: Boolean, enabled: Boolean = true, arrow: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).onTap(entry, enabled, onClick).testTag(entry.tag).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(56.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            if (entry.cover != null) AsyncImage(rememberThumbnailRequest(entry.cover), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(entry.emptyIcon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showCount && entry.count != null) Text(entry.countWords, (if (entry.countTag != null) Modifier.testTag(entry.countTag) else Modifier),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (entry.detail != null) Text(entry.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (entry.ticked != null && !entry.locked) TickMark(entry.ticked)
        else if (arrow) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
