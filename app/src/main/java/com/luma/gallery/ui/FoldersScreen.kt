package com.luma.gallery.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.luma.gallery.R
import com.luma.gallery.data.Photo

/** Folders as cover tiles or as a table; the storage path is shown inside a folder (info button). */
@Composable
internal fun FoldersScreen(
    photos: List<Photo>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    arrangement: CoverArrangement = CoverArrangement(),
    bottomContentPadding: Dp = 114.dp,
    onColumnsChange: ((Int) -> Unit)? = null,
) {
    val folders = remember(photos) { photos.groupBy { it.folderKey }.entries.sortedBy { it.value.first().folder.lowercase() } }
    CoverCollection(folders, key = { it.key }, arrangement, stringResource(R.string.view_folders),
        entry = { (key, contents) ->
            CoverEntry("folder-$key", contents.first().folder, contents.first(), contents.size,
                pluralStringResource(R.plurals.item_count, contents.size, contents.size), countTag = "folder-count-$key")
        },
        onOpen = { onOpen(it.key) }, modifier = modifier, testTag = "folder-grid", bottomContentPadding = bottomContentPadding,
        onColumnsChange = onColumnsChange)
}
