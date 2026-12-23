@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.luma.gallery.ui

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import com.luma.gallery.data.PhotoFavorites
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.luma.gallery.BuildConfig
import com.luma.gallery.GalleryViewModel
import com.luma.gallery.R
import com.luma.gallery.data.AllFilesAccess
import com.luma.gallery.data.AppLanguage
import com.luma.gallery.data.MediaManagement
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.platform.LocalUriHandler
import com.luma.gallery.data.NavigationItem
import com.luma.gallery.data.NavigationSize
import com.luma.gallery.data.StartPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SettingsInfo(val titleRes: Int) { ABOUT(R.string.settings_about), MEDIA(R.string.settings_media_access) }

/** The app's public source code (GPL-3.0-or-later). */
private const val SOURCE_CODE_URL = "https://github.com/norfila/local-gallery"

@Composable
internal fun GallerySettingsPage(
    model: GalleryViewModel,
    fullAccess: Boolean,
    photoAccess: Boolean,
    location: Boolean,
    allFilesAccess: Boolean,
    onScan: () -> Unit,
    onPhotos: () -> Unit,
    onLocation: () -> Unit,
    isOpen: () -> Boolean,
    onDismiss: () -> Unit,
) {
    // Its own notes, shown on the page. The library's notes show above every page by themselves, so sharing theirs
    // would show each note twice.
    val snackbar = remember { SnackbarHostState() }
    var info by rememberSaveable { mutableStateOf<SettingsInfo?>(null) }
    var privacyOpen by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val websiteUrl = stringResource(R.string.website_url)
    val noBrowser = stringResource(R.string.link_open_unavailable)
    // A phone without a browser has nothing to open the link with; say so instead of failing silently.
    fun openLink(url: String) {
        runCatching { uriHandler.openUri(url) }.onFailure { scope.launch { snackbar.showNote(noBrowser, icon = NoteIcons.Problem) } }
    }
    GalleryDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        slideUp = true, returnsAfterRestart = isOpen) {
        val view = LocalView.current
        val dark = LocalGalleryDarkTheme.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
        Surface(Modifier.fillMaxSize().testTag("settings-page"), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 560.dp).fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back)) }
                        Text(stringResource(R.string.nav_settings), Modifier.padding(start = 3.dp), style = MaterialTheme.typography.titleLarge)
                    }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 20.dp)) {
                        SettingsSection(stringResource(R.string.settings_section_general)) {
                            // Read whenever Settings is built: choosing a language rebuilds the screen in it.
                            val language = remember { AppLanguage.current() }
                            CompactSettingsDropdown(stringResource(R.string.settings_language), Icons.Outlined.Translate, language,
                                AppLanguage.entries.map { it to stringResource(it.labelRes) }, "language-dropdown") { chosen ->
                                if (chosen != language) chosen.apply()
                            }
                            SettingsRowDivider()
                            CompactSettingsDropdown(stringResource(R.string.settings_start_page), Icons.Outlined.Home, model.startPage,
                                StartPage.entries.map { it to stringResource(it.labelRes) }, "start-page-dropdown", model::changeStartPage)
                            SettingsRowDivider()
                            NavigationBarSettings(model)
                            // Tablets always turn freely; the choice only matters on phones.
                            if (LocalConfiguration.current.smallestScreenWidthDp < 600) {
                                SettingsRowDivider()
                                SwitchRow(stringResource(R.string.settings_rotate_viewer_only), Icons.Outlined.ScreenRotation, model.rotateOnlyInViewer,
                                    "rotate-viewer-only", model::changeRotateOnlyInViewer, subtitle = stringResource(R.string.settings_rotate_viewer_only_subtitle))
                            }
                        }
                        // Photo and folder arrangement live on their pages (the button beside the item count), where
                        // the change can be seen; Settings keeps what applies to the whole app.
                        SettingsSection(stringResource(R.string.settings_appearance)) {
                            AppearanceSection(model.themeMode, model.colorPalette, model.pureBlack, model::changeThemeMode, model::changeColorPalette,
                                model::changePureBlack, model.animations, model::changeAnimations, model.sharpZoom, model::changeSharpZoom)
                        }
                        SettingsSection(stringResource(R.string.settings_section_library)) {
                            ScanLibrarySettings(model, onScan)
                            if (PhotoFavorites.androidMarkSupported) {
                                SettingsRowDivider()
                                FavoritesAndroidSyncSettings(model, snackbar)
                            }
                            SettingsRowDivider()
                            HiddenMediaSettings(model, allFilesAccess)
                            SettingsRowDivider()
                            // Photo locations are part of photo access (one Android prompt), so they share this row.
                            SettingsPageAction(stringResource(R.string.settings_media_access), Icons.Outlined.PhotoLibrary,
                                value = stringResource(if (fullAccess) R.string.access_full else if (photoAccess) R.string.access_limited else R.string.access_none),
                                subtitle = if (photoAccess && !location) stringResource(R.string.media_locations_missing) else null,
                                onClick = { info = SettingsInfo.MEDIA })
                            MediaManagementSettings()
                        }
                        SettingsSection(stringResource(R.string.settings_section_map)) {
                            SwitchRow(stringResource(R.string.settings_online_map), Icons.Outlined.Map, model.onlineMap == true,
                                "online-map", model::changeOnlineMap, subtitle = stringResource(R.string.settings_online_map_subtitle))
                        }
                        SettingsFooterLink(stringResource(R.string.settings_about), Icons.Outlined.Info, BuildConfig.VERSION_NAME) { info = SettingsInfo.ABOUT }
                        // Plain links to the developer's page and the public source; nothing to download or buy there.
                        SettingsFooterLink(stringResource(R.string.settings_website), Icons.Outlined.Language,
                            stringResource(R.string.settings_website_value), tag = "settings-website") { openLink(websiteUrl) }
                        SettingsFooterLink(stringResource(R.string.settings_source_code), Icons.Outlined.Code,
                            stringResource(R.string.settings_source_code_value), tag = "settings-source-code") { openLink(SOURCE_CODE_URL) }
                        SettingsFooterLink(stringResource(R.string.settings_privacy), Icons.Outlined.PrivacyTip, tag = "settings-privacy") { privacyOpen = true }
                    }
                }
                GallerySnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
            }
        }
        if (privacyOpen) PrivacyPolicyPage { privacyOpen = false }
        SettingsInfoSheet(info, model.photos.size, fullAccess, photoAccess, location,
            onDismiss = { info = null }, onPhotos = { info = null; onPhotos() }, onLocation = { info = null; onLocation() })
    }
}

