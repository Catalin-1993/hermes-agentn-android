package com.mobilefork.hermesagent.ui.shell

import android.app.Application
import android.graphics.Bitmap
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.island.ChatTurnNews
import com.mobilefork.hermesagent.island.Island
import com.mobilefork.hermesagent.ui.agents.AgentTask
import com.mobilefork.hermesagent.ui.boot.BootUiState
import java.io.File
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The live bar above the tab bar: what works, what ended, and the one place where a change is read, edited and answered. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class LiveDockTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var view: View
    private val models = ViewModelStore()
    private val app get() = RuntimeEnvironment.getApplication() as Application

    @Before fun before() = Island.reset()

    @After fun after() {
        compose.runOnUiThread { models.clear() }
        ChangeApprovalCenter.pending.value.forEach { ChangeApprovalCenter.reject(it.id) }
        Island.reset()
    }

    private fun settle(times: Int = 8) = repeat(times) { Thread.sleep(15); compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }

    private fun until(what: () -> Boolean) {
        repeat(100) { if (what()) return; Thread.sleep(20) }
        error("it did not happen in time")
    }

    private fun openApp(dark: Boolean = false, focused: Boolean = true) {
        AppSettingsStore(app).update {
            (if (dark) it.copy(themeBackgroundHex = "#000000", themeSurfaceHex = "#17171A", themeSurfaceVariantHex = "#2A2A2E")
            else it.copy(themeBackgroundHex = "#FFFFFF", themeSurfaceHex = "#FFFFFF", themeSurfaceVariantHex = "#EBEBED")).copy(languageTag = "en")
        }
        val owner = object : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
            override val viewModelStore = models
            override val defaultViewModelProviderFactory = ViewModelProvider.AndroidViewModelFactory(app)
            override val defaultViewModelCreationExtras = MutableCreationExtras().apply { set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app) }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            CompositionLocalProvider(
                LocalViewModelStoreOwner provides owner,
                LocalWindowInfo provides object : WindowInfo { override val isWindowFocused = focused },
            ) {
                AppShellScreen(bootUiState = BootUiState(), onRetryHermes = {}, openOnboarding = false)
            }
        }
        settle()
        insets()
    }

    private fun insets(keyboard: Int = 0) {
        val density = view.resources.displayMetrics.density
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                view.rootView,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (44 * density).toInt(), 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (24 * density).toInt()))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (keyboard * density).toInt())).build(),
            )
        }
        settle()
    }

    private fun shot(name: String) {
        val dir = System.getenv("HERMES_SHOTS") ?: return
        val image = compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    private fun news(id: String, title: String, line: String, agoMs: Long = 12_000L) =
        ChatTurnNews(id, title, "main", line, System.currentTimeMillis() - agoMs, AgentTask.Searching)

    private fun works(news: ChatTurnNews) {
        Island.chatWorks(news)
        until { Island.cards.value.any { it.id == "chat-${news.conversationId}" } }
        settle()
    }

    private fun ask(json: String, answer: (String) -> Unit = {}): Thread {
        val agent = thread { answer(ChangeApprovalCenter.request(json, 60_000)) }
        until { Island.cards.value.any { it.id.startsWith("change-") } }
        settle(12)
        return agent
    }

    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    @Test
    fun itTakesItsOwnPlaceBetweenTheMessageBoxAndTheTabBar() {
        openApp()
        assertEquals("nothing to say, nothing shown", 0, shown("HermesIsland"))
        val header = bounds("HermesChatMenuButton")
        val boxAtRest = bounds("HermesChatInput")
        works(news("other", "Flights to Lisbon", "Searching the web"))
        shot("dock-working-light")
        val dock = bounds("HermesIsland")
        assertTrue("room for a finger", dock.height >= 48.dp)
        assertTrue("under the message box", bounds("HermesChatInput").bottom <= dock.top)
        assertTrue("above the tab bar", dock.bottom <= bounds("HermesNavHermes").top)
        assertEquals("the header does not move and keeps the agent", header, bounds("HermesChatMenuButton"))
        assertEquals(1, shown("HermesChatAgentPicture"))
        assertEquals(1, shown("HermesIslandStop-chat-other"))
        Island.chatWorks(null)
        until { Island.cards.value.isEmpty() }
        settle(14)
        assertEquals(0, shown("HermesIsland"))
        assertEquals("the message box comes back down", boxAtRest, bounds("HermesChatInput"))
    }

    @Test
    fun aQuestionIsReadEditedAndAcceptedInOnePlace() {
        openApp(dark = true)
        works(news("other", "Flights to Lisbon", "Searching the web"))
        var answer = ""
        val agent = ask(
            """{"tool":"brain_library","kind":"create","title":"Add to Library","target":"Flights","fields":{"title":"Flights","content":"Thursday, 7:20"},"editable":["title","content"]}""",
        ) { answer = it }
        shot("dock-asks-dark")
        compose.onNodeWithTag("HermesChangeApprovalEdit").performClick()
        settle()
        compose.onNodeWithTag("HermesChangeApprovalField_content").performTextReplacement("Friday, 9:10")
        settle()
        shot("dock-edits-dark")
        compose.onNodeWithTag("HermesChangeApprovalAccept").performClick()
        agent.join(5_000)
        assertEquals("accept", JSONObject(answer).getString("decision"))
        assertTrue("the agent gets the corrected text", "Friday, 9:10" in answer)
        settle(2)
        assertEquals(1, shown("HermesIslandAnswered"))
        shot("dock-accepted-dark")
        settle(16)
        assertEquals("the work goes on, folded", 0, shown("HermesChangeApprovalCard"))
        assertEquals(1, shown("HermesIslandStop-chat-other"))
    }

    @Test
    fun aQuestionPutOffWaitsThereAndKeepsWhatWasTyped() {
        openApp()
        ask("""{"tool":"brain_calendar","kind":"create","title":"Add to Calendar","fields":{"title":"Dentist"},"editable":["title"]}""")
        compose.onNodeWithTag("HermesChangeApprovalEdit").performClick()
        settle()
        compose.onNodeWithTag("HermesChangeApprovalField_title").performTextReplacement("Dentist, 10:00")
        compose.onNodeWithTag("HermesChangeApprovalLater").performClick()
        settle()
        assertEquals(0, shown("HermesChangeApprovalCard"))
        shot("dock-later-light")
        compose.onNodeWithTag("HermesIslandReview-" + Island.cards.value.first().id).performClick()
        settle()
        assertEquals(1, shown("HermesChangeApprovalCard"))
        compose.onNodeWithTag("HermesChangeApprovalField_title").assertExists()
        shot("dock-back-light")
    }

    @Test
    fun aQuestionStandsAboveTheKeyboardAndTheRestStepsAside() {
        openApp()
        works(news("other", "Flights to Lisbon", "Searching the web"))
        insets(keyboard = 320)
        assertEquals("only a question comes while typing", 0, shown("HermesIsland"))
        ask("""{"tool":"terminal","kind":"run","title":"Run a command","fields":{"command":"ls"},"editable":["command"]}""")
        shot("dock-keyboard-light")
        assertTrue(bounds("HermesIsland").bottom <= (852 - 320).dp)
    }

    @Test
    fun underAnotherWindowTheSameCardAsksOverIt() {
        openApp(focused = false)
        ask("""{"tool":"terminal","kind":"run","title":"Run a command","fields":{"command":"ls"}}""")
        settle(12)
        assertEquals(1, shown("HermesChangeApprovalCard"))
        assertEquals("never twice", 0, shown("HermesIslandAnswered"))
    }

    @Test
    fun severalThingsOpenIntoAListThatATouchElsewhereFolds() {
        openApp()
        Island.chatEnded(app, news("a", "The week in short", ""), failed = false, detail = "Three meetings and two deadlines.")
        Island.chatEnded(app, news("b", "The contract", ""), failed = true, detail = "The model did not answer.")
        works(news("c", "Flights to Lisbon", "Searching the web"))
        shot("dock-several-light")
        compose.onNodeWithTag("HermesIslandCard-chat-b").performClick()
        settle()
        shot("dock-list-light")
        assertEquals(1, shown("HermesIslandOpen"))
        assertEquals(1, shown("HermesIslandDismiss-chat-a"))
        compose.onAllNodes(isRoot())[0].performTouchInput { click(Offset(width / 2f, height * 0.3f)) }
        settle()
        assertEquals(0, shown("HermesIslandOpen"))
        assertEquals(1, shown("HermesIsland"))
    }

    @Test
    fun goodNewsLeavesByItselfAndAnErrorWaits() {
        openApp()
        Island.chatEnded(app, news("a", "The week in short", ""), failed = false, detail = "Three meetings.")
        until { Island.cards.value.size == 1 }
        settle()
        shot("dock-done-light")
        assertEquals(1, shown("HermesIsland"))
        compose.mainClock.advanceTimeBy(16_000)
        settle(14)
        assertEquals(0, shown("HermesIsland"))
        Island.chatEnded(app, news("b", "The contract", ""), failed = true, detail = "The model did not answer.")
        until { Island.cards.value.size == 1 }
        settle()
        compose.mainClock.advanceTimeBy(16_000)
        settle()
        assertEquals(1, shown("HermesIsland"))
    }

    @Test
    fun switchedOffItStillAsks() {
        openApp()
        Island.setEnabled(app, false)
        works(news("other", "Flights to Lisbon", "Searching the web"))
        assertEquals(0, shown("HermesIsland"))
        ask("""{"tool":"terminal","kind":"run","title":"Run a command","fields":{"command":"ls"}}""")
        assertEquals(1, shown("HermesChangeApprovalCard"))
        Island.setEnabled(app, true)
    }

    /** While the person talks live, the chat's picture speaks and the bar comes only to ask. */
    @Test
    fun aLiveTalkIsNotTalkedOver() {
        openApp()
        Island.talkingLive.value = true
        works(news("other", "Flights to Lisbon", "Searching the web"))
        assertEquals(0, shown("HermesIsland"))
        ask("""{"tool":"terminal","kind":"run","title":"Run a command","fields":{"command":"ls"}}""")
        assertEquals(1, shown("HermesChangeApprovalAccept"))
    }

    @Test
    fun automationsKeepTheTabBarAtHand() {
        openApp()
        compose.onNodeWithTag("HermesChatMenuButton").performClick(); settle()
        compose.onNodeWithTag("nav_item_automations").performClick(); settle()
        shot("automations-bar-light")
        assertEquals(1, shown("HermesAutomationsPage"))
        val bar = bounds("HermesNavHistory")
        assertTrue("the message box stands above the bar", bounds("HermesAutomationsAssist").bottom <= bar.top)
        compose.onNodeWithTag("HermesNavHistory").performClick(); settle(12)
        assertEquals("a tap on the bar leaves the page", 0, shown("HermesAutomationsPage"))
    }

    @Test
    fun theWayItOpens() {
        openApp()
        works(news("other", "Flights to Lisbon", "Searching the web"))
        thread { ChangeApprovalCenter.request("""{"tool":"terminal","kind":"run","title":"Clean up photos older than a year?","target":"Terminal","fields":{"command":"find ~/Photos -mtime +365 -delete"}}""", 60_000) }
        until { Island.cards.value.size == 2 }
        repeat(8) { frame ->
            compose.mainClock.advanceTimeBy(if (frame == 7) 600 else 64)
            compose.waitForIdle()
            shot("move-$frame")
        }
        compose.onNodeWithTag("HermesChangeApprovalAccept").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        shot("move-accepted")
        settle(16)
        assertEquals("the work goes on, folded", 0, shown("HermesChangeApprovalCard"))
    }
}
