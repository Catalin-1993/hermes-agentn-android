package com.mobilefork.hermesagent.ui.chat

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mobilefork.hermesagent.api.ChatCompletionRequest
import com.mobilefork.hermesagent.api.ChatContentPart
import com.mobilefork.hermesagent.api.ChatMessage
import com.mobilefork.hermesagent.api.HermesApiClient
import com.mobilefork.hermesagent.api.HermesEndpointUrl
import com.mobilefork.hermesagent.api.HermesSseClient
import com.mobilefork.hermesagent.api.HermesToolActivity
import com.mobilefork.hermesagent.backend.BackendKind
import com.mobilefork.hermesagent.backend.HermesRuntimeManager
import com.mobilefork.hermesagent.backend.LocalBackendStatus
import com.mobilefork.hermesagent.backend.OnDeviceBackendManager
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.AppSettings
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.data.ConversationStore
import com.mobilefork.hermesagent.data.HermesNetworkPolicy
import com.mobilefork.hermesagent.data.McpPromptCacheResendPolicy
import com.mobilefork.hermesagent.data.McpSettingsStore
import com.mobilefork.hermesagent.data.ProviderPresets
import com.mobilefork.hermesagent.data.SecureSecretsStore
import com.mobilefork.hermesagent.data.StoredConversation
import com.mobilefork.hermesagent.data.StoredConversationAttachment
import com.mobilefork.hermesagent.data.StoredConversationMessage
import com.mobilefork.hermesagent.data.effectiveSettings
import com.mobilefork.hermesagent.device.AutomationPublicationGate
import com.mobilefork.hermesagent.island.ChatTurnNews
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.island.Island
import com.mobilefork.hermesagent.models.LocalModelRuntimeSelectionAuthority
import com.mobilefork.hermesagent.privacy.RemoteProcessingConsentStore
import com.mobilefork.hermesagent.ui.chat.rich.RICH_BLOCKS_PROMPT
import com.mobilefork.hermesagent.ui.chat.rich.textWithoutRichBlocks
import com.mobilefork.hermesagent.ui.i18n.AppLanguage
import com.mobilefork.hermesagent.ui.i18n.chatStringsFor
import com.mobilefork.hermesagent.ui.i18n.hermesStringsFor
import com.mobilefork.hermesagent.ui.i18n.shellStringsFor
import com.mobilefork.hermesagent.ui.i18n.toolStreamInterrupted
import java.io.File
import java.io.InterruptedIOException
import java.net.URI
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.Call
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import org.json.JSONArray
import org.json.JSONObject

private val DIRECT_OPENAI_COMPATIBLE_PROVIDERS = setOf(
    "openrouter",
    "openai",
    "codex",
    "gemini",
    "alibaba",
    "alibaba-coding-plan",
    "qwen-oauth",
    "deepseek",
    "moonshot",
    "zai",
    "zai-coding-plan",
    "bigmodel",
    "xai",
    "xai-oauth",
    "nous",
    "bigmodel",
    "groq",
    "mistral",
    "perplexity",
    "cerebras",
    "together",
    "fireworks",
    "deepinfra",
    com.mobilefork.hermesagent.freemodels.FreeModels.PROVIDER,
)
internal val RESPONSES_API_PROVIDERS = setOf("openai", "codex")
private const val STREAM_PERSIST_INTERVAL_MS = 400L

/** How often the island hears of a turn in progress. */
private const val ISLAND_PACE_MS = 300L

/** How long the judge may take before a turn counts as the last one. */
private const val GOAL_GAP_MS = 20_000L
private const val AGENT_SENDER_KIND = "agent"

/**
 * Linearizes ownership of one chat request without holding the lock across model or network work.
 * Every persistence/UI mutation belonging to a send must enter through [mutateIfActive] or
 * [finishIfActive]. Stop retires ownership under the same lock, waits operation cleanup outside
 * that mutation gate, then terminalizes before releasing replacement admission.
 */
internal class ChatSendRequestCoordinator(
    private val nativeUnwindTimeoutMs: Long = DEFAULT_NATIVE_UNWIND_TIMEOUT_MS,
) {
    internal class Request internal constructor(
        val generation: Long,
        val sessionId: String,
        val assistantMessageId: String,
    ) {
        internal var cancelJob: (() -> Unit)? = null
        internal var cancelNetwork: (() -> Unit)? = null
        internal var awaitNativeUnwind: ((Long) -> Boolean)? = null
        internal var streamBuffer: StringBuilder? = null
        internal var lastStreamPersistMs: Long = 0L
    }

    private val lock = Any()
    private var nextGeneration = 0L
    private var activeRequest: Request? = null
    private var retirementLatch: CountDownLatch? = null

    fun begin(
        sessionId: String,
        assistantMessageId: String,
        onBegin: (Request) -> Unit,
    ): Request? {
        while (true) {
            var waitForRetirement: CountDownLatch? = null
            var admitted: Request? = null
            val decided = synchronized(lock) {
                val retiring = retirementLatch
                if (retiring != null) {
                    waitForRetirement = retiring
                    false
                } else if (activeRequest != null) {
                    true
                } else {
                    val request = Request(
                        generation = ++nextGeneration,
                        sessionId = sessionId,
                        assistantMessageId = assistantMessageId,
                    )
                    activeRequest = request
                    try {
                        onBegin(request)
                        admitted = request
                        true
                    } catch (error: Throwable) {
                        activeRequest = null
                        throw error
                    }
                }
            }
            if (decided) return admitted
            checkNotNull(waitForRetirement).await()
        }
    }

    fun isActive(request: Request): Boolean = synchronized(lock) {
        activeRequest === request
    }

    fun mutateIfActive(request: Request, mutation: (Request) -> Unit): Boolean = synchronized(lock) {
        if (activeRequest !== request) return@synchronized false
        mutation(request)
        true
    }

    fun finishIfActive(request: Request, mutation: (Request) -> Boolean): Boolean = synchronized(lock) {
        if (activeRequest !== request) return@synchronized false
        if (!mutation(request)) return@synchronized false
        activeRequest = null
        request.cancelNetwork = null
        request.awaitNativeUnwind = null
        true
    }

    fun attachJob(request: Request, cancel: () -> Unit): Boolean = synchronized(lock) {
        if (activeRequest !== request) return@synchronized false
        request.cancelJob = cancel
        true
    }

    fun attachNetwork(request: Request, cancel: () -> Unit): Boolean =
        attachNetwork(request, cancel, awaitNativeUnwind = null)

    fun attachNetwork(
        request: Request,
        cancel: () -> Unit,
        awaitNativeUnwind: ((Long) -> Boolean)?,
    ): Boolean = synchronized(lock) {
        if (activeRequest !== request) return@synchronized false
        request.cancelNetwork = cancel
        request.awaitNativeUnwind = awaitNativeUnwind
        true
    }

    /**
     * A request-owned publication token. The publication itself must remain a short durable/UI
     * commit: execution and callback waits belong outside this coordinator lock. Lock order is
     * request ownership first, then any short per-store transaction lock used by [publication].
     */
    fun publicationGate(request: Request): AutomationPublicationGate = AutomationPublicationGate { publication ->
        mutateIfActive(request) { publication() }
    }

    /** Linearize a prepared native/direct operation's start with Stop/navigation ownership. */
    fun claimWorkStartIfActive(request: Request, claimStart: () -> Boolean): Boolean = synchronized(lock) {
        if (activeRequest !== request) return@synchronized false
        claimStart()
    }

    /**
     * Retire and cancel the current request before another request can begin. Slow operation
     * unwind runs outside the mutation lock while a retirement latch prevents B admission. This
     * lets rejected late callbacks observe retired ownership instead of deadlocking behind Stop.
     */
    fun stopActive(onStop: (Request) -> Unit): Request? = retireCurrent(onStop)

    /**
     * Retire work when the owning ViewModel is destroyed. [onRetire] runs as part of the same
     * ownership transition. Request-local transports and the coroutine job are cancelled first,
     * then callers persist a nonblank lifecycle terminal before replacement admission is released.
     * Unlike [stopActive], this does not imply a user-requested Stop status.
     */
    fun retireActive(onRetire: (Request) -> Unit): Request? = retireCurrent(onRetire)

    /** Retire an unexpectedly completed job only if it still owns the active send. */
    fun jobCompleted(request: Request, onUnexpectedCompletion: (Request) -> Unit): Boolean = synchronized(lock) {
        request.cancelJob = null
        request.cancelNetwork = null
        request.awaitNativeUnwind = null
        if (activeRequest !== request) return@synchronized false
        activeRequest = null
        onUnexpectedCompletion(request)
        true
    }

    private fun cancelOwnedWorkBeforeTerminal(
        cancelNetwork: (() -> Unit)?,
        cancelJob: (() -> Unit)?,
        awaitNativeUnwind: ((Long) -> Boolean)?,
    ) {
        var failure: Throwable? = null
        fun capture(block: () -> Unit) {
            try {
                block()
            } catch (error: Throwable) {
                val first = failure
                if (first == null) failure = error else if (first !== error) first.addSuppressed(error)
            }
        }

        // The sticky request-local token is published first and must not wait on a native
        // publication lock. Cancelling the coroutine then interrupts runInterruptible so the
        // exact operation worker can finish its owned process/callback cleanup.
        cancelNetwork?.let { capture(it) }
        cancelJob?.let { capture(it) }
        awaitNativeUnwind?.let { await ->
            capture {
                check(await(nativeUnwindTimeoutMs)) {
                    "Native request cleanup could not be verified within ${nativeUnwindTimeoutMs}ms; " +
                        "the native operation lane is fail-closed until the app is restarted."
                }
            }
        }
        failure?.let { throw it }
    }

    private data class Retirement(
        val request: Request,
        val cancelNetwork: (() -> Unit)?,
        val cancelJob: (() -> Unit)?,
        val awaitNativeUnwind: ((Long) -> Boolean)?,
        val latch: CountDownLatch,
    )

    private fun retireCurrent(onTerminal: (Request) -> Unit): Request? {
        val retirement = synchronized(lock) {
            val request = activeRequest ?: return@synchronized null
            activeRequest = null
            request.streamBuffer = null
            val latch = CountDownLatch(1)
            check(retirementLatch == null) { "A chat request retirement is already in progress" }
            retirementLatch = latch
            Retirement(
                request = request,
                cancelNetwork = request.cancelNetwork.also { request.cancelNetwork = null },
                cancelJob = request.cancelJob.also { request.cancelJob = null },
                awaitNativeUnwind = request.awaitNativeUnwind.also { request.awaitNativeUnwind = null },
                latch = latch,
            )
        } ?: return null

        var failure = runCatching {
            cancelOwnedWorkBeforeTerminal(
                retirement.cancelNetwork,
                retirement.cancelJob,
                retirement.awaitNativeUnwind,
            )
        }.exceptionOrNull()
        val terminalFailure = runCatching {
            synchronized(lock) {
                onTerminal(retirement.request)
            }
        }.exceptionOrNull()
        val cancellationFailure = failure
        if (cancellationFailure == null) {
            failure = terminalFailure
        } else if (terminalFailure != null && terminalFailure !== cancellationFailure) {
            cancellationFailure.addSuppressed(terminalFailure)
        }
        synchronized(lock) {
            if (retirementLatch === retirement.latch) retirementLatch = null
            retirement.latch.countDown()
        }
        failure?.let { throw it }
        return retirement.request
    }

    private companion object {
        const val DEFAULT_NATIVE_UNWIND_TIMEOUT_MS = 10_000L
    }
}

/**
 * Prevents the asynchronous initial store read from publishing a snapshot after a user action has
 * already established newer UI state. The check and publication share one lock, so initialization
 * either wins completely before the mutation or is rejected completely after it.
 */
internal class ChatInitializationGuard {
    private val lock = Any()
    private var generation = 0L

    fun capture(): Long = synchronized(lock) { generation }

    fun invalidate() = synchronized(lock) {
        generation += 1L
    }

    fun applyIfCurrent(capturedGeneration: Long, publish: () -> Unit): Boolean = synchronized(lock) {
        if (generation != capturedGeneration) return@synchronized false
        publish()
        true
    }
}

/**
 * Tracks one request's exact OkHttp calls through response-body close, not merely until a
 * synchronous [Call.execute] returns response headers. OkHttp's dispatcher removes a synchronous
 * call at that earlier boundary, so dispatcher cancellation alone cannot reliably stop a body
 * which is still being streamed.
 */
internal class RequestOwnedHttpTransport(
    baseClient: OkHttpClient = OkHttpClient.Builder().build(),
    private val cancellationMessage: String = "Chat fallback stopped before network dispatch",
) {
    private val calls = RequestOwnedCallRegistry(cancellationMessage)

    val client: OkHttpClient = baseClient.newBuilder().let { builder ->
        // OkHttpClient.newBuilder() shares the base Dispatcher by default. Request ownership must
        // be enforced here, even when a caller supplies a shared base client, so cancelling this
        // transport can never reach another request's queued or running calls.
        builder.dispatcher(Dispatcher())
        builder.interceptors().add(0, Interceptor(calls::intercept))
        builder.build()
    }

    fun cancel() {
        calls.cancelAll()
        // Also reaches asynchronous calls which are still queued and have not entered the
        // tracking interceptor yet. This dispatcher belongs only to this request transport.
        client.dispatcher.cancelAll()
    }

    internal fun activeCallCountForTest(): Int = calls.activeCallCount()
}

private class RequestOwnedCallRegistry(
    private val cancellationMessage: String,
) {
    private val lock = Any()
    private var cancellationRequested = false
    private val activeCalls = mutableSetOf<Call>()

    fun intercept(chain: Interceptor.Chain): Response {
        val call = chain.call()
        synchronized(lock) {
            if (cancellationRequested) {
                call.cancel()
                throw InterruptedIOException(cancellationMessage)
            }
            activeCalls += call
        }
        val response = try {
            chain.proceed(chain.request())
        } catch (error: Throwable) {
            forget(call)
            throw error
        }
        val body = response.body
        if (body == null) {
            forget(call)
            return response
        }
        return response.newBuilder()
            .body(RequestOwnedResponseBody(body) { forget(call) })
            .build()
    }

    fun cancelAll() {
        val snapshot = synchronized(lock) {
            cancellationRequested = true
            activeCalls.toList()
        }
        snapshot.forEach(Call::cancel)
    }

    fun activeCallCount(): Int = synchronized(lock) { activeCalls.size }

    private fun forget(call: Call) = synchronized(lock) {
        activeCalls -= call
        Unit
    }
}

private class RequestOwnedResponseBody(
    private val delegate: ResponseBody,
    onFinished: () -> Unit,
) : ResponseBody() {
    private val finished = AtomicBoolean(false)
    private val trackedSource: BufferedSource = object : ForwardingSource(delegate.source()) {
        private fun finishOnce() {
            if (finished.compareAndSet(false, true)) onFinished()
        }

        override fun read(sink: Buffer, byteCount: Long): Long {
            return try {
                super.read(sink, byteCount).also { if (it == -1L) finishOnce() }
            } catch (error: Throwable) {
                finishOnce()
                throw error
            }
        }

        override fun close() {
            try {
                super.close()
            } finally {
                finishOnce()
            }
        }
    }.buffer()

    override fun contentType(): MediaType? = delegate.contentType()

    override fun contentLength(): Long = delegate.contentLength()

    override fun source(): BufferedSource = trackedSource
}

internal fun mergeInitialChatState(loaded: ChatUiState, current: ChatUiState): ChatUiState {
    return loaded.copy(
        input = current.input,
        attachments = current.attachments,
        isSending = current.isSending,
        isListening = current.isListening,
        isShowingHistory = current.isShowingHistory,
        showIntermediateSteps = current.showIntermediateSteps,
        status = if (current.status == "Loading…") loaded.status else current.status,
        error = current.error,
    )
}

internal data class AssistantCompletionResolution(
    val content: String,
    val hasAssistantContent: Boolean,
)

internal fun resolveAssistantCompletion(
    streamedContent: String,
    localizedFailureMessage: String,
): AssistantCompletionResolution {
    require(localizedFailureMessage.isNotBlank()) { "Assistant failure terminal must not be blank" }
    return if (streamedContent.isNotBlank()) {
        AssistantCompletionResolution(content = streamedContent, hasAssistantContent = true)
    } else {
        AssistantCompletionResolution(content = localizedFailureMessage, hasAssistantContent = false)
    }
}

