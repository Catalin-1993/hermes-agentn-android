package com.mobilefork.hermesagent.data

import android.content.Context
import com.chaquo.python.Python
import com.mobilefork.hermesagent.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One service of Hermes' connector catalog, as it stands on this phone. */
data class Connector(
    val id: String,
    val label: String,
    val description: String,
    val url: String,
    /** It wants the person's account there. */
    val account: Boolean,
    val signedIn: Boolean = false,
    /** Set up here, and whether it is switched on. */
    val added: Boolean = false,
    val on: Boolean = false,
    val connected: Boolean = false,
    val tools: Int = 0,
    /** Why it is on but not connected; see [com.mobilefork.hermesagent.ui.i18n.MarketWords.problem]. */
    val problem: String = "",
    val include: List<String> = emptyList(),
    val exclude: List<String> = emptyList(),
)

data class SignInState(val flow: String, val state: String, val address: String, val problem: String, val tools: Int)

/** A skill found outside Hermes. */
data class FoundSkill(val id: String, val name: String, val repo: String, val installs: Int, val trusted: Boolean, val installed: Boolean)

/** What was fetched and what the scan said about it, before anything is installed. */
data class CheckedSkill(
    val check: String, val name: String, val description: String, val files: Int, val scripts: Int, val source: String,
    val trusted: Boolean, val verdict: String, val findings: List<String>,
)

/** The Marketplace's two sources outside the app: connectors and the skills of other people. */
object MarketBridge {
    const val NOT_READY = "not_ready"

    /** Replaced by tests, which have no Python. */
    @Volatile
    internal var python: (module: String, method: String, args: Array<out Any?>) -> String? = { module, method, args ->
        if (Python.isStarted()) Python.getInstance().getModule("hermes_android.$module").callAttr(method, *args).toString() else null
    }

    val available: Boolean get() = !BuildConfig.HERMES_PLAY_EDITION

    private fun home(context: Context) = File(context.applicationContext.filesDir, "hermes-home").absolutePath

    private fun ask(module: String, method: String, vararg args: Any?): JSONObject = runCatching {
        python(module, method, args)?.let(::JSONObject)
    }.getOrElse { JSONObject().put("error", "failed").put("problem", "failed") } ?: JSONObject().put("error", NOT_READY).put("problem", NOT_READY)

    /** Null while the agent's runtime is still starting. */
    fun connectors(context: Context): List<Connector>? {
        val listed = ask("connectors_bridge", "list_connectors", home(context))
        if (!listed.optBoolean("ok")) return null
        val store = McpSettingsStore(context)
        val config = store.connectors()
        val allowed = store.externalMcpAllowed()
        val live = if (allowed && config.isNotEmpty()) ask("mcp_bridge", "current_android_mcp_status").optJSONArray("servers").objects().associateBy { it.optString("name") } else emptyMap()
        return listed.optJSONArray("connectors").objects().map {
            val id = it.optString("id")
            val status = live[id]
            val on = allowed && config[id] == true
            Connector(
                id = id, label = it.optString("label"), description = it.optString("description"), url = it.optString("url"),
                account = it.optBoolean("account"), signedIn = it.optBoolean("signed_in"), added = id in config, on = on,
                connected = on && status?.optBoolean("connected") == true, tools = status?.optInt("tools") ?: 0,
                problem = when {
                    !on || status?.optBoolean("connected") == true -> ""
                    status == null -> NOT_READY
                    else -> status.optString("problem").ifBlank { "failed" }
                },
                include = it.optJSONArray("include").strings(), exclude = it.optJSONArray("exclude").strings(),
            )
        }
    }

    fun startSignIn(context: Context, id: String, done: String, back: String): SignInState = state(ask("connectors_bridge", "start_sign_in", id, home(context), done, back))
    fun signInState(flow: String): SignInState = state(ask("connectors_bridge", "sign_in_state", flow))
    fun cancelSignIn(flow: String) { ask("connectors_bridge", "cancel_sign_in", flow) }
    fun forget(context: Context, id: String) { ask("connectors_bridge", "forget_connector", id, home(context)) }

    private fun state(json: JSONObject) = if (json.optBoolean("ok")) {
        SignInState(json.optString("flow"), json.optString("state"), json.optString("address"), json.optString("problem"), json.optInt("tools"))
    } else {
        SignInState("", "failed", "", json.optString("problem").ifBlank { "failed" }, 0)
    }

    fun searchSkills(context: Context, query: String): Result<List<FoundSkill>> = ask("skill_market", "search_skills", query, home(context)).result {
        optJSONArray("skills").objects().map {
            FoundSkill(it.optString("id"), it.optString("name"), it.optString("repo"), it.optInt("installs"), it.optBoolean("trusted"), it.optBoolean("installed"))
        }
    }

    fun checkSkill(context: Context, id: String): Result<CheckedSkill> = ask("skill_market", "check_skill", id, home(context)).result {
        CheckedSkill(
            optString("check"), optString("name"), optString("description"), optInt("files"), optInt("scripts"), optString("source"),
            optBoolean("trusted"), optString("verdict"), optJSONArray("findings").objects().map { "${it.optString("text")} (${it.optString("file")})" },
        )
    }

    fun installChecked(context: Context, check: String): Result<CapabilitiesSnapshot> =
        ask("skill_market", "install_checked", check, home(context)).result { CapabilitiesBridge.parse(this) }

    fun discard(check: String) { ask("skill_market", "discard_check", check) }

    fun removeSkill(context: Context, name: String): Result<CapabilitiesSnapshot> =
        ask("skill_market", "remove_skill", name, home(context)).result { CapabilitiesBridge.parse(this) }

    private fun <T> JSONObject.result(read: JSONObject.() -> T): Result<T> =
        if (optBoolean("ok")) runCatching { read() } else Result.failure(IllegalStateException(optString("error").ifBlank { "failed" }))

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }
}