/**
 * Like every row with an arrow, this one opens something: a sheet that says what a scan does, whose button starts
 * it. The row then shows the progress.
 */
@Composable
private fun ScanLibrarySettings(model: GalleryViewModel, onScan: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsPageAction(stringResource(R.string.settings_scan), Icons.Outlined.DocumentScanner,
        subtitle = if (model.indexing) stringResource(R.string.reading_metadata, model.loaded, model.photos.size)
            else stringResource(R.string.settings_scan_subtitle),
        enabled = !model.indexing, loading = model.indexing, tag = "settings-scan", onClick = { open = true })
    SettingsSheet(open, stringResource(R.string.settings_scan), onDismiss = { open = false }, tag = "settings-scan-sheet") {
        Text(stringResource(R.string.scan_sheet_intro), style = MaterialTheme.typography.bodyMedium)
        SettingsInfoText(stringResource(R.string.scan_sheet_what_title), stringResource(R.string.scan_sheet_what_body))
        SettingsInfoText(stringResource(R.string.scan_sheet_time_title), stringResource(R.string.scan_sheet_time_body))
        Button(onClick = { open = false; onScan() }, modifier = Modifier.align(Alignment.End).testTag("settings-scan-now")) {
            Text(stringResource(R.string.scan_sheet_action))
        }
    }
}

/**
 * Hearts stay in Gallery; this row syncs them to Android's own favorite mark, so other gallery apps that read it
 * see them too: new hearts get the mark, and marks Gallery added lose it when their heart is gone (see
 * PhotoFavorites). The row opens a sheet that explains this and shows what a sync would change; its button starts
 * the sync, and the row then shows the progress.
 */
