package com.mobilefork.hermesagent.ui.shell

import android.app.Application
import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.approval.PersonCheck
import com.mobilefork.hermesagent.approval.personCheckForTest
import com.mobilefork.hermesagent.automations.AutomationEngine
import com.mobilefork.hermesagent.automations.AutomationWorker
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.automations.RunStatus
import com.mobilefork.hermesagent.automations.normalizeFlow
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import kotlinx.coroutines.runBlocking
import com.mobilefork.hermesagent.data.ConversationStore
import com.mobilefork.hermesagent.data.StoredConversationMessage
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

/** At the top only news, under the phone's own line of clock and signal; in the chat every question, and what came of it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class TopIslandTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var view: View
    private val models = ViewModelStore()
    private val app get() = RuntimeEnvironment.getApplication() as Application

    /** The conversation on screen, with one question and its reply. */
    private lateinit var here: String

    @Before fun before() {
        Island.reset()
        val chats = ConversationStore(app)
        here = chats.createNewConversation("Papanași").sessionId
        val now = System.currentTimeMillis()
        chats.upsertMessages(
            here,
            listOf(
                StoredConversationMessage("u", "user", "Ce îmi trebuie pentru papanași?", now - 60_000),
                StoredConversationMessage("a", "assistant", "Pentru patru porții: 500 g brânză de vaci, 2 ouă, 150 g griș, smântână și dulceață de vișine.", now - 30_000),
            ),
        )
    }

    @After fun after() {
        compose.runOnUiThread { models.clear() }
        ChangeApprovalCenter.pending.value.forEach { ChangeApprovalCenter.reject(it.id) }
        ChangeApprovalCenter.forget(here)
        personCheckForTest = null
        Island.reset()
    }

    private fun settle(times: Int = 8) = repeat(times) { Thread.sleep(15); compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }

    private fun until(what: () -> Boolean) {
        repeat(100) { if (what()) return; Thread.sleep(20) }
        error("it did not happen in time")
    }

    private fun openApp(dark: Boolean = false, focused: Boolean = true, language: String = "ro") {
        AppSettingsStore(app).update {
            (if (dark) it.copy(themeBackgroundHex = "#000000", themeSurfaceHex = "#17171A", themeSurfaceVariantHex = "#2A2A2E")
            else it.copy(themeBackgroundHex = "#FFFFFF", themeSurfaceHex = "#FFFFFF", themeSurfaceVariantHex = "#EBEBED")).copy(languageTag = language)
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
                Box {
                    AppShellScreen(bootUiState = BootUiState(), onRetryHermes = {}, openOnboarding = false)
                    if (System.getenv("HERMES_SHOTS") != null) PhoneBar(dark)
                }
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
    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
    private fun says(text: String) = compose.onAllNodes(hasText(text, substring = true) or hasContentDescription(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun elsewhere() { compose.onNodeWithTag("HermesNavHistory").performClick(); settle(12) }

    private val library = """{"tool":"brain_library","kind":"create","title":"Add to Library","target":"Papanași","fields":{"action":"create","title":"Papanași","content":"500 g brânză de vaci, 2 ouă, 150 g griș.","tags":"rețete, desert"},"editable":["title","content","tags"]}"""
    private val mail = """{"tool":"mcp_gmail_send_email","kind":"send","title":"Gmail: send email","target":"Gmail","fields":{"to":"proprietar@exemplu.ro","subject":"Contractul de chirie","body":"Bună ziua,\n\nVă confirm că prelungim contractul cu un an, în aceleași condiții.\n\nMulțumesc,\nCătălin"},"editable":["to","subject","body"]}"""
    private val payment = """{"tool":"brain_browser","kind":"pay","title":"Press “Plătește acum”","target":"booking.com","note":"This looks like a payment or an order. Check the page before you accept.","fields":{"amount":"148,50 €","merchant":"booking.com","card":"Visa •••• 4242","button":"Plătește acum","page":"Finalizează rezervarea"}}"""

    @Test
    fun theAgentSaysUnderItsPictureWhatItDoes() {
        openApp()
        assertEquals("nothing to say, nothing shown", 0, shown("HermesIsland"))
        val picture = bounds("HermesChatAgentPicture")
        val composer = bounds("HermesChatInput")
        works(news(here, "Papanași", "Caută pe web", 42_000))
        shot("lucreaza")
        val island = bounds("HermesIsland")
        assertEquals("nothing moves for it", picture, bounds("HermesChatAgentPicture"))
        assertEquals(composer, bounds("HermesChatInput"))
        assertTrue("behind the picture's edge and under it: $picture $island", island.top < picture.bottom && island.bottom >= picture.bottom + 36.dp)
        assertEquals("in the middle", (picture.left + picture.right).value, (island.left + island.right).value, 2f)
        assertTrue("its name, and what it does", says("Brain") && says("Caută pe web"))
        assertEquals("Stop is by the message box", 0, shown("HermesIslandStop-chat-$here"))
        ChangeApprovalCenter.turnConversation = here
        ask(library)
        shot("asteapta-aici")
        assertTrue(says("Are nevoie de acordul tău"))
        Island.chatWorks(null)
        settle(16)
        assertEquals(0, shown("HermesIsland"))
    }

    @Test
    fun workInAnotherConversationIsSaidThereTooAndATapOpensIt() {
        openApp(dark = true)
        works(news("other", "Zboruri spre Lisabona", "Caută pe web", 42_000))
        shot("alta-conversatie-inchis")
        assertTrue(says("Zboruri spre Lisabona") && says("Caută pe web"))
    }

    /** A page without a picture has it at its top, still clear of the clock and the signal. */
    @Test
    fun onAPageWithoutAPictureItIsAtTheTopUnderThePhonesOwnLine() {
        openApp()
        elsewhere()
        works(news("other", "Zboruri spre Lisabona", "Caută pe web", 42_000))
        shot("alta-pagina")
        assertEquals("only Stop", 1, shown("HermesIslandStop-chat-other"))
        assertTrue(bounds("HermesIsland").top in 44.dp..52.dp && bounds("HermesIsland").height >= 44.dp)
    }

    @Test
    fun itIsAsWideAsItsWords() {
        openApp()
        works(news(here, "x", "Scrie", 5_000))
        shot("scurt")
        val small = bounds("HermesIsland")
        works(news(here, "x", "Compară prețurile la trei companii", 65_000))
        shot("mediu")
        val wide = bounds("HermesIsland")
        assertTrue(wide.width > small.width + 60.dp)
        assertEquals("one line", small.height, wide.height)
        works(news(here, "x", "Citește documentele din dosarul contractului și le compară cu varianta trimisă de proprietar săptămâna trecută pe e-mail", 65_000))
        shot("lung")
        val long = bounds("HermesIsland")
        assertTrue("inside the screen: $long", long.left >= 0.dp && long.right <= 393.dp && long.height == small.height)
    }

    @Test
    fun theBottomBarIsGone() {
        openApp()
        val box = bounds("HermesChatInput")
        works(news("other", "Zboruri", "Caută pe web"))
        assertEquals("nothing stands between the message box and the tabs", box.bottom, bounds("HermesChatInput").bottom)
    }

    @Test
    fun aLightQuestionIsReadEditedAndAcceptedInTheChatAndStaysThere() {
        openApp()
        var answer = ""
        ChangeApprovalCenter.turnConversation = here
        val agent = ask(library) { answer = it }
        shot("librarie")
        assertEquals("the chat asks by itself", 0, shown("HermesIsland"))
        assertTrue(says("Adaugă în librărie"))
        assertTrue("over the message box", bounds("HermesChangeApprovalAccept").bottom <= bounds("HermesChatInput").top)
        compose.onNodeWithTag("HermesChangeApprovalEdit").performClick()
        settle()
        compose.onNodeWithTag("HermesChangeApprovalField_content").performTextReplacement("Fără griș.")
        settle()
        shot("librarie-editeaza")
        compose.onNodeWithTag("HermesChangeApprovalAccept").performClick()
        agent.join(5_000)
        assertEquals("accept", JSONObject(answer).getString("decision"))
        assertTrue("the agent gets the corrected text", "Fără griș." in answer)
        settle(12)
        shot("librarie-acceptat")
        assertEquals(0, shown("HermesChangeApprovalCard"))
        assertEquals("it stays in the conversation", 1, shown("HermesApprovalAnswered"))
        assertTrue(says("Acceptat"))
    }

    @Test
    fun onAnotherPageTheTopOnlySaysItWaitsAndLeadsToTheCard() {
        openApp()
        elsewhere()
        ChangeApprovalCenter.turnConversation = here
        ask(mail)
        shot("asteapta-in-chat")
        assertTrue(says("Te așteaptă în chat"))
        assertEquals("nothing is answered up there", 0, shown("HermesChangeApprovalAccept"))
        compose.onNodeWithTag("HermesIsland").performClick()
        settle(20)
        assertEquals(1, shown("HermesChangeApprovalCard"))
        assertEquals(0, shown("HermesIsland"))
        assertTrue("all that is sent can be read", says("proprietar@exemplu.ro") && says("Contractul de chirie") && says("prelungim contractul"))
        shot("email")
        compose.onNodeWithTag("HermesChangeApprovalReject").performClick()
        settle(12)
        shot("email-respins")
        assertTrue(says("Respins"))
    }

    @Test
    fun moneyLeavesOnlyAfterThePhoneChecksWhoHoldsIt() {
        openApp()
        var answer = ""
        ChangeApprovalCenter.turnConversation = here
        val agent = ask(payment) { answer = it }
        shot("plata")
        assertTrue(says("148,50 €") && says("booking.com") && says("Visa •••• 4242") && says("Se anulează singură în"))
        val id = ChangeApprovalCenter.pending.value.single().id
        Island.answer(app, com.mobilefork.hermesagent.island.IslandHandle.Change(id), yes = true)
        ChangeApprovalCenter.accept(id)
        personCheckForTest = { PersonCheck.Refused }
        compose.onNodeWithTag("HermesChangeApprovalAccept").performClick(); settle(4)
        personCheckForTest = { PersonCheck.NoLock }
        compose.onNodeWithTag("HermesChangeApprovalAccept").performClick(); settle(4)
        assertTrue(says("Pune întâi o blocare de ecran"))
        assertEquals("nothing was paid yet", "", answer)
        personCheckForTest = { PersonCheck.Passed }
        compose.onNodeWithTag("HermesChangeApprovalAccept").performClick()
        agent.join(5_000)
        assertEquals("accept", JSONObject(answer).getString("decision"))
        settle(12)
        shot("plata-acceptata")
        assertTrue("how much stays in the history", says("Confirmă plata · 148,50 € · booking.com"))
    }

    @Test
    fun aCommandStandsAboveTheKeyboardWhileItIsEdited() {
        openApp()
        ask("""{"tool":"terminal","kind":"run","title":"Run a command","fields":{"command":"rm -r ~/tmp"},"editable":["command"]}""")
        compose.onNodeWithTag("HermesChangeApprovalEdit").performClick(); settle()
        insets(keyboard = 320); settle(8)
        assertTrue(bounds("HermesChangeApprovalAccept").bottom <= (852 - 320).dp)
    }

    @Test
    fun goodNewsPassesByAndAnErrorStaysUntilItIsSeen() {
        openApp()
        val header = bounds("HermesChatMenuButton")
        Island.chatEnded(app, news("a", "Rezumatul săptămânii", ""), failed = false, detail = "Ai trei întâlniri și două termene.")
        until { Island.cards.value.size == 1 }
        settle()
        shot("gata")
        assertTrue(says("Gata"))
        compose.mainClock.advanceTimeBy(5_000)
        settle(20)
        assertEquals(0, shown("HermesIsland"))
        assertEquals("the page is back where it was", header, bounds("HermesChatMenuButton"))
        Island.chatEnded(app, news("b", "Contract chirie", ""), failed = true, detail = "Modelul nu a răspuns.")
        until { Island.cards.value.size == 1 }
        settle()
        shot("eroare")
        compose.mainClock.advanceTimeBy(16_000)
        settle()
        assertTrue(says("Modelul nu a răspuns."))
        compose.onNodeWithTag("HermesIsland").performTouchInput { swipeUp() }
        settle(14)
        assertEquals("pushed up, it leaves", 0, shown("HermesIsland"))
    }

    @Test
    fun severalThingsAreOneCapsuleWithACount() {
        openApp(dark = true)
        Island.chatEnded(app, news("b", "Contract chirie", ""), failed = true, detail = "Modelul nu a răspuns.")
        works(news("other", "Zboruri spre Lisabona", "Caută pe web", 42_000))
        until { Island.cards.value.size == 2 }
        settle(12)
        shot("mai-multe-inchis")
        assertTrue(says("+1"))
        assertEquals(1, shown("HermesIsland"))
    }

    /** An automation that waits at one step. */
    private fun waitingRun(step: Map<String, Any?>): String {
        val store = Automations.store(app)
        val doc = normalizeFlow(
            mapOf(
                "name" to "Raport săptămânal",
                "nodes" to listOf(mapOf("id" to "t", "kind" to "trigger"), mapOf("id" to "a", "x" to 300) + step, mapOf("id" to "o", "kind" to "output", "x" to 600, "config" to mapOf("message" to "ok"))),
                "edges" to listOf(mapOf("source" to "t", "target" to "a"), mapOf("source" to "a", "target" to "o")),
            ),
        )
        val worker = object : AutomationWorker {
            override suspend fun agent(agentName: String, task: String, timeoutMinutes: Int, sessionId: String?, model: String) = "ok"
            override suspend fun complete(system: String, prompt: String, model: String, images: List<String>) = "ok"
            override suspend fun media(kind: String, args: Map<String, Any?>) = ""
            override fun notify(title: String, text: String, ownerId: String, routine: Boolean) = Unit
        }
        val engine = AutomationEngine(store, worker, { AutomationWords("ro") })
        val run = engine.start(store.createWorkflow(doc).id, false, doc, 1)
        runBlocking { engine.execute(run) }
        until { Island.cards.value.any { it.id == "run-$run" } }
        settle(12)
        return run
    }

    @Test
    fun anAutomationAsksInTheChatAndGoesOnOnceAnswered() {
        openApp()
        val run = waitingRun(mapOf("kind" to "approval", "config" to mapOf("message" to "Trimit raportul săptămânii către echipă?")))
        shot("automatizare")
        assertEquals(1, shown("HermesChatStepAsk"))
        assertEquals("not said twice", 0, shown("HermesIsland"))
        assertTrue(says("Trimit raportul săptămânii către echipă?"))
        compose.onNodeWithTag("HermesChatStepNo").performClick()
        until { Automations.store(app).run(run)!!.status == RunStatus.rejected }
        settle(16)
        assertEquals(0, shown("HermesChatStepAsk"))
        assertTrue(says("Respins"))
    }

    @Test
    fun anAutomationThatNeedsAWrittenAnswerGetsItInTheChat() {
        openApp()
        waitingRun(mapOf("kind" to "answer", "config" to mapOf("message" to "Pentru câte persoane rezerv?", "fields" to listOf(mapOf("label" to "Persoane", "type" to "number")))))
        shot("automatizare-raspuns")
        assertEquals(1, shown("HermesChatStepAsk"))
        assertEquals("a yes is not an answer here", 0, shown("HermesChatStepYes"))
        compose.onNodeWithTag("HermesChangeApprovalLater").performClick()
        settle(16)
        assertEquals("it can wait on the automation's page", 0, shown("HermesChatStepAsk"))
    }

    @Test
    fun switchedOffItStillSaysThatAQuestionWaits() {
        openApp()
        elsewhere()
        Island.setEnabled(app, false)
        works(news("other", "Zboruri", "Caută pe web"))
        assertEquals(0, shown("HermesIsland"))
        ChangeApprovalCenter.turnConversation = here
        ask(library)
        assertEquals(1, shown("HermesIsland"))
        Island.setEnabled(app, true)
    }

    @Test
    fun darkCards() {
        openApp(dark = true)
        ChangeApprovalCenter.turnConversation = here
        ask(payment)
        shot("plata-inchis")
        elsewhere()
        shot("asteapta-inchis")
        assertEquals(1, shown("HermesIsland"))
    }

    @Test
    fun stoppingTheWorkTurnsDownWhatItAskedFor() {
        openApp()
        ChangeApprovalCenter.turnConversation = here
        var answer = ""
        val agent = ask(library) { answer = it }
        ChangeApprovalCenter.rejectAll(here)
        agent.join(5_000)
        assertEquals("reject", JSONObject(answer).getString("decision"))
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
}

/** The phone's own line, drawn in the pictures alone, to see that nothing lies over it. */
@androidx.compose.runtime.Composable
private fun PhoneBar(dark: Boolean) {
    val ink = if (dark) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Black
    androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.size(393.dp, 44.dp)) {
        fun x(v: Float) = v.dp.toPx()
        val paint = android.graphics.Paint().apply { color = if (dark) -1 else -0x1000000; textSize = x(15f); isAntiAlias = true; isFakeBoldText = true }
        drawContext.canvas.nativeCanvas.drawText("12:30", x(28f), x(27f), paint)
        // Bluetooth, Wi-Fi, signal and battery.
        val b = androidx.compose.ui.graphics.Path().apply { moveTo(x(293f), x(18f)); lineTo(x(300f), x(25f)); lineTo(x(296.5f), x(28.5f)); lineTo(x(296.5f), x(15f)); lineTo(x(300f), x(18.5f)); lineTo(x(293f), x(25.5f)) }
        drawPath(b, ink, style = androidx.compose.ui.graphics.drawscope.Stroke(x(1.3f)))
        listOf(3f, 6.5f, 10f).forEach { r -> drawArc(ink, 225f, 90f, false, Offset(x(314f - r), x(28f - r)), androidx.compose.ui.geometry.Size(x(r * 2), x(r * 2)), style = androidx.compose.ui.graphics.drawscope.Stroke(x(1.8f))) }
        repeat(4) { i -> drawRect(ink, Offset(x(329f + i * 4), x(25f - i * 2.6f)), androidx.compose.ui.geometry.Size(x(2.8f), x(3f + i * 2.6f))) }
        drawRoundRect(ink, Offset(x(351f), x(17f)), androidx.compose.ui.geometry.Size(x(20f), x(11f)), androidx.compose.ui.geometry.CornerRadius(x(3f)))
        drawCircle(androidx.compose.ui.graphics.Color.Black, x(12f), Offset(x(196.5f), x(22f)))
    }
}
