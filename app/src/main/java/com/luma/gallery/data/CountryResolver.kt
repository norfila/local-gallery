package com.luma.gallery.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.JsonReader
import android.util.JsonToken
import androidx.annotation.VisibleForTesting
import java.util.Locale

/**
 * Offline lookup using bundled, simplified Natural Earth 1:10m land polygons. Run off the UI thread.
 * Points just outside the simplified coastline (beaches, harbours, boats near the shore, islets)
 * use the nearest country within [COASTAL_TOLERANCE_KM]. Open-sea coordinates stay unmatched.
 * No photo coordinates are sent to a geocoder or any other network service.
 *
 * Each place is looked up once, ever: the answers are kept on the phone ([PlaceStore]) and read back after a restart,
 * so the borders file is only read when there is a new place to look up. [saveNewPlaces] writes the answers found
 * since the last call; callers that look up many places call it when they are done.
 */
class CountryResolver(context: Context) {
    private val applicationContext = context.applicationContext

    fun resolve(latitude: Double, longitude: Double): Country? {
        val coordinate = latitude to longitude
        synchronized(cache) {
            loadStoredPlaces(applicationContext)
            if (cache.containsKey(coordinate)) return cache[coordinate]
        }
        return getIndex(applicationContext).resolve(latitude, longitude).also { country ->
            synchronized(cache) {
                cache[coordinate] = country
                if (latitude.isFinite() && longitude.isFinite()) unsaved[coordinate] = country
            }
        }
    }

    /** Keeps the places looked up since the last call, all in one write. */
    fun saveNewPlaces() {
        val places = synchronized(cache) { HashMap(unsaved).also { unsaved.clear() } }
        if (places.isNotEmpty()) placeStore(applicationContext).saveAll(places)
    }

    companion object {
        const val COASTAL_TOLERANCE_KM = 25.0
        @Volatile private var sharedIndex: CountryIndex? = null
        // Shared by every resolver while the app runs, so the Statistics and Countries pages look each place up once.
        private val cache = object : LinkedHashMap<Pair<Double, Double>, Country?>(256, .75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Double, Double>, Country?>?): Boolean = size > 50_000
        }

        // Answers not written to the store yet.
        private val unsaved = HashMap<Pair<Double, Double>, Country?>()
        private var storedLoaded = false
        @Volatile private var store: PlaceStore? = null

        private fun placeStore(context: Context): PlaceStore = store ?: synchronized(this) {
            store ?: PlaceStore(context.applicationContext).also { store = it }
        }

        /** Once per app start, under the cache's lock: the places looked up before, back into the cache. */
        private fun loadStoredPlaces(context: Context) {
            if (storedLoaded) return
            storedLoaded = true
            placeStore(context).readAll { coordinate, country -> if (!cache.containsKey(coordinate)) cache[coordinate] = country }
        }

        /** What a fresh app start knows: nothing in memory, only what the store kept. */
        @VisibleForTesting internal fun forgetForTest(clearStore: Boolean = false, context: Context? = null) {
            synchronized(cache) {
                cache.clear(); unsaved.clear(); storedLoaded = false
                if (clearStore && context != null) placeStore(context).clear()
            }
            synchronized(this) { sharedIndex = null }
        }

        @VisibleForTesting internal val bordersRead: Boolean get() = sharedIndex != null

        private fun getIndex(context: Context): CountryIndex = sharedIndex ?: synchronized(this) {
            sharedIndex ?: readIndex(context).also { sharedIndex = it }
        }

        /** Streams the asset: building a JSON object tree for several MB of coordinates would waste memory. */
        private fun readIndex(context: Context): CountryIndex {
            val areas = ArrayList<CountryArea>()
            JsonReader(context.assets.open("countries.geojson").bufferedReader()).use { reader ->
                reader.beginObject()
                while (reader.hasNext()) {
                    if (reader.nextName() != "features") { reader.skipValue(); continue }
                    reader.beginArray()
                    while (reader.hasNext()) readFeature(reader)?.let(areas::add)
                    reader.endArray()
                }
                reader.endObject()
            }
            return CountryIndex(areas, COASTAL_TOLERANCE_KM)
        }