@Composable
private fun FavoritesAndroidSyncSettings(model: GalleryViewModel, snackbar: SnackbarHostState) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val sync = remember(model.photos, model.markedInAndroid) { model.androidFavoriteSync() }
    var syncing by remember { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(false) }
    val syncWithAndroid = rememberSyncFavoritesWithAndroid(
        onSystemScreen = model::returningFromSystemScreen,
        onApplied = model::recordAndroidMarks,
        onDone = { count ->
            syncing = false
            scope.launch { snackbar.showNote(resources.getQuantityString(R.plurals.favorites_synced_with_android, count, count), icon = NoteIcons.Done) }
        },
        onStopped = { syncing = false },
    )
    SettingsPageAction(stringResource(R.string.settings_favorites_android), Icons.Outlined.FavoriteBorder,
        subtitle = when {
            sync.changes > 0 -> pluralStringResource(R.plurals.settings_favorites_android_pending, sync.changes, sync.changes)
            sync.favorites > 0 -> pluralStringResource(R.plurals.settings_favorites_android_synced, sync.favorites, sync.favorites)
            else -> stringResource(R.string.photo_favorites_empty_title)
        },
        enabled = !syncing, loading = syncing, tag = "settings-favorites-android", onClick = { open = true })
    SettingsSheet(open, stringResource(R.string.settings_favorites_android), onDismiss = { open = false }, tag = "settings-favorites-sheet") {
        Text(stringResource(R.string.favorites_sync_intro), style = MaterialTheme.typography.bodyMedium)
        SettingsInfoText(stringResource(R.string.favorites_sync_status_title), when {
            sync.changes > 0 -> listOfNotNull(
                sync.add.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.favorites_sync_add, it, it) },
                sync.remove.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.favorites_sync_remove, it, it) },
            ).joinToString("\n")
            sync.favorites > 0 -> pluralStringResource(R.plurals.favorites_sync_done, sync.favorites, sync.favorites)
            else -> stringResource(R.string.favorites_sync_none)
        })
        SettingsInfoText(stringResource(R.string.favorites_sync_other_apps_title), stringResource(R.string.favorites_sync_other_apps_body))
        SettingsInfoText(stringResource(R.string.favorites_sync_when_title), stringResource(R.string.favorites_sync_when_body))
        if (sync.changes > 0) Button(
            onClick = {
                open = false
                syncing = true
                model.recordAndroidMarks(sync.forget, marked = null)
                syncWithAndroid(sync)
            },
            modifier = Modifier.align(Alignment.End).testTag("settings-favorites-sync-now"),
        ) { Text(stringResource(R.string.favorites_sync_action)) }
    }
}

/**
 * Android's window before every move and delete can be switched off on Android 12+, but only in Android's own
 * settings; this row shows the state and opens that page. The state is read again on returning to the app.
 */
@Composable
private fun MediaManagementSettings() {
    if (!MediaManagement.supported) return
    val context = LocalContext.current
    var granted by remember { mutableStateOf(MediaManagement.granted(context)) }
    LifecycleResumeEffect(Unit) {
        granted = MediaManagement.granted(context)
        onPauseOrDispose { }
    }
    SettingsRowDivider()
    SettingsPageAction(stringResource(R.string.settings_media_management), Icons.Outlined.DoneAll,
        value = stringResource(if (granted) R.string.access_allowed else R.string.access_not_allowed),
        subtitle = stringResource(if (granted) R.string.settings_media_management_on else R.string.settings_media_management_off),
        tag = "media-management-access",
        onClick = { MediaManagement.settingsIntents(context).firstOrNull { intent -> runCatching { context.startActivity(intent) }.isSuccess } })
}

/** Settings only switches the Hidden page on; its access is set up on the page itself. */
@Composable
private fun HiddenMediaSettings(model: GalleryViewModel, allFilesAccess: Boolean) {
    SwitchRow(stringResource(R.string.hidden_show), Icons.Outlined.VisibilityOff, model.showHiddenMedia, "show-hidden-media",
        model::changeShowHiddenMedia, subtitle = stringResource(R.string.hidden_show_subtitle))
    // Thumbnail caches come only from the storage scan, which needs all files (or, before Android 11, storage) access.
    if (!model.showHiddenMedia || !AllFilesAccess.offered || !AllFilesAccess.needsSystemSettings && !allFilesAccess) return
    SettingsRowDivider()
    if (allFilesAccess) SwitchRow(stringResource(R.string.hidden_thumbnail_caches), Icons.Outlined.PhotoSizeSelectSmall, model.includeThumbnailCaches,
        "hidden-thumbnail-caches", model::changeIncludeThumbnailCaches, subtitle = stringResource(R.string.hidden_thumbnail_caches_subtitle))
    else SettingsPageAction(stringResource(R.string.hidden_thumbnail_caches), Icons.Outlined.PhotoSizeSelectSmall,
        subtitle = stringResource(R.string.hidden_thumbnail_caches_needs_access), onClick = {}, enabled = false)
}

