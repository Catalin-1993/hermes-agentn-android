package com.mobilefork.hermesagent.ui.chat

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.calls.CallPhase
import com.mobilefork.hermesagent.ui.calls.VoiceCallController
import com.mobilefork.hermesagent.ui.calls.VoiceCallState
import com.mobilefork.hermesagent.ui.i18n.LocalCallStrings
import com.mobilefork.hermesagent.ui.theme.IconButton
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlinx.coroutines.flow.MutableStateFlow

/** The red of hanging up, the same as on the call screen. */
internal val LiveEndColor = Color(0xFFE5453B)

/**
 * Asks the chat to start a live conversation as soon as it is on screen: from the message box of another
 * page, or to carry one on after the phone was turned.
 */
internal object ChatLiveRequest {
    val pending = MutableStateFlow(false)
}

/** The live conversation of the chat page: [state] is null while there is none. */
@Stable
internal class ChatLive(
    val state: VoiceCallState?,
    private val controller: VoiceCallController?,
    val start: () -> Unit,
) {
    val active: Boolean get() = state != null

    fun level(): Float = controller?.level?.value ?: 0f
    fun toggleMute() { controller?.toggleMute() }
    fun toggleSpeaker() { controller?.toggleSpeaker() }
    fun hold() { controller?.holdTheFloor() }
    fun done() { controller?.doneTalking() }
    fun interrupt() { controller?.interrupt() }
    fun say(text: String) { controller?.say(text) }
    fun stopTurn() { controller?.stopTurn() }
    fun end() { controller?.hangUp() }

    /** Around another app that needs the microphone or the speaker, such as the camera. */
    fun pause() { controller?.pause() }
    fun resume() { controller?.resume() }
}

/**
 * Talking with the agent without leaving the chat. The conversation belongs to the page: it ends with
 * the hang-up button, with Back, or when the chat is left.
 */
@Composable
internal fun rememberChatLive(viewModel: ChatViewModel, agent: AgentProfile, onRefused: () -> Unit, onStarting: () -> Unit): ChatLive {
    val context = LocalContext.current
    val words = LocalCallStrings.current
    val starting by rememberUpdatedState(onStarting)
    val currentAgent by rememberUpdatedState(agent)
    var controller by remember { mutableStateOf<VoiceCallController?>(null) }

    fun begin() {
        if (controller != null) return
        starting()
        val languageTag = AppSettingsStore(context).load().languageTag
        controller = VoiceCallController(context, viewModel, currentAgent, languageTag, words, live = true) { }.also { it.start() }
    }
    val start = rememberMicAccess(onAllowed = ::begin, onRefused = onRefused)

    val requested by ChatLiveRequest.pending.collectAsState()
    LaunchedEffect(requested) {
        if (requested) {
            ChatLiveRequest.pending.value = false
            start()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            controller?.let {
                it.hangUp()
                // Turning the phone rebuilds the page; the conversation goes on there.
                if (context.activity()?.isChangingConfigurations == true) ChatLiveRequest.pending.value = true
            }
        }
    }
    val running = controller
    BackHandler(enabled = running != null) { running?.hangUp() }
    val state = running?.state?.collectAsState()?.value
    LaunchedEffect(state?.phase) { if (state?.phase == CallPhase.Ended) controller = null }
    return ChatLive(state?.takeIf { it.phase != CallPhase.Ended }, running, start)
}

/** The colour of what is going on, taken from the theme. */
@Composable
internal fun liveTint(state: VoiceCallState): Color {
    val scheme = MaterialTheme.colorScheme
    val target = when {
        state.error.isNotBlank() -> scheme.error
        state.phase == CallPhase.Speaking -> LocalHermesGlassTokens.current.success
        state.phase == CallPhase.Thinking -> scheme.tertiary
        state.muted -> scheme.onSurfaceVariant
        else -> scheme.primary
    }
    return animateColorAsState(target, tween(700), label = "liveTint").value
}