internal fun usesDirectOpenAiCompatibleTransport(providerId: String): Boolean {
    // The OpenAI Codex OAuth runtime uses its Responses transport and ChatGPT Web
    // uses the /conversation protocol inside the embedded Python runtime. Neither
    // token may be sent to a fabricated <base>/v1/chat/completions endpoint.
    return providerId.trim().lowercase() in DIRECT_OPENAI_COMPATIBLE_PROVIDERS
}

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val conversationStore = ConversationStore(application)
    private val agentStore = AgentStore(application)
    private class GroupRun {
        @Volatile var cancelled: Boolean = false
    }

    private val activeGroupRun = AtomicReference<GroupRun?>(null)

    /** A base URL per member, so tests can run real turns against a local server. */
    @androidx.annotation.VisibleForTesting
    internal var groupEndpointForTest: ((AgentProfile) -> String?)? = null
    private val remoteConsent = RemoteChatConsentCoordinator(application)
    val remoteConsentTarget = remoteConsent.target
    private val _uiState = MutableStateFlow(
        ChatUiState(
            activeConversationId = "",
            activeConversationTitle = "Chat",
            status = "Loading…",
        ),
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    // Research and the thinking level apply to every message until the person changes them.
    private val optionsPreferences = application.getSharedPreferences("brain_chat_options", android.content.Context.MODE_PRIVATE)
    private val _options = MutableStateFlow(
        ChatOptions(
            research = optionsPreferences.getBoolean("research", false),
            thinkingLevel = optionsPreferences.getInt("thinking", 0).coerceIn(0, THINKING_LEVELS - 1),
        ),
    )
    val options: StateFlow<ChatOptions> = _options.asStateFlow()

    fun setResearch(on: Boolean) {
        _options.update { it.copy(research = on) }
        optionsPreferences.edit().putBoolean("research", on).apply()
    }

    // Work until done: the agent keeps taking turns on its own, and the Hermes core's judge decides after
    // each one whether the goal is reached (the same standing-goal loop as /goal). If the judge cannot be
    // reached, the agent's own end marker decides. It is never remembered across app starts, so a long run
    // is always something the person turned on just now.
    private var goalText = ""
    private var goalRegistered = false
    private var goalTurns = 0
    private var goalStopped = false
    private var continuingGoal = false

    fun setWorkUntilDone(on: Boolean) {
        _options.update { it.copy(workUntilDone = on) }
        if (!on) {
            goalStopped = true
            clearGoalQuietly()
        }
    }

    private fun goalClientOrNull(): GoalClient? {
        val runtime = HermesRuntimeManager.currentState()
        val base = runtime.baseUrl?.takeIf { runtime.started && it.isNotBlank() } ?: return null
        return runCatching { GoalClient(base, runtime.apiKey) }.getOrNull()
    }

    /** Ends the goal on the server after Stop or when the switch goes off; failing to is not worth an error. */
    private fun clearGoalQuietly() {
        if (!goalRegistered) return
        goalRegistered = false
        val sessionId = conversationStore.currentConversation().agentSessionId
        viewModelScope.launch(Dispatchers.IO) { runCatching { goalClientOrNull()?.clear(sessionId) } }
    }

    /** The next message to send toward the goal, or null when the run is over. Blocks on the judge. */
    private fun nextGoalPrompt(reply: String, failed: Boolean): String? {
        if (failed || reply.isBlank() || GOAL_NEEDS_INPUT in reply || goalTurns >= GOAL_MAX_TURNS) return null
        val client = goalClientOrNull()
        if (client != null) {
            try {
                val sessionId = conversationStore.currentConversation().agentSessionId
                if (!goalRegistered) {
                    client.set(sessionId, goalText, GOAL_MAX_TURNS)
                    goalRegistered = true
                }
                val decision = client.evaluate(sessionId, withoutGoalMarkers(reply))
                if (decision.message.isNotBlank()) _uiState.update { it.copy(status = decision.message) }
                return if (decision.shouldContinue) decision.prompt.ifBlank { GOAL_CONTINUE_PROMPT } else null
            } catch (_: java.io.IOException) {
                // The judge is out of reach: the agent's own marker decides.
            }
        }
        return if (nextGoalStep(reply, goalTurns, failed = false) == GoalStep.Continue) GOAL_CONTINUE_PROMPT else null
    }

    init {
        followForIsland()
        viewModelScope.launch {
            _uiState.map { it.isSending }.distinctUntilChanged().drop(1).collect { sending ->
                if (!sending) applyAgentReaction()
                if (sending || !_options.value.workUntilDone || goalStopped) return@collect
                val state = _uiState.value
                val reply = state.messages.lastOrNull { it.role == "assistant" }?.content.orEmpty()
                val failed = state.error.isNotBlank()
                viewModelScope.launch(Dispatchers.IO) {
                    val prompt = nextGoalPrompt(reply, failed)
                    if (prompt != null && !goalStopped && _options.value.workUntilDone) {
                        kotlinx.coroutines.withContext(Dispatchers.Main.immediate) {
                            // Stop or the switch may have been used while the judge was thinking.
                            if (!goalStopped && !_uiState.value.isSending) {
                                goalTurns += 1
                                continuingGoal = true
                                sendPreparedMessage(prompt, emptyList())
                            }
                        }
                    }
                }
            }
        }
    }

    /** Set when a turn ends because the person ended it: the island has nothing to report then. */
    @Volatile
    private var endedOnPurpose = false

    /** Tells the island under the agent's picture what this chat is doing, and how each turn ends. */
    private fun followForIsland() {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.Default) {
            com.mobilefork.hermesagent.island.IslandNotice.start(app)
            var turn: ChatTurnNews? = null
            _uiState.collect { state ->
                val now = turn
                if (state.isSending) {
                    if (now == null || now.conversationId != state.activeConversationId) endedOnPurpose = false
                    turn = islandNews(state, now?.takeIf { it.conversationId == state.activeConversationId }).also(Island::chatWorks)
                    kotlinx.coroutines.delay(ISLAND_PACE_MS)
                } else if (now != null) {
                    // Working until done, the next turn starts by itself in a moment: that is not an ending.
                    val goesOn = _options.value.workUntilDone && !goalStopped && state.error.isBlank() &&
                        kotlinx.coroutines.withTimeoutOrNull(GOAL_GAP_MS) { _uiState.first { it.isSending } } != null
                    if (goesOn) return@collect
                    turn = null
                    val left = state.activeConversationId != now.conversationId
                    if (endedOnPurpose || left) {
                        Island.chatWorks(null)
                    } else {
                        val reply = state.messages.lastOrNull { it.role == "assistant" }?.content.orEmpty()
                        val said = textWithoutRichBlocks(reply).takeIf { it.isNotBlank() }?.let { shortPromptPreview(it, 180) }.orEmpty()
                        Island.chatEnded(app, now, failed = state.error.isNotBlank(), detail = state.error.take(200).ifBlank { said })
                    }
                }
            }
        }
    }

    private fun islandNews(state: ChatUiState, before: ChatTurnNews?): ChatTurnNews {
        val language = AppSettingsStore(getApplication()).load().languageTag
        val steps = workStepsOfLastTurn(state.messages)
        val turn = state.messages.drop(state.messages.indexOfLast { it.role == "user" } + 1)
        val running = steps.lastOrNull { it.running }
        val writing = running == null && turn.lastOrNull { it.role == "assistant" }?.content?.isNotBlank() == true
        val named = state.activeConversationTitle.takeIf { title ->
            title.isNotBlank() && state.conversationSummaries.firstOrNull { it.id == state.activeConversationId }?.isDefaultTitle != true
        }
        return ChatTurnNews(
            conversationId = state.activeConversationId,
            title = named ?: state.messages.lastOrNull { it.role == "user" }?.content?.let { shortPromptPreview(it, 60) }
                ?: agentForConversation(state.activeConversationId).name,
            agentId = state.activeSpeakerId.ifBlank { before?.agentId ?: agentForConversation(state.activeConversationId).id },
            line = if (writing) com.mobilefork.hermesagent.ui.i18n.IslandWords(language).writing
            else liveWorkLabel(steps, shellStringsFor(language), com.mobilefork.hermesagent.ui.i18n.workStageStringsFor(language)),
            startedAtMs = before?.startedAtMs ?: System.currentTimeMillis(),
            task = running?.let { workStepKind(it).task() } ?: com.mobilefork.hermesagent.ui.agents.AgentTask.General,
            writing = writing,
        )
    }

    private fun receiveAutomationResults(automations: com.mobilefork.hermesagent.automations.AutomationStore) {
        val waiting = automations.deliveries()
        if (waiting.isEmpty()) return
        waiting.forEach { delivery ->
            conversationStore.receiveAutomationResult(
                sessionId = delivery.conversationId,
                title = delivery.title,
                agentId = delivery.agentId,
                messages = listOf(
                    StoredConversationMessage(UUID.randomUUID().toString(), "user", delivery.prompt, delivery.createdAt),
                    StoredConversationMessage(
                        UUID.randomUUID().toString(), "assistant", delivery.reply, delivery.createdAt + 1,
                        senderKind = "agent", senderId = delivery.agentId,
                    ),
                ),
            )
            automations.removeDelivery(delivery.id)
        }
        _uiState.update { it.copy(conversationSummaries = loadSummaries()) }
    }

    /** The person's emoji on a reply of the agent's; choosing the same one again takes it back. */
    fun reactTo(messageId: String, emoji: String) {
        val message = _uiState.value.messages.firstOrNull { it.id == messageId } ?: return
        setReaction(messageId, toggledReaction(message.reaction, emoji))
    }

    private fun setReaction(messageId: String, emoji: String) {
        conversationStore.setReaction(conversationStore.currentSessionId(), messageId, emoji)
        _uiState.update { state ->
            state.copy(messages = state.messages.map { if (it.id == messageId) it.copy(reaction = emoji) else it })
        }
    }

    /**
     * The agent may open a reply with [react:emoji]: that emoji goes on the person's message, and the tag
     * is taken out of the reply, here and in what is saved.
     */
    private fun applyAgentReaction() {
        val messages = _uiState.value.messages
        val reply = messages.lastOrNull { it.role == "assistant" } ?: return
        val (emoji, text) = splitAgentReaction(reply.content)
        if (emoji.isEmpty()) return
        val target = messages.lastOrNull { it.role == "user" && it.createdAtEpochMs <= reply.createdAtEpochMs }
        val sessionId = conversationStore.currentSessionId()
        conversationStore.updateMessageContent(sessionId, reply.id, text)
        _uiState.update { state ->
            state.copy(messages = state.messages.map { if (it.id == reply.id) it.copy(content = text) else it })
        }
        if (target != null) setReaction(target.id, emoji)
    }

    fun setThinkingLevel(level: Int) {
        val next = level.coerceIn(0, THINKING_LEVELS - 1)
        _options.update { it.copy(thinkingLevel = next) }
        optionsPreferences.edit().putInt("thinking", next).apply()
    }

    /** Adds a file or an image the person picked: images go as pictures, readable text goes into the message. */
    fun attachFile(uriString: String) {
        val uri = Uri.parse(uriString)
        val details = queryAttachmentDetails(uri)
        val words = chatStringsFor(AppSettingsStore(getApplication<Application>()).load().languageTag)
        val name = details.displayName
        when {
            isImageAttachment(details.mimeType, name) -> attachImage(uriString)
            details.sizeBytes > MAX_TEXT_ATTACHMENT_BYTES -> _uiState.update { it.copy(error = words.fileTooBig) }
            isReadableTextAttachment(details.mimeType, name) -> _uiState.update { state ->
                if (state.attachments.any { it.uri == uriString }) {
                    state
                } else {
                    state.copy(
                        attachments = state.attachments + ChatAttachment(uriString, name, details.mimeType.ifBlank { "text/plain" }, details.sizeBytes),
                        status = words.fileAttached,
                        error = "",
                    )
                }
            }
            isPdfAttachment(details.mimeType, name) -> {
                // A PDF is shown to the model as its first pages, drawn as pictures.
                val pages = renderPdfPages(getApplication<Application>(), uri)
                if (pages.isEmpty()) {
                    _uiState.update { it.copy(error = words.fileUnsupported) }
                } else {
                    pages.forEach { attachImage(Uri.fromFile(it).toString()) }
                    _uiState.update { it.copy(status = words.fileAttached) }
                }
            }
            else -> _uiState.update { it.copy(error = words.fileUnsupported) }
        }
    }

    private val sendCoordinator = ChatSendRequestCoordinator()
    private val initializationGuard = ChatInitializationGuard()

    init {
        val initialConsentRevocation = RemoteProcessingConsentStore.revocations.value
        viewModelScope.launch {
            RemoteProcessingConsentStore.revocations.collect { revision ->
                if (revision <= initialConsentRevocation) return@collect
                remoteConsent.decline()
                stopActiveSend(status = "Remote processing consent revoked")
            }
        }
        // A routine's results arrive in their conversations; the chat is the one that writes conversations.
        viewModelScope.launch(Dispatchers.IO) {
            val automations = com.mobilefork.hermesagent.automations.AutomationStore.get(getApplication())
            automations.revision.collect { receiveAutomationResults(automations) }
        }
        val initializationGeneration = initializationGuard.capture()
        viewModelScope.launch(Dispatchers.IO) {
            val next = buildState()
            initializationGuard.applyIfCurrent(initializationGeneration) {
                _uiState.update {
                    mergeInitialChatState(loaded = next, current = it)
                }
            }
        }
    }

    fun updateInput(value: String) {
        _uiState.update { it.copy(input = value) }
    }

    fun attachImage(uriString: String) {
        val uri = Uri.parse(uriString)
        val details = queryAttachmentDetails(uri)
        _uiState.update { state ->
            if (state.attachments.any { it.uri == uriString }) {
                state
            } else {
                state.copy(
                    attachments = state.attachments + ChatAttachment(
                        uri = uriString,
                        displayName = details.displayName,
                        mimeType = details.mimeType,
                        sizeBytes = details.sizeBytes,
                    ),
                    status = "Image attached for multimodal Gemma requests",
                    error = "",
                )
            }
        }
    }

    fun removeAttachment(uriString: String) {
        _uiState.update { state ->
            state.copy(attachments = state.attachments.filterNot { it.uri == uriString })
        }
    }

    fun applyVoiceInput(text: String) {
        _uiState.update { state ->
            val merged = listOf(state.input.trim(), text.trim()).filter { it.isNotBlank() }.joinToString(" ")
            // No status line above the composer: the words simply appear in the field.
            state.copy(input = merged, isListening = false, status = "", error = "")
        }
    }

    fun setListening(active: Boolean) {
        // The recording bar itself shows that the microphone is on, so no "Listening…" line is added
        // above the composer: that line pushed the bar up while the person spoke.
        _uiState.update { state ->
            state.copy(isListening = active, status = if (state.status == "Listening…") "" else state.status)
        }
    }

    fun setStatus(message: String) {
        _uiState.update { it.copy(status = message) }
    }

    fun clearStatus() {
        _uiState.update { it.copy(status = "") }
    }

    fun toggleIntermediateSteps() {
        _uiState.update { it.copy(showIntermediateSteps = !it.showIntermediateSteps) }
    }

    fun stopCurrentTask() {
        remoteConsent.decline()
        stopActiveSend(status = "Stopped by user")
    }

    fun pauseForBackground() {
        remoteConsent.decline()
        stopActiveSend(status = "Paused because the Play edition left the foreground")
    }

    override fun onCleared() {
        Island.chatWorks(null)
        val groupRun = activeGroupRun.getAndSet(null)
        groupRun?.cancelled = true
        // A cancelled coroutine does not interrupt a blocking OkHttp Call.execute(). Retire
        // ownership first, terminalize the admitted placeholder without claiming the user pressed
        // Stop, and invoke the request-owned cancellation handle. Late callbacks cannot overwrite
        // this persisted terminal or enter the fallback lane after the ViewModel is destroyed.
        initializationGuard.invalidate()
        sendCoordinator.retireActive { request ->
            if (groupRun != null) {
                keepGroupReplyAsWritten(request)
                return@retireActive
            }
            persistOwnedAssistantTerminal(
                sessionId = request.sessionId,
                assistantMessageId = request.assistantMessageId,
                terminalMessage = currentStrings().lifecycleInterruptedReplyMessage(),
            )
        }
        super.onCleared()
    }

    private fun stopActiveSend(status: String): Boolean {
        goalStopped = true
        endedOnPurpose = true
        ChangeApprovalCenter.rejectAll(_uiState.value.activeConversationId)
        clearGoalQuietly()
        val terminalMessage = currentStrings().stoppedReplyMessage()
        // A group between two turns has no active request, yet it must still end here.
        val groupRun = activeGroupRun.getAndSet(null)
        groupRun?.cancelled = true
        if (groupRun != null) _uiState.update { it.copy(isSending = false, status = status, activeSpeakerId = "") }
        return (groupRun != null) or (sendCoordinator.stopActive { request ->
            request.streamBuffer = null
            _uiState.update {
                it.copy(
                    isSending = false,
                    status = status,
                    error = "",
                )
            }
            if (groupRun != null) {
                keepGroupReplyAsWritten(request)
            } else {
                finalizeOwnedAssistantMessage(
                    sessionId = request.sessionId,
                    assistantMessageId = request.assistantMessageId,
                    terminalMessage = terminalMessage,
                )
            }
        } != null)
    }

    /**
     * A stopped member keeps what it already wrote, or leaves nothing. A "stopped" notice under its
     * name would reach the other members as if the member had said it.
     */
    private fun keepGroupReplyAsWritten(request: ChatSendRequestCoordinator.Request) {
        val written = _uiState.value.messages.firstOrNull { it.id == request.assistantMessageId }?.content.orEmpty()
        if (written.isBlank()) {
            conversationStore.removeMessage(request.sessionId, request.assistantMessageId)
            _uiState.update { state -> state.copy(messages = state.messages.filterNot { it.id == request.assistantMessageId }) }
        } else {
            conversationStore.updateMessageContent(request.sessionId, request.assistantMessageId, written)
        }
    }

    /** The agent answering in this conversation. */
    fun agentForConversation(sessionId: String): AgentProfile =
        // Play answers through its own safety client, which only knows the main agent.
        if (com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) {
            AgentProfile.Main
        } else {
            agentStore.get(conversationStore.loadConversation(sessionId)?.primaryAgentId)
        }

    /**
     * Sets the provider and model a non-main agent answers with. Blank values go back to the
     * main model. Another provider means no device tools, as in the agent editor.
     */
    fun setAgentModel(agentId: String, provider: String, model: String): Boolean {
        val agent = agentStore.get(agentId)
        if (agent.isMain) return false
        agentStore.save(
            agent.copy(
                provider = provider.trim(),
                model = model.trim(),
                // A pinned provider has no tools; back on the app's own route they are on again.
                toolsEnabled = provider.isBlank(),
            ),
        )
        return true
    }

    /** Opens the agent's most recent conversation, or starts its first one. */
    fun openAgentChat(agentId: String) {
        val existing = conversationStore.latestConversationForAgent(agentId)
        if (existing != null) openConversation(existing.sessionId) else startNewConversation(agentId)
    }

    /** A new chat stays with the current conversation's agent unless another one is named. */
    fun startNewConversation(agentId: String? = null) {
        initializationGuard.invalidate()
        stopActiveSend(status = "Stopped by user")
        val targetAgentId = agentId ?: conversationStore.currentConversation().primaryAgentId
        val conversation = conversationStore.createNewConversation(
            agentIds = listOf(targetAgentId).takeIf { agentId != null || !conversationStore.currentConversation().isGroup }.orEmpty(),
        )
        _uiState.value = buildState(
            activeConversationId = conversation.sessionId,
            messages = emptyList(),
        )
    }

    /** Who the conversation is with: one agent, or a group and its members. */
    fun participantsFor(sessionId: String): ChatConversationParticipants {
        val conversation = conversationStore.loadConversation(sessionId)
        if (conversation == null || !conversation.isGroup || com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) {
            return ChatConversationParticipants(agent = agentForConversation(sessionId))
        }
        return ChatConversationParticipants(
            isGroup = true,
            groupName = conversation.title,
            groupAvatarPath = conversation.groupAvatarPath,
            members = agentStore.existing(conversation.agentIds),
            agentsById = agentStore.list().associateBy { it.id },
        )
    }

    fun createGroup(name: String, agentIds: List<String>, avatarPath: String) {
        initializationGuard.invalidate()
        stopActiveSend(status = "")
        val conversation = conversationStore.createGroupConversation(name, agentIds, avatarPath)
        _uiState.value = buildState(activeConversationId = conversation.sessionId, messages = emptyList())
    }

    fun updateGroup(sessionId: String, name: String, agentIds: List<String>, avatarPath: String) {
        conversationStore.updateGroupConversation(sessionId, name, agentIds, avatarPath)
        refreshHistoryMetadata()
    }

    private fun sendGroupMessage(
        text: String,
        attachments: List<ChatAttachment>,
        sessionId: String,
        conversation: StoredConversation,
    ) {
        val application = getApplication<Application>()
        val global = AppSettingsStore(application).load()
        val shell = shellStringsFor(global.languageTag)
        val profiles = agentStore.existing(conversation.agentIds)
        if (profiles.isEmpty()) {
            _uiState.update { it.copy(error = shell.groupNoMembers) }
            return
        }
        // One message reaches every member's provider, so each must have consent before the first
        // turn. Accepting a dialog sends again from here, which then asks about the next provider.
        for (profile in profiles) {
            // A member this send can never reach needs no consent: its turn fails on its own.
            val settings = profile.effectiveSettings(global)
            val reachable = usesDirectOpenAiCompatibleTransport(settings.provider) ||
                BackendKind.fromPersistedValue(settings.onDeviceBackend) != BackendKind.NONE
            if (!reachable) continue
            val admitted = runCatching {
                remoteConsent.admit(text, attachments, sessionId, settings, deviceToolsAllowed = false)
            }.getOrDefault(true) // A provider that cannot be described fails on its own turn.
            if (!admitted) return
        }
        val userMessage = ChatUiMessage(UUID.randomUUID().toString(), "user", text, System.currentTimeMillis(), attachments)
        conversationStore.setNeedsUser(sessionId, false)
        persistMessages(sessionId, userMessage)
        val run = GroupRun()
        activeGroupRun.set(run)
        _uiState.update { state ->
            state.copy(
                activeConversationId = sessionId,
                conversationSummaries = loadSummaries(),
                messages = state.messages + userMessage,
                input = "",
                attachments = emptyList(),
                isSending = true,
                activeSpeakerId = "",
                error = "",
                status = "",
            )
        }
        val members = profiles.map { GroupMember(it.id, it.name) }
        val profilesById = profiles.associateBy { it.id }
        viewModelScope.launch(Dispatchers.IO) {
            // Reading attachments can take a while, so it stays off the main thread.
            val userContentParts = runCatching { buildUserContentParts(text, attachments) }.getOrElse { error ->
                if (activeGroupRun.compareAndSet(run, null)) {
                    _uiState.update { it.copy(isSending = false, error = error.message ?: error.javaClass.simpleName) }
                }
                return@launch
            }
            val result = runGroupConversation(
                userText = text,
                members = members,
                isCancelled = { run.cancelled },
            ) { member ->
                // Whoever left the group while it was talking takes no further turn.
                val current = agentStore.existing(conversationStore.loadConversation(sessionId)?.agentIds.orEmpty())
                val profile = current.firstOrNull { it.id == member.id }
                if (profile == null) {
                    GroupTurnResult.Passed
                } else {
                    runCatching {
                        runGroupMemberTurn(run, sessionId, member, current.map { GroupMember(it.id, it.name) }, profile, global, userContentParts)
                    }.getOrDefault(GroupTurnResult.Failed)
                }
            }
            if (!activeGroupRun.compareAndSet(run, null)) return@launch
            if (result.needsUser) conversationStore.setNeedsUser(sessionId, true)
            val failedNames = result.failedMemberIds.mapNotNull { id -> profilesById[id]?.name }.joinToString()
            _uiState.update { state ->
                if (state.activeConversationId != sessionId) return@update state.copy(activeSpeakerId = "")
                state.copy(
                    isSending = false,
                    activeSpeakerId = "",
                    conversationSummaries = loadSummaries(),
                    status = if (failedNames.isBlank() && state.messages.lastOrNull()?.role == "user") shell.groupNoReply else "",
                    error = if (failedNames.isBlank()) "" else shell.groupMemberUnavailable(failedNames),
                )
            }
        }
    }

    /** One member's reply over plain chat: a group never reaches device tools or the Python runtime. */
    private fun runGroupMemberTurn(
        run: GroupRun,
        sessionId: String,
        member: GroupMember,
        members: List<GroupMember>,
        profile: AgentProfile,
        global: AppSettings,
        userContentParts: List<ChatContentPart>,
    ): GroupTurnResult {
        if (run.cancelled) return GroupTurnResult.Cancelled
        val application = getApplication<Application>()
        val settings = profile.effectiveSettings(global)
        val endpoint = resolveGroupMemberEndpoint(profile, settings) ?: return GroupTurnResult.Failed
        // Finding the endpoint can start a local model, which takes long enough for a Stop.
        if (run.cancelled) return GroupTurnResult.Cancelled
        val placeholder = ChatUiMessage(
            id = UUID.randomUUID().toString(),
            role = "assistant",
            content = "",
            createdAtEpochMs = System.currentTimeMillis(),
            senderAgentId = member.id,
        )
        val sendRequest = sendCoordinator.begin(sessionId, placeholder.id) {
            persistMessages(sessionId, placeholder)
            if (!run.cancelled) {
                _uiState.update { state ->
                    state.copy(messages = state.messages + placeholder, activeSpeakerId = member.id)
                }
            }
        } ?: return GroupTurnResult.Cancelled
        val client = HermesSseClient(
            baseUrl = endpoint.baseUrl,
            apiKey = endpoint.apiKey,
            includeToolActivity = false,
            networkGuard = { url ->
                RemoteProcessingConsentStore.requireRemoteConsentFor(application, settings)
                HermesNetworkPolicy.requireExternalNetworkAllowed(application, url, actionLabel = "chat request")
            },
        )
        if (!sendCoordinator.attachNetwork(sendRequest, client::cancel)) return GroupTurnResult.Cancelled
        val removePlaceholder = {
            conversationStore.removeMessage(sessionId, placeholder.id)
            _uiState.update { state ->
                state.copy(
                    messages = state.messages.filterNot { it.id == placeholder.id },
                    activeSpeakerId = if (state.activeSpeakerId == member.id) "" else state.activeSpeakerId,
                )
            }
        }
        if (run.cancelled) {
            sendCoordinator.finishIfActive(sendRequest) { removePlaceholder(); true }
            return GroupTurnResult.Cancelled
        }
        val transcript = conversationStore.loadConversation(sessionId)?.messages.orEmpty()
            .filter { it.id != placeholder.id && (it.role == "user" || it.senderId.isNotBlank()) }
            .map { GroupTranscriptLine(senderId = if (it.role == "user") "" else it.senderId, text = it.content) }
        val suppressLocalReasoning = shouldSuppressLocalLlamaReasoning(
            providerId = endpoint.providerId,
            runtimeLane = global.llamaCppRuntimeLane,
        )
        val request = ChatCompletionRequest(
            model = endpoint.modelName,
            messages = buildGroupTurnMessages(
                speaker = member,
                members = members,
                persona = NativeToolContextCompressor.compactCustomSystemPrompt(
                    AppSettings.normalizeCustomSystemPrompt(
                        listOf(chatDirectives(_options.value), settings.customSystemPrompt).filter { it.isNotBlank() }.joinToString("\n\n"),
                    ),
                ),
                transcript = transcript,
                latestUserContentParts = userContentParts,
                knownNames = agentStore.list().associate { it.id to it.name },
            ),
            stream = true,
            sessionId = sessionId,
            maxTokens = if (global.apiGenerationKnobsEnabled) {
                AppSettings.normalizeLocalModelMaxTokens(global.localModelMaxTokens).takeIf { it > 0 }
            } else {
                null
            },
            topP = if (global.apiGenerationKnobsEnabled) AppSettings.normalizeLocalModelTopP(global.localModelTopP) else null,
            temperature = if (global.apiGenerationKnobsEnabled) {
                AppSettings.normalizeLocalModelTemperature(global.localModelTemperature)
            } else {
                null
            },
            reasoningFormat = if (suppressLocalReasoning) "none" else null,
            chatTemplateEnableThinking = if (suppressLocalReasoning) false else null,
        )
        var outcome: GroupTurnResult? = null
        val buffer = StringBuilder()
        val onDelta: (String) -> Unit = { delta ->
            sendCoordinator.mutateIfActive(sendRequest) { owned ->
                buffer.append(delta)
                val text = buffer.toString()
                // A reply of "(pass)" must never flash on screen before it disappears.
                if (!couldBecomeGroupPass(text)) {
                    val now = System.currentTimeMillis()
                    if (now - owned.lastStreamPersistMs >= STREAM_PERSIST_INTERVAL_MS) {
                        owned.lastStreamPersistMs = now
                        conversationStore.updateMessageContentInMemory(sessionId, placeholder.id, text)
                        conversationStore.flushCacheToDisk()
                    }
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.map { if (it.id == placeholder.id) it.copy(content = text) else it },
                        )
                    }
                }
            }
        }
        val onComplete: () -> Unit = {
            sendCoordinator.finishIfActive(sendRequest) {
                val text = buffer.toString().trim()
                if (isGroupPassReply(text)) {
                    removePlaceholder()
                    outcome = GroupTurnResult.Passed
                } else {
                    conversationStore.updateMessageContent(sessionId, placeholder.id, text)
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.map { if (it.id == placeholder.id) it.copy(content = text) else it },
                        )
                    }
                    outcome = GroupTurnResult.Replied(text)
                }
                true
            }
        }
        val onError: (String) -> Unit = { error ->
            sendCoordinator.finishIfActive(sendRequest) {
                removePlaceholder()
                // A member that answers with nothing at all has simply stayed silent.
                outcome = if (error == HermesSseClient.NO_ASSISTANT_TEXT_ERROR) GroupTurnResult.Passed else GroupTurnResult.Failed
                true
            }
        }
        runCatching {
            if (endpoint.apiMode == EndpointApiMode.RESPONSES) {
                client.streamResponse(request = request, onDelta = onDelta, onComplete = onComplete, onError = onError)
            } else {
                client.streamChatCompletion(request = request, onDelta = onDelta, onComplete = onComplete, onError = onError)
            }
        }.onFailure { error -> onError(error.message.orEmpty()) }
        // Stop retires the request, and with it writes the stopped message, leaving no outcome here.
        return outcome ?: GroupTurnResult.Cancelled
    }

    /** Loads the on-device model. Unlike the general start, this can never launch the Python runtime. */
    private fun startSelectedLocalBackendOnly(settings: AppSettings): HermesRuntimeManager.RuntimeState =
        HermesRuntimeManager.ensureExpectedLocalBackendStarted(
            getApplication<Application>(),
            BackendKind.fromPersistedValue(settings.onDeviceBackend),
            LocalModelRuntimeSelectionAuthority.currentGeneration(),
        )

    private fun resolveGroupMemberEndpoint(profile: AgentProfile, settings: AppSettings): ChatEndpoint? {
        groupEndpointForTest?.invoke(profile)?.let { url ->
            return ChatEndpoint(baseUrl = url, apiKey = null, modelName = "test-model", providerId = settings.provider)
        }
        resolveDirectProviderEndpoint(settings)?.let { return it.copy(nativeToolCalling = false) }
        if (profile.provider.isNotBlank()) return null
        if (BackendKind.fromPersistedValue(settings.onDeviceBackend) == BackendKind.NONE) return null
        startSelectedLocalBackendOnly(settings)
        return resolveChatOnlyLocalEndpoint()
    }

    fun clearCurrentConversation() {
        initializationGuard.invalidate()
        stopActiveSend(status = "Stopped by user")
        val currentConversation = conversationStore.currentConversation()
        ChangeApprovalCenter.forget(currentConversation.sessionId)
        if (currentConversation.isGroup && !com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) {
            conversationStore.clearGroupMessages(currentConversation.sessionId)
            _uiState.value = buildState(activeConversationId = currentConversation.sessionId, messages = emptyList())
            return
        }
        val nextConversation = conversationStore.clearCurrentConversation()
        _uiState.value = buildState(
            activeConversationId = nextConversation.sessionId,
            messages = nextConversation.messages.toUiMessages(),
            status = "Cleared the previous conversation",
        )
    }

    fun showHistory() {
        _uiState.update {
            it.copy(
                isShowingHistory = true,
                conversationSummaries = loadSummaries(),
                status = "",
                error = "",
            )
        }
    }

    fun hideHistory() {
        _uiState.update { it.copy(isShowingHistory = false) }
    }

    fun renameConversation(sessionId: String, title: String) {
        if (conversationStore.renameConversation(sessionId, title)) refreshHistoryMetadata()
    }

    fun regenerateConversationTitle(sessionId: String) {
        if (conversationStore.regenerateConversationTitle(sessionId)) refreshHistoryMetadata()
    }

    fun deleteConversation(sessionId: String) {
        if (sessionId == _uiState.value.activeConversationId) {
            initializationGuard.invalidate()
            stopActiveSend(status = "Stopped by user")
            val next = conversationStore.clearConversation(sessionId)
            _uiState.value = buildState(next.sessionId, next.messages.toUiMessages(), isShowingHistory = true)
        } else {
            conversationStore.clearConversation(sessionId)
            refreshHistoryMetadata()
        }
        ChangeApprovalCenter.rejectAll(sessionId)
        ChangeApprovalCenter.forget(sessionId)
    }

    private fun refreshHistoryMetadata() {
        _uiState.update { state ->
            state.copy(
                activeConversationTitle = conversationStore.loadConversation(state.activeConversationId)?.title
                    ?: state.activeConversationTitle,
                conversationSummaries = loadSummaries(),
            )
        }
    }

    fun setPinned(sessionId: String, pinned: Boolean) {
        conversationStore.setPinned(sessionId, pinned)
        refreshHistoryMetadata()
    }

    /**
     * Continues a conversation in a new one, from [lastMessageId] or, with null, from its end. The one it
     * comes from stays as it is. False for a group, which keeps one lasting conversation.
     */
    fun branchConversation(sessionId: String, lastMessageId: String?, title: String): Boolean {
        initializationGuard.invalidate()
        stopActiveSend(status = "")
        val branch = conversationStore.branchConversation(sessionId, lastMessageId, title) ?: return false
        _uiState.value = buildState(branch.sessionId, branch.messages.toUiMessages())
        return true
    }

    /** The person corrects a reply; the agent goes on from the corrected words. */
    fun editReply(messageId: String, newText: String) {
        val snapshot = _uiState.value
        val text = newText.trim()
        if (snapshot.isSending || text.isEmpty()) return
        val message = snapshot.messages.firstOrNull { it.id == messageId && it.role == "assistant" } ?: return
        if (message.content == text) return
        conversationStore.updateMessageContent(snapshot.activeConversationId, messageId, text)
        conversationStore.startNewTranscript(snapshot.activeConversationId)
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { if (it.id == messageId) it.copy(content = text) else it },
                conversationSummaries = loadSummaries(),
            )
        }
    }

    /**
     * Asks the question of a reply again. The last reply is replaced; an older one is answered anew in a
     * branch called [branchTitle], so nothing said after it is lost.
     */
    fun regenerateReply(messageId: String, branchTitle: String) {
        val snapshot = _uiState.value
        if (snapshot.isSending) return
        val replyIndex = snapshot.messages.indexOfFirst { it.id == messageId && it.role == "assistant" }
        val questionIndex = snapshot.messages.take(replyIndex.coerceAtLeast(0)).indexOfLast { it.role == "user" }
        if (questionIndex < 0) return
        val question = snapshot.messages[questionIndex]
        val isLastTurn = snapshot.messages.drop(replyIndex).none { it.role == "user" }
        if (!isLastTurn && !branchConversation(snapshot.activeConversationId, question.id, branchTitle)) return
        val sessionId = conversationStore.currentSessionId()
        // In a branch the question has a new id; it is the last message there.
        val questionId = if (isLastTurn) question.id else _uiState.value.messages.last().id
        val before = conversationStore.truncateFrom(sessionId, questionId) ?: return
        conversationStore.startNewTranscript(sessionId)
        _uiState.update { it.copy(messages = conversationStore.currentConversationMessages().toUiMessages()) }
        sendPreparedMessage(text = question.content, attachments = question.attachments)
        if (!_uiState.value.isSending) {
            // Nothing was sent (no consent yet, no connection settings): the old answer comes back.
            conversationStore.restore(before)
            _uiState.update { it.copy(messages = before.messages.toUiMessages()) }
        }
    }

    /** Keeps a reply as a page of the Library. [onSaved] gets whether it worked. */
    fun saveReplyToLibrary(messageId: String, onSaved: (Boolean) -> Unit) {
        val state = _uiState.value
        val reply = state.messages.firstOrNull { it.id == messageId } ?: return
        val arguments = JSONObject()
            .put("action", "create")
            .put("title", state.activeConversationTitle)
            .put("content", textWithoutRichBlocks(reply.content).ifBlank { reply.content })
        viewModelScope.launch {
            val saved = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { !JSONObject(com.mobilefork.hermesagent.ui.brain.BrainAgentBridge.libraryJson(arguments.toString())).has("error") }.getOrDefault(false)
            }
            onSaved(saved)
        }
    }

    /** The conversation as text to share: who said what, without the steps in between. */
    fun conversationText(sessionId: String, youLabel: String): String {
        val conversation = conversationStore.loadConversation(sessionId) ?: return ""
        val people = participantsFor(sessionId)
        return conversation.messages
            .filter { (it.role == "user" || it.role == "assistant") && it.content.isNotBlank() }
            .joinToString("\n\n") { message ->
                val speaker = if (message.role == "user") youLabel else (people.agentsById[message.senderId] ?: people.agent).name
                "$speaker: ${textWithoutRichBlocks(message.content).ifBlank { "▦" }}"
            }
    }

    fun openConversation(sessionId: String) {
        initializationGuard.invalidate()
        stopActiveSend(status = "Stopped by user")
        val conversation = conversationStore.switchConversation(sessionId) ?: return
        _uiState.value = buildState(
            activeConversationId = conversation.sessionId,
            messages = conversation.messages.toUiMessages(),
            isShowingHistory = false,
        )
    }

    fun consumeCommandResult(commandText: String, feedback: String?) {
        if (feedback.isNullOrBlank()) {
            _uiState.update { it.copy(input = "", error = "", isSending = false, status = "") }
            return
        }
        initializationGuard.invalidate()
        val now = System.currentTimeMillis()
        val sessionId = conversationStore.currentSessionId()
        val userMessage = ChatUiMessage(UUID.randomUUID().toString(), "user", commandText, now)
        val assistantMessage = ChatUiMessage(UUID.randomUUID().toString(), "assistant", feedback, now + 1)
        persistMessages(sessionId, userMessage, assistantMessage)
        _uiState.update {
            it.copy(
                activeConversationId = sessionId,
                activeConversationTitle = conversationStore.currentConversation().title,
                conversationSummaries = loadSummaries(),
                messages = conversationStore.currentConversationMessages().toUiMessages(),
                input = "",
                isSending = false,
                error = "",
                status = "",
            )
        }
    }

    fun latestAssistantReply(): String {
        return _uiState.value.messages.lastOrNull { it.role == "assistant" && it.content.isNotBlank() }?.content.orEmpty()
    }

    fun sendMessage() {
        val snapshot = _uiState.value
        sendPreparedMessage(text = snapshot.input.trim(), attachments = snapshot.attachments)
    }

    fun acceptRemoteProcessingConsent() {
        val pending = try {
            remoteConsent.accept() ?: return
        } catch (_: Exception) {
            val language = AppLanguage.fromTag(AppSettingsStore(getApplication()).load().languageTag)
            _uiState.update { it.copy(error = com.mobilefork.hermesagent.ui.i18n.PrivacyText.SAVE_FAILED.inLanguage(language)) }
            return
        }
        if (pending.sessionId == conversationStore.currentSessionId()) {
            sendPreparedMessage(pending.text, pending.attachments)
        }
    }

    fun declineRemoteProcessingConsent() = remoteConsent.decline()

    fun sendQuickPrompt(prompt: String) {
        val snapshot = _uiState.value
        val decision = evaluateQuickPromptSend(prompt, snapshot)
        if (!decision.shouldSend) {
            if (decision.blockedStatus != null) {
                _uiState.update { it.copy(status = decision.blockedStatus) }
            }
            return
        }
        sendPreparedMessage(text = prompt.trim(), attachments = emptyList())
    }

    /** A spoken message, sent together with any photo already attached (a quick prompt would be refused with one). */
    fun sendSpoken(prompt: String) {
        val snapshot = _uiState.value
        val text = prompt.trim()
        if (text.isEmpty() || snapshot.isSending) return
        sendPreparedMessage(text = text, attachments = snapshot.attachments)
        // Sending empties the message box; words being typed there while the person spoke stay.
        if (snapshot.input.isNotBlank()) _uiState.update { if (it.input.isEmpty()) it.copy(input = snapshot.input) else it }
    }

    fun stageMessageEdit(messageId: String) {
        val snapshot = _uiState.value
        if (snapshot.isSending) {
            _uiState.update { it.copy(status = "Wait for Agent to finish before editing a sent message.") }
            return
        }
        val message = snapshot.messages.firstOrNull { it.id == messageId && it.role == "user" } ?: return
        _uiState.update {
            it.copy(
                input = message.content,
                attachments = message.attachments,
                status = "Editing sent message; send to resubmit.",
                error = "",
                isShowingHistory = false,
            )
        }
    }

    fun resendMessage(messageId: String) {
        val snapshot = _uiState.value
        if (snapshot.isSending) {
            return
        }
        val message = snapshot.messages.firstOrNull { it.id == messageId && it.role == "user" } ?: return
        sendPreparedMessage(text = message.content.trim(), attachments = message.attachments)
    }

    private fun sendPreparedMessage(text: String, attachments: List<ChatAttachment>) {
        // A message the person sends starts a fresh run; the agent's own continuation does not.
        if (continuingGoal) continuingGoal = false else { goalTurns = 0; goalStopped = false; goalText = text; goalRegistered = false }
        // A text file goes into the message itself; only pictures stay attachments.
        val (inlined, pictures) = inlineTextAttachments(getApplication<Application>(), text, attachments)
        sendInlinedMessage(inlined, pictures)
    }

    private fun sendInlinedMessage(text: String, attachments: List<ChatAttachment>) {
        // Order the initial store publication before the send snapshot. If initialization already
        // owns its guard, this waits for it and the snapshot sees loaded history; if send wins,
        // the later stale publication is rejected.
        initializationGuard.invalidate()
        val snapshot = _uiState.value
        if ((text.isEmpty() && attachments.isEmpty()) || snapshot.isSending) {
            return
        }
        val sessionId = conversationStore.currentSessionId()
        val conversation = conversationStore.loadConversation(sessionId)
        if (conversation?.isGroup == true && !com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) {
            sendGroupMessage(text, attachments, sessionId, conversation)
            return
        }
        val agent = agentForConversation(sessionId)
        val chatDirectives = chatDirectives(_options.value)
        val baseSettings = agent.effectiveSettings(AppSettingsStore(getApplication<Application>()).load())
        val effectiveSettings = if (chatDirectives.isBlank()) {
            baseSettings
        } else {
            baseSettings.copy(customSystemPrompt = listOf(chatDirectives, baseSettings.customSystemPrompt).filter { it.isNotBlank() }.joinToString("\n\n"))
        }
        val deviceToolsAllowed = agent.usesDeviceTools
        try {
            if (!remoteConsent.admit(text, attachments, sessionId, effectiveSettings, deviceToolsAllowed)) return
        } catch (error: IllegalArgumentException) {
            _uiState.update { it.copy(error = error.message.orEmpty()) }
            return
        }
        // The agent keeps its own transcript, and one that says "I have no such tool" keeps saying it. Such
        // a conversation continues in a new transcript, with the claim corrected.
        if (conversation?.transcriptId?.isBlank() == true && snapshot.messages.any { it.role == "assistant" && WrongAccessClaims.denies(it.content) }) {
            conversationStore.startNewTranscript(sessionId)
        }
        val transcript = conversationStore.loadConversation(sessionId)
        val agentSessionId = transcript?.agentSessionId ?: sessionId
        val transcriptIsNew = transcript?.transcriptIsNew == true
        val priorConversationMessages = buildPriorChatRequestMessages(snapshot.messages)
        val now = System.currentTimeMillis()
        val userMessage = ChatUiMessage(UUID.randomUUID().toString(), "user", text, now, attachments)
        val assistantMessageId = UUID.randomUUID().toString()
        val assistantPlaceholder = ChatUiMessage(
            id = assistantMessageId,
            role = "assistant",
            content = "",
            createdAtEpochMs = now + 1,
            senderAgentId = agent.id,
        )
        val sendRequest = sendCoordinator.begin(sessionId, assistantMessageId) {
            // Admission owns persistence. Stop and conversation navigation use the same
            // coordinator lock, so they cannot retire this request between the user message and
            // its assistant placeholder, and the lazy job never needs to recreate either later.
            persistMessages(sessionId, userMessage, assistantPlaceholder)
            val persistedConversation = conversationStore.loadConversation(sessionId)
            _uiState.update { state ->
                state.copy(
                    activeConversationId = sessionId,
                    activeConversationTitle = persistedConversation?.title ?: state.activeConversationTitle,
                    conversationSummaries = loadSummaries(),
                    messages = persistedConversation?.messages?.toUiMessages() ?: state.messages,
                    input = "",
                    attachments = emptyList(),
                    isSending = true,
                    error = "",
                    status = "Starting Agent runtime…",
                    isShowingHistory = false,
                )
            }
        } ?: return

        // Register the job before it can run. Without LAZY start, a stop tap immediately after
        // send could arrive before its cancellation handle was assigned, leaving just-launched work
        // alive and able to re-enter the sending state.
        val sendJob = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            // A conversation the person turned to the desktop is answered there; everything else, and any
            // message with a photo (the desktop route takes text only for now), stays on this phone.
            val desktopStore = com.mobilefork.hermesagent.desktop.DesktopLinkStore(getApplication<Application>())
            val desktopLink = desktopStore.link()
            if (
                desktopLink != null &&
                attachments.isEmpty() &&
                desktopStore.modeOf(sessionId) == com.mobilefork.hermesagent.desktop.ConversationMode.Desktop
            ) {
                currentCoroutineContext().ensureActive()
                runDesktopTurn(sendRequest, sessionId, assistantMessageId, text, desktopLink, desktopStore.key())
                return@launch
            }
            val typedDirectToolName = if (attachments.isEmpty() && deviceToolsAllowed) {
                NativeToolChatSender.extractTypedDirectToolName(text)
            } else {
                null
            }
            if (typedDirectToolName != null) {
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.mutateIfActive(sendRequest) {
                        _uiState.update {
                            it.copy(
                                error = "",
                                status = "Running $typedDirectToolName…",
                                isShowingHistory = false,
                            )
                        }
                    }
                ) return@launch
                val directOperation = NativeToolChatSender.prepareDirectTyped(
                    context = getApplication<Application>(),
                    prompt = text,
                )
                if (!sendCoordinator.attachNetwork(
                        request = sendRequest,
                        cancel = { directOperation.cancel() },
                        awaitNativeUnwind = directOperation::awaitCompletion,
                    )
                ) {
                    directOperation.cancel()
                    return@launch
                }
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.claimWorkStartIfActive(sendRequest, directOperation::claimStart)) {
                    directOperation.cancel()
                    return@launch
                }
                val directResult = runSynchronousDirectRouteWithCancellationCheck {
                    requireNotNull(directOperation.executeClaimed()) {
                        "The validated native action could not be executed."
                    }
                }.getOrElse { error ->
                    NativeToolChatSendResult(
                        content = "$typedDirectToolName failed: ${error.message ?: error.javaClass.simpleName}",
                    )
                }
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.isActive(sendRequest)) return@launch
                val content = directResult.content.ifBlank { currentStrings().failedReplyMessage() }
                val directEvents = if (directResult.executedToolCalls > 0) {
                    listOf(
                        ChatUiMessage(
                            id = UUID.randomUUID().toString(),
                            role = AgentEventType.ToolCall.persistedRole,
                            content = "$typedDirectToolName\n$text",
                            createdAtEpochMs = System.currentTimeMillis(),
                        ),
                        ChatUiMessage(
                            id = UUID.randomUUID().toString(),
                            role = when (typedDirectToolName) {
                                "terminal_tool", "linux_sandbox_tool", "mcp_run_in_proot" ->
                                    AgentEventType.ProcessLog.persistedRole
                                "file_write_tool" -> AgentEventType.FileAccess.persistedRole
                                else -> AgentEventType.ToolResult.persistedRole
                            },
                            content = content,
                            createdAtEpochMs = System.currentTimeMillis() + 1L,
                        ),
                    )
                } else {
                    emptyList()
                }
                val completed = sendCoordinator.finishIfActive(sendRequest) {
                    if (!conversationStore.updateBlankMessageContent(
                            sessionId = sessionId,
                            messageId = assistantMessageId,
                            newContent = content,
                        )
                    ) return@finishIfActive false
                    directEvents.forEach { eventMessage ->
                        conversationStore.insertMessageBefore(
                            sessionId = sessionId,
                            beforeMessageId = assistantMessageId,
                            message = eventMessage.toStoredMessage(),
                        )
                    }
                    _uiState.update { state ->
                        val messagesWithContent = state.messages.map { message ->
                            if (message.id == assistantMessageId) message.copy(content = content) else message
                        }
                        val finalIndex = messagesWithContent.indexOfFirst { it.id == assistantMessageId }
                        state.copy(
                            activeConversationTitle = conversationStore.currentConversation().title,
                            conversationSummaries = loadSummaries(),
                            messages = messagesWithContent.toMutableList().apply {
                                if (finalIndex >= 0) addAll(finalIndex, directEvents) else addAll(directEvents)
                            },
                            isSending = false,
                            error = "",
                            status = "",
                        )
                    }
                    true
                }
                if (completed) retainConversationMemory(sessionId, text, content)
                return@launch
            }

            val directDiagnosticArguments = if (attachments.isEmpty()) directNativeDiagnosticArgumentsForPrompt(text) else null
            if (directDiagnosticArguments != null) {
                val directStrings = AppSettingsStore(getApplication<Application>()).load().let { settings ->
                    hermesStringsFor(AppLanguage.fromTag(settings.languageTag))
                }
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.mutateIfActive(sendRequest) {
                    _uiState.update {
                        it.copy(
                            error = "",
                            status = directStrings.runningNativeAndroidDiagnostics(),
                            isShowingHistory = false,
                        )
                    }
                }) return@launch
                val action = directDiagnosticArguments.optString("action").ifBlank { "agent_native_tool_self_test_report" }
                val diagnosticCancellationRequested = AtomicBoolean(false)
                if (!sendCoordinator.attachNetwork(
                        request = sendRequest,
                        cancel = { diagnosticCancellationRequested.set(true) },
                    )
                ) {
                    diagnosticCancellationRequested.set(true)
                    return@launch
                }
                currentCoroutineContext().ensureActive()
                val directExecution = runSynchronousDirectRouteWithCancellationCheck {
                    NativeBridgeInvoker.performDiagnosticsAction(
                        context = getApplication<Application>(),
                        action = action,
                        arguments = directDiagnosticArguments,
                        cancellationRequested = {
                            diagnosticCancellationRequested.get() || Thread.currentThread().isInterrupted
                        },
                        publicationGate = sendCoordinator.publicationGate(sendRequest),
                    )
                }
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.isActive(sendRequest)) return@launch
                val content = directExecution.fold(
                    onSuccess = { formatDirectNativeDiagnosticsReply(it) },
                    onFailure = { error ->
                        directStrings.nativeAndroidDiagnosticsFailed(error.message ?: error.javaClass.simpleName)
                    },
                )
                val resultEventContent = directExecution.fold(
                    onSuccess = {
                        directStrings.nativeAndroidDiagnosticsCompleted(content, modelRequests = 0)
                    },
                    onFailure = { error ->
                        directStrings.nativeAndroidDiagnosticsFailureResult(
                            detail = error.message ?: error.javaClass.simpleName,
                            modelRequests = 0,
                        )
                    },
                )
                val directEvents = listOf(
                    ChatUiMessage(
                        id = UUID.randomUUID().toString(),
                        role = AgentEventType.ToolCall.persistedRole,
                        content = "android_device_diagnostics_tool\n$action",
                        createdAtEpochMs = System.currentTimeMillis(),
                    ),
                    ChatUiMessage(
                        id = UUID.randomUUID().toString(),
                        role = AgentEventType.ToolResult.persistedRole,
                        content = resultEventContent,
                        createdAtEpochMs = System.currentTimeMillis() + 1L,
                    ),
                )
                val completed = sendCoordinator.finishIfActive(sendRequest) {
                    if (!conversationStore.updateBlankMessageContent(
                        sessionId = sessionId,
                        messageId = assistantMessageId,
                        newContent = content,
                    )) return@finishIfActive false
                    directEvents.forEach { eventMessage ->
                        conversationStore.insertMessageBefore(
                            sessionId = sessionId,
                            beforeMessageId = assistantMessageId,
                            message = eventMessage.toStoredMessage(),
                        )
                    }
                    _uiState.update { state ->
                        state.copy(
                            activeConversationTitle = conversationStore.currentConversation().title,
                            conversationSummaries = loadSummaries(),
                            messages = state.messages.map { message ->
                                if (message.id == assistantMessageId) {
                                    message.copy(content = content)
                                } else {
                                    message
                                }
                            }.let { messages ->
                                val finalIndex = messages.indexOfFirst { it.id == assistantMessageId }
                                messages.toMutableList().apply {
                                    if (finalIndex >= 0) addAll(finalIndex, directEvents) else addAll(directEvents)
                                }
                            },
                            isSending = false,
                            error = "",
                            status = "",
                        )
                    }
                    true
                }
                if (completed) retainConversationMemory(sessionId, text, content)
                return@launch
            }

            if (attachments.isEmpty() && deviceToolsAllowed && NativeToolChatSender.extractDirectLinuxSandboxPrompt(text)) {
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.mutateIfActive(sendRequest) {
                    _uiState.update {
                        it.copy(
                            error = "",
                            status = "Running Linux sandbox tool…",
                            isShowingHistory = false,
                        )
                    }
                }) return@launch
                val sandboxOperation = NativeToolChatSender.prepareDirectLinuxSandbox(
                    context = getApplication<Application>(),
                    prompt = text,
                )
                if (!sendCoordinator.attachNetwork(
                        request = sendRequest,
                        cancel = { sandboxOperation.cancel() },
                        awaitNativeUnwind = sandboxOperation::awaitCompletion,
                    )
                ) {
                    sandboxOperation.cancel()
                    return@launch
                }
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.claimWorkStartIfActive(sendRequest, sandboxOperation::claimStart)) {
                    sandboxOperation.cancel()
                    return@launch
                }
                val sandboxResult = runSynchronousDirectRouteWithCancellationCheck {
                    requireNotNull(
                        sandboxOperation.executeClaimed(),
                    ) { "Linux sandbox tool was not executed." }
                }.getOrElse { error ->
                    NativeToolChatSendResult(
                        content = "Linux sandbox tool failed: ${error.message ?: error.javaClass.simpleName}",
                    )
                }
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.isActive(sendRequest)) return@launch
                val sandboxContent = sandboxResult.content
                val sandboxEvents = if (sandboxResult.executedToolCalls > 0) {
                    listOf(
                        ChatUiMessage(
                            id = UUID.randomUUID().toString(),
                            role = AgentEventType.ToolCall.persistedRole,
                            content = "linux_sandbox_tool\n$text",
                            createdAtEpochMs = System.currentTimeMillis(),
                        ),
                        ChatUiMessage(
                            id = UUID.randomUUID().toString(),
                            role = AgentEventType.ProcessLog.persistedRole,
                            content = sandboxContent,
                            createdAtEpochMs = System.currentTimeMillis() + 1L,
                        ),
                    )
                } else {
                    emptyList()
                }
                val completed = sendCoordinator.finishIfActive(sendRequest) {
                    if (!conversationStore.updateBlankMessageContent(
                        sessionId = sessionId,
                        messageId = assistantMessageId,
                        newContent = sandboxContent,
                    )) return@finishIfActive false
                    sandboxEvents.forEach { eventMessage ->
                        conversationStore.insertMessageBefore(
                            sessionId = sessionId,
                            beforeMessageId = assistantMessageId,
                            message = eventMessage.toStoredMessage(),
                        )
                    }
                    _uiState.update { state ->
                        val messagesWithContent = state.messages.map { message ->
                            if (message.id == assistantMessageId) {
                                message.copy(content = sandboxContent)
                            } else {
                                message
                            }
                        }
                        val finalIndex = messagesWithContent.indexOfFirst { it.id == assistantMessageId }
                        val updated = messagesWithContent.toMutableList().apply {
                            if (finalIndex >= 0) addAll(finalIndex, sandboxEvents) else addAll(sandboxEvents)
                        }
                        state.copy(
                            activeConversationTitle = conversationStore.currentConversation().title,
                            conversationSummaries = loadSummaries(),
                            messages = updated,
                            isSending = false,
                            error = "",
                            status = "",
                        )
                    }
                    true
                }
                if (completed) retainConversationMemory(sessionId, text, sandboxContent)
                return@launch
            }

            val directTerminalCommand = if (attachments.isEmpty() && deviceToolsAllowed) {
                NativeToolChatSender.extractDirectReadOnlyTerminalCommand(text)
            } else {
                null
            }
            if (directTerminalCommand != null) {
                val directStrings = AppSettingsStore(getApplication<Application>()).load().let { settings ->
                    hermesStringsFor(AppLanguage.fromTag(settings.languageTag))
                }
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.mutateIfActive(sendRequest) {
                    _uiState.update {
                        it.copy(
                            error = "",
                            status = directStrings.runningReadOnlyNativeCommand(),
                            isShowingHistory = false,
                        )
                    }
                }) return@launch
                val terminalOperation = NativeToolChatSender.prepareDirectReadOnlyTerminal(
                    context = getApplication<Application>(),
                    prompt = text,
                )
                if (!sendCoordinator.attachNetwork(
                        request = sendRequest,
                        cancel = { terminalOperation.cancel() },
                        awaitNativeUnwind = terminalOperation::awaitCompletion,
                    )
                ) {
                    terminalOperation.cancel()
                    return@launch
                }
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.claimWorkStartIfActive(sendRequest, terminalOperation::claimStart)) {
                    terminalOperation.cancel()
                    return@launch
                }
                val directResult = runSynchronousDirectRouteWithCancellationCheck {
                    requireNotNull(
                        terminalOperation.executeClaimed(),
                    ) { directStrings.readOnlyNativeCommandUnavailable() }
                }.getOrElse { error ->
                    NativeToolChatSendResult(
                        content = directStrings.nativeTerminalCommandFailed(
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
                currentCoroutineContext().ensureActive()
                if (!sendCoordinator.isActive(sendRequest)) return@launch
                val content = directResult.content
                val directEvents = if (directResult.executedToolCalls > 0) {
                    listOf(
                        ChatUiMessage(
                            id = UUID.randomUUID().toString(),
                            role = AgentEventType.ToolCall.persistedRole,
                            content = "terminal_tool\n$directTerminalCommand",
                            createdAtEpochMs = System.currentTimeMillis(),
                        ),
                        ChatUiMessage(
                            id = UUID.randomUUID().toString(),
                            role = AgentEventType.ToolResult.persistedRole,
                            content = directStrings.nativeReadOnlyCommandCompleted(
                                content = content,
                                modelRequests = directResult.modelRequestCount,
                            ),
                            createdAtEpochMs = System.currentTimeMillis() + 1L,
                        ),
                    )
                } else {
                    emptyList()
                }
                val completed = sendCoordinator.finishIfActive(sendRequest) {
                    if (!conversationStore.updateBlankMessageContent(
                        sessionId = sessionId,
                        messageId = assistantMessageId,
                        newContent = content,
                    )) return@finishIfActive false
                    directEvents.forEach { eventMessage ->
                        conversationStore.insertMessageBefore(
                            sessionId = sessionId,
                            beforeMessageId = assistantMessageId,
                            message = eventMessage.toStoredMessage(),
                        )
                    }
                    _uiState.update { state ->
                        val messagesWithContent = state.messages.map { message ->
                            if (message.id == assistantMessageId) {
                                message.copy(content = content)
                            } else {
                                message
                            }
                        }
                        val finalIndex = messagesWithContent.indexOfFirst { it.id == assistantMessageId }
                        val updated = messagesWithContent.toMutableList().apply {
                            if (finalIndex >= 0) addAll(finalIndex, directEvents) else addAll(directEvents)
                        }
                        state.copy(
                            activeConversationTitle = conversationStore.currentConversation().title,
                            conversationSummaries = loadSummaries(),
                            messages = updated,
                            isSending = false,
                            error = "",
                            status = "",
                        )
                    }
                    true
                }
                if (completed) retainConversationMemory(sessionId, text, content)
                return@launch
            }

            // An agent with device tools always runs in the Hermes agent loop, whatever cloud model it
            // uses. Only agents kept away from the device (tools off, or their own provider) talk to
            // the model directly, and the Play edition, which ships without the Python runtime.
            val directEndpoint = if (routesThroughHermesLoop(deviceToolsAllowed)) {
                null
            } else {
                resolveDirectProviderEndpoint(effectiveSettings)
            }
            val runtime = when {
                directEndpoint != null -> HermesRuntimeManager.RuntimeState(started = true)
                deviceToolsAllowed -> ensureRuntimeReady()
                // Never the Python runtime: it would hand this agent the device tools.
                agent.provider.isBlank() && BackendKind.fromPersistedValue(effectiveSettings.onDeviceBackend) != BackendKind.NONE -> {
                    startSelectedLocalBackendOnly(effectiveSettings)
                    HermesRuntimeManager.RuntimeState(started = true)
                }
                else -> HermesRuntimeManager.RuntimeState(
                    started = false,
                    error = shellStringsFor(effectiveSettings.languageTag).let { shell ->
                        if (agent.provider.isBlank()) {
                            shell.agentNeedsProvider(agent.name)
                        } else {
                            shell.agentProviderUnavailable(
                                agent.name,
                                ProviderPresets.find(agent.provider)?.label ?: agent.provider,
                            )
                        }
                    },
                )
            }
            val endpoint = directEndpoint ?: when {
                deviceToolsAllowed -> resolveChatEndpoint(runtime)
                runtime.started -> resolveChatOnlyLocalEndpoint()
                else -> null
            }
            currentCoroutineContext().ensureActive()
            if (!sendCoordinator.isActive(sendRequest)) return@launch
            if (!runtime.started || endpoint == null) {
                sendCoordinator.finishIfActive(sendRequest) {
                    finalizeOwnedAssistantMessage(
                        sessionId = sessionId,
                        assistantMessageId = assistantMessageId,
                        terminalMessage = currentStrings().failedReplyMessage(),
                    )
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            error = runtime.error ?: "Agent runtime is not ready",
                            status = "",
                        )
                    }
                    true
                }
                return@launch
            }
            if (!sendCoordinator.mutateIfActive(sendRequest) {
                _uiState.update {
                    it.copy(
                        status = "Checking ${endpoint.debugLabel()} before sending…",
                        error = "",
                    )
                }
            }) return@launch

            val userContentParts = runCatching { buildUserContentParts(text, attachments) }.getOrElse { error ->
                sendCoordinator.finishIfActive(sendRequest) {
                    finalizeOwnedAssistantMessage(
                        sessionId = sessionId,
                        assistantMessageId = assistantMessageId,
                        terminalMessage = currentStrings().failedReplyMessage(),
                    )
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            error = error.message ?: error.javaClass.simpleName,
                            status = "",
                        )
                    }
                    true
                }
                return@launch
            }
            // The shared memory stays on the main route. An agent without device tools may answer
            // from another provider: it must neither read this memory nor write facts into it,
            // because recalled facts reach the system prompt of an agent that does have tools.
            val memoryContext = if (deviceToolsAllowed) recallConversationMemoryContext(text) else ""

            currentCoroutineContext().ensureActive()
            if (!sendCoordinator.mutateIfActive(sendRequest) {
                _uiState.update {
                    it.copy(
                        error = "",
                        status = endpoint.streamingStatus(attachments.isNotEmpty()),
                        isShowingHistory = false,
                    )
                }
            }) return@launch

            // An agent on its own cloud provider has no tools on its plain chat route, so a message about
            // the Library or the Calendar goes through the tool-calling client instead, limited to those
            // two tools (each change still waits for the approval card). Everything else stays plain.
            val appToolsRoute = pinnedAgentAppToolsRoute(
                directProvider = endpoint.directProvider,
                nativeToolCalling = endpoint.nativeToolCalling,
                chatCompletions = endpoint.apiMode == EndpointApiMode.CHAT_COMPLETIONS,
                deviceToolsAllowed = deviceToolsAllowed,
                isMain = agent.isMain,
                text = text,
                recent = NativeBrainTools.recentOf(priorConversationMessages),
            )
            if (endpoint.nativeToolCalling || appToolsRoute) {
                val nativeOperation = NativeToolChatSender.prepareSend(
                    context = getApplication<Application>(),
                    baseUrl = endpoint.baseUrl,
                    modelName = endpoint.modelName,
                    apiKey = endpoint.apiKey,
                    providerId = endpoint.providerId,
                    sessionId = sessionId,
                    userText = text,
                    userContentParts = userContentParts,
                    priorMessages = priorConversationMessages,
                    relevantMemoryContext = memoryContext,
                    personaOverride = effectiveSettings.customSystemPrompt.takeUnless { agent.isMain && chatDirectives.isBlank() },
                    appToolsOnly = appToolsRoute,
                    onEvent = event@ { event ->
                        appendOwnedToolActivity(sendCoordinator, sendRequest, conversationStore, _uiState, event)
                    },
                )
                if (!sendCoordinator.attachNetwork(
                        request = sendRequest,
                        cancel = { nativeOperation.cancel() },
                        awaitNativeUnwind = nativeOperation::awaitCompletion,
                    )
                ) {
                    nativeOperation.cancel()
                    return@launch
                }
                runCatching {
                    currentCoroutineContext().ensureActive()
                    if (appToolsRoute) {
                        // The same checks the plain route makes before it reaches a cloud provider.
                        RemoteProcessingConsentStore.requireRemoteConsentFor(getApplication<Application>(), effectiveSettings)
                        HermesNetworkPolicy.requireExternalNetworkAllowed(
                            getApplication<Application>(),
                            endpoint.baseUrl,
                            actionLabel = "chat request",
                        )
                    }
                    if (!sendCoordinator.claimWorkStartIfActive(sendRequest, nativeOperation::claimStart)) {
                        nativeOperation.cancel()
                        return@runCatching
                    }
                    val result = runSynchronousDirectRouteWithCancellationCheck {
                        nativeOperation.executeClaimed()
                    }.getOrThrow()
                    currentCoroutineContext().ensureActive()
                    val completed = sendCoordinator.finishIfActive(sendRequest) {
                        if (!conversationStore.updateBlankMessageContent(
                            sessionId = sessionId,
                            messageId = assistantMessageId,
                            newContent = result.content,
                        )) return@finishIfActive false
                        _uiState.update { state ->
                            state.copy(
                                activeConversationTitle = conversationStore.currentConversation().title,
                                conversationSummaries = loadSummaries(),
                                messages = state.messages.map { message ->
                                    if (message.id == assistantMessageId) {
                                        message.copy(content = result.content)
                                    } else {
                                        message
                                    }
                                },
                                isSending = false,
                                status = "",
                            )
                        }
                        true
                    }
                    if (completed) retainConversationMemory(sessionId, text, result.content)
                }.onFailure { error ->
                    val failureMessage = endpoint.failureMessage(error.message ?: error.javaClass.simpleName)
                    sendCoordinator.finishIfActive(sendRequest) {
                        finalizeOwnedAssistantMessage(
                            sessionId = sessionId,
                            assistantMessageId = assistantMessageId,
                            terminalMessage = currentStrings().failedReplyMessage(),
                        )
                        _uiState.update { state ->
                            state.copy(
                                isSending = false,
                                error = failureMessage,
                                status = "",
                            )
                        }
                        true
                    }
                }
                return@launch
            }

            val client = HermesSseClient(
                baseUrl = endpoint.baseUrl,
                apiKey = endpoint.apiKey,
                includeToolActivity = !com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION && !endpoint.directProvider,
                networkGuard = { url ->
                    RemoteProcessingConsentStore.requireRemoteConsentFor(getApplication<Application>(), effectiveSettings)
                    HermesNetworkPolicy.requireExternalNetworkAllowed(
                        getApplication<Application>(),
                        url,
                        actionLabel = "chat request",
                    )
                },
            )
            if (!sendCoordinator.attachNetwork(sendRequest, client::cancel)) return@launch
            currentCoroutineContext().ensureActive()
            if (!sendCoordinator.isActive(sendRequest)) return@launch
            val appSettings = AppSettingsStore(getApplication<Application>()).load()
            val customSystemPrompt = effectiveSettings.customSystemPrompt
            val cacheResendEnabled = McpPromptCacheResendPolicy.shouldResendCachedContext(
                providerId = endpoint.providerId,
                settings = McpSettingsStore(getApplication<Application>()).load(),
            )
            val apiMaxTokens = if (appSettings.apiGenerationKnobsEnabled) {
                AppSettings.normalizeLocalModelMaxTokens(appSettings.localModelMaxTokens).takeIf { it > 0 }
            } else {
                null
            }
            val apiTopP = if (appSettings.apiGenerationKnobsEnabled) {
                AppSettings.normalizeLocalModelTopP(appSettings.localModelTopP)
            } else {
                null
            }
            val apiTemperature = if (appSettings.apiGenerationKnobsEnabled) {
                AppSettings.normalizeLocalModelTemperature(appSettings.localModelTemperature)
            } else {
                null
            }
            val suppressLocalLlamaReasoning = shouldSuppressLocalLlamaReasoning(
                providerId = endpoint.providerId,
                runtimeLane = appSettings.llamaCppRuntimeLane,
            )
            val request = ChatCompletionRequest(
                model = endpoint.modelName,
                messages = buildChatRequestMessages(
                    userText = text,
                    userContentParts = userContentParts,
                    customSystemPrompt = customSystemPrompt,
                    priorMessages = if (transcriptIsNew) buildPriorChatRequestMessages(snapshot.messages, whole = true) else priorConversationMessages,
                    memoryContext = memoryContext,
                    cacheResendEnabled = cacheResendEnabled,
                    wholeHistory = transcriptIsNew,
                ),
                stream = true,
                sessionId = agentSessionId,
                maxTokens = apiMaxTokens,
                topP = apiTopP,
                temperature = apiTemperature,
                reasoningFormat = if (suppressLocalLlamaReasoning) "none" else null,
                chatTemplateEnableThinking = if (suppressLocalLlamaReasoning) false else null,
            )
            val handleStreamFailure: (String) -> Unit = { error ->
                if (mayReplayFailedStream(client.receivedToolActivity, agentEndpoint = deviceToolsAllowed && !endpoint.directProvider)) {
                    if (sendCoordinator.isActive(sendRequest)) tryNonStreamingEndpointFallback(
                        endpoint, request, sendRequest, error, effectiveSettings,
                    )
                } else {
                    sendCoordinator.finishIfActive(sendRequest) {
                        // Say what actually went wrong; the long warning about replays only fits when tools may have run.
                        val detail = sanitizeStreamFailureDetail(error).trim().take(300)
                        val message = when {
                            !client.receivedToolActivity && detail.isNotBlank() -> endpoint.failureMessage(detail)
                            detail.isNotBlank() -> currentStrings().toolStreamInterrupted() + "\n" + detail
                            else -> currentStrings().toolStreamInterrupted()
                        }
                        finalizeOwnedAssistantMessage(sessionId, assistantMessageId, message)
                        _uiState.update { it.copy(isSending = false, error = message, status = "") }
                        true
                    }
                }
            }
            runCatching {
                val onDelta: (String) -> Unit = onDelta@ { delta ->
                    sendCoordinator.mutateIfActive(sendRequest) { ownedRequest ->
                        // Keep each request's stream buffer isolated; throttle disk writes to avoid jank.
                        if (ownedRequest.streamBuffer == null) {
                            ownedRequest.streamBuffer = StringBuilder(
                                conversationStore.loadConversation(sessionId)
                                    ?.messages
                                    ?.firstOrNull { it.id == assistantMessageId }
                                    ?.content
                                    .orEmpty(),
                            )
                        }
                        ownedRequest.streamBuffer?.append(delta)
                        val now = System.currentTimeMillis()
                        if (now - ownedRequest.lastStreamPersistMs >= STREAM_PERSIST_INTERVAL_MS) {
                            ownedRequest.lastStreamPersistMs = now
                            val persistedSnapshot = ownedRequest.streamBuffer?.toString().orEmpty()
                            conversationStore.updateMessageContentInMemory(
                                sessionId = sessionId,
                                messageId = assistantMessageId,
                                newContent = persistedSnapshot,
                            )
                            conversationStore.flushCacheToDisk()
                        }
                        _uiState.update { state ->
                            state.copy(
                                messages = state.messages.map { message ->
                                    if (message.id == assistantMessageId) {
                                        message.copy(content = message.content + delta)
                                    } else {
                                        message
                                    }
                                },
                            )
                        }
                    }
                }
                val onComplete: () -> Unit = onComplete@ {
                    var assistantContent = ""
                    var hasAssistantContent = false
                    val completed = sendCoordinator.finishIfActive(sendRequest) { ownedRequest ->
                        val streamedContent = ownedRequest.streamBuffer?.toString()
                            ?: conversationStore.loadConversation(sessionId)
                                ?.messages
                                ?.firstOrNull { it.id == assistantMessageId }
                                ?.content
                                .orEmpty()
                        val resolution = resolveAssistantCompletion(
                            streamedContent = streamedContent,
                            localizedFailureMessage = currentStrings().failedReplyMessage(),
                        )
                        assistantContent = resolution.content
                        hasAssistantContent = resolution.hasAssistantContent
                        conversationStore.updateMessageContent(
                            sessionId = sessionId,
                            messageId = assistantMessageId,
                            newContent = resolution.content,
                        )
                        ownedRequest.streamBuffer = null
                        _uiState.update { state ->
                            state.copy(
                                activeConversationTitle = conversationStore.currentConversation().title,
                                conversationSummaries = loadSummaries(),
                                messages = state.messages.map { message ->
                                    if (message.id == assistantMessageId) {
                                        message.copy(content = resolution.content)
                                    } else {
                                        message
                                    }
                                },
                                isSending = false,
                                error = if (resolution.hasAssistantContent) "" else resolution.content,
                                status = "",
                            )
                        }
                        true
                    }
                    if (completed && hasAssistantContent) {
                        conversationStore.markTranscriptKnown(sessionId)
                        retainConversationMemory(sessionId, text, assistantContent)
                    }
                }
                val onError = handleStreamFailure
                val onToolActivity: (HermesToolActivity) -> Unit = { event ->
                    if (!com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) appendOwnedToolActivity(
                        sendCoordinator, sendRequest, conversationStore, _uiState, event.toTimelineEvent(),
                        eventId = "tool-$assistantMessageId-${event.callId}-${event.phase}",
                    )
                }
                val onStatus: (String) -> Unit = { status ->
                    sendCoordinator.mutateIfActive(sendRequest) {
                        _uiState.update {
                            it.copy(status = "${endpoint.debugLabel()}: $status")
                        }
                    }
                }
                if (endpoint.apiMode == EndpointApiMode.RESPONSES) {
                    client.streamResponse(
                        request = request,
                        onDelta = onDelta,
                        onComplete = onComplete,
                        onError = onError,
                        onStatus = onStatus,
                        onToolActivity = onToolActivity,
                    )
                } else {
                    client.streamChatCompletion(
                        request = request,
                        onDelta = onDelta,
                        onComplete = onComplete,
                        onError = onError,
                        onStatus = onStatus,
                        onToolActivity = onToolActivity,
                    )
                }
            }.onFailure { error ->
                val message = error.message ?: error.javaClass.simpleName
                handleStreamFailure(message)
            }
        }
        sendJob.invokeOnCompletion {
            sendCoordinator.jobCompleted(sendRequest) { request ->
                request.streamBuffer = null
                finalizeOwnedAssistantMessage(
                    sessionId = request.sessionId,
                    assistantMessageId = request.assistantMessageId,
                    terminalMessage = currentStrings().failedReplyMessage(),
                )
                _uiState.update {
                    it.copy(
                        isSending = false,
                        status = "",
                    )
                }
            }
        }
        if (!sendCoordinator.attachJob(sendRequest, sendJob::cancel)) {
            sendJob.cancel()
            return
        }
        sendJob.start()
    }

    private fun tryNonStreamingEndpointFallback(
        endpoint: ChatEndpoint,
        request: ChatCompletionRequest,
        sendRequest: ChatSendRequestCoordinator.Request,
        streamError: String,
        effectiveSettings: AppSettings,
    ): Boolean {
        if (endpoint.nativeToolCalling || !sendCoordinator.isActive(sendRequest)) {
            return false
        }
        if (!sendCoordinator.mutateIfActive(sendRequest) {
            _uiState.update {
                it.copy(
                    status = "${endpoint.debugLabel()}: stream issue detected; retrying non-stream request…",
                    error = "",
                )
            }
        }) return false
        val sessionId = sendRequest.sessionId
        val assistantMessageId = sendRequest.assistantMessageId
        var completedContent = ""
        return runCatching {
            val fallbackTransport = RequestOwnedHttpTransport()
            if (!sendCoordinator.attachNetwork(sendRequest, fallbackTransport::cancel)) {
                return@runCatching false
            }
            val fallbackClient = HermesApiClient(
                baseUrl = endpoint.baseUrl,
                apiKey = endpoint.apiKey,
                httpClient = fallbackTransport.client,
                networkGuard = { url ->
                    RemoteProcessingConsentStore.requireRemoteConsentFor(getApplication<Application>(), effectiveSettings)
                    HermesNetworkPolicy.requireExternalNetworkAllowed(
                        getApplication<Application>(),
                        url,
                        actionLabel = "chat fallback request",
                    )
                },
            )
            val result = if (endpoint.apiMode == EndpointApiMode.RESPONSES) {
                fallbackClient.createResponse(request.copy(stream = false))
            } else {
                fallbackClient.createChatCompletion(request.copy(stream = false))
            }
            val content = if (endpoint.apiMode == EndpointApiMode.RESPONSES) {
                extractAssistantContentFromResponse(result.rawBody)
            } else {
                extractAssistantContentFromChatCompletion(result.rawBody)
            }
            require(content.isNotBlank()) {
                "Non-stream endpoint returned no assistant text"
            }
            val completed = sendCoordinator.finishIfActive(sendRequest) { ownedRequest ->
                // A fallback is the completed result for this still-owned request. Replace any
                // partial SSE snapshot; Stop or request B cannot reach this mutation because they
                // participate in the same ownership transition.
                conversationStore.updateMessageContent(
                    sessionId = sessionId,
                    messageId = assistantMessageId,
                    newContent = content,
                )
                ownedRequest.streamBuffer = null
                _uiState.update { state ->
                    state.copy(
                        activeConversationTitle = conversationStore.currentConversation().title,
                        conversationSummaries = loadSummaries(),
                        messages = state.messages.map { message ->
                            if (message.id == assistantMessageId) {
                                message.copy(content = content)
                            } else {
                                message
                            }
                        },
                        isSending = false,
                        error = "",
                        status = "${endpoint.debugLabel()}: recovered with non-stream request after SSE failed.",
                    )
                }
                completedContent = content
                true
            }
            if (completed) {
                retainConversationMemory(
                    sessionId,
                    request.messages.lastOrNull { it.role == "user" }?.content.orEmpty(),
                    completedContent,
                )
            }
            completed
        }.getOrElse { fallbackError ->
            sendCoordinator.finishIfActive(sendRequest) {
                finalizeOwnedAssistantMessage(
                    sessionId = sessionId,
                    assistantMessageId = assistantMessageId,
                    terminalMessage = currentStrings().failedReplyMessage(),
                )
                _uiState.update {
                    it.copy(
                        isSending = false,
                        error = endpoint.failureMessage(
                            "Streaming failed: $streamError. Non-stream fallback also failed: " +
                                (fallbackError.message ?: fallbackError.javaClass.simpleName),
                        ),
                        status = "",
                    )
                }
                true
            }
            false
        }
    }

    private data class ChatEndpoint(
        val baseUrl: String,
        val apiKey: String?,
        val modelName: String,
        val nativeToolCalling: Boolean = false,
        val apiMode: EndpointApiMode = EndpointApiMode.CHAT_COMPLETIONS,
        val directProvider: Boolean = false,
        val providerId: String = "",
    )

    private enum class EndpointApiMode {
        CHAT_COMPLETIONS,
        RESPONSES,
    }

    private fun ChatEndpoint.streamingStatus(hasAttachments: Boolean): String {
        val action = if (hasAttachments) "Agent is reading the image" else "Agent is replying"
        return if (nativeToolCalling) {
            "$action on-device…"
        } else {
            "$action via ${endpointHostLabel(baseUrl)}…"
        }
    }

    private fun ChatEndpoint.failureMessage(message: String): String {
        val clean = message.ifBlank { "Endpoint request failed" }
        if (nativeToolCalling || !clean.looksLikeEndpointDisconnect()) {
            return clean
        }
        return "$clean Agent normalizes raw hosts, /v1 URLs, and /v1/chat/completions URLs, but the host must still be reachable, the model name must match the server exactly, and streaming endpoints must stay open until [DONE]."
    }

    private fun ChatEndpoint.debugLabel(): String {
        val mode = when {
            nativeToolCalling -> "on-device"
            apiMode == EndpointApiMode.RESPONSES -> "responses"
            directProvider -> "provider"
            else -> "endpoint"
        }
        return "$mode ${endpointHostLabel(baseUrl)} · $modelName"
    }

    private fun String.looksLikeEndpointDisconnect(): Boolean {
        val lower = lowercase()
        return listOf("timeout", "closed", "reset", "disconnect", "unexpected end", "[done]", "sse", "stream").any { token ->
            lower.contains(token)
        }
    }

    private fun endpointHostLabel(baseUrl: String): String {
        val normalizedBaseUrl = runCatching { HermesEndpointUrl.normalizeBaseUrl(baseUrl) }.getOrDefault(baseUrl)
        return runCatching {
            val uri = URI(normalizedBaseUrl)
            val host = uri.host.orEmpty().ifBlank { normalizedBaseUrl }
            val port = uri.port.takeIf { it > 0 }?.let { ":$it" }.orEmpty()
            "$host$port"
        }.getOrDefault(normalizedBaseUrl)
            .replace("https://", "")
            .replace("http://", "")
            .take(64)
    }

    private fun resolveChatEndpoint(runtime: HermesRuntimeManager.RuntimeState): ChatEndpoint? {
        if (HermesRuntimeManager.remoteStopRequiresAppRestart()) {
            return null
        }
        val selectedLocalBackend = BackendKind.fromPersistedValue(
            AppSettingsStore(getApplication<Application>()).load().onDeviceBackend,
        )
        val localBackend = OnDeviceBackendManager.currentStatus()
        if (!chatRuntimeRoutingAllowed(localBackend)) {
            return null
        }
        if (shouldPreferLocalChatEndpoint(selectedLocalBackend, localBackend)) {
            return ChatEndpoint(
                baseUrl = HermesEndpointUrl.normalizeBaseUrl(localBackend.baseUrl),
                modelName = localBackend.modelName,
                apiKey = localBackend.apiKey.takeIf { it.isNotBlank() },
                nativeToolCalling = true,
                providerId = localBackend.backendKind.persistedValue,
            )
        }
        if (!runtimeCanProvideRemoteChatEndpoint(runtime)) {
            return null
        }
        val runtimeBaseUrl = runtime.baseUrl?.takeIf { it.isNotBlank() } ?: return null
        val normalizedRuntimeBaseUrl = runCatching {
            HermesEndpointUrl.normalizeBaseUrl(runtimeBaseUrl)
        }.getOrNull() ?: return null
        return ChatEndpoint(
            baseUrl = normalizedRuntimeBaseUrl,
            apiKey = runtime.apiKey,
            modelName = runtime.modelName ?: "hermes-agent-android",
            providerId = AppSettingsStore(getApplication<Application>()).load().provider,
        )
    }

    /** The selected on-device model as plain chat: no tool schema reaches the model. */
    private fun resolveChatOnlyLocalEndpoint(): ChatEndpoint? {
        if (HermesRuntimeManager.remoteStopRequiresAppRestart()) return null
        val localBackend = OnDeviceBackendManager.currentStatus()
        if (!chatRuntimeRoutingAllowed(localBackend)) return null
        val selected = BackendKind.fromPersistedValue(AppSettingsStore(getApplication<Application>()).load().onDeviceBackend)
        if (!shouldPreferLocalChatEndpoint(selected, localBackend)) return null
        return ChatEndpoint(
            baseUrl = HermesEndpointUrl.normalizeBaseUrl(localBackend.baseUrl),
            modelName = localBackend.modelName,
            apiKey = localBackend.apiKey.takeIf { it.isNotBlank() },
            nativeToolCalling = false,
            providerId = localBackend.backendKind.persistedValue,
        )
    }

    private fun routesThroughHermesLoop(deviceToolsAllowed: Boolean): Boolean =
        hermesLoopRoute(deviceToolsAllowed, com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION)

    private fun resolveDirectProviderEndpoint(
        settings: AppSettings = AppSettingsStore(getApplication<Application>()).load(),
    ): ChatEndpoint? {
        if (HermesRuntimeManager.remoteStopRequiresAppRestart()) {
            return null
        }
        if (!chatRuntimeRoutingAllowed(OnDeviceBackendManager.currentStatus())) {
            return null
        }
        if (settings.offlineAirplaneMode || BackendKind.fromPersistedValue(settings.onDeviceBackend) != BackendKind.NONE) {
            return null
        }
        val provider = settings.provider.trim().lowercase()
        val playCustomProvider = com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION && provider == "custom"
        if (!usesDirectOpenAiCompatibleTransport(provider) && !playCustomProvider) {
            return null
        }
        if (provider == com.mobilefork.hermesagent.freemodels.FreeModels.PROVIDER) {
            return ChatEndpoint(
                baseUrl = HermesEndpointUrl.normalizeBaseUrl(com.mobilefork.hermesagent.freemodels.FreeModelsRouter.address(getApplication<Application>())),
                apiKey = null,
                modelName = com.mobilefork.hermesagent.freemodels.FreeModels.MODEL,
                directProvider = true,
                providerId = provider,
            )
        }
        val preset = ProviderPresets.find(provider)
        val baseUrl = settings.baseUrl.ifBlank { preset?.baseUrl.orEmpty() }
        val modelName = settings.model.ifBlank { preset?.modelHint.orEmpty() }
        if (baseUrl.isBlank() || modelName.isBlank()) {
            return null
        }
        val apiKey = SecureSecretsStore(getApplication<Application>()).loadApiKey(provider)
        if (apiKey.isBlank() && !playCustomProvider) {
            return null
        }
        return ChatEndpoint(
            baseUrl = HermesEndpointUrl.normalizeBaseUrl(baseUrl),
            apiKey = apiKey,
            modelName = modelName,
            apiMode = if (provider in RESPONSES_API_PROVIDERS) EndpointApiMode.RESPONSES else EndpointApiMode.CHAT_COMPLETIONS,
            nativeToolCalling = com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION,
            directProvider = true,
            providerId = provider,
        )
    }

    private fun ensureRuntimeReady(): HermesRuntimeManager.RuntimeState {
        val current = HermesRuntimeManager.currentState()
        val localStatus = OnDeviceBackendManager.currentStatus()
        val selectedLocalBackend = BackendKind.fromPersistedValue(
            AppSettingsStore(getApplication<Application>()).load().onDeviceBackend,
        )
        if (
            shouldReuseCachedRuntime(
                selectedLocalBackend = selectedLocalBackend,
                localBackendStatus = localStatus,
                runtimeStarted = current.started,
                runtimeBaseUrl = current.baseUrl,
                endpointAvailable = resolveChatEndpoint(current) != null,
            )
        ) {
            return current
        }
        return HermesRuntimeManager.ensureStarted(getApplication())
    }

    private fun retainConversationMemory(sessionId: String, userText: String, assistantText: String) {
        if (com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) return
        if (!agentForConversation(sessionId).usesDeviceTools) return
        val fact = conversationMemoryFact(sessionId, userText, assistantText)
        if (fact.isBlank()) {
            return
        }
        runCatching {
            NativeBridgeInvoker.performMemoryAction(
                context = getApplication<Application>(),
                action = "retain",
                arguments = JSONObject()
                    .put("content", fact)
                    .put("source", "chat")
                    .put("category", "conversation")
                    .put("tags", JSONArray().put("conversation").put("auto_recall")),
            )
        }
    }

    private fun recallConversationMemoryContext(userText: String): String {
        if (com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION) return ""
        purgeWrongAccessMemoriesOnce()
        return runCatching {
            JSONObject(
                NativeBridgeInvoker.performMemoryAction(
                    context = getApplication<Application>(),
                    action = "relevant_context",
                    arguments = JSONObject()
                        .put("query", userText)
                        .put("limit", 6)
                        .put("max_chars", 1600),
                    reinforceRecall = false,
                ),
            ).optString("system_prompt_context")
        }.getOrDefault("")
            .lineSequence()
            .filterNot(WrongAccessClaims::memoryLineDenies)
            .joinToString("\n")
            .trim()
    }

    /** Removes memories saved while the agent wrongly claimed it had no Library or Calendar access. */
    private fun purgeWrongAccessMemoriesOnce() {
        if (wrongAccessMemoriesPurged) return
        wrongAccessMemoriesPurged = true
        runCatching {
            val context = getApplication<Application>()
            val listed = JSONObject(
                NativeBridgeInvoker.performMemoryAction(
                    context = context,
                    action = "list",
                    arguments = JSONObject().put("limit", 500),
                    reinforceRecall = false,
                ),
            ).optJSONArray("memories") ?: return@runCatching
            for (index in 0 until listed.length()) {
                val entry = listed.optJSONObject(index) ?: continue
                val id = entry.optString("id")
                if (id.isNotBlank() && WrongAccessClaims.memoryLineDenies(entry.optString("content"))) {
                    NativeBridgeInvoker.performMemoryAction(
                        context = context,
                        action = "delete",
                        arguments = JSONObject().put("memory_id", id),
                        reinforceRecall = false,
                    )
                }
            }
        }
    }

    private fun buildState(
        activeConversationId: String = conversationStore.currentSessionId(),
        messages: List<ChatUiMessage> = conversationStore.currentConversationMessages().toUiMessages(),
        isShowingHistory: Boolean = false,
        status: String = "",
    ): ChatUiState {
        val conversation = conversationStore.loadConversation(activeConversationId) ?: conversationStore.currentConversation()
        return ChatUiState(
            activeConversationId = conversation.sessionId,
            activeConversationTitle = conversation.title,
            conversationSummaries = loadSummaries(),
            isShowingHistory = isShowingHistory,
            messages = messages,
            status = status,
        )
    }

    private fun loadSummaries(): List<ChatConversationSummary> {
        // Newest first, after the ones the person pinned.
        return conversationStore.listConversationSummaries().sortedByDescending { it.pinned }.map { summary ->
            ChatConversationSummary(
                id = summary.sessionId,
                title = summary.title,
                preview = summary.preview,
                updatedLabel = conversationMoment(summary.updatedAtEpochMs),
                messageCount = summary.messageCount,
                isDefaultTitle = summary.isDefaultTitle,
                agentId = summary.primaryAgentId,
                isGroup = summary.isGroup,
                memberIds = summary.agentIds,
                groupAvatarPath = summary.groupAvatarPath,
                needsUser = summary.needsUser,
                pinned = summary.pinned,
            )
        }
    }

    /**
     * Answers one message with the agent on the linked desktop instead of the one on this phone. Runs on the
     * send job's IO thread and ends only when the desktop's turn does. Every change to the chat goes through
     * the coordinator, so Stop and switching conversations work as they do for the phone's own agent.
     */
    private fun runDesktopTurn(
        sendRequest: ChatSendRequestCoordinator.Request,
        sessionId: String,
        assistantMessageId: String,
        text: String,
        link: com.mobilefork.hermesagent.desktop.DesktopLink,
        key: String,
    ) {
        val app = getApplication<Application>()
        val client = com.mobilefork.hermesagent.desktop.RemoteGatewayClient(
            baseUrl = link.url,
            key = key,
            networkGuard = { url -> HermesNetworkPolicy.requireExternalNetworkAllowed(app, url, "desktop chat") },
        )
        val turn = com.mobilefork.hermesagent.desktop.DesktopTurn(client)
        if (!sendCoordinator.attachNetwork(sendRequest, turn::cancel)) return
        val desktopName = link.name.ifBlank { "desktop" }
        sendCoordinator.mutateIfActive(sendRequest) {
            _uiState.update { it.copy(status = "Asking $desktopName…") }
        }
        turn.run(
            sessionId = sessionId,
            text = text,
            listener = object : com.mobilefork.hermesagent.desktop.DesktopTurnListener {
                override fun onDelta(text: String) {
                    sendCoordinator.mutateIfActive(sendRequest) { ownedRequest ->
                        if (ownedRequest.streamBuffer == null) ownedRequest.streamBuffer = StringBuilder()
                        ownedRequest.streamBuffer?.append(text)
                        val now = System.currentTimeMillis()
                        if (now - ownedRequest.lastStreamPersistMs >= STREAM_PERSIST_INTERVAL_MS) {
                            ownedRequest.lastStreamPersistMs = now
                            conversationStore.updateMessageContentInMemory(
                                sessionId = sessionId,
                                messageId = assistantMessageId,
                                newContent = ownedRequest.streamBuffer?.toString().orEmpty(),
                            )
                            conversationStore.flushCacheToDisk()
                        }
                        _uiState.update { state ->
                            state.copy(
                                status = "",
                                messages = state.messages.map { message ->
                                    if (message.id == assistantMessageId) message.copy(content = message.content + text) else message
                                },
                            )
                        }
                    }
                }

                override fun onToolStarted(name: String, preview: String) {
                    sendCoordinator.mutateIfActive(sendRequest) {
                        val event = ChatUiMessage(
                            id = UUID.randomUUID().toString(),
                            role = AgentEventType.ToolCall.persistedRole,
                            content = if (preview.isBlank()) name else "$name\n$preview",
                            createdAtEpochMs = System.currentTimeMillis(),
                        )
                        conversationStore.insertMessageBefore(sessionId, assistantMessageId, event.toStoredMessage())
                        _uiState.update { state ->
                            val index = state.messages.indexOfFirst { it.id == assistantMessageId }
                            state.copy(
                                status = "Running $name…",
                                messages = state.messages.toMutableList().apply {
                                    if (index >= 0) add(index, event) else add(event)
                                },
                            )
                        }
                    }
                }

                override fun onToolFinished(name: String, failed: Boolean) {
                    sendCoordinator.mutateIfActive(sendRequest) {
                        _uiState.update { it.copy(status = "") }
                    }
                }

                override fun onCompleted(content: String) {
                    var finalText = ""
                    val completed = sendCoordinator.finishIfActive(sendRequest) { ownedRequest ->
                        finalText = content.ifBlank { ownedRequest.streamBuffer?.toString().orEmpty() }
                            .ifBlank { currentStrings().failedReplyMessage() }
                        conversationStore.updateMessageContent(
                            sessionId = sessionId,
                            messageId = assistantMessageId,
                            newContent = finalText,
                        )
                        ownedRequest.streamBuffer = null
                        _uiState.update { state ->
                            state.copy(
                                activeConversationTitle = conversationStore.currentConversation().title,
                                conversationSummaries = loadSummaries(),
                                messages = state.messages.map { message ->
                                    if (message.id == assistantMessageId) message.copy(content = finalText) else message
                                },
                                isSending = false,
                                error = "",
                                status = "",
                            )
                        }
                        true
                    }
                    if (completed) retainConversationMemory(sessionId, text, finalText)
                }

                override fun onFailed(message: String) {
                    sendCoordinator.finishIfActive(sendRequest) {
                        finalizeOwnedAssistantMessage(sessionId, assistantMessageId, message)
                        _uiState.update { it.copy(isSending = false, error = message, status = "") }
                        true
                    }
                }
            },
        )
    }

    private fun persistMessages(sessionId: String, vararg messages: ChatUiMessage) {
        conversationStore.upsertMessages(
            sessionId = sessionId,
            messages = messages.map { message -> message.toStoredMessage() },
        )
    }

    private fun currentStrings() = AppSettingsStore(getApplication<Application>()).load().let { settings ->
        hermesStringsFor(AppLanguage.fromTag(settings.languageTag))
    }

    private fun finalizeOwnedAssistantMessage(
        sessionId: String,
        assistantMessageId: String,
        terminalMessage: String,
    ) {
        if (sessionId.isBlank() || assistantMessageId.isBlank() || terminalMessage.isBlank()) return
        // The caller holds this request's coordinator transition. It is therefore safe—and
        // necessary—to replace streamed partial text with Stop/failure, while a stale callback
        // cannot enter this path after another request or completion has won ownership.
        persistOwnedAssistantTerminal(
            sessionId = sessionId,
            assistantMessageId = assistantMessageId,
            terminalMessage = terminalMessage,
        )
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { message ->
                    if (message.id == assistantMessageId) {
                        message.copy(content = terminalMessage)
                    } else {
                        message
                    }
                },
            )
        }
    }

    private fun persistOwnedAssistantTerminal(
        sessionId: String,
        assistantMessageId: String,
        terminalMessage: String,
    ) {
        if (sessionId.isBlank() || assistantMessageId.isBlank() || terminalMessage.isBlank()) return
        conversationStore.updateMessageContent(
            sessionId = sessionId,
            messageId = assistantMessageId,
            newContent = terminalMessage,
        )
    }

    private fun ChatUiMessage.toStoredMessage(): StoredConversationMessage = StoredConversationMessage(
        id = id,
        role = role,
        content = content,
        createdAtEpochMs = createdAtEpochMs,
        senderKind = if (senderAgentId.isNotBlank()) AGENT_SENDER_KIND else "",
        senderId = senderAgentId,
        reaction = reaction,
        attachments = attachments.map { attachment ->
            StoredConversationAttachment(
                uri = attachment.uri,
                displayName = attachment.displayName,
                mimeType = attachment.mimeType,
                sizeBytes = attachment.sizeBytes,
            )
        },
    )

    private data class AttachmentDetails(
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
    )

    private fun queryAttachmentDetails(uri: Uri): AttachmentDetails {
        val app = getApplication<Application>()
        var displayName = uri.lastPathSegment ?: "image"
        var sizeBytes = 0L
        if (uri.scheme == "file") {
            uri.path?.let(::File)?.let { file ->
                displayName = file.name.ifBlank { displayName }
                sizeBytes = file.length().coerceAtLeast(0L)
            }
        }
        runCatching { app.contentResolver.query(uri, null, null, null, null) }.getOrNull()?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex >= 0) {
                    displayName = cursor.getString(nameIndex) ?: displayName
                }
                if (sizeIndex >= 0) {
                    sizeBytes = cursor.getLong(sizeIndex).coerceAtLeast(0L)
                }
            }
        }
        val mimeType = runCatching { app.contentResolver.getType(uri) }.getOrNull().orEmpty().ifBlank {
            when (displayName.substringAfterLast('.', "").lowercase()) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                else -> "image/*"
            }
        }
        return AttachmentDetails(displayName = displayName, mimeType = mimeType, sizeBytes = sizeBytes)
    }

    private fun buildUserContentParts(text: String, attachments: List<ChatAttachment>): List<ChatContentPart> {
        if (attachments.isEmpty()) {
            return emptyList()
        }
        val parts = mutableListOf<ChatContentPart>()
        if (text.isNotBlank()) {
            parts += ChatContentPart(type = "text", text = text)
        }
        attachments.forEach { attachment ->
            parts += ChatContentPart(
                type = "image_url",
                imageUrl = readAttachmentAsDataUrl(attachment),
            )
        }
        return parts
    }

    private fun readAttachmentAsDataUrl(attachment: ChatAttachment): String {
        val app = getApplication<Application>()
        val uri = Uri.parse(attachment.uri)
        val mimeType = attachment.mimeType.ifBlank {
            app.contentResolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
        }
        val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalArgumentException("Unable to read ${attachment.displayName}")
        require(bytes.isNotEmpty()) { "Selected image ${attachment.displayName} is empty" }
        return "data:$mimeType;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun List<StoredConversationMessage>.toUiMessages(): List<ChatUiMessage> {
        return map { message ->
            ChatUiMessage(
                id = message.id,
                role = message.role,
                content = message.content,
                createdAtEpochMs = message.createdAtEpochMs,
                senderAgentId = message.senderId.takeIf { message.senderKind == AGENT_SENDER_KIND }.orEmpty(),
                reaction = message.reaction,
                attachments = message.attachments.map { attachment ->
                    ChatAttachment(
                        uri = attachment.uri,
                        displayName = attachment.displayName,
                        mimeType = attachment.mimeType,
                        sizeBytes = attachment.sizeBytes,
                    )
                },
            )
        }
    }
}

