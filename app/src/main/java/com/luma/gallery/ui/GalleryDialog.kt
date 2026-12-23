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
 * from the bottom edge and back down (full-screen pages such as Settings and the bin). Use it for every dialog and
 * full-screen page.
 *
 * A page that is open again by itself after the app rebuilt its screen (picking a language does that) passes
 * [returnsAfterRestart]: true for as long as it is meant to be open. It then fades in where it is instead of sliding
 * up a second time.
 */
@Composable
internal fun GalleryDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    slideUp: Boolean = false,
    returnsAfterRestart: () -> Boolean = { false },
    content: @Composable () -> Unit,
) {
    // False when the page comes back after a restart. Asked as the state is saved, since a page just closed can still
    // be composed then: nothing is saved for a page that will not come back, or its next opening would find it.
    val opening = rememberSaveable(saver = Saver(save = { if (returnsAfterRestart()) false else null }, restore = { it })) { true }
    Dialog(onDismissRequest, properties) {
        WindowAnimationFollowsSetting(
            when {
                !slideUp -> null
                opening -> R.style.PageSlideAnimation
                else -> R.style.PageSlideAnimation_Restored
            },
        )
        content()
    }
}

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
