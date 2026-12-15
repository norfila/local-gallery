package com.luma.gallery.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * One line of the statistics page. [filter] is the library filter that shows exactly the counted items, so a tap
 * on the line never lands on a different number; lines the library cannot filter by (lens, file type, country)
 * have none. [low] and [high] bound a range line as `low <= value < high`, either side open.
 */
data class StatEntry(
    val key: String,
    val name: String,
    val count: Int,
    val bytes: Long = 0,
    val filter: PhotoQuery? = null,
    val low: Double? = null,
    val high: Double? = null,
)

data class MonthStat(val month: Int, val count: Int, val filter: PhotoQuery)

data class YearStat(val year: Int, val count: Int, val filter: PhotoQuery, val months: List<MonthStat>)

/**
 * Numbers for the statistics page, worked out from the photos on screen. Everything read from inside the files
 * (camera, lens, exposure, rating, GPS) counts only items whose details have been read ([scanned]): until then an
 * item would look unrated and without GPS, which it may not be.
 */
data class LibraryStats(
    val total: Int,
    val photos: Int,
    val videos: Int,
    val bytes: Long,
    val videoMillis: Long,
    val oldest: Long?,
    val newest: Long?,
    val scanned: Int,
    val years: List<YearStat>,
    val undated: Int,
    val withLocation: StatEntry,
    val withoutLocation: StatEntry,
    val favorites: StatEntry,
    /** Null while they are still being counted: looking up countries takes longer than everything else. */
    val countries: List<StatEntry>?,
    val cameras: List<StatEntry>,
    val lenses: List<StatEntry>,
    val ratings: List<StatEntry>,
    val iso: List<StatEntry>,
    val apertures: List<StatEntry>,
    val focalLengths: List<StatEntry>,
    val resolutions: List<StatEntry>,
    val folders: List<StatEntry>,
    val fileTypes: List<StatEntry>,
)

/** Lower bounds of the ISO and resolution ranges; each range ends where the next begins. */
internal val ISO_STEPS = listOf(200.0, 800.0, 3200.0)
internal val MEGAPIXEL_STEPS = listOf(2.0, 8.0, 16.0, 32.0)

/**
 * [countryOf] turns a photo's coordinates into a country code, or null where they match none; it is only called
 * for photos with GPS. Without it the countries are left uncounted (null), for a quick first look. [zone] decides which calendar year and month a photo belongs to, as the date filter does.
 */
fun libraryStats(photos: List<Photo>, countryOf: ((Double, Double) -> String?)?, zone: ZoneId = ZoneId.systemDefault()): LibraryStats {
    val scanned = photos.filter { it.metadataLoaded }
    val dated = photos.filter { it.dateTaken > 0 }
    val located = scanned.filter { it.hasLocation }

    val years = dated.groupBy { it.localDate(zone).year }.map { (year, inYear) ->
        val months = inYear.groupBy { it.localDate(zone).monthValue }.map { (month, inMonth) ->
            val first = LocalDate.of(year, month, 1)
            MonthStat(month, inMonth.size, dateRange(first, first.plusMonths(1).minusDays(1), zone))
        }.sortedBy { it.month }
        YearStat(year, inYear.size, dateRange(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), zone), months)
    }.sortedByDescending { it.year }

    return LibraryStats(
        total = photos.size,
        photos = photos.count { !it.isVideo },
        videos = photos.count { it.isVideo },
        bytes = photos.sumOf { it.size.coerceAtLeast(0) },
        videoMillis = photos.filter { it.isVideo }.sumOf { it.durationMillis.coerceAtLeast(0) },
        oldest = dated.minOfOrNull { it.dateTaken },
        newest = dated.maxOfOrNull { it.dateTaken },
        scanned = scanned.size,
        years = years,
        undated = photos.size - dated.size,
        withLocation = StatEntry("gps", "", located.size, filter = PhotoQuery(hasLocation = true)),
        withoutLocation = StatEntry("no-gps", "", scanned.size - located.size, filter = PhotoQuery(hasLocation = false)),
        // Hearts are read with the library itself, so they count before any details are read.
        favorites = StatEntry("favorites", "", photos.count { it.favorite }, filter = PhotoQuery(favorite = true)),
        countries = if (countryOf == null) null else located.mapNotNull { photo -> countryOf(photo.latitude!!, photo.longitude!!) }
            .groupingBy { it }.eachCount().map { (code, count) -> StatEntry(code, code, count) }.sortedByCount(),
        // The camera filter ignores case and skips blank names, so the lines do the same.
        cameras = scanned.namedGroups({ it.camera }) { name -> PhotoQuery(camera = name) },
        lenses = scanned.namedGroups({ it.lens }),
        // Each line counts what its filter would show; the rating and resolution filters include videos too.
        ratings = scanned.groupBy { it.rating }.filterKeys { it in 0..5 }.map { (stars, rated) ->
            StatEntry("rating-$stars", "$stars", rated.size, filter = PhotoQuery(rules = listOf(rule(MetadataField.RATING, CompareOp.EQUAL, stars.toDouble()))))
        }.sortedByDescending { it.name.toInt() },
        iso = ranges(scanned, MetadataField.ISO, ISO_STEPS),
        apertures = exactValues(scanned, MetadataField.APERTURE),
        focalLengths = exactValues(scanned, MetadataField.FOCAL_LENGTH),
        resolutions = ranges(photos, MetadataField.MEGAPIXELS, MEGAPIXEL_STEPS),
        // Folder names repeat (Camera, Screenshots on different volumes), so a folder is told apart by its key.
        folders = photos.groupBy { it.folderKey }.map { (key, inFolder) ->
            StatEntry(key, inFolder.first().folder.ifBlank { key.substringAfter(':').trimEnd('/').substringAfterLast('/') }, inFolder.size,
                inFolder.sumOf { it.size.coerceAtLeast(0) }, PhotoQuery(folderKey = key))
        }.sortedWith(compareByDescending<StatEntry> { it.bytes }.thenByDescending { it.count }.thenBy { it.name.lowercase() }),
        fileTypes = photos.groupBy { fileType(it.mimeType) }.map { (type, ofType) ->
            StatEntry(type, type, ofType.size, ofType.sumOf { it.size.coerceAtLeast(0) })
        }.sortedByCount(),
    )
}

