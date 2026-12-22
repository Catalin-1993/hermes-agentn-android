package com.mobilefork.hermesagent.ui.agents

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AVATAR_INITIALS
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AvatarChoice
import com.mobilefork.hermesagent.data.AvatarPreset
import com.mobilefork.hermesagent.data.avatarChoiceOf
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.ShellChoiceRow
import com.mobilefork.hermesagent.ui.shell.ShellGroupCard
import com.mobilefork.hermesagent.ui.shell.ShellRowDivider
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens

private const val AVATAR_COLUMNS = 4

/**
 * Choosing how an agent looks: the living characters, then a photo, initials, or the automatic
 * look. A tap on a character applies it and closes the sheet.
 */
@Composable
internal fun AvatarPickerSheet(
    agent: AgentProfile,
    onChoose: (String) -> Unit,
    /** Null where a picture cannot be kept, such as the setup guide. */
    onPickPhoto: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val shell = LocalShellStrings.current
    val current = avatarChoiceOf(agent.avatarPath)
    ShellSheet(onDismiss, "AvatarPickerSheet") {
        ShellSheetHeader(shell.extra.avatarTitle)
        ShellGroupCard {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AvatarPreset.entries.chunked(AVATAR_COLUMNS).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        row.forEach { preset ->
                            PresetTile(
                                preset = preset,
                                selected = (current as? AvatarChoice.Preset)?.preset == preset,
                                onClick = {
                                    onChoose(preset.storedValue)
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        ShellGroupCard {
            if (onPickPhoto != null) {
                ShellChoiceRow(
                    title = shell.extra.avatarPhoto,
                    selected = current is AvatarChoice.Photo,
                    onSelect = {
                        onDismiss()
                        onPickPhoto()
                    },
                    modifier = Modifier.testTag("AgentPickPhoto"),
                    leading = { Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { ShellRowIcon(R.drawable.ic_action_image) } },
                )
                ShellRowDivider(startInset = 66.dp)
            }
            listOf(
                Triple(shell.extra.avatarInitials, AVATAR_INITIALS, current is AvatarChoice.Initials),
                Triple(shell.extra.avatarAutomatic, "", current is AvatarChoice.Generated),
            ).forEachIndexed { index, (label, avatar, chosen) ->
                if (index > 0) ShellRowDivider(startInset = 66.dp)
                ShellChoiceRow(
                    title = label,
                    selected = chosen,
                    onSelect = {
                        onChoose(avatar)
                        onDismiss()
                    },
                    modifier = Modifier.testTag(if (index == 0) "AvatarInitials" else "AvatarAutomatic"),
                    leading = { AgentAvatar(agent = agent.copy(avatarPath = avatar), size = 36.dp) },
                )
            }
        }
    }
}

@Composable
private fun PresetTile(
    preset: AvatarPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(vertical = 6.dp)
            .testTag("AvatarPreset_${preset.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            shape = CircleShape,
            border = BorderStroke(2.5.dp, ring),
            color = androidx.compose.ui.graphics.Color.Transparent,
        ) {
            Box(modifier = Modifier.padding(3.dp)) {
                Box(modifier = Modifier.size(62.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                    val look = LivingLook(preset, preset.ownColor)
                    CharacterBackdrop(look.color)
                    // Alive here too, so the choice is made between characters and not pictures.
                    LivingAvatar(
                        look = look,
                        presence = AgentPresence.Idle,
                        size = 58.dp,
                        modifier = Modifier.semantics { contentDescription = preset.displayName },
                        seed = preset.ordinal + 3,
                        heedsVoice = false,
                    )
                }
            }
        }
        Text(
            preset.displayName,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else LocalHermesGlassTokens.current.mutedText,
            textAlign = TextAlign.Center,
        )
    }
}
