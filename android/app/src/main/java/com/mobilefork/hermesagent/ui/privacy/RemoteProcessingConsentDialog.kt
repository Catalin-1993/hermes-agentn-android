package com.mobilefork.hermesagent.ui.privacy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.privacy.RemoteProcessingTarget
import com.mobilefork.hermesagent.ui.i18n.*
import com.mobilefork.hermesagent.ui.theme.AlertDialog
import com.mobilefork.hermesagent.ui.theme.TextButton

@Composable
fun RemoteProcessingConsentDialog(target: RemoteProcessingTarget, onAccept: () -> Unit, onDecline: () -> Unit) {
    val strings = LocalHermesStrings.current
    AlertDialog(
        modifier = Modifier.testTag("RemoteProcessingConsentDialog"),
        onDismissRequest = onDecline,
        title = { Text(strings.remoteProcessingTitle()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val free = target.provider == com.mobilefork.hermesagent.freemodels.FreeModels.PROVIDER
                val words = FreeWords(LocalShellStrings.current.extra.mkLanguage)
                Text(if (free) words.title else target.provider)
                Text(target.endpoint, Modifier.testTag("RemoteProcessingEndpoint"))
                Text(strings.remoteProcessingDisclosure())
                if (free) Text(words.privacy)
            }
        },
        confirmButton = {
            TextButton(onClick = onAccept, modifier = Modifier.testTag("RemoteProcessingAccept")) {
                Text(strings.acceptRemoteProcessing())
            }
        },
        dismissButton = {
            TextButton(onClick = onDecline, modifier = Modifier.testTag("RemoteProcessingDecline")) {
                Text(strings.privacyText(PrivacyText.CANCEL))
            }
        },
    )
}
