package com.mobilefork.hermesagent.ui.chat.rich

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * A ```ui block: the agent describes what to show as data, and the app draws it with its own
 * components. Nothing in it runs, so it looks the same in every reply, works offline (pictures
 * aside), and cannot do anything the person did not tap.
 */
internal enum class UiKind {
    Header, Cards, Facts, Steps, Flow, Levels, Compare, Gallery, List, Timeline, Callout, Chips,
    Choices, Progress, Text, Chart, Actions, Divider, Section,
}

internal enum class UiTone { Info, Tip, Warning, Success, Danger }

/** One entry of a component. Each kind reads the fields it needs and ignores the rest. */
internal data class UiItem(
    val title: String = "",
    val text: String = "",
    val icon: String = "",
    val image: String = "",
    val badge: String = "",
    val value: String = "",
    val chips: List<String> = emptyList(),
    val time: String = "",
    val send: String = "",
    val number: Double? = null,
    val max: Double? = null,
    val values: List<String> = emptyList(),
)

internal data class UiQuestion(
    val id: String,
    val label: String,
    val options: List<String>,
    val multiple: Boolean,
    val selected: List<Int>,
)

internal data class UiNode(
    val kind: UiKind,
    val title: String = "",
    val subtitle: String = "",
    val text: String = "",
    val image: String = "",
    val badges: List<String> = emptyList(),
    val items: List<UiItem> = emptyList(),
    val columns: Int = 2,
    val tone: UiTone = UiTone.Info,
    val questions: List<UiQuestion> = emptyList(),
    val submit: String = "",
    val chart: ChartSpec? = null,
    /** Column names of a comparison's rows, and the rows themselves: a label and one value per column. */
    val headers: List<String> = emptyList(),
    val rows: List<UiItem> = emptyList(),
)

internal data class UiDocument(
    val title: String = "",
    val subtitle: String = "",
    val nodes: List<UiNode>,
)

internal object UiLimits {
    const val NODES = 40
    const val ITEMS = 24
    const val CHIPS = 12
    const val QUESTIONS = 8
    const val OPTIONS = 8
    const val TEXT = 1200
    const val SHORT = 160
}

internal sealed interface UiParse {
    data class Ok(val document: UiDocument) : UiParse
    data class Refused(val reason: String) : UiParse
}

/**
 * Reads a ```ui block. The root is a document `{title, subtitle, blocks: [...]}`, one component
 * `{type, ...}`, or a bare array of components. Unknown kinds are skipped, so one bad entry never
 * costs the rest; a block with nothing drawable is refused and shows its source.
 */
internal fun parseUiSpec(source: String): UiParse {
    val trimmed = source.trim()
    val nodesJson: List<JSONObject>
    var title = ""
    var subtitle = ""
    try {
        if (trimmed.startsWith("[")) {
            nodesJson = JSONArray(trimmed).objects()
        } else {
            val root = JSONObject(trimmed)
            val list = root.firstArray("blocks", "sections", "components", "children", "items_blocks")
            if (list != null && !root.has("type")) {
                title = root.text("title", "heading")
                subtitle = root.text("subtitle", "description")
                nodesJson = list.objects()
            } else {
                nodesJson = listOf(root)
            }
        }
    } catch (e: JSONException) {
        return UiParse.Refused("not JSON")
    }
    val nodes = nodesJson.take(UiLimits.NODES).mapNotNull(::parseUiNode)
    if (nodes.isEmpty()) return UiParse.Refused("nothing to draw")
    return UiParse.Ok(UiDocument(title = title, subtitle = subtitle, nodes = nodes))
}

private val KIND_NAMES: Map<String, UiKind> = mapOf(
    "header" to UiKind.Header, "hero" to UiKind.Header, "cover" to UiKind.Header,
    "cards" to UiKind.Cards, "grid" to UiKind.Cards, "features" to UiKind.Cards, "tiles" to UiKind.Cards,
    "facts" to UiKind.Facts, "stats" to UiKind.Facts, "metrics" to UiKind.Facts, "info" to UiKind.Callout,
    "steps" to UiKind.Steps, "howto" to UiKind.Steps, "recipe" to UiKind.Steps, "instructions" to UiKind.Steps,
    "flow" to UiKind.Flow, "pipeline" to UiKind.Flow, "process" to UiKind.Flow,
    "levels" to UiKind.Levels, "stack" to UiKind.Levels, "layers" to UiKind.Levels, "tiers" to UiKind.Levels,
    "compare" to UiKind.Compare, "comparison" to UiKind.Compare, "versus" to UiKind.Compare, "vs" to UiKind.Compare,
    "gallery" to UiKind.Gallery, "images" to UiKind.Gallery, "image" to UiKind.Gallery, "photos" to UiKind.Gallery,
    "list" to UiKind.List, "media" to UiKind.List, "rows" to UiKind.List,
    "timeline" to UiKind.Timeline, "history" to UiKind.Timeline, "schedule" to UiKind.Timeline,
    "callout" to UiKind.Callout, "note" to UiKind.Callout, "tip" to UiKind.Callout, "warning" to UiKind.Callout,
    "alert" to UiKind.Callout,
    "chips" to UiKind.Chips, "tags" to UiKind.Chips, "badges" to UiKind.Chips,
    "choices" to UiKind.Choices, "form" to UiKind.Choices, "quiz" to UiKind.Choices, "questions" to UiKind.Choices,
    "poll" to UiKind.Choices,
    "progress" to UiKind.Progress, "bars" to UiKind.Progress, "meters" to UiKind.Progress,
    "text" to UiKind.Text, "paragraph" to UiKind.Text, "markdown" to UiKind.Text,
    "chart" to UiKind.Chart,
    "actions" to UiKind.Actions, "buttons" to UiKind.Actions, "suggestions" to UiKind.Actions,
    "divider" to UiKind.Divider, "separator" to UiKind.Divider,
    "section" to UiKind.Section, "heading" to UiKind.Section, "title" to UiKind.Section,
)