/**
 * Hidden media access, shown on the Hidden page: with all files access Gallery scans every storage
 * volume for .nomedia and dot folders by itself. Folders granted in Android's picker are an alternative.
 */
@Composable
internal fun HiddenMediaAccess(model: GalleryViewModel, allFilesAccess: Boolean, actions: HiddenAccessActions) {
    val context = LocalContext.current
    val systemAccess = AllFilesAccess.offered
    if (systemAccess && AllFilesAccess.needsSystemSettings) {
        SettingsPageAction(stringResource(R.string.hidden_all_files), Icons.Outlined.FolderSpecial,
            value = stringResource(if (allFilesAccess) R.string.access_allowed else R.string.access_not_allowed),
            subtitle = stringResource(if (allFilesAccess) R.string.hidden_all_files_on else R.string.hidden_all_files_off),
            onClick = actions.openAllFilesSettings, tag = "hidden-all-files-access")
        if (!allFilesAccess) {
            Surface(Modifier.fillMaxWidth().padding(start = 44.dp, end = 14.dp, bottom = 10.dp), shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.hidden_all_files_explanation), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = actions.openAllFilesSettings, modifier = Modifier.align(Alignment.End).testTag("allow-all-files")) {
                        Text(stringResource(R.string.hidden_all_files_allow))
                    }
                }
            }
        }
    } else if (systemAccess) {
        SettingsPageAction(stringResource(R.string.hidden_storage_access), Icons.Outlined.FolderSpecial,
            value = stringResource(if (allFilesAccess) R.string.access_allowed else R.string.access_not_allowed),
            subtitle = stringResource(R.string.hidden_storage_access_subtitle), onClick = {}, enabled = false)
    }
    if (systemAccess) SettingsRowDivider()
    Text(stringResource(R.string.hidden_specific_folders), Modifier.padding(start = 44.dp, end = 14.dp, top = 10.dp),
        style = MaterialTheme.typography.labelLarge)
    Text(stringResource(when {
        !systemAccess -> R.string.hidden_folders_only_explanation
        allFilesAccess -> R.string.hidden_specific_folders_optional
        else -> R.string.hidden_specific_folders_explanation
    }),
        Modifier.padding(start = 44.dp, end = 14.dp, top = 2.dp, bottom = 4.dp), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().testTag("add-hidden-media-folder").clickable { actions.chooseFolder(null) }
        .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Icon(Icons.Outlined.CreateNewFolder, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.hidden_add_folder), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val fallbackName = stringResource(R.string.hidden_media_folder)
    model.hiddenMediaFolders.forEach { uriString ->
        key(uriString) {
            val fallback = remember(uriString) { hiddenMediaFolderFallback(uriString, fallbackName) }
            val folder by produceState(HiddenMediaFolderInfo(fallback, null), uriString, actions.revision) {
                value = withContext(Dispatchers.IO) {
                    try {
                        val tree = Uri.parse(uriString)
                        val document = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                        context.contentResolver.query(document,
                            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE),
                            null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) HiddenMediaFolderInfo(
                                cursor.getString(0)?.takeIf { it.isNotBlank() } ?: fallback,
                                cursor.getString(1) == DocumentsContract.Document.MIME_TYPE_DIR,
                            ) else HiddenMediaFolderInfo(fallback, false)
                        } ?: HiddenMediaFolderInfo(fallback, false)
                    } catch (_: Exception) {
                        HiddenMediaFolderInfo(fallback, false)
                    }
                }
            }
            SettingsRowDivider()
            Row(Modifier.fillMaxWidth().testTag("hidden-media-folder-${uriString.hashCode()}")
                .clickable(enabled = folder.available == false, onClickLabel = stringResource(R.string.hidden_folder_allow_again)) {
                    actions.chooseFolder(Uri.parse(uriString))
                }.heightIn(min = 64.dp).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                Icon(if (folder.available == false) Icons.Outlined.FolderOff else Icons.Outlined.FolderOpen,
                    null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(folder.name, style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(when (folder.available) {
                        true -> R.string.hidden_folder_included
                        false -> R.string.hidden_folder_unavailable
                        null -> R.string.hidden_folder_checking
                    }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { model.removeHiddenMediaFolder(uriString) }) {
                    Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.hidden_folder_forget, folder.name), Modifier.size(20.dp))
                }
            }
        }
    }
}