internal fun chatRuntimeRoutingAllowed(localBackendStatus: LocalBackendStatus): Boolean {
    return !localBackendStatus.requiresAppRestart
}

internal fun shouldPreferLocalChatEndpoint(
    selectedLocalBackend: BackendKind,
    localBackendStatus: LocalBackendStatus,
): Boolean {
    return selectedLocalBackend != BackendKind.NONE &&
        localBackendStatus.backendKind == selectedLocalBackend &&
        localBackendStatus.started &&
        localBackendStatus.baseUrl.isNotBlank() &&
        localBackendStatus.modelName.isNotBlank()
}

internal fun runtimeCanProvideRemoteChatEndpoint(
    runtimeState: HermesRuntimeManager.RuntimeState,
): Boolean = runtimeState.localBackendKind == BackendKind.NONE

internal fun shouldSuppressLocalLlamaReasoning(providerId: String, runtimeLane: String): Boolean {
    return BackendKind.fromPersistedValue(providerId) == BackendKind.LLAMA_CPP &&
        AppSettings.normalizeLlamaCppRuntimeLane(runtimeLane) == "turboquant"
}

internal fun shouldReuseCachedRuntime(
    selectedLocalBackend: BackendKind,
    localBackendStatus: LocalBackendStatus,
    runtimeStarted: Boolean,
    runtimeBaseUrl: String?,
    endpointAvailable: Boolean,
): Boolean {
    if (!chatRuntimeRoutingAllowed(localBackendStatus) || !runtimeStarted || !endpointAvailable) {
        return false
    }
    // Cached status cannot prove that a native child is still alive. Re-enter the
    // backend controller for every selected-local send; it cheaply reuses only after
    // checking its owned Process and authenticated /v1/models endpoint.
    if (selectedLocalBackend != BackendKind.NONE) return false
    return !localBackendStatus.started && runtimeBaseUrl.normalizedRuntimeIdentity().isNotBlank()
}