/** "JPEG", "HEIC", "MP4": the format as people know it, from the MIME type. */
internal fun fileType(mimeType: String): String {
    val subtype = mimeType.substringAfter('/', "").lowercase(Locale.ROOT).removePrefix("x-")
    return when (subtype) {
        "jpeg", "jpg", "pjpeg" -> "JPEG"
        "heic", "heif", "heic-sequence", "heif-sequence" -> "HEIC"
        "webp" -> "WebP"
        "quicktime" -> "MOV"
        "3gpp", "3gpp2" -> "3GP"
        "webm" -> "WebM"
        "x-matroska", "matroska" -> "MKV"
        "dng", "adobe-dng" -> "DNG"
        "" -> "?"
        else -> subtype.substringBefore('+').uppercase(Locale.ROOT)
    }
}

private fun Photo.localDate(zone: ZoneId): LocalDate = Instant.ofEpochMilli(dateTaken).atZone(zone).toLocalDate()

private fun rule(field: MetadataField, op: CompareOp, value: Double, id: Long = 1) = FilterRule(id, field, op, value)

/** The date filter compares whole days, so the first and the last day of the range, both included. */
private fun dateRange(first: LocalDate, last: LocalDate, zone: ZoneId) = PhotoQuery(rules = listOf(
    rule(MetadataField.DATE_TAKEN, CompareOp.GREATER_OR_EQUAL, first.atStartOfDay(zone).toInstant().toEpochMilli().toDouble(), 1),
    rule(MetadataField.DATE_TAKEN, CompareOp.LESS_OR_EQUAL, last.atStartOfDay(zone).toInstant().toEpochMilli().toDouble(), 2),
))

private fun List<StatEntry>.sortedByCount() = sortedWith(compareByDescending<StatEntry> { it.count }.thenBy { it.name.lowercase() })

/** Groups by a name, ignoring case; each line shows the spelling most items use. */
private fun List<Photo>.namedGroups(name: (Photo) -> String, filterFor: ((String) -> PhotoQuery)? = null): List<StatEntry> =
    filter { name(it).isNotBlank() }.groupBy { name(it).lowercase(Locale.ROOT) }.map { (key, named) ->
        val spelling = named.groupingBy(name).eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).first().key
        StatEntry(key, spelling.trim(), named.size, filter = filterFor?.invoke(spelling))
    }.sortedByCount()

private fun ranges(photos: List<Photo>, field: MetadataField, steps: List<Double>): List<StatEntry> {
    val values = photos.mapNotNull { field.value(it) }
    val bounds = listOf(null) + steps + listOf(null)
    return bounds.zipWithNext().mapNotNull { (low, high) ->
        val count = values.count { (low == null || it >= low) && (high == null || it < high) }
        if (count == 0) return@mapNotNull null
        val rules = listOfNotNull(
            low?.let { rule(field, CompareOp.GREATER_OR_EQUAL, it, 1) },
            high?.let { rule(field, CompareOp.LESS, it, 2) },
        )
        StatEntry("${field.name}-${low ?: ""}-${high ?: ""}", "", count, filter = PhotoQuery(rules = rules), low = low, high = high)
    }
}

/** Phones and lenses use a few fixed values, so each value is a line, filtered exactly as it is stored. */
private fun exactValues(photos: List<Photo>, field: MetadataField): List<StatEntry> =
    photos.mapNotNull { field.value(it) }.groupingBy { it }.eachCount().map { (value, count) ->
        StatEntry("${field.name}-$value", formatNumber(value), count, filter = PhotoQuery(rules = listOf(rule(field, CompareOp.EQUAL, value))), low = value)
    }.sortedWith(compareByDescending<StatEntry> { it.count }.thenBy { it.low })

/** Like the filter chips: whole numbers without decimals, others with at most two. */
internal fun formatNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString()
    else String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
