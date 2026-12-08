# Changelog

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
