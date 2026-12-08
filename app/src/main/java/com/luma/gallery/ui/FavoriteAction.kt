package com.luma.gallery.ui

import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.luma.gallery.data.AndroidFavoriteRequest
import com.luma.gallery.data.AndroidFavoriteSync
import com.luma.gallery.data.PhotoFavorites

/**
 * Syncs Gallery's hearts to Android's own favorite mark (Settings), through Android's favorite request: one request
 * per batch and value, one after the other, each created as it opens (see PhotoFavorites.androidScreen).
 * [onSystemScreen] runs as Android's screen opens; [onApplied] receives each batch Android accepted, [onDone] how many
 * marks were added or removed in all, and [onStopped] runs when Android declined or a request could not start (the
 * batches accepted before stay applied).
 */
@Composable
internal fun rememberSyncFavoritesWithAndroid(
    onSystemScreen: () -> Unit,
    onApplied: (uris: List<String>, marked: Boolean) -> Unit,
    onDone: (Int) -> Unit,
    onStopped: () -> Unit,
): (AndroidFavoriteSync) -> Unit {
    val context = LocalContext.current
    val currentOnSystemScreen by rememberUpdatedState(onSystemScreen)
    val currentOnApplied by rememberUpdatedState(onApplied)
    val currentOnDone by rememberUpdatedState(onDone)
    val currentOnStopped by rememberUpdatedState(onStopped)
    var queue by remember { mutableStateOf<List<AndroidFavoriteRequest>>(emptyList()) }
    var waiting by remember { mutableStateOf(false) }
    var applied by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        waiting = false
        if (result.resultCode == Activity.RESULT_OK) {
            // Recorded only now that Android has applied it: a mark Gallery did not add must never count as its own.
            queue.firstOrNull()?.let { request ->
                applied += request.uris.size
                currentOnApplied(request.uris, request.marked)
            }
            queue = queue.drop(1)
            if (queue.isEmpty()) currentOnDone(applied)
        } else {
            queue = emptyList()
            currentOnStopped()
        }
    }
    LaunchedEffect(queue, waiting) {
        val next = queue.firstOrNull() ?: return@LaunchedEffect
        if (waiting) return@LaunchedEffect
        waiting = true
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) throw IllegalStateException("Android 11 or newer is needed.")
            launcher.launch(IntentSenderRequest.Builder(PhotoFavorites.androidScreen(context, next)).build())
            currentOnSystemScreen()
        } catch (_: Exception) {
            waiting = false
            queue = emptyList()
            currentOnStopped()
        }
    }
    return remember(context) {
        { sync: AndroidFavoriteSync ->
            if (sync.changes == 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) currentOnStopped()
            else {
                applied = 0
                queue = PhotoFavorites.androidRequests(sync)
            }
        }
    }
}
