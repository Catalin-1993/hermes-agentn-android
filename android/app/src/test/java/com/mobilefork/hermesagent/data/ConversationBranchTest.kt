package com.mobilefork.hermesagent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConversationBranchTest {
    private val context = RuntimeEnvironment.getApplication()
    private val store = ConversationStore(context)

    private fun conversation(): String {
        val id = store.createNewConversation("Trip", listOf("olivia")).sessionId
        store.upsertMessages(id, listOf("user", "assistant", "user", "assistant").mapIndexed { i, role -> StoredConversationMessage("m$i", role, "text $i", i + 1L) })
        return id
    }

    @Test
    fun aBranchHasTheMessagesUpToThereAndLeavesTheOriginalAlone() {
        val original = conversation()
        val branch = store.branchConversation(original, "m1", "Trip (branch)")!!
        assertEquals(listOf("text 0", "text 1"), branch.messages.map { it.content })
        assertEquals("olivia", branch.primaryAgentId)
        assertEquals(branch.sessionId, store.currentSessionId())
        assertTrue("the agent does not know this conversation yet", branch.transcriptIsNew)
        assertEquals(4, store.loadConversation(original)!!.messages.size)
        assertTrue(branch.messages.none { it.id.startsWith("m") })
        assertEquals(4, store.branchConversation(original, null, "Copy")!!.messages.size)
        assertNull(store.branchConversation(original, "gone", "x"))
    }

    @Test
    fun aRewrittenConversationGetsANewTranscriptThatSurvivesARestart() {
        val id = conversation()
        assertEquals(id, store.loadConversation(id)!!.agentSessionId)
        val before = store.truncateFrom(id, "m2")!!
        store.startNewTranscript(id)
        store.setPinned(id, true)
        val reloaded = ConversationStore(context).loadConversation(id)!!
        assertEquals(2, reloaded.messages.size)
        assertNotEquals(id, reloaded.agentSessionId)
        assertTrue(reloaded.transcriptIsNew && reloaded.pinned)
        store.markTranscriptKnown(id)
        assertFalse(store.loadConversation(id)!!.transcriptIsNew)
        store.restore(before)
        assertEquals(4, store.loadConversation(id)!!.messages.size)
    }
}
