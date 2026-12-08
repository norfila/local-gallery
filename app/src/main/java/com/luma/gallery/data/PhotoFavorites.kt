package com.luma.gallery.data

import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi

/**
 * Hearts live in Gallery's own list (LibraryStore), keyed by the photo's entry in Android's media list, or by the
 * file for the Hidden page. That is what Aves and Fossify Gallery do too: a heart is instant, works the same on
 * every Android version and opens no Android screen, and a photo moved within Android's media list keeps it.
 *
 * On request (Settings), the hearts can be synced to Android's own favorite mark, which other gallery apps may read.
 * Android changes that mark only through its favorite request, which opens a short Android screen and may ask for
 * approval; one request sets one value, so a sync that adds and removes marks needs two. Gallery records which
 * marks it added itself and removes only those when their heart is gone: a mark another app set stays, even on a
 * photo whose heart is removed in Gallery.
 */
object PhotoFavorites {
    /** Android's favorite request exists from Android 11. */
    val androidMarkSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** What a sync with Android has to do for [photos], given the marks Gallery added earlier ([markedByGallery]). */
    fun androidSync(photos: List<Photo>, markedByGallery: Set<String>): AndroidFavoriteSync =
        if (!androidMarkSupported) AndroidFavoriteSync() else androidFavoriteSync(photos, markedByGallery) { mediaStoreUri(it)?.toString() }

    /** One request per batch and value, so a large list never outgrows what Android passes between apps. */
    fun androidRequests(sync: AndroidFavoriteSync, batch: Int = 500): List<AndroidFavoriteRequest> =
        listOf(true to sync.add, false to sync.remove).flatMap { (marked, uris) ->
            uris.chunked(batch).map { chunk -> AndroidFavoriteRequest(chunk, marked) }
        }

    /**
     * Android's screen for [request]. Create it right before it opens: Android keeps only the newest favorite request
     * valid and cancels the ones created before it.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    fun androidScreen(context: Context, request: AndroidFavoriteRequest): IntentSender =
        MediaStore.createFavoriteRequest(context.contentResolver, request.uris.map(Uri::parse), request.marked).intentSender
}

/**
 * [add]: media URIs of hearts Android has not marked yet. [remove]: marks Gallery added whose heart is gone.
 * [forget]: marks Gallery added that are gone already (removed in another app); they leave Gallery's record without
 * a request, so a mark another app sets on that photo later is never taken for Gallery's. [favorites]: hearts that
 * can carry Android's mark.
 */
data class AndroidFavoriteSync(
    val add: List<String> = emptyList(),
    val remove: List<String> = emptyList(),
    val forget: List<String> = emptyList(),
    val favorites: Int = 0,
) {
    val changes: Int get() = add.size + remove.size
}

/** One of Android's favorite requests: [uris] get the mark ([marked]) or lose it. */
data class AndroidFavoriteRequest(val uris: List<String>, val marked: Boolean)

/** The sync plan; [mediaUri] is the photo's entry in Android's media list, null for items outside it. */
internal fun androidFavoriteSync(photos: List<Photo>, markedByGallery: Set<String>, mediaUri: (Photo) -> String?): AndroidFavoriteSync {
    val add = LinkedHashSet<String>()
    val remove = LinkedHashSet<String>()
    val forget = LinkedHashSet<String>()
    var favorites = 0
    photos.forEach { photo ->
        // Most photos have neither a heart nor a mark; with nothing recorded they need no lookup.
        if (!photo.favorite && !photo.androidFavorite && markedByGallery.isEmpty()) return@forEach
        val uri = mediaUri(photo) ?: return@forEach
        when {
            photo.favorite -> { favorites++; if (!photo.androidFavorite) add += uri }
            uri !in markedByGallery -> Unit
            photo.androidFavorite -> remove += uri
            else -> forget += uri
        }
    }
    return AndroidFavoriteSync(add.toList(), remove.toList(), forget.toList(), favorites)
}

/** The MediaStore row used for writes; an externally opened item may carry its library identity. */
internal fun mediaStoreUri(photo: Photo): Uri? = Uri.parse(photo.libraryUri ?: photo.uri)
    .takeIf { it.scheme == ContentResolver.SCHEME_CONTENT && it.authority == MediaStore.AUTHORITY && it.lastPathSegment?.toLongOrNull() != null }
