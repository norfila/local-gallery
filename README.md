# Local Gallery

A calm, fast gallery for the photos and videos on your Android phone. Everything stays on the device: no account, no ads, no analytics, and nothing is uploaded.

<p>
  <img src="docs/screenshots/library.png" width="240" alt="Library with photos grouped by month, star ratings and location markers">
  <img src="docs/screenshots/map.png" width="240" alt="Map with photo clusters around the world">
  <img src="docs/screenshots/details.png" width="240" alt="Photo viewer with the details panel open">
</p>

## Features

- Photos, videos and folders by month, as grid, masonry or list
- Search and filters for rating, camera, date, GPS, size and exposure, kept as saved searches
- Favorites with a heart, and a statistics page for the library
- Map of where photos were taken, with a simple and a satellite view
- Photos grouped by country, worked out on the phone without an online service
- Albums without copying files, linked folders and home-screen widgets
- Viewer with sharp zoom, video playback, animated GIFs and full photo details
- Edit photos (crop, colors, filters, drawing, text, hiding parts) and cut videos, saved as a copy or in place of the original
- Move or copy files between folders with undo, a bin with restore (Android 11+) and a separate page for hidden media
- Light, dark or pure black, ten color palettes, in English or German

More detail: [docs/guide.md](docs/guide.md)

## A closer look

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/search.png" width="240" alt="Search page with a rating filter, a saved search and the most used filters"><br>Filters and saved searches</td>
    <td align="center" width="33%"><img src="docs/screenshots/albums.png" width="240" alt="Four albums with their cover photos"><br>Albums without copying files</td>
    <td align="center" width="33%"><img src="docs/screenshots/widgets.png" width="240" alt="Home screen with four album widgets in two sizes"><br>Album widgets on the home screen</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/countries.png" width="240" alt="Countries page with one cover photo per country"><br>Photos by country, worked out offline</td>
    <td align="center"><img src="docs/screenshots/statistics.png" width="240" alt="Statistics page with a graph of the photos by year, storage and places"><br>Statistics for the library</td>
    <td align="center"><img src="docs/screenshots/editor.png" width="240" alt="Photo editor with a text and a red circle drawn around the sun"><br>Crop, filter, draw, write and hide parts</td>
  </tr>
</table>

<p align="center">
  <img src="docs/screenshots/themes.png" width="720" alt="The library in light, dark and pure black">
</p>

<p align="center">
  <img src="docs/screenshots/tablet.png" width="720" alt="The library on a 10-inch tablet in landscape, six photos per row"><br>
  Made for tablets too
</p>

## Install

- **Google Play:** [Local Gallery](https://play.google.com/store/apps/details?id=com.norfila.gallery).
- **Full version (APK):** download `Gallery-<version>.apk` from [Releases](https://github.com/norfila/local-gallery/releases). It installs as **Gallery** next to the Play version and can also use "All files access" for the Hidden page, which Google Play does not allow. Android asks once to allow installing from your browser or file manager.

Android 8.0 or newer. The app is in English and German; it follows the phone's language or the one chosen in Settings.

## Permissions

- **Photos and videos** (media or storage access): to show and manage your library.
- **Photo locations** (`ACCESS_MEDIA_LOCATION`): to read GPS from photos for the map and countries. The app never asks for your current location.
- **Internet**: only for the online map, and only after you agree to load it.
- **Network state** (`ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`): declared for the map library, which checks whether the phone is online. Android grants both at install, without asking.
- **Media management** (`MANAGE_MEDIA`, Android 12+, optional): moves and deletes without Android asking each time.
- **Wallpaper**: to set a photo as wallpaper.
- **All files access** (sideloaded full version only, optional): for the Hidden page.

The privacy policy is in [docs/privacy](docs/privacy/privacy-policy.html) and inside the app under Settings.

## Build from source

Requires JDK 21 and the Android SDK (API level 36). On Windows:

```powershell
.\gradlew.bat :app:assembleFullDebug
```

On macOS or Linux, `./gradlew :app:assembleFullDebug`. The APK is written to `app/build/outputs/apk/full/debug/`. The project builds two versions, a sideloaded one and the Google Play one; tests, signing and the build script are described in [docs/development.md](docs/development.md).

## License

GPL-3.0-or-later. Copyright © 2026 Norfila. See [LICENSE](LICENSE).

Country borders: [Natural Earth](https://www.naturalearthdata.com/) (public domain). Map: [OpenFreeMap](https://openfreemap.org/), © OpenMapTiles, © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Satellite view: EOxCloudless by EOX IT Services GmbH, contains modified Copernicus Sentinel data 2025, [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/).
