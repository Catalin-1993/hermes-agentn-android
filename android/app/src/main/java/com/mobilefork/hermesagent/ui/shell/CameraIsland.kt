package com.mobilefork.hermesagent.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.island.Island
import com.mobilefork.hermesagent.island.IslandCard
import com.mobilefork.hermesagent.island.IslandHandle
import com.mobilefork.hermesagent.island.IslandMood
import com.mobilefork.hermesagent.island.IslandTarget
import com.mobilefork.hermesagent.island.islandClock
import com.mobilefork.hermesagent.ui.agents.AgentPresence
import com.mobilefork.hermesagent.ui.agents.AgentTask
import com.mobilefork.hermesagent.ui.agents.AnimatedAgentAvatar
import com.mobilefork.hermesagent.ui.automations.AutomationTarget
import com.mobilefork.hermesagent.ui.chat.ChatViewModel
import com.mobilefork.hermesagent.ui.chat.ChatWorkStep
import com.mobilefork.hermesagent.ui.chat.icon
import com.mobilefork.hermesagent.ui.chat.rememberReducedMotion
import com.mobilefork.hermesagent.ui.chat.workStepKind
import com.mobilefork.hermesagent.ui.i18n.IslandWords
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesPressScale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The island is the black of the camera itself, whatever the theme. */
private val IslandBlack = Color.Black
private val IslandText = Color.White
private val IslandMuted = Color(0xFFA5A5AC)
private val IslandButton = Color(0xFF232327)
private val IslandInset = Color(0xFF151518)
private val IslandLine = Color.White.copy(alpha = 0.08f)

private val IslandMood.color: Color
    get() = when (this) {
        IslandMood.NeedsYou -> Color(0xFFFFB340)
        IslandMood.Failed -> Color(0xFFFF7A70)
        IslandMood.Done -> Color(0xFF4CD471)
        IslandMood.Working -> Color(0xFF6CB2FF)
    }

/** Beside the camera, on each side: room for the avatar and for the clock, clear of the phone's own icons. */
private val SideWidth = 44.dp
private val OpenMargin = 8.dp
private val OpenMaxWidth = 460.dp
private const val MAX_ROWS = 4
private const val NEWS_MS = 5_000L
private const val LIST_MS = 12_000L

/** An ending the person saw happen needs only a glance. */
private const val SEEN_MS = 2_600L

/** How long "Accepted" stands before the island folds. */
private const val ANSWERED_MS = 950L

private val HeroAvatar = 52.dp
private val PanelPad = 16.dp

/** Loose enough to feel alive, tight enough not to wobble. */
private val Morph = spring<Float>(dampingRatio = 0.76f, stiffness = 260f)

/** Whether the island is open, and what it has already shown by itself. */
@Stable
internal class CameraIslandState {
    var open by mutableStateOf(false)
        private set

    /** Opened by the person, not by news. */
    private var asked by mutableStateOf(false)
    internal var bounds = Rect.Zero

    /** What already opened the island once: it does not open again for the same thing. */
    internal val told = mutableStateMapOf<String, Boolean>()

    /** Each turn of opening, so its time to fold starts again. */
    internal var turn by mutableLongStateOf(0L)

    internal fun show(byPerson: Boolean) {
        asked = byPerson
        open = true
        turn++
    }

    fun fold() {
        open = false
    }

    /** How long it stays open: a question until it is answered or put away, the rest for a moment. */
    internal fun staysMs(cards: List<IslandCard>): Long? = when {
        cards.any { it.mood == IslandMood.NeedsYou } -> null
        asked -> LIST_MS
        else -> NEWS_MS
    }
}

/** A touch anywhere outside the open island folds it, and still does what it was meant to do. */
internal fun Modifier.foldsIsland(state: CameraIslandState): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
            if (state.open && !state.bounds.contains(down.position)) state.fold()
        }
    }
}

/** Where the front camera is, measured from the top of the window. */
internal data class CameraSpot(val width: Dp, val centerY: Dp)

