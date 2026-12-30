package com.mobilefork.hermesagent.ui.chat

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.data.AvatarBody
import com.mobilefork.hermesagent.ui.agents.AgentPresence
import com.mobilefork.hermesagent.ui.agents.AgentTask
import com.mobilefork.hermesagent.ui.agents.AnimatedAgentAvatar
import com.mobilefork.hermesagent.ui.agents.LivingFigure
import com.mobilefork.hermesagent.ui.agents.livingLookOf
import com.mobilefork.hermesagent.ui.agents.rememberLife
import com.mobilefork.hermesagent.ui.calls.CallPhase
import com.mobilefork.hermesagent.ui.calls.VoiceCallState
import com.mobilefork.hermesagent.ui.i18n.LiveStageWords
import com.mobilefork.hermesagent.ui.i18n.LocalCallStrings
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.shell.BehindPicture
import com.mobilefork.hermesagent.ui.shell.ChatWords
import com.mobilefork.hermesagent.ui.shell.LocalTopIsland
import com.mobilefork.hermesagent.ui.shell.NameStyle
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.shell.StatusStyle
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesFloatingSurface
import com.mobilefork.hermesagent.voice.VoiceMouth
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How much of the screen the agent has while they talk. */
internal enum class LiveSize { Small, Half, Full }

/** Who is on the stage and what they are doing, told by the chat. */
@Immutable
internal class LiveCast(
    val agent: AgentProfile,
    val live: ChatLive,
    val state: VoiceCallState,
    val presence: AgentPresence,
    val task: AgentTask,
    val setbacks: Int,
    /** The step in hand in words. */
    val workLabel: String,
    /** A question waits in the chat, which must then be in sight. */
    val asks: Boolean,
    val saying: () -> String,
    val onOpenMenu: (() -> Unit)?,
    val onOpenActions: (() -> Unit)?,
)

private val CircleSize = 125.dp
private val StageTop = 8.dp
private val PanelRadius = 32.dp

/** The buttons beside the picture stand where the chat's header has them. */
private val ButtonDrop = 6.dp

/** What the name takes under the circle. */
private val NameRoom = 38.dp

/**
 * The agent's picture in a live conversation: a circle over the chat, a panel over its upper part, or all of it
 * down to the message box. The chat's own buttons stay where they are without it. The chat says who is on it
 * ([cast]) and leaves [header] free; the shell draws it.
 */
@Stable
internal class LiveStageState {
    var cast by mutableStateOf<LiveCast?>(null)
        internal set

    /** The upper edge of the message box in the window, in pixels: the picture never goes over it. */
    internal var floor by mutableFloatStateOf(0f)

    /** 0 the circle, 1 the panel, 2 down to the message box, and anything between while it is dragged. */
    internal val open = Animatable(0f)
    internal var half by mutableStateOf(0.dp)
    internal var top by mutableStateOf(0.dp)

    /** What the chat's header leaves free under the status bar: never more than the panel. */
    val header: Dp get() = lerp(CircleSize + NameRoom, (half - top - StageTop).coerceAtLeast(0.dp), open.value.coerceIn(0f, 1f))
}

internal val LocalLiveStage = staticCompositionLocalOf<LiveStageState?> { null }

/** The size it had last time, kept as the volume of a player is. */
private class LiveStageTaste(context: Context) {
    private val kept = context.applicationContext.getSharedPreferences("hermes_live_stage", Context.MODE_PRIVATE)
    var size: LiveSize
        get() = LiveSize.entries.getOrElse(kept.getInt("size", 0)) { LiveSize.Small }
        set(value) = kept.edit().putInt("size", value.ordinal).apply()
}

/** From one edge of the picture to the other the character turns half round. */
private const val HALF_ROUND = Math.PI.toFloat()

/** The time between two movements of the finger. */
private class TurnClock {
    private var last = 0L
    fun since(): Float {
        val now = System.nanoTime()
        return ((now - last) / 1_000_000_000f).coerceIn(0.004f, 0.1f).also { last = now }
    }
}