private fun parseUiNode(json: JSONObject): UiNode? {
    val typeName = json.text("type", "kind", "component").lowercase()
    val kind = KIND_NAMES[typeName] ?: return null
    val items = json.firstArray("items", "cards", "steps", "levels", "entries", "options", "images", "stats")
        ?.let(::parseItems)
        .orEmpty()
    val node = UiNode(
        kind = kind,
        title = json.text("title", "heading", "name").take(UiLimits.SHORT),
        subtitle = json.text("subtitle", "description", "caption").take(UiLimits.TEXT),
        text = json.text("text", "body", "content", "message").take(UiLimits.TEXT * 3),
        image = json.text("image", "image_url", "imageUrl", "src", "url").takeIf(::isDrawableImageUrl).orEmpty(),
        badges = json.firstArray("badges", "tags", "chips")?.strings(UiLimits.CHIPS).orEmpty(),
        items = items,
        columns = json.optInt("columns", 2).coerceIn(1, 3),
        tone = when (json.text("tone", "variant", "level").lowercase().ifBlank { typeName }) {
            "tip", "hint", "idea" -> UiTone.Tip
            "warning", "warn", "caution" -> UiTone.Warning
            "success", "ok", "done" -> UiTone.Success
            "danger", "error", "critical" -> UiTone.Danger
            else -> UiTone.Info
        },
        submit = json.text("submit", "submit_label", "button").take(40),
        headers = json.firstArray("columns", "headers", "labels")?.strings(4).orEmpty(),
    )
    return when (kind) {
        UiKind.Header -> node.takeIf { it.title.isNotBlank() || it.image.isNotBlank() }
        UiKind.Callout, UiKind.Text -> node.takeIf { it.text.isNotBlank() || it.title.isNotBlank() }
        UiKind.Section -> node.takeIf { it.title.isNotBlank() || it.text.isNotBlank() }
        UiKind.Divider -> node
        UiKind.Chips -> {
            val chips = json.firstArray("items", "chips", "tags")?.strings(UiLimits.CHIPS).orEmpty()
            node.copy(badges = chips).takeIf { chips.isNotEmpty() }
        }
        UiKind.Gallery -> {
            val single = node.image.takeIf { it.isNotBlank() }?.let { listOf(UiItem(title = node.title, image = it)) }
            val pictures = items.filter { it.image.isNotBlank() }.ifEmpty { single.orEmpty() }
            node.copy(items = pictures).takeIf { pictures.isNotEmpty() }
        }
        UiKind.Compare -> {
            val rows = json.optJSONArray("rows")?.let(::parseCompareRows).orEmpty()
            val things = items.filter { it.values.isEmpty() }
            if (things.size < 2 && rows.isEmpty()) {
                null
            } else {
                node.copy(items = things, rows = rows, headers = node.headers.ifEmpty { things.map { it.title } })
            }
        }
        UiKind.Choices -> {
            val questions = parseQuestions(json)
            node.copy(questions = questions).takeIf { questions.isNotEmpty() }
        }
        UiKind.Chart -> {
            val chartJson = json.optJSONObject("chart") ?: json.optJSONObject("spec") ?: JSONObject(json.toString()).apply {
                put("type", optString("chart_type", optString("chartType", "bar")))
            }
            (parseChartSpec(chartJson.toString()) as? ChartParse.Ok)?.let { node.copy(chart = it.spec) }
        }
        else -> node.takeIf { it.items.isNotEmpty() }
    }
}

private fun parseCompareRows(raw: JSONArray): List<UiItem> = (0 until raw.length()).mapNotNull { index ->
    val row = raw.optJSONObject(index)
    if (row != null) {
        val values = row.firstArray("values", "cells")?.strings(4).orEmpty()
        UiItem(title = row.text("label", "name", "title").take(UiLimits.SHORT), values = values)
            .takeIf { it.title.isNotBlank() && values.isNotEmpty() }
    } else {
        val cells = raw.optJSONArray(index)?.strings(5).orEmpty()
        if (cells.size >= 2) UiItem(title = cells.first(), values = cells.drop(1)) else null
    }
}.take(UiLimits.ITEMS)

