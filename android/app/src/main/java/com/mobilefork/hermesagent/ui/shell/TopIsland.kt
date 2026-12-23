package com.mobilefork.hermesagent.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobilefork.hermesagent.R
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
import com.mobilefork.hermesagent.ui.chat.ChatViewModel
import com.mobilefork.hermesagent.ui.chat.rememberReducedMotion
import com.mobilefork.hermesagent.ui.i18n.IslandWords
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesFloatingSurface
import com.mobilefork.hermesagent.ui.theme.hermesPressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val PageTop = 4.dp
private val PageHeight = 48.dp
private val PageMaxWidth = 400.dp

/** How far the capsule goes behind the agent's picture. */
internal val BehindPicture = 7.dp

/** The round button at each end of the header and the air next to it. */
private val BesidePicture = 52.dp

/** What the pages leave free for it while it stands. */
internal val TopIslandRoom = PageTop + PageHeight + 4.dp

/** How long good news is shown. */
private const val DONE_MS = 4_500L

/** What is said now: [own] is the work of the conversation on screen, [others] how much more there is to say. */
@Immutable
internal data class IslandNews(val card: IslandCard, val own: Boolean = false, val others: Int = 0)

/**
 * What the island says, and where. In the chat it is behind the agent's picture and under it, drawn by the chat
 * itself; on the pages without a picture it is at their top, and they move down under it.
 */
@Stable
internal class TopIslandState {
    var news by mutableStateOf<IslandNews?>(null)
        internal set
    /** The chat is the page on screen. */
    var inChat by mutableStateOf(false)
        internal set
    /** A group says in its own line who writes. */
    var group by mutableStateOf(false)
    internal var words by mutableStateOf(IslandWords("en"))
    internal var onOpen: (IslandCard) -> Unit = {}
    internal val onDismiss: (IslandCard) -> Unit = { Island.dismiss(it.id) }
    private val room = Animatable(0f)
    internal val dropped: Dp get() = TopIslandRoom * room.value

    internal suspend fun follow(stands: Boolean, still: Boolean) =
        room.animateTo(if (stands) 1f else 0f, if (still) snap() else spring(dampingRatio = 0.9f, stiffness = 320f))
}

/** Moves a page down under the island, followed while laying out, without recomposing the page. */
internal fun Modifier.underTopIsland(state: TopIslandState): Modifier = layout { measurable, constraints ->
    val room = if (state.inChat) 0 else state.dropped.roundToPx().coerceAtLeast(0)
    val height = (constraints.maxHeight - room).coerceAtLeast(0)
    val page = measurable.measure(constraints.copy(minHeight = minOf(constraints.minHeight, height), maxHeight = height))
    layout(page.width, page.height + room) { page.place(0, room) }
}

internal val LocalTopIsland = staticCompositionLocalOf<TopIslandState?> { null }

/** What the island says first: a question, then news in passing, then what went wrong, then the work. */
internal fun islandLead(cards: List<IslandCard>): IslandCard? = cards.minByOrNull {
    when (it.mood) {
        IslandMood.NeedsYou -> 0
        IslandMood.Done -> 1
        IslandMood.Failed -> 2
        IslandMood.Working -> 3
    }
}

