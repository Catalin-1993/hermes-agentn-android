package com.mobilefork.hermesagent.browser

import com.mobilefork.hermesagent.approval.ChangePermissions
import com.mobilefork.hermesagent.approval.PermissionMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AgentBrowserTest {
    private val agentThread = Executors.newSingleThreadExecutor()

    @After
    fun back() {
        AgentBrowser.handBack()
        agentThread.shutdownNow()
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < end) Thread.sleep(5)
        assertTrue(condition())
    }

    @Test
    fun theAgentWaitsWhileThePersonHasTheBrowser() {
        assertEquals("nothing to wait for", false, AgentBrowser.awaitAgentControl(10))
        AgentBrowser.takeControl()
        assertNull("the person kept it", AgentBrowser.awaitAgentControl(30))
        val waiting = agentThread.submit<Boolean?> { AgentBrowser.awaitAgentControl(5_000) }
        Thread.sleep(50)
        assertFalse(waiting.isDone)
        AgentBrowser.handBack()
        assertEquals(true, waiting.get(5, TimeUnit.SECONDS))
    }

    @Test
    fun aRequestIsDoneOnlyWhenTheBrowserComesBack() {
        val asked = agentThread.submit<AgentBrowser.HandoffResult> { AgentBrowser.requestPerson("Sign in", 5_000) }
        waitFor { AgentBrowser.state.value.request == "Sign in" }
        AgentBrowser.takeControl()
        Thread.sleep(50)
        assertFalse(asked.isDone)
        AgentBrowser.handBack()
        assertEquals(AgentBrowser.HandoffResult.HandedBack, asked.get(5, TimeUnit.SECONDS))
    }

    @Test
    fun aRefusedRequestTellsTheAgentSo() {
        val asked = agentThread.submit<AgentBrowser.HandoffResult> { AgentBrowser.requestPerson("Pay", 5_000) }
        waitFor { AgentBrowser.state.value.request == "Pay" }
        AgentBrowser.declineRequest()
        assertEquals(AgentBrowser.HandoffResult.Declined, asked.get(5, TimeUnit.SECONDS))
        assertEquals(AgentBrowser.HandoffResult.NoAnswer, AgentBrowser.requestPerson("Pay", 20))
        assertNull(AgentBrowser.state.value.request)
    }

    @Test
    fun pressesThatSendBuyOrDeleteAreAskedAbout() {
        for (label in listOf("Buy now", "Plătește", "Finalizează comanda", "Jetzt kaufen", "Place order")) {
            assertEquals(label, ChangePermissions.PAYMENT_KIND, browserPressKind(label, submitsForm = false))
        }
        for (label in listOf("Delete account", "Șterge", "Löschen")) assertEquals(label, "delete", browserPressKind(label, false))
        for (label in listOf("Send", "Trimite mesajul", "Publish")) assertEquals(label, "run", browserPressKind(label, false))
        assertEquals("a form that posts is asked about whatever its button says", "run", browserPressKind("OK", submitsForm = true))
        for (label in listOf("Next page", "Search", "Compose", "Playlist", "How to delete a file you no longer need")) {
            assertNull(label, browserPressKind(label, submitsForm = false))
        }
    }

    @Test
    fun noPermissionModePaysForThePerson() {
        for (mode in PermissionMode.entries) {
            assertFalse(ChangePermissions.allowsWithoutAsking(mode, AgentBrowserTools.TOOL, ChangePermissions.PAYMENT_KIND))
        }
    }

    @Test
    fun onlyWebPagesCanBeOpened() {
        assertEquals("https://example.com", browserAddressToUrl(" example.com "))
        assertEquals("http://localhost:8080/a", browserAddressToUrl("http://localhost:8080/a"))
        for (raw in listOf("meteo cluj", "file:///data/data", "javascript:alert(1)")) {
            assertTrue(raw, browserAddressToUrl(raw)!!.startsWith("https://duckduckgo.com/?q="))
        }
        assertNull(browserAddressToUrl("  "))
    }
}
