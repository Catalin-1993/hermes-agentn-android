package com.mobilefork.hermesagent.freemodels

import org.json.JSONArray
import org.json.JSONObject

/**
 * One chat request in the common form, and in the form each service takes it. A conversation passes from one
 * service to another, so what only one of them understands stays with that one.
 */
internal class FreeModelRequest(private val asked: JSONObject) {
    val stream: Boolean = asked.optBoolean("stream")
    private val messages = asked.optJSONArray("messages").items()
    val images: Boolean = messages.any { message -> (message.opt("content") as? JSONArray).items().any { it.optString("type") == "image_url" } }

    /** Close enough to choose a service by; a picture counts as its description would. */
    val tokens: Int = messages.sumOf { message ->
        val content = message.opt("content")
        val written = if (content is JSONArray) content.items().sumOf { if (it.optString("type") == "image_url") 4_000 else it.optString("text").length } else message.optString("content").length
        written + (message.optJSONArray("tool_calls")?.toString()?.length ?: 0) + 16
    }.plus(asked.optJSONArray("tools")?.toString()?.length ?: 0) / 4

    fun fits(model: FreeModel): Boolean = when {
        images && !model.images -> false
        // Its free plan counts 8,000 tokens a minute, the answer included.
        model.service == FreeService.Groq -> tokens <= GROQ_QUESTION
        else -> tokens < model.context
    }

    fun bodyFor(model: FreeModel): JSONObject {
        val body = JSONObject().put("model", model.id)
        passed.forEach { name -> asked.opt(name)?.takeIf { it != JSONObject.NULL }?.let { body.put(name, it) } }
        body.put("messages", JSONArray(messages.map { message(it, model.service) }))
        asked.optJSONArray("tools")?.takeIf { it.length() > 0 }?.let { tools ->
            body.put("tools", if (model.service == FreeService.Gemini) JSONArray(tools.items().map(::geminiTool)) else tools)
        } ?: body.remove("tool_choice")
        val wanted = asked.optInt("max_completion_tokens", asked.optInt("max_tokens"))
        val most = if (model.service == FreeService.Groq) GROQ_ANSWER else model.maxOutput
        val answer = if (wanted > 0 && most > 0) minOf(wanted, most) else if (model.service == FreeService.Groq) GROQ_ANSWER else wanted
        if (answer > 0) body.put("max_tokens", answer)
        return body
    }

    private fun message(message: JSONObject, service: FreeService): JSONObject {
        val sent = JSONObject().put("role", message.optString("role").let { if (it == "developer") "system" else it })
        sent.put("content", message.opt("content") ?: JSONObject.NULL)
        message.optString("tool_call_id").takeIf { it.isNotBlank() }?.let { sent.put("tool_call_id", it) }
        message.optJSONArray("tool_calls")?.takeIf { it.length() > 0 }?.let { calls ->
            sent.put("tool_calls", JSONArray(calls.items().map { call ->
                val function = call.optJSONObject("function") ?: JSONObject()
                JSONObject().put("id", call.optString("id")).put("type", "function")
                    .put("function", JSONObject().put("name", function.optString("name")).put("arguments", function.optString("arguments").ifBlank { "{}" }))
                    .apply { if (service == FreeService.Gemini) put("extra_content", call.optJSONObject("extra_content")?.takeIf { it.has("google") } ?: unsigned()) }
            }))
        }
        return sent
    }

    /** Gemini wants its own signature on every call; a call another service made has none, which Google allows to be said. */
    private fun unsigned() = JSONObject().put("google", JSONObject().put("thought_signature", "skip_thought_signature_validator"))

    private fun geminiTool(tool: JSONObject): JSONObject {
        val function = JSONObject(tool.optJSONObject("function").toString())
        function.remove("strict")
        function.put("parameters", geminiSchema(function.optJSONObject("parameters")).takeIf { it.length() > 0 } ?: JSONObject().put("type", "object").put("properties", JSONObject()))
        return JSONObject().put("type", "function").put("function", function)
    }

    companion object {
        private const val GROQ_QUESTION = 5_500
        private const val GROQ_ANSWER = 2_000
        private val passed = listOf("stream", "stream_options", "temperature", "top_p", "stop", "tool_choice", "response_format")

        /** The part of JSON Schema Gemini takes, as in `agent/gemini_schema.py`. */
        private val schemaKeys = setOf(
            "type", "format", "title", "description", "nullable", "enum", "maxItems", "minItems", "properties", "required", "minProperties",
            "maxProperties", "minLength", "maxLength", "pattern", "example", "anyOf", "propertyOrdering", "default", "items", "minimum", "maximum",
        )

        internal fun geminiSchema(schema: JSONObject?): JSONObject {
            val clean = JSONObject()
            schema ?: return clean
            schema.keys().asSequence().filter { it in schemaKeys }.forEach { key ->
                when (key) {
                    "properties" -> schema.optJSONObject(key)?.let { all -> clean.put(key, JSONObject().apply { all.keys().forEach { put(it, geminiSchema(all.optJSONObject(it))) } }) }
                    "items" -> clean.put(key, geminiSchema(schema.optJSONObject(key)))
                    "anyOf" -> schema.optJSONArray(key)?.let { clean.put(key, JSONArray(it.items().map(::geminiSchema))) }
                    "enum" -> schema.optJSONArray(key)?.texts()?.distinct()?.takeIf { it.isNotEmpty() }?.let { clean.put(key, JSONArray(it)) }
                    else -> clean.put(key, schema.get(key))
                }
            }
            val named = clean.optJSONObject("properties")
            val required = clean.optJSONArray("required").texts().filter { named?.has(it) == true }
            if (required.isEmpty()) clean.remove("required") else clean.put("required", JSONArray(required))
            return clean
        }
    }
}