private fun parseItems(raw: JSONArray): List<UiItem> = (0 until raw.length()).mapNotNull { index ->
    val value = raw.opt(index)
    when (value) {
        is String -> UiItem(title = value.trim().take(UiLimits.SHORT)).takeIf { it.title.isNotBlank() }
        is JSONObject -> parseItem(value)
        else -> null
    }
}.take(UiLimits.ITEMS)

private fun parseItem(json: JSONObject): UiItem? {
    val rawValue = json.opt("value")
    val item = UiItem(
        title = json.text("title", "name", "label", "heading", "question").take(UiLimits.SHORT),
        text = json.text("text", "description", "desc", "body", "subtitle", "detail").take(UiLimits.TEXT),
        icon = json.text("icon", "emoji_icon", "symbol").lowercase().take(40),
        image = json.text("image", "image_url", "imageUrl", "img", "src", "thumbnail").takeIf(::isDrawableImageUrl).orEmpty(),
        badge = json.text("badge", "tag", "level", "step_label").take(40),
        value = when (rawValue) {
            is Number -> formatPlain(rawValue.toDouble())
            is String -> rawValue.trim().take(UiLimits.SHORT)
            else -> ""
        },
        chips = json.firstArray("chips", "tags", "tech", "keywords")?.strings(UiLimits.CHIPS).orEmpty(),
        time = json.text("time", "date", "when", "duration", "year").take(60),
        send = json.text("send", "prompt", "message", "action").take(WidgetIntentGate.MAX_LENGTH),
        number = (rawValue as? Number)?.toDouble()?.takeIf { it.isFinite() },
        max = (json.opt("max") as? Number)?.toDouble()?.takeIf { it.isFinite() && it > 0 },
        values = json.firstArray("values", "cells")?.strings(4).orEmpty(),
    )
    return item.takeIf { it.title.isNotBlank() || it.text.isNotBlank() || it.image.isNotBlank() || it.value.isNotBlank() }
}

private fun parseQuestions(json: JSONObject): List<UiQuestion> {
    val raw = json.firstArray("questions", "fields")
    val list = if (raw != null) {
        raw.objects()
    } else if (json.has("options")) {
        listOf(json)
    } else {
        emptyList()
    }
    return list.take(UiLimits.QUESTIONS).mapIndexedNotNull { index, question ->
        val options = question.firstArray("options", "choices", "answers")?.let { array ->
            (0 until array.length()).mapNotNull { at ->
                when (val option = array.opt(at)) {
                    is String -> option.trim()
                    is JSONObject -> option.text("label", "title", "name", "value")
                    is Number -> formatPlain(option.toDouble())
                    else -> null
                }?.take(UiLimits.SHORT)?.takeIf { it.isNotBlank() }
            }
        }.orEmpty().take(UiLimits.OPTIONS)
        if (options.size < 2) return@mapIndexedNotNull null
        val selected = when (val chosen = question.opt("selected") ?: question.opt("default")) {
            is Number -> listOf(chosen.toInt())
            is String -> listOf(options.indexOf(chosen))
            is JSONArray -> (0 until chosen.length()).map { chosen.optInt(it, -1) }
            else -> emptyList()
        }.filter { it in options.indices }
        UiQuestion(
            id = question.text("id", "name").ifBlank { "q${index + 1}" },
            label = question.text("label", "question", "title", "text").take(UiLimits.SHORT),
            options = options,
            multiple = question.optBoolean("multiple") || question.text("mode").lowercase() == "multiple",
            selected = selected,
        )
    }
}

/** What a filled-in form sends: one line per question, in the person's own words of the options. */
internal fun choicesAnswerText(questions: List<UiQuestion>, picked: Map<Int, Set<Int>>): String =
    questions.mapIndexedNotNull { index, question ->
        val chosen = picked[index].orEmpty().sorted().mapNotNull { question.options.getOrNull(it) }
        if (chosen.isEmpty()) return@mapIndexedNotNull null
        val answer = chosen.joinToString(", ")
        if (question.label.isBlank()) answer else "${question.label.trimEnd('?', ':', ' ')}: $answer"
    }.joinToString("\n").take(WidgetIntentGate.MAX_LENGTH)

private fun formatPlain(value: Double): String =
    if (value == Math.rint(value) && kotlin.math.abs(value) < 1e15) value.toLong().toString() else value.toString()

private fun JSONObject.text(vararg names: String): String =
    names.firstNotNullOfOrNull { name ->
        when (val value = opt(name)) {
            is String -> value.trim().takeIf { it.isNotEmpty() }
            is Number -> formatPlain(value.toDouble())
            else -> null
        }
    }.orEmpty()

private fun JSONObject.firstArray(vararg names: String): JSONArray? =
    names.firstNotNullOfOrNull { optJSONArray(it) }

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

private fun JSONArray.strings(limit: Int): List<String> = (0 until length()).mapNotNull { index ->
    when (val value = opt(index)) {
        is String -> value.trim().takeIf { it.isNotEmpty() }?.take(UiLimits.SHORT)
        is Number -> formatPlain(value.toDouble())
        is JSONObject -> value.text("label", "name", "title", "value").takeIf { it.isNotEmpty() }
        else -> null
    }
}.take(limit)