/** A camera for the tests, whose phone has none. */
@androidx.annotation.VisibleForTesting
internal var cameraSpotForTest: CameraSpot? = null

@Composable
private fun cameraSpot(): CameraSpot? {
    cameraSpotForTest?.let { return it }
    val view = LocalView.current
    val density = LocalDensity.current
    // Read so that it is asked again when the insets arrive or the phone turns.
    val bar = WindowInsets.statusBars.getTop(density)
    val screen = LocalConfiguration.current
    return remember(view, bar, screen) {
        if (android.os.Build.VERSION.SDK_INT < 28) return@remember null
        val middle = view.rootView.width / 2f
        view.rootWindowInsets?.displayCutout?.boundingRects
            // A camera in a corner is not in the way; the island stays in the middle without it.
            ?.firstOrNull { it.top < bar && it.width() < middle && kotlin.math.abs(it.exactCenterX() - middle) < middle * 0.25f }
            ?.let { with(density) { CameraSpot(it.width().toDp(), it.exactCenterY().toDp()) } }
    }
}

/** The island with the app behind it: what its cards open, answer and stop. Apart from the shell, so news redraws only the island. */
@Composable
internal fun CameraIslandHost(
    state: CameraIslandState,
    chat: ChatViewModel,
    languageTag: String,
    /** Whether the chat is the page on screen, and which automation is: neither needs its own news again. */
    chatOnScreen: Boolean,
    automationOnScreen: String?,
    /** A call or the agent's own page, which show the agent themselves. */
    agentOnScreen: Boolean,
    mayAsk: Boolean,
    onOpen: (IslandTarget) -> Unit,
    /** The changes the large card shows, instead of the island. */
    onChangesInFull: ((Set<String>) -> Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val cards by Island.cards.collectAsState()
    val conversation by remember(chat) { chat.uiState.map { it.activeConversationId }.distinctUntilChanged() }
        .collectAsState(chat.uiState.value.activeConversationId)
    val words = remember(languageTag) { IslandWords(languageTag) }
    val talking by Island.talkingLive.collectAsState()
    val waiting = remember(cards) { cards.mapNotNull { (it.handle as? IslandHandle.Change)?.changeId }.toSet() }
    // A sheet or a dialog is a window over the island: a question asked under it would wait unseen.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused, waiting) {
        onChangesInFull { it intersect waiting }
        if (!focused && waiting.isNotEmpty()) {
            delay(800L)
            onChangesInFull { it + waiting }
        }
    }
    CameraIsland(
        cards = cards,
        state = state,
        words = words,
        watchedCard = cards.firstOrNull { card ->
            when (val target = card.target) {
                is IslandTarget.Chat -> chatOnScreen && target.conversationId == conversation
                is IslandTarget.Automation -> automationOnScreen != null && automationOnScreen ==
                    if (target.routine) AutomationTarget.routine(target.ownerId) else AutomationTarget.workflow(target.ownerId)
                IslandTarget.Approval -> false
            }
        }?.id,
        mayAsk = mayAsk,
        // Open it still comes for a question; folded, it would only be a second picture of the agent.
        quiet = agentOnScreen || (talking && chatOnScreen),
        saying = { card -> if (card.target == IslandTarget.Chat(conversation)) chat.uiState.value.messages.lastOrNull { it.role == "assistant" }?.content.orEmpty() else "" },
        onOpen = { card ->
            state.fold()
            Island.dismiss(card.id)
            onOpen(card.target)
        },
        onAnswer = { card, yes -> card.handle?.let { handle -> scope.launch(Dispatchers.IO) { Island.answer(context, handle, yes) } } },
        onDetails = { card ->
            state.fold()
            (card.handle as? IslandHandle.Change)?.let { change ->
                ChangeApprovalCenter.bringBack(change.changeId)
                onChangesInFull { it + change.changeId }
            }
        },
        onStop = { card ->
            when (val handle = card.handle) {
                IslandHandle.ChatTurn -> chat.stopCurrentTask()
                is IslandHandle.Run -> scope.launch(Dispatchers.IO) { Automations.cancel(context, handle.runId) }
                else -> Unit
            }
        },
        onDismiss = { Island.dismiss(it.id) },
        modifier = modifier,
    )
}

