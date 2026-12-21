package com.mobilefork.hermesagent.ui.shell

import android.app.Application
import android.graphics.Bitmap
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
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
import java.io.File
import kotlin.concurrent.thread

/** The island around the camera: folded while agents work, open for a question and for news. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ro-w393dp-h852dp-xxhdpi")
class CameraIslandTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var view: View
    private val models = ViewModelStore()
    private val app get() = RuntimeEnvironment.getApplication() as Application

    @Before fun before() {
        Island.reset()
        cameraSpotForTest = CameraSpot(26.dp, 22.dp)
    }

    @After fun after() {
        compose.runOnUiThread { models.clear() }
        ChangeApprovalCenter.pending.value.forEach { ChangeApprovalCenter.reject(it.id) }
        Island.reset()
        cameraSpotForTest = null
    }

    private fun settle(times: Int = 8) = repeat(times) { Thread.sleep(15); compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }

    private fun until(what: () -> Boolean) {
        repeat(100) { if (what()) return; Thread.sleep(20) }
        error("it did not happen in time")
    }

    private fun openApp(dark: Boolean = false, focused: Boolean = true) {
        AppSettingsStore(app).update {
            (if (dark) it.copy(themeBackgroundHex = "#000000", themeSurfaceHex = "#17171A", themeSurfaceVariantHex = "#2A2A2E")
            else it.copy(themeBackgroundHex = "#FFFFFF", themeSurfaceHex = "#FFFFFF", themeSurfaceVariantHex = "#EBEBED")).copy(languageTag = "ro")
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
        val density = view.resources.displayMetrics.density
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                view.rootView,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (44 * density).toInt(), 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (24 * density).toInt())).build(),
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
        settle(10)
        return agent
    }

    private fun shown(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    @Test
    fun itAppearsWithTheWorkOpensWithATapAndFoldsWithATouchElsewhere() {
        openApp()
        assertEquals("nothing to say, nothing shown", 0, shown("HermesIsland"))
        works(news("other", "Zboruri spre Lisabona", "Caută pe web"))
        shot("island-folded-light")
        val folded = compose.onNodeWithTag("HermesIsland").getUnclippedBoundsInRoot()
        assertTrue("clear of the clock and the battery", folded.left > 110.dp && folded.right < 283.dp)
        assertTrue("room for a finger", folded.height >= 48.dp)
        compose.onNodeWithTag("HermesIsland").performClick()
        settle()
        shot("island-open-light")
        assertEquals(1, shown("HermesIslandStop-chat-other"))
        compose.onAllNodes(isRoot())[0].performTouchInput { click(Offset(width / 2f, height * 0.7f)) }
        settle()
        assertEquals(0, shown("HermesIslandOpen"))
    }

    @Test
    fun aQuestionOpensItAndAcceptAnswersTheAgent() {
        openApp(dark = true)
        works(news("other", "Curăță pozele vechi", "Rulează o comandă"))
        var answer = ""
        val agent = ask("""{"tool":"terminal","kind":"run","title":"Rulează o comandă","target":"Terminal","fields":{"command":"find ~/Poze -older 365 -print"}}""") { answer = it }
        shot("island-asks-dark")
        compose.onAllNodesWithTag("HermesChangeApprovalCard").assertCountEquals(0)
        compose.onNodeWithTag("HermesIslandAccept").performClick()
        agent.join(5_000)
        assertEquals("accept", JSONObject(answer).getString("decision"))
        settle(12)
        assertEquals("the work goes on, folded", 0, shown("HermesIslandAccept"))
    }

    @Test
    fun theQuestionCanBeReadInFullAndNeverWaitsUnderASheet() {
        openApp()
        ask("""{"tool":"brain_calendar","kind":"delete","title":"Șterge un eveniment","target":"Dentist, joi 10:00","fields":{}}""")
        shot("island-delete-light")
        compose.onNodeWithTag("HermesIslandCard-" + Island.cards.value.first().id).performClick()
        settle()
        assertEquals(1, shown("HermesChangeApprovalCard"))
        compose.onNodeWithTag("HermesChangeApprovalLater").performClick()
        settle()
        assertEquals(0, shown("HermesChangeApprovalCard"))
        compose.onNodeWithTag("HermesIsland").performClick()
        settle()
        compose.onNodeWithTag("HermesIslandCard-" + Island.cards.value.first().id).performClick()
        settle()
        assertEquals("a change put off opens again from the island", 1, shown("HermesChangeApprovalCard"))
    }

    @Test
    fun underAnotherWindowTheLargeCardAsks() {
        openApp(focused = false)
        ask("""{"tool":"terminal","kind":"run","title":"Rulează o comandă","fields":{"command":"ls"}}""")
        settle(12)
        assertEquals(1, shown("HermesChangeApprovalCard"))
    }

    @Test
    fun newsFromElsewhereOpensItForAMomentThenWaits() {
        openApp()
        Island.chatEnded(app, news("a", "Rezumatul săptămânii", ""), failed = false, detail = "Ai trei întâlniri și două termene. Cel mai urgent e raportul de vineri.")
        Island.chatEnded(app, news("b", "Traducerea contractului", ""), failed = true, detail = "Modelul nu a răspuns.")
        until { Island.cards.value.size == 2 }
        settle()
        shot("island-news-light")
        assertEquals(1, shown("HermesIslandOpen"))
        compose.mainClock.advanceTimeBy(6_000)
        settle()
        assertEquals(0, shown("HermesIslandOpen"))
        assertEquals("it waits to be seen", 1, shown("HermesIsland"))
        shot("island-waiting-light")
    }

    @Test
    fun switchedOffTheLargeCardAsksAsBefore() {
        openApp()
        Island.setEnabled(app, false)
        settle()
        ask("""{"tool":"terminal","kind":"run","title":"Rulează o comandă","fields":{"command":"ls"}}""")
        assertEquals(0, shown("HermesIsland"))
        assertEquals(1, shown("HermesChangeApprovalCard"))
        Island.setEnabled(app, true)
    }

    /** The agent is in one place: in the chat at rest, on the island while that has something to say. */
    @Test
    fun oneAgentAtATimeAndNothingElseMoves() {
        openApp()
        val menu = compose.onNodeWithTag("HermesChatMenuButton").getUnclippedBoundsInRoot()
        assertEquals(1, shown("HermesChatAgentPicture"))
        shot("one-rest")
        works(news("other", "Zboruri spre Lisabona", "Caută pe web"))
        settle()
        shot("one-working")
        assertEquals(0, shown("HermesChatAgentPicture"))
        assertEquals("the buttons stay where they were", menu, compose.onNodeWithTag("HermesChatMenuButton").getUnclippedBoundsInRoot())
        Island.chatWorks(null)
        until { Island.cards.value.isEmpty() }
        settle(12)
        assertEquals(1, shown("HermesChatAgentPicture"))
        assertEquals(0, shown("HermesIsland"))
    }

    /** While the person talks live, the chat's picture speaks and the island comes only to ask. */
    @Test
    fun aLiveTalkKeepsThePictureInTheChat() {
        openApp()
        Island.talkingLive.value = true
        works(news("other", "Zboruri spre Lisabona", "Caută pe web"))
        assertEquals(0, shown("HermesIsland"))
        ask("""{"tool":"terminal","kind":"run","title":"Rulează o comandă","fields":{"command":"ls"}}""")
        assertEquals(1, shown("HermesIslandAccept"))
    }

    @Test
    fun theWayItOpens() {
        openApp()
        works(news("other", "Curăță pozele vechi", "Rulează o comandă"))
        thread { ChangeApprovalCenter.request("""{"tool":"terminal","kind":"run","title":"Curăț pozele mai vechi de un an?","target":"Terminal","fields":{"command":"find ~/Poze -mtime +365 -delete"}}""", 60_000) }
        until { Island.cards.value.size == 2 }
        repeat(8) { frame ->
            compose.mainClock.advanceTimeBy(if (frame == 7) 600 else 64)
            compose.waitForIdle()
            shot("move-$frame")
        }
        compose.onNodeWithTag("HermesIslandAccept").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        shot("move-accepted")
        settle(16)
        assertEquals("the work goes on, folded", 0, shown("HermesIslandOpen"))
    }
}