@Composable
internal fun LiveStage(stage: LiveStageState, visible: Boolean, modifier: Modifier = Modifier) {
    val on = stage.cast != null && visible
    // Who was on it stays while it leaves.
    var last by remember { mutableStateOf<LiveCast?>(null) }
    stage.cast?.let { last = it }
    val still = rememberReducedMotion()
    val seen by animateFloatAsState(if (on) 1f else 0f, if (still) snap() else spring(dampingRatio = 0.80f, stiffness = 300f), label = "liveSeen")
    val cast = last ?: return
    if (!on && seen < 0.01f) return
    BoxWithConstraints(modifier.fillMaxSize()) { Stage(stage, cast, maxWidth, maxHeight, seen, on, still) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Stage(stage: LiveStageState, cast: LiveCast, width: Dp, height: Dp, seen: Float, on: Boolean, still: Boolean) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val glass = LocalHermesGlassTokens.current
    val scope = rememberCoroutineScope()
    val taste = remember { LiveStageTaste(context) }
    val words = remember { LiveStageWords(AppSettingsStore(context).load().languageTag) }
    val calls = LocalCallStrings.current
    val now by rememberUpdatedState(cast)
    val top = with(density) { WindowInsets.statusBars.union(WindowInsets.displayCutout).getTop(this).toDp() }
    val half = (height * 0.46f).coerceAtLeast(top + 268.dp)
    val whole = (with(density) { stage.floor.toDp() } - 10.dp).coerceIn(half + 1.dp, height.coerceAtLeast(half + 1.dp))
    stage.half = half
    stage.top = top

    var size by remember { mutableStateOf(taste.size) }
    fun choose(next: LiveSize) {
        if (next != LiveSize.Small) focus.clearFocus()
        if (next != size) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        size = next
        taste.size = next
    }
    // With the keyboard up a larger picture would leave no room to read what is being answered.
    val typing = WindowInsets.isImeVisible
    val shown = if (typing) LiveSize.Small else size
    LaunchedEffect(Unit) { stage.open.snapTo(shown.ordinal.toFloat()) }
    LaunchedEffect(shown) { stage.open.animateTo(shown.ordinal.toFloat(), if (still) snap() else spring(dampingRatio = 0.84f, stiffness = 260f)) }
    // A question is answered in the chat: the largest picture steps back so it can be seen.
    LaunchedEffect(cast.asks) { if (cast.asks && size == LiveSize.Full) size = LiveSize.Half }
    BackHandler(enabled = on && size == LiveSize.Full) { choose(LiveSize.Half) }

    val p = stage.open.value.coerceIn(0f, 2f)
    val first = p.coerceAtMost(1f)
    val second = (p - 1f).coerceIn(0f, 1f)
    val circleTop = top + StageTop
    val panelWidth = lerp(CircleSize, width, first)
    val panelHeight = lerp(lerp(CircleSize, half, first), whole, second)
    val panelTop = lerp(circleTop, 0.dp, first)
    val upper = lerp(CircleSize / 2, 0.dp, first)
    val lower = lerp(CircleSize / 2, PanelRadius, first)
    val shape = RoundedCornerShape(topStart = upper, topEnd = upper, bottomStart = lower, bottomEnd = lower)

    // Dragged, it follows the finger; let go, it settles on the nearest size, or the next one when thrown.
    fun edge(at: Float): Float = with(density) {
        val small = (circleTop + CircleSize).toPx()
        if (at <= 1f) small + (half.toPx() - small) * at else half.toPx() + (whole.toPx() - half.toPx()) * (at - 1f)
    }
    fun openAt(edge: Float): Float {
        val small = edge(0f)
        val middle = edge(1f)
        return (if (edge <= middle) (edge - small) / (middle - small) else 1f + (edge - middle) / (edge(2f) - middle)).coerceIn(0f, 2f)
    }
    val drag = Modifier.draggable(
        rememberDraggableState { delta -> scope.launch { stage.open.snapTo(openAt(edge(stage.open.value) + delta)) } },
        Orientation.Vertical,
        onDragStopped = { velocity ->
            val at = stage.open.value
            val next = when {
                velocity > 900f -> kotlin.math.ceil(at)
                velocity < -900f -> kotlin.math.floor(at)
                else -> at.roundToInt().toFloat()
            }.toInt().coerceIn(0, 2)
            choose(LiveSize.entries[next])
            // Back to where it was, when the size does not change.
            scope.launch { stage.open.animateTo(next.toFloat(), if (still) snap() else spring(0.84f, 260f), initialVelocity = 0f) }
        },
    )

    val voice = rememberLiveVoice(cast.live.takeIf { on })
    val look = livingLookOf(cast.agent)
    val life = rememberLife(
        look?.character?.body ?: AvatarBody.Puf, cast.presence, cast.agent.id.hashCode(), task = cast.task, setbacks = cast.setbacks,
        listening = { if (now.state.phase == CallPhase.Listening) voice.floatValue else 0f },
        saying = { now.saying() },
    )
    // It greets the person it is about to talk with.
    LaunchedEffect(life) { delay(350); life.motion.greet() }

    // Drawn sideways, it turns with the finger, and comes back round to the person by itself.
    val turning = remember(life) { TurnClock() }
    val turn = Modifier.draggable(
        rememberDraggableState { delta -> life.motion.turn(delta / with(density) { panelWidth.toPx() } * HALF_ROUND, turning.since()) },
        Orientation.Horizontal,
        enabled = look != null,
        onDragStarted = { turning.since() },
        onDragStopped = { life.motion.letGo() },
    )

    Box(
        Modifier.fillMaxSize().graphicsLayer {
            // It grows out of the agent's picture in the header, and goes back there.
            alpha = (seen * 1.6f).coerceIn(0f, 1f)
            scaleX = 0.55f + 0.45f * seen
            scaleY = scaleX
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, ((circleTop + 28.dp) / height).coerceIn(0f, 1f))
        },
    ) {
        // Under the circle the name goes behind its lower edge; on a larger stage it stands at the top, over it.
        StageName(
            cast, words, top = lerp(BehindPicture + 2.dp, 7.dp, first),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(if (first < 0.12f) 0f else 2f)
                .offset(y = lerp(circleTop + CircleSize - BehindPicture, circleTop, first))
                .widthIn(max = (width - ShellPageMargin * 2 - 104.dp).coerceAtLeast(120.dp)),
        )
        val touch = remember { MutableInteractionSource() }
        val speaking = cast.state.phase == CallPhase.Speaking
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .zIndex(1f)
                .offset(y = panelTop)
                .size(panelWidth, panelHeight)
                .graphicsLayer {
                    // The circle swells a little with every word, the person's or its own.
                    scaleX = 1f + 0.05f * voice.floatValue * (1f - first)
                    scaleY = scaleX
                }
                .hermesFloatingSurface(shape, shadowRadius = lerp(16.dp, 24.dp, first))
                .clip(shape)
                .then(drag)
                .then(turn)
                .clickable(
                    touch, indication = null,
                    onClickLabel = if (speaking) calls.liveInterrupt else if (size == LiveSize.Small) words.larger else words.wave,
                ) {
                    when {
                        speaking -> cast.live.interrupt()
                        size == LiveSize.Small && !typing -> choose(LiveSize.Half)
                        else -> life.motion.touched()
                    }
                }
                .semantics {
                    // The sizes, for those who cannot drag.
                    customActions = buildList {
                        if (size != LiveSize.Full) add(CustomAccessibilityAction(words.larger) { choose(LiveSize.entries[size.ordinal + 1]); true })
                        if (size != LiveSize.Small) add(CustomAccessibilityAction(words.smaller) { choose(LiveSize.entries[size.ordinal - 1]); true })
                    }
                }
                .testTag("HermesChatAgentPicture"),
        ) {
            val light = MaterialTheme.colorScheme.onSurface.copy(alpha = if (glass.lightCanvas) 0.055f else 0.16f)
            if (look != null) {
                LivingFigure(
                    look = look, life = life,
                    open = { stage.open.value },
                    headroom = { with(density) { (circleTop + 56.dp).toPx() } },
                    footroom = { with(density) { 132.dp.toPx() } },
                    light = light,
                    largest = DpSize(width, whole),
                    modifier = Modifier.fillMaxSize().semantics { contentDescription = cast.agent.name; heading() },
                )
            } else {
                // A photo or initials cannot move; the ring of light around them says what goes on.
                AnimatedAgentAvatar(
                    cast.agent, cast.presence, size = lerp(lerp(CircleSize, 190.dp, first), 250.dp, second),
                    modifier = Modifier.align(Alignment.Center).offset(y = lerp(0.dp, 26.dp, first)).semantics { contentDescription = cast.agent.name; heading() },
                )
            }
            if (first > 0.3f) {
                if (second > 0.5f) {
                    Captions(cast, Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 38.dp).graphicsLayer { alpha = (second - 0.5f) * 2f })
                }
                Handle(
                    if (size == LiveSize.Full) words.smaller else words.larger, words.handle,
                    onClick = { choose(if (size == LiveSize.Full) LiveSize.Half else LiveSize.Full) },
                    modifier = Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = (first - 0.3f) / 0.7f },
                )
            }
        }
        if (cast.onOpenMenu != null) {
            ShellRoundButton(
                iconRes = R.drawable.ic_ui_menu,
                contentDescription = LocalShellStrings.current.extra.openMenu,
                onClick = cast.onOpenMenu,
                modifier = Modifier.align(Alignment.TopStart).zIndex(3f).padding(start = ShellPageMargin, top = circleTop + ButtonDrop),
                testTag = "HermesChatMenuButton",
            )
        }
        if (cast.onOpenActions != null) {
            ShellRoundButton(
                iconRes = R.drawable.ic_ui_more_horiz,
                contentDescription = LocalShellStrings.current.more,
                onClick = cast.onOpenActions,
                modifier = Modifier.align(Alignment.TopEnd).zIndex(3f).padding(end = ShellPageMargin, top = circleTop + ButtonDrop),
                testTag = "HermesChatPageActions",
            )
        }
    }
}

