@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.luma.gallery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luma.gallery.R
import com.luma.gallery.data.*
import com.luma.gallery.widget.AlbumWidgetSize

/** The same preview and controls as Settings / Photos, available from the library header. */
@Composable
internal fun PhotoLayoutDialog(
    open: Boolean,
    columns: Int,
    layout: PhotoLayout,
    roundedCorners: Boolean,
    onColumns: (Int) -> Unit,
    onLayout: (PhotoLayout) -> Unit,
    onRoundedCorners: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    // Every row stays in every layout, so the window keeps its size and the layout buttons stay under the finger while
    // comparing. Pinching changes columns, so the list gets a tip of its own.
    ArrangementSheet(open, R.string.arrangement_title, "photo-layout-sheet", onDismiss,
        hint = if (layout == PhotoLayout.LIST) R.string.arrangement_hint_list else R.string.arrangement_hint,
        preview = { PhotoArrangementPreview(columns, layout, roundedCorners, Modifier.padding(14.dp)) }) {
        LayoutChoiceRow(layout, onLayout, PhotoLayout.entries)
        HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
        ColumnChoiceRow(stringResource(R.string.settings_photos_per_row), columns, "columns-choice", onColumns, enabled = layout != PhotoLayout.LIST)
        HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow(stringResource(R.string.settings_rounded_corners), Icons.Outlined.RoundedCorner, roundedCorners,
            "arrangement-rounded-corners", onRoundedCorners)
    }
}

/**
 * One arrangement for folders, albums and countries, opened from any of the three: grid or list, how many per row,
 * corner style and whether the number of items shows (Masonry has no meaning for covers).
 */
@Composable
internal fun FolderLayoutDialog(
    open: Boolean,
    arrangement: CoverArrangement,
    onColumns: (Int) -> Unit,
    onLayout: (PhotoLayout) -> Unit,
    onRoundedCorners: (Boolean) -> Unit,
    onShowCounts: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val (columns, layout, roundedCorners, showCounts) = arrangement
    ArrangementSheet(open, R.string.folder_arrangement_title, "folder-layout-sheet", onDismiss, hint = null,
        preview = { FolderArrangementPreview(columns, layout, roundedCorners, Modifier.padding(14.dp), showCounts) }) {
        FolderArrangementControls(columns, layout, roundedCorners, showCounts, onColumns, onLayout, onRoundedCorners, onShowCounts)
    }
}

@Composable
internal fun FolderArrangementControls(
    columns: Int,
    layout: PhotoLayout,
    roundedCorners: Boolean,
    showCounts: Boolean,
    onColumns: (Int) -> Unit,
    onLayout: (PhotoLayout) -> Unit,
    onRoundedCorners: (Boolean) -> Unit,
    onShowCounts: (Boolean) -> Unit,
) {
    LayoutChoiceRow(layout, onLayout, PhotoLayout.folderChoices, tagPrefix = "folder-layout")
    // Kept, greyed, in the list, so the window keeps its size (see PhotoLayoutDialog).
    HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
    ColumnChoiceRow(stringResource(R.string.settings_folders_per_row), columns, "folder-columns-choice", onColumns, Icons.Outlined.GridView,
        enabled = layout != PhotoLayout.LIST)
    HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
    SwitchRow(stringResource(R.string.settings_rounded_folder_corners), Icons.Outlined.RoundedCorner, roundedCorners,
        "rounded-folder-corners", onRoundedCorners)
    HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
    SwitchRow(stringResource(R.string.settings_show_counts), Icons.Outlined.Numbers, showCounts, "show-cover-counts", onShowCounts)
}

