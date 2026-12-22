package com.mobilefork.hermesagent.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.approval.ChangeApprovalHost
import com.mobilefork.hermesagent.approval.ChangeDraft
import com.mobilefork.hermesagent.approval.ChangeQuestion
import com.mobilefork.hermesagent.approval.ConfirmButton
import com.mobilefork.hermesagent.approval.ConfirmFrame
import com.mobilefork.hermesagent.approval.ConfirmParts
import com.mobilefork.hermesagent.approval.ConfirmRadius
import com.mobilefork.hermesagent.approval.PendingChange
import com.mobilefork.hermesagent.approval.waitingTone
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
import com.mobilefork.hermesagent.ui.chat.CHAT_COMPOSER_LOWER_BY
import com.mobilefork.hermesagent.ui.chat.ChatViewModel
import com.mobilefork.hermesagent.ui.chat.rememberReducedMotion
import com.mobilefork.hermesagent.ui.i18n.IslandWords
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.HermesEasing
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesFloatingSurface
import com.mobilefork.hermesagent.ui.theme.hermesPressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Folded, it is a pill as high as twice its corner, so it grows into a card without changing its corners. */
internal val LiveDockHeight = ConfirmRadius * 2

/** What pages leave free for it above the tab bar. */
internal val LiveDockRoom = LiveDockHeight + 8.dp

/** Its lower edge is the message box's own, which rises above it. */
private val LiveDockBottom = ShellBottomClearance - CHAT_COMPOSER_LOWER_BY + 4.dp

/** How long "Accepted" stands before it makes way. */
private const val ANSWERED_MS = 1_000L

/** How long a good ending stays on screen once the person could see it. */
private const val NEWS_MS = 15_000L

/** The ending of the chat on screen needs no telling. */
private const val SEEN_MS = 2_600L

/** From when on the card shows how little time is left. */
private const val HURRY_MS = 120_000L

/** A sheet closes in this time; a question that finds one still open is asked over it. */
private const val COVERED_MS = 700L

private fun IslandMood.sign(): Boolean = this == IslandMood.Done

@Composable
private fun IslandMood.tone(): Color = when (this) {
    IslandMood.NeedsYou -> waitingTone()
    IslandMood.Failed -> MaterialTheme.colorScheme.error
    IslandMood.Done -> LocalHermesGlassTokens.current.success
    IslandMood.Working -> LocalHermesGlassTokens.current.mutedText
}

/** Whether the live bar stands above the tab bar, whether its list is open, and what is being typed into it. */
@Stable
internal class LiveDockState {
    /** Everything in hand, one under the other. */
    var open by mutableStateOf(false)
        private set
    internal var bounds = Rect.Zero

    /** Questions of an automation the person put away; a change put away is kept by [ChangeApprovalCenter]. */
    internal val putAway = mutableStateListOf<String>()
    private val drafts = mutableMapOf<String, ChangeDraft>()

    /** Pages leave it room only while it stands folded; a question covers them instead. */
    var standing by mutableStateOf(false)
        internal set
    private val risen = Animatable(0f)
    internal val room: Dp get() = LiveDockRoom * risen.value

    internal suspend fun rise() = risen.animateTo(if (standing) 1f else 0f, spring(dampingRatio = 0.86f, stiffness = 340f))

    fun unfold() {
        open = true
    }

    fun fold() {
        open = false
    }

    internal fun draft(change: PendingChange): ChangeDraft = drafts.getOrPut(change.id) { ChangeDraft(change) }

    internal fun forget(waiting: Set<String>) {
        drafts.keys.retainAll(waiting)
    }
}

internal val LocalLiveDock = staticCompositionLocalOf { LiveDockState() }

/** A touch anywhere outside the open list folds it, and still does what it was meant to do. */
internal fun Modifier.foldsLiveDock(state: LiveDockState): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
            if (state.open && !state.bounds.contains(down.position)) state.fold()
        }
    }
}

