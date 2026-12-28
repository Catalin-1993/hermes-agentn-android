package com.mobilefork.hermesagent.ui.shell

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.freemodels.FreeModelCatalog
import com.mobilefork.hermesagent.freemodels.FreeModelRests
import com.mobilefork.hermesagent.freemodels.FreeModels
import com.mobilefork.hermesagent.freemodels.FreeService
import com.mobilefork.hermesagent.ui.auth.AuthViewModel
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.shellStringsFor
import com.mobilefork.hermesagent.ui.onboarding.OnboardingScreen
import com.mobilefork.hermesagent.ui.settings.FreeModelsCard
import com.mobilefork.hermesagent.ui.settings.FreeModelsViewModel
import com.mobilefork.hermesagent.ui.settings.SettingsViewModel
import com.mobilefork.hermesagent.ui.theme.HermesTheme
import com.mobilefork.hermesagent.ui.theme.HermesThemeConfig
import fi.iki.elonen.NanoHTTPD
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Setting up the free models, in the guide and in Settings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ro-w393dp-h852dp-xxhdpi")
class FreeModelsScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val real = FreeModels.keys
    private val kept = HashMap<String, String>()
    private val gemini = object : NanoHTTPD("127.0.0.1", 0) {
        override fun serve(session: IHTTPSession): Response {
            val good = session.headers["authorization"] == "Bearer good-key-0123456789"
            return newFixedLengthResponse(if (good) Response.Status.OK else Response.Status.BAD_REQUEST, "application/json", """{"data":[{"id":"models/gemini-3.5-flash"},{"id":"models/gemini-3.1-flash-lite"}]}""")
        }
    }

    @Before fun before() {
        gemini.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
        FreeModels.keys = object : FreeModels.Keys {
            override fun load(context: Context, provider: String) = kept[provider].orEmpty()
            override fun save(context: Context, provider: String, key: String) { kept[provider] = key }
        }
        FreeService.entries.forEach { FreeModels.disconnect(app, it); FreeModelRests.clear(it) }
    }

    @After fun after() {
        gemini.stop()
        FreeModels.keys = real
        FreeService.entries.forEach(FreeModelRests::clear)
    }

    private fun settle(times: Int = 8) = repeat(times) {
        compose.mainClock.advanceTimeBy(200)
        Thread.sleep(30)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        val dir = System.getenv("HERMES_SHOTS") ?: return
        val image = compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    /** performScrollTo never ends while the clock is held, so the list is moved by hand. */
    private fun reveal(what: SemanticsMatcher): SemanticsNodeInteraction {
        val node = compose.onNode(what)
        val lists = compose.onAllNodes(hasScrollAction() and hasAnyDescendant(what))
        // A sheet's buttons stand still below what scrolls.
        if (lists.fetchSemanticsNodes().isEmpty()) return node
        val list = lists[0]
        val at = node.fetchSemanticsNode()
        val view = list.fetchSemanticsNode().boundsInRoot
        val top = at.positionInRoot.y
        val by = if (top < view.top) top - view.top else maxOf(0f, top + at.size.height - view.bottom)
        if (by != 0f) {
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }
            settle()
        }
        return node
    }

    private fun tap(tag: String, scroll: Boolean = true) {
        (if (scroll) reveal(hasTestTag(tag)) else compose.onNodeWithTag(tag)).performClick()
        settle()
    }

    @Test fun theGuideExplainsHowToThinkForFree() {
        val settings = SettingsViewModel(app)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HermesTheme { CompositionLocalProvider(LocalShellStrings provides shellStringsFor("ro")) { OnboardingScreen(settings, {}, {}) } }
        }
        settle()
        repeat(2) { tap("HermesOnboardingNext", scroll = false) }
        shot("free-guide")
        tap("HermesOnboardingBrain-Phone")
        tap("HermesOnboardingBrain-Key")
        compose.onNodeWithTag("HermesOnboardingProvider-openrouter").assertIsDisplayed()
        tap("HermesOnboardingBrain-Free")
        tap("HermesFreeService-openrouter")
        reveal(hasTestTag("HermesFreeConnect-openrouter")).assertIsDisplayed()
        settle()
        shot("free-guide-openrouter")
        assertEquals("nothing is chosen before a service is connected", "openrouter", settings.uiState.value.provider)
        // Coming back from the sign-in.
        FreeModels.connect(app, FreeService.OpenRouter, "key", 50)
        settle()
        assertEquals("free", settings.uiState.value.provider)
        reveal(hasText("Azi: 0 din aproximativ 50 de cereri")).assertIsDisplayed()
        shot("free-guide-connected")
    }

    private fun card(dark: Boolean, active: Boolean, onUse: () -> Unit = {}): FreeModelsViewModel {
        val model = FreeModelsViewModel(app).apply { catalog = FreeModelCatalog(app, { "http://127.0.0.1:${gemini.listeningPort}" }) }
        val auth = AuthViewModel(app)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HermesTheme(if (dark) HermesThemeConfig(backgroundHex = "#0B0F14", surfaceHex = "#151A21", surfaceVariantHex = "#1E252E") else HermesThemeConfig()) {
                CompositionLocalProvider(LocalShellStrings provides shellStringsFor("ro")) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(16.dp)) { FreeModelsCard(active, "ro", model, auth, onUse) }
                }
            }
        }
        settle()
        return model
    }

    @Test fun aKeyIsCheckedBeforeItCounts() {
        var used = 0
        card(dark = false, active = false) { used++ }
        tap("HermesFreeService-gemini")
        shot("free-card-gemini")
        reveal(hasTestTag("HermesFreeKey-gemini")).performTextInput("wrong-key-0123456789")
        settle()
        tap("HermesFreeConnect-gemini")
        settle()
        compose.onNodeWithText("Cheia nu a fost acceptată. Creează una nouă.").assertIsDisplayed()
        assertEquals("" to 0, kept["gemini"].orEmpty() to used)
        reveal(hasTestTag("HermesFreeKey-gemini")).performTextInput("x")
        FreeModels.connect(app, FreeService.Gemini, "good-key-0123456789")
        settle()
        assertEquals("connecting changes no one's model", 0, used)
        tap("HermesFreeUse")
        assertEquals(1, used)
    }

    @Test fun whatIsLeftIsShownAndOpeningThePageChangesNothing() {
        FreeModels.connect(app, FreeService.OpenRouter, "a", 50)
        FreeModels.connect(app, FreeService.Gemini, "good-key-0123456789")
        FreeModelRests.rest(FreeService.OpenRouter, System.currentTimeMillis() + 3_600_000)
        var used = 0
        card(dark = true, active = true) { used++ }
        tap("HermesFreeModelsNow")
        shot("free-card-dark")
        compose.onNodeWithText("Gemini 3.5 Flash").assertExists()
        assertEquals(0, used)
        tap("HermesFreeService-gemini")
        tap("HermesFreeSooner-gemini")
        assertEquals(listOf(FreeService.Gemini, FreeService.OpenRouter), FreeModels.connected(app))
        tap("HermesFreeDisconnect-gemini")
        assertEquals(listOf(FreeService.OpenRouter), FreeModels.connected(app))
        compose.onAllNodesWithTag("HermesFreeUse").assertCountEquals(0)
    }
}
