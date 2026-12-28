package com.mobilefork.hermesagent.teach

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

enum class TeachAct { Open, Click, Type, Choose, Check, Press, Scroll, Back, File, Frame }

/** One thing the person did in the browser while recording, with what is needed to find the same place again. */
data class TeachStep(
    val act: TeachAct,
    /** What the element is called on the page. */
    val label: String = "",
    val kind: String = "",
    val selector: String = "",
    /** The selector names the element itself, not the place it happened to stand in. */
    val sure: Boolean = false,
    /** What was typed or chosen, "on" or "off" for a box, "down" or "up" for scrolling. */
    val value: String = "",
    /** A password, a code or a card: what was typed is not here, and the agent never types it. */
    val secret: Boolean = false,
    /** Pressing it sends a form. */
    val submits: Boolean = false,
    /** Only looks something up. */
    val search: Boolean = false,
    val link: Boolean = false,
    /** The page it was done on; for [TeachAct.Open] the page that was opened. */
    val url: String = "",
    /** The page it led to. */
    val opens: String = "",
) {
    /** The same field, box or list, on the same site. */
    fun sameElement(other: TeachStep) = selector.isNotBlank() && selector == other.selector && siteOf(url) == siteOf(other.url)

    fun toJson(): JSONObject = JSONObject().put("act", act.name).apply {
        fun text(key: String, value: String) { if (value.isNotEmpty()) put(key, value) }
        fun flag(key: String, value: Boolean) { if (value) put(key, true) }
        text("label", label); text("kind", kind); text("selector", selector); text("value", value); text("url", url); text("opens", opens)
        flag("sure", sure); flag("secret", secret); flag("submits", submits); flag("search", search); flag("link", link)
    }

    companion object {
        fun fromJson(o: JSONObject): TeachStep? {
            val act = TeachAct.entries.firstOrNull { it.name == o.optString("act") } ?: return null
            return TeachStep(
                act, o.optString("label"), o.optString("kind"), o.optString("selector"), o.optBoolean("sure"), o.optString("value"),
                o.optBoolean("secret"), o.optBoolean("submits"), o.optBoolean("search"), o.optBoolean("link"), o.optString("url"), o.optString("opens"),
            )
        }
    }
}

internal fun List<TeachStep>.stepsJson(): JSONArray = JSONArray().also { all -> forEach { all.put(it.toJson()) } }

internal fun stepsFrom(json: JSONArray?): List<TeachStep> =
    (0 until (json?.length() ?: 0)).mapNotNull { json?.optJSONObject(it)?.let(TeachStep::fromJson) }

const val MAX_TEACH_STEPS = 200

/** Reads one event of the page's recorder, seen on [page]; null for anything that is not a step worth keeping. */
internal fun parseTeachEvent(json: String, page: String = ""): TeachStep? {
    val event = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val act = when (event.optString("type")) {
        "click" -> TeachAct.Click
        "input" -> TeachAct.Type
        "choose" -> TeachAct.Choose
        "check" -> TeachAct.Check
        "key" -> TeachAct.Press
        "scroll" -> TeachAct.Scroll
        "file" -> TeachAct.File
        "frame" -> TeachAct.Frame
        else -> return null
    }
    val secret = event.optBoolean("secret")
    val step = TeachStep(
        act = act,
        label = event.optString("label").trim().replace(Regex("\\s+"), " ").take(100),
        kind = event.optString("kind").take(30),
        selector = event.optString("selector").take(600),
        sure = event.optBoolean("sure"),
        value = if (secret) "" else event.optString("value").take(4_000),
        secret = secret,
        submits = event.optBoolean("submits"),
        search = event.optBoolean("search"),
        link = event.optBoolean("link"),
        url = tidyAddress(page),
    )
    val nameless = step.selector.isBlank() && step.label.isBlank()
    return step.takeUnless { nameless && act != TeachAct.Scroll && act != TeachAct.Frame }
}