        private fun readFeature(reader: JsonReader): CountryArea? {
            var code = ""
            var name = ""
            var type = ""
            var polygons: List<CountryPolygon> = emptyList()
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "properties" -> {
                        reader.beginObject()
                        while (reader.hasNext()) when (reader.nextName()) {
                            "code" -> code = reader.nextString()
                            "name" -> name = reader.nextString()
                            else -> reader.skipValue()
                        }
                        reader.endObject()
                    }
                    "geometry" -> {
                        reader.beginObject()
                        while (reader.hasNext()) when (reader.nextName()) {
                            "type" -> type = reader.nextString()
                            // GeoJSON permits "coordinates" before "type"; nesting depth tells them apart.
                            "coordinates" -> polygons = readCoordinates(reader)
                            else -> reader.skipValue()
                        }
                        reader.endObject()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (code.isBlank() || polygons.isEmpty() || type !in setOf("Polygon", "MultiPolygon")) return null
            // A few Natural Earth map units share an ISO code with their parent country.
            // A common ISO name keeps those units together in the same photo group.
            val isoName = if (code.length == 2) Locale("", code).getDisplayCountry(Locale.ENGLISH) else ""
            return CountryArea(Country(code, isoName.takeIf { it.isNotBlank() && it != code } ?: name), polygons)
        }

        /** Reads Polygon (rings) or MultiPolygon (polygons of rings) coordinates. */
        private fun readCoordinates(reader: JsonReader): List<CountryPolygon> {
            val nested = readNested(reader)
            return when (depth(nested)) {
                3 -> listOf(polygon(nested))
                4 -> nested.map { polygon(it as List<*>) }
                else -> emptyList()
            }
        }

        private fun readNested(reader: JsonReader): List<Any> {
            val values = ArrayList<Any>()
            reader.beginArray()
            while (reader.hasNext()) {
                values += if (reader.peek() == JsonToken.BEGIN_ARRAY) readNested(reader) else reader.nextDouble()
            }
            reader.endArray()
            return values
        }

        private fun depth(value: Any?): Int = if (value is List<*>) 1 + depth(value.firstOrNull()) else 0

        private fun polygon(rings: List<*>): CountryPolygon = CountryPolygon(rings.map { ring ->
            (ring as List<*>).map { point ->
                val pair = point as List<*>
                CountryPoint(pair[0] as Double, pair[1] as Double)
            }
        })
    }
}

/**
 * The places looked up so far and their countries (none for the open sea), so a restart does not look them up again.
 * The answers depend on the bundled borders: when they change, raise [BORDERS_VERSION] and every place is looked up
 * once more. Like the photo details, this stays on the phone; the app keeps no backups.
 */
private class PlaceStore(context: Context) : SQLiteOpenHelper(context, "places.db", null, BORDERS_VERSION) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE places (latitude REAL NOT NULL, longitude REAL NOT NULL, code TEXT, name TEXT, PRIMARY KEY (latitude, longitude))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS places")
        onCreate(db)
    }

    fun readAll(onPlace: (Pair<Double, Double>, Country?) -> Unit) {
        runCatching {
            readableDatabase.query("places", null, null, null, null, null, null).use { cursor ->
                val latitude = cursor.getColumnIndexOrThrow("latitude"); val longitude = cursor.getColumnIndexOrThrow("longitude")
                val code = cursor.getColumnIndexOrThrow("code"); val name = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) {
                    val country = if (cursor.isNull(code)) null else Country(cursor.getString(code), cursor.getString(name) ?: "")
                    onPlace(cursor.getDouble(latitude) to cursor.getDouble(longitude), country)
                }
            }
        }
    }

    fun saveAll(places: Map<Pair<Double, Double>, Country?>) {
        runCatching {
            val db = writableDatabase
            db.beginTransaction()
            try {
                for ((coordinate, country) in places) {
                    db.insertWithOnConflict("places", null, ContentValues().apply {
                        put("latitude", coordinate.first); put("longitude", coordinate.second)
                        put("code", country?.code); put("name", country?.name)
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun clear() { runCatching { writableDatabase.delete("places", null, null) } }
}

/** Raised whenever countries.geojson changes, so places are looked up again against the new borders. */
private const val BORDERS_VERSION = 1