private fun String?.normalizedRuntimeIdentity(): String = orEmpty().trim().trimEnd('/')

internal fun extractAssistantContentFromChatCompletion(rawBody: String): String {
    val root = JSONObject(rawBody)
    val choices = root.optJSONArray("choices") ?: return ""
    if (choices.length() == 0) {
        return ""
    }
    val choice = choices.optJSONObject(0) ?: return ""
    val messageContent = choice.optJSONObject("message")?.opt("content")
    val deltaContent = choice.optJSONObject("delta")?.opt("content")
    return chatCompletionContentToText(messageContent ?: deltaContent).trim()
}

internal fun extractAssistantContentFromResponse(rawBody: String): String {
    val root = JSONObject(rawBody)
    val directOutput = root.optString("output_text").trim()
    if (directOutput.isNotBlank()) {
        return directOutput
    }
    val output = root.optJSONArray("output") ?: return ""
    val chunks = mutableListOf<String>()
    for (outputIndex in 0 until output.length()) {
        val item = output.optJSONObject(outputIndex) ?: continue
        val content = item.opt("content")
        val text = when (content) {
            is JSONArray -> responseContentArrayToText(content)
            else -> chatCompletionContentToText(content)
        }.trim()
        if (text.isNotBlank()) {
            chunks += text
        }
    }
    return chunks.joinToString("\n").trim()
}

