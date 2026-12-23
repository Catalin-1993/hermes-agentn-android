package com.mobilefork.hermesagent.ui.agents

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AvatarChoice
import com.mobilefork.hermesagent.data.AvatarPreset
import com.mobilefork.hermesagent.data.avatarChoiceOf
import com.mobilefork.hermesagent.ui.chat.rememberReducedMotion
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesAvatarPalette
import com.mobilefork.hermesagent.voice.VoiceMood
import com.mobilefork.hermesagent.voice.VoiceMouth
import com.mobilefork.hermesagent.voice.WritingMouth
import kotlin.math.absoluteValue

/** Which character, in which colour. */
data class LivingLook(val character: AvatarPreset, val color: Color)

/** The character an agent is, or null when it wears a photo or initials. */
@Composable
internal fun livingLookOf(agent: AgentProfile): LivingLook? =
    when (val choice = remember(agent.avatarPath) { avatarChoiceOf(agent.avatarPath) }) {
        is AvatarChoice.Preset -> LivingLook(choice.preset, choice.preset.ownColor)
        AvatarChoice.Generated -> automaticLook(agent)
        else -> null
    }

/** With nothing chosen: the main agent is Orbi in the app's colour; another's name picks its character and colour. */
@Composable
internal fun automaticLook(agent: AgentProfile): LivingLook {
    if (agent.isMain) return LivingLook(AvatarPreset.Orbi, MaterialTheme.colorScheme.primary)
    return remember(agent.name) {
        val seed = agent.name.trim().lowercase().hashCode().absoluteValue
        val color = hermesAvatarPalette[seed / 4 % hermesAvatarPalette.size]
        // The palette is made for flat discs; fur and light want it brighter.
        LivingLook(AvatarPreset.entries[seed % AvatarPreset.entries.size], lerp(color, Color.White, 0.22f))
    }
}

/**
 * A living character. It follows the agent's voice by itself, whoever started it ([heedsVoice]); on a
 * page where it is only a picture of a choice it just lives. [saying] is the reply being written, if any.
 */
@Composable
fun LivingAvatar(
    look: LivingLook,
    presence: AgentPresence,
    size: Dp,
    modifier: Modifier = Modifier,
    seed: Int = 1,
    heedsVoice: Boolean = true,
    task: AgentTask = AgentTask.General,
    setbacks: Int = 0,
    listening: () -> Float = { 0f },
    saying: () -> String = { "" },
) {
    val plush = rememberPlushArt(look.character)
    val life = rememberLife(presence, seed, heedsVoice, task, setbacks, listening, saying)
    Canvas(modifier = modifier.size(size)) {
        // Read here, so a new frame only draws again and nothing is laid out or recomposed.
        life.frame.let { drawCharacter(look.character, look.color, life.puppet.pose, plush) }
    }
}

/** A character's movement and the count of its frames, which whoever draws it reads while drawing. */
internal class Life(val puppet: FacePuppet) {
    var frame by mutableIntStateOf(0)
        internal set
}

/** Keeps a character moving for as long as it is on screen. */
@Composable
internal fun rememberLife(
    presence: AgentPresence,
    seed: Int,
    heedsVoice: Boolean = true,
    task: AgentTask = AgentTask.General,
    setbacks: Int = 0,
    listening: () -> Float = { 0f },
    saying: () -> String = { "" },
): Life {
    val text by rememberUpdatedState(saying)
    val life = remember(seed) { Life(FacePuppet(seed)) }
    val puppet = life.puppet
    val act by rememberUpdatedState(presence)
    val loudness by rememberUpdatedState(listening)
    val job by rememberUpdatedState(task)
    val failed by rememberUpdatedState(setbacks)
    val still = rememberReducedMotion()
    LaunchedEffect(puppet, still, heedsVoice) {
        val writing = WritingMouth()
        var last = withInfiniteAnimationFrameNanos { it }
        while (true) {
            val now = withInfiniteAnimationFrameNanos { it }
            // A voice comes first; without one, the words of a reply are mouthed as they are written.
            val mouth = if (!heedsVoice) null else VoiceMouth.now()
                ?: if (act == AgentPresence.Writing) writing.step(text(), (now - last) / 1_000_000_000f) else null.also { writing.rest() }
            puppet.step(
                dt = (now - last) / 1_000_000_000f,
                presence = act,
                mouth = mouth,
                mood = if (mouth == null) VoiceMood.Calm else if (act == AgentPresence.Writing) writing.mood else VoiceMouth.mood(),
                listening = loudness(),
                still = still,
                task = job,
                setbacks = failed,
            )
            last = now
            life.frame++
        }
    }
    return life
}

/** The character at rest on a soft disc of its colour, for lists. */
@Composable
internal fun StillCharacter(look: LivingLook) {
    val pose = remember {
        FacePose().apply {
            yaw = -0.14f
            roll = -0.03f
            smile = 0.7f
        }
    }
    val plush = rememberPlushArt(look.character)
    CharacterBackdrop(look.color)
    Canvas(modifier = Modifier.fillMaxSize()) {
        scale(0.94f) { drawCharacter(look.character, look.color, pose, plush) }
    }
}

@Composable
internal fun CharacterBackdrop(color: Color) {
    val light = LocalHermesGlassTokens.current.lightCanvas
    Canvas(modifier = Modifier.fillMaxSize()) {
        val top = if (light) lerp(color, Color.White, 0.86f) else lerp(color, Color.Black, 0.62f)
        val bottom = if (light) lerp(color, Color.White, 0.62f) else lerp(color, Color.Black, 0.82f)
        drawRect(Brush.verticalGradient(listOf(top, bottom)))
    }
}
