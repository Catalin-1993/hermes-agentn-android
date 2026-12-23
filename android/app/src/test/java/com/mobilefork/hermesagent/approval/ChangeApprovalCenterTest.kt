package com.mobilefork.hermesagent.approval

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ChangeApprovalCenterTest {
    private val proposal = JSONObject()
        .put("tool", "brain_calendar")
        .put("kind", "create")
        .put("title", "Add a calendar event")
        .put("fields", JSONObject().put("action", "create").put("title", "Dentist").put("content", "long"))
        .put("editable", org.json.JSONArray(listOf("title", "content")))
        .put("truncated", org.json.JSONArray(listOf("content")))
        .toString()

    private fun answerFirst(decide: (PendingChange) -> Unit): JSONObject {
        val pool = Executors.newSingleThreadExecutor()
        val reply = pool.submit<String> { ChangeApprovalCenter.request(proposal, timeoutMs = 5_000) }
        val deadline = System.currentTimeMillis() + 5_000
        while (ChangeApprovalCenter.pending.value.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        decide(ChangeApprovalCenter.pending.value.first())
        val answer = JSONObject(reply.get(5, TimeUnit.SECONDS))
        pool.shutdown()
        return answer
    }

    @Test
    fun theAgentWaitsAndGetsOnlyTheFieldsThePersonChanged() {
        val answer = answerFirst { change ->
            ChangeApprovalCenter.accept(change.id, mapOf("title" to "Dentist 10:00", "content" to "cut", "action" to "delete"))
        }
        assertEquals("accept", answer.getString("decision"))
        val edited = answer.getJSONObject("arguments")
        assertEquals("Dentist 10:00", edited.getString("title"))
        assertFalse("a shortened field is never sent back", edited.has("content"))
        assertFalse("a field the card does not offer is never sent back", edited.has("action"))
        assertTrue(ChangeApprovalCenter.pending.value.isEmpty())
    }

    @Test
    fun rejectAndSilenceBothMeanNoChange() {
        assertEquals("reject", answerFirst { ChangeApprovalCenter.reject(it.id) }.getString("decision"))
        val silent = JSONObject(ChangeApprovalCenter.request(proposal, timeoutMs = 20))
        assertEquals("reject", silent.getString("decision"))
        assertTrue(ChangeApprovalCenter.pending.value.isEmpty())
    }

    @Test
    fun whatWasAnsweredStaysWithItsConversation() {
        ChangeApprovalCenter.turnConversation = "c1"
        val id = answerFirst { it.also { change -> ChangeApprovalCenter.reject(change.id) } }.let { ChangeApprovalCenter.answered.value.first() }
        ChangeApprovalCenter.turnConversation = ""
        assertEquals("c1", id.conversationId)
        assertFalse(id.accepted)
        ChangeApprovalCenter.request(proposal, timeoutMs = 20)
        assertTrue("silence is told apart from a no", ChangeApprovalCenter.answered.value.first().expired)
        ChangeApprovalCenter.forget("c1")
        assertTrue(ChangeApprovalCenter.answered.value.none { it.conversationId == "c1" })
    }

    @Test
    fun aQuestionWithoutAConversationStaysInTheFirstOneThatShowsIt() {
        answerFirst { change ->
            assertEquals("", change.conversationId)
            ChangeApprovalCenter.claim(change.id, "c1")
            ChangeApprovalCenter.claim(change.id, "c2")
            assertEquals("c1", ChangeApprovalCenter.pending.value.single().conversationId)
            ChangeApprovalCenter.accept(change.id)
        }
        assertEquals("c1", ChangeApprovalCenter.answered.value.first().conversationId)
    }

    @Test
    fun moneyNeedsThePhonesOwnCheckWhereverAcceptIsPressed() {
        val pay = JSONObject(proposal).put("tool", "brain_browser").put("kind", PAYMENT_KIND).toString()
        val pool = Executors.newSingleThreadExecutor()
        val reply = pool.submit<String> { ChangeApprovalCenter.request(pay, timeoutMs = 300) }
        while (ChangeApprovalCenter.pending.value.isEmpty()) Thread.sleep(5)
        val change = ChangeApprovalCenter.pending.value.first()
        assertEquals(ApprovalLevel.Money, change.level)
        ChangeApprovalCenter.accept(change.id)
        assertEquals("reject", JSONObject(reply.get(5, TimeUnit.SECONDS)).getString("decision"))
        assertEquals("accept", JSONObject(ChangeApprovalCenter.run {
            val again = pool.submit<String> { request(pay, timeoutMs = 5_000) }
            while (pending.value.isEmpty()) Thread.sleep(5)
            accept(pending.value.first().id, checked = true)
            again.get(5, TimeUnit.SECONDS)
        }).getString("decision"))
        pool.shutdown()
    }

    @Test
    fun theLevelFollowsWhatIsTouched() {
        fun level(tool: String, kind: String) = ChangeApprovalCenter.parse(JSONObject(proposal).put("tool", tool).put("kind", kind).toString())!!.level
        assertEquals(ApprovalLevel.Light, level("brain_library", "create"))
        assertEquals(ApprovalLevel.Important, level("brain_library", "delete"))
        assertEquals(ApprovalLevel.Important, level("mcp_gmail_send", "send"))
        assertEquals(ApprovalLevel.Money, level("mcp_stripe_create_payment", "pay"))
    }
}