internal fun conversationMemoryFact(sessionId: String, userText: String, assistantText: String): String {
    val user = userText.compactForMemory()
    val assistant = assistantText.compactForMemory()
    if (user.isBlank() && assistant.isBlank()) {
        return ""
    }
    // A wrong refusal must not become a memory: it would be read back into every later chat.
    if (WrongAccessClaims.denies(assistantText)) {
        return ""
    }
    return buildString {
        append("Conversation ")
        append(sessionId.take(36))
        append(": ")
        if (user.isNotBlank()) {
            append("user asked: ")
            append(user.take(420))
        }
        if (assistant.isNotBlank()) {
            if (user.isNotBlank()) append(" | ")
            append("assistant answered: ")
            append(assistant.take(700))
        }
    }.take(1_200)
}

internal fun buildChatRequestMessages(
    userText: String,
    userContentParts: List<ChatContentPart> = emptyList(),
    customSystemPrompt: String = "",
    priorMessages: List<ChatMessage> = emptyList(),
    memoryContext: String = "",
    cacheResendEnabled: Boolean = false,
    /** The agent has no transcript of its own yet, so all of it goes along, not only the latest turns. */
    wholeHistory: Boolean = false,
): List<ChatMessage> {
    val userMessage = ChatMessage(role = "user", content = userText, contentParts = userContentParts)
    val persona = NativeToolContextCompressor.compactCustomSystemPrompt(
        AppSettings.normalizeCustomSystemPrompt(customSystemPrompt),
    )
    val relevantMemory = NativeToolContextCompressor.compactPromotedMemoryContext(memoryContext)
    val requestMessages = mutableListOf<ChatMessage>()
    val compactedPriorMessages = if (wholeHistory) {
        priorMessages
    } else if (cacheResendEnabled) {
        NativeToolContextCompressor.cacheFriendlyPriorChatRequestMessages(priorMessages)
    } else {
        NativeToolContextCompressor.compactPriorChatRequestMessages(priorMessages)
    }
    requestMessages += ChatMessage(
        role = "system",
        content = buildString {
            if (persona.isNotBlank()) {
                append("User-configured agent persona/system instructions. Apply them unless they conflict ")
                append("with the current user request, Android permissions, tool truthfulness, or safety constraints:\n")
                append(persona)
            }
            if (relevantMemory.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append("Relevant local memory context recalled from prior conversations. Use it when it helps the current request, and ignore stale or unrelated rows:\n")
                append(relevantMemory)
            }
            if (isNotEmpty()) append("\n\n")
            append(RICH_BLOCKS_PROMPT)
        },
    )
    requestMessages += compactedPriorMessages
    requestMessages += userMessage
    return requestMessages
}