/**
 * Adds a step to the recording. What is only the way to a step is not one: the tap that puts the cursor in a
 * field, a text on its way to its last wording, a list scrolled bit by bit.
 */
internal fun List<TeachStep>.plusStep(step: TeachStep): List<TeachStep> {
    val last = lastOrNull() ?: return listOf(step)
    val again = when (step.act) {
        // Nothing was done on the page that was open before.
        TeachAct.Open -> last.act == TeachAct.Open
        TeachAct.Type -> {
            // A chat box that empties itself once its message is sent.
            if (last.act == TeachAct.Press && last.sameElement(step) && step.value.isEmpty() && !step.secret) return this
            last.sameElement(step) && (last.act == TeachAct.Type || last.act == TeachAct.Click)
        }
        TeachAct.Choose, TeachAct.Check -> last.act == step.act && last.sameElement(step)
        TeachAct.Scroll -> last.act == TeachAct.Scroll
        else -> false
    }
    return when {
        again -> dropLast(1) + step
        size >= MAX_TEACH_STEPS -> this
        else -> this + step
    }
}

/** The page changed while recording: it is where the last step led, or the page the recording starts from. */
internal fun List<TeachStep>.landedOn(address: String): List<TeachStep> {
    if (!address.startsWith("http")) return this
    val url = tidyAddress(address)
    val at = indexOfLast { it.act != TeachAct.Scroll }
    if (at < 0) return listOf(TeachStep(TeachAct.Open, url = url))
    val step = this[at]
    if (step.opens == url || (step.opens.isEmpty() && step.url == url)) return this
    return toMutableList().also { it[at] = step.copy(opens = url) }
}

private val TRACKING = Regex(
    "^(utm_.*|gclid|gbraid|wbraid|fbclid|msclkid|igshid|mc_eid|_gl|ved|ei|sca_esv|sca_upv|sxsrf|gs_lcp|gs_lp|gs_ssp|sclient|uact|oq|aqs|iflsig|rlz|sourceid|biw|bih|dpr|usg|sa|cshid)$",
    RegexOption.IGNORE_CASE,
)

/** The address without what only follows the visitor around. */
internal fun tidyAddress(url: String): String {
    val query = url.substringAfter('?', "").substringBefore('#')
    if (query.isEmpty()) return url.take(2_000)
    val kept = query.split('&').filterNot { TRACKING.matches(it.substringBefore('=')) }
    val hash = url.substringAfter('#', "").let { if (it.isEmpty()) "" else "#$it" }
    return (url.substringBefore('?') + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&")) + hash).take(2_000)
}

internal fun siteOf(url: String): String = runCatching { URI(url.substringBefore('?').substringBefore('#')).host }.getOrNull().orEmpty().removePrefix("www.")

/** An address as a person reads it. */
internal fun shownAddress(url: String): String = url.substringAfter("://").removePrefix("www.").substringBefore('?').trimEnd('/').take(80)

/** A step in plain words, as the agent reads it. */
internal fun TeachStep.describe(): String {
    val name = label.ifBlank { null }?.let { "\"$it\"" }
    val said = when (act) {
        TeachAct.Open -> "Open $url"
        TeachAct.Click -> "Press ${name ?: "a $kind without a name"}"
        TeachAct.Type -> if (secret) "Type a password or a code into ${name ?: "the field"} (only the person can)" else "Type \"$value\" into ${name ?: "the field"}"
        TeachAct.Choose -> "Choose \"$value\" in ${name ?: "the list"}"
        TeachAct.Check -> (if (value == "off") "Clear " else "Tick ") + (name ?: "the box")
        TeachAct.Press -> "Press Enter in ${name ?: "the field"}"
        TeachAct.Scroll -> "Scroll $value"
        TeachAct.Back -> "Go back to the page before"
        TeachAct.File -> "Choose a file for ${name ?: "the page"} (only the person can)"
        TeachAct.Frame -> "Do something inside the embedded part ${name ?: "of the page"}"
    }
    return if (opens.isBlank() || act == TeachAct.Open) said else "$said, which opens ${opens.take(200)}"
}
