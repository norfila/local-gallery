# Changelog

## [0.25.0] - 2026-12-14

### Added
- Sharp zoom: zoomed in, the part of a photo on screen sharpens a moment after you stop, read from the file at full detail, and you can zoom to twice the photo's real size (at least 5×). It works for JPEG, PNG and WebP photos. **Settings / Appearance / Sharp zoom** turns it off.
- **Settings / Appearance / Animations** (on by default): Settings and the bin slide up from the bottom, other pages and dialogs fade. Switched off, they appear at once.
- Closing a photo or video: swiped down, it follows your finger, shrinks and flies back into its small picture in the library. It follows that small picture when the page is scrolled meanwhile, and the page reacts to a tap from the moment you let go.
- Map:
  - Bubbles fly apart and together as they split and merge.
  - The maximized map grows in and shrinks back, and the map stays in view while it changes size. Before, it was empty for a moment.

### Changed
- Zoomed in, dragging moves a photo up to its edges and never past them.
- A tap on a page that is still moving a little after a swipe opens the photo under your finger. On a page that is still fast, a tap only stops it, as before.
- The neighbours of an opened photo are prepared ahead, so paging to them shows them sooner.
- Small pictures appear softly when they have to be read first, and the library is read faster at start.
- The widget sizes are offered as the shapes they take on the home screen.

### Fixed
- An album just opened showed the library's first photos for a moment.
- A video showed its first picture stretched over the whole screen for a moment when it was opened.
- Selecting several photos with a long press and a drag missed photos at the right edge of the last column.

## [0.24.1] - 2026-12-11

### Fixed
- Sheets (Settings, layouts, album options, statistics sections, places on the map):
  - A sheet that nearly fills the screen no longer jumps while you drag it.
  - Scrolling a sheet's list back to the top no longer closes the sheet; a new swipe down does.
  - The dark shade behind a sheet leaves together with it instead of lingering for half a second.
  - A tap right after a sheet closes reaches the page. Before, taps were lost for up to half a second, so a Settings row sometimes did not open again.
  - A sheet can be swiped away while it is still opening, and after a swipe it leaves as quickly as with the close button or Back.
- Menus (Start page, Language, sort order, filter comparison) open again at once after they close.
- Thumbnails no longer load again when you come back to the library, for example from Albums.
- Map:
  - A tap on a photo bubble or pin opens it about a quarter of a second sooner. A double tap on one opens it too, instead of zooming; elsewhere a double tap still zooms.
  - A photo opened from a bubble pages only through that place's photos, and Back returns to the bubble's sheet as you left it, scrolled to the last photo you looked at.

### Changed
- Map: the compass is smaller and sits centered below the full-screen button. The button that fits all photo locations shows four arrows instead of a crosshair, which looked like "my location".
- Menus have the same small gap around their entries on all sides, with corners to match. The selection bubble in the navigation bar has the same gap to the bar's edge on all sides.

## [0.24.0] - 2026-12-08

### Added
- Favorites: a heart in the photo viewer and the selection bar, a small heart on tiles, a Favorites page in the side menu and a Favorites filter. Gallery keeps them itself, so a heart is instant; on Android 11 and newer, Settings syncs them with Android's own favorite mark, so other gallery apps see them too. A sheet explains the sync and shows what it would change before it starts. The sync also removes marks Gallery added whose heart is gone, and leaves marks set by other apps alone.
- Statistics page in the side menu: photos and videos per year and month, places and countries, cameras, lenses, ratings, ISO, aperture, focal length, resolution, largest folders and file types. It follows the search and filters, and a tap on a line opens those photos. You choose which sections to see; the photography details (ratings, lenses, ISO, aperture, focal length, resolution) start switched off.
- Settings / Navigation bar: choose which pages the bar at the bottom holds (Library plus up to four of Albums, Favorites, Map, Countries and Statistics), hide the labels under the icons for a lower bar, and pick its size.

### Changed
- The starred filter combinations in the search are now called saved searches, so they are not confused with favorite photos. Existing ones are kept.
- Scan library in Settings opens a short sheet that says what a scan does, and the scan starts from its button. Like every row with an arrow, a tap on the row no longer starts anything by itself.

### Fixed
- A library refresh keeps the details already read instead of briefly emptying them, and coming back from one of Android's own screens no longer reloads the whole library.
- When reading photo details took longer than a moment (first start, large libraries), the library stopped showing new details after the first batch until the next refresh, so ratings, GPS and cameras could be missing.
- Opening the app no longer shows the library without its location pins, ratings and cameras for a moment: details read before come back with the first list, all at once, and only new or changed files are read again.
- Returning to the app after Android closed it in the background no longer shows "0 photos" and the empty-library message for a moment before the photos appear.

## [0.23.0] - 2026-11-22

### Added
- Choose the app language in Settings (English, Deutsch or the phone's language); on Android 13 and newer it also appears in Android's per-app language setting.
- Light, Dark and System shown as small pictures of the library.
- Ten color palettes, including the phone's wallpaper colors (Android 12 and newer); Sage stays the default.
- Pure black background for dark mode.
- Website and source code links in Settings; About says the app is open source.
- The full version is published as a signed APK on GitHub Releases.

### Changed
- Photo and folder layout are set on their pages (the button beside the item count) and no longer in Settings.
- Language and Start page open their list wherever the row is tapped.

### Fixed
- Highlighted entries (the current choice in menus, selected rows) stay readable with every palette, including wallpaper colors that make highlights light in dark mode.

### Removed
- Location access from the app's permissions. The map library declared it; the app never used it and only reads where photos were taken.

## [0.22.0] - 2026-11-21

First public release of the source code.
