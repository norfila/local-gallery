package com.luma.gallery.ui

import android.Manifest
import android.content.Context
import android.os.Build
import android.view.Window
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.window.DialogWindowProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.luma.gallery.MainActivity
import com.luma.gallery.R
import com.luma.gallery.data.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/**
 * The Animations switch in the running app. It covers the step from one window to another only: switched on, Settings
 * and the bin slide up as they open; switched off, a full-screen page opens and closes at once, while motion within a
 * window goes on. The side menu still slides in, as loading circles still turn: both run on the same clock. The switch
 * acts at once, without restarting the app.
 */
class AnimationSettingTest {
    val compose = createAndroidComposeRule<MainActivity>()
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferencesRule = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val preferences = AppPreferences(context)
            val original = preferences.animations()
            // The ViewModel reads it during activity launch, before @Before runs.
            preferences.setAnimations(true)
            try { base.evaluate() } finally {
                preferences.setAnimations(original)
                // AppPreferences saves in the background: written out now, so a run that stops here keeps the original.
                context.getSharedPreferences("gallery_preferences", Context.MODE_PRIVATE).edit().commit()
            }
        }
    } }
    @get:Rule val rules: TestRule = RuleChain.outerRule(preferencesRule).around(compose)

    @Before fun allowPhotos() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        if (Build.VERSION.SDK_INT >= 33) automation.grantRuntimePermission(context.packageName, Manifest.permission.READ_MEDIA_IMAGES)
        else automation.grantRuntimePermission(context.packageName, Manifest.permission.READ_EXTERNAL_STORAGE)
        compose.activityRule.scenario.recreate()
    }

    @Test fun switchedOffPagesOpenAtOnceWhileTheSideMenuStillSlides() {
        val activity = compose.activity
        openSettings()
        assertEquals("Switched on, Settings slides up", R.style.PageSlideAnimation, settingsWindow().attributes.windowAnimations)

        compose.onNodeWithTag("animations").performScrollTo().assertIsOn().performClick().assertIsOff()
        val window = settingsWindow()
        compose.runOnIdle {
            assertFalse(AppPreferences(context).animations())
            assertEquals("The open page loses its animation at once", 0, window.attributes.windowAnimations)
        }
        assertSame("Switching does not restart the app", activity, compose.activity)
        compose.onNodeWithContentDescription("Back").performClick()
        openSettings()
        val reopened = settingsWindow()
        compose.runOnIdle { assertEquals("Opened again, Settings has no animation from the start", 0, reopened.attributes.windowAnimations) }
        compose.onNodeWithContentDescription("Back").performClick()

        // Motion within the window goes on: three frames after the tap, the side menu is on its way in, not yet open.
        compose.waitForIdle()
        val closed = settingsItemLeft()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        val sliding = settingsItemLeft()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val open = settingsItemLeft()
        assertTrue("The side menu slides in: closed at $closed, after three frames $sliding, open $open",
            closed < sliding && sliding < open)

        // Switched on again, the slide is back, also for the page that is open.
        drawerItem("Settings").performClick()
        compose.onNodeWithTag("animations").performScrollTo().assertIsOff().performClick().assertIsOn()
        val again = settingsWindow()
        compose.runOnIdle { assertEquals(R.style.PageSlideAnimation, again.attributes.windowAnimations) }
        compose.onNodeWithContentDescription("Back").performClick()
    }

    @Test fun settingsAndTheBinSlideUpAndSettingsComesBackInPlaceAfterARestart() {
        openSettings()
        assertEquals(R.style.PageSlideAnimation, settingsWindow().attributes.windowAnimations)
        // Picking a language rebuilds the app's screen with Settings still open. It was open already, so it fades in
        // where it is rather than sliding up again, and slides down when it closes.
        compose.activityRule.scenario.recreate()
        val restored = settingsWindow()
        compose.runOnIdle { assertEquals("Back after a restart", R.style.PageSlideAnimation_Restored, restored.attributes.windowAnimations) }
        compose.onNodeWithContentDescription("Back").performClick()
        openSettings()
        val reopened = settingsWindow()
        compose.runOnIdle { assertEquals("Opened again, Settings slides up", R.style.PageSlideAnimation, reopened.attributes.windowAnimations) }
        compose.onNodeWithContentDescription("Back").performClick()

        openBin()
        val bin = windowOf("bin-screen")
        compose.runOnIdle { assertEquals("The bin slides up", R.style.PageSlideAnimation, bin.attributes.windowAnimations) }
        compose.onNodeWithContentDescription("Back").performClick()
    }

    @Test fun aPageClosedJustBeforeARestartSlidesUpWhenOpenedAgain() {
        openSettings()
        closeAndRestartAtOnce()
        openSettings()
        val settings = settingsWindow()
        compose.runOnIdle { assertEquals("Settings slides up", R.style.PageSlideAnimation, settings.attributes.windowAnimations) }
        compose.onNodeWithContentDescription("Back").performClick()

        openBin()
        closeAndRestartAtOnce()
        openBin()
        val bin = windowOf("bin-screen")
        compose.runOnIdle { assertEquals("The bin slides up", R.style.PageSlideAnimation, bin.attributes.windowAnimations) }
        compose.onNodeWithContentDescription("Back").performClick()
    }

    /** Leaves the open page and rebuilds the screen before the next frame, so the page is closed but not yet gone. */
    private fun closeAndRestartAtOnce() {
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Back").performClick()
        compose.activityRule.scenario.recreate()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun openBin() {
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        drawerItem("Bin").performClick()
        compose.onNodeWithTag("bin-screen").assertExists()
    }

    private fun openSettings() {
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        drawerItem("Settings").performClick()
        compose.onNodeWithTag("language-dropdown").assertExists()
    }

    private fun drawerItem(label: String): SemanticsNodeInteraction =
        compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("navigation-drawer")))

    /** Where the side menu's Settings label starts. Closed, the menu is left out of the merged tree. */
    private fun settingsItemLeft(): Float =
        compose.onNode(hasText("Settings") and hasAnyAncestor(hasTestTag("navigation-drawer")), useUnmergedTree = true)
            .getBoundsInRoot().left.value

    private fun settingsWindow(): Window = windowOf("language-dropdown")

    /** The window a page is shown in: its content sits in Compose's dialog layout, which knows the window. */
    private fun windowOf(tag: String): Window {
        val root = compose.onNodeWithTag(tag).fetchSemanticsNode().root as ViewRootForTest
        return (root.view.parent as DialogWindowProvider).window
    }
}
