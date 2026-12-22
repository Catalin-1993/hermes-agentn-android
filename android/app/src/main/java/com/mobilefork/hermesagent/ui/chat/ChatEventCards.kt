package com.mobilefork.hermesagent.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.shell.ShellNotice
import com.mobilefork.hermesagent.ui.shell.ShellRowBleed
import com.mobilefork.hermesagent.ui.shell.ShellRowRadius
import com.mobilefork.hermesagent.ui.shell.bleed
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.TextButton

/** Why the agent could not answer, or how its connection stands, over the transcript. */
@Composable
internal fun StatusBanner(text: String, isError: Boolean = false) {
    val context = LocalContext.current
    val strings = LocalHermesStrings.current
    val displayText = if (isError) text else strings.chatStatusText(text)
    val endpointStatus = isEndpointStatusText(displayText)
    ShellNotice(
        title = if (endpointStatus) strings.endpointStatusIndicatorLabel() else displayText,
        note = when {
            !endpointStatus -> ""
            isError -> displayText + "\n\n" + strings.endpointStatusTroubleshootingHint()
            else -> displayText
        },
        tone = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        actions = if (!isError) null else ({
            TextButton(onClick = { copyTextToClipboard(context, strings.messageClipboardLabel(), displayText) }, modifier = Modifier.testTag("CopyRuntimeError")) {
                Text(strings.copyMessageLabel())
            }
        }),
    )
}

private fun isEndpointStatusText(text: String): Boolean {
    val lower = text.lowercase()
    return listOf("endpoint", "stream", "sse", "http", "non-stream", "[done]", "base url", "model name").any { token ->
        lower.contains(token)
    } || (lower.contains("hermes is") && lower.contains(" via "))
}

/** The arrow of something that unfolds in place: it turns as it opens. */
@Composable
private fun FoldArrow(open: Boolean) {
    val turn by animateFloatAsState(if (open) 270f else 90f, label = "fold")
    Icon(painterResource(R.drawable.ic_ui_chevron_right), contentDescription = null, tint = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.size(16.dp).rotate(turn))
}

/** One step of the agent on its own in the transcript: a quiet line, with what came of it folded under it. */
@Composable
internal fun AgentEventCard(message: ChatUiMessage) {
    val type = message.eventType ?: return
    val strings = LocalHermesStrings.current
    val muted = LocalHermesGlassTokens.current.mutedText
    var expanded by rememberSaveable(message.id) { mutableStateOf(false) }
    val title = message.content.substringBefore('\n').ifBlank { type.name }
    val details = message.content.substringAfter('\n', "").trim()
    val typeLabel = strings.eventTypeLabel(type.persistedRole)
    Column(Modifier.bleed(ShellRowBleed).fillMaxWidth().padding(start = (message.timelineDepth * 12).dp).testTag("HermesAgentEvent_${type.persistedRole}")) {
        Column(
            modifier = Modifier
                .testTag("HermesAgentEventMessage_${message.id}")
                .clip(RoundedCornerShape(ShellRowRadius))
                .clickable(enabled = details.isNotBlank()) { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(typeLabel, style = MaterialTheme.typography.labelLarge, color = muted, maxLines = 1)
                Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (details.isNotBlank()) FoldArrow(expanded)
            }
            AnimatedVisibility(expanded && details.isNotBlank()) {
                SelectionContainer {
                    Text(details, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
        }
    }
}

/** What the tools a reply speaks of came back with, folded under it. */
@Composable
internal fun CompactActivityRow(
    content: String,
    contentColor: Color,
) {
    var expanded by rememberSaveable(content.take(64)) { mutableStateOf(false) }
    val strings = LocalHermesStrings.current
    val diagnosticCards = remember(content) { extractDiagnosticCards(content) }
    val visibleDiagnosticCards = diagnosticCardsForActivityPreview(diagnosticCards, expanded)
    val hiddenDiagnosticCardCount = hiddenDiagnosticCardCountForActivityPreview(diagnosticCards, expanded)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = if (expanded) strings.hideLabel() else strings.detailsLabel()) { expanded = !expanded }
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = strings.activityToolContext(),
                style = MaterialTheme.typography.labelLarge,
                color = LocalHermesGlassTokens.current.mutedText,
            )
            FoldArrow(expanded)
        }
        visibleDiagnosticCards.forEach { card ->
            DiagnosticSummaryCard(
                card = card,
                expanded = expanded,
                contentColor = contentColor,
            )
        }
        if (hiddenDiagnosticCardCount > 0) {
            Text(
                text = strings.moreCards(hiddenDiagnosticCardCount),
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.62f),
            )
        }
        if (expanded) {
            Text(
                text = content.take(360),
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
private fun DiagnosticSummaryCard(
    card: DiagnosticCardSummary,
    expanded: Boolean,
    contentColor: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = card.title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (card.rowCount > 0) {
                Text(
                    text = "${card.rowCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.62f),
                )
            }
        }
        Text(
            text = card.body,
            style = MaterialTheme.typography.bodySmall,
            color = contentColor.copy(alpha = 0.78f),
            maxLines = if (expanded) 3 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (expanded && card.rows.isNotEmpty()) {
            DiagnosticMiniGraph(card = card, contentColor = contentColor)
        }
    }
}

@Composable
private fun DiagnosticMiniGraph(
    card: DiagnosticCardSummary,
    contentColor: Color,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        card.rows.take(8).forEach { row ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = row.label,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.84f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = row.valueLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(contentColor.copy(alpha = 0.12f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(row.fraction.coerceIn(0.05f, 1f))
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.82f)),
                    )
                }
                Text(
                    text = row.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.58f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal fun hasToolActivity(content: String): Boolean {
    val lower = content.lowercase()
    // The bare word "tool" is ordinary prose ("I can use simple tools"), so only tool names and cards count.
    return "terminal_tool" in lower ||
        "android_system_tool" in lower ||
        "file_write_tool" in lower ||
        "\"cards\"" in lower ||
        "wifi_scan" in lower ||
        "bluetooth_scan" in lower ||
        "radio_signal_status" in lower ||
        "sensor_snapshot" in lower
}
