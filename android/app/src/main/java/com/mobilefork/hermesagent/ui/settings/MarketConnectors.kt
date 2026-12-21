package com.mobilefork.hermesagent.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.Connector
import com.mobilefork.hermesagent.data.FoundSkill
import com.mobilefork.hermesagent.ui.auth.MarketAppIcon
import com.mobilefork.hermesagent.ui.auth.MarketAppIconCheck
import com.mobilefork.hermesagent.ui.i18n.MarketWords
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.theme.HermesTileColors
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

/** Known to most people, so they lead the first screen; the rest follow by name. */
private val leading = listOf("notion", "canva", "linear", "dropbox", "todoist", "trivago", "stripe", "gitlab")

internal fun List<Connector>.inMarketOrder(query: String): List<Connector> =
    filter { query.isEmpty() || it.label.contains(query, true) || it.description.contains(query, true) }
        .sortedWith(compareBy({ !it.added }, { leading.indexOf(it.id).let { at -> if (at < 0) leading.size else at } }, { it.label.lowercase() }))

@Composable
internal fun ConnectorIcon(connector: Connector, size: Dp = 56.dp, check: Boolean = connector.connected) {
    val mark = connectorMark(connector.id)
    if (mark == null) {
        MarketAppIcon(id = connector.id, label = connector.label, connected = check, size = size)
        return
    }
    val shape = RoundedCornerShape(size * 0.26f)
    Box(Modifier.size(size)) {
        Box(
            Modifier.size(size).clip(shape).background(if (connectorMarkIsPale(connector.id)) Color(0xFF111418) else Color.White).border(1.dp, Color.Black.copy(alpha = 0.08f), shape),
            contentAlignment = Alignment.Center,
        ) { Image(mark, contentDescription = null, modifier = Modifier.size(size * 0.52f)) }
        // The same small check an AI account's tile carries.
        if (check) MarketAppIconCheck(Modifier.align(Alignment.TopEnd))
    }
}

@Composable
internal fun ConnectorsGrid(connectors: List<Connector>, onOpen: (Connector) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("HermesMarketConnectors"), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        connectors.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { connector ->
                    Column(
                        Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                            .clickable(role = Role.Button) { onOpen(connector) }
                            .padding(vertical = 4.dp).testTag("HermesConnector-${connector.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ConnectorIcon(connector)
                        Text(
                            connector.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp),
                        )
                    }
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarketSheet(tag: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp).animateContentSize().testTag(tag),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) { content() }
    }
}

@Composable
internal fun ConnectorSheet(connector: Connector, state: MarketUiState, model: MarketViewModel, words: MarketWords, onWord: String, onDismiss: () -> Unit) {
    val glass = LocalHermesGlassTokens.current
    val signing = state.signingIn?.takeIf { it.id == connector.id }
    val working = signing != null || state.busy == connector.id
    MarketSheet("HermesConnectorDetail", onDismiss) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ConnectorIcon(connector, 60.dp, check = false)
            DetailTitle(connector.label, if (connector.account) words.withAccount else words.withoutAccount, Modifier.weight(1f))
        }
        Text(connector.description, style = MaterialTheme.typography.bodyLarge)
        val problem = state.problems[connector.id] ?: connector.problem
        when {
            signing != null -> {
                StatusRow(
                    when (signing.phase) {
                        SignInPhase.Preparing -> words.preparing
                        SignInPhase.Browser -> words.inBrowser
                        SignInPhase.Finishing -> words.finishing
                    },
                    leading = { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
                )
                if (signing.phase == SignInPhase.Browser) DetailButton(words.openAgain, true, "HermesConnectorOpenAgain") { model.openAgain() }
                if (signing.phase != SignInPhase.Finishing) QuietButton(words.cancel, "HermesConnectorCancel") { model.cancelSignIn() }
            }
            connector.added -> {
                if (connector.connected) {
                    StatusRow("${words.connected} · ${words.tools(connector.tools)}", leading = { StatusDot(HermesTileColors.green) })
                } else if (connector.on && !working) {
                    StatusRow(words.problem(problem), leading = { StatusDot(HermesTileColors.orange) })
                }
                if (connector.on && problem == "sign_in" && !working) {
                    DetailButton(words.connectAgain, true, "HermesConnectorConnect-${connector.id}") { model.connect(connector, words) }
                }
                if (working) DetailProgress() else DetailSwitch(onWord, connector.on, true, "HermesConnectorSwitch-${connector.id}") { model.setOn(connector, it) }
                if (!working) QuietButton(words.disconnect, "HermesConnectorDisconnect-${connector.id}", danger = true) { model.disconnect(connector) }
            }
            else -> {
                if (problem.isNotBlank()) StatusRow(words.problem(problem), leading = { StatusDot(HermesTileColors.orange) })
                if (working) DetailProgress() else DetailButton(if (connector.account) words.connect else words.add, state.signingIn == null, "HermesConnectorConnect-${connector.id}") {
                    if (connector.account) model.connect(connector, words) else model.setOn(connector, true)
                }
            }
        }
        Text(
            if (connector.account) "${words.askFirst} ${words.nextChat}" else words.nextChat,
            style = MaterialTheme.typography.labelMedium, color = glass.mutedText,
        )
    }
}

