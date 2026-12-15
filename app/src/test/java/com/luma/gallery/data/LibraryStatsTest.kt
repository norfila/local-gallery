package com.luma.gallery.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LibraryStatsTest {
    private val zone = ZoneId.systemDefault()
    private var nextId = 1L

    private fun item(
        date: LocalDate = LocalDate.of(2024, 6, 15),
        camera: String = "Pixel 10",
        lens: String = "",
        rating: Int = 0,
        iso: Int? = 100,
        aperture: Double? = 1.68,
        focal: Double? = 6.9,
        gps: Pair<Double, Double>? = null,
        folderKey: String = "external:DCIM/Camera/",
        folder: String = "Camera",
        size: Long = 3_000_000,
        mime: String = "image/jpeg",
        width: Int = 4000,
        height: Int = 3000,
        duration: Long = 0,
        scanned: Boolean = true,
        favorite: Boolean = false,
    ): Photo {
        val id = nextId++
        return Photo(
            id = id, uri = "content://media/$id", name = "IMG_$id.jpg", folder = folder, folderKey = folderKey,
            dateTaken = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), width = width, height = height, size = size,
            mimeType = mime, rating = rating, camera = camera, lens = lens, iso = iso, aperture = aperture, focalLength = focal,
            latitude = gps?.first, longitude = gps?.second, metadataLoaded = scanned, durationMillis = duration, favorite = favorite,
        )
    }

    private val library = listOf(
        item(date = LocalDate.of(2023, 12, 31), rating = 5, gps = 47.27 to 11.40, iso = 64, favorite = true),
        item(date = LocalDate.of(2024, 1, 1), rating = 5, gps = 52.52 to 13.40, camera = "pixel 10", iso = 800),
        item(date = LocalDate.of(2024, 1, 31), rating = 2, gps = 0.0 to -30.0, iso = 3200, aperture = 2.2),
        item(date = LocalDate.of(2024, 2, 1), camera = "Canon EOS R6", lens = "RF 35mm F1.8", iso = 12_800, aperture = 1.8, focal = 35.0,
            folderKey = "external:DCIM/Travel/", folder = "Travel", size = 20_000_000, mime = "image/x-canon-cr3", width = 6000, height = 4000),
        item(date = LocalDate.of(2024, 7, 4), camera = "", iso = null, aperture = null, focal = null, mime = "video/mp4",
            size = 90_000_000, width = 1920, height = 1080, duration = 61_000),
        item(date = LocalDate.of(2025, 3, 3), camera = "", iso = null, aperture = null, focal = null, scanned = false, favorite = true),
    )

    private fun stats(photos: List<Photo> = library) = libraryStats(photos, { latitude, _ ->
        when { latitude > 50 -> "DE"; latitude > 40 -> "AT"; else -> null }
    }, zone)

    @Test fun overviewCountsEverything() {
        val stats = stats()
        assertEquals(6, stats.total)
        assertEquals(5, stats.photos)
        assertEquals(1, stats.videos)
        assertEquals(3_000_000L * 4 + 20_000_000 + 90_000_000, stats.bytes)
        assertEquals(61_000L, stats.videoMillis)
        assertEquals(5, stats.scanned)
        assertEquals(library.minOf { it.dateTaken }, stats.oldest)
        assertEquals(library.maxOf { it.dateTaken }, stats.newest)
        assertEquals(0, stats.undated)
    }

    @Test fun yearsAndMonthsFollowTheCalendarAndNewestComesFirst() {
        val years = stats().years
        assertEquals(listOf(2025, 2024, 2023), years.map { it.year })
        assertEquals(listOf(1, 4, 1), years.map { it.count })
        val year2024 = years.single { it.year == 2024 }
        assertEquals(listOf(1 to 2, 2 to 1, 7 to 1), year2024.months.map { it.month to it.count })
    }

    @Test fun undatedItemsStayOutOfTheDateRange() {
        val stats = stats(library + item().copy(dateTaken = 0))
        assertEquals(1, stats.undated)
        assertEquals(library.minOf { it.dateTaken }, stats.oldest)
        assertEquals(6, stats.years.sumOf { it.count })
    }

    /** A tap opens the library with the line's filter, which must show the number the line promised. */
    @Test fun everyLineCountsWhatItsFilterShows() {
        val scanned = library.filter { it.metadataLoaded }
        val stats = stats(scanned)
        val lines = buildList {
            stats.years.forEach { year -> add(year.count to year.filter); year.months.forEach { add(it.count to it.filter) } }
            add(stats.withLocation.count to stats.withLocation.filter!!)
            add(stats.withoutLocation.count to stats.withoutLocation.filter!!)
            add(stats.favorites.count to stats.favorites.filter!!)
            (stats.cameras + stats.ratings + stats.iso + stats.apertures + stats.focalLengths + stats.resolutions + stats.folders)
                .forEach { add(it.count to it.filter!!) }
        }
        lines.forEach { (count, filter) -> assertEquals(filter.toString(), count, filter.apply(scanned).size) }
    }

    @Test fun camerasIgnoreCaseAndSkipBlankNames() {
        val cameras = stats().cameras
        assertEquals(listOf("Pixel 10" to 3, "Canon EOS R6" to 1), cameras.map { it.name to it.count })
        assertEquals("Pixel 10", cameras.first().filter!!.camera)
        assertEquals(listOf("RF 35mm F1.8"), stats().lenses.map { it.name })
        assertNull(stats().lenses.single().filter)
    }

    @Test fun detailsOfUnreadItemsAreNotCounted() {
        val stats = stats()
        // The unread photo looks unrated and without GPS, but nobody knows yet.
        assertEquals(listOf("5" to 2, "2" to 1, "0" to 2), stats.ratings.map { it.name to it.count })
        assertEquals(3, stats.withLocation.count)
        assertEquals(2, stats.withoutLocation.count)
    }

    @Test fun favoritesCountBeforeDetailsAreRead() {
        // Hearts come with the library itself, so the unread item counts too.
        assertEquals(2, stats().favorites.count)
        assertEquals(2, stats().favorites.filter!!.apply(library).size)
    }

    @Test fun countriesCountMatchedCoordinatesOnly() {
        assertEquals(listOf("AT" to 1, "DE" to 1), stats().countries!!.map { it.key to it.count })
    }

    @Test fun theQuickFirstLookLeavesOnlyTheCountriesUncounted() {
        val quick = libraryStats(library, countryOf = null, zone = zone)
        assertEquals(null, quick.countries)
        assertEquals(stats().copy(countries = null), quick)
    }

    @Test fun rangesCoverEveryValueOnce() {
        // ISO 64, 800, 3200 and 12800; the empty 200–799 range is left out.
        val iso = stats().iso
        assertEquals(listOf(null to 200.0, 800.0 to 3200.0, 3200.0 to null), iso.map { it.low to it.high })
        assertEquals(listOf(1, 1, 2), iso.map { it.count })
        val resolutions = stats().resolutions
        assertEquals(library.size, resolutions.sumOf { it.count })
        assertTrue(resolutions.all { it.count > 0 })
    }

    @Test fun exactValuesShowTheMostUsedFirst() {
        assertEquals(listOf("1.68" to 2, "1.8" to 1, "2.2" to 1), stats().apertures.map { it.name to it.count })
        assertEquals(listOf("6.9" to 3, "35" to 1), stats().focalLengths.map { it.name to it.count })
    }

    @Test fun foldersAreToldApartByKeyAndSortedBySize() {
        val sameName = item(folderKey = "sdcard:DCIM/Camera/", folder = "Camera", size = 1)
        val folders = stats(library + sameName).folders
        assertEquals(listOf("external:DCIM/Camera/", "external:DCIM/Travel/", "sdcard:DCIM/Camera/"), folders.map { it.key })
    }

    @Test fun fileTypesUseFamiliarNames() {
        assertEquals("JPEG", fileType("image/jpeg"))
        assertEquals("HEIC", fileType("image/heif"))
        assertEquals("MOV", fileType("video/quicktime"))
        assertEquals("CANON-CR3", fileType("image/x-canon-cr3"))
        assertEquals("SVG", fileType("image/svg+xml"))
        assertEquals(listOf("JPEG" to 4, "CANON-CR3" to 1, "MP4" to 1), stats().fileTypes.map { it.name to it.count })
    }

    @Test fun numbersReadLikeTheFilterChips() {
        assertEquals("35", formatNumber(35.0))
        assertEquals("1.68", formatNumber(1.68))
        assertEquals("6.9", formatNumber(6.8999996))
    }
}
