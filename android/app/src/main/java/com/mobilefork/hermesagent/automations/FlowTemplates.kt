package com.mobilefork.hermesagent.automations

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * References inside a step's text, filled in when the step runs: `{{input}}`, `{{input.<field>}}`,
 * `{{steps.<id>.output}}`, `{{steps.<id>.<field>}}`, `{{trigger.<field>}}`, `{{run.id}}`, `{{date}}`, `{{time}}`.
 * A reference that names nothing becomes empty text, never an error.
 */
object FlowTemplates {
    private val reference = Regex("\\{\\{\\s*([\\w.\\-]+)\\s*\\}\\}")
    private val fenced = Regex("^```(?:json)?\\s*(.*?)\\s*```$", RegexOption.DOT_MATCHES_ALL)

    /** A step's output read as JSON when it is JSON (a fenced block counts), else null. */
    fun data(text: String): Any? {
        val bare = text.trim().let { fenced.find(it)?.groupValues?.get(1) ?: it }
        if (bare.isEmpty() || bare[0] !in "{[") return null
        return runCatching {
            val tokener = JSONTokener(bare)
            val value = tokener.nextValue()
            // Text after the object means this is prose that only starts like JSON.
            if (tokener.nextClean() != 0.toChar()) null else plainJson(value)
        }.getOrNull()
    }

    @Suppress("UNCHECKED_CAST")
    fun dataMap(text: String): Map<String, Any?>? = data(text) as? Map<String, Any?>

    /** The values a step sees, for its templates and for a condition's rule. */
    fun context(
        input: String,
        steps: Map<String, StepState>,
        trigger: Map<String, Any?>,
        runId: String,
        now: LocalDateTime = LocalDateTime.now(),
    ): Map<String, Any?> {
        val values = mapOf(
            "input" to input,
            "output" to input,
            "steps" to steps.mapValues { (_, step) -> mapOf("output" to step.output) + step.data.orEmpty() },
            "trigger" to trigger,
            "run" to mapOf("id" to runId),
            "date" to now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")),
            "time" to now.format(DateTimeFormatter.ofPattern("HH:mm")),
        )
        // A condition reads the previous step's fields by name: `priority = high`.
        return dataMap(input)?.let { it + values + ("input" to it) } ?: values
    }

    fun render(template: String, values: Map<String, Any?>): String = reference.replace(template) { match ->
        val path = match.groupValues[1].split('.')
        if (path == listOf("input")) show(values["output"]) else show(walk(values, path))
    }

    fun hasReference(template: String): Boolean = "{{" in template

    private fun walk(values: Any?, path: List<String>): Any? = path.fold(values) { current, part ->
        when (current) {
            is Map<*, *> -> current[part] ?: fold(part).let { wanted ->
                current.entries.firstOrNull { (key, _) -> key is String && fold(key) == wanted }?.value
            }
            is List<*> -> part.toIntOrNull()?.let(current::getOrNull)
            else -> null
        }
    }

    fun show(value: Any?): String = when (value) {
        null -> ""
        is Map<*, *> -> (jsonOf(value) as JSONObject).toString(2)
        is List<*> -> (jsonOf(value) as JSONArray).toString(2)
        is Boolean -> if (value) "da" else "nu"
        is Double -> if (value % 1.0 == 0.0 && kotlin.math.abs(value) < 1e15) value.toLong().toString() else value.toString()
        else -> value.toString()
    }
}
