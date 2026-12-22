package com.mobilefork.hermesagent.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellSheetPages
import com.mobilefork.hermesagent.ui.shell.ShellTextTabs

/** What a ready-made check looks at, told by how its id starts; whatever is about none of them is the agent's own. */
private enum class SignalGroup(vararg val starts: String) {
    Wifi("wifi_"),
    Bluetooth("bluetooth_"),
    Sensors("sensor_", "motion_"),
    Radio("radio_", "rf_"),
    Phone("soc_", "mediatek_", "device_", "accelerator_", "non_adreno_", "backend_", "inference_", "runtime_"),
    Agent,
}

private val signalGroups: Map<SignalGroup, List<SignalIntelligenceQuickAction>> =
    SIGNAL_INTELLIGENCE_QUICK_ACTIONS.groupBy { action -> SignalGroup.entries.firstOrNull { group -> group.starts.any(action.id::startsWith) } ?: SignalGroup.Agent }

/** The ready-made checks of the phone: one group at a time, each check a line that sends itself. */
@Composable
internal fun SignalIntelligenceQuickActionGrid(enabled: Boolean, onSignalQuickAction: (SignalIntelligenceQuickAction) -> Unit) {
    if (BuildConfig.HERMES_PLAY_EDITION) return
    val strings = LocalHermesStrings.current
    val names = LocalChatStrings.current.signalGroups
    var group by rememberSaveable { mutableStateOf(SignalGroup.Wifi) }
    Column(Modifier.fillMaxWidth().testTag("HermesSignalQuickActions"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ShellTextTabs(
            options = SignalGroup.entries.map { names[it.ordinal] },
            selectedIndex = group.ordinal,
            onSelect = { group = SignalGroup.entries[it] },
            testTagPrefix = "HermesSignalGroup",
            style = MaterialTheme.typography.bodyLarge,
        )
        ShellSheetPages(group, depth = { it.ordinal }) { shown ->
            ShellGroup {
                signalGroups[shown].orEmpty().forEach { action ->
                    ShellListRow(
                        title = strings.signalQuickActionLabel(action.id, action.label),
                        modifier = Modifier.alpha(if (enabled) 1f else 0.45f).testTag("HermesSignalQuickAction_${action.id}"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        onClick = if (enabled) ({ onSignalQuickAction(action) }) else null,
                    )
                }
            }
        }
    }
}
