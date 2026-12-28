package com.mobilefork.hermesagent.automations

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.MainActivity
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.api.ChatCompletionRequest
import com.mobilefork.hermesagent.api.ChatContentPart
import com.mobilefork.hermesagent.api.ChatMessage
import com.mobilefork.hermesagent.api.HermesEndpointUrl
import com.mobilefork.hermesagent.api.HermesSseClient
import com.mobilefork.hermesagent.backend.BackendKind
import com.mobilefork.hermesagent.backend.HermesRuntimeManager
import com.mobilefork.hermesagent.backend.OnDeviceBackendManager
import com.mobilefork.hermesagent.browser.AgentBrowserTools
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.data.AppSettings
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.data.HermesNetworkPolicy
import com.mobilefork.hermesagent.data.ProviderPresets
import com.mobilefork.hermesagent.data.SecureSecretsStore
import com.mobilefork.hermesagent.data.effectiveSettings
import com.mobilefork.hermesagent.freemodels.FreeModels
import com.mobilefork.hermesagent.freemodels.FreeModelsRouter
import com.mobilefork.hermesagent.models.LocalModelRuntimeSelectionAuthority
import com.mobilefork.hermesagent.privacy.RemoteProcessingConsentStore
import com.mobilefork.hermesagent.teach.ShownTaskRun
import com.mobilefork.hermesagent.teach.TaughtTasks
import com.mobilefork.hermesagent.ui.chat.RESPONSES_API_PROVIDERS
import com.mobilefork.hermesagent.ui.chat.chatRuntimeRoutingAllowed
import com.mobilefork.hermesagent.ui.chat.hermesLoopRoute
import com.mobilefork.hermesagent.ui.chat.runtimeCanProvideRemoteChatEndpoint
import com.mobilefork.hermesagent.ui.chat.shouldPreferLocalChatEndpoint
import com.mobilefork.hermesagent.ui.chat.usesDirectOpenAiCompatibleTransport
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Runs the steps with what the chat uses: an agent with device tools answers through the Hermes agent loop
 * (its tools, memory and skills), an agent on its own provider straight from that provider, and an on-device
 * model as plain chat. Nothing here waits on a screen: a run goes on with the app in the background.
 */
class AppAutomationWorker(private val context: Context, private val words: () -> AutomationWords) : AutomationWorker {
    private data class Endpoint(val baseUrl: String, val apiKey: String?, val model: String, val responses: Boolean, val agentLoop: Boolean, val settings: AppSettings)

    private fun agentNamed(name: String): AgentProfile {
        val store = AgentStore(context)
        if (name.isBlank()) return store.main()
        return store.list().firstOrNull { it.name.equals(name.trim(), ignoreCase = true) || it.id == name }
            ?: throw StepFailed(words().errAgentMissing(name))
    }

    private fun directEndpoint(settings: AppSettings): Endpoint? {
        if (settings.offlineAirplaneMode || BackendKind.fromPersistedValue(settings.onDeviceBackend) != BackendKind.NONE) return null
        val provider = settings.provider.trim().lowercase()
        val playCustom = BuildConfig.HERMES_PLAY_EDITION && provider == "custom"
        if (!usesDirectOpenAiCompatibleTransport(provider) && !playCustom) return null
        if (provider == FreeModels.PROVIDER) {
            return Endpoint(HermesEndpointUrl.normalizeBaseUrl(FreeModelsRouter.address(context)), null, FreeModels.MODEL, responses = false, agentLoop = false, settings)
        }
        val preset = ProviderPresets.find(provider)
        val baseUrl = settings.baseUrl.ifBlank { preset?.baseUrl.orEmpty() }
        val model = settings.model.ifBlank { preset?.modelHint.orEmpty() }
        val key = SecureSecretsStore(context).loadApiKey(provider)
        if (baseUrl.isBlank() || model.isBlank() || (key.isBlank() && !playCustom)) return null
        return Endpoint(HermesEndpointUrl.normalizeBaseUrl(baseUrl), key, model, provider in RESPONSES_API_PROVIDERS, agentLoop = false, settings)
    }