private data class HiddenMediaFolderInfo(val name: String, val available: Boolean?)

private fun hiddenMediaFolderFallback(uriString: String, fallback: String): String = runCatching {
    DocumentsContract.getTreeDocumentId(Uri.parse(uriString)).substringAfterLast(':').trimEnd('/').substringAfterLast('/')
        .takeIf { it.isNotBlank() } ?: fallback
}.getOrDefault(fallback)

/** A quiet row below the settings groups, for About and the privacy policy. */
@Composable
private fun SettingsFooterLink(label: String, icon: ImageVector, value: String? = null, tag: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).clickable(onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label }.then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .heightIn(min = 52.dp).padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value != null) Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A titled card of rows; Settings and Statistics share it. */
@Composable
internal fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(start = 12.dp, top = 12.dp, bottom = 8.dp), style = MaterialTheme.typography.labelLarge,
        fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
    Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun SettingsRowDivider() {
    HorizontalDivider(Modifier.padding(start = 44.dp, end = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

/**
 * A choice among a few options as a row: icon, title, and the current value with a small arrow at its end. The
 * whole row is the target, so it opens wherever it is tapped; the list drops down under the value.
 */
@Composable
private fun <T> CompactSettingsDropdown(
    label: String,
    icon: ImageVector,
    value: T,
    options: List<Pair<T, String>>,
    tag: String,
    onChoose: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val currentLabel = options.first { it.first == value }.second
    val stacked = LocalDensity.current.fontScale > 1.3f
    Row(
        Modifier.fillMaxWidth().testTag(tag)
            .clickable(role = Role.DropdownList, onClickLabel = label) { expanded = true }
            .semantics { contentDescription = label; stateDescription = currentLabel }
            .heightIn(min = 56.dp).padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(19.dp), tint = colors.onSurfaceVariant)
        @Composable fun ValueMenu() {
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(currentLabel, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    Icon(Icons.Filled.ArrowDropDown, null, tint = colors.primary)
                }
                GalleryMenu(expanded, onDismissRequest = { expanded = false }, modifier = Modifier.widthIn(min = 176.dp, max = 264.dp)) {
                    options.forEach { (option, name) ->
                        GalleryMenuChoice(name, option == value, onClick = { expanded = false; onChoose(option) })
                    }
                }
            }
        }
        if (stacked) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            ValueMenu()
        } else {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            ValueMenu()
        }
    }
}

