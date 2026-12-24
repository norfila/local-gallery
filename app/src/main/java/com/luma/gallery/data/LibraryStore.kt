package com.luma.gallery.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.Closeable
import java.util.Locale
import com.luma.gallery.R

/** Stores albums, Gallery's own favorites and local rating overrides. It never writes to or relocates a photo. */
class LibraryStore(context: Context) : Closeable {
    private val helper = LibraryDatabase(context.applicationContext)

    fun albums(): List<Album> = helper.readableDatabase.transaction { db ->
        val names = linkedMapOf<Long, String>()
        val covers = mutableMapOf<Long, String?>()
        val views = mutableMapOf<Long, String?>()
        val photoUris = mutableMapOf<Long, MutableSet<String>>()
        val folderKeys = mutableMapOf<Long, MutableSet<String>>()
        db.query("albums", arrayOf("id", "name", "cover_uri", "view"), null, null, null, null, "name_key ASC, id ASC").use { cursor ->
            while (cursor.moveToNext()) {
                names[cursor.getLong(0)] = cursor.getString(1)
                covers[cursor.getLong(0)] = if (cursor.isNull(2)) null else cursor.getString(2)
                views[cursor.getLong(0)] = if (cursor.isNull(3)) null else cursor.getString(3)
            }
        }
        db.query("album_photos", arrayOf("album_id", "uri"), null, null, null, null, null).use { cursor ->
            while (cursor.moveToNext()) photoUris.getOrPut(cursor.getLong(0)) { linkedSetOf() }.add(cursor.getString(1))
        }
        db.query("album_folders", arrayOf("album_id", "folder_key"), null, null, null, null, null).use { cursor ->
            while (cursor.moveToNext()) folderKeys.getOrPut(cursor.getLong(0)) { linkedSetOf() }.add(cursor.getString(1))
        }
        names.map { (id, name) ->
            Album(id, name, photoUris[id]?.toSet().orEmpty(), folderKeys[id]?.toSet().orEmpty(), covers[id], views[id])
        }
    }

    fun createAlbum(name: String): Album {
        val normalized = normalizedAlbumName(name)
        return translateNameConflict {
            helper.writableDatabase.transaction { db ->
                val values = ContentValues().apply {
                    put("name", normalized)
                    put("name_key", normalized.lowercase(Locale.ROOT))
                }
                Album(db.insertOrThrow("albums", null, values), normalized)
            }
        }
    }

    fun renameAlbum(id: Long, name: String) {
        val normalized = normalizedAlbumName(name)
        translateNameConflict {
            helper.writableDatabase.transaction { db ->
                val values = ContentValues().apply {
                    put("name", normalized)
                    put("name_key", normalized.lowercase(Locale.ROOT))
                }
                if (db.update("albums", values, "id = ?", arrayOf(id.toString())) != 1) throw UserMessageException(R.string.error_album_missing)
            }
        }
    }

    fun deleteAlbum(id: Long) {
        helper.writableDatabase.transaction { db ->
            db.delete("albums", "id = ?", arrayOf(id.toString()))
        }
    }

    /** The view the album opens at next time; null for all items. */
    fun setAlbumView(id: Long, view: String?) {
        helper.writableDatabase.transaction { db ->
            val values = ContentValues().apply { if (view == null) putNull("view") else put("view", view) }
            db.update("albums", values, "id = ?", arrayOf(id.toString()))
        }
    }

    /** Null restores the first current member. Folder links can supply the chosen photo too. */
    fun setAlbumCover(id: Long, uri: String?) {
        require(uri == null || uri.isNotBlank()) { "A photo reference is required." }
        helper.writableDatabase.transaction { db ->
            val values = ContentValues().apply {
                if (uri == null) putNull("cover_uri") else put("cover_uri", uri)
            }
            if (db.update("albums", values, "id = ?", arrayOf(id.toString())) != 1) throw UserMessageException(R.string.error_album_missing)
        }
    }

    fun addPhotos(albumId: Long, uris: Set<String>) = addLinks("album_photos", "uri", albumId, uris)

    fun removePhotos(albumId: Long, uris: Set<String>) = removeLinks("album_photos", "uri", albumId, uris)

    fun addFolders(albumId: Long, keys: Set<String>) = addLinks("album_folders", "folder_key", albumId, keys)

    fun removeFolders(albumId: Long, keys: Set<String>) = removeLinks("album_folders", "folder_key", albumId, keys)

    fun ratings(): Map<String, Int> {
        val ratings = linkedMapOf<String, Int>()
        helper.readableDatabase.query("ratings", arrayOf("uri", "rating"), null, null, null, null, null).use { cursor ->
            while (cursor.moveToNext()) ratings[cursor.getString(0)] = cursor.getInt(1)
        }
        return ratings
    }

    /** Null restores the embedded rating. Zero explicitly overrides it with an unrated value. */
    fun setRating(uri: String, rating: Int?) {
        require(uri.isNotBlank()) { "A photo reference is required." }
        require(rating == null || rating in 0..5) { "Rating must be between 0 and 5 stars." }
        helper.writableDatabase.transaction { db ->
            if (rating == null) {
                db.delete("ratings", "uri = ?", arrayOf(uri))
            } else {
                val values = ContentValues().apply {
                    put("uri", uri)
                    put("rating", rating)
                }
                db.insertWithOnConflict("ratings", null, values, SQLiteDatabase.CONFLICT_REPLACE).also {
                    check(it != -1L) { "Could not save the rating." }
                }
            }
        }
    }

    /** Gallery's favorites (hearts), by the photo's URI (see PhotoFavorites). */
    fun favorites(): Set<String> = uris("favorites")

    fun setFavorites(uris: Set<String>, favorite: Boolean) = setUris("favorites", uris, favorite)

