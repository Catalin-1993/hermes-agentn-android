package com.mobilefork.hermesagent.ui.agents

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AvatarBody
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

/** Which character, and the colour of its light; fur keeps its own. */
data class LivingLook(val character: AvatarPreset, val color: Color) {
    internal fun describe(frame: AvatarFrame) {
        frame.body = character.body
        val light = color.convert(ColorSpaces.LinearSrgb).let { floatArrayOf(it.red, it.green, it.blue) }
        frame.finish = AvatarFinish.of(character, light)
    }
}

/** The colour a character has when nobody picked another. */
internal val AvatarPreset.ownColor: Color
    get() = when (this) {
        AvatarPreset.Orbi -> Color(0xFF2F6BFF)
        AvatarPreset.Nox -> Color(0xFF8E94A6)
        AvatarPreset.Volt -> Color(0xFF35E0F2)
        AvatarPreset.Puf -> Color(0xFFE9A063)
        AvatarPreset.Miri -> Color(0xFF9FA8B8)
        AvatarPreset.Smoke -> Color(0xFF7C86A0)
        AvatarPreset.Kit -> Color(0xFFE58A4A)
        AvatarPreset.Slate -> Color(0xFF7E9CC0)
        AvatarPreset.Sage -> Color(0xFFC79A62)
        AvatarPreset.Dusk -> Color(0xFF7F8FC0)
        AvatarPreset.Bo -> Color(0xFFD08A50)
        AvatarPreset.Peat -> Color(0xFF9A7C68)
        AvatarPreset.Pico -> Color(0xFF8F9BB0)
        AvatarPreset.Onyx -> Color(0xFF7A86A0)
        AvatarPreset.Tex -> Color(0xFFD9A066)
        AvatarPreset.Dusty -> Color(0xFFB07C58)
        AvatarPreset.Fulg -> Color(0xFF8FBCD0)
        AvatarPreset.Storm -> Color(0xFF6F8FC0)
        AvatarPreset.Dawn -> Color(0xFFD8B89A)
        AvatarPreset.Luno -> Color(0xFF8C8FA8)
    }

/** The character an agent is, or null when it wears a photo or initials. */
@Composable
internal fun livingLookOf(agent: AgentProfile): LivingLook? =
    when (val choice = remember(agent.avatarPath) { avatarChoiceOf(agent.avatarPath) }) {
        is AvatarChoice.Preset -> LivingLook(choice.preset, choice.preset.ownColor)
        AvatarChoice.Generated -> automaticLook(agent)
        else -> null
    }

/** With nothing chosen: the main agent is graphite Volt with light in the app's colour; another's name picks its character and light. */
@Composable
internal fun automaticLook(agent: AgentProfile): LivingLook {
    if (agent.isMain) return LivingLook(AvatarPreset.Orbi, MaterialTheme.colorScheme.primary)
    return remember(agent.name) {
        val seed = agent.name.trim().lowercase().hashCode().absoluteValue
        val color = hermesAvatarPalette[seed / 4 % hermesAvatarPalette.size]
        val character = AvatarPreset.entries[seed % AvatarPreset.entries.size]
        // The palette is made for flat discs; light wants it brighter, and fur stays as it grew.
        LivingLook(character, if (character.body == AvatarBody.Volt) lerp(color, Color.White, 0.22f) else character.ownColor)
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
    val life = rememberLife(look.character.body, presence, seed, heedsVoice, task, setbacks, listening, saying)
    AvatarScene(look, life, modifier.size(size).softEnd()) { headShot(look.character.body, it.width, it.height) }
}

/** Where nothing frames a picture of head and shoulders, it fades out at its lower edge instead of being cut. */
private fun Modifier.softEnd(): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0.86f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

/** A character's movement, and whoever shows it. */
internal class Life(val motion: AvatarMotion) {
    /** Called after each step, on the main thread. */
    internal var viewer: (() -> Unit)? = null
}

/** Keeps a character moving for as long as it is on screen. */
@Composable
internal fun rememberLife(
    body: AvatarBody,
    presence: AgentPresence,
    seed: Int,
    heedsVoice: Boolean = true,
    task: AgentTask = AgentTask.General,
    setbacks: Int = 0,
    listening: () -> Float = { 0f },
    saying: () -> String = { "" },
): Life {
    val text by rememberUpdatedState(saying)
    val context = LocalContext.current
    val life = remember(seed, body) { Life(AvatarMotion(AvatarMesh.buildOf(context, body), seed)) }
    val act by rememberUpdatedState(presence)
    val loudness by rememberUpdatedState(listening)
    val job by rememberUpdatedState(task)
    val failed by rememberUpdatedState(setbacks)
    val still = rememberReducedMotion()
    LaunchedEffect(life, still, heedsVoice) {
        val writing = WritingMouth()
        var last = withInfiniteAnimationFrameNanos { it }
        while (true) {
            val now = withInfiniteAnimationFrameNanos { it }
            // A voice comes first; without one, the words of a reply are mouthed as they are written.
            val mouth = if (!heedsVoice) null else VoiceMouth.now()
                ?: if (act == AgentPresence.Writing) writing.step(text(), (now - last) / 1_000_000_000f) else null.also { writing.rest() }
            life.motion.step(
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
            life.viewer?.invoke()
        }
    }
    return life
}

/** The character at rest on a soft disc of its colour, for lists. */
@Composable
internal fun StillCharacter(look: LivingLook) {
    CharacterBackdrop(look.color)
    val context = LocalContext.current
    val portrait by produceState(AvatarStudio.kept(look), look) { value = AvatarStudio.portrait(context.applicationContext, look, PORTRAIT_SIZE) }
    val drawn = portrait
    if (drawn != null) {
        Image(drawn.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), filterQuality = FilterQuality.Medium)
    } else {
        StandIn(look, Modifier.fillMaxSize()) { headShot(look.character.body, it.width, it.height) }
    }
}

/** Enough for the largest list, on the finest screen. */
private const val PORTRAIT_SIZE = 256

@Composable
internal fun CharacterBackdrop(color: Color) {
    val light = LocalHermesGlassTokens.current.lightCanvas
    Canvas(modifier = Modifier.fillMaxSize()) {
        val top = if (light) lerp(color, Color.White, 0.86f) else lerp(color, Color.Black, 0.62f)
        val bottom = if (light) lerp(color, Color.White, 0.62f) else lerp(color, Color.Black, 0.82f)
        drawRect(Brush.verticalGradient(listOf(top, bottom)))
    }
}
