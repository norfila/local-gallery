package com.luma.gallery.ui

import androidx.compose.runtime.compositionLocalOf

/**
 * Whether Animations is on in Settings. It covers the step from one window to another: while it is on, full-screen
 * pages and dialogs open and close with an animation (Settings and the bin slide up from the bottom edge, the others
 * have Android's short fade); while it is off, they appear and go at once (see [GalleryDialog]). Motion within a
 * window is not affected and follows Android's own animation settings either way: loading circles, the side menu,
 * sheets, zooming.
 *
 * Three motions within a window follow the switch as well, because they were asked for that way: a photo swiped down
 * going back into its small picture or back into place (see [PhotoViewer]), the map's bubbles flying apart and
 * together as they split and merge (see [BubbleMotion]), and a small picture that still has to be read appearing
 * softly (see thumbnailRequest). While it is off, the viewer closes, the photo returns, the bubbles change and the
 * small pictures appear at once.
 */
internal val LocalAnimations = compositionLocalOf { true }