/** One quiet line under the agent's picture: that it is live, for how long, and what is going on. */
@Composable
internal fun LiveStatusLine(state: VoiceCallState, workLabel: String = "", modifier: Modifier = Modifier) {
    val words = LocalCallStrings.current
    val status = when {
        state.error.isNotBlank() -> state.error
        state.phase == CallPhase.Speaking -> words.liveInterrupt
        state.phase == CallPhase.Thinking -> workLabel.ifBlank { words.thinking }
        state.muted -> words.liveMuted
        else -> words.listening
    }
    Row(
        modifier = modifier.testTag("HermesLiveStatus"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(liveTint(state)))
        Text(
            text = "${words.liveBadge} · ${"%d:%02d".format(state.seconds / 60, state.seconds % 60)} · $status",
            style = MaterialTheme.typography.labelMedium,
            color = if (state.error.isNotBlank()) MaterialTheme.colorScheme.error else LocalHermesGlassTokens.current.mutedText,
            maxLines = if (state.error.isNotBlank()) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** What the empty message box says while live: the words being heard, newest in view, or a hint. */
@Composable
internal fun LiveFieldHint(state: VoiceCallState, idleHint: String) {
    val words = LocalCallStrings.current
    val listening = state.phase == CallPhase.Listening && !state.muted
    val heard = if (state.phase == CallPhase.Listening) state.heard else ""
    val hint = when {
        heard.isNotBlank() -> heard
        listening && state.holding -> words.liveHoldHint
        state.phase == CallPhase.Listening && state.muted -> words.liveMuted
        listening -> words.liveHint
        else -> idleHint
    }
    Text(
        text = hint,
        style = MaterialTheme.typography.bodyLarge,
        color = if (heard.isNotBlank()) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f) else LocalHermesGlassTokens.current.mutedText,
        maxLines = 1,
        softWrap = heard.isBlank(),
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .then(if (heard.isNotBlank()) Modifier.horizontalScroll(rememberScrollState(), enabled = false, reverseScrolling = true) else Modifier)
            .testTag("HermesLiveHeard"),
    )
}

/** The message box's buttons while live: the microphone, one for the moment, and hanging up. */
@Composable
internal fun LiveComposerButtons(
    live: ChatLive,
    state: VoiceCallState,
    /** The agent is on its stage, with the microphone and hanging up beside it. */
    onStage: Boolean,
    isSending: Boolean,
    canSend: Boolean,
    sendLabel: String,
    stopLabel: String,
    onSend: () -> Unit,
) {
    val words = LocalCallStrings.current
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!onStage) IconButton(onClick = live::toggleMute, modifier = Modifier.size(44.dp).semantics { selected = state.muted }.testTag("HermesLiveMute")) {
            Icon(
                painter = painterResource(if (state.muted) R.drawable.ic_ui_mic_off else R.drawable.ic_ui_mic),
                contentDescription = if (state.muted) words.unmute else words.mute,
                tint = if (state.muted) LiveEndColor else scheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
        }
        // One place for the button the moment calls for, so the box never changes its layout.
        when {
            isSending -> ComposerCircleButton(R.drawable.ic_ui_stop, stopLabel, scheme.onSurface, scheme.surface, "HermesStopAgentButton", live::stopTurn)
            state.holding -> ComposerCircleButton(R.drawable.ic_voice_check, words.liveDone, scheme.primary, scheme.onPrimary, "HermesLiveDone", live::done)
            canSend -> ComposerCircleButton(R.drawable.ic_ui_send, sendLabel, scheme.primary, scheme.onPrimary, "HermesChatSendButton", onSend)
            else -> IconButton(
                onClick = live::hold,
                enabled = state.phase == CallPhase.Listening || state.phase == CallPhase.Speaking,
                modifier = Modifier.size(44.dp).testTag("HermesLiveHold"),
            ) {
                Icon(painterResource(R.drawable.ic_ui_ear), contentDescription = words.liveHold, tint = scheme.onSurface, modifier = Modifier.size(24.dp))
            }
        }
        if (!onStage) ComposerCircleButton(R.drawable.ic_call_end, words.liveEnd, LiveEndColor, Color.White, "HermesLiveEnd", live::end)
    }
}

/** How loud the voice is, the person's or the agent's, eased so what follows it never flickers. */
@Composable
internal fun rememberLiveVoice(live: ChatLive?): FloatState {
    val voice = remember { mutableFloatStateOf(0f) }
    val still = rememberReducedMotion()
    val source by rememberUpdatedState(live)
    LaunchedEffect(live?.active == true && !still) {
        if (live?.active != true || still) {
            voice.floatValue = 0f
            return@LaunchedEffect
        }
        var last = withInfiniteAnimationFrameNanos { it }
        while (true) {
            val now = withInfiniteAnimationFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
            last = now
            val target = (source?.level() ?: 0f).let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
            // Quick to rise, slow to fall.
            voice.floatValue += (target - voice.floatValue) * (1f - exp(-(if (target > voice.floatValue) 14f else 5f) * dt))
        }
    }
    return voice
}

/**
 * The message box while live: a soft light behind it that swells with the voice, and two glints of light
 * travelling along its edge. It only draws, so the box keeps its size; with animations turned off in
 * Android it is a still, lit edge.
 */
@Composable
internal fun Modifier.liveGlow(live: ChatLive?, shape: Shape): Modifier {
    val state = live?.state
    val voiceLevel = rememberLiveVoice(live)
    // Muted, the light goes down to a trace: nothing is being heard.
    val quiet = state != null && state.muted && state.phase == CallPhase.Listening
    val presence by animateFloatAsState(if (state == null) 0f else if (quiet) 0.3f else 1f, tween(600), label = "livePresence")
    if (state == null && presence == 0f) return this
    val tint = liveTint(state ?: VoiceCallState())
    val light = LocalHermesGlassTokens.current.lightCanvas
    val still = rememberReducedMotion()
    val loop = rememberInfiniteTransition(label = "liveGlow")
    val travel by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(5_200, easing = LinearEasing)), label = "travel")
    val breath by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3_400, easing = LinearEasing)), label = "breath")
    return drawWithCache {
        val edge = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val measure = PathMeasure().apply { setPath(edge, true) }
        val centre = Offset(size.width / 2f, size.height / 2f)
        // Where each step along the edge lies on a sweep around the middle, so the light can be one
        // unbroken gradient and still travel at an even pace along a long, flat box.
        val steps = List(EDGE_STEPS) { i ->
            val along = i.toFloat() / EDGE_STEPS
            val at = measure.getPosition(measure.length * along) - centre
            val turn = atan2(at.y, at.x) / (2f * PI.toFloat())
            (if (turn < 0f) turn + 1f else turn) to along
        }.sortedBy { it.first }
        val aura = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        // Paint.setShadowLayer on a path is only hardware-accelerated from Android 9.
        val softLight = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        val glint = if (light) tint else lerp(tint, Color.White, 0.6f)
        onDrawWithContent {
            if (softLight) {
                val voice = voiceLevel.floatValue
                val swell = if (still) 0.5f else 0.5f - 0.5f * cos(breath * 2f * PI.toFloat())
                val strength = presence * (0.34f + 0.12f * swell + 0.34f * voice)
                aura.setShadowLayer((12f + 5f * swell + 12f * voice) * density, 0f, 0f, tint.copy(alpha = strength.coerceAtMost(0.85f)).toArgb())
                clipPath(edge, clipOp = ClipOp.Difference) {
                    drawIntoCanvas { it.nativeCanvas.drawPath(edge.asAndroidPath(), aura) }
                }
            }
            drawContent()
            drawPath(edge, tint.copy(alpha = presence * (if (still) 0.8f else 0.35f)), style = Stroke(1.2.dp.toPx()))
            if (!still) {
                val stops = Array(steps.size) { i ->
                    val (turn, along) = steps[i]
                    // Two glints half the way round from each other, each with a tail behind it.
                    val behind = ((travel - along) % 1f + 1f) % 0.5f / 0.5f
                    val shine = if (behind > 1f - NOSE) (behind - (1f - NOSE)) / NOSE else (1f - behind / TAIL).coerceIn(0f, 1f)
                    turn to lerp(tint, glint, shine).copy(alpha = presence * shine * shine)
                }
                drawPath(edge, Brush.sweepGradient(*stops, center = centre), style = Stroke(2.2.dp.toPx()))
            }
        }
    }
}

private const val EDGE_STEPS = 120

/** How much of the way ahead of a glint its light already shows, so it has no hard front. */
private const val NOSE = 0.09f

/** How much of the way to the other glint the tail covers. */
private const val TAIL = 0.62f
