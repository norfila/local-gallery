package com.luma.gallery.image

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.luma.gallery.data.MetadataRating
import com.luma.gallery.data.Photo
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/** The details in a photo's file that go into its edited version. */
internal class PhotoDetails(val attributes: Map<String, String>, val xmp: String?, val rating: Int?)

/**
 * Reads what [photo] says about itself: date, camera, exposure, place, rating, title and keywords. Not taken over are its
 * size, orientation and preview picture, which change with editing, and the camera maker's own notes, which only the maker
 * can read. Null when the file cannot be read. With [needsLocation] also when Android would hand it out without the place.
 */
internal fun readPhotoDetails(context: Context, photo: Photo, needsLocation: Boolean): PhotoDetails? {
    val uri = Uri.parse(photo.libraryUri ?: photo.uri)
    val exact = if (uri.authority == MediaStore.AUTHORITY && Build.VERSION.SDK_INT >= 29) MediaStore.setRequireOriginal(uri) else uri
    val sources = if (needsLocation) listOf(exact) else listOf(exact, uri, Uri.parse(photo.uri)).distinct()
    val source = sources.firstOrNull { runCatching { context.contentResolver.openInputStream(it)?.use { true } }.getOrNull() == true } ?: return null
    return runCatching {
        val exif = context.contentResolver.openInputStream(source)!!.use(::ExifInterface)
        val attributes = LinkedHashMap<String, String>()
        plainTags.forEach { tag -> exif.getAttribute(tag)?.let { attributes[tag] = it } }
        // ExifInterface reads and writes these letter by letter in ASCII: anything else would come out as "?".
        writtenTags.forEach { tag ->
            val bytes = exif.getAttributeBytes(tag) ?: return@forEach
            if (bytes.none { it < 0 }) exif.getAttribute(tag)?.let { attributes[tag] = it }
        }
        commentTags.forEach { tag ->
            val bytes = exif.getAttributeBytes(tag) ?: return@forEach
            if (bytes.size > 8 && bytes.none { it < 0 } && String(bytes, 0, 8, Charsets.US_ASCII) == ASCII_COMMENT)
                String(bytes, 8, bytes.size - 8, Charsets.US_ASCII).trimEnd('\u0000', ' ').takeIf(String::isNotEmpty)?.let { attributes[tag] = ASCII_COMMENT + it }
        }
        keepDate(attributes, photo.dateTaken)
        val xmp = exif.getAttributeBytes(ExifInterface.TAG_XMP)?.takeIf { it.size <= MetadataRating.MAX_METADATA_BYTES }?.toString(Charsets.UTF_8)
        val rating = xmp?.let(MetadataRating::fromXmp)
            ?: runCatching { context.contentResolver.openInputStream(source)?.use(MetadataRating::fromContainer) }.getOrNull()
            ?: photo.embeddedRating.takeIf { it > 0 }
        PhotoDetails(attributes, xmp, rating)
    }.getOrNull()
}

/**
 * Writes the time so that Android reads the date [dateTaken] from it again. Without a time zone in the file, Android
 * guesses it from the day the file was changed, which is now another one; without a date it would take that day itself.
 */
internal fun keepDate(attributes: MutableMap<String, String>, dateTaken: Long) {
    if (dateTaken <= 0) return
    val taken = Instant.ofEpochMilli(dateTaken)
    val written = attributes[ExifInterface.TAG_DATETIME_ORIGINAL]?.let { runCatching { LocalDateTime.parse(it.trim(), exifTime) }.getOrNull() }
    if (written == null) {
        val local = taken.atZone(java.time.ZoneId.systemDefault())
        attributes[ExifInterface.TAG_DATETIME_ORIGINAL] = local.format(exifTime)
        attributes[ExifInterface.TAG_OFFSET_TIME_ORIGINAL] = local.format(exifZone)
        attributes.remove(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL)
        if (dateTaken % 1000 != 0L) attributes[ExifInterface.TAG_SUBSEC_TIME_ORIGINAL] = "%03d".format(java.util.Locale.ROOT, dateTaken % 1000)
    } else if (attributes[ExifInterface.TAG_OFFSET_TIME_ORIGINAL].isNullOrBlank()) {
        val seconds = written.toEpochSecond(ZoneOffset.UTC) - taken.epochSecond
        if (seconds % (15 * 60) == 0L && abs(seconds) <= 14 * 3600)
            attributes[ExifInterface.TAG_OFFSET_TIME_ORIGINAL] = exifZone.format(ZoneOffset.ofTotalSeconds(seconds.toInt()))
    }
}