/** The live bar with the app behind it: what its cards open, answer and stop. Apart from the shell, so news redraws only this. */
@Composable
internal fun LiveDockHost(
    state: LiveDockState,
    chat: ChatViewModel,
    languageTag: String,
    /** Whether the chat is the page on screen, and which automation is: neither needs its own news again. */
    chatOnScreen: Boolean,
    automationOnScreen: String?,
    /** A call, the agent's own page or a full-screen mode: only a question comes there. */
    quiet: Boolean,
    /** False on the approvals page, which asks by itself. */
    mayAsk: Boolean,
    /** Something of the app lies over the bar: the side menu. */
    covered: Boolean,
    onOpen: (IslandTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val cards by Island.cards.collectAsState()
    val changes by ChangeApprovalCenter.pending.collectAsState()
    val postponed by ChangeApprovalCenter.postponed.collectAsState()
    val worksShown by Island.enabled.collectAsState()
    val talking by Island.talkingLive.collectAsState()
    val conversation by remember(chat) { chat.uiState.map { it.activeConversationId }.distinctUntilChanged() }
        .collectAsState(chat.uiState.value.activeConversationId)
    val words = remember(languageTag) { IslandWords(languageTag) }
    LaunchedEffect(changes) { state.forget(changes.map { it.id }.toSet()) }

    val watched = cards.firstOrNull { card ->
        when (val target = card.target) {
            is IslandTarget.Chat -> chatOnScreen && target.conversationId == conversation
            is IslandTarget.Automation -> automationOnScreen != null && automationOnScreen ==
                if (target.routine) AutomationTarget.routine(target.ownerId) else AutomationTarget.workflow(target.ownerId)
            IslandTarget.Approval -> false
        }
    }
    val asked = cards.filter { card ->
        card.mood == IslandMood.NeedsYou && card.id != watched?.id && card.id !in state.putAway &&
            card.changeId?.let { mayAsk && it !in postponed } != false
    }
    val question = asked.firstOrNull()
    val change = question?.changeId?.let { id -> changes.firstOrNull { it.id == id } }

    // A sheet, a dialog or the side menu lies over the bar: a question asked under it would wait unseen.
    val hidden = covered || !LocalWindowInfo.current.isWindowFocused
    var overIt by remember { mutableStateOf(false) }
    LaunchedEffect(hidden, change?.id) {
        if (change == null || !hidden) overIt = false else {
            delay(COVERED_MS)
            overIt = true
        }
    }
    ChangeApprovalHost(change = change.takeIf { overIt }, draft = state::draft, waitingAfter = asked.size - 1)

    LiveDock(
        cards = cards.filter { card ->
            card.id != watched?.id && !quiet && !(talking && chatOnScreen) &&
                if (card.mood == IslandMood.NeedsYou) card.changeId == null || mayAsk else worksShown
        },
        question = question.takeUnless { overIt || (it?.changeId != null && change == null) },
        change = change,
        waitingAfter = asked.size - 1,
        state = state,
        words = words,
        saying = { card -> if (card.target == IslandTarget.Chat(conversation)) chat.uiState.value.messages.lastOrNull { it.role == "assistant" }?.content.orEmpty() else "" },
        onOpen = { card ->
            state.fold()
            Island.dismiss(card.id)
            onOpen(card.target)
        },
        onAsk = { card ->
            state.fold()
            state.putAway.remove(card.id)
            card.changeId?.let(ChangeApprovalCenter::bringBack)
        },
        onLater = { card -> card.changeId?.let(ChangeApprovalCenter::postpone) ?: state.putAway.add(card.id) },
        onAnswer = { card, yes, edits ->
            val id = card.changeId
            when {
                id != null && yes -> ChangeApprovalCenter.accept(id, edits)
                id != null -> ChangeApprovalCenter.reject(id)
                else -> card.handle?.let { handle -> scope.launch(Dispatchers.IO) { Island.answer(context, handle, yes) } }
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
    if (watched != null && !watched.live) {
        LaunchedEffect(watched.id) {
            delay(SEEN_MS)
            Island.dismiss(watched.id)
        }
    }
}

private val IslandCard.changeId: String? get() = (handle as? IslandHandle.Change)?.changeId

/** What the bar shows at one moment; its [key] changes only when the whole of it does. */
private sealed interface Face {
    val key: String

    data class Answered(val card: IslandCard, val yes: Boolean) : Face {
        override val key get() = "answered-${card.id}"
    }

    data class Asks(val card: IslandCard, val change: PendingChange?, val after: Int) : Face {
        override val key get() = "asks-${card.id}"
    }

    data class Everything(val cards: List<IslandCard>) : Face {
        override val key get() = "everything"
    }

    data class Folded(val card: IslandCard, val others: Int) : Face {
        override val key get() = "folded-${card.id}-${card.mood}"
    }
}

/**
 * What the agents are doing, on a glass bar above the tab bar: who works, on what, for how long, with Stop at
 * hand. It takes its own place there, so it never lies over a button. A question makes it grow into the one
 * card where it is read, edited and answered; several things in hand open into a list.
 */
@Composable
internal fun LiveDock(
    /** What it tells while folded, most pressing first. */
    cards: List<IslandCard>,
    /** The question it asks now, large. */
    question: IslandCard?,
    change: PendingChange?,
    waitingAfter: Int,
    state: LiveDockState,
    words: IslandWords,
    saying: (IslandCard) -> String,
    onOpen: (IslandCard) -> Unit,
    onAsk: (IslandCard) -> Unit,
    onLater: (IslandCard) -> Unit,
    onAnswer: (IslandCard, Boolean, Map<String, String>) -> Unit,
    onStop: (IslandCard) -> Unit,
    onDismiss: (IslandCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    // What the person just answered, said back to them for a moment.
    var answered by remember { mutableStateOf<Face.Answered?>(null) }
    LaunchedEffect(answered) {
        if (answered == null) return@LaunchedEffect
        delay(ANSWERED_MS)
        answered = null
    }
    LaunchedEffect(question?.id) { if (question != null) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }

    val resting = cards.filter { it.id != question?.id && it.id != answered?.card?.id }
    if (state.open && resting.size < 2) LaunchedEffect(Unit) { state.fold() }
    LaunchedEffect(resting.isNotEmpty()) {
        state.standing = resting.isNotEmpty()
        state.rise()
    }
    // A good ending is told once the person is here to see it; an error stays until it is put away.
    val told = resting.firstOrNull()?.takeIf { it.mood == IslandMood.Done && question == null }
    val here = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(told?.id, here) {
        if (told != null && here) {
            delay(NEWS_MS)
            onDismiss(told)
        }
    }

    // While typing, the keyboard is where the bar would stand; only a question comes above it.
    val keyboard = WindowInsets.ime
    val typing by remember(keyboard, density) { derivedStateOf { keyboard.getBottom(density) > 0 } }
    val face: Face? = answered
        ?: question?.let { Face.Asks(it, change, waitingAfter) }
        ?: when {
            resting.isEmpty() || typing -> null
            state.open && resting.size > 1 -> Face.Everything(resting)
            else -> Face.Folded(resting.first(), resting.size - 1)
        }
    BackHandler(enabled = face is Face.Everything) { state.fold() }

    // What was last shown stays while the bar leaves, so it never empties on its way out.
    var last by remember { mutableStateOf(face) }
    if (face != null) last = face
    val bottom = WindowInsets(bottom = LiveDockBottom).add(WindowInsets.navigationBars).union(keyboard)
    Box(
        modifier = modifier.fillMaxSize().statusBarsPadding().padding(top = 8.dp).windowInsetsPadding(bottom).padding(horizontal = ShellPageMargin),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = face != null,
            enter = slideInVertically(spring(0.8f, 340f)) { it / 2 } + scaleIn(spring(0.8f, 340f), initialScale = 0.92f, transformOrigin = TransformOrigin(0.5f, 1f)) + fadeIn(tween(160)),
            exit = slideOutVertically(tween(260, easing = HermesEasing)) { it / 2 } + scaleOut(tween(260, easing = HermesEasing), targetScale = 0.95f, transformOrigin = TransformOrigin(0.5f, 1f)) + fadeOut(tween(180)),
            label = "liveDock",
        ) {
            val shape = RoundedCornerShape(ConfirmRadius)
            Box(
                Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .onGloballyPositioned { state.bounds = it.boundsInRoot() }
                    .hermesFloatingSurface(shape)
                    .clip(shape)
                    .testTag("HermesIsland"),
            ) {
                AnimatedContent(
                    targetState = last,
                    contentKey = { it?.key },
                    contentAlignment = Alignment.BottomCenter,
                    transitionSpec = {
                        (fadeIn(tween(220, delayMillis = 70)) togetherWith fadeOut(tween(100))) using SizeTransform(clip = false) { _, _ -> spring(0.86f, 380f) }
                    },
                    label = "liveDockFace",
                ) { shown ->
                    when (shown) {
                        is Face.Answered -> AnsweredRow(shown, words)
                        is Face.Asks -> Asks(
                            shown, state, words,
                            onLater = { onLater(shown.card) },
                            onOpen = { onOpen(shown.card) },
                            onAnswer = { yes, edits ->
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                answered = Face.Answered(shown.card, yes)
                                onAnswer(shown.card, yes, edits)
                            },
                        )
                        is Face.Everything -> Everything(shown.cards, words, state::fold, saying, onOpen, onAsk, onStop, onDismiss)
                        is Face.Folded -> LiveRow(
                            shown.card, words, saying, onStop, onDismiss, onAsk,
                            others = shown.others,
                            onClick = {
                                when {
                                    shown.others > 0 -> state.unfold()
                                    shown.card.mood == IslandMood.NeedsYou -> onAsk(shown.card)
                                    else -> onOpen(shown.card)
                                }
                            },
                        )
                        null -> Unit
                    }
                }
            }
        }
    }
}

/** One thing in hand: its agent, what it is and how far along, and the one thing to do about it. */
@Composable
private fun LiveRow(
    card: IslandCard,
    words: IslandWords,
    saying: (IslandCard) -> String,
    onStop: (IslandCard) -> Unit,
    onDismiss: (IslandCard) -> Unit,
    onAsk: (IslandCard) -> Unit,
    others: Int = 0,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(LiveDockHeight)
            .clickable(onClickLabel = if (others > 0) words.open else null, role = Role.Button, onClick = onClick)
            .padding(start = 11.dp, end = 5.dp)
            .testTag("HermesIslandCard-${card.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CardAvatar(card, 36.dp) { saying(card) }
        Column(
            Modifier.weight(1f).padding(horizontal = 11.dp).semantics(mergeDescendants = true) { if (card.mood != IslandMood.Working) liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(card.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (card.mood.sign()) DrawnCheck(card.mood.tone(), 12.dp)
                // What an agent answered says more than that it is done.
                val line = if (card.mood == IslandMood.Working || card.mood == IslandMood.NeedsYou || card.detail.isBlank()) card.line else card.detail.lineSequence().first { it.isNotBlank() }
                AnimatedContent(
                    targetState = line,
                    transitionSpec = { (slideInVertically(tween(220, easing = HermesEasing)) { it / 2 } + fadeIn(tween(220))) togetherWith (slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(120))) },
                    label = "liveLine",
                ) { Text(it, style = MaterialTheme.typography.bodySmall, color = card.mood.tone(), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        if (others > 0) {
            Text(
                "+$others",
                modifier = Modifier.padding(horizontal = 6.dp),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface,
            )
        }
        when (card.mood) {
            IslandMood.Working -> {
                Clock(card.sinceMs)
                RoundIcon(R.drawable.ic_ui_stop, "${words.stop}: ${card.title}", "HermesIslandStop-${card.id}") { onStop(card) }
            }
            IslandMood.Done, IslandMood.Failed -> RoundIcon(R.drawable.ic_action_close, "${words.dismiss}: ${card.title}", "HermesIslandDismiss-${card.id}") { onDismiss(card) }
            IslandMood.NeedsYou -> Button(
                onClick = { onAsk(card) },
                modifier = Modifier.padding(end = 5.dp).height(38.dp).testTag("HermesIslandReview-${card.id}"),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) { Text(words.review, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        }
    }
}

/** Everything in hand, the most pressing first. */
@Composable
private fun Everything(
    cards: List<IslandCard>,
    words: IslandWords,
    onFold: () -> Unit,
    saying: (IslandCard) -> String,
    onOpen: (IslandCard) -> Unit,
    onAsk: (IslandCard) -> Unit,
    onStop: (IslandCard) -> Unit,
    onDismiss: (IslandCard) -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag("HermesIslandOpen")) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 5.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(words.inHand, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            RoundIcon(R.drawable.ic_ui_arrow_down, words.fold, "HermesIslandFold", onFold)
        }
        Column(Modifier.heightIn(max = LiveDockHeight * 5).verticalScroll(rememberScrollState()).padding(bottom = 6.dp)) {
            cards.forEach { card ->
                key(card.id) {
                    LiveRow(card, words, saying, onStop, onDismiss, onAsk) { if (card.mood == IslandMood.NeedsYou) onAsk(card) else onOpen(card) }
                }
            }
        }
    }
}

/** The question itself: a change with its parts to read and edit, or a step of an automation. */
@Composable
private fun Asks(face: Face.Asks, state: LiveDockState, words: IslandWords, onLater: () -> Unit, onOpen: () -> Unit, onAnswer: (Boolean, Map<String, String>) -> Unit) {
    val card = face.card
    val change = face.change
    Column(Modifier.fillMaxWidth()) {
        if (change != null) {
            ChangeQuestion(
                change = change, draft = state.draft(change), waitingAfter = face.after,
                onAccept = { edits -> onAnswer(true, edits) }, onReject = { onAnswer(false, emptyMap()) }, onLater = onLater,
                modifier = Modifier.weight(1f, fill = false),
            )
            TimeLeft(card.sinceMs, Modifier.padding(start = 28.dp, end = 28.dp, bottom = 8.dp))
        } else {
            ConfirmFrame(label = card.line, title = card.title, destructive = false, leading = { CardAvatar(card, 40.dp) }, onLater = onLater, modifier = Modifier.testTag("HermesIslandQuestion")) {
                if (card.detail.isNotBlank()) {
                    ConfirmParts(Modifier.weight(1f, fill = false)) { Text(card.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (card.answerable) {
                        ConfirmButton(words.reject, Modifier.weight(1f).testTag("HermesIslandReject")) { onAnswer(false, emptyMap()) }
                        ConfirmButton(words.accept, Modifier.weight(1f).testTag("HermesIslandAccept"), main = true) { onAnswer(true, emptyMap()) }
                    } else {
                        ConfirmButton(words.answer, Modifier.weight(1f).testTag("HermesIslandAnswer"), main = true, onClick = onOpen)
                    }
                }
            }
        }
    }
}

/** The answer, said back: a check that writes itself, or a plain "Rejected". */
@Composable
private fun AnsweredRow(face: Face.Answered, words: IslandWords) {
    val tone = if (face.yes) LocalHermesGlassTokens.current.success else LocalHermesGlassTokens.current.mutedText
    Row(Modifier.fillMaxWidth().height(LiveDockHeight).padding(horizontal = 11.dp).testTag("HermesIslandAnswered"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            if (face.yes) DrawnCheck(tone, 24.dp) else Icon(painterResource(R.drawable.ic_action_close), contentDescription = null, tint = tone, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 11.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(if (face.yes) words.accepted else words.rejected, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(face.card.title, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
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
private fun Clock(sinceMs: Long) {
    val now by produceState(System.currentTimeMillis(), sinceMs) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L - (value - sinceMs).coerceAtLeast(0) % 1_000L)
        }
    }
    Text(
        islandClock(now - sinceMs), color = LocalHermesGlassTokens.current.mutedText, maxLines = 1,
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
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

/** The last part of the time a question waits; once it runs out, it counts as refused. Before that, nothing hurries. */
@Composable
private fun TimeLeft(sinceMs: Long, modifier: Modifier) {
    val left by produceState(1f, sinceMs) {
        while (true) {
            value = ((ChangeApprovalCenter.TIMEOUT_MS - (System.currentTimeMillis() - sinceMs)) / HURRY_MS.toFloat()).coerceIn(0f, 1f)
            delay(1_000)
        }
    }
    if (left >= 1f) return
    val ground = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val tone = waitingTone().copy(alpha = 0.7f)
    Canvas(modifier.fillMaxWidth().height(2.dp)) {
        drawRoundRect(ground, cornerRadius = CornerRadius(size.height))
        drawRoundRect(tone, size = Size(size.width * left, size.height), cornerRadius = CornerRadius(size.height))
    }
}

@Composable
private fun RoundIcon(icon: Int, label: String, tag: String, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Box(
        Modifier.size(46.dp).clip(CircleShape).clickable(touch, indication = null, role = Role.Button, onClick = onClick).semantics { contentDescription = label }.testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.hermesPressScale(touch, pressedScale = 0.86f).size(20.dp))
    }
}