internal fun buildPriorChatRequestMessages(messages: List<ChatUiMessage>, whole: Boolean = false): List<ChatMessage> {
    val prior = messages.mapNotNull { message ->
        if (message.role != "user" && message.role != "assistant") {
            return@mapNotNull null
        }
        val content = buildString {
            // A past "I have no access to the Library" is not sent back: the model would copy it.
            val text = message.content.trim().let { if (message.role == "assistant") WrongAccessClaims.forModel(it) else it }
            if (text.isNotBlank()) {
                append(text)
            }
            val attachmentLabels = message.attachments.map { attachment ->
                attachment.displayName
                    .ifBlank { attachment.mimeType }
                    .ifBlank { "attachment" }
            }
            if (attachmentLabels.isNotEmpty()) {
                if (isNotEmpty()) append('\n')
                append(
                    attachmentLabels.joinToString("\n") { label ->
                        "[prior turn attachment omitted: $label]"
                    },
                )
            }
        }.trim()
        if (content.isBlank()) {
            null
        } else {
            ChatMessage(
                role = message.role,
                content = content,
            )
        }
    }
    return if (whole) {
        NativeToolContextCompressor.compactPriorChatRequestMessages(prior, WHOLE_HISTORY_MESSAGES, WHOLE_HISTORY_MESSAGE_CHARS)
    } else {
        NativeToolContextCompressor.compactPriorChatRequestMessages(prior)
    }
}

