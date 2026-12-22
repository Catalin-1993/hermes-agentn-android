package com.mobilefork.hermesagent.freemodels

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What checking a key found: "" when it works, else "key", "network" or "failed". */
data class FreeKeyCheck(val problem: String, val dailyLimit: Int = 0)

/**
 * The free models each service offers now, from the service itself: they come and go every few weeks.
 * Nothing that costs is ever listed, so nothing that costs can be asked.
 */
class FreeModelCatalog(
    private val context: Context,
    private val base: (FreeService) -> String = ::apiBase,
    private val http: OkHttpClient = client,
) {
    fun models(service: FreeService): List<FreeModel> {
        val saved = FreeModels.saved(context, "models-${service.id}")
        val fresh = saved != null && System.currentTimeMillis() - saved.optLong("at") in 0..KEEP_MS
        val text = if (fresh) saved else runCatching {
            JSONObject().put("at", System.currentTimeMillis()).put("data", get(service, "/models").getJSONArray("data").let { trim(service, it) })
                .also { FreeModels.save(context, "models-${service.id}", it) }
        }.getOrNull() ?: saved
        return text?.optJSONArray("data")?.let { choose(service, it) }?.takeIf { it.isNotEmpty() } ?: fallback(service)
    }

    /** Drops what was saved, so the next look asks the service. */
    fun forget(service: FreeService) = FreeModels.save(context, "models-${service.id}", JSONObject())

    fun check(service: FreeService, key: String): FreeKeyCheck = try {
        when (service) {
            FreeService.OpenRouter -> {
                val account = get(service, "/key", key).getJSONObject("data")
                FreeKeyCheck("", if (account.optBoolean("is_free_tier", true)) OPENROUTER_FREE_DAY else OPENROUTER_TOPPED_DAY)
            }
            else -> {
                get(service, "/models", key)
                FreeKeyCheck("")
            }
        }
    } catch (error: Refused) {
        FreeKeyCheck("key")
    } catch (error: IOException) {
        FreeKeyCheck("network")
    } catch (error: Exception) {
        FreeKeyCheck("failed")
    }

    private class Refused : Exception()

    private fun get(service: FreeService, path: String, key: String = FreeModels.key(context, service)): JSONObject {
        val request = Request.Builder().url(base(service) + path).apply { if (key.isNotBlank()) header("Authorization", "Bearer $key") }.build()
        http.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (response.code in 400..403) throw Refused()
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return JSONObject(body)
        }
    }

    companion object {
        private const val KEEP_MS = 6 * 3_600_000L
        const val OPENROUTER_FREE_DAY = 50
        const val OPENROUTER_TOPPED_DAY = 1000
        /** The agent keeps its conversation within this, whichever model answers next. */
        const val CONTEXT = 128_000
        private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()

        fun apiBase(service: FreeService) = when (service) {
            FreeService.OpenRouter -> "https://openrouter.ai/api/v1"
            FreeService.Gemini -> "https://generativelanguage.googleapis.com/v1beta/openai"
            FreeService.Groq -> "https://api.groq.com/openai/v1"
        }

        /** Without a list yet: names the services keep pointing at whatever is current. */
        private fun fallback(service: FreeService): List<FreeModel> = when (service) {
            FreeService.OpenRouter -> listOf(FreeModel(service, "openrouter/free", "OpenRouter Free", CONTEXT, images = true))
            FreeService.Gemini -> listOf("gemini-flash-latest" to "Gemini Flash", "gemini-flash-lite-latest" to "Gemini Flash Lite")
                .map { (id, name) -> FreeModel(service, id, name, 1_000_000, images = true) }
            FreeService.Groq -> listOf("openai/gpt-oss-120b" to "GPT-OSS 120B", "openai/gpt-oss-20b" to "GPT-OSS 20B")
                .map { (id, name) -> FreeModel(service, id, name, 131_072) }
        }

        /** OpenRouter lists hundreds of paid models: only the free ones are kept on the phone. */
        internal fun trim(service: FreeService, data: JSONArray): JSONArray =
            if (service != FreeService.OpenRouter) data else JSONArray(data.items().filter(::costsNothing))

        private fun costsNothing(model: JSONObject): Boolean {
            val id = model.optString("id")
            val price = model.optJSONObject("pricing") ?: return false
            return (id.endsWith(":free") || id == "openrouter/free") && price.length() > 0 &&
                price.keys().asSequence().all { price.optString(it).toDoubleOrNull() == 0.0 }
        }

        internal fun choose(service: FreeService, data: JSONArray): List<FreeModel> = when (service) {
            FreeService.OpenRouter -> openRouter(data)
            FreeService.Gemini -> gemini(data)
            FreeService.Groq -> groq(data)
        }

        /** Not for conversation: moderation, helpers for other models, and very small ones. */
        private val unsuited = Regex("toolcall|guard|safe|moderation|embed|rerank|(?<![\\d.])[0-7](\\.\\d+)?b\\b", RegexOption.IGNORE_CASE)

        private fun openRouter(data: JSONArray): List<FreeModel> {
            val free = data.items().filter(::costsNothing)
            val named = free.filter { model ->
                val id = model.optString("id")
                id != "openrouter/free" && !id.startsWith("~") && !unsuited.containsMatchIn(id) && model.optInt("context_length") >= CONTEXT &&
                    "tools" in model.optJSONArray("supported_parameters").texts()
            }.map { model ->
                val inputs = model.optJSONObject("architecture")?.optJSONArray("input_modalities").texts()
                FreeModel(
                    FreeService.OpenRouter, model.getString("id"),
                    model.optString("name").substringAfter(": ").removeSuffix("(free)").trim().ifBlank { model.getString("id") },
                    model.optInt("context_length"), model.optJSONObject("top_provider")?.optInt("max_completion_tokens") ?: 0,
                    "image" in inputs, agentScore(model),
                )
            }.sortedWith(compareByDescending<FreeModel> { it.score }.thenByDescending { it.context })
            // OpenRouter's own pick among its free models, when the named ones are busy.
            val any = free.firstOrNull { it.optString("id") == "openrouter/free" }?.let { FreeModel(FreeService.OpenRouter, "openrouter/free", "OpenRouter Free", CONTEXT, images = true) }
            return named + listOfNotNull(any)
        }

        private fun agentScore(model: JSONObject): Double {
            val arena = model.optJSONObject("benchmarks")?.optJSONArray("design_arena")?.items().orEmpty()
            val agents = arena.filter { it.optString("arena") == "agents" }.ifEmpty { arena }
            return if (agents.isEmpty()) 0.0 else agents.map { it.optDouble("elo", 0.0) }.average()
        }

        private val geminiFlash = Regex("(?:models/)?gemini-(\\d+(?:\\.\\d+)?)-flash(-lite)?")

        /** The Flash line is the one Google serves for free; each model has a limit of its own. */
        private fun gemini(data: JSONArray): List<FreeModel> {
            val found = data.items().mapNotNull { geminiFlash.matchEntire(it.optString("id")) }
                .map { Triple(it.groupValues[1].toDouble(), it.groupValues[2].isNotEmpty(), it.value.removePrefix("models/")) }
            fun newest(lite: Boolean) = found.filter { it.second == lite }.sortedByDescending { it.first }.take(2)
            return (newest(false) + newest(true)).map { (version, lite, id) ->
                FreeModel(FreeService.Gemini, id, "Gemini $version Flash" + if (lite) " Lite" else "", 1_000_000, images = true)
            }
        }

        private val groqOrder = listOf("openai/gpt-oss-120b", "qwen/", "openai/gpt-oss-20b")

        private fun groq(data: JSONArray): List<FreeModel> = data.items()
            .filter { it.optBoolean("active", true) && !unsuited.containsMatchIn(it.optString("id")) }
            .mapNotNull { model -> groqOrder.indexOfFirst { model.optString("id").startsWith(it) }.takeIf { it >= 0 }?.let { it to model } }
            .sortedBy { it.first }
            .map { (_, model) ->
                val id = model.getString("id")
                FreeModel(FreeService.Groq, id, id.substringAfter('/'), model.optInt("context_window", CONTEXT), model.optInt("max_completion_tokens"))
            }
    }
}

internal fun JSONArray?.items(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)
internal fun JSONArray?.texts(): List<String> = if (this == null) emptyList() else (0 until length()).map(::optString)
