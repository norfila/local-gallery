package com.luma.gallery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.luma.gallery.R
import com.luma.gallery.data.Album
import com.luma.gallery.data.Photo
import com.luma.gallery.image.rememberThumbnailRequest

/** A folder on the linked folders page: what it holds with its subfolders, its newest photo, and its subfolders. */
internal data class FolderNode(val key: String, val name: String, val count: Int, val cover: Photo?, val children: List<FolderNode>) {
    fun all(): List<FolderNode> = listOf(this) + children.flatMap { it.all() }
}

/** The last part of a folder's path, which is what people call it. */
internal fun folderName(key: String): String = key.substringAfter(':').trim('/').substringAfterLast('/')

/**
 * The folders that hold [photos] as a tree, biggest first. A folder in between with no photos of its own and a
 * single subfolder is left out, so a chain like Android › media › com.whatsapp › … shows as its last folder;
 * a [linked] folder always shows, so it can be unlinked even when its photos are gone.
 */
internal fun folderTree(photos: List<Photo>, linked: Set<String>): List<FolderNode> {
    val own = photos.groupBy { it.folderKey }
    // The library is newest first, so each folder's first photo and its place tell which folder has the newest.
    val firstAt = HashMap<String, Int>()
    photos.forEachIndexed { index, photo -> firstAt.putIfAbsent(photo.folderKey, index) }
    val options = (own.keys.flatMap(::folderAndParents) + linked)
        .filter { it.substringAfter(':').trim('/').isNotBlank() }.toSet()
    fun parentOf(key: String) = options.filter { it != key && it.endsWith('/') && key.startsWith(it) }.maxByOrNull { it.length }
    val childrenOf = options.groupBy(::parentOf)
    val order = compareByDescending<FolderNode> { it.count }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    fun build(key: String): List<FolderNode> {
        val children = childrenOf[key].orEmpty().flatMap(::build)
        val ownPhotos = own[key].orEmpty()
        if (ownPhotos.isEmpty() && key !in linked && children.size <= 1) return children
        val holding = own.keys.filter { it == key || key.endsWith('/') && it.startsWith(key) }
        val cover = holding.minByOrNull { firstAt.getValue(it) }?.let { own.getValue(it).first() }
        return listOf(FolderNode(key, ownPhotos.firstOrNull()?.folder ?: folderName(key), holding.sumOf { own.getValue(it).size }, cover,
            children.sortedWith(order)))
    }
    return childrenOf[null].orEmpty().flatMap(::build).sortedWith(order)
}

/** Include useful ancestors without offering a storage volume or a legacy mount root. */
internal fun folderAndParents(key: String): List<String> {
    val separator = key.indexOf(':')
    if (separator <= 0 || !key.endsWith('/')) return listOf(key)
    val volume = key.substring(0, separator)
    val path = key.substring(separator + 1).trimEnd('/')
    val segments = path.split('/').filter { it.isNotBlank() }
    if (segments.isEmpty()) return emptyList()
    if (segments.first() == "bucket") return listOf(key)
    val legacy = path.startsWith('/')
    val storageRootSize = if (!legacy) 0 else when {
        segments.take(2) == listOf("storage", "emulated") -> 3
        segments.first() == "storage" -> 2
        segments.first() == "sdcard" -> 1
        else -> segments.indexOfFirst { it.equals("DCIM", true) || it.equals("Pictures", true) }
            .takeIf { it >= 0 } ?: (segments.size - 1)
    }
    if (legacy && segments.size <= storageRootSize) return emptyList()
    val firstFolderSize = (storageRootSize + 1).coerceAtMost(segments.size)
    return (firstFolderSize..segments.size).map { count ->
        "$volume:${if (legacy) "/" else ""}${segments.take(count).joinToString("/")}/"
    }
}

/** The linked folder above [key] that already brings it into the album, if any. */
private fun linkedAbove(key: String, linked: Set<String>): String? =
    linked.filter { it != key && it.endsWith('/') && key.startsWith(it) }.maxByOrNull { it.length }

/**
 * The folders linked to an album, on a page of their own: every folder with photos, with its newest photo and how
 * many it holds, subfolders inside their folder. A tap links or unlinks a folder at once. A linked folder brings its
 * subfolders, which then show ticked through it; links to them are no longer needed and are dropped.
 */
