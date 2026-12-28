package com.mobilefork.hermesagent.ui.shell

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.boot.BootUiState
import com.mobilefork.hermesagent.privacy.RemoteProcessingConsentStore
import com.mobilefork.hermesagent.privacy.RemoteProcessingTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSpeechRecognizer
import com.mobilefork.hermesagent.voice.listenThroughOneRecognizer
import java.io.File

/** Talking live without leaving the chat: the call's controls and its light are on the message box. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w393dp-h852dp-xxhdpi")
class LiveInChatTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var view: View

    private val models = ViewModelStore()

    /** This is about the chat's own picture: news of a turn left over from another test would take it to the island. */
    @org.junit.Before fun withoutTheIsland() =
        com.mobilefork.hermesagent.island.Island.setEnabled(RuntimeEnvironment.getApplication(), false)

    @org.junit.After fun endTheTurns() {
        compose.runOnUiThread { models.clear() }
        com.mobilefork.hermesagent.island.Island.setEnabled(RuntimeEnvironment.getApplication(), true)
        com.mobilefork.hermesagent.island.Island.reset()
    }

    private fun settle(times: Int = 8) = repeat(times) { compose.mainClock.advanceTimeBy(200); compose.waitForIdle() }

    private fun openChat(dark: Boolean = false, story: Boolean = false) {
        val app = RuntimeEnvironment.getApplication() as Application
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val service = ComponentName(app, "test.Recognition")
        shadowOf(app.packageManager).addServiceIfNotPresent(service)
        shadowOf(app.packageManager).addIntentFilterForService(service, IntentFilter(RecognitionService.SERVICE_INTERFACE))
        app.getSharedPreferences("hermes_android_conversation", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        if (story) {
            val chats = com.mobilefork.hermesagent.data.ConversationStore(app)
            val said = System.currentTimeMillis()
            chats.upsertMessages(
                chats.createNewConversation("Papanași").sessionId,
                listOf(
                    com.mobilefork.hermesagent.data.StoredConversationMessage("u", "user", "Ce îmi trebuie pentru papanași?", said - 60_000),
                    com.mobilefork.hermesagent.data.StoredConversationMessage("a", "assistant", "Pentru patru porții: 500 g brânză de vaci, 2 ouă, 150 g griș, smântână și dulceață de vișine.", said - 30_000),
                ),
            )
            AppSettingsStore(app).update { it.copy(languageTag = "ro") }
        }
        listenThroughOneRecognizer(app)
        val settings = AppSettingsStore(app).update {
            if (dark) {
                it.copy(themeBackgroundHex = "#000000", themeSurfaceHex = "#17171A", themeSurfaceVariantHex = "#2A2A2E")
            } else {
                it.copy(themeBackgroundHex = "#FFFFFF", themeSurfaceHex = "#FFFFFF", themeSurfaceVariantHex = "#EBEBED")
            }
        }
            .let { AppSettingsStore(app).update { it.copy(provider = "openrouter", baseUrl = "https://example.test/v1", model = "m") } }
        RemoteProcessingConsentStore(app).accept(requireNotNull(RemoteProcessingTarget.fromSettings(settings)))
        // The shared factory keeps the first test's application for the whole run, and with it other settings.
        val owner = object : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
            override val viewModelStore = models
            override val defaultViewModelProviderFactory = ViewModelProvider.AndroidViewModelFactory(app)
            override val defaultViewModelCreationExtras = MutableCreationExtras().apply {
                set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app)
            }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                AppShellScreen(bootUiState = BootUiState(), onRetryHermes = {}, openOnboarding = false)
            }
        }
        settle()
        val density = view.resources.displayMetrics.density
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                view.rootView,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (32 * density).toInt(), 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (24 * density).toInt()))
                    .build(),
            )
        }
        settle()
    }

    private fun bounds(tag: String) = compose.onNode(hasTestTag(tag)).getUnclippedBoundsInRoot()

    private fun shot(name: String) {
        val dir = System.getenv("HERMES_SHOTS") ?: return
        val image = compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    private fun tap(tag: String) {
        compose.onNodeWithTag(tag).performClick()
        settle()
    }

    private fun words(text: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }

    private fun recognizer() = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())

    private fun hear(act: ShadowSpeechRecognizer.() -> Unit) {
        compose.runOnUiThread { recognizer().act() }
        settle()
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
        settle(2)
    }

    /** Said once in the chat. The side menu, closed beside it, names a conversation after its first words. */
    private fun isInTheChat(words: String) =
        compose.onNode(hasText(words, substring = true) and hasAnyAncestor(hasTestTag("nav_drawer")).not()).assertExists()

    @Test
    fun theCallStaysInTheChatAndTheMessageBoxKeepsItsSize() {
        openChat()
        shot("live-off")
        val box = bounds("HermesChatComposerFrame")
        val picture = bounds("HermesChatAgentPicture")
        tap("HermesChatLiveButton")
        shot("live-on")
        assertEquals(box, bounds("HermesChatComposerFrame"))
        assertTrue(bounds("HermesChatAgentPicture").height > picture.height + 24.dp)
        // Typing still works, and what is typed can be sent.
        compose.onNodeWithTag("HermesChatInput").performTextInput("Salut")
        settle()
        shot("live-typed")
        compose.onNodeWithText("Salut").assertIsDisplayed()
        compose.onNodeWithTag("HermesChatSendButton").assertIsDisplayed()
        assertEquals(box, bounds("HermesChatComposerFrame"))
        tap("HermesLiveEnd")
        compose.onAllNodesWithTag("HermesLiveEnd").assertCountEquals(0)
        assertEquals(picture.width, bounds("HermesChatAgentPicture").width)
    }

    @Test
    fun mutedItHearsNothing() {
        openChat(dark = true)
        tap("HermesChatLiveButton")
        hear { triggerOnPartialResults(words("one two")) }
        compose.onNodeWithText("one two").assertIsDisplayed()
        shot("live-heard-dark")
        tap("HermesLiveMute")
        shot("live-muted-dark")
        hear { triggerOnResults(words("not for you")) }
        compose.onAllNodesWithTag("HermesStopAgentButton").assertCountEquals(0)
        compose.onAllNodes(hasText("not for you", substring = true)).assertCountEquals(0)
        // Back on, it listens as before.
        tap("HermesLiveMute")
        hear { triggerOnPartialResults(words("now you can")) }
        compose.onNodeWithText("now you can").assertIsDisplayed()
    }

    @Test
    fun heardOutItWaitsForDoneAndSendsEverythingAsOneMessage() {
        openChat()
        tap("HermesChatLiveButton")
        tap("HermesLiveHold")
        // Two stretches with a pause between them: neither is sent.
        hear { triggerOnResults(words("first part")) }
        hear { triggerOnResults(words("second part")) }
        shot("live-hold")
        compose.onNodeWithText("first part second part").assertIsDisplayed()
        compose.onNodeWithTag("HermesLiveDone").assertIsDisplayed()
        compose.onNodeWithTag("HermesLiveDone").performClick()
        hear { triggerOnResults(words("the end")) }
        shot("live-done")
        isInTheChat("first part second part the end")
        compose.onAllNodesWithTag("HermesLiveDone").assertCountEquals(0)
        compose.onNodeWithTag("HermesLiveEnd").assertIsDisplayed()
    }

    @Test
    fun mutingRightAfterDoneDoesNotLoseTheMessage() {
        openChat()
        tap("HermesChatLiveButton")
        tap("HermesLiveHold")
        hear { triggerOnPartialResults(words("all of it")) }
        compose.onNodeWithTag("HermesLiveDone").performClick()
        settle(1)
        tap("HermesLiveMute")
        hear { triggerOnResults(words("all of it")) }
        isInTheChat("all of it")
        compose.onAllNodes(hasText("Thinking", substring = true)).assertCountEquals(0)
    }

    @Test
    fun aTypedMessageIsSentFromTheSameChatWithoutEndingTheCall() {
        openChat()
        tap("HermesChatLiveButton")
        compose.onNodeWithTag("HermesChatInput").performTextInput("typed while live")
        settle()
        tap("HermesChatSendButton")
        shot("live-sent")
        compose.onNodeWithTag("HermesChatInput").assert(hasText("typed while live", substring = true).not())
        isInTheChat("typed while live")
        compose.onNodeWithTag("HermesLiveEnd").assertIsDisplayed()
    }

    @Test
    fun whatIsBeingTypedSurvivesASpokenMessage() {
        openChat()
        tap("HermesChatLiveButton")
        compose.onNodeWithTag("HermesChatInput").performTextInput("half a draft")
        settle()
        hear { triggerOnResults(words("spoken words")) }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        settle()
        isInTheChat("spoken words")
        compose.onNodeWithText("half a draft").assertExists()
    }

    private fun dress(preset: com.mobilefork.hermesagent.data.AvatarPreset) {
        com.mobilefork.hermesagent.data.AgentStore(RuntimeEnvironment.getApplication()).saveMainAvatar(preset.storedValue)
    }

    @Test
    fun theAgentGrowsAndEveryButtonStaysWhereItWas() {
        openChat()
        val around = listOf("HermesChatMenuButton", "HermesChatPageActions", "HermesChatComposerFrame", "HermesNavHistory")
        val before = around.map(::bounds)
        val box = bounds("HermesChatComposerFrame")
        fun nothingMoved(size: String) {
            assertEquals(size, before, around.map(::bounds))
            // The microphone and hanging up are in the message box, once, as they were before the picture had sizes.
            for (tag in listOf("HermesLiveMute", "HermesLiveEnd")) {
                compose.onAllNodesWithTag(tag).assertCountEquals(1)
                val button = bounds(tag)
                assertTrue("$tag, $size: $button", button.top >= box.top && button.bottom <= box.bottom && button.right <= box.right)
            }
            assertTrue(size, bounds("HermesChatAgentPicture").bottom < box.top)
        }
        tap("HermesChatLiveButton")
        val screen = with(compose) { onAllNodes(isRoot())[0].getUnclippedBoundsInRoot() }
        val circle = bounds("HermesChatAgentPicture")
        assertTrue("a circle: $circle", circle.width == 125.dp && circle.height == 125.dp)
        assertTrue("its name is under it", bounds("HermesLiveStatus").bottom > circle.bottom)
        nothingMoved("circle")
        shot("stage-small")

        tap("HermesChatAgentPicture")
        val panel = bounds("HermesChatAgentPicture")
        assertTrue("a panel: $panel", panel.top == 0.dp && panel.width == screen.width && panel.height > screen.height * 0.4f && panel.height < screen.height * 0.5f)
        nothingMoved("panel")
        shot("stage-half")

        // Its handle opens it down to the message box.
        tap("HermesLiveHandle")
        val whole = bounds("HermesChatAgentPicture")
        assertTrue("down to the message box: $whole $box", whole.top == 0.dp && whole.bottom > box.top - 20.dp)
        nothingMoved("whole")
        hear { triggerOnPartialResults(words("what is the weather like")) }
        compose.onNodeWithText("what is the weather like").assertIsDisplayed()
        shot("stage-full")
        // The buttons work there too.
        tap("HermesLiveMute")
        compose.onNodeWithTag("HermesLiveMute").assert(androidx.compose.ui.test.isSelected())
        tap("HermesLiveMute")

        // Back makes it smaller; it does not hang up.
        compose.runOnUiThread { (view.context as androidx.activity.ComponentActivity).onBackPressedDispatcher.onBackPressed() }
        settle()
        assertEquals(panel.height, bounds("HermesChatAgentPicture").height)
        tap("HermesLiveEnd")
        compose.onAllNodesWithTag("HermesLiveHandle").assertCountEquals(0)
        assertEquals(before, around.map(::bounds))
    }

    @Test
    fun itsSizeFollowsTheFingerAndIsKeptForTheNextConversation() {
        openChat()
        tap("HermesChatLiveButton")
        compose.onNodeWithTag("HermesChatAgentPicture").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, 120.dp.toPx())) }
        settle(1)
        val held = bounds("HermesChatAgentPicture")
        assertTrue("between the two: $held", held.width > 140.dp && held.height > 140.dp)
        compose.onNodeWithTag("HermesChatAgentPicture").performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, 100.dp.toPx())); advanceEventTime(300); up() }
        settle()
        val panel = bounds("HermesChatAgentPicture")
        assertEquals(0.dp, panel.top)
        tap("HermesLiveEnd")
        tap("HermesChatLiveButton")
        assertEquals(panel.height, bounds("HermesChatAgentPicture").height)
    }

    /** Every character on every size, light and dark, for looking at. */
    @Test
    fun stageSheet() {
        System.getenv("HERMES_SHOTS") ?: return
        val dark = System.getenv("HERMES_DARK") != null
        for (who in listOf(System.getenv("HERMES_WHO") ?: "puf")) {
            dress(com.mobilefork.hermesagent.data.AvatarPreset.fromId(who)!!)
            openChat(dark, story = true)
            val name = "stage-$who${if (dark) "-dark" else ""}"
            tap("HermesChatLiveButton")
            shot("$name-1")
            settle(5)
            tap("HermesChatAgentPicture")
            settle(2)
            shot("$name-2")
            tap("HermesLiveHandle")
            hear { triggerOnPartialResults(words("Ce am mâine în program?")) }
            settle(8)
            shot("$name-3")
        }
    }
}
