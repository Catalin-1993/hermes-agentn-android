package com.mobilefork.hermesagent.island

import android.content.Context
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.browser.AgentBrowser
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.ui.i18n.IslandWords
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the agents are doing, gathered in one place for the island under the agent's picture and for its sign in the
 * status bar: the chat's turn, the changes that wait for the person, and the runs of the automations.
 * What ended while the person was elsewhere stays until they open or dismiss it.
 */
object Island {
    private const val PREFS = "hermes_island"
    private const val MAX_FINISHED = 6

    private val _cards = MutableStateFlow<List<IslandCard>>(emptyList())
    val cards: StateFlow<List<IslandCard>> = _cards.asStateFlow()

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    /** While the person talks live with the agent, its picture in the chat is the one that speaks; the island steps aside. */
    val talkingLive = MutableStateFlow(false)

    /** A conversation a notification asks to open. */
    val openRequests = MutableStateFlow<String?>(null)

    private val chat = MutableStateFlow<ChatTurnNews?>(null)
    private val runs = MutableStateFlow<List<IslandCard>>(emptyList())
    private val finished = MutableStateFlow<List<IslandCard>>(emptyList())
    /** Questions of an automation the person put off; they wait on its page. */
    private val putOff = MutableStateFlow<Set<String>>(emptySet())
    private var job: Job? = null

    fun words(context: Context) = IslandWords(AppSettingsStore(context).load().languageTag)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        _enabled.value = on
    }

    @Synchronized
    fun start(context: Context) {
        val app = context.applicationContext
        if (job?.isActive == true) return
        _enabled.value = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
        ChangeApprovalCenter.load(app)
        val browserAsks = AgentBrowser.state.map { state -> state.request?.let { it to System.currentTimeMillis() } }.distinctUntilChanged { a, b -> a?.first == b?.first }
        val ended = combine(finished, putOff) { cards, off -> cards to off }
        job = CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            launch { followRuns(app) }
            combine(chat, ChangeApprovalCenter.pending, runs, browserAsks, ended) { turn, changes, running, browser, (over, off) ->
                val words = words(app)
                arrangeCards(
                    changes.map { change ->
                        approvalCard(change, words, turn?.agentId ?: AgentProfile.MAIN_ID)
                    } + listOfNotNull(turn?.card(), browser?.let { (reason, since) -> browserCard(reason, since, turn, words) }) +
                        running.filterNot { it.mood == IslandMood.NeedsYou && it.id in off } + over,
                )
            }.collect { _cards.value = it }
        }
    }

    private suspend fun followRuns(app: Context) {
        val store = Automations.store(app)
        var active = emptySet<String>()
        store.revision.collect {
            val words = words(app)
            val now = store.activeRuns().mapNotNull { store.run(it.id) }
            val ids = now.map { it.id }.toSet()
            (active - ids).forEach { id -> store.run(id)?.let { runCard(it, words) }?.takeIf { !it.live }?.let(::finish) }
            active = ids
            runs.value = now.mapNotNull { runCard(it, words) }
        }
    }

    /** The chat's turn as it goes; null once nothing is being answered. */
    fun chatWorks(news: ChatTurnNews?) {
        chat.value = news
        ChangeApprovalCenter.turnConversation = news?.conversationId.orEmpty()
        if (news != null) dismiss("chat-${news.conversationId}")
    }

    /** The chat's turn is over: with its reply, or with an error. */
    fun chatEnded(context: Context, news: ChatTurnNews, failed: Boolean, detail: String) {
        val words = words(context)
        chat.value = null
        ChangeApprovalCenter.turnConversation = ""
        finish(
            news.card().copy(
                mood = if (failed) IslandMood.Failed else IslandMood.Done, line = if (failed) words.failed else words.done,
                detail = detail, handle = null, sinceMs = System.currentTimeMillis(), writing = false,
            ),
        )
    }

    private fun finish(card: IslandCard) = finished.update { old -> (listOf(card) + old.filterNot { it.id == card.id }).take(MAX_FINISHED) }

    fun dismiss(cardId: String) = finished.update { old -> old.filterNot { it.id == cardId } }

    /** An automation's question waits on its own page from now on. */
    fun putOff(cardId: String) = putOff.update { it + cardId }

    /** An answer given outside the conversation, on the notification. It never lets money go. */
    fun answer(context: Context, handle: IslandHandle, yes: Boolean) {
        when (handle) {
            is IslandHandle.Change -> if (yes) ChangeApprovalCenter.accept(handle.changeId) else ChangeApprovalCenter.reject(handle.changeId)
            // A step answered elsewhere a moment ago refuses a second answer; there is nothing to say about it.
            is IslandHandle.RunStep -> runCatching { Automations.reply(context, handle.runId, handle.nodeId, approved = yes) }
            else -> Unit
        }
    }

    @androidx.annotation.VisibleForTesting
    internal fun reset() {
        job?.cancel()
        job = null
        chat.value = null
        ChangeApprovalCenter.turnConversation = ""
        runs.value = emptyList()
        finished.value = emptyList()
        putOff.value = emptySet()
        _cards.value = emptyList()
        openRequests.value = null
        talkingLive.value = false
    }
}
