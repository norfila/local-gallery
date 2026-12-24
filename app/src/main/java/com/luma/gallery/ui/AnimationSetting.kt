package com.luma.gallery.ui

import androidx.compose.runtime.compositionLocalOf

/**
 * Whether Animations is on in Settings. It covers the step from one window to another: while it is on, full-screen
 * pages and dialogs open and close with an animation (Settings and the bin slide up from the bottom edge, the others
 * have Android's short fade); while it is off, they appear and go at once (see [GalleryDialog]). Motion within a
 * window is not affected and follows Android's own animation settings either way: loading circles, the side menu,
 * sheets, zooming.
 *
 * Four motions within a window follow the switch as well, because they were asked for that way: a photo swiped down
 * going back into its small picture or back into place (see [PhotoViewer]), the map's bubbles flying apart and
 * together as they split and merge (see [BubbleMotion]), a small picture that still has to be read appearing softly (see
 * thumbnailRequest), and the pictures of a page resizing with two fingers (see [ResizedLists]). While it is off, the
 * viewer closes, the photo returns, the bubbles change, the small pictures appear and the number in a row changes at
 * once.
 */
internal val LocalAnimations = compositionLocalOf { true }