@Composable
private fun SettingsPageAction(
    title: String,
    icon: ImageVector,
    value: String? = null,
    subtitle: String? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    tag: String? = null,
    onClick: () -> Unit,
) {
    val stacked = LocalDensity.current.fontScale > 1.3f
    Row(Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Icon(icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (stacked && value != null) Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!stacked && value != null) Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (loading) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
        else if (enabled) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The sheet for [info], open while there is one. */
@Composable
private fun SettingsInfoSheet(
    info: SettingsInfo?,
    itemCount: Int,
    fullAccess: Boolean,
    photoAccess: Boolean,
    location: Boolean,
    onDismiss: () -> Unit,
    onPhotos: () -> Unit,
    onLocation: () -> Unit,
) {
    // While the sheet slides away, it keeps showing what it showed.
    val shown = rememberLastNonNull(info) ?: return
    SettingsSheet(info != null, stringResource(shown.titleRes), onDismiss) {
        if (shown == SettingsInfo.ABOUT) {
            Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME, itemCount), style = MaterialTheme.typography.bodyMedium)
            SettingsInfoText(stringResource(R.string.about_open_source_title), stringResource(R.string.about_open_source_body))
            SettingsInfoText(stringResource(R.string.about_ratings_title), stringResource(R.string.about_ratings_body))
            SettingsInfoText(stringResource(R.string.about_gestures_title), stringResource(R.string.about_gestures_body))
            SettingsInfoText(stringResource(R.string.about_viewer_title), stringResource(R.string.about_viewer_body))
            SettingsInfoText(stringResource(R.string.about_maps_title), stringResource(R.string.about_maps_body))
            SettingsInfoText(stringResource(R.string.map_privacy_title), stringResource(R.string.map_privacy_body))
        } else {
            Text(stringResource(if (fullAccess) R.string.media_info_full else if (photoAccess) R.string.media_info_limited else R.string.media_info_none),
                style = MaterialTheme.typography.bodyMedium)
            if (!fullAccess) Button(onClick = onPhotos, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(if (photoAccess) R.string.media_allow_more else R.string.media_allow))
            }
            if (photoAccess) {
                SettingsInfoText(stringResource(R.string.media_locations_title),
                    stringResource(if (location) R.string.gps_info_allowed else R.string.gps_info_missing))
                if (!location) Button(onClick = onLocation, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.gps_allow)) }
            }
        }
    }
}

/**
 * The pages in the bar, in its order: each but Library can be dragged by its handle to another place, or taken out.
 * Below them the pages that are not in the bar, to add at its end. TalkBack moves a page with the actions "Move up"
 * and "Move down" instead of dragging.
 */
