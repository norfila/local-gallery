package com.luma.gallery.ui

import android.app.Activity
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.luma.gallery.R
import com.luma.gallery.data.BinItem
import com.luma.gallery.data.MediaBin
import com.luma.gallery.data.MediaManagement
import com.luma.gallery.data.PhotoLayout
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Android's system bin (Android 11+). Tap items to select them, then restore or delete forever. */
@Composable
internal fun BinScreen(columns: Int, onColumnsChange: (Int) -> Unit, onChanged: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val bin = remember(context) { MediaBin(context) }
    var revision by remember { mutableIntStateOf(0) }
    val items by produceState<List<BinItem>?>(null, revision) { value = bin.load() }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmForever by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val currentOnChanged by rememberUpdatedState(onChanged)
    LaunchedEffect(message) { message?.let { snackbar.showNote(it, icon = NoteIcons.Problem); message = null } }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) { selected = emptySet(); revision++; currentOnChanged() }
    }
    fun launch(request: () -> android.content.IntentSender) {
        try { consent.launch(IntentSenderRequest.Builder(request()).build()) }
        catch (_: Exception) { message = resources.getString(R.string.delete_unavailable) }
    }
    val all = items.orEmpty()
    val chosen = all.filter { it.photo.uri in selected }
    BackHandler(selected.isNotEmpty()) { selected = emptySet() }
    val selecting = selected.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    // The bar (76 dp, 10 dp above and below) and the usual 24 dp, over Android's own navigation strip.
    val actionBarClearance = 96.dp + 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    BackHandler(selected.isEmpty()) { onBack() }

    Box(modifier.fillMaxSize().testTag("bin-screen")) {
        Column(Modifier.fillMaxSize()) {
            // 6 dp, the button's 12 dp and the 4 dp inside the icon: the arrow (and, within a dp, the cross that takes
            // its place) starts on the 22 dp line of the text below.
            // With large text or on a narrow phone the two actions go below the title.
            if (selected.isEmpty()) FlowRow(Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp)) {
                Row(Modifier.weight(1f).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back)) }
                    Text(stringResource(R.string.bin_title), style = MaterialTheme.typography.titleLarge)
                }
                if (all.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    BinActions { confirmEmpty = true }
                }
            } else {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 6.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Outlined.Close, stringResource(R.string.selection_cancel)) }
                    // The actions sit in the bar at the bottom, as in the library, so count and date keep their room.
                    Column(Modifier.weight(1f)) {
                        Text(pluralStringResource(R.plurals.selected_count, selected.size, selected.size), Modifier.testTag("bin-selected-count"),
                            style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        deletionText(chosen)?.let {
                            Text(it, Modifier.testTag("bin-deletion-date"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (all.isNotEmpty()) Text(stringResource(R.string.bin_last_deleted), Modifier.padding(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 10.dp),
                style = MaterialTheme.typography.titleMedium)
            when {
                items == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                all.isEmpty() -> EmptyState(Icons.Outlined.DeleteOutline, stringResource(R.string.bin_empty_title), stringResource(R.string.bin_empty_message))
                else -> {
                    PhotoGrid(all.map { it.photo }, selected,
                        onClick = { photo -> selected = selected.toggle(photo.uri) },
                        onLongClick = { photo -> selected = selected.toggle(photo.uri) },
                        modifier = Modifier.weight(1f), groupByMonth = false, columns = columns, layout = PhotoLayout.GRID,
                        onSelectionChange = { selected = it }, onColumnsChange = onColumnsChange,
                        bottomContentPadding = if (selecting) actionBarClearance else 24.dp)
                }
            }
        }
        if (selecting) SelectionActionBar(listOf(
            SelectionAction(stringResource(R.string.bin_restore), stringResource(R.string.bin_restore), Icons.Outlined.RestoreFromTrash, "bin-restore") {
                launch { bin.restoreRequest(chosen) }
            },
            SelectionAction(stringResource(R.string.bin_delete_forever), stringResource(R.string.bin_delete_forever), Icons.Outlined.DeleteForever,
                "bin-delete-forever", danger = true) {
                // Android asks before deleting, unless Gallery may manage media; then Gallery asks itself.
                if (MediaManagement.granted(context)) confirmForever = true else launch { bin.deleteForeverRequest(chosen) }
            },
        ), Modifier.align(Alignment.BottomCenter))
        GallerySnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (selecting) 112.dp else 16.dp))
    }

    if (confirmForever) GalleryAlertDialog(
        onDismissRequest = { confirmForever = false },
        title = { Text(stringResource(R.string.bin_delete_forever_confirm_title)) },
        text = { Text(pluralStringResource(R.plurals.bin_empty_confirm_message, chosen.size, chosen.size)) },
        confirmButton = {
            TextButton(onClick = {
                confirmForever = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) launch { bin.deleteForeverRequest(chosen) }
            }, modifier = Modifier.testTag("bin-delete-forever-confirm")) {
                Text(stringResource(R.string.bin_delete_forever), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { confirmForever = false }) { Text(stringResource(R.string.action_cancel)) } },
    )

    if (confirmEmpty) GalleryAlertDialog(
        onDismissRequest = { confirmEmpty = false },
        title = { Text(stringResource(R.string.bin_empty_confirm_title)) },
        text = { Text(pluralStringResource(R.plurals.bin_empty_confirm_message, all.size, all.size)) },
        confirmButton = {
            TextButton(onClick = {
                confirmEmpty = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) launch { bin.deleteForeverRequest(all) }
            }) {
                Text(stringResource(R.string.bin_empty_action), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** What the bin is, for those who want to know (most only come to get a photo back), and emptying it. */
@Composable
private fun BinActions(onEmpty: () -> Unit) {
    var infoOpen by remember { mutableStateOf(false) }
    // The note hangs on both, so that it ends where they end and not at the screen's edge.
    Box {
        Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { infoOpen = true }, modifier = Modifier.testTag("bin-info")) { Icon(Icons.Outlined.Info, stringResource(R.string.bin_info)) }
            TextButton(onClick = onEmpty, modifier = Modifier.testTag("empty-bin")) { Text(stringResource(R.string.bin_empty_action)) }
        }
        GalleryMenu(infoOpen, { infoOpen = false }) {
            Text(stringResource(R.string.bin_explanation), Modifier.widthIn(max = 300.dp).padding(horizontal = 16.dp, vertical = 10.dp).testTag("bin-explanation"),
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** On which day Android removes the [items], or the first of them; null when Android does not say. */
@Composable
private fun deletionText(items: List<BinItem>): String? {
    val times = items.map { it.expiresAtMillis }.filter { it > 0 }
    val first = times.minOrNull() ?: return null
    // Android clears the bin when the phone has time for it, at times days late.
    if (first <= System.currentTimeMillis()) return stringResource(R.string.bin_deleted_soon)
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale) { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMMM"), locale).withZone(ZoneId.systemDefault()) }
    val day = format.format(Instant.ofEpochMilli(first))
    return if (items.size == times.size && times.all { format.format(Instant.ofEpochMilli(it)) == day })
        pluralStringResource(R.plurals.bin_deleted_on, items.size, day)
    else stringResource(R.string.bin_first_deleted_on, day)
}

private fun Set<String>.toggle(uri: String) = if (uri in this) this - uri else this + uri