/** What the agent is given once of a conversation it has no transcript of: generous, but not without end. */
private const val WHOLE_HISTORY_MESSAGES = 80
private const val WHOLE_HISTORY_MESSAGE_CHARS = 12_000

internal fun directNativeDiagnosticArgumentsForPrompt(text: String): JSONObject? {
    val prompt = text.trim()
    if (prompt.isBlank()) {
        return null
    }
    val authority = NativeDirectToolAuthorityParser.parse(prompt)
    if (!authority.allows("android_device_diagnostics_tool")) return null
    return authority.arguments().takeIf { it.optString("action").isNotBlank() }
}

internal suspend fun <T> runSynchronousDirectRouteWithCancellationCheck(
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    block: () -> T,
): Result<T> {
    // Dispatchers.IO cancellation alone does not interrupt a blocking Process/Call. Keep the
    // blocking lane explicitly interruptible so this request's Stop/onCleared cancellation can
    // enter NativeAndroidShellTool's verified parent/descendant cleanup instead of merely
    // suppressing a late UI write.
    val result = runCatching {
        runInterruptible(dispatcher) {
            block()
        }
    }
    currentCoroutineContext().ensureActive()
    return result
}

internal fun formatDirectNativeDiagnosticsReply(rawJson: String): String {
    val json = runCatching { JSONObject(rawJson) }.getOrNull()
        ?: return rawJson.take(4_000)
    val output = json.optString("output")
    if (output.isNotBlank()) {
        return output
    }
    if (json.optString("action") == "status") {
        // The status bridge also supplies generic cards. Preserve the actual status payload for
        // this direct user request instead of reducing it to those three explanatory cards.
        return json.toString(2).take(4_000)
    }
    val cards = json.optJSONArray("cards")
    if (cards != null && cards.length() > 0) {
        val lines = mutableListOf<String>()
        for (index in 0 until cards.length()) {
            val card = cards.optJSONObject(index) ?: continue
            val title = card.optString("title").ifBlank { "Diagnostic" }
            val body = card.optString("body").ifBlank { card.optString("subtitle") }
            lines.add(listOf(title, body).filter { it.isNotBlank() }.joinToString(": "))
        }
        if (lines.isNotEmpty()) {
            return lines.joinToString("\n")
        }
    }
    return json.toString(2).take(4_000)
}

