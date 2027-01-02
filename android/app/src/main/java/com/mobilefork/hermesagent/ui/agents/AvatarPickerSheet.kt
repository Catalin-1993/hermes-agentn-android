package com.mobilefork.hermesagent.ui.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AVATAR_INITIALS
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AvatarBody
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

/**
 * Choosing how an agent looks: the living characters, each light or dark, then a photo, initials, or the
 * automatic look. A tap on a character applies it and shows it moving; the sheet stays open to try others.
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
            CharacterChoice(worn = (current as? AvatarChoice.Preset)?.preset) { onChoose(it.storedValue) }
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

/** One character whole and alive, its light and dark finish, and the faces of all of them in a row: a tap puts one on the stage. */
@Composable
private fun CharacterChoice(
    /** What the agent wears now, if it is a character. */
    worn: AvatarPreset?,
    onChoose: (AvatarPreset) -> Unit,
) {
    val words = LocalShellStrings.current.extra
    var shown by remember { mutableStateOf(worn ?: AvatarPreset.Nox) }
    var chosen by remember { mutableStateOf(worn) }
    LaunchedEffect(worn) {
        chosen = worn
        if (worn != null) shown = worn
    }
    val body = shown.body
    val life = rememberLife(body, AgentPresence.Idle, seed = body.ordinal + 3, heedsVoice = false)
    fun take(preset: AvatarPreset) {
        shown = preset
        chosen = preset
        onChoose(preset)
    }
    LaunchedEffect(life) { life.motion.greet() }
    Column(Modifier.padding(top = 8.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(264.dp)) {
            LivingFigure(
                look = LivingLook(shown, shown.ownColor),
                life = life,
                open = { 2f },
                headroom = { 0f },
                footroom = { 0f },
                light = MaterialTheme.colorScheme.onSurface.copy(alpha = if (LocalHermesGlassTokens.current.lightCanvas) 0.05f else 0.16f),
                largest = DpSize(maxWidth, maxHeight),
                modifier = Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { life.motion.touched() },
            )
        }
        Text(body.displayName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Row {
            for (dark in listOf(false, true)) {
                val preset = AvatarPreset.of(body, dark)
                Finish(preset, if (dark) words.avatarDark else words.avatarLight, selected = chosen == preset) {
                    take(preset)
                    life.motion.perform(if (dark) AvatarAct.Spin else AvatarAct.Cheer)
                }
            }
        }
        AvatarBody.entries.chunked(FACES_IN_A_ROW).forEach { row ->
            Row(Modifier.padding(horizontal = 6.dp)) {
                row.forEach { each ->
                    // The one on the stage keeps the finish it is seen in; the others show theirs, and Luno is of the night.
                    val preset = if (each == body) shown else AvatarPreset.of(each, shown.dark || each == AvatarBody.Luno)
                    Face(preset, selected = chosen?.body == each, Modifier.weight(1f)) { take(preset) }
                }
            }
        }
    }
}

private const val FACES_IN_A_ROW = 5

@Composable
private fun Face(preset: AvatarPreset, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(60.dp)
            .clip(CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                this.selected = selected
                contentDescription = preset.body.displayName
            }
            .testTag("AvatarPreset_${preset.id}"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(50.dp)
                .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                .padding(4.dp)
                .clip(CircleShape),
        ) { StillCharacter(LivingLook(preset, preset.ownColor)) }
    }
}

@Composable
private fun Finish(preset: AvatarPreset, label: String, selected: Boolean, onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                this.selected = selected
                contentDescription = "${preset.body.displayName}, $label"
            }
            .testTag("AvatarFinish_${preset.id}"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                .padding(5.dp)
                .background(preset.finishColor, CircleShape)
                .border(1.dp, outline, CircleShape),
        )
    }
}

private val AvatarPreset.finishColor: Color
    get() = when (this) {
        AvatarPreset.Puf -> Color(0xFFE8D2B2)
        AvatarPreset.Nox -> Color(0xFF3A3B43)
        AvatarPreset.Volt -> Color(0xFFF4F6FA)
        AvatarPreset.Orbi -> Color(0xFF272A33)
        AvatarPreset.Miri -> Color(0xFFCFD0D6)
        AvatarPreset.Smoke -> Color(0xFF4A4C58)
        AvatarPreset.Kit -> Color(0xFFE0762E)
        AvatarPreset.Slate -> Color(0xFF66707F)
        AvatarPreset.Sage -> Color(0xFFC29A6B)
        AvatarPreset.Dusk -> Color(0xFF55607E)
        AvatarPreset.Bo -> Color(0xFFCB7A3A)
        AvatarPreset.Peat -> Color(0xFF4B3A33)
        AvatarPreset.Pico -> Color(0xFF9BA1AE)
        AvatarPreset.Onyx -> Color(0xFF454A58)
        AvatarPreset.Tex -> Color(0xFFEBDAC0)
        AvatarPreset.Dusty -> Color(0xFF7A543C)
        AvatarPreset.Fulg -> Color(0xFFA9C8D6)
        AvatarPreset.Storm -> Color(0xFF4C6484)
        AvatarPreset.Dawn -> Color(0xFFF0EAE0)
        AvatarPreset.Luno -> Color(0xFF26272C)
    }