@Composable
private fun NavigationPagesSettings(model: GalleryViewModel) {
    val bar = model.navigationItems
    val others = bar.size - 1
    val full = bar.size >= NavigationItem.MAX
    // The page being dragged and how far it is from its place in the list, which changes as it passes others.
    var dragged by remember { mutableStateOf<NavigationItem?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableStateMapOf<NavigationItem, Int>() }
    val currentBar by rememberUpdatedState(bar)
    val moveUp = stringResource(R.string.navigation_move_up)
    val moveDown = stringResource(R.string.navigation_move_down)
    SettingsSection(stringResource(R.string.navigation_in_bar)) {
        bar.forEachIndexed { index, item ->
            key(item) {
                if (index > 0) SettingsRowDivider()
                val isDragged = dragged == item
                val label = stringResource(item.labelRes)
                Row(
                    Modifier.fillMaxWidth().onSizeChanged { heights[item] = it.height }
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer { translationY = if (isDragged) dragOffset else 0f }
                        .then(if (isDragged) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(18.dp)) else Modifier)
                        .heightIn(min = 56.dp).padding(start = 4.dp, end = 4.dp)
                        .testTag("navigation-item-${item.name.lowercase()}")
                        .semantics(mergeDescendants = true) {
                            customActions = listOfNotNull(
                                if (index > 0) CustomAccessibilityAction(moveUp) { model.moveNavigationItem(item, -1); true } else null,
                                if (index < bar.lastIndex) CustomAccessibilityAction(moveDown) { model.moveNavigationItem(item, 1); true } else null,
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The handle: a drag from it moves the page; the rest of the row scrolls the sheet as usual.
                    Box(Modifier.size(48.dp).testTag("navigation-handle-${item.name.lowercase()}")
                        .pointerInput(item) {
                            detectVerticalDragGestures(
                                onDragStart = { dragged = item; dragOffset = 0f },
                                onDragEnd = { dragged = null; dragOffset = 0f },
                                onDragCancel = { dragged = null; dragOffset = 0f },
                            ) { change, delta ->
                                change.consume()
                                dragOffset += delta
                                // Past half of the neighbour's height it swaps places with it, and the row keeps under the finger.
                                val items = currentBar
                                val at = items.indexOf(item)
                                val next = items.getOrNull(at + 1)
                                val previous = items.getOrNull(at - 1)
                                if (next != null && dragOffset > (heights[next] ?: 0) / 2f) {
                                    model.moveNavigationItem(item, 1); dragOffset -= heights[next] ?: 0
                                } else if (previous != null && dragOffset < -(heights[previous] ?: 0) / 2f) {
                                    model.moveNavigationItem(item, -1); dragOffset += heights[previous] ?: 0
                                }
                            }
                        }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.DragIndicator, null, Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(item.icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f).padding(start = 11.dp, top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                        val subtitle = when {
                            item == NavigationItem.LIBRARY -> stringResource(R.string.navigation_library_fixed)
                            others <= 1 -> stringResource(R.string.navigation_needs_one)
                            else -> null
                        }
                        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    if (item != NavigationItem.LIBRARY) IconButton(onClick = { model.showNavigationItem(item, false) }, enabled = others > 1,
                        modifier = Modifier.testTag("navigation-remove-${item.name.lowercase()}")) {
                        Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.navigation_remove, label))
                    }
                }
            }
        }
    }
    val more = NavigationItem.entries.filterNot { it in bar }
    if (more.isNotEmpty()) SettingsSection(stringResource(R.string.navigation_more_pages)) {
        more.forEachIndexed { index, item ->
            if (index > 0) SettingsRowDivider()
            val label = stringResource(item.labelRes)
            Row(
                Modifier.fillMaxWidth().testTag("navigation-item-${item.name.lowercase()}")
                    .clickable(enabled = !full, onClickLabel = stringResource(R.string.navigation_add, label), role = Role.Button) {
                        model.showNavigationItem(item, true)
                    }
                    .heightIn(min = 56.dp).padding(start = 52.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(item.icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f).padding(start = 11.dp, top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                    if (full) Text(pluralStringResource(R.plurals.navigation_full, NavigationItem.MAX, NavigationItem.MAX),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AddCircleOutline, null, tint = if (full) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        else MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/**
 * The floating bar at the bottom: which pages it holds (Library always, up to five, in any order), labels under the icons
 * and its size. The sheet shows the bar as it will look.
 */
@Composable
private fun NavigationBarSettings(model: GalleryViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    val names = model.navigationItems.map { stringResource(it.labelRes) }
    SettingsPageAction(stringResource(R.string.settings_navigation), Icons.Outlined.CallToAction, subtitle = names.joinToString(", "),
        tag = "settings-navigation", onClick = { open = true })
    // Nearly as tall as the screen: it reaches the top, so no strip of Settings with its title cut off shows above it.
    SettingsSheet(open, stringResource(R.string.settings_navigation), onDismiss = { open = false }, tag = "settings-navigation-sheet",
        fillHeight = true) {
        Text(stringResource(R.string.navigation_sheet_intro), style = MaterialTheme.typography.bodyMedium)
        var previewIndex by remember { mutableIntStateOf(0) }
        NavigationPill(model.navigationItems, previewIndex.coerceAtMost(model.navigationItems.lastIndex), { previewIndex = it },
            model.navigationLabels, model.navigationSize, Modifier.padding(end = 8.dp), libraryMenuAvailable = true, tag = "navigation-preview")
        Column(Modifier.padding(end = 8.dp)) {
            NavigationPagesSettings(model)
            SettingsSection(stringResource(R.string.settings_appearance)) {
                SwitchRow(stringResource(R.string.navigation_labels), Icons.Outlined.TextFields, model.navigationLabels, "navigation-labels",
                    model::changeNavigationLabels, subtitle = stringResource(R.string.navigation_labels_subtitle))
                SettingsRowDivider()
                CompactSettingsDropdown(stringResource(R.string.navigation_size), Icons.Outlined.Height, model.navigationSize,
                    NavigationSize.entries.map { it to stringResource(it.labelRes) }, "navigation-size", model::changeNavigationSize)
            }
        }
    }
}

/**
 * The bottom sheet a Settings row opens, while [open]: its title and a close button above [content]. With [fillHeight]
 * it reaches up to the status bar, with any room left over below the content: for content that nearly fills the
 * screen, which would otherwise leave a strip of Settings above the sheet with its title cut off.
 */
@Composable
private fun SettingsSheet(
    open: Boolean,
    title: String,
    onDismiss: () -> Unit,
    tag: String? = null,
    fillHeight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    GallerySheet(open, onDismiss, if (tag != null) Modifier.testTag(tag) else Modifier) {
        Column(Modifier.fillMaxWidth().then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
            .verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, stringResource(R.string.settings_close_info, title)) }
            }
            content()
        }
    }
}

@Composable
private fun SettingsInfoText(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
