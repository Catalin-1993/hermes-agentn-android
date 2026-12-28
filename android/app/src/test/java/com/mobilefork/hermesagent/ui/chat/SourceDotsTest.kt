package com.mobilefork.hermesagent.ui.chat

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.theme.HermesTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class SourceDotsTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = RuntimeEnvironment.getApplication()
    private val real = SiteIcons.read
    private val asked = mutableListOf<String>()
    private var web = mapOf<String, ByteArray>()

    @Before fun ownWebsites() {
        SiteIcons.forget()
        SiteIcons.read = { address, _ -> synchronized(asked) { asked += address }; web[address] }
    }

    @After fun theRealOnes() {
        SiteIcons.read = real
        SiteIcons.forget()
        AppSettingsStore(context).update { it.copy(offlineAirplaneMode = false) }
    }

    private fun picture(side: Int, color: Int = Color.RED) = ByteArrayOutputStream().also {
        Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private fun page(site: String) = ReplySource("Page on $site", site, "https://$site/a")

    @Test fun theDotsAreTheMainWebsitesAndOpenTheWholeList() {
        var opened = 0
        val sources = listOf("a.org", "b.org", "c.org", "d.org", "e.org", "f.org").map(::page) + page("a.org").copy(url = "https://a.org/second") +
            ReplySource("Trip", "Library", icon = R.drawable.ic_tab_library)
        compose.setContent { HermesTheme { Box(Modifier.width(360.dp)) { SourceDots(sources, { opened++ }) } } }
        compose.onNodeWithTag("HermesReplySourceDots").assertContentDescriptionEquals("Sources: a.org, b.org, c.org, d.org").performClick()
        assertEquals(1, opened)
        assertEquals("one for each website, then what was read in the app", 7, mainSources(sources).size)
    }

    @Test fun aReplyThatUsedNothingHasNoDots() {
        compose.setContent { HermesTheme { SourceDots(emptyList(), {}) } }
        compose.onAllNodesWithTag("HermesReplySourceDots").assertCountEquals(0)
    }

    @Test fun aWebsitesOwnIconIsFetchedOnceAndKept() = runBlocking {
        web = mapOf(
            "https://news.org/" to """<head><link rel="shortcut icon" href="/small.ico"><link rel='apple-touch-icon' sizes="180x180" href="/touch.png"><link rel="icon" sizes="64x64" href="img/64.png?v=1&amp;x=2"></head>""".toByteArray(),
            "https://news.org/img/64.png?v=1&x=2" to picture(64),
        )
        val icon = requireNotNull(SiteIcons.of(context, "news.org"))
        assertEquals(64, icon.picture.width)
        assertFalse(icon.seeThrough)
        assertEquals(listOf("https://news.org/", "https://news.org/img/64.png?v=1&x=2"), asked)
        // Another start of the app finds it on the phone.
        SiteIcons.forget()
        asked.clear()
        assertNotNull(SiteIcons.of(context, "news.org"))
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun aWebsiteThatNamesNoIconIsAskedForTheUsualOne() = runBlocking {
        web = mapOf("https://plain.org/favicon.ico" to picture(300, Color.TRANSPARENT))
        val icon = requireNotNull(SiteIcons.of(context, "plain.org"))
        assertTrue(icon.seeThrough)
        assertEquals("a large picture is kept small", 96, icon.picture.width)
        // One that has none is not asked over and over.
        assertNull(SiteIcons.of(context, "none.org"))
        asked.clear()
        assertNull(SiteIcons.of(context, "none.org"))
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun nothingIsAskedOfTheHomeNetworkOrInAirplaneMode() = runBlocking {
        listOf("192.168.1.1", "router.local", "localhost", "intranet", "shop.org:8443", "").forEach { assertFalse(it, isWebsite(it)) }
        assertNull(SiteIcons.of(context, "192.168.1.1"))
        AppSettingsStore(context).update { it.copy(offlineAirplaneMode = true) }
        assertNull(SiteIcons.of(context, "news.org"))
        assertEquals(emptyList<String>(), asked)
    }
}
