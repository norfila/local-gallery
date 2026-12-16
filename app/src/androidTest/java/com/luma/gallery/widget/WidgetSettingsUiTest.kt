package com.luma.gallery.widget

import android.Manifest
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.R
import com.luma.gallery.data.LibraryStore
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The window the home screen opens from a widget's settings: the album name can be switched off for that widget. */
class WidgetSettingsUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun theWidgetSettingsSwitchHidesTheAlbumNameOfThatWidgetAtOnce() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val manager = AppWidgetManager.getInstance(context)
        val host = AppWidgetHost(context, UUID.randomUUID().hashCode())
        val store = AlbumWidgetStore(context)
        val album = LibraryStore(context).use { it.createAlbum("Widget name ${UUID.randomUUID().toString().take(6)}") }
        instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.BIND_APPWIDGET)
        val id = host.allocateAppWidgetId()
        try {
            assertTrue(manager.bindAppWidgetIdIfAllowed(id, ComponentName(context, AlbumWidgetProvider::class.java)))
            store.save(id, album.id)
            host.startListening()
            val intent = Intent(context, AlbumWidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            ActivityScenario.launch<AlbumWidgetConfigureActivity>(intent).use {
                compose.waitUntil(15_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("widget-show-name")).fetchSemanticsNodes().isNotEmpty() }
                capture("widget-settings")
                compose.onNodeWithTag("widget-show-name").performClick()
                compose.waitUntil(10_000) {
                    var label = View.VISIBLE
                    instrumentation.runOnMainSync {
                        label = host.createView(context, id, manager.getAppWidgetInfo(id)).findViewById<View>(R.id.widget_album_label).visibility
                    }
                    !store.showsTitle(id) && label == View.GONE
                }
            }
        } finally {
            host.deleteAppWidgetId(id)
            store.remove(id)
            host.stopListening()
            LibraryStore(context).use { it.deleteAlbum(album.id) }
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
        assertEquals(true, store.showsTitle(id))
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val screenshot = instrumentation.uiAutomation.takeScreenshot()
        val output = File(instrumentation.targetContext.getExternalFilesDir(null), "qa/$name.png")
        output.parentFile!!.mkdirs()
        try { output.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        finally { screenshot.recycle() }
    }
}