/** The island with the app behind it: what it opens and stops. Apart from the shell, so news redraws only the island. */
@Composable
internal fun BoxScope.TopIslandHost(
    state: TopIslandState,
    chat: ChatViewModel,
    languageTag: String,
    /** Whether the chat is the page on screen, and which automation is: neither needs its own news again. */
    chatOnScreen: Boolean,
    automationOnScreen: String?,
    /** A call, the agent's own page or a full-screen mode: only a question comes there. */
    quiet: Boolean,
    /** False on the approvals page, which asks by itself. */
    mayAsk: Boolean,
    /** Something of the app lies over the page: the side menu. */
    covered: Boolean,
    onOpen: (IslandTarget) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val cards by Island.cards.collectAsState()
    val worksShown by Island.enabled.collectAsState()
    val talking by Island.talkingLive.collectAsState()
    val conversation by remember(chat) { chat.uiState.map { it.activeConversationId }.distinctUntilChanged() }
        .collectAsState(chat.uiState.value.activeConversationId)
    val words = remember(languageTag) { IslandWords(languageTag) }
    fun onScreen(card: IslandCard): Boolean = when (val target = card.target) {
        // The chat on screen asks and tells by itself.
        is IslandTarget.Chat -> chatOnScreen && target.conversationId == conversation
        is IslandTarget.Automation -> (card.mood == IslandMood.NeedsYou && chatOnScreen) || (automationOnScreen != null && automationOnScreen ==
            if (target.routine) AutomationTarget.routine(target.ownerId) else AutomationTarget.workflow(target.ownerId))
        IslandTarget.Approval -> chatOnScreen
    }
    val shown = if (covered) emptyList() else cards.filter { card ->
        !onScreen(card) && if (card.mood == IslandMood.NeedsYou) mayAsk || card.handle !is IslandHandle.Change
        else worksShown && !quiet && !(talking && chatOnScreen)
    }
    // Under its picture the agent says what it does in this very conversation.
    val own = cards.firstOrNull { it.handle == IslandHandle.ChatTurn && onScreen(it) }?.takeIf { worksShown && !talking && !covered && !state.group }?.let { turn ->
        if (cards.any { it.mood == IslandMood.NeedsYou && onScreen(it) }) turn.copy(mood = IslandMood.NeedsYou, line = words.asks) else turn
    }
    val lead = islandLead(shown)?.takeIf { own == null || it.mood != IslandMood.Working }
    val news = when {
        lead != null -> IslandNews(lead, others = shown.size - 1)
        own != null -> IslandNews(own, own = true, others = shown.size)
        else -> null
    }
    // An ending seen on its own page is not news any more.
    val seen = cards.filter { !it.live && onScreen(it) }.map { it.id }
    LaunchedEffect(seen) { seen.forEach(Island::dismiss) }
    val open by rememberUpdatedState { card: IslandCard ->
        Island.dismiss(card.id)
        onOpen(if (card.mood == IslandMood.NeedsYou && card.target is IslandTarget.Automation) IslandTarget.Approval else card.target)
    }
    SideEffect {
        state.inChat = chatOnScreen
        state.news = news
        state.words = words
        state.onOpen = { open(it) }
    }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(news?.card?.id, news?.card?.mood) {
        when (news?.card?.mood) {
            IslandMood.NeedsYou -> haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            IslandMood.Done -> { delay(DONE_MS); Island.dismiss(news.card.id) }
            else -> Unit
        }
    }
    val still = rememberReducedMotion()
    val stands = news != null && !chatOnScreen
    LaunchedEffect(stands) { state.follow(stands, still) }
    val top = with(LocalDensity.current) { WindowInsets.statusBars.union(WindowInsets.displayCutout).getTop(this).toDp() }
    Capsule(
        news = news.takeIf { stands }, state = state, still = still, onOpen = { state.onOpen(it.card) },
        modifier = Modifier.align(Alignment.TopCenter).padding(start = 16.dp, end = 16.dp, top = top + PageTop).widthIn(max = PageMaxWidth),
    ) { said ->
        PageWords(said, words) {
            when (val handle = said.card.handle) {
                IslandHandle.ChatTurn -> chat.stopCurrentTask()
                is IslandHandle.Run -> scope.launch(Dispatchers.IO) { Automations.cancel(context, handle.runId) }
                else -> Unit
            }
        }
    }
}

/**
 * The island of the chat: the agent's name and what it does, on a capsule that goes behind its picture. It takes
 * no room, the conversation runs under it. [pictureHeight] is where the picture ends; [onOwn] opens who it is.
 */
