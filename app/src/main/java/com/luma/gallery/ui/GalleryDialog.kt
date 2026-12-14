package com.luma.gallery.ui

import androidx.annotation.StyleRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.luma.gallery.R

/**
 * Compose's [Dialog], with its window animation following the Animations setting: with it off, the window appears and
 * goes at once. With it on, the window has Android's short fade as it opens and closes, or with [slideUp] it slides up
 * from the bottom edge and back down (the full-screen pages Settings and the bin), or with [grow] it grows the last bit
 * from the middle as it fades in and shrinks back as it goes (the maximized map, which takes over from a card nearly as
 * large). Use it for every dialog and full-screen page.
 */
@Composable
internal fun GalleryDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    slideUp: Boolean = false,
    grow: Boolean = false,
    content: @Composable () -> Unit,
) {
    // False when the window comes back after the app rebuilt its screen (picking a language does that): it was open
    // already, so a page that slides up fades in where it is instead of sliding up again.
    val opening = rememberSaveable(saver = OpeningSaver) { true }
    Dialog(onDismissRequest, properties) {
        WindowAnimationFollowsSetting(
            when {
                grow -> R.style.PageGrowAnimation
                !slideUp -> null
                opening -> R.style.PageSlideAnimation
                else -> R.style.PageSlideAnimation_Restored
            },
        )
        if (grow) NothingBehindIsDarkened()
        content()
    }
}

/**
 * Inside a dialog's content: the page behind the window is not darkened. A window that covers the whole screen hides
 * the dark anyway, except as a rim around it while it grows in or shrinks away.
 */
@Composable
private fun NothingBehindIsDarkened() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect { window.setDimAmount(0f) }
}

/** Saved as false: a window that is restored was open before. */
private val OpeningSaver = Saver<Boolean, Boolean>(save = { false }, restore = { it })

/** Material's [AlertDialog] as a [GalleryDialog]. The parameters are Material's. */
@Composable
internal fun GalleryAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        // Material builds the dialog's content itself; every slot is composed inside the dialog's window, and this
        // is the one slot every dialog has.
        confirmButton = { WindowAnimationFollowsSetting(); confirmButton() },
        modifier = modifier, dismissButton = dismissButton, icon = icon, title = title, text = text, shape = shape,
        containerColor = containerColor, iconContentColor = iconContentColor, titleContentColor = titleContentColor,
        textContentColor = textContentColor, tonalElevation = tonalElevation, properties = properties,
    )
}

/**
 * Inside a dialog's content: no window animation while Animations is off; while it is on, [own] (a style with the
 * window's enter and exit animations) or else the theme's.
 */
@Composable
private fun WindowAnimationFollowsSetting(@StyleRes own: Int? = null) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val animations = LocalAnimations.current
    // The animation, also to put back when the setting is switched on while the dialog is open (it is in Settings).
    val chosen = remember(window) { own ?: window.attributes.windowAnimations }
    // The first run comes right after the first composition, before the window's first frame, so the window also
    // opens with the chosen animation, or without one.
    SideEffect {
        val wanted = if (animations) chosen else 0
        if (window.attributes.windowAnimations != wanted) window.setWindowAnimations(wanted)
    }
}
