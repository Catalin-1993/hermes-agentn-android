package com.mobilefork.hermesagent.island

import android.app.Application
import android.app.Notification
import android.content.Intent
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.automations.RunRecord
import com.mobilefork.hermesagent.automations.RunStatus
import com.mobilefork.hermesagent.automations.StepState
import com.mobilefork.hermesagent.automations.StepStatus
import com.mobilefork.hermesagent.automations.normalizeFlow
import com.mobilefork.hermesagent.ui.i18n.IslandWords
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IslandCardsTest {
    private val app get() = RuntimeEnvironment.getApplication() as Application
    private val words = IslandWords("ro")

    private fun card(id: String, mood: IslandMood, since: Long) = IslandCard(id, mood, id, "", IslandTarget.Chat(id), since)

    private fun run(status: RunStatus, waitingOn: String = "") = RunRecord(
        id = "r", ownerId = "w", routine = false, mode = "all", startNode = "", status = status, trigger = emptyMap(),
        doc = normalizeFlow(
            mapOf(
                "name" to "Raport", "nodes" to listOf(
                    mapOf("id" to "when", "kind" to "trigger", "config" to mapOf("type" to "manual")),
                    mapOf("id" to "ok", "kind" to "approval", "title" to "Verific", "config" to mapOf("message" to "Trimit?")),
                ),
            ),
        ),
        version = 1, createdAt = 5, waitingNode = waitingOn,
        steps = listOf(StepState("ok", if (status == RunStatus.running) StepStatus.running else StepStatus.waiting, output = "Trimit?")),
    )

    @Test
    fun aQuestionLeadsThenFailuresThenEndingsThenWork() {
        val cards = arrangeCards(
            listOf(card("work", IslandMood.Working, 9), card("done", IslandMood.Done, 8), card("late", IslandMood.NeedsYou, 7), card("first", IslandMood.NeedsYou, 2), card("bad", IslandMood.Failed, 1)),
        )
        assertEquals(listOf("first", "late", "bad", "done", "work"), cards.map { it.id })
    }

    @Test
    fun aRunSaysItsStepAsksForYesOrNoAndIsQuietWhenStopped() {
        assertEquals("Rulează · Verific", runCard(run(RunStatus.running), words)!!.line)
        val asks = runCard(run(RunStatus.waiting, "ok"), words)!!
        assertTrue(asks.answerable)
        assertEquals("Trimit?", asks.detail)
        assertNull(runCard(run(RunStatus.cancelled), words))
    }

    @Test
    fun theClockReadsLikeAClock() {
        assertEquals(listOf("0:07", "12:40", "1:02:03"), listOf(7_000L, 760_000L, 3_723_000L).map(::islandClock))
    }

    @Test
    fun theWorkSignCanBeAChipAndAQuestionTakesItsPlace() {
        val work = card("work", IslandMood.Working, 1)
        val alone = IslandNotice.workNotice(app, listOf(work), words)
        assertTrue(alone.extras.getBoolean("android.requestPromotedOngoing"))
        assertTrue(alone.flags and Notification.FLAG_ONGOING_EVENT != 0)
        val ask = work.copy(id = "a", mood = IslandMood.NeedsYou, handle = IslandHandle.Change("x"), detail = "rm x")
        assertFalse(IslandNotice.workNotice(app, listOf(ask, work), words).extras.getBoolean("android.requestPromotedOngoing"))
        val notice = IslandNotice.askNotice(app, ask, words)
        assertEquals(listOf("Respinge", "Acceptă"), notice.actions.map { it.title.toString() })
        assertTrue("a locked phone must not answer", notice.actions.all { it.isAuthenticationRequired })
        assertEquals(0, IslandNotice.askNotice(app, ask.copy(handle = IslandHandle.RunStep("r", "n", yesOrNo = false)), words).actions?.size ?: 0)
    }

    @Test
    fun acceptOnTheNotificationAnswersTheAgent() {
        var answer = ""
        val agent = thread { answer = ChangeApprovalCenter.request("""{"tool":"terminal","kind":"run","title":"Rulează o comandă","fields":{"command":"ls"}}""", 10_000) }
        while (ChangeApprovalCenter.pending.value.isEmpty()) Thread.sleep(10)
        val change = ChangeApprovalCenter.pending.value.first()
        assertEquals("ls", approvalCard(change, words, "main").detail)
        IslandReceiver().onReceive(app, Intent(IslandReceiver.ACCEPT).putExtra(IslandReceiver.CHANGE, change.id))
        agent.join(10_000)
        assertEquals("accept", JSONObject(answer).getString("decision"))
    }

    @Test
    fun aPaymentIsNeverAnsweredOnTheNotification() {
        val pay = ChangeApprovalCenter.parse("""{"tool":"brain_browser","kind":"pay","title":"Press “Pay”","target":"shop.ro","fields":{"amount":"20 lei"}}""")!!
        val card = approvalCard(pay.copy(conversationId = "c"), words, "main")
        assertEquals("Confirmă plata", card.title)
        assertEquals(IslandTarget.Chat("c"), card.target)
        assertEquals(0, IslandNotice.askNotice(app, card, words).actions?.size ?: 0)
    }

    @Test
    fun aSwipedSignStaysAwayUntilTheWorkIsOver() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        val work = card("work", IslandMood.Working, 1)
        IslandNotice.show(app, listOf(work), emptySet())
        assertEquals(1, shadowOf(manager).size())
        IslandReceiver().onReceive(app, Intent(IslandReceiver.WAVED))
        manager.cancelAll()
        IslandNotice.show(app, listOf(work), emptySet())
        assertEquals(0, shadowOf(manager).size())
        IslandNotice.show(app, listOf(card("work", IslandMood.Done, 2)), emptySet())
        assertEquals("the ending is told", 1, shadowOf(manager).size())
        assertFalse(IslandNotice.waved)
    }

    /** The chat's own state, set as a turn sets it: the island hears of the work, its ending, and nothing of a stop. */
    @Test
    fun theChatTellsWhatItDoesAndHowItEnds() {
        Island.reset()
        val chat = com.mobilefork.hermesagent.ui.chat.ChatViewModel(app)
        @Suppress("UNCHECKED_CAST")
        val state = chat.javaClass.getDeclaredField("_uiState").apply { isAccessible = true }.get(chat)
            as kotlinx.coroutines.flow.MutableStateFlow<com.mobilefork.hermesagent.ui.chat.ChatUiState>
        fun message(role: String, text: String) = com.mobilefork.hermesagent.ui.chat.ChatUiMessage(role + text, role, text, 1)
        fun until(what: String, check: () -> Boolean) {
            repeat(300) {
                shadowOf(android.os.Looper.getMainLooper()).idle()
                if (check()) return
                Thread.sleep(20)
            }
            error("$what: ${Island.cards.value}")
        }
        until("loaded") { state.value.status != "Loading…" }
        val id = state.value.activeConversationId
        val asked = listOf(message("user", "Găsește zboruri"))
        state.value = state.value.copy(isSending = true, messages = asked)
        until("working") { Island.cards.value.singleOrNull()?.let { it.mood == IslandMood.Working && it.title == "Găsește zboruri" } == true }
        state.value = state.value.copy(isSending = false, messages = asked + message("assistant", "Am găsit trei."))
        until("done") { Island.cards.value.singleOrNull()?.let { it.mood == IslandMood.Done && it.detail == "Am găsit trei." } == true }
        Island.dismiss("chat-$id")
        state.value = state.value.copy(isSending = true, messages = asked)
        until("working again") { Island.cards.value.singleOrNull()?.mood == IslandMood.Working }
        chat.stopCurrentTask()
        state.value = state.value.copy(isSending = false)
        until("stopped quietly") { Island.cards.value.isEmpty() }
        Island.reset()
    }
}
