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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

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
