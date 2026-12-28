package com.mobilefork.hermesagent.teach

/** The live page, as far as repeating a recording needs it. Every call answers null when it went well, or why not. */
internal interface ShownPage {
    /** The address that is open now. */
    fun address(): String
    /** Waits until the agent may act; false when the person keeps the browser. */
    fun myTurn(): Boolean
    /** Whether the step's element is on the page at this moment. */
    fun has(step: TeachStep): Boolean
    fun open(url: String): String?
    /** Presses, ticks, chooses or types [value]; the element was just found. */
    fun act(step: TeachStep, value: String): String?
    fun scroll(up: Boolean)
    fun back()
    fun askPerson(step: TeachStep): String?
    fun pause(ms: Long)
}

/** How far a repeat got: every step done, or the one it [stoppedAt] (counted from 1) and [why]. */
internal data class Played(val stoppedAt: Int = 0, val why: String = "", val skipped: List<Int> = emptyList()) {
    val done: Boolean get() = stoppedAt == 0
}

/**
 * Does the recorded steps again. A page is never quite the same twice: it waits for what it looks for, passes
 * over what is not asked this time (a cookie banner, a sign-in that still holds) when a later step is already
 * there, follows a link that moved to where it led, and otherwise stops and says where, for the agent to go on.
 */
internal class TaughtPlayer(private val task: TaughtTask, private val page: ShownPage) {
    private val steps = task.steps
    private val signIn: Set<Int> = buildSet {
        steps.indices.filter { steps[it].secret }.forEach { at ->
            add(at)
            var before = at - 1
            while (before >= maxOf(0, at - 4) && steps[before].act in setOf(TeachAct.Type, TeachAct.Click, TeachAct.Press, TeachAct.Check)) add(before--)
            var after = at + 1
            while (after < steps.size && after <= at + 2 && steps[after].act in setOf(TeachAct.Click, TeachAct.Press, TeachAct.Check)) {
                add(after)
                if (steps[after].act == TeachAct.Click) break
                after++
            }
        }
    }

    fun play(from: Int = 1, values: Map<Int, String> = emptyMap()): Played {
        val skipped = mutableListOf<Int>()
        var at = (from - 1).coerceIn(0, steps.size)
        while (at < steps.size) {
            val why = try {
                once(at, values[at + 1], skipped)
            } catch (interrupted: InterruptedException) {
                throw interrupted
            } catch (error: Exception) {
                error.message ?: error.javaClass.simpleName
            }
            if (why != null) return Played(at + 1, why, skipped)
            at++
        }
        return Played(skipped = skipped)
    }

    /** Null when the step is done or not needed this time, or why it could not be. */
    private fun once(at: Int, value: String?, skipped: MutableList<Int>): String? {
        val step = steps[at]
        if (!page.myTurn()) return "The person is using the browser and has not handed it back."
        val changes = task.changes[at + 1]
        if (changes != null && value == null) return "This step is different each time: $changes. Do it on the page yourself."
        fun pass(orElse: String): String? = if (soonThere(at)) null.also { skipped += at + 1 } else orElse
        return when (step.act) {
            TeachAct.Open -> page.open(value ?: step.url)
            TeachAct.Scroll -> null.also { page.scroll(up = step.value == "up") }
            TeachAct.Back -> null.also { page.back() }
            TeachAct.File -> pass("The person picked a file here, which only they can do: call ask_person.")
            TeachAct.Frame -> pass("The person did something here inside an embedded part of the page that cannot be read: call ask_person.")
            else -> {
                // A new value for a press names another thing to press.
                val wanted = if (value != null && step.act == TeachAct.Click) step.copy(label = value, selector = "", opens = "", link = false) else step
                when (find(wanted, at)) {
                    Found.Here -> if (step.secret) page.askPerson(step) else page.act(wanted, value ?: step.value)
                    Found.Later -> null.also { skipped += at + 1 }
                    Found.ByItsLink -> page.open(step.opens)
                    Found.No -> "What was used here is not on the page now. It may have another name or need another step first."
                }
            }
        }
    }

    private enum class Found { Here, Later, ByItsLink, No }

    private fun find(step: TeachStep, at: Int): Found {
        look(step, at)?.let { return it }
        if (step.link && step.opens.startsWith("http")) return Found.ByItsLink
        // The way here went wrong somewhere: the page the step was done on is opened by its address, once.
        if (step.url.startsWith("http") && samePage(step.url, page.address()).not() && page.open(step.url) == null) look(step, at)?.let { return it }
        return Found.No
    }

    private fun look(step: TeachStep, at: Int): Found? {
        var waited = 0L
        while (true) {
            if (page.has(step)) return Found.Here
            if (waited >= SOON_MS && maySkip(at) && laterIsHere(at)) return Found.Later
            if (waited >= WAIT_MS) return null
            page.pause(POLL_MS)
            waited += POLL_MS
        }
    }

    private fun soonThere(at: Int): Boolean {
        var waited = 0L
        while (waited < SOON_MS * 2) {
            if (laterIsHere(at)) return true
            page.pause(POLL_MS)
            waited += POLL_MS
        }
        return at == steps.lastIndex
    }

    /** A press that sends nothing, or a part of a sign-in, may have nothing to do this time. A text never typed is not passed over. */
    private fun maySkip(at: Int): Boolean {
        val step = steps[at]
        return at in signIn || step.act == TeachAct.Frame || step.act == TeachAct.File || step.act == TeachAct.Scroll || (step.act == TeachAct.Click && !step.submits && at + 1 !in task.changes)
    }

    private fun laterIsHere(at: Int): Boolean {
        for (next in at + 1..minOf(steps.lastIndex, at + LOOK_AHEAD)) {
            when (steps[next].act) {
                TeachAct.Open -> return true
                TeachAct.Scroll, TeachAct.Back, TeachAct.File, TeachAct.Frame -> Unit
                else -> if (page.has(steps[next])) return true
            }
            if (!maySkip(next)) return false
        }
        return false
    }

    private fun samePage(one: String, other: String) = one.substringBefore('#').trimEnd('/') == tidyAddress(other).substringBefore('#').trimEnd('/')

    private companion object {
        const val POLL_MS = 400L
        const val SOON_MS = 2_400L
        const val WAIT_MS = 10_000L
        const val LOOK_AHEAD = 6
    }
}
