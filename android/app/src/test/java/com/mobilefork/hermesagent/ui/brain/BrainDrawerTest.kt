package com.mobilefork.hermesagent.ui.brain

import android.app.Application
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.mobilefork.hermesagent.data.ConversationStore
import com.mobilefork.hermesagent.data.StoredConversationMessage
import com.mobilefork.hermesagent.island.ChatTurnNews
import com.mobilefork.hermesagent.island.Island
import com.mobilefork.hermesagent.ui.agents.AgentTask
import com.mobilefork.hermesagent.ui.boot.BootUiState
import com.mobilefork.hermesagent.ui.shell.AppShellScreen
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The side menu in the whole app: its search, the phone's back key, and the conversation it opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w393dp-h852dp-xxhdpi")
class BrainDrawerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app get() = RuntimeEnvironment.getApplication() as Application
    private val models = ViewModelStore()
    private lateinit var view: View

    @Before fun before() = Island.reset()
    @After fun after() {
        compose.runOnUiThread { models.clear() }
        Island.reset()
    }

    private fun settle() = repeat(10) { Thread.sleep(8); compose.mainClock.advanceTimeBy(150); compose.waitForIdle() }

    private fun talk(title: String, lines: Int): String {
        val chats = ConversationStore(app)
        val id = chats.createNewConversation(title).sessionId
        chats.upsertMessages(
            id,
            listOf(
                StoredConversationMessage("u-$title", "user", "Despre $title", 1_000),
                StoredConversationMessage("a-$title", "assistant", List(lines) { "Rândul ${it + 1} despre $title." }.joinToString("\n\n"), 2_000),
            ),
        )
        return id
    }

    private fun open() {
        // The shared factory keeps the application of the first test that ran, and with it that test's conversations.
        val owner = object : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
            override val viewModelStore = models
            override val defaultViewModelProviderFactory = ViewModelProvider.AndroidViewModelFactory(app)
            override val defaultViewModelCreationExtras = MutableCreationExtras().apply { set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app) }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { AppShellScreen(bootUiState = BootUiState(), onRetryHermes = {}, openOnboarding = false) }
        }
        settle()
        val d = view.resources.displayMetrics.density
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                view.rootView,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (32 * d).toInt(), 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (24 * d).toInt())).build(),
            )
        }
        settle()
    }

    /** The conversations are read on another thread, so their rows come a moment after the menu. */
    private fun tap(tag: String) {
        repeat(40) { if (compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()) settle() }
        compose.onNodeWithTag(tag).performClick()
        settle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    @Test
    fun theSearchTakesTheTitlesPlaceAndBackLeavesItBeforeTheMenu() {
        val trip = talk("Lisabona", 1)
        val food = talk("Papanași", 1)
        open()
        tap("HermesChatMenuButton")
        tap("drawer_search_btn")
        compose.onNodeWithTag("drawer_search_input").assertIsFocused()
        compose.onAllNodesWithTag("nav_item_workspaces").assertCountEquals(0)
        // Both can be opened before a word is written, and what is written picks among them.
        compose.onAllNodesWithTag("drawer_conversation_$food").assertCountEquals(1)
        compose.onNodeWithTag("drawer_search_input").performTextInput("lisab")
        settle()
        compose.onAllNodesWithTag("drawer_conversation_$trip").assertCountEquals(1)
        compose.onAllNodesWithTag("drawer_conversation_$food").assertCountEquals(0)

        back()
        compose.onAllNodesWithTag("drawer_search_input").assertCountEquals(0)
        compose.onAllNodesWithTag("nav_item_workspaces").assertCountEquals(1)
        assertTrue(bounds("nav_drawer").left.value >= -1f)
        back()
        assertTrue(bounds("nav_drawer").right.value <= 1f)
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun plusOpensTheSmallMenuAndMoreOpensTheWholeSheet() {
        open()
        tap("HermesChatMoreInputActionsButton")
        compose.onAllNodesWithTag("HermesChatQuickCamera").assertCountEquals(1)
        compose.onAllNodesWithTag("HermesChatContextSheet").assertCountEquals(0)
        tap("HermesChatQuickMore")
        compose.onAllNodesWithTag("HermesChatQuickCamera").assertCountEquals(0)
        compose.onAllNodesWithTag("HermesChatThinkingCard").assertCountEquals(1)
        // Every change is asked about: there is no mode that skips the question.
        compose.onAllNodesWithTag("HermesChatPermissionsRow").assertCountEquals(0)
    }

    @Test
    fun aConversationOpensAtItsLastLineAndStaysThereWhenTheIslandComes() {
        val id = talk("Lisabona", 40)
        talk("Papanași", 1)
        open()
        tap("HermesChatMenuButton")
        tap("drawer_conversation_$id")
        fun lastLineIsSeen() = assertTrue(
            "under the message box: ${bounds("HermesReplyActions")} ${bounds("HermesChatComposerFrame")}",
            bounds("HermesReplyActions").bottom.value <= bounds("HermesChatComposerFrame").top.value + 1f,
        )
        lastLineIsSeen()
        val before = bounds("HermesChatComposerFrame").top
        Island.chatWorks(ChatTurnNews("other", "Papanași", "main", "Caută pe web", System.currentTimeMillis(), AgentTask.Searching))
        settle(); settle()
        org.junit.Assert.assertEquals("the message box does not move", before, bounds("HermesChatComposerFrame").top)
        lastLineIsSeen()
    }
}
