# Changelog

## [Unreleased]

### Changed
- **Privacy policy:** rewritten and shorter. It says what matters most: your rights, what is stored, what leaves the device and who to ask.

## [0.29.0] - 2026-12-29

### Added
- **Edit photos** in a new window with six tools:
  - **Crop** freely or to a fixed shape, rotate and mirror.
  - **Adjust** brightness, contrast, color, warmth and tint.
  - **Filters:** seven looks with a strength.
  - **Draw** with pen, highlighter, arrow, rectangle, circle and eraser.
  - **Text** written directly on the photo; drag it to move it, use two fingers to resize and turn it.
  - **Hide:** cover, blur or pixelate parts of a photo. The saved photo no longer contains what was there. Use Cover for writing and codes.
- **Cut videos:** Edit below a video cuts off its start and end, exact to the picture.
- **Replace the original** when saving (Android 11 and newer), or save a copy as before. A replaced photo or video keeps its name, folder, date, albums and heart; the old one goes to the bin for 30 days.
- Statistics: photos by year as a graph. Tap a year to filter the library by it, or zoom in with two fingers to see its months.

### Changed
- Edited photos are saved in full size instead of at most 4,096 pixels, and keep their rating, title, keywords and camera details. Ultra HDR photos keep their HDR effect on Android 14 and newer.
- Edited copies are saved in the folder of the original. Where Android does not allow that, they go to Pictures/Gallery or Movies/Gallery, and the note after saving says so.
- Photos, folders, albums and countries resize with your fingers when you pinch or spread, instead of jumping from one number in a row to the next.
- The bin shows what was deleted last first, without days on the photos. Select items to see on which day they will be deleted forever.

### Fixed
- Tapping the preview in a camera app right after the shot could open the library instead of the photo. Gallery now waits until the photo is saved, and it also understands the older request many cameras send.
- After saving an edited copy, swiping to the other photos did not work until the photo was closed and opened again.

## [0.28.0] - 2026-12-24

### Added
- **Copy** photos and videos into one or several folders at once. "Move to folder" is now **Move or copy**: the originals stay where they are, a file with the same name is never overwritten, and **Undo** removes the copies.
- Folders, albums and countries: pinch or spread two fingers to change how many are in a row, as with photos. It also works where you choose a folder or an album.
- Tapping the view name above the photos ("All items") opens the choice of view.

### Changed
- **Move or copy** and **Add to album** look like your Folders page: grid or list, how many in a row, corners and numbers.
- In the bar for selected photos, the button for moving and copying says **To folder**.
- The notes after moving, and after removing photos from an album, go sooner.

### Fixed
- Photos in another app's folder, such as WhatsApp's, could not be moved because Android refused it (Android 11 and newer). Gallery now copies such a photo, checks the copy and deletes the original once the Undo note is gone.
- After the app had rebuilt its screen, for example after a language change, pages such as Settings opened without sliding up.

## [0.27.0] - 2026-12-20

### Added
- Deleting: the note after a delete has **Undo**, which puts the photos back from the bin. Android may ask first, as it does for the delete, unless Gallery is allowed to manage media. Items deleted for good (hidden files, Android 10 and older) cannot be undone.

### Changed
- Photos deleted one after another share one note that counts them ("3 items moved to the bin") instead of a queue of notes, and the note goes after about 2.5 seconds.
- **Pure black** is greyed out in Light mode, where it changes nothing. In System mode a line says it applies when the phone is in dark mode.

### Fixed
- A deleted photo could show up in the library again for a while, when the library was being read at the moment of the delete. Tapping it then opened nothing.
- The note after a delete hid behind a photo opened next and showed again on the way back. It now goes away when a photo is opened.

## [0.26.0] - 2026-12-16

### Added
- Albums:
  - Inside an album, the view name in the info line switches between All items, Photos, Videos and Folders. Each album remembers the view you chose.
  - Linked folders open on a page of their own. Each folder shows its newest photo and how many it holds, biggest first, with subfolders inside their folder; a tap links or unlinks it at once. A search appears when there are many folders.
- Folders, albums and countries share one arrangement: grid or list, how many per row, rounded or square corners, and whether the number of items shows. It opens from the button beside the title on each of these pages.
- Navigation bar: **Settings / Navigation bar** lets you drag the pages into any order, Library included.
- Album widget: the widget's settings (touch and hold it, then the settings or edit button) have **Show album name**. Switched off, that widget shows only the picture.
- Map: the map type opens as a card with a small drawing of each type, and the credits open from the (i), which also holds "Map & privacy".

### Changed
- Album covers stay sharp, also from large photos, and appear as fast as the other pictures: Gallery keeps a small copy on the phone.
- Choosing an album cover: the page opens at the current cover and marks it with a ring and a label; a tap sets the cover and the page stays open. The photos show without stars, hearts or location pins there.
- Notes at the bottom of the screen are small cards that fit their text, also on tablets, and can be swiped away. They now show above an open photo too and replace Android's grey bubbles.
- The bin: with items selected, Restore and Delete forever are in the bar at the bottom, as in the library, so the count at the top has room.
- Map:
  - Floating buttons replace the bar at the bottom.
  - Full screen widens the map in place, and the map is kept once opened, so going back to it is instant.
  - With only photos set to turn, the full-screen map turns with the phone too.
- Statistics show at once and the countries follow. Each place's country is kept on the phone, so only new places are looked up.
- The Countries page shows its countries like albums, without the two lines of text under the title.
- The album widget has 18 dp corners, like the widgets of the other Norfila apps.
- "Add photos" and "Choose album cover" slide up like Settings and reach the edges of the screen.

### Fixed
- Delete forever in the bin asked nothing when Gallery was allowed to manage media, because Android then skips its own question. Gallery asks itself in that case.
- The note after syncing favorites with Android showed twice.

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
