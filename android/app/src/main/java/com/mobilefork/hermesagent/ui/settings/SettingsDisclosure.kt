package com.mobilefork.hermesagent.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.i18n.modelSettingsText
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellRowBleed
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.LocalOnSheet

/**
 * A section that opens in place: a card row with its name, one line on what is inside and a chevron
 * that turns; what it holds unfolds under it. Collapsing never changes a saved setting.
 */
@Composable
internal fun SettingsDisclosure(
    sectionId: String,
    title: String,
    summary: String,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (LocalOnSheet.current) return SheetDisclosure(sectionId, title, summary, initiallyExpanded) {
        // What stands in here brings its own groups, which reach past the margin by themselves.
        Column(Modifier.padding(horizontal = ShellRowBleed), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
    var expanded by rememberSaveable(sectionId) { mutableStateOf(initiallyExpanded) }
    val language = LocalHermesStrings.current.language
    val stateLabel = modelSettingsText(language, if (expanded) "expanded" else "collapsed")
    val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "disclosureChevron")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingsCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .testTag(sectionId)
                    .semantics { stateDescription = stateLabel }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
                    if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
                }
                Icon(
                    painter = painterResource(R.drawable.ic_ui_chevron_right),
                    contentDescription = null,
                    tint = LocalHermesGlassTokens.current.mutedText,
                    modifier = Modifier.size(18.dp).rotate(90f + turn),
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        }
    }
}

/**
 * The same on a sheet, which is a frame already: a row with a chevron that turns, and under it what most
 * people never need.
 */
@Composable
internal fun SheetDisclosure(tag: String, title: String, summary: String = "", initiallyExpanded: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable(tag) { mutableStateOf(initiallyExpanded) }
    val stateLabel = modelSettingsText(LocalHermesStrings.current.language, if (expanded) "expanded" else "collapsed")
    val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "sheetDisclosureChevron")
    Column(Modifier.fillMaxWidth()) {
        ShellGroup {
            ShellListRow(
                title = title,
                subtitle = summary,
                modifier = Modifier.testTag(tag).semantics { stateDescription = stateLabel },
                onClick = { expanded = !expanded },
                trailing = {
                    Icon(
                        painterResource(R.drawable.ic_ui_chevron_right), contentDescription = null,
                        tint = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.size(18.dp).rotate(90f + turn),
                    )
                },
            )
        }
        AnimatedVisibility(visible = expanded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            ShellGroup(content = content)
        }
    }
}

/** One thing a sheet can do besides its main button: a line icon and its name. */
@Composable
internal fun SheetAction(label: String, iconRes: Int, tag: String = "", destructive: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = ShellListRow(
    title = label,
    titleColor = if (destructive) MaterialTheme.colorScheme.error else null,
    modifier = Modifier.alpha(if (enabled) 1f else 0.4f).then(if (tag.isBlank()) Modifier else Modifier.testTag(tag)),
    onClick = if (enabled) onClick else null,
    leading = { ShellRowIcon(iconRes, destructive) },
)

/** A fact of something, for a person who asked for its details: what it is on the left, how it is on the right or under it. */
@Composable
internal fun SheetFact(name: String, value: String, long: Boolean = false) {
    val muted = LocalHermesGlassTokens.current.mutedText
    if (long) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, color = muted)
            SelectionContainer { Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = muted)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
