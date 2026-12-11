package com.luma.gallery.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.window.PopupProperties

/** Gap between a [GalleryMenu]'s edge and its items, the same on all four sides. */
private val MenuInset = 6.dp

/** Corners of a highlighted [GalleryMenuChoice]. */
private val MenuItemRadius = 14.dp

/** Material keeps this much above and below a menu's items, more than [MenuInset] at the sides. */
private val MaterialMenuVerticalPadding = 8.dp

/**
 * The app's dropdown menu, for every list of choices. Its corners are those of the highlighted item plus the gap
 * between them ([MenuItemRadius] + [MenuInset]), and that gap is the same above, below and beside the items, so a
 * highlight follows the menu's outline at an even distance.
 *
 * While it closes, taps go to the page beneath, so the row that opened it opens it again at once (as with
 * [GallerySheet]); otherwise its fading window took them for about 0.2 s.
 */
@Composable
internal fun GalleryMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.trimVerticalPadding(MaterialMenuVerticalPadding - MenuInset),
        properties = PopupProperties(focusable = expanded),
        shape = RoundedCornerShape(MenuItemRadius + MenuInset),
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, colors.outlineVariant),
        content = content,
    )
}

/** One choice in a [GalleryMenu]; the [selected] one is highlighted and checked. */
@Composable
internal fun GalleryMenuChoice(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val colors = MaterialTheme.colorScheme
    // Text on the highlight uses its own colour: Android's colours only promise contrast for that pair.
    val onChoice = if (selected) colors.onPrimaryContainer else colors.onSurface
    Surface(Modifier.padding(horizontal = MenuInset), shape = RoundedCornerShape(MenuItemRadius),
        color = if (selected) colors.primaryContainer else Color.Transparent, contentColor = onChoice) {
        DropdownMenuItem(
            text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
            onClick = onClick,
            modifier = modifier.clip(RoundedCornerShape(MenuItemRadius)).semantics { this.selected = selected },
            leadingIcon = icon?.let { { Icon(it, null, Modifier.size(20.dp), tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant) } },
            // Always there, so every line keeps room for the check and the texts stay aligned.
            trailingIcon = { if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp)) },
            contentPadding = PaddingValues(horizontal = 12.dp),
            colors = MenuDefaults.itemColors(textColor = onChoice, trailingIconColor = onChoice),
        )
    }
}

/**
 * Takes [trim] off the padding Material puts above and below the menu's items: the content keeps its size, the menu
 * gets shorter by twice [trim], and the content moves up into it. Only that empty padding passes the menu's edge.
 */
private fun Modifier.trimVerticalPadding(trim: Dp) = layout { measurable, constraints ->
    val px = trim.roundToPx()
    val placeable = measurable.measure(constraints.offset(vertical = 2 * px))
    layout(placeable.width, (placeable.height - 2 * px).coerceAtLeast(0)) { placeable.place(0, -px) }
}
