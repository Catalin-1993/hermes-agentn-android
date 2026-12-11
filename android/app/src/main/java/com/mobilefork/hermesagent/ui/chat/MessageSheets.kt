package com.mobilefork.hermesagent.ui.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.LocalConversationStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellEntrySheet
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowDividerInset
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

@Composable
internal fun EditReplySheet(text: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val words = LocalConversationStrings.current
    var draft by rememberSaveable { mutableStateOf(text) }
    ShellEntrySheet(title = words.editReplyTitle, onDismiss = onDismiss, testTag = "HermesEditReplySheet") {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth().testTag("HermesEditReplyInput"),
            textStyle = MaterialTheme.typography.bodyLarge,
            shape = RoundedCornerShape(16.dp),
            minLines = 6,
            maxLines = 14,
        )
        Text(words.editReplyNote, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
        Button(
            onClick = { onSave(draft) },
            enabled = draft.isNotBlank() && draft.trim() != text.trim(),
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("HermesEditReplySave"),
        ) { Text(LocalShellStrings.current.save) }
    }
}

/** What a reply rests on. A web page opens in the phone's browser; the rest is only named. */
@Composable
internal fun ReplySourcesSheet(sources: List<ReplySource>, onDismiss: () -> Unit) {
    val words = LocalConversationStrings.current
    val context = LocalContext.current
    val muted = LocalHermesGlassTokens.current.mutedText
    ShellEntrySheet(title = words.sources, onDismiss = onDismiss, testTag = "HermesSourcesSheet") {
        if (sources.isEmpty()) {
            Text(words.sourcesNone, style = MaterialTheme.typography.bodyLarge, color = muted, modifier = Modifier.testTag("HermesSourcesNone"))
            return@ShellEntrySheet
        }
        Text(words.sourcesUsed, style = MaterialTheme.typography.bodyMedium, color = muted)
        ShellGroupCard {
            sources.forEachIndexed { index, source ->
                if (index > 0) ShellRowDivider(startInset = ShellRowDividerInset)
                val isPage = source.url.isNotBlank()
                ShellListRow(
                    title = source.title,
                    subtitle = source.detail,
                    onClick = if (isPage) { { openPage(context, source.url) } } else null,
                    leading = { ShellRowIcon(if (isPage) R.drawable.ic_set_globe else R.drawable.ic_tab_library) },
                    trailing = if (isPage) { { ShellChevron() } } else null,
                )
            }
        }
    }
}

private fun openPage(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

internal fun shareText(context: Context, text: String) {
    if (text.isBlank()) return
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