    /**
     * Photos Gallery itself gave Android's own favorite mark (Settings), by their URI in Android's media list. Only
     * these may lose the mark again when their heart is gone (see PhotoFavorites).
     */
    fun markedInAndroid(): Set<String> = uris("android_favorites")

    fun setMarkedInAndroid(uris: Set<String>, marked: Boolean) = setUris("android_favorites", uris, marked)

    /** Hands everything kept for a photo to its new URI, [replaced] from old to new: albums, covers, hearts and ratings. */
    fun replacePhotos(replaced: Map<String, String>) {
        helper.writableDatabase.transaction { db ->
            replaced.forEach { (old, new) ->
                val uri = ContentValues().apply { put("uri", new) }
                for (table in listOf("album_photos", "ratings", "favorites", "android_favorites")) {
                    db.updateWithOnConflict(table, uri, "uri = ?", arrayOf(old), SQLiteDatabase.CONFLICT_REPLACE)
                }
                db.update("albums", ContentValues().apply { put("cover_uri", new) }, "cover_uri = ?", arrayOf(old))
            }
        }
    }

    override fun close() = helper.close()

    private fun uris(table: String): Set<String> = helper.readableDatabase.query(table, arrayOf("uri"), null, null, null, null, null).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    private fun setUris(table: String, uris: Set<String>, present: Boolean) {
        require(uris.all { it.isNotBlank() }) { "A photo reference is required." }
        helper.writableDatabase.transaction { db ->
            uris.forEach { uri ->
                if (present) db.insertWithOnConflict(table, null, ContentValues().apply { put("uri", uri) }, SQLiteDatabase.CONFLICT_IGNORE)
                else db.delete(table, "uri = ?", arrayOf(uri))
            }
        }
    }

    private fun addLinks(table: String, column: String, albumId: Long, links: Set<String>) {
        require(links.all { it.isNotBlank() }) { "Empty photo or folder references are not allowed." }
        helper.writableDatabase.transaction { db ->
            requireAlbum(db, albumId)
            links.forEach { link ->
                val values = ContentValues().apply {
                    put("album_id", albumId)
                    put(column, link)
                }
                // A repeated link is already present; constraints other than this primary key
                // remain enforced by the schema and requireAlbum above.
                db.insertWithOnConflict(table, null, values, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }
    }

    private fun removeLinks(table: String, column: String, albumId: Long, links: Set<String>) {
        helper.writableDatabase.transaction { db ->
            requireAlbum(db, albumId)
            links.forEach { db.delete(table, "album_id = ? AND $column = ?", arrayOf(albumId.toString(), it)) }
        }
    }

    private fun requireAlbum(db: SQLiteDatabase, id: Long) {
        db.query("albums", arrayOf("id"), "id = ?", arrayOf(id.toString()), null, null, null).use {
            if (!it.moveToFirst()) throw UserMessageException(R.string.error_album_missing)
        }
    }

    private inline fun <T> translateNameConflict(block: () -> T): T = try {
        block()
    } catch (error: SQLiteConstraintException) {
        throw UserMessageException(R.string.error_album_exists).apply { initCause(error) }
    }
}

internal fun normalizedAlbumName(name: String): String = name.trim().also {
    if (it.isEmpty()) throw UserMessageException(R.string.error_album_name_empty)
    if (it.length > 120) throw UserMessageException(R.string.error_album_name_long)
}

private inline fun <T> SQLiteDatabase.transaction(block: (SQLiteDatabase) -> T): T {
    beginTransactionNonExclusive()
    return try {
        block(this).also { setTransactionSuccessful() }
    } finally {
        endTransaction()
    }
}

private class LibraryDatabase(context: Context) : SQLiteOpenHelper(context, "luma_library.db", null, 5) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE albums (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, name_key TEXT NOT NULL UNIQUE, cover_uri TEXT, view TEXT)")
        db.execSQL("CREATE TABLE album_photos (album_id INTEGER NOT NULL REFERENCES albums(id) ON DELETE CASCADE, uri TEXT NOT NULL, PRIMARY KEY (album_id, uri))")
        db.execSQL("CREATE TABLE album_folders (album_id INTEGER NOT NULL REFERENCES albums(id) ON DELETE CASCADE, folder_key TEXT NOT NULL, PRIMARY KEY (album_id, folder_key))")
        db.execSQL("CREATE TABLE ratings (uri TEXT PRIMARY KEY NOT NULL, rating INTEGER NOT NULL CHECK (rating BETWEEN 0 AND 5))")
        db.execSQL(CREATE_FAVORITES)
        db.execSQL(CREATE_MARKED_IN_ANDROID)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive migration preserves every album, link, rating, and stable album ID.
        if (oldVersion < 2) db.execSQL("ALTER TABLE albums ADD COLUMN cover_uri TEXT")
        if (oldVersion < 3) db.execSQL(CREATE_FAVORITES)
        if (oldVersion < 4) db.execSQL(CREATE_MARKED_IN_ANDROID)
        if (oldVersion < 5 && !db.hasColumn("albums", "view")) db.execSQL("ALTER TABLE albums ADD COLUMN view TEXT")
    }

    private fun SQLiteDatabase.hasColumn(table: String, column: String): Boolean =
        rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            generateSequence { if (cursor.moveToNext()) cursor.getString(name) else null }.any { it == column }
        }

    private companion object {
        const val CREATE_FAVORITES = "CREATE TABLE IF NOT EXISTS favorites (uri TEXT PRIMARY KEY NOT NULL)"
        const val CREATE_MARKED_IN_ANDROID = "CREATE TABLE IF NOT EXISTS android_favorites (uri TEXT PRIMARY KEY NOT NULL)"
    }
}
