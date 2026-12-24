package com.luma.gallery.image

import androidx.exifinterface.media.ExifInterface
import com.luma.gallery.data.MetadataRating
import com.luma.gallery.data.containsVideo
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class PhotoXmpTest {
    private val original = """<?xpacket begin="" id="W5M0MpCehiHzreSzNTczkc9d"?><x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
        <rdf:Description rdf:about="" xmlns:xmp="http://ns.adobe.com/xap/1.0/" xmlns:GCamera="http://ns.google.com/photos/1.0/camera/" xmlns:hdrgm="http://ns.adobe.com/hdr-gain-map/1.0/"
            xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:mwg="http://www.metadataworkinggroup.com/schemas/regions/" xmp:Rating="4" GCamera:MotionPhoto="1" hdrgm:Version="1.0" dc:format="image/jpeg">
          <dc:subject><rdf:Bag><rdf:li>Müritz &amp; See</rdf:li><rdf:li>&#128512;</rdf:li></rdf:Bag></dc:subject>
          <dc:title><rdf:Alt><rdf:li xml:lang="x-default">Morgen</rdf:li></rdf:Alt></dc:title>
          <mwg:Regions rdf:parseType="Resource"><mwg:Name>Face</mwg:Name></mwg:Regions>
        </rdf:Description></rdf:RDF></x:xmpmeta><?xpacket end="w"?>"""

    @Test fun keepsRatingTitleAndKeywordsButNothingAboutTheOldPicture() {
        val packet = PhotoXmp.forEdited(original, 4, null)!!
        assertEquals(4, MetadataRating.fromXmp(packet))
        assertTrue("Plain ASCII, as ExifInterface writes it", packet.all { it.code in 32..126 })
        assertTrue("M&#252;ritz &#38; See" in packet)
        assertTrue("&#128512;" in packet)
        assertTrue("xml:lang=\"x-default\">Morgen" in packet)
        listOf("MotionPhoto", "hdrgm", "Regions", "Face", "dc:format").forEach { assertFalse(it, it in packet) }
    }

    @Test fun joinsThePacketTheNewFileAlreadyHas() {
        val written = """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description xmlns:hdrgm="http://ns.adobe.com/hdr-gain-map/1.0/" hdrgm:Version="1.0"/></rdf:RDF></x:xmpmeta>"""
        val packet = PhotoXmp.forEdited(original, 4, written)!!
        assertTrue("hdrgm:Version=\"1.0\"" in packet)
        assertEquals(4, MetadataRating.fromXmp(packet))
        assertEquals("Nothing to add", written, PhotoXmp.forEdited(null, null, written))
    }

    @Test fun aRatingFromElsewhereInTheFileIsAddedAndAnEmptyOrBrokenPacketIsNoObstacle() {
        assertEquals(3, MetadataRating.fromXmp(PhotoXmp.forEdited(null, 3, null)!!))
        assertEquals(3, MetadataRating.fromXmp(PhotoXmp.forEdited("<not xml", 3, null)!!))
        assertNull(PhotoXmp.forEdited(null, 0, null))
        val huge = original.replace("Morgen", "x".repeat(80_000))
        assertEquals("Too long for the file: the rating stays", 4, MetadataRating.fromXmp(PhotoXmp.forEdited(huge, 4, null)!!))
    }

    @Test fun theDateComesOutTheSameWithoutAZoneInTheFileAndWithoutADate() {
        val local = LocalDateTime.of(2024, 7, 5, 18, 30, 12)
        val summer = mutableMapOf(ExifInterface.TAG_DATETIME_ORIGINAL to "2024:07:05 18:30:12")
        keepDate(summer, local.toInstant(ZoneOffset.ofHours(2)).toEpochMilli() + 250)
        assertEquals("+02:00", summer[ExifInterface.TAG_OFFSET_TIME_ORIGINAL])
        val india = mutableMapOf(ExifInterface.TAG_DATETIME_ORIGINAL to "2024:07:05 18:30:12")
        keepDate(india, local.toInstant(ZoneOffset.ofHoursMinutes(-5, -30)).toEpochMilli())
        assertEquals("-05:30", india[ExifInterface.TAG_OFFSET_TIME_ORIGINAL])
        val unrelated = mutableMapOf(ExifInterface.TAG_DATETIME_ORIGINAL to "2024:07:05 18:30:12")
        keepDate(unrelated, 1_600_000_000_123)
        assertNull("The file's own date is not bent to fit", unrelated[ExifInterface.TAG_OFFSET_TIME_ORIGINAL])
        val none = mutableMapOf<String, String>()
        keepDate(none, 1_600_000_000_123)
        val written = none.getValue(ExifInterface.TAG_DATETIME_ORIGINAL).replaceFirst(":", "-").replaceFirst(":", "-").replace(' ', 'T') +
            ".${none[ExifInterface.TAG_SUBSEC_TIME_ORIGINAL]}${none[ExifInterface.TAG_OFFSET_TIME_ORIGINAL]}"
        assertEquals(1_600_000_000_123, OffsetDateTime.parse(written).toInstant().toEpochMilli())
    }

    @Test fun aVideoInsideAPhotoIsFoundAlsoAcrossTwoBlocks() {
        val photo = ByteArray(200_000) { (it * 31).toByte() }
        assertFalse(containsVideo(photo.inputStream()))
        assertFalse("The letters alone are no video", containsVideo((photo + "xxxxftypmp42".toByteArray()).inputStream()))
        for (length in listOf(100, 64 * 1024 - 3, 200_000)) {
            val motion = photo.copyOf(length) + byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray()
            assertTrue("$length", containsVideo(motion.inputStream()))
        }
    }
}
