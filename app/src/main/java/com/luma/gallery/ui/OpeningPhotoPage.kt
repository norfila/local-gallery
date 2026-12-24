package com.luma.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.luma.gallery.R
import kotlinx.coroutines.delay

/**
 * Covers the library, in the photo viewer's black, while a photo another app asked for is on its way. Most are there at
 * once, so what it waits for is only said after a moment: a camera may still be saving the photo.
 */
@Composable
internal fun OpeningPhotoPage(onCancel: () -> Unit) {
    var explain by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(600); explain = true }
    BackHandler(onBack = onCancel)
    Column(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }
        .safeDrawingPadding().padding(32.dp).testTag("opening-photo"),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        if (explain) {
            CircularProgressIndicator(color = Color.White)
            Text(stringResource(R.string.external_saving), color = Color.White, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel), color = Color.White) }
        }
    }
}