    private fun localEndpoint(settings: AppSettings): Endpoint? {
        val selected = BackendKind.fromPersistedValue(settings.onDeviceBackend)
        if (selected == BackendKind.NONE) return null
        HermesRuntimeManager.ensureExpectedLocalBackendStarted(context, selected, LocalModelRuntimeSelectionAuthority.currentGeneration())
        val local = OnDeviceBackendManager.currentStatus()
        if (!shouldPreferLocalChatEndpoint(selected, local)) return null
        return Endpoint(HermesEndpointUrl.normalizeBaseUrl(local.baseUrl), local.apiKey.takeIf { it.isNotBlank() }, local.modelName, responses = false, agentLoop = false, settings)
    }

    private fun loopEndpoint(settings: AppSettings): Endpoint? {
        localEndpoint(settings)?.let { return it }
        val current = HermesRuntimeManager.currentState()
        val runtime = if (current.started && !current.baseUrl.isNullOrBlank()) current else HermesRuntimeManager.ensureStarted(context)
        if (!runtime.started || !runtimeCanProvideRemoteChatEndpoint(runtime)) return null
        val baseUrl = runtime.baseUrl?.takeIf { it.isNotBlank() } ?: return null
        return Endpoint(HermesEndpointUrl.normalizeBaseUrl(baseUrl), runtime.apiKey, runtime.modelName ?: "hermes-agent-android", responses = false, agentLoop = true, settings)
    }

    private fun endpointFor(agent: AgentProfile, model: String): Endpoint {
        if (HermesRuntimeManager.remoteStopRequiresAppRestart() || !chatRuntimeRoutingAllowed(OnDeviceBackendManager.currentStatus())) {
            throw StepFailed(words().errNoModel)
        }
        val global = AppSettingsStore(context).load()
        var settings = agent.effectiveSettings(global)
        if (model.isNotBlank() && agent.provider.isNotBlank()) settings = settings.copy(model = model)
        val tools = agent.usesDeviceTools
        val endpoint = if (hermesLoopRoute(tools, BuildConfig.HERMES_PLAY_EDITION)) loopEndpoint(settings)
        else directEndpoint(settings) ?: localEndpoint(settings)
        return endpoint ?: throw StepFailed(words().errNoModel)
    }

