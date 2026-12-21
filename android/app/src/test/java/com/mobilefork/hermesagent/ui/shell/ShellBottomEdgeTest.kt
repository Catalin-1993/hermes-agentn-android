package com.mobilefork.hermesagent.ui.shell

import android.graphics.Bitmap
import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.provider.Settings
import android.speech.RecognitionService
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.boot.BootUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The bottom of the app's pages: what floats there, how a page ends above the tab bar, and the microphone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w393dp-h852dp-xxhdpi")
class ShellBottomEdgeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var view: View
    private fun settle() = repeat(8) { compose.mainClock.advanceTimeBy(200); compose.waitForIdle() }
    private fun shot(name: String) {
        val dir = System.getenv("HERMES_SHOTS") ?: return
        val image = compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
    private fun open() {
        AppSettingsStore(RuntimeEnvironment.getApplication()).update { it.copy(themeBackgroundHex = "#FFFFFF", themeSurfaceHex = "#FFFFFF", themeSurfaceVariantHex = "#EBEBED") }
        compose.mainClock.autoAdvance = false
        compose.setContent { view = LocalView.current; AppShellScreen(bootUiState = BootUiState(), onRetryHermes = {}, openOnboarding = false) }
        settle()
        val d = view.resources.displayMetrics.density
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(view.rootView, WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (32 * d).toInt(), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (24 * d).toInt())).build())
        }
        settle()
    }
    private fun tap(tag: String) {
        compose.onNodeWithTag(tag).performClick()
        settle()
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    @Test
    fun theMarketplacesSearchStandsWhereTheChatsMessageBoxDoes() {
        open()
        val box = bounds("HermesChatComposerFrame")
        shot("edge-chat")
        tap("HermesChatMenuButton")
        tap("drawer_settings_icon")
        shot("edge-settings")
        compose.onNodeWithTag("HermesSettingsPage_Tools").performScrollTo()
        tap("HermesSettingsPage_Tools")
        shot("edge-market")
        val search = bounds("HermesCapabilitiesSearch")
        assertEquals(box.bottom.value, search.bottom.value, 1f)
        // One thickness for every bar that stands there.
        assertEquals((box.bottom - box.top).value, (search.bottom - search.top).value, 0.5f)
        val filter = bounds("HermesMarketFilter")
        assertEquals((box.bottom - box.top).value, (filter.bottom - filter.top).value, 0.5f)
        assertTrue(search.bottom < bounds("HermesNavHermes").bottom)
        compose.onNodeWithTag("HermesMarketplace").performTouchInput { swipeUp() }
        settle()
        shot("edge-market-scrolled")
        tap("HermesShellBack")
        compose.onNodeWithTag("HermesSettingsPage_Models").performScrollTo()
        tap("HermesSettingsPage_Models")
        shot("edge-models")
    }

    @Test
    fun aPageIsGoneBeforeTheTabBarsButtonsBegin() {
        open()
        tap("HermesNavHub")
        shot("edge-hub")
        val bar = bounds("HermesShellTabBar")
        // The circle of the open page stands in the middle of the bar.
        val circleTop = (bar.top + bar.bottom) / 2 - ShellTabButtonSize / 2
        val solidFrom = 852.dp - 24.dp - ShellVeilSolid
        assertTrue("solid from $solidFrom, buttons from $circleTop", solidFrom <= circleTop)
        val stops = veilStops(0.5f)
        assertEquals(0f, stops.first().second, 0f)
        assertEquals(1f, stops.last { it.first <= 0.5f }.second, 0f)
        assertEquals(1f, stops.last().second, 0f)
    }

    @Test
    fun theMicrophoneAsksAndroidAtOnceAndHelpsWhenAndroidNoLongerAsks() {
        val app = RuntimeEnvironment.getApplication()
        open()
        val box = bounds("HermesChatComposerFrame")
        tap("HermesChatMicButton")
        // Android's own question, with no dialog of the app in front of it.
        compose.onAllNodesWithTag("VoiceInputDisclosure").assertCountEquals(0)
        val asked = requireNotNull(shadowOf(compose.activity).lastRequestedPermission)
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), asked.requestedPermissions.toList())
        // Refused for good: Android stays silent from now on, so the app shows the way.
        compose.runOnUiThread {
            compose.activity.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED))
        }
        settle()
        shot("mic-blocked")
        tap("HermesMicOpenSettings")
        val opened = shadowOf(app).nextStartedActivityForResult ?: shadowOf(compose.activity).nextStartedActivityForResult
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.intent.action)
        // Back with the microphone allowed: it listens without another tap.
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val service = ComponentName(app, "test.Recognition")
        shadowOf(app.packageManager).addServiceIfNotPresent(service)
        shadowOf(app.packageManager).addIntentFilterForService(service, IntentFilter(RecognitionService.SERVICE_INTERFACE))
        compose.runOnUiThread { shadowOf(compose.activity).receiveResult(opened.intent, Activity.RESULT_CANCELED, null) }
        settle()
        shot("mic-listening")
        compose.onNodeWithTag("HermesVoiceBar").assertIsDisplayed()
        val recording = bounds("HermesVoiceBar")
        assertEquals((box.bottom - box.top).value, (recording.bottom - recording.top).value, 0.5f)
        compose.onNodeWithTag("HermesVoiceNotice").assertIsDisplayed()
    }

    @Test
    fun aRefusalIsSaidAloudOnTheScreen() {
        open()
        shadowOf(RuntimeEnvironment.getApplication().packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO, true)
        tap("HermesChatMicButton")
        val asked = requireNotNull(shadowOf(compose.activity).lastRequestedPermission)
        compose.runOnUiThread {
            compose.activity.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED))
        }
        settle()
        shot("mic-refused")
        compose.onNodeWithTag("HermesVoiceNotice").assertIsDisplayed()
    }
}
