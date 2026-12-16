package com.luma.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.StringRes
import com.luma.gallery.R
import com.luma.gallery.data.NavigationSize
import com.luma.gallery.data.NavigationItem
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.BarChart

enum class LibraryShortcut(@StringRes val labelRes: Int, val icon: ImageVector) {
    ALL(R.string.view_all_items, Icons.Outlined.GridView),
    PHOTOS(R.string.view_photos, Icons.Outlined.PhotoLibrary),
    VIDEOS(R.string.view_videos, Icons.Outlined.PlayCircle),
    FOLDERS(R.string.view_folders, Icons.Outlined.FolderOpen),
}

/** The bar's height: the size chosen in Settings, lower without labels. Each item stays at least 48 dp tall. */
internal fun navigationBarHeight(size: NavigationSize, labels: Boolean): Dp = when (size) {
    NavigationSize.SMALL -> if (labels) 68.dp else 60.dp
    NavigationSize.MEDIUM -> if (labels) 76.dp else 64.dp
    NavigationSize.LARGE -> if (labels) 88.dp else 76.dp
}

/** Space the floating bar takes above Android's navigation strip: its height and the margin around it. */
internal fun navigationBarClearance(size: NavigationSize, labels: Boolean): Dp = navigationBarHeight(size, labels) + 20.dp

/** The same icons as the side menu. */
internal val NavigationItem.icon: ImageVector get() = when (this) {
    NavigationItem.LIBRARY -> Icons.Outlined.GridView
    NavigationItem.ALBUMS -> Icons.Outlined.CollectionsBookmark
    NavigationItem.FAVORITES -> Icons.Outlined.FavoriteBorder
    NavigationItem.MAP -> Icons.Outlined.Map
    NavigationItem.COUNTRIES -> Icons.Outlined.Public
    NavigationItem.STATISTICS -> Icons.Outlined.BarChart
}

/** The leading edge moves first and the trailing edge catches up, stretching the shared bubble. */
@Composable
fun FloatingGalleryNavigation(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    libraryMenuExpanded: Boolean = false,
    currentLibraryView: LibraryShortcut = LibraryShortcut.ALL,
    onLibraryViewSelect: (LibraryShortcut) -> Unit = {},
    onLibraryMenuDismiss: () -> Unit = {},
    /** Whether another tap on the selected Library tab opens its views; a small chevron after the label says so. */
    libraryMenuAvailable: Boolean = false,
    /** The pages in the bar in the order chosen in Settings; [selectedIndex] counts in this list, -1 when the open page is not in it. */
    items: List<NavigationItem> = NavigationItem.defaults,
    showLabels: Boolean = true,
    size: NavigationSize = NavigationSize.MEDIUM,
) {
    // The views open above the whole bar, wherever Library sits in it.
    val showLibraryMenu = items.getOrNull(selectedIndex) == NavigationItem.LIBRARY && libraryMenuExpanded
    BackHandler(enabled = showLibraryMenu, onBack = onLibraryMenuDismiss)
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 400.dp).fillMaxWidth()) {
            AnimatedVisibility(visible = showLibraryMenu,
                enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()) {
                Column {
                    LibraryShortcutStrip(currentLibraryView, onLibraryViewSelect, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                }
            }
            NavigationPill(items, selectedIndex, onSelect, showLabels, size, libraryMenuExpanded = libraryMenuExpanded,
                libraryMenuAvailable = libraryMenuAvailable, currentLibraryView = currentLibraryView)
        }
    }
}

/**
 * The capsule with the pages and the bubble behind the chosen one. Also drawn as the preview in Settings, where
 * [tag] tells it apart from the real bar.
 */