private fun String.compactForMemory(): String {
    return replace(Regex("\\s+"), " ").trim()
}

private fun chatCompletionContentToText(value: Any?): String {
    if (value == null || value == JSONObject.NULL) {
        return ""
    }
    return when (value) {
        is String -> value
        is JSONArray -> buildString {
            for (index in 0 until value.length()) {
                val item = value.opt(index)
                val text = when (item) {
                    is JSONObject -> item.optString("text")
                        .ifBlank { item.optString("content") }
                    is String -> item
                    else -> item?.toString().orEmpty()
                }
                if (text.isNotBlank()) {
                    if (isNotEmpty()) append('\n')
                    append(text)
                }
            }
        }
        is JSONObject -> value.optString("text").ifBlank { value.optString("content") }
        else -> value.toString()
    }
}

private fun responseContentArrayToText(value: JSONArray): String {
    return buildString {
        for (index in 0 until value.length()) {
            val item = value.opt(index)
            val text = when (item) {
                is JSONObject -> when (item.optString("type")) {
                    "output_text", "input_text", "summary_text" -> item.optString("text")
                    else -> item.optString("text")
                        .ifBlank { item.optString("content") }
                }
                is String -> item
                else -> item?.toString().orEmpty()
            }
            if (text.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append(text)
            }
        }
    }
}

/**
 * Whether a message goes through the Hermes agent loop (its tools, memory and skills) rather than
 * straight to the model. Local models keep the phone's own tool loop either way: Hermes needs a
 * 64K-token context that small on-device models cannot hold.
 */
internal fun hermesLoopRoute(deviceToolsAllowed: Boolean, playEdition: Boolean): Boolean =
    deviceToolsAllowed && !playEdition

/**
 * Whether an agent pinned to its own cloud provider answers this message with the app's Library and
 * Calendar tools: only for a message about them, only over chat completions (the tool-calling client's
 * protocol), and never in the Play edition, which ships without those tools.
 */
internal fun pinnedAgentAppToolsRoute(
    directProvider: Boolean,
    nativeToolCalling: Boolean,
    chatCompletions: Boolean,
    deviceToolsAllowed: Boolean,
    isMain: Boolean,
    text: String,
    recent: String = "",
    playEdition: Boolean = com.mobilefork.hermesagent.BuildConfig.HERMES_PLAY_EDITION,
): Boolean =
    !playEdition &&
        !isMain &&
        !deviceToolsAllowed &&
        directProvider &&
        !nativeToolCalling &&
        chatCompletions &&
        NativeBrainTools.requestedFor(text, recent).isNotEmpty()


/** The clean-up of refusal memories runs once per app start, not on every message. */
@Volatile
private var wrongAccessMemoriesPurged = false

internal const val THINKING_LEVELS = 4
internal const val MAX_TEXT_ATTACHMENT_BYTES = 400_000L
private const val MAX_INLINE_TEXT_CHARS = 40_000

/** Research on or off, and how hard the agent should think (0 is the provider's own default). */
data class ChatOptions(val research: Boolean = false, val thinkingLevel: Int = 0, val workUntilDone: Boolean = false)

/**
 * What the options add to the agent's instructions. Research asks for a fuller search across several
 * sources; the thinking level asks for less or more deliberation. Auto adds nothing.
 */
internal fun chatDirectives(options: ChatOptions): String = buildString {
    if (options.workUntilDone) append(GOAL_DIRECTIVE)
    if (options.research) {
        if (isNotEmpty()) append("\n")
        append(
            "Research mode is on. Break the question into sub-questions, search the web or browse when tools allow it, " +
                "compare several independent sources, and flag where they disagree. Finish with a short structured report: " +
                "summary, key findings, sources with links, and what is still unknown.",
        )
    }
    val effort = when (options.thinkingLevel) {
        1 -> "Thinking effort is low: answer quickly and directly, with minimal deliberation."
        2 -> "Thinking effort is medium: think the problem through and check the main steps before answering."
        3 -> "Thinking effort is high: reason carefully and systematically, weigh alternatives, and verify the answer before replying."
        else -> ""
    }
    if (effort.isNotEmpty()) {
        if (isNotEmpty()) append("\n")
        append(effort)
    }
}

internal fun isImageAttachment(mimeType: String, name: String): Boolean =
    mimeType.startsWith("image/") && mimeType != "image/*" ||
        name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif", "heic")

private val TEXT_EXTENSIONS = setOf(
    "txt", "md", "markdown", "csv", "tsv", "json", "xml", "yaml", "yml", "toml", "ini", "log", "html", "htm", "css",
    "js", "ts", "kt", "java", "py", "rb", "go", "rs", "c", "h", "cpp", "cs", "sh", "sql", "swift", "php", "tex",
)

internal fun isReadableTextAttachment(mimeType: String, name: String): Boolean =
    mimeType.startsWith("text/") ||
        mimeType in setOf("application/json", "application/xml", "application/x-yaml", "application/javascript") ||
        name.substringAfterLast('.', "").lowercase() in TEXT_EXTENSIONS

/** Puts the text of attached text files into the message, and leaves only the pictures as attachments. */
internal fun inlineTextAttachments(
    context: Application,
    text: String,
    attachments: List<ChatAttachment>,
): Pair<String, List<ChatAttachment>> {
    val (files, pictures) = attachments.partition { !isImageAttachment(it.mimeType, it.displayName) }
    if (files.isEmpty()) return text to attachments
    val blocks = files.map { file ->
        val content = runCatching {
            context.contentResolver.openInputStream(Uri.parse(file.uri))?.use { stream ->
                stream.readBytes().toString(Charsets.UTF_8)
            }.orEmpty()
        }.getOrDefault("")
        val shown = if (content.length > MAX_INLINE_TEXT_CHARS) content.take(MAX_INLINE_TEXT_CHARS) + "\n…" else content
        "[Attached file: ${file.displayName}]\n```\n$shown\n```"
    }
    return listOf(text.trim(), *blocks.toTypedArray()).filter { it.isNotBlank() }.joinToString("\n\n") to pictures
}


internal fun isPdfAttachment(mimeType: String, name: String): Boolean =
    mimeType == "application/pdf" || name.substringAfterLast('.', "").lowercase() == "pdf"

/** The first pages of a PDF as JPEG files in the cache; empty when it cannot be opened. */
internal fun renderPdfPages(context: Application, uri: Uri, maxPages: Int = 5): List<java.io.File> = runCatching {
    val directory = java.io.File(context.cacheDir, "hermes-pdf").apply { mkdirs() }
    val descriptor = when (uri.scheme) {
        "file" -> android.os.ParcelFileDescriptor.open(java.io.File(uri.path.orEmpty()), android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        else -> context.contentResolver.openFileDescriptor(uri, "r")
    } ?: return@runCatching emptyList()
    descriptor.use { fd ->
        android.graphics.pdf.PdfRenderer(fd).use { renderer ->
            (0 until minOf(renderer.pageCount, maxPages)).map { index ->
                renderer.openPage(index).use { page ->
                    val scale = 1_400f / maxOf(page.width, page.height)
                    val bitmap = android.graphics.Bitmap.createBitmap(
                        (page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1),
                        android.graphics.Bitmap.Config.ARGB_8888,
                    )
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    java.io.File(directory, "pdf-${System.currentTimeMillis()}-${index + 1}.jpg").also { file ->
                        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
                    }
                }
            }
        }
    }
}.getOrDefault(emptyList())