@Composable
internal fun FoundSkillRow(skill: FoundSkill, words: MarketWords, installedWord: String, onClick: () -> Unit) {
    MarketRow(
        title = skill.name,
        body = listOf(if (skill.installed) installedWord else words.installs(skill.installs), if (skill.trusted) words.trusted else null, skill.repo).filterNotNull().joinToString(" · "),
        look = lookFor(skill.name, R.drawable.ic_set_bolt, HermesTileColors.amber),
        tag = "HermesFoundSkill-${skill.id}", onClick = onClick,
    )
}

@Composable
internal fun FoundSkillSheet(
    skill: FoundSkill, state: MarketUiState, model: MarketViewModel, words: MarketWords, installedWord: String,
    onChanged: (com.mobilefork.hermesagent.data.CapabilitiesSnapshot) -> Unit, onDismiss: () -> Unit,
) {
    val glass = LocalHermesGlassTokens.current
    val checked = state.checked?.takeIf { it.first == skill.id }?.second
    MarketSheet("HermesFoundSkillDetail", onDismiss) {
        DetailHeading(
            lookFor(skill.name, R.drawable.ic_set_bolt, HermesTileColors.amber), skill.name,
            listOfNotNull(skill.repo, words.trusted.takeIf { skill.trusted }).joinToString(" · "),
        )
        if (checked != null) {
            if (checked.description.isNotBlank()) Text(checked.description, style = MaterialTheme.typography.bodyLarge, maxLines = 8, overflow = TextOverflow.Ellipsis)
            val (text, colour) = when (checked.verdict) {
                "clean" -> words.clean to HermesTileColors.green
                "warn" -> words.warn to HermesTileColors.orange
                else -> words.blocked to HermesTileColors.red
            }
            StatusRow(text, detail = (listOf(words.contents(checked.files, checked.scripts)) + checked.findings.map { "• $it" }).joinToString("\n"), leading = { StatusDot(colour) })
            if (checked.source.startsWith("https://github.com/")) QuietButton(words.source, "HermesFoundSkillSource") { model.open(checked.source) }
        }
        val problem = state.problems[skill.id].orEmpty()
        if (problem.isNotBlank()) StatusRow(words.problem(problem), leading = { StatusDot(HermesTileColors.orange) })
        when {
            state.checking == skill.id -> StatusRow(words.checking, leading = { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) })
            state.installing -> DetailProgress()
            skill.installed -> StatusRow(installedWord, leading = { StatusDot(HermesTileColors.green) })
            checked == null -> DetailButton(words.check, true, "HermesFoundSkillCheck") { model.check(skill) }
            checked.verdict == "blocked" -> Unit
            else -> DetailButton(if (checked.verdict == "clean") words.install else words.installAnyway, true, "HermesFoundSkillInstall") { model.install(skill, onChanged) }
        }
        if (checked?.verdict != "blocked") Text(words.nextChat, style = MaterialTheme.typography.labelMedium, color = glass.mutedText)
    }
}

@Composable
private fun StatusDot(color: Color) = Box(Modifier.padding(5.dp).size(10.dp).background(color, CircleShape))

/** What is going on, in one card: a sign, a line, and what there is to know about it. */
@Composable
private fun StatusRow(text: String, detail: String = "", leading: @Composable () -> Unit) {
    ShellGroupCard {
        Row(
            Modifier.fillMaxWidth().padding(16.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = if (detail.isBlank()) Alignment.CenterVertically else Alignment.Top,
        ) {
            leading()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text, style = MaterialTheme.typography.bodyLarge)
                if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = LocalHermesGlassTokens.current.mutedText)
            }
        }
    }
}

@Composable
internal fun QuietButton(label: String, tag: String, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium), color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
    }
}