@Composable
internal fun LinkedFoldersPage(album: Album, photos: List<Photo>, onLinksChange: (Set<String>) -> Unit, onClose: () -> Unit) {
    // The page keeps its own copy, so a tap shows at once while the album is saved.
    var keys by remember(album.id) { mutableStateOf(album.folderKeys) }
    val tree = remember(photos, keys) { folderTree(photos, keys) }
    val everyFolder = remember(tree) { tree.flatMap { it.all() } }
    // Folders that hold a linked folder start open, so its tick is in view.
    var open by remember(album.id) {
        mutableStateOf<Set<String>>(everyFolder.filter { node -> node.children.any { child -> child.all().any { it.key in keys } } }.mapTo(hashSetOf()) { it.key })
    }
    var query by rememberSaveable(album.id) { mutableStateOf("") }
    val rows = remember(tree, open, query) {
        if (query.isNotBlank()) everyFolder.filter { it.name.contains(query.trim(), ignoreCase = true) }.map { it to 0 }
        else buildList { fun add(node: FolderNode, level: Int) { add(node to level); if (node.key in open) node.children.forEach { add(it, level + 1) } }; tree.forEach { add(it, 0) } }
    }

    fun toggle(node: FolderNode) {
        keys = if (node.key in keys) keys - node.key
            else keys.filterNot { linkedAbove(it, setOf(node.key)) != null }.toSet() + node.key
        if (node.key in keys && node.children.isNotEmpty()) open = open + node.key
        onLinksChange(keys)
    }

    DestinationPage(stringResource(R.string.album_linked_folders), "linked-folders-page", onClose, back = true) {
        Text(stringResource(R.string.album_linked_folders_message), Modifier.padding(start = 22.dp, end = 22.dp, top = 2.dp, bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // A few folders fit on the page at once; the search helps once a phone has many.
        if (everyFolder.size > 8) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("linked-folders-search"),
            placeholder = { Text(stringResource(R.string.linked_folders_search)) }, singleLine = true, shape = RoundedCornerShape(24.dp),
            leadingIcon = { Icon(Icons.Outlined.Search, null) })
        if (everyFolder.isEmpty()) Text(stringResource(R.string.album_no_folders), Modifier.padding(22.dp), style = MaterialTheme.typography.bodyLarge)
        else if (rows.isEmpty()) Text(stringResource(R.string.linked_folders_none_found), Modifier.padding(22.dp), style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 24.dp)) {
            items(rows, key = { it.first.key }) { (node, level) ->
                val above = linkedAbove(node.key, keys)
                LinkedFolderRow(node, level, searching = query.isNotBlank(), ticked = node.key in keys || above != null, through = above?.let(::folderName),
                    holding = if (node.key in keys || above != null) emptyList() else node.all().drop(1).filter { it.key in keys }.map { it.name },
                    open = node.key in open, onOpen = { open = if (node.key in open) open - node.key else open + node.key }, onToggle = { toggle(node) })
            }
        }
    }
}

@Composable
private fun LinkedFolderRow(node: FolderNode, level: Int, searching: Boolean, ticked: Boolean, through: String?, holding: List<String>,
    open: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val count = pluralStringResource(R.plurals.photo_count, node.count, node.count)
    val volume = node.key.substringBefore(':')
    val detail = when {
        searching -> node.key.substringAfter(':').trimEnd('/').let { if (volume == "external_primary") stringResource(R.string.storage_internal_path, it) else "$volume · $it" }
        through != null -> stringResource(R.string.linked_folder_through, count, through)
        holding.isNotEmpty() -> stringResource(R.string.linked_folder_holding, count, holding.joinToString())
        else -> count
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = (level * 28).dp), verticalAlignment = Alignment.CenterVertically) {
        if (node.children.isNotEmpty() && !searching) IconButton(onClick = onOpen, Modifier.size(40.dp, 48.dp)) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                stringResource(if (open) R.string.linked_folders_hide_subfolders else R.string.linked_folders_show_subfolders, node.name),
                Modifier.rotate(if (open) 90f else 0f), tint = colors.onSurfaceVariant)
        } else Spacer(Modifier.width(40.dp))
        // A folder that comes in through the one above it can only be unlinked there.
        Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
            .toggleable(ticked, enabled = through == null, role = Role.Checkbox) { onToggle() }
            .alpha(if (through != null) .6f else 1f).padding(start = 2.dp, end = 6.dp, top = 6.dp, bottom = 6.dp).testTag("linked-folder-${node.key}"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
                if (node.cover != null) AsyncImage(rememberThumbnailRequest(node.cover), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Outlined.FolderOpen, null, tint = colors.primary, modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(node.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(28.dp).clip(CircleShape)
                .then(if (ticked) Modifier.background(colors.primary) else Modifier.border(2.dp, colors.outline, CircleShape)),
                contentAlignment = Alignment.Center) {
                if (ticked) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = colors.onPrimary)
                else Icon(Icons.Outlined.Add, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
}
