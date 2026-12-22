package com.mobilefork.hermesagent.freemodels

import android.content.Context
import com.mobilefork.hermesagent.BuildConfig
import com.mobilefork.hermesagent.data.SecureSecretsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** A service that answers for free on the person's own account. [id] is also the provider its key is kept under. */
enum class FreeService(val id: String, val label: String, val keyPage: String, val resets: ZoneId) {
    OpenRouter("openrouter", "OpenRouter", "https://openrouter.ai/settings/keys", ZoneOffset.UTC),
    Gemini("gemini", "Google Gemini", "https://aistudio.google.com/apikey", ZoneId.of("America/Los_Angeles")),
    Groq("groq", "Groq", "https://console.groq.com/keys", ZoneOffset.UTC);

    companion object {
        fun find(id: String): FreeService? = entries.firstOrNull { it.id == id }
    }
}

data class FreeModel(
    val service: FreeService,
    val id: String,
    val name: String,
    val context: Int,
    val maxOutput: Int = 0,
    val images: Boolean = false,
    /** How well it does as an agent, where the service publishes it. */
    val score: Double = 0.0,
)

data class FreeServiceState(
    val service: FreeService,
    val connected: Boolean,
    val usedToday: Int = 0,
    /** Requests a day, where the service says so; 0 when it does not. */
    val dailyLimit: Int = 0,
    /** At its limit until this moment. */
    val restingUntil: Long = 0L,
    /** "key" when the key is refused, "privacy" when the account does not allow free models. */
    val problem: String = "",
)

data class FreeAnswer(val service: FreeService, val model: String)

data class FreeModelsState(
    /** In the order they are asked. */
    val services: List<FreeServiceState> = FreeService.entries.map { FreeServiceState(it, connected = false) },
    val lastAnswer: FreeAnswer? = null,
    /** False until what is on the phone has been read. */
    val loaded: Boolean = false,
) {
    val connected: List<FreeServiceState> get() = services.filter { it.connected }
}

/** Which free services are connected, in what order, and how much of today they have used. */
object FreeModels {
    /** The provider name an agent is set to when it answers through these services. */
    const val PROVIDER = "free"
    const val MODEL = "auto"
    private const val PREFS = "free-models"
    private const val CLAIM_MS = 15 * 60_000L

    /** The Play edition has no agent runtime, and keeps to one service the person names. */
    val available: Boolean get() = !BuildConfig.HERMES_PLAY_EDITION

    private val _state = MutableStateFlow(FreeModelsState())
    val state: StateFlow<FreeModelsState> = _state.asStateFlow()

    /** The phone's encrypted store; tests have no Android Keystore. */
    internal interface Keys {
        fun load(context: Context, provider: String): String = SecureSecretsStore(context).loadApiKey(provider)
        fun save(context: Context, provider: String, key: String) = SecureSecretsStore(context).saveApiKey(provider, key)
    }

    @Volatile internal var keys: Keys = object : Keys {}

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun order(context: Context): List<FreeService> {
        val saved = prefs(context).getString("order", "").orEmpty().split(',').mapNotNull(FreeService::find)
        return saved + FreeService.entries.filter { it !in saved }
    }

    private fun chosen(context: Context): Set<FreeService> =
        prefs(context).getString("connected", "").orEmpty().split(',').mapNotNull(FreeService::find).toSet()

    internal fun key(context: Context, service: FreeService): String =
        runCatching { keys.load(context, service.id) }.getOrDefault("").trim()

    /** Connected ones that still have their key, in order. */
    fun connected(context: Context): List<FreeService> {
        val chosen = chosen(context)
        return order(context).filter { it in chosen && key(context, it).isNotBlank() }
    }

    /** Who may receive the messages: named in the consent, so that adding a service asks again. */
    fun recipients(context: Context): String {
        val chosen = chosen(context)
        return FreeService.entries.filter { it in chosen }.joinToString { it.label }
    }

    fun refresh(context: Context) {
        val connected = connected(context).toSet()
        _state.update { now ->
            val before = now.services.associateBy { it.service }
            now.copy(loaded = true, services = order(context).map { service ->
                (before[service] ?: FreeServiceState(service, false)).copy(
                    connected = service in connected,
                    usedToday = used(context, service),
                    dailyLimit = prefs(context).getInt("limit-${service.id}", 0),
                    restingUntil = FreeModelRests.serviceUntil(service),
                )
            })
        }
    }

