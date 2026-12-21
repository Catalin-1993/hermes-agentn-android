package com.mobilefork.hermesagent.ui.shell

import android.graphics.Bitmap
import android.view.View
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.boot.BootUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The library's "Ask AI" sheet in the whole app, where the tab bar floats over the page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w393dp-h852dp-xxhdpi")
class LibraryChatSheetTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var view: View

    private fun settle() = repeat(8) { compose.mainClock.advanceTimeBy(200); compose.waitForIdle() }

    private fun insets(keyboard: Dp = 0.dp) {
        val density = view.resources.displayMetrics.density
        fun px(dp: Dp) = (dp.value * density).toInt()
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                view.rootView,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(32.dp), 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, px(24.dp)))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px(keyboard)))
                    .build(),
            )
        }
        settle()
    }

    private fun openSheet(dark: Boolean = false) {
        // Written both ways: the saved theme outlives one test.
        AppSettingsStore(RuntimeEnvironment.getApplication()).update {
            if (dark) {
                it.copy(themeBackgroundHex = "#000000", themeSurfaceHex = "#17171A", themeSurfaceVariantHex = "#2A2A2E")
            } else {
                it.copy(themeBackgroundHex = "#FFFFFF", themeSurfaceHex = "#FFFFFF", themeSurfaceVariantHex = "#EBEBED")
            }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            AppShellScreen(bootUiState = BootUiState(), onRetryHermes = {}, openOnboarding = false)
        }
        settle()
        insets()
        compose.onNodeWithTag("HermesNavLibrary").performClick()
        settle()
        shot("page-$dark")
        compose.onNodeWithText("Ask AI").performClick()
        settle()
    }

    private fun bounds(tag: String) = compose.onNode(hasTestTag(tag)).getUnclippedBoundsInRoot()

    private fun shot(name: String) {
        val dir = System.getenv("HERMES_SHOTS") ?: return
        val image = compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    private fun assertMessageBoxClearOfTabBar() {
        compose.onNodeWithTag("HermesChatInput").assertIsDisplayed()
        val box = bounds("HermesChatComposerFrame")
        val bar = bounds("HermesShellTabBar")
        assertTrue("message box ends at ${box.bottom}, tab bar starts at ${bar.top}", box.bottom <= bar.top)
    }

    @Test
    fun theMessageBoxStandsAboveTheTabBar() {
        openSheet()
        shot("sheet-light")
        assertMessageBoxClearOfTabBar()
    }

    @Test
    fun theMessageBoxStandsAboveTheTabBarInADarkTheme() {
        openSheet(dark = true)
        shot("sheet-dark")
        assertMessageBoxClearOfTabBar()
    }

    @Test
    fun fullScreenStaysBelowTheStatusBarAndAboveTheTabBar() {
        openSheet()
        compose.onNodeWithContentDescription("Full screen").performClick()
        settle()
        shot("sheet-full")
        assertMessageBoxClearOfTabBar()
        assertTrue(compose.onNodeWithContentDescription("Close chat").getUnclippedBoundsInRoot().top >= 32.dp)
    }

    @Test
    fun theMessageBoxRidesAboveTheKeyboardAndTakesText() {
        openSheet()
        compose.onNodeWithTag("HermesChatInput").performTextInput("Salut")
        insets(keyboard = 320.dp)
        shot("sheet-keyboard")
        compose.onNodeWithText("Salut").assertIsDisplayed()
        assertTrue(bounds("HermesChatComposerFrame").bottom <= (852 - 320).dp)
        compose.onNodeWithContentDescription("Close chat").assertIsDisplayed()
    }
}