    private suspend fun ask(endpoint: Endpoint, messages: List<ChatMessage>, sessionId: String?, timeoutMinutes: Int): String {
        val client = HermesSseClient(
            baseUrl = endpoint.baseUrl,
            apiKey = endpoint.apiKey,
            includeToolActivity = endpoint.agentLoop,
            networkGuard = { url ->
                RemoteProcessingConsentStore.requireRemoteConsentFor(context, endpoint.settings)
                HermesNetworkPolicy.requireExternalNetworkAllowed(context, url, actionLabel = "automation")
            },
        )
        val request = ChatCompletionRequest(model = endpoint.model, messages = messages, stream = true, sessionId = sessionId)
        return try {
            withTimeout(timeoutMinutes * 60_000L) {
                withContext(Dispatchers.IO) {
                    suspendCancellableCoroutine { done ->
                        done.invokeOnCancellation { client.cancel() }
                        val text = StringBuilder()
                        val onDelta: (String) -> Unit = { text.append(it) }
                        val onComplete: () -> Unit = {
                            val reply = text.toString().trim()
                            if (reply.isEmpty()) done.resumeWithException(StepFailed(words().errEmptyReply)) else done.resume(reply)
                        }
                        val onError: (String) -> Unit = { error ->
                            if (done.isActive) {
                                done.resumeWithException(StepFailed(if (error == HermesSseClient.NO_ASSISTANT_TEXT_ERROR) words().errEmptyReply else error.take(600)))
                            }
                        }
                        if (endpoint.responses) client.streamResponse(request, onDelta, onComplete, onError)
                        else client.streamChatCompletion(request, onDelta, onComplete, onError)
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            client.cancel()
            throw StepFailed(words().errAgentTimeout(timeoutMinutes))
        }
    }

    override suspend fun agent(agentName: String, task: String, timeoutMinutes: Int, sessionId: String?, model: String): String {
        val agent = agentNamed(agentName)
        val endpoint = withContext(Dispatchers.IO) { endpointFor(agent, model) }
        val messages = buildList {
            endpoint.settings.customSystemPrompt.takeIf { it.isNotBlank() }?.let { add(ChatMessage("system", it)) }
            add(ChatMessage("user", task))
        }
        return ask(endpoint, messages, sessionId ?: "automation-" + java.util.UUID.randomUUID(), timeoutMinutes)
    }

    override suspend fun shown(shownTask: String, agentName: String, task: String, timeoutMinutes: Int, sessionId: String?, model: String): String {
        val taught = TaughtTasks.get(context, shownTask) ?: return agent(agentName, task, timeoutMinutes, sessionId, model)
        // Only the Hermes loop hands the agent the browser; any other model is led through it action by action.
        val withBrowser = withContext(Dispatchers.IO) { endpointFor(agentNamed(agentName), model) }.agentLoop
        val run = ShownTaskRun(
            task = taught,
            words = task,
            browser = { args -> runInterruptible(Dispatchers.IO) { AgentBrowserTools(context).run(args) } },
            complete = { system, prompt -> complete(system, prompt, model, emptyList()) },
            agent = if (withBrowser) { text -> agent(agentName, text, timeoutMinutes, sessionId, model) } else null,
        )
        return try {
            withTimeout(timeoutMinutes * 60_000L) { TaughtTasks.doing(taught) { run.go() } }
        } catch (_: TimeoutCancellationException) {
            throw StepFailed(words().errAgentTimeout(timeoutMinutes))
        }
    }

    override suspend fun complete(system: String, prompt: String, model: String, images: List<String>): String {
        val global = AppSettingsStore(context).load()
        val settings = if (model.isNotBlank()) global.copy(model = model) else global
        val endpoint = withContext(Dispatchers.IO) {
            directEndpoint(settings) ?: localEndpoint(settings) ?: endpointFor(AgentProfile.Main, model)
        }
        val messages = buildList {
            if (system.isNotBlank()) add(ChatMessage("system", system))
            val parts = if (images.isEmpty()) emptyList() else listOf(ChatContentPart(type = "text", text = prompt)) + images.map { ChatContentPart(type = "image_url", imageUrl = it) }
            add(ChatMessage("user", prompt, parts))
        }
        return ask(endpoint, messages, null, 10)
    }

    override suspend fun media(kind: String, args: Map<String, Any?>): String {
        if (BuildConfig.HERMES_PLAY_EDITION) throw StepFailed(words().errMediaPlay)
        val tool = if (kind == "video") "video_generate" else "image_generate"
        val call = (jsonOf(args) as org.json.JSONObject).toString()
        val reply = agent(
            "",
            "Call the $tool tool exactly once with these arguments: $call\n" +
                "Then answer with only the URL or file path it returned, nothing else. If the tool fails, answer ERROR: and the reason.",
            15,
        )
        if (reply.startsWith("ERROR:")) throw StepFailed(reply.removePrefix("ERROR:").trim().ifEmpty { words().errMediaNothing })
        return Regex("(https?://\\S+|/\\S+\\.(png|jpe?g|webp|gif|mp4|mov|webm))", RegexOption.IGNORE_CASE)
            .find(reply)?.value?.trimEnd(')', '.', ',', '"', '\'') ?: throw StepFailed(words().errMediaNothing)
    }

    override fun notify(title: String, text: String, ownerId: String, routine: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(context, words())
        val open = Intent(context, MainActivity::class.java)
            .setAction(Automations.ACTION_OPEN)
            .putExtra(Automations.EXTRA_OWNER, ownerId)
            .putExtra(Automations.EXTRA_ROUTINE, routine)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val notification = NotificationCompat.Builder(context, RESULTS_CHANNEL)
            .setSmallIcon(R.drawable.ic_agent_automation)
            .setContentTitle(title)
            .setContentText(text.take(200))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text.take(1_500)))
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, ownerId.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
        manager.notify(ownerId.hashCode(), notification)
    }

    companion object {
        const val RESULTS_CHANNEL = "hermes_automations"

        fun ensureChannel(context: Context, words: AutomationWords) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(RESULTS_CHANNEL) == null) {
                manager.createNotificationChannel(NotificationChannel(RESULTS_CHANNEL, words.notificationChannel, NotificationManager.IMPORTANCE_DEFAULT))
            }
        }
    }
}
