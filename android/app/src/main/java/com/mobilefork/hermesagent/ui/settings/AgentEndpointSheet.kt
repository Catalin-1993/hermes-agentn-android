package com.mobilefork.hermesagent.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.HermesStrings
import com.mobilefork.hermesagent.ui.i18n.ModelWords
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

/** Where other apps reach this agent: a tap on an address, or on the key, copies it. */
@Composable
internal fun AgentEndpointSheet(uiState: SettingsUiState, words: ModelWords, strings: HermesStrings, onRefresh: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val muted = LocalHermesGlassTokens.current.mutedText

    @Composable
    fun Copied(label: String, value: String, shown: String = value) = ShellListRow(
        title = label,
        subtitle = shown,
        onClick = { copyToClipboard(context, value, label) },
        trailing = { Icon(painterResource(R.drawable.ic_agent_copy), contentDescription = strings.copyMessageLabel(), tint = muted) },
    )

    ShellEntrySheet(words.share, onDismiss, "HermesShareSheet", footer = {
        ShellMainButton(if (uiState.agentEndpointStarted) strings.agentEndpointRefresh() else words.shareStart, Modifier.testTag("AgentEndpointRefreshButton"), onClick = onRefresh)
    }) {
        if (!uiState.agentEndpointStarted) {
            Text(words.shareOff, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        } else {
            ShellGroup {
                Copied(strings.agentEndpointLoopbackLabel(), uiState.agentLoopbackUrl)
                if (uiState.agentLanUrl.isNotBlank()) Copied(strings.agentEndpointLanLabel(), uiState.agentLanUrl)
                if (uiState.agentApiKey.isNotBlank()) Copied(strings.agentEndpointApiKeyLabel(), uiState.agentApiKey, strings.agentEndpointApiKeyMasked())
            }
        }
        SheetDisclosure("HermesShareDetails", words.details) {
            listOfNotNull(
                strings.agentEndpointDescription(),
                uiState.agentModelName.takeIf { it.isNotBlank() }?.let { strings.agentEndpointModelLabel(it) },
                strings.agentEndpointAcpHint(),
            ).forEach { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = muted) }
        }
    }
}

private fun copyToClipboard(context: Context, value: String, label: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
}