@Composable
internal fun ChatIsland(pictureHeight: Dp, agentName: String, onOwn: (() -> Unit)?, modifier: Modifier = Modifier) {
    val state = LocalTopIsland.current ?: return
    Capsule(
        news = state.news.takeIf { state.inChat }, state = state, still = rememberReducedMotion(),
        onOpen = { if (it.own) onOwn?.invoke() else state.onOpen(it.card) },
        modifier = modifier.layout { measurable, constraints ->
            // Never as wide as the header: the round buttons beside the picture stay free.
            val widest = (constraints.maxWidth - 2 * BesidePicture.roundToPx()).coerceAtLeast(0)
            val capsule = measurable.measure(Constraints(maxWidth = widest))
            layout(capsule.width, 0) { capsule.place(0, (pictureHeight - BehindPicture).roundToPx()) }
        },
    ) { said -> ChatWords(said, if (said.own) agentName else said.card.title, state.words, top = BehindPicture + 2.dp) }
}

/** The same in a group, whose names and count are under its picture: a line of its own beneath them. */
@Composable
internal fun GroupIsland() {
    val state = LocalTopIsland.current ?: return
    Box(Modifier.fillMaxWidth().animateContentSize(), contentAlignment = Alignment.TopCenter) {
        Capsule(
            news = state.news.takeIf { state.inChat }, state = state, still = rememberReducedMotion(), onOpen = { state.onOpen(it.card) },
            modifier = Modifier.padding(vertical = 6.dp),
        ) { said -> ChatWords(said, said.card.title, state.words, top = 6.dp) }
    }
}

