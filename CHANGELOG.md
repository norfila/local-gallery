# Changelog

## [Unreleased]

### Added
- Statistics page in the side menu: photos and videos per year and month, places and countries, cameras, lenses, ratings, ISO, aperture, focal length, resolution, largest folders and file types. It follows the search and filters, and a tap on a line opens those photos.

### Fixed
- When reading photo details took longer than a moment (first start, large libraries), the library stopped showing new details after the first batch until the next refresh, so ratings, GPS and cameras could be missing.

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