/** Writes [details] into the edited JPEG [file], whose picture is upright and [width] × [height], and reads them back. */
internal fun writePhotoDetails(file: File, details: PhotoDetails, width: Int, height: Int) {
    val checked = listOf(ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_MODEL, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LONGITUDE)
    val expected = ExifInterface(file).run {
        details.attributes.forEach { (tag, value) -> setAttribute(tag, value) }
        setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        setAttribute(ExifInterface.TAG_IMAGE_WIDTH, width.toString())
        setAttribute(ExifInterface.TAG_IMAGE_LENGTH, height.toString())
        setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, width.toString())
        setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, height.toString())
        val written = getAttributeBytes(ExifInterface.TAG_XMP)?.toString(Charsets.UTF_8)
        PhotoXmp.forEdited(details.xmp, details.rating, written)?.let { if (it != written) setAttribute(ExifInterface.TAG_XMP, it) }
        val values = checked.map { getAttribute(it)?.trim() }
        saveAttributes()
        values
    }
    val saved = ExifInterface(file)
    val rating = saved.getAttributeBytes(ExifInterface.TAG_XMP)?.let(MetadataRating::fromXmp) ?: 0
    if (expected != checked.map { saved.getAttribute(it)?.trim() } || rating != (details.rating ?: 0)) throw IOException("The details of the photo were not written")
}

private val exifTime = DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss")
private val exifZone = DateTimeFormatter.ofPattern("xxx")
private const val ASCII_COMMENT = "ASCII\u0000\u0000\u0000"

private val commentTags = listOf(ExifInterface.TAG_USER_COMMENT, ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_AREA_INFORMATION)

private val writtenTags = listOf(ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT, ExifInterface.TAG_IMAGE_DESCRIPTION,
    ExifInterface.TAG_CAMERA_OWNER_NAME, ExifInterface.TAG_SOFTWARE)

private val plainTags = listOf(
    ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
    ExifInterface.TAG_SUBSEC_TIME, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
    ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
    ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_BODY_SERIAL_NUMBER, ExifInterface.TAG_IMAGE_UNIQUE_ID,
    ExifInterface.TAG_LENS_MAKE, ExifInterface.TAG_LENS_MODEL, ExifInterface.TAG_LENS_SERIAL_NUMBER, ExifInterface.TAG_LENS_SPECIFICATION,
    ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_DIGITAL_ZOOM_RATIO,
    ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_APERTURE_VALUE, ExifInterface.TAG_MAX_APERTURE_VALUE,
    ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_SHUTTER_SPEED_VALUE, ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
    ExifInterface.TAG_EXPOSURE_PROGRAM, ExifInterface.TAG_EXPOSURE_MODE, ExifInterface.TAG_EXPOSURE_INDEX,
    ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_SENSITIVITY_TYPE, ExifInterface.TAG_STANDARD_OUTPUT_SENSITIVITY,
    ExifInterface.TAG_RECOMMENDED_EXPOSURE_INDEX, ExifInterface.TAG_ISO_SPEED,
    ExifInterface.TAG_METERING_MODE, ExifInterface.TAG_LIGHT_SOURCE, ExifInterface.TAG_FLASH, ExifInterface.TAG_FLASH_ENERGY,
    ExifInterface.TAG_WHITE_BALANCE, ExifInterface.TAG_BRIGHTNESS_VALUE, ExifInterface.TAG_SENSING_METHOD,
    ExifInterface.TAG_SUBJECT_DISTANCE, ExifInterface.TAG_SUBJECT_DISTANCE_RANGE, ExifInterface.TAG_SCENE_CAPTURE_TYPE,
    ExifInterface.TAG_GAIN_CONTROL, ExifInterface.TAG_CONTRAST, ExifInterface.TAG_SATURATION, ExifInterface.TAG_SHARPNESS,
    ExifInterface.TAG_CUSTOM_RENDERED,
    ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
    ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_TIMESTAMP,
    ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF, ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF,
    ExifInterface.TAG_GPS_TRACK, ExifInterface.TAG_GPS_TRACK_REF, ExifInterface.TAG_GPS_DOP, ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
    ExifInterface.TAG_GPS_MAP_DATUM, ExifInterface.TAG_GPS_MEASURE_MODE, ExifInterface.TAG_GPS_SATELLITES, ExifInterface.TAG_GPS_STATUS,
    ExifInterface.TAG_GPS_DIFFERENTIAL, ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
    ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE_REF, ExifInterface.TAG_GPS_DEST_BEARING,
    ExifInterface.TAG_GPS_DEST_BEARING_REF, ExifInterface.TAG_GPS_DEST_DISTANCE, ExifInterface.TAG_GPS_DEST_DISTANCE_REF,
)