/** The capsule, on the surface of the theme in use like the round buttons beside it, as wide as what it says. */
@Composable
private fun Capsule(
    news: IslandNews?,
    state: TopIslandState,
    still: Boolean,
    onOpen: (IslandNews) -> Unit,
    modifier: Modifier,
    content: @Composable (IslandNews) -> Unit,
) {
    // What was last shown stays while the island leaves, so it never empties on its way out.
    var last by remember { mutableStateOf(news) }
    if (news != null) last = news
    val seen = animateFloatAsState(if (news != null) 1f else 0f, if (still) snap() else spring(0.82f, 340f), label = "islandSeen")
    val gone by remember { derivedStateOf { seen.value < 0.01f } }
    val said = last ?: return
    if (gone && news == null) return

    val card = said.card
    val shape = RoundedCornerShape(20.dp)
    val touch = remember { MutableInteractionSource() }
    val flick = with(LocalDensity.current) { 14.dp.toPx() }
    var pulled by remember { mutableFloatStateOf(0f) }
    AnimatedContent(
        targetState = said,
        contentKey = { listOf(it.card.id, it.card.mood, it.card.line, it.others) },
        transitionSpec = {
            fadeIn(tween(200, delayMillis = 90)) togetherWith fadeOut(tween(100)) using
                SizeTransform(clip = false) { _, _ -> if (still) snap() else spring(dampingRatio = 0.85f, stiffness = 340f) }
        },
        contentAlignment = Alignment.Center,
        label = "islandWords",
        modifier = modifier
            .graphicsLayer {
                // It comes out from behind the picture, or from the top edge, and goes back there.
                val s = seen.value
                alpha = (s * 2f).coerceIn(0f, 1f)
                scaleX = 0.5f + 0.5f * s
                scaleY = 0.5f + 0.5f * s
                translationY = (s - 1f) * 18.dp.toPx()
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
            .hermesPressScale(touch, pressedScale = 0.97f)
            // Solid: the conversation runs under it.
            .hermesFloatingSurface(shape, shadowRadius = 14.dp)
            .clip(shape)
            .clickable(touch, indication = null, role = Role.Button) { onOpen(said) }
            .draggable(
                rememberDraggableState { pulled += it }, Orientation.Vertical,
                enabled = !card.live,
                onDragStarted = { pulled = 0f },
                onDragStopped = { velocity -> if (pulled < -flick || velocity < -900f) state.onDismiss(card) },
            )
            .semantics {
                if (!card.live) customActions = listOf(CustomAccessibilityAction(state.words.dismiss) { state.onDismiss(card); true })
            }
            .testTag("HermesIsland"),
    ) { content(it) }
}

internal val NameStyle = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
internal val StatusStyle = TextStyle(fontSize = 13.sp, lineHeight = 17.sp)

/** Under the picture: the name, and what it does, in the middle. */
@Composable
internal fun ChatWords(said: IslandNews, name: String, words: IslandWords, top: Dp) = Column(
    Modifier.widthIn(min = 88.dp).padding(start = 16.dp, end = 16.dp, top = top, bottom = 7.dp)
        .semantics(mergeDescendants = true) { if (said.card.mood != IslandMood.Working) liveRegion = LiveRegionMode.Polite },
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(name, style = NameStyle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Status(said, words)
}

@Composable
private fun Status(said: IslandNews, words: IslandWords, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    val muted = LocalHermesGlassTokens.current.mutedText
    Text(
        islandStatus(said, words, moodColor(said.card.mood)), style = StatusStyle, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false),
    )
    if (said.others > 0) Text("+${said.others}", style = StatusStyle.copy(fontWeight = FontWeight.Medium), color = muted, modifier = Modifier.padding(start = 8.dp).testTag("HermesIslandMore"))
}

/** At the top of a page without a picture: whose news it is, the same two lines, and at the end the time and Stop. */
@Composable
private fun PageWords(said: IslandNews, words: IslandWords, onStop: () -> Unit) {
    val card = said.card
    val works = card.mood == IslandMood.Working
    Row(
        Modifier.heightIn(min = PageHeight).padding(start = 10.dp, end = if (works && card.handle != null) 0.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CardAvatar(card)
        Column(
            Modifier.weight(1f, fill = false).padding(start = 10.dp, top = 6.dp, bottom = 6.dp)
                .semantics(mergeDescendants = true) { if (!works) liveRegion = LiveRegionMode.Polite },
        ) {
            Text(card.title, style = NameStyle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Status(said, words)
        }
        if (works) Clock(card.sinceMs)
        if (works && card.handle != null) StopButton("${words.stop}: ${card.title}", card.id, onStop)
    }
}

/** What happens, in a few words; what matters most of it in the colour of its mood. */
internal fun islandStatus(said: IslandNews, words: IslandWords, tone: Color) = buildAnnotatedString {
    val card = said.card
    val (first, rest) = when (card.mood) {
        IslandMood.Working -> card.line to ""
        IslandMood.Done -> words.done to card.detail
        IslandMood.Failed -> card.detail.ifBlank { words.failed } to ""
        IslandMood.NeedsYou -> (if (said.own) card.line else words.waitsInChat) to ""
    }
    if (card.mood == IslandMood.Working) append(first) else withStyle(SpanStyle(color = tone, fontWeight = FontWeight.Medium)) { append(first) }
    val more = rest.replace(Regex("\\s+"), " ").trim()
    if (more.isNotEmpty()) append(" · $more")
}

@Composable
private fun moodColor(mood: IslandMood): Color = when (mood) {
    IslandMood.NeedsYou -> waitingTone()
    IslandMood.Failed -> MaterialTheme.colorScheme.error
    IslandMood.Done -> LocalHermesGlassTokens.current.success
    IslandMood.Working -> LocalHermesGlassTokens.current.mutedText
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
        islandClock(now - sinceMs), color = LocalHermesGlassTokens.current.mutedText, maxLines = 1, modifier = Modifier.padding(start = 12.dp),
        style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
    )
}

@Composable
private fun CardAvatar(card: IslandCard) {
    val context = LocalContext.current
    val revision by AgentStore.revision.collectAsState()
    val agent: AgentProfile = remember(card.agentId, revision) { AgentStore(context).get(card.agentId) }
    AnimatedAgentAvatar(
        agent = agent,
        presence = when {
            card.mood == IslandMood.NeedsYou -> AgentPresence.Waiting
            card.writing -> AgentPresence.Writing
            card.task != AgentTask.General -> AgentPresence.Working
            else -> AgentPresence.Thinking
        },
        size = 28.dp,
        task = card.task,
    )
}

/** The only button, and only on the pages: the chat has its own Stop by the message box. */
@Composable
private fun StopButton(label: String, cardId: String, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Box(
        Modifier.size(width = 48.dp, height = PageHeight).clickable(touch, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }.testTag("HermesIslandStop-$cardId"),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(28.dp).hermesPressScale(touch, pressedScale = 0.88f).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_ui_stop), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(12.dp))
        }
    }
}
