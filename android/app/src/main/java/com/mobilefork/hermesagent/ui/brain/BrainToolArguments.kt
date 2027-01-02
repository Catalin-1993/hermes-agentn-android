package com.mobilefork.hermesagent.ui.brain

import java.time.LocalDate
import java.time.LocalTime
import org.json.JSONArray
import org.json.JSONObject

/** What the agent has to correct; its message is the tool's answer. */
internal class ToolError(message: String) : Exception(message)

internal fun toolError(message: String): Nothing = throw ToolError(message)

/** A tool always answers with a JSON object: the result, or `{"error": …}` saying what to fix. */
internal fun toolAnswer(block: () -> JSONObject): JSONObject = try {
    block()
} catch (e: Exception) {
    JSONObject().put("error", e.message ?: e::class.java.simpleName)
}

/** What a check answers for a change that would leave everything as it is. */
internal fun nothingToChange(): JSONObject = JSONObject().put("unchanged", true)

internal fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name).trim()

internal fun JSONObject.day(name: String): LocalDate? = text(name).takeIf { it.isNotEmpty() }?.let { value ->
    runCatching { LocalDate.parse(value) }.getOrNull() ?: toolError("'$value' is not a date. Use YYYY-MM-DD.")
}

internal fun JSONObject.clock(name: String): LocalTime? = text(name).takeIf { it.isNotEmpty() }?.let { value ->
    val parts = Regex("^(\\d{1,2}):(\\d{2})$").find(value) ?: toolError("'$value' is not a time. Use HH:MM, 24-hour.")
    runCatching { LocalTime.of(parts.groupValues[1].toInt(), parts.groupValues[2].toInt()) }.getOrNull() ?: toolError("'$value' is not a valid time.")
}

/** A list the model may also write as one text with commas. */
internal fun JSONObject.words(name: String): List<String> = when (val raw = opt(name)) {
    is JSONArray -> (0 until raw.length()).map { raw.optString(it) }
    null, JSONObject.NULL -> emptyList()
    else -> raw.toString().split(',')
}.map { it.trim() }.filter { it.isNotEmpty() }
