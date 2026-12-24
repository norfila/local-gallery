package com.luma.gallery.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.luma.gallery.R
import com.luma.gallery.data.Album
import com.luma.gallery.data.Photo

/**
 * A full page for choosing where selected items go. It looks like the Albums or Folders page, with covers to
 * recognise a destination by, but it is only a picker: the cross (or Back) returns to where the user was.
 */
@Composable
internal fun DestinationPage(title: String, tag: String, onClose: () -> Unit, closeEnabled: Boolean = true, back: Boolean = false,
    content: @Composable ColumnScope.() -> Unit) {
    val dark = LocalGalleryDarkTheme.current
    // A page you go back from is one of the app's own pages, so it slides up and down as the bin and Settings do.
    GalleryDialog(onDismissRequest = { if (closeEnabled) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        slideUp = back) {
        // The page paints behind the system bars like the rest of the app, so their icons follow its appearance.
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
        Surface(Modifier.fillMaxSize().testTag(tag), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, enabled = closeEnabled) {
                        // A page where changes apply at once goes back, as Settings does; a picker is closed.
                        if (back) Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back))
                        else Icon(Icons.Outlined.Close, stringResource(R.string.action_cancel))
                    }
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                content()
            }
        }
    }
}

/** The first tile or row of a destination page: make a new album or folder for the items instead of picking one. */
@Composable
internal fun NewDestination(label: String, arrangement: CoverArrangement, shape: Shape, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    if (arrangement.list) NewDestinationRow(label, shape, modifier, enabled, onClick)
    else NewDestinationTile(label, shape, modifier, arrangement.compact, enabled, onClick)
}

/** As [CoverTile]. */
@Composable
private fun NewDestinationTile(label: String, shape: Shape, modifier: Modifier, compact: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.clip(RoundedCornerShape(if (compact) 10.dp else 16.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(bottom = 4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).border(1.5.dp, colors.outlineVariant, shape), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Add, null, Modifier.size(if (compact) 26.dp else 34.dp), tint = colors.primary)
        }
        Text(label, Modifier.padding(horizontal = 2.dp).padding(top = 7.dp),
            style = if (compact) MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp) else MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
            color = colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** As [CoverRow]. */
@Composable
private fun NewDestinationRow(label: String, shape: Shape, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(56.dp).border(1.5.dp, colors.outlineVariant, shape), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Add, null, Modifier.size(24.dp), tint = colors.primary)
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Adding to an album only links the photos, so a tap on an album does it at once. Albums look as on the Albums page. */
@Composable
internal fun AlbumDestinationPage(albums: List<Album>, photos: List<Photo>, count: Int, arrangement: CoverArrangement,
    onColumnsChange: (Int) -> Unit, onChoose: (Album) -> Unit, onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    DestinationPage(pluralStringResource(R.plurals.album_add_count, count, count), "album-destination-page", onDismiss) {
        Text(stringResource(R.string.album_destination_hint), Modifier.padding(start = 22.dp, end = 22.dp, bottom = 4.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CoverCollection(albums, key = { it.id }, arrangement, stringResource(R.string.nav_albums),
            entry = { album -> albumEntry(album, photos, tag = "album-destination-${album.id}") }, onOpen = onChoose, modifier = Modifier.weight(1f),
            testTag = "album-destination-grid", top = 14.dp, bottomContentPadding = 24.dp, picking = true, onColumnsChange = onColumnsChange,
            first = { shape -> NewDestination(stringResource(R.string.album_create_new), arrangement, shape, Modifier.testTag("album-destination-new")) { creating = true } })
    }
    if (creating) AlbumNameDialog(stringResource(R.string.album_new_title), stringResource(R.string.album_create_and_add),
        onDismiss = { creating = false }, onSave = onCreate)
}