@Composable
private fun ArrangementSheet(open: Boolean, title: Int, tag: String, onDismiss: () -> Unit, hint: Int?, preview: @Composable () -> Unit, controls: @Composable ColumnScope.() -> Unit) {
    GallerySheet(open, onDismiss, Modifier.testTag(tag)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceVariant) { preview() }
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceVariant) { Column(content = controls) }
            if (hint != null) Text(stringResource(hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

private fun PhotoLayout.icon(): ImageVector = when (this) {
    PhotoLayout.GRID -> Icons.Outlined.GridView
    PhotoLayout.MASONRY -> Icons.Outlined.Dashboard
    PhotoLayout.LIST -> Icons.AutoMirrored.Outlined.ViewList
}

/** Layout options as a full-width segmented choice with icons. */
@Composable
internal fun LayoutChoiceRow(layout: PhotoLayout, onLayout: (PhotoLayout) -> Unit, options: List<PhotoLayout> = PhotoLayout.entries,
    tagPrefix: String = "settings-layout") {
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.Dashboard, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.settings_layout), style = MaterialTheme.typography.bodyMedium)
        }
        Row(Modifier.fillMaxWidth().padding(start = 29.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
            .padding(3.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEach { option ->
                val chosen = layout == option
                val color = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                Row(Modifier.weight(1f).clip(CircleShape).background(if (chosen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .selectable(chosen, role = Role.RadioButton, onClick = { onLayout(option) })
                    .testTag("$tagPrefix-${option.name.lowercase()}").heightIn(min = 40.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
                    Icon(option.icon(), null, Modifier.size(16.dp), tint = color)
                    Text(stringResource(option.labelRes), color = color, style = MaterialTheme.typography.bodySmall, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

/**
 * One tap per column count, instead of a dropdown. Not [enabled] (the list, one per row), it stays greyed and marks 1;
 * the chosen count comes back with grid or masonry.
 */
@Composable
internal fun ColumnChoiceRow(label: String, columns: Int, tag: String, onColumns: (Int) -> Unit, icon: ImageVector = Icons.Outlined.ViewColumn,
    enabled: Boolean = true) {
    Column(Modifier.fillMaxWidth().alpha(if (enabled) 1f else .45f).padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(if (enabled) pluralStringResource(R.plurals.per_row, columns, columns) else stringResource(R.string.list_one_per_row),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().padding(start = 29.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..6).forEach { count ->
                val chosen = count == if (enabled) columns else 1
                val description = pluralStringResource(R.plurals.per_row, count, count)
                Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(CircleShape)
                    .background(if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                    .selectable(chosen, enabled = enabled, role = Role.RadioButton, onClick = { onColumns(count) })
                    .semantics { contentDescription = description }
                    .testTag("$tag-$count"), contentAlignment = Alignment.Center) {
                    Text("$count", style = MaterialTheme.typography.labelLarge,
                        color = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun SwitchRow(label: String, icon: ImageVector, checked: Boolean, tag: String, onChange: (Boolean) -> Unit, subtitle: String? = null,
                       enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().testTag(tag).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        // A switch that cannot be used now is greyed out with its words, as the actions below are.
        val alpha = if (enabled) 1f else .45f
        Icon(icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)) }
        }
        Switch(checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.size(width = 52.dp, height = 32.dp),
            colors = SwitchDefaults.colors(
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .48f),
                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
            ))
    }
}

@Composable
private fun SettingsAction(title: String, subtitle: String?, icon: ImageVector, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(title, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .45f)) },
        supportingContent = subtitle?.let { { Text(it) } }, leadingContent = { Icon(icon, null, tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick))
}

/** What can be done with [album], open while there is one; each action gets the album the sheet shows. */
@Composable
internal fun AlbumOptionsSheet(album: Album?, onDismiss: () -> Unit, onRename: (Album) -> Unit, onCover: (Album) -> Unit,
    onFolders: (Album) -> Unit, onWidget: (Album) -> Unit, onDelete: (Album) -> Unit) {
    GallerySheet(album, onDismiss) { album ->
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.album_settings_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            SettingsAction(stringResource(R.string.album_rename), null, Icons.Outlined.Edit, onClick = { onRename(album) })
            SettingsAction(stringResource(R.string.album_choose_thumbnail), null, Icons.Outlined.Image, onClick = { onCover(album) })
            SettingsAction(stringResource(R.string.album_linked_folders),
                if (album.folderKeys.isEmpty()) stringResource(R.string.linked_folders_none) else album.folderKeys.map(::folderName).sorted().joinToString(),
                Icons.Outlined.FolderOpen, onClick = { onFolders(album) })
            SettingsAction(stringResource(R.string.album_add_widget), stringResource(R.string.album_add_widget_subtitle), Icons.Outlined.Widgets, onClick = { onWidget(album) })
            SettingsAction(stringResource(R.string.album_delete), stringResource(R.string.album_delete_subtitle), Icons.Outlined.DeleteOutline, destructive = true, onClick = { onDelete(album) })
        }
    }
}

@Composable
internal fun WidgetSizeDialog(onDismiss: () -> Unit, onChoose: (AlbumWidgetSize) -> Unit) {
    GalleryAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.widget_size_title)) }, containerColor = MaterialTheme.colorScheme.surface,
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.widget_size_message))
            WidgetSizeShapes(onChoose)
        } }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } })
}

/**
 * The sizes a widget can start with, each drawn as the shape it takes on the home screen and saying its size: one
 * square, two wide, two high, two by two. Together they fill three by three squares. A tap chooses one.
 */
@Composable
private fun WidgetSizeShapes(onChoose: (AlbumWidgetSize) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val gap = 10.dp
        val square = ((maxWidth - gap * 2) / 3).coerceAtMost(72.dp)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            AlbumWidgetSize.entries.chunked(2).forEach { sizes -> Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                sizes.forEach { size ->
                    Box(Modifier.size(square * size.columns + gap * (size.columns - 1), square * size.rows + gap * (size.rows - 1))
                        .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.secondaryContainer)
                        .clickable(role = Role.Button) { onChoose(size) }.testTag("widget-size-${size.columns}x${size.rows}"),
                        contentAlignment = Alignment.Center) {
                        Text(size.label, color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelLarge)
                    }
                }
            } }
        }
    }
}