/**
 * The island around the front camera. Folded, it is a small black pill with the agent on one side of the
 * camera and the time it has been at work on the other. It opens by itself for a question or for news from a
 * page the person is not on, and with a tap, into one card for what matters most and a line for each other thing.
 *
 * One value drives the whole change of shape, so the pill, the agent and the words move as one body.
 */
@Composable
internal fun CameraIsland(
    cards: List<IslandCard>,
    state: CameraIslandState,
    words: IslandWords,
    /** The page on screen already shows this card's agent at work. */
    watchedCard: String?,
    /** False while the question is asked elsewhere: on the approvals page. */
    mayAsk: Boolean,
    /** Folded, it stays out of sight. */
    quiet: Boolean,
    saying: (IslandCard) -> String,
    onOpen: (IslandCard) -> Unit,
    onAnswer: (IslandCard, Boolean) -> Unit,
    onDetails: (IslandCard) -> Unit,
    onStop: (IslandCard) -> Unit,
    onDismiss: (IslandCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val watched by rememberUpdatedState(watchedCard)
    val haptics = LocalHapticFeedback.current
    // What the person just answered, said back to them for a moment.
    var answered by remember { mutableStateOf<Pair<IslandCard, Boolean>?>(null) }
    LaunchedEffect(cards, mayAsk) {
        state.told.keys.retainAll(cards.map { "${it.id}-${it.mood}" }.toSet())
        val news = cards.filter { it.mood != IslandMood.Working && "${it.id}-${it.mood}" !in state.told }
        if (cards.isEmpty() && answered == null) state.fold()
        news.forEach { card ->
            if (card.mood == IslandMood.NeedsYou && !mayAsk) return@forEach
            state.told["${card.id}-${card.mood}"] = true
            if (card.id != watched) {
                if (card.mood == IslandMood.NeedsYou) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                state.show(byPerson = false)
            }
        }
    }
    val asking = cards.any { it.mood == IslandMood.NeedsYou }
    LaunchedEffect(answered) {
        if (answered == null) return@LaunchedEffect
        delay(ANSWERED_MS)
        if (cards.none { it.mood == IslandMood.NeedsYou && it.id != answered?.first?.id }) state.fold()
        delay(260)
        answered = null
    }
    LaunchedEffect(state.open, state.turn, asking) {
        if (state.open) state.staysMs(cards)?.let {
            delay(it)
            state.fold()
        }
    }
    // The ending of the chat on screen is said in passing.
    val seenEnding = cards.firstOrNull { it.id == watchedCard && !it.live }
    LaunchedEffect(seenEnding?.id) {
        if (seenEnding != null) {
            delay(SEEN_MS)
            onDismiss(seenEnding)
        }
    }
    BackHandler(enabled = state.open) { state.fold() }

    // What was last shown stays while the island leaves, so it never empties on its way out.
    var last by remember { mutableStateOf(cards) }
    val said = answered
    val now = if (said != null) listOf(said.first) + cards.filter { it.id != said.first.id } else cards
    if (now.isNotEmpty()) last = now
    val visible = now.isNotEmpty() && (state.open || !quiet)

    val still = rememberReducedMotion()
    val feel: AnimationSpec<Float> = if (still) snap() else Morph
    val seen = animateFloatAsState(if (visible) 1f else 0f, if (still) snap() else spring(0.72f, 300f), label = "islandSeen")
    val open = animateFloatAsState(if (state.open && visible) 1f else 0f, feel, label = "islandOpen")
    val gone by remember { derivedStateOf { seen.value < 0.01f } }
    val panelShown by remember { derivedStateOf { open.value > 0.01f } }
    if ((gone && !visible) || last.isEmpty()) return

    val camera = cameraSpot()
    val screen = LocalConfiguration.current
    val bar = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    val pill = if (camera != null) maxOf(28.dp, minOf(camera.centerY * 2 - 4.dp, 38.dp)) else 28.dp
    val top = maxOf(2.dp, (camera?.centerY ?: (bar / 2)) - pill / 2)
    val gap = (camera?.width ?: 0.dp).coerceAtLeast(12.dp)
    val foldedWidth = SideWidth * 2 + gap
    val openWidth = minOf(screen.screenWidthDp.dp - OpenMargin * 2, OpenMaxWidth)
    val topSpace = maxOf(bar - top, pill) + 6.dp
    val hero = last.first()

    LightStatusIcons(state.open && visible)
    val rim by animateColorAsState(
        when {
            hero.mood == IslandMood.NeedsYou && said == null -> hero.mood.color
            LocalHermesGlassTokens.current.lightCanvas -> Color.Transparent
            else -> IslandText.copy(alpha = 0.16f)
        },
        tween(400), label = "islandRim",
    )
    val breath = if (asking && !still) {
        rememberInfiniteTransition(label = "islandBreath").animateFloat(0.25f, 0.8f, infiniteRepeatable(tween(1_100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    } else {
        remember { mutableFloatStateOf(1f) }
    }
    val touch = remember { MutableInteractionSource() }
    // Only while folded: on the open island it would read as one switched-off button.
    val tapFolded = if (state.open) Modifier else Modifier.clickable(
        interactionSource = touch, indication = null, onClickLabel = words.open, role = Role.Button,
    ) { state.show(byPerson = true) }
    // Taps on the status bar itself are the phone's own, so the folded island also answers just under it.
    Box(
        modifier
            .then(tapFolded)
            .padding(top = top, bottom = if (state.open) 0.dp else maxOf(12.dp, 48.dp - top - pill))
            .testTag("HermesIsland"),
    ) {
        Layout(
            modifier = Modifier
                .onGloballyPositioned { state.bounds = it.boundsInRoot() }
                .graphicsLayer {
                    val t = open.value.coerceIn(0f, 1f)
                    val s = seen.value
                    alpha = (s * 2.5f).coerceIn(0f, 1f)
                    shape = RoundedCornerShape(lerp(pill / 2, 34.dp, t))
                    clip = true
                    shadowElevation = 22.dp.toPx() * t
                    ambientShadowColor = Color.Black.copy(alpha = 0.5f)
                    spotShadowColor = Color.Black.copy(alpha = 0.5f)
                }
                .drawWithContent {
                    drawRect(IslandBlack)
                    drawContent()
                    val stroke = 1.2.dp.toPx()
                    val corner = lerp(pill / 2, 34.dp, open.value.coerceIn(0f, 1f)).toPx() - stroke / 2
                    drawRoundRect(
                        rim.copy(alpha = rim.alpha * breath.value),
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(corner),
                        style = Stroke(stroke),
                    )
                },
            content = {
                FoldedSign(hero, said?.second, Modifier.width(SideWidth).height(pill).graphicsLayer { alpha = (1f - open.value * 3f).coerceIn(0f, 1f) })
                CardAvatar(hero, HeroAvatar) { saying(hero) }
                if (panelShown || state.open) {
                    OpenPanel(
                        last, said?.second, words, topSpace, still,
                        arrived = { open.value },
                        onOpen, onDetails, onStop, onDismiss, state::fold,
                        onAnswer = { card, yes ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            answered = card to yes
                            onAnswer(card, yes)
                        },
                        Modifier.width(openWidth).heightIn(max = screen.screenHeightDp.dp * 0.72f),
                    )
                }
            },
        ) { parts, _ ->
            val t = open.value
            val sign = parts[0].measure(Constraints())
            val avatar = parts[1].measure(Constraints())
            val panel = parts.getOrNull(2)?.measure(Constraints(maxHeight = (screen.screenHeightDp.dp * 0.72f).roundToPx()))
            val narrow = lerp(gap.toPx(), foldedWidth.toPx(), seen.value)
            val width = (narrow + ((panel?.width ?: 0) - narrow) * if (panel == null) 0f else t).roundToInt().coerceAtLeast(1)
            val height = (pill.toPx() + ((panel?.height ?: 0) - pill.toPx()) * if (panel == null) 0f else t).roundToInt().coerceAtLeast(1)
            layout(width, height) {
                // The words grow with the island, so its edges never cut them.
                val grown = if (panel == null) 1f else (width / panel.width.toFloat()).coerceAtMost(1f)
                panel?.placeWithLayer((width - panel.width) / 2, 0) {
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    scaleX = grown
                    scaleY = grown
                }
                val small = (pill - 4.dp).toPx() / avatar.width
                val scale = small + (1f - small) * t
                val side = SideWidth.toPx()
                val foldedX = (side - avatar.width * small) / 2f
                val foldedY = (pill.toPx() - avatar.height * small) / 2f
                val panelX = PanelPad.toPx() + (width - (panel?.width ?: width)).coerceAtLeast(0) / 2f
                avatar.placeWithLayer(0, 0) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = foldedX + (panelX - foldedX) * t
                    translationY = foldedY + (topSpace.toPx() - foldedY) * t
                }
                sign.place(width - sign.width, 0)
            }
        }
    }
}

/** The clock and battery turn white while the black island lies under them. */
@Composable
private fun LightStatusIcons(on: Boolean) {
    val view = LocalView.current
    val light = LocalHermesGlassTokens.current.lightCanvas
    DisposableEffect(on, light) {
        val window = generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        if (on && light) bars?.isAppearanceLightStatusBars = false
        onDispose { if (on && light) bars?.isAppearanceLightStatusBars = true }
    }
}

/** On the far side of the camera: the time at work, or what came of it. */
@Composable
private fun FoldedSign(card: IslandCard, answer: Boolean?, modifier: Modifier) {
    AnimatedContent(
        targetState = if (answer == null) card.mood else if (answer) IslandMood.Done else IslandMood.Failed,
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "${card.title}. ${card.line}" },
        transitionSpec = {
            (scaleIn(spring(0.55f, 420f), initialScale = 0.3f) + fadeIn(tween(140))) togetherWith (scaleOut(tween(140), targetScale = 0.5f) + fadeOut(tween(110)))
        },
        contentAlignment = Alignment.Center,
        label = "islandSign",
    ) { mood ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (mood) {
                IslandMood.Working -> Clock(card.sinceMs, mood.color, 13.sp)
                IslandMood.Done -> DrawnCheck(mood.color, 18.dp)
                IslandMood.NeedsYou -> Badge("?", mood.color)
                IslandMood.Failed -> Badge("!", mood.color)
            }
        }
    }
}

@Composable
private fun Badge(sign: String, color: Color) {
    Box(Modifier.size(20.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Text(sign, color = Color.Black, fontSize = 13.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** A check that writes itself. */
@Composable
private fun DrawnCheck(color: Color, size: Dp) {
    val drawn = remember { Animatable(0f) }
    val still = rememberReducedMotion()
    LaunchedEffect(Unit) { if (still) drawn.snapTo(1f) else drawn.animateTo(1f, tween(380, delayMillis = 90, easing = FastOutSlowInEasing)) }
    Canvas(Modifier.size(size)) {
        val whole = Path().apply {
            moveTo(this@Canvas.size.width * 0.18f, this@Canvas.size.height * 0.54f)
            lineTo(this@Canvas.size.width * 0.42f, this@Canvas.size.height * 0.76f)
            lineTo(this@Canvas.size.width * 0.84f, this@Canvas.size.height * 0.28f)
        }
        val measure = PathMeasure().apply { setPath(whole, false) }
        val part = Path()
        measure.getSegment(0f, measure.length * drawn.value, part, true)
        drawPath(part, color, style = Stroke(this.size.width * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun Clock(sinceMs: Long, color: Color, size: TextUnit) {
    val now by produceState(System.currentTimeMillis(), sinceMs) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L - (value - sinceMs).coerceAtLeast(0) % 1_000L)
        }
    }
    Text(
        islandClock(now - sinceMs), color = color, maxLines = 1,
        style = TextStyle(fontSize = size, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    )
}

@Composable
private fun CardAvatar(card: IslandCard, size: Dp, saying: () -> String = { "" }) {
    val context = LocalContext.current
    val revision by AgentStore.revision.collectAsState()
    val agent: AgentProfile = remember(card.agentId, revision) { AgentStore(context).get(card.agentId) }
    AnimatedAgentAvatar(
        agent = agent,
        presence = when (card.mood) {
            IslandMood.NeedsYou -> AgentPresence.Waiting
            IslandMood.Working -> if (card.writing) AgentPresence.Writing else if (card.task != AgentTask.General) AgentPresence.Working else AgentPresence.Thinking
            else -> AgentPresence.Idle
        },
        size = size,
        task = card.task,
        saying = saying,
    )
}

/** Part [index] of the panel comes in a moment after the one above it, and leaves with the rest. */
private fun Modifier.arrives(index: Int, still: Boolean, arrived: () -> Float): Modifier = graphicsLayer {
    val part = if (still) 1f else ((arrived() - 0.28f - index * 0.09f) / 0.42f).coerceIn(0f, 1f)
    val eased = 1f - (1f - part) * (1f - part)
    alpha = eased
    translationY = (1f - eased) * 14.dp.toPx()
}

@Composable
private fun OpenPanel(
    cards: List<IslandCard>,
    /** What the person answered to the first card, or null while it still waits. */
    answer: Boolean?,
    words: IslandWords,
    topSpace: Dp,
    still: Boolean,
    arrived: () -> Float,
    onOpen: (IslandCard) -> Unit,
    onDetails: (IslandCard) -> Unit,
    onStop: (IslandCard) -> Unit,
    onDismiss: (IslandCard) -> Unit,
    onFold: () -> Unit,
    onAnswer: (IslandCard, Boolean) -> Unit,
    modifier: Modifier,
) {
    val scroll = rememberScrollState()
    val flick = with(LocalDensity.current) { 28.dp.toPx() }
    var pulled by remember { mutableFloatStateOf(0f) }
    Column(
        modifier
            // Pushed up, it goes back to the camera.
            .draggable(
                rememberDraggableState { pulled += it }, Orientation.Vertical,
                onDragStarted = { pulled = 0f },
                onDragStopped = { velocity -> if (pulled < -flick || velocity < -900f) onFold() },
            )
            .animateContentSize(if (still) snap() else spring(0.84f, 340f))
            .testTag("HermesIslandOpen"),
    ) {
        // Around the camera nothing is written; a tap there folds the island.
        Box(
            Modifier.fillMaxWidth().height(topSpace).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = words.fold, role = Role.Button, onClick = onFold,
            ),
        )
        Column(Modifier.verticalScroll(scroll, enabled = scroll.maxValue > 0)) {
            val hero = cards.first()
            AnimatedContent(
                targetState = Triple(hero.id, hero.mood, answer),
                transitionSpec = { fadeIn(tween(220, delayMillis = 80)) togetherWith fadeOut(tween(100)) using SizeTransform(clip = false) { _, _ -> snap() } },
                label = "islandHero",
            ) { (id, mood, said) ->
                // The card that is leaving keeps its own words; the one shown follows its news.
                val card = cards.firstOrNull { it.id == id && it.mood == mood } ?: remember { hero }
                Hero(card, said, words, still, arrived, onOpen, onDetails, onStop, onDismiss, onAnswer)
            }
            val others = cards.drop(1)
            if (others.isNotEmpty()) {
                Column(Modifier.arrives(3, still, arrived).padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                    Box(Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(1.dp).background(IslandLine))
                    Spacer(Modifier.height(4.dp))
                    others.take(MAX_ROWS - 1).forEach { card -> key(card.id) { OtherRow(card, words, onOpen, onDetails, onStop, onDismiss) } }
                    if (others.size > MAX_ROWS - 1) {
                        Text(
                            words.more(others.size - MAX_ROWS + 1), color = IslandMuted, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 56.dp, top = 4.dp, bottom = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

/** What matters most: who asks and what for, then the thing itself, then the answer. */
@Composable
private fun Hero(
    card: IslandCard,
    answer: Boolean?,
    words: IslandWords,
    still: Boolean,
    arrived: () -> Float,
    onOpen: (IslandCard) -> Unit,
    onDetails: (IslandCard) -> Unit,
    onStop: (IslandCard) -> Unit,
    onDismiss: (IslandCard) -> Unit,
    onAnswer: (IslandCard, Boolean) -> Unit,
) {
    val asks = card.mood == IslandMood.NeedsYou && answer == null
    val open = { if (card.handle is IslandHandle.Change) onDetails(card) else onOpen(card) }
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (answer == null) Modifier.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = open) else Modifier)
            .padding(start = PanelPad, end = PanelPad, bottom = PanelPad)
            .testTag("HermesIslandCard-${card.id}"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.heightIn(min = HeroAvatar), verticalAlignment = Alignment.CenterVertically) {
            // The agent itself comes here from beside the camera.
            Spacer(Modifier.width(HeroAvatar + 14.dp))
            Column(
                Modifier.weight(1f).arrives(0, still, arrived).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val mood = if (answer == null) card.mood.color else if (answer) IslandMood.Done.color else IslandMuted
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (answer == true || (answer == null && card.mood == IslandMood.Done)) DrawnCheck(mood, 13.dp)
                    else Box(Modifier.size(6.dp).background(mood, CircleShape))
                    Text(
                        if (answer == null) card.line else if (answer) words.accepted else words.rejected,
                        color = mood, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    card.title, color = IslandText, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
                )
            }
            if (answer == null) {
                Row(Modifier.arrives(1, still, arrived), verticalAlignment = Alignment.CenterVertically) {
                    when (card.mood) {
                        IslandMood.Working -> {
                            Clock(card.sinceMs, IslandMuted, 14.sp)
                            RoundIcon(R.drawable.ic_ui_stop, "${words.stop}: ${card.title}", "HermesIslandStop-${card.id}") { onStop(card) }
                        }
                        IslandMood.Done, IslandMood.Failed -> RoundIcon(R.drawable.ic_action_close, "${words.dismiss}: ${card.title}", "HermesIslandDismiss-${card.id}") { onDismiss(card) }
                        IslandMood.NeedsYou -> Unit
                    }
                }
            }
        }
        if (answer != null) return@Column
        if (asks && (card.subject.isNotBlank() || card.detail.isNotBlank())) {
            Subject(card, words, Modifier.arrives(1, still, arrived))
        } else if (card.detail.isNotBlank()) {
            Text(
                card.detail, color = Color(0xFFD2D2D8), maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp), modifier = Modifier.arrives(1, still, arrived),
            )
        }
        if (asks) {
            Column(Modifier.arrives(2, still, arrived), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (card.answerable) {
                        IslandButton(words.reject, IslandButton, IslandText, Modifier.weight(1f), "HermesIslandReject") { onAnswer(card, false) }
                        IslandButton(
                            words.accept, if (card.destructive) Color(0xFFE0453C) else IslandText, if (card.destructive) IslandText else Color.Black,
                            Modifier.weight(1f), "HermesIslandAccept",
                        ) { onAnswer(card, true) }
                    } else {
                        IslandButton(words.answer, IslandText, Color.Black, Modifier.weight(1f), "HermesIslandAnswer") { onOpen(card) }
                    }
                }
                if (card.handle is IslandHandle.Change) TimeLeft(card.sinceMs, ChangeApprovalCenter.TIMEOUT_MS, card.mood.color)
            }
        }
    }
}

/** The thing a question is about, set apart: its sign and name, then what will be done to it. */
@Composable
private fun Subject(card: IslandCard, words: IslandWords, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val kind = remember(card.tool) { workStepKind(ChatWorkStep(id = "", tool = card.tool, detail = "", running = false)) }
    Column(
        modifier.fillMaxWidth().clip(shape).background(IslandInset).border(1.dp, IslandLine, shape).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (card.tool.isNotBlank()) Icon(kind.icon(), contentDescription = null, tint = IslandMuted, modifier = Modifier.size(16.dp))
            Text(
                card.subject.ifBlank { card.detail }, color = if (card.subject.isBlank() || card.detail.isBlank()) IslandText else IslandMuted,
                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                maxLines = if (card.detail.isBlank() || card.subject.isBlank()) 4 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (card.handle is IslandHandle.Change) {
                Text(words.details, color = IslandMuted, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
                Icon(painterResource(R.drawable.ic_ui_chevron_right), contentDescription = null, tint = IslandMuted, modifier = Modifier.size(14.dp))
            }
        }
        if (card.subject.isNotBlank() && card.detail.isNotBlank()) {
            Text(
                card.detail, color = IslandText, maxLines = 4, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = if (card.code) 13.sp else 14.sp, lineHeight = 20.sp, fontFamily = if (card.code) FontFamily.Monospace else null),
            )
        }
    }
}

/** How long the question still waits; once it runs out, it counts as refused. */
@Composable
private fun TimeLeft(sinceMs: Long, wholeMs: Long, color: Color) {
    val left by produceState(1f, sinceMs) {
        while (true) {
            value = (1f - (System.currentTimeMillis() - sinceMs) / wholeMs.toFloat()).coerceIn(0f, 1f)
            delay(1_000)
        }
    }
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        drawRoundRect(IslandLine, cornerRadius = CornerRadius(size.height))
        drawRoundRect(color.copy(alpha = 0.85f), size = Size(size.width * left, size.height), cornerRadius = CornerRadius(size.height))
    }
}

/** Something else in hand, in one quiet line. */
@Composable
private fun OtherRow(
    card: IslandCard, words: IslandWords, onOpen: (IslandCard) -> Unit, onDetails: (IslandCard) -> Unit, onStop: (IslandCard) -> Unit, onDismiss: (IslandCard) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button) { if (card.handle is IslandHandle.Change) onDetails(card) else onOpen(card) }
            .padding(start = 8.dp).heightIn(min = 56.dp).testTag("HermesIslandCard-${card.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CardAvatar(card, 36.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(card.title, color = IslandText, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium))
            Text(card.line, color = card.mood.color, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
        }
        when (card.mood) {
            IslandMood.Working -> {
                Clock(card.sinceMs, IslandMuted, 13.sp)
                RoundIcon(R.drawable.ic_ui_stop, "${words.stop}: ${card.title}", "HermesIslandStop-${card.id}") { onStop(card) }
            }
            IslandMood.Done, IslandMood.Failed -> RoundIcon(R.drawable.ic_action_close, "${words.dismiss}: ${card.title}", "HermesIslandDismiss-${card.id}") { onDismiss(card) }
            IslandMood.NeedsYou -> Icon(painterResource(R.drawable.ic_ui_chevron_right), null, tint = IslandMuted, modifier = Modifier.padding(end = 14.dp).size(18.dp))
        }
    }
}

@Composable
private fun RoundIcon(icon: Int, label: String, tag: String, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(touch, indication = null, role = Role.Button, onClick = onClick).semantics { contentDescription = label }.testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).hermesPressScale(touch, pressedScale = 0.88f).background(IslandButton, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = IslandText, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun IslandButton(label: String, background: Color, content: Color, modifier: Modifier, tag: String, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Box(
        modifier.heightIn(min = 50.dp).hermesPressScale(touch, pressedScale = 0.96f).clip(RoundedCornerShape(50)).background(background)
            .clickable(touch, indication = ripple(color = content), role = Role.Button, onClick = onClick).padding(horizontal = 12.dp).testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = content, style = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