/** Who it is and what goes on, on the surface of the theme; or a question from another conversation, which goes first. */
@Composable
private fun StageName(cast: LiveCast, words: LiveStageWords, top: Dp, modifier: Modifier) {
    val island = LocalTopIsland.current
    val news = island?.news?.takeIf { !it.own }
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier.hermesFloatingSurface(shape, shadowRadius = 14.dp).clip(shape)
            .then(if (news != null) Modifier.clickable(role = Role.Button) { island.onOpen(news.card) } else Modifier)
            .animateContentSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (news != null) {
            ChatWords(news, news.card.title, island.words, top = top)
            return@Box
        }
        val state = cast.state
        val status = when {
            state.error.isNotBlank() -> state.error
            state.phase == CallPhase.Speaking -> words.speaking
            state.phase == CallPhase.Thinking -> cast.workLabel.ifBlank { words.thinking }
            state.muted -> words.muted
            else -> words.listening
        }
        val failed = state.error.isNotBlank()
        Column(
            Modifier.widthIn(min = 88.dp).padding(start = 16.dp, end = 16.dp, top = top, bottom = 7.dp).testTag("HermesLiveStatus")
                .semantics(mergeDescendants = true) { if (failed) liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(cast.agent.name, style = NameStyle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!failed) Box(Modifier.size(6.dp).clip(CircleShape).background(liveTint(state)))
                Text(
                    if (failed) status else "$status · ${"%d:%02d".format(state.seconds / 60, state.seconds % 60)}",
                    style = StatusStyle, textAlign = TextAlign.Center,
                    color = if (failed) MaterialTheme.colorScheme.error else LocalHermesGlassTokens.current.mutedText,
                    maxLines = if (failed) 2 else 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Handle(action: String, label: String, onClick: () -> Unit, modifier: Modifier) = Box(
    modifier.size(width = 120.dp, height = 28.dp)
        .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = action, onClick = onClick)
        .semantics { contentDescription = label }
        .testTag("HermesLiveHandle"),
    contentAlignment = Alignment.Center,
) { Box(Modifier.size(width = 40.dp, height = 5.dp).background(LocalHermesGlassTokens.current.mutedText.copy(alpha = 0.55f), CircleShape)) }

/** The sentence the agent is saying, as the transcript is behind it; the person's own words are in the message box. */
@Composable
private fun Captions(cast: LiveCast, modifier: Modifier) {
    val state = cast.state
    val said by produceState("", state.phase, state.reply) {
        while (state.phase == CallPhase.Speaking) {
            value = VoiceMouth.sentence()
            delay(120)
        }
        value = ""
    }
    if (state.phase != CallPhase.Speaking) return
    Text(
        said.ifBlank { sanitizeChatDisplayText(state.reply) },
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.widthIn(max = 520.dp).testTag("HermesLiveCaption"),
    )
}
