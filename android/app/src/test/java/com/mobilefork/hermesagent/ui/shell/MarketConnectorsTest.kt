package com.mobilefork.hermesagent.ui.shell

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.data.Connector
import com.mobilefork.hermesagent.data.MarketBridge
import com.mobilefork.hermesagent.data.McpSettingsStore
import com.mobilefork.hermesagent.island.IslandNotice
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.shellStringsFor
import com.mobilefork.hermesagent.ui.settings.MarketViewModel
import com.mobilefork.hermesagent.ui.settings.MarketplacePage
import com.mobilefork.hermesagent.ui.theme.HermesTheme
import com.mobilefork.hermesagent.ui.theme.HermesThemeConfig
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

/** Connecting a service from the Marketplace, and adding a skill from the community. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ro-w393dp-h852dp-xxhdpi")
class MarketConnectorsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val real = MarketBridge.python
    private val asked = mutableListOf<String>()

    /** What the service says next about the sign-in. */
    @Volatile private var step = "browser"
    @Volatile private var signedIn = false
    @Volatile private var verdict = "clean"

    private fun connector(id: String, label: String, description: String, account: Boolean = true) = JSONObject()
        .put("id", id).put("label", label).put("description", description).put("url", "https://mcp.$id.example/mcp")
        .put("account", account).put("signed_in", account && signedIn).put("include", JSONArray()).put("exclude", JSONArray())

    @Before fun before() {
        McpSettingsStore(app).removeConnector("notion")
        MarketBridge.python = { _, method, args ->
            synchronized(asked) { asked += method }
            when (method) {
                "list_connectors" -> JSONObject().put("ok", true).put("connectors", JSONArray(listOf(
                    connector("notion", "Notion", "Pages and databases from your Notion workspace."), connector("canva", "Canva", "Create and search designs."),
                    connector("linear", "Linear", "Issues and projects."), connector("dropbox", "Dropbox", "Files and folders."),
                    connector("todoist", "Todoist", "Tasks and projects."), connector("trivago", "Trivago", "Find hotels.", account = false),
                    connector("stripe", "Stripe", "Payments and customers."), connector("gitlab", "GitLab", "Repositories and issues."),
                    connector("spare", "Spare", "One more."),
                ))).toString()
                "current_android_mcp_status" -> JSONObject().put("servers", JSONArray().put(
                    JSONObject().put("name", "notion").put("connected", signedIn).put("tools", 22).put("problem", if (signedIn) "" else "sign_in"))).toString()
                "start_sign_in", "sign_in_state" -> JSONObject().put("ok", true).put("flow", "f").put("state", step)
                    .put("address", if (step == "browser") "https://notion.example/authorize?state=1" else "").put("problem", if (step == "failed") "denied" else "").toString()
                "search_skills" -> JSONObject().put("ok", true).put("skills", JSONArray(listOf(
                    JSONObject().put("id", "anthropics/skills/pdf").put("name", "pdf").put("repo", "anthropics/skills").put("installs", 255_387).put("trusted", true),
                    JSONObject().put("id", "someone/tools/pdf-tables").put("name", "pdf-tables").put("repo", "someone/tools").put("installs", 23),
                ))).toString()
                "check_skill" -> JSONObject().put("ok", true).put("check", "c").put("name", "pdf").put("description", "Read, merge and fill in PDF files.").put("files", 12).put("scripts", 8)
                    .put("source", "https://github.com/anthropics/skills").put("trusted", true).put("verdict", verdict)
                    .put("findings", if (verdict == "clean") JSONArray() else JSONArray().put(JSONObject().put("text", "sends a key to a server").put("file", "SKILL.md"))).toString()
                "install_checked" -> JSONObject().put("ok", true).put("skills", JSONArray().put(JSONObject().put("name", "pdf").put("state", "active").put("installed_as", "pdf"))).toString()
                else -> JSONObject().put("ok", true).toString()
            }.also { args.size }
        }
    }

    @After fun after() {
        MarketBridge.python = real
        McpSettingsStore(app).removeConnector("notion")
        McpSettingsStore(app).saveExternalMcpEnabled(false)
    }

    private fun settle(times: Int = 8) = repeat(times) {
        compose.mainClock.advanceTimeBy(200)
        Thread.sleep(30)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
        compose.waitForIdle()
    }

    private fun until(what: () -> Boolean) {
        repeat(60) {
            if (what()) return
            settle(1)
        }
        throw AssertionError("did not happen")
    }

    private fun shot(name: String, sheet: String? = null) {
        val dir = System.getenv("HERMES_SHOTS") ?: return
        val image = (if (sheet != null) compose.onNodeWithTag(sheet) else compose.onAllNodes(isRoot())[0]).captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    private fun open(dark: Boolean = false) {
        // The factory would hand over the application of the test before this one.
        val model = MarketViewModel(app)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HermesTheme(if (dark) HermesThemeConfig(backgroundHex = "#0B0F14", surfaceHex = "#151A21", surfaceVariantHex = "#1E252E") else HermesThemeConfig()) {
                CompositionLocalProvider(LocalShellStrings provides shellStringsFor("ro")) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp)) { MarketplacePage(onOpenSection = {}, marketModel = model) }
                }
            }
        }
        settle()
    }

    private fun tap(tag: String) {
        compose.onNodeWithTag(tag).performClick()
        settle()
    }

    private fun scrollTo(tag: String) {
        compose.onNodeWithTag("HermesMarketplace").performScrollToNode(hasTestTag(tag))
        settle(3)
    }

    @Test fun aServiceIsConnectedInTheBrowserAndDisconnected() {
        open()
        scrollTo("HermesMarketConnectors")
        shot("market-connectors")
        tap("HermesConnector-notion")
        shot("market-notion", "HermesConnectorDetail")
        tap("HermesConnectorConnect-notion")
        var opened: Intent? = null
        until { shadowOf(app).nextStartedActivity?.also { opened = it } != null }
        assertEquals("https://notion.example/authorize?state=1", opened?.dataString)
        compose.onNodeWithTag("HermesConnectorOpenAgain").assertIsDisplayed()
        assertTrue("the app stays awake behind the browser", IslandNotice.holding.value)
        shot("market-notion-browser", "HermesConnectorDetail")
        signedIn = true
        step = "done"
        until { !IslandNotice.holding.value }
        settle()
        assertFalse(IslandNotice.holding.value)
        assertEquals(mapOf("notion" to true), McpSettingsStore(app).connectors())
        compose.onNodeWithText("Conectat · 22 de unelte").assertIsDisplayed()
        shot("market-notion-connected", "HermesConnectorDetail")
        tap("HermesConnectorDisconnect-notion")
        assertEquals(emptyMap<String, Boolean>(), McpSettingsStore(app).connectors())
        assertTrue("the account leaves the phone", "forget_connector" in synchronized(asked) { asked.toList() })
    }

    @Test fun theShelfAndItsSheetInTheDark() {
        verdict = "warn"
        open(dark = true)
        compose.onNodeWithTag("HermesMarketFilter").performClick()
        settle()
        compose.onNodeWithTag("HermesMarketShelfOption-Connectors").performClick()
        settle()
        compose.onNodeWithTag("HermesConnector-spare").assertIsDisplayed()
        shot("market-dark-shelf")
        compose.onNode(hasSetTextAction()).performTextInput("pdf")
        settle(12)
        compose.onNodeWithTag("HermesMarketFilter").performClick()
        settle()
        compose.onNodeWithTag("HermesMarketShelfOption-Skills").performClick()
        settle()
        tap("HermesFoundSkill-anthropics/skills/pdf")
        tap("HermesFoundSkillCheck")
        compose.onNodeWithText("Instalează oricum").assertIsDisplayed()
        shot("market-dark-warn", "HermesFoundSkillDetail")
    }

    @Test fun aRefusalSaysSoAndAddsNothing() {
        step = "failed"
        open()
        scrollTo("HermesMarketConnectors")
        tap("HermesConnector-notion")
        tap("HermesConnectorConnect-notion")
        compose.onNodeWithText("Accesul nu a fost acordat în browser.").assertIsDisplayed()
        assertEquals(emptyMap<String, Boolean>(), McpSettingsStore(app).connectors())
    }

    @Test fun aSkillFromTheCommunityIsCheckedBeforeItIsInstalled() {
        open()
        compose.onNode(hasSetTextAction()).performTextInput("pdf")
        settle(12)
        scrollTo("HermesMarketCommunity")
        shot("market-community")
        tap("HermesFoundSkill-anthropics/skills/pdf")
        compose.onAllNodesWithTag("HermesFoundSkillInstall").assertCountEquals(0)
        tap("HermesFoundSkillCheck")
        shot("market-skill-checked", "HermesFoundSkillDetail")
        tap("HermesFoundSkillInstall")
        assertTrue("install_checked" in synchronized(asked) { asked.toList() })
        compose.onNodeWithText("Instalat").assertIsDisplayed()
    }

    @Test fun anUnsafeSkillHasNoInstallButton() {
        verdict = "blocked"
        open()
        compose.onNode(hasSetTextAction()).performTextInput("pdf")
        settle(12)
        scrollTo("HermesMarketCommunity")
        tap("HermesFoundSkill-anthropics/skills/pdf")
        tap("HermesFoundSkillCheck")
        shot("market-skill-blocked", "HermesFoundSkillDetail")
        compose.onAllNodesWithTag("HermesFoundSkillInstall").assertCountEquals(0)
        compose.onNodeWithText("Nesigur: nu poate fi instalat").assertIsDisplayed()
    }

    /** Connecting Notion is not a yes to a program somebody once wrote into the advanced settings. */
    @Test fun allowingAConnectorDoesNotStartOldServers() {
        val store = McpSettingsStore(app)
        store.addDraftServer("old-program", "")
        store.allowConnectors()
        store.saveConnector(Connector("notion", "Notion", "", "https://mcp.notion.example/mcp", account = true), on = true)
        val servers = JSONObject(store.load().configText).getJSONObject("mcpServers")
        assertFalse(servers.getJSONObject("old-program").getBoolean("enabled"))
        assertEquals("oauth", servers.getJSONObject("notion").getString("auth"))
        store.removeConnector("old-program")
        assertTrue("only its own entries", JSONObject(store.load().configText).getJSONObject("mcpServers").has("old-program"))
    }
}