@Composable
internal fun NavigationPill(
    items: List<NavigationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    showLabels: Boolean,
    size: NavigationSize,
    modifier: Modifier = Modifier,
    libraryMenuExpanded: Boolean = false,
    libraryMenuAvailable: Boolean = false,
    currentLibraryView: LibraryShortcut = LibraryShortcut.ALL,
    tag: String = "floating-navigation",
) {
    val libraryState = stringResource(if (libraryMenuExpanded) R.string.nav_library_menu_expanded else R.string.nav_library_menu_collapsed,
        stringResource(currentLibraryView.labelRes))
    val iconSize = when (size) { NavigationSize.SMALL -> 21.dp; NavigationSize.MEDIUM -> 23.dp; NavigationSize.LARGE -> 27.dp }
    val fontSize = when (size) { NavigationSize.SMALL -> 10.sp; NavigationSize.MEDIUM -> 11.sp; NavigationSize.LARGE -> 12.sp }
    // Outside the bar's pages (-1): nothing is chosen, and the bubble fades out where it last was.
    val chosenIndex = selectedIndex.takeIf { it in items.indices }
    val lastChosen = remember { mutableIntStateOf(0) }
    SideEffect { if (chosenIndex != null) lastChosen.intValue = chosenIndex }
    val bubbleIndex = (chosenIndex ?: lastChosen.intValue).coerceIn(0, items.lastIndex)
    val bubbleAlpha by animateFloatAsState(if (chosenIndex != null) 1f else 0f, label = "navigation bubble")
    BoxWithConstraints(modifier.fillMaxWidth().height(navigationBarHeight(size, showLabels)).clip(CircleShape)
        .background(MaterialTheme.colorScheme.surfaceVariant)
        .testTag(tag).padding(6.dp).selectableGroup()) {
        val cell = maxWidth / items.size
        val labelSize = if (showLabels) sharedLabelSize(items, cell, fontSize) else fontSize
        val transition = updateTransition(bubbleIndex, label = "navigation morph")
        val left by transition.animateDp(transitionSpec = {
            spring(dampingRatio = 0.82f, stiffness = if (targetState < initialState) 600f else 240f)
        }, label = "trailing and leading left edge") { cell * it }
        val right by transition.animateDp(transitionSpec = {
            spring(dampingRatio = 0.82f, stiffness = if (targetState > initialState) 600f else 240f)
        }, label = "trailing and leading right edge") { cell * (it + 1) }
        Box(Modifier.offset(x = left).width((right - left).coerceAtLeast(40.dp)).fillMaxHeight()
            .graphicsLayer { alpha = bubbleAlpha }
            .clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).testTag("navigation-selection"))
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { index, item ->
                val label = stringResource(item.labelRes)
                val chosen = index == chosenIndex
                val tint by animateColorAsState(if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, label = "navigation tint")
                val scale by animateFloatAsState(if (chosen) 1.06f else 1f, spring(stiffness = 400f), label = "navigation icon scale")
                val chevron = item == NavigationItem.LIBRARY && chosen && libraryMenuAvailable
                // The arrow sits after the word with up to three pages. With more, the word needs the whole width,
                // so the arrow moves beside the icon, as it does without labels.
                val arrowByLabel = chevron && showLabels && items.size <= 3
                val arrowByIcon = chevron && !arrowByLabel
                val arrow: @Composable () -> Unit = {
                    Icon(if (libraryMenuExpanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp, null,
                        tint = tint, modifier = Modifier.size(12.dp).testTag("library-menu-chevron"))
                }
                // Not clipped: with five pages a cell is nearly square, and a round clip would cut the word's ends.
                Column(Modifier.weight(1f).fillMaxHeight()
                    .semantics {
                        // Without labels the page is named for screen readers only.
                        if (!showLabels) contentDescription = label
                        if (item == NavigationItem.LIBRARY && chosen) stateDescription = libraryState
                    }
                    .selectable(chosen, role = Role.Tab,
                        interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = { onSelect(index) }),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    val icon: @Composable () -> Unit = {
                        Icon(item.icon, null, tint = tint, modifier = Modifier.size(iconSize).graphicsLayer { scaleX = scale; scaleY = scale })
                    }
                    // The spacers mirror the arrow, so the icon or the word stays centred in its cell.
                    if (arrowByIcon) Row(verticalAlignment = Alignment.CenterVertically) { Spacer(Modifier.width(12.dp)); icon(); arrow() }
                    else icon()
                    if (showLabels) {
                        Spacer(Modifier.height(3.dp))
                        if (arrowByLabel) Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(12.dp))
                            NavigationLabel(label, tint, labelSize, Modifier.weight(1f, fill = false))
                            arrow()
                        } else NavigationLabel(label, tint, labelSize, Modifier.padding(horizontal = 2.dp))
                    }
                }
            }
        }
    }
}

/**
 * The size all labels share, so the row reads evenly: the largest step from [maxSize] down to 8 sp at which every
 * word fits its cell. With five pages, German words or large text, the longest word makes them all a little
 * smaller. Library keeps room for its arrow wherever the arrow follows the word (up to three pages), so the size
 * stays put when the arrow comes and goes. If even 8 sp is too wide, the words end in an ellipsis.
 */
@Composable
private fun sharedLabelSize(items: List<NavigationItem>, cell: Dp, maxSize: TextUnit): TextUnit {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = LocalTextStyle.current
    val labels = items.map { stringResource(it.labelRes) }
    return remember(labels, cell, maxSize, style, density) {
        // Each word's room: its cell less the label's padding, and less the arrow and its mirror for Library.
        val room = items.map { item ->
            val arrow = if (item == NavigationItem.LIBRARY && items.size <= 3) 24.dp else 0.dp
            with(density) { (cell - 4.dp - arrow).toPx() }
        }
        var size = maxSize.value
        while (size > 8f && labels.indices.any { measurer.measure(labels[it], style.copy(fontSize = size.sp), maxLines = 1, softWrap = false).size.width > room[it] })
            size -= 0.5f
        size.coerceAtLeast(8f).sp
    }
}

@Composable
private fun NavigationLabel(label: String, tint: Color, fontSize: TextUnit, modifier: Modifier = Modifier) {
    Text(label, modifier, color = tint, fontSize = fontSize, lineHeight = 14.sp, maxLines = 1, softWrap = false,
        overflow = TextOverflow.Ellipsis)
}

@Composable
private fun LibraryShortcutStrip(current: LibraryShortcut, onSelect: (LibraryShortcut) -> Unit, modifier: Modifier = Modifier) {
    val pane = stringResource(R.string.nav_library_views)
    Surface(modifier.testTag("library-shortcut-strip").semantics { paneTitle = pane }, shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 0.dp, shadowElevation = 0.dp) {
        Row(Modifier.padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            LibraryShortcut.entries.forEach { shortcut ->
                val chosen = shortcut == current
                val tint = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                Column(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                    .background(if (chosen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .testTag("library-shortcut-${shortcut.name.lowercase()}")
                    .selectable(chosen, role = Role.RadioButton, interactionSource = remember { MutableInteractionSource() },
                        indication = null, onClick = { onSelect(shortcut) })
                    .padding(horizontal = 1.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(shortcut.icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(shortcut.labelRes), color = tint, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
                }
            }
        }
    }
}
