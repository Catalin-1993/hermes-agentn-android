package com.mobilefork.hermesagent.desktop

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.HermesNetworkPolicy
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.i18n.ModelWords
import com.mobilefork.hermesagent.ui.shell.ShellConfirm
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.shell.ShellQuietButton
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Whether this run of the app is connected to the linked desktop. It starts disconnected: the phone's own
 * agent is what answers until the person says otherwise, and it stays available when the desktop goes away.
 */
object DesktopConnection {
    private val connectedFlow = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = connectedFlow

    /** True once the offer was shown in this run, so the person is asked at most once. */
    @Volatile var offered: Boolean = false

    fun setConnected(value: Boolean) {
        connectedFlow.value = value
    }
}

/**
 * Checks the linked desktop when the app opens and, if it answers, asks once: connect, or stay local.
 * Shows nothing when no desktop is linked, when it does not answer, or when the person already chose.
 */
@Composable
fun DesktopOfferHost() {
    val context = LocalContext.current
    val words = LocalChatStrings.current
    val store = remember { DesktopLinkStore(context) }
    var offerFor by remember { mutableStateOf<DesktopLink?>(null) }

    LaunchedEffect(Unit) {
        val link = store.link() ?: return@LaunchedEffect
        val answer = store.answer()
        if (answer != DesktopOfferAnswer.Ask || DesktopConnection.offered) return@LaunchedEffect
        val result = withContext(Dispatchers.IO) {
            DesktopProbe(networkGuard = { url -> HermesNetworkPolicy.requireExternalNetworkAllowed(context, url, "desktop check") })
                .probe(link.url, store.key())
        }
        if (DesktopOfferPolicy.shouldAsk(link, result, answer, DesktopConnection.offered)) {
            DesktopConnection.offered = true
            offerFor = link
        }
    }

    val link = offerFor ?: return
    ShellConfirm(
        words.desktopOfferTitle, words.desktopOfferConnect,
        onConfirm = {
            DesktopConnection.setConnected(true)
            offerFor = null
        },
        onDismiss = { offerFor = null },
        text = words.desktopOfferBody.format(link.name.ifBlank { link.url }),
        dismiss = words.desktopOfferStayLocal, confirmTag = "HermesDesktopConnect", dismissTag = "HermesDesktopStayLocal",
        onRefuse = {
            store.setAnswer(DesktopOfferAnswer.StayLocal)
            DesktopConnection.setConnected(false)
            offerFor = null
        },
    )
}

/** Links a computer with an address or a pairing code, says how the link is doing, or takes it away. */
@Composable
internal fun DesktopLinkSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val words = LocalChatStrings.current
    val language = LocalShellStrings.current.extra.mkLanguage
    val model = remember(language) { ModelWords(language) }
    val muted = LocalHermesGlassTokens.current.mutedText
    val store = remember { DesktopLinkStore(context) }
    val scope = rememberCoroutineScope()
    var linked by remember { mutableStateOf(store.link()) }
    var address by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun describe(result: DesktopProbeResult): String = when (result) {
        is DesktopProbeResult.Reachable -> words.desktopLinkReachable
        DesktopProbeResult.NeedsKey -> words.desktopLinkNeedsKey
        is DesktopProbeResult.Unreachable -> "${words.desktopLinkUnreachable}. ${result.reason}"
    }
    suspend fun check(url: String, secret: String) {
        busy = true
        status = words.desktopLinkChecking
        status = describe(
            withContext(Dispatchers.IO) {
                DesktopProbe(networkGuard = { HermesNetworkPolicy.requireExternalNetworkAllowed(context, it, "desktop check") }).probe(url, secret)
            },
        )
        busy = false
    }

    val current = linked
    ShellEntrySheet(model.computer, onDismiss, "HermesDesktopSheet", note = if (current == null) model.computerNote else "", footer = {
        if (current != null) {
            ShellQuietButton(words.desktopLinkForget, Modifier.testTag("HermesDesktopForget"), destructive = true) {
                store.forget()
                DesktopConnection.setConnected(false)
                linked = null
                status = ""
            }
        } else {
            ShellMainButton(words.desktopLinkCheck, Modifier.testTag("HermesDesktopLink"), enabled = busy || address.isNotBlank(), busy = busy) {
                val pairing = DesktopPairingCode.parse(address)
                val withKey = pairing?.let { if (key.isNotBlank()) it.copy(key = key.trim()) else it }
                if (withKey == null) {
                    status = words.desktopLinkInvalid
                } else scope.launch {
                    check(withKey.url, withKey.key)
                    // A desktop that is off right now is still worth keeping: the link is the person's choice.
                    store.save(withKey)
                    linked = store.link()
                    address = ""
                    key = ""
                }
            }
        }
    }) {
        if (current != null) {
            LaunchedEffect(current.url) { check(current.url, store.key()) }
            ShellGroup {
                ShellListRow(
                    title = current.name.ifBlank { current.url }, subtitle = status, subtitleLines = 4,
                    modifier = Modifier.testTag("HermesDesktopStatus"), leading = { ShellRowIcon(R.drawable.ic_page_link) },
                )
            }
        } else {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text(words.desktopLinkAddress) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("HermesDesktopAddress"),
            )
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text(words.desktopLinkKey) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("HermesDesktopKey"),
            )
            if (status.isNotBlank()) {
                Text(status, Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = muted)
            }
        }
    }
}
