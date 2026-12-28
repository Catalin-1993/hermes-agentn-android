package com.mobilefork.hermesagent.ui.privacy

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.privacy.AiContentReportClient
import com.mobilefork.hermesagent.privacy.AiReportReason
import com.mobilefork.hermesagent.privacy.AiReportReceipt
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.i18n.PrivacyText
import com.mobilefork.hermesagent.ui.i18n.privacyText
import com.mobilefork.hermesagent.ui.shell.ShellChipRow
import com.mobilefork.hermesagent.ui.shell.ShellChoiceChip
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellMainButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.OutlinedTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiContentReportDialog(message: String, onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val strings = LocalHermesStrings.current
    val scope = rememberCoroutineScope()
    val client = remember(context) { AiContentReportClient(context) }
    var preview by remember { mutableStateOf(message.take(4000)) }
    var notes by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf(AiReportReason.OTHER) }
    var receipt by remember { mutableStateOf<AiReportReceipt?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<PrivacyText?>(null) }
    val confirmed = receipt?.submitted == true
    val frozen = receipt != null || busy
    val submit = {
        busy = true
        scope.launch {
            try {
                // Save the deletion secret before attempting transport, including uncertain delivery.
                val prepared = receipt ?: withContext(Dispatchers.IO) { client.prepare() }
                receipt = prepared
                receipt = withContext(Dispatchers.IO) { client.submit(prepared, reason, preview, notes) }
                status = PrivacyText.SENT
            } catch (_: Exception) {
                status = PrivacyText.FAILED
            } finally {
                busy = false
            }
        }
        Unit
    }
    ShellEntrySheet(strings.privacyText(PrivacyText.REPORT), { if (!busy) onDismiss() }, "AiContentReportDialog", footer = {
        if (confirmed) ShellMainButton(strings.privacyText(PrivacyText.CLOSE), Modifier.testTag("AiReportCancel"), onClick = onDismiss)
        else ShellMainButton(strings.privacyText(PrivacyText.SUBMIT), Modifier.testTag("AiReportSubmit"), enabled = busy || preview.isNotBlank(), busy = busy, onClick = submit)
    }) {
        val muted = LocalHermesGlassTokens.current.mutedText
        ShellChipRow {
            AiReportReason.entries.forEach { item ->
                ShellChoiceChip(strings.privacyText(reasonText(item)), reason == item, { if (!frozen) reason = item }, "AiReportReason_${item.name}")
            }
        }
        OutlinedTextField(value = preview, onValueChange = { preview = it.take(4000) },
            enabled = !frozen, modifier = Modifier.fillMaxWidth().testTag("AiReportPreview"), maxLines = 6,
            label = { Text(strings.privacyText(PrivacyText.PREVIEW)) })
        OutlinedTextField(value = notes, onValueChange = { notes = it.take(1000) }, enabled = !frozen,
            modifier = Modifier.fillMaxWidth().testTag("AiReportNotes"), maxLines = 4,
            label = { Text(strings.privacyText(PrivacyText.NOTES)) })
        status?.let { Text(strings.privacyText(it), Modifier.padding(horizontal = 4.dp).testTag("AiReportStatus"), style = MaterialTheme.typography.bodyLarge) }
        Text(
            strings.privacyText(PrivacyText.REPORT_NOTICE) + "\n" + AiContentReportClient.ENDPOINT,
            Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = muted,
        )
    }
}

private fun reasonText(reason: AiReportReason): PrivacyText = when (reason) {
    AiReportReason.CHILD_SAFETY -> PrivacyText.CHILD
    AiReportReason.VIOLENCE -> PrivacyText.VIOLENCE
    AiReportReason.SEXUAL_CONTENT -> PrivacyText.SEXUAL
    AiReportReason.HATE -> PrivacyText.HATE
    AiReportReason.DECEPTIVE_CONTENT -> PrivacyText.DECEPTION
    AiReportReason.OTHER -> PrivacyText.OTHER
}