    fun connect(context: Context, service: FreeService, key: String, dailyLimit: Int = 0) {
        if (key.isNotBlank()) keys.save(context, service.id, key.trim())
        prefs(context).edit()
            .putString("connected", (chosen(context) + service).joinToString(",") { it.id })
            .putInt("limit-${service.id}", dailyLimit)
            .commit()
        FreeModelRests.clear(service)
        problem(service, "")
        refresh(context)
    }

    /** Its key stays for whoever uses the same service on its own, in Models. */
    fun disconnect(context: Context, service: FreeService) {
        prefs(context).edit().putString("connected", (chosen(context) - service).joinToString(",") { it.id }).commit()
        problem(service, "")
        refresh(context)
    }

    /** Asks [service] before the one above it. */
    fun moveUp(context: Context, service: FreeService) {
        val order = order(context).toMutableList()
        val connected = connected(context)
        val above = connected.getOrNull(connected.indexOf(service) - 1) ?: return
        order.remove(service)
        order.add(order.indexOf(above), service)
        prefs(context).edit().putString("order", order.joinToString(",") { it.id }).commit()
        refresh(context)
    }

    /** Whether [provider] has what it needs to answer: its key, or for the free models a connected service. */
    fun ready(context: Context, provider: String): Boolean =
        if (provider == PROVIDER) connected(context).isNotEmpty() else keys.load(context, provider).isNotBlank()

    // ------------------------------------------------------------------ what a request leaves behind

    private fun today(service: FreeService) = LocalDate.now(service.resets).toString()

    private fun used(context: Context, service: FreeService): Int {
        val (day, count) = prefs(context).getString("used-${service.id}", "").orEmpty().split('|').let { it.first() to it.getOrNull(1)?.toIntOrNull() }
        return if (day == today(service)) count ?: 0 else 0
    }

    @Synchronized
    internal fun count(context: Context, service: FreeService) {
        prefs(context).edit().putString("used-${service.id}", "${today(service)}|${used(context, service) + 1}").apply()
        refresh(context)
    }

    internal fun answered(model: FreeModel) {
        problem(model.service, "")
        _state.update { it.copy(lastAnswer = FreeAnswer(model.service, model.name)) }
    }

    internal fun problem(service: FreeService, problem: String) = _state.update { now ->
        now.copy(services = now.services.map { if (it.service == service) it.copy(problem = problem) else it })
    }

    // ------------------------------------------------------------------ a sign-in started from here

    /** The next OpenRouter sign-in is for the free models, not to make OpenRouter's paid default the agent's model. */
    fun claimSignIn(context: Context) = prefs(context).edit().putLong("claim", System.currentTimeMillis()).apply()

    fun dropClaim(context: Context) = prefs(context).edit().remove("claim").apply()

    fun isClaimed(context: Context): Boolean {
        val at = prefs(context).getLong("claim", 0L)
        return at > 0L && System.currentTimeMillis() - at in 0..CLAIM_MS
    }

    // ------------------------------------------------------------------ kept between starts

    internal fun saved(context: Context, name: String): JSONObject? =
        prefs(context).getString("saved-$name", null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    internal fun save(context: Context, name: String, value: JSONObject) = prefs(context).edit().putString("saved-$name", value.toString()).apply()
}

/** Services and models at their limit, until when. */
internal object FreeModelRests {
    private val services = HashMap<FreeService, Long>()
    private val models = HashMap<Pair<FreeService, String>, Long>()

    @Synchronized fun rest(service: FreeService, until: Long) { services[service] = until }
    @Synchronized fun rest(model: FreeModel, until: Long) { models[model.service to model.id] = until }
    @Synchronized fun serviceUntil(service: FreeService): Long = (services[service] ?: 0L).takeIf { it > System.currentTimeMillis() } ?: 0L
    @Synchronized fun modelUntil(model: FreeModel): Long = (models[model.service to model.id] ?: 0L).takeIf { it > System.currentTimeMillis() } ?: 0L
    @Synchronized fun clear(service: FreeService) {
        services.remove(service)
        models.keys.removeAll { it.first == service }
    }
}
