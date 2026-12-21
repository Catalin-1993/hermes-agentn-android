package com.mobilefork.hermesagent.automations

enum class StepStatus { pending, running, waiting, succeeded, failed, skipped }

enum class RunStatus(val active: Boolean = false) {
    queued(active = true), running(active = true), waiting(active = true), succeeded, failed, cancelled, rejected
}

/** What one step of a run did: its output text, the fields that came with it, and when. */
data class StepState(
    val nodeId: String,
    val status: StepStatus = StepStatus.pending,
    val output: String = "",
    val data: Map<String, Any?>? = null,
    val error: String = "",
    val startedAt: Long = 0L,
    val finishedAt: Long = 0L,
)

/**
 * Which steps a run reaches and when each may start. A run begins at one step and covers what lies after it
 * (mode "step" covers only that one). A step starts once every covered step that leads into it has finished:
 * it runs when at least one of those links is live and is skipped when none is. Links from steps the run does
 * not cover count as live: their output comes from an earlier run.
 */
class FlowPlan(private val doc: FlowDoc, mode: String, private val start: String) {
    private val steps = doc.nodes.filterNot { it.kind.visual }.associateBy { it.id }
    private val links = doc.edges.filter { it.source in steps && it.target in steps }
    private val incoming = links.groupBy { it.target }
    private val outgoing = links.groupBy { it.source }
    val covered: Set<String> = if (mode == "step") setOf(start) else reachable()

    /** The covered steps, each after every covered step that leads into it; ties go left to right, top to bottom. */
    val order: List<String> = buildList {
        val left = covered.mapNotNull(steps::get).sortedWith(compareBy({ it.x }, { it.y })).toMutableList()
        while (left.isNotEmpty()) {
            val next = left.firstOrNull { node -> incoming[node.id].orEmpty().none { edge -> left.any { it.id == edge.source } } } ?: left.first()
            left.remove(next)
            add(next.id)
        }
    }

    private fun reachable(): Set<String> {
        val found = linkedSetOf<String>()
        val stack = ArrayDeque(listOf(start))
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (found.add(current)) stack.addAll(outgoing[current].orEmpty().map { it.target })
        }
        return found
    }

    /** True or false once the link's source has settled; null while it has not. */
    private fun live(edge: FlowEdge, states: Map<String, StepState>): Boolean? {
        if (edge.source !in covered) return true
        val source = states[edge.source] ?: return null
        return when (source.status) {
            StepStatus.skipped -> false
            StepStatus.succeeded -> {
                val branch = source.data?.get("branch")
                edge.branch == null || branch == null || edge.branch == branch
            }
            else -> null
        }
    }

    /** Steps that may start now, and steps that never will in this run. */
    fun next(states: Map<String, StepState>): Pair<List<String>, List<String>> {
        val ready = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        for (id in order) {
            if ((states[id]?.status ?: StepStatus.pending) != StepStatus.pending) continue
            if (id == start) {
                ready += id
                continue
            }
            val ways = incoming[id].orEmpty().map { live(it, states) }
            if (ways.isEmpty() || ways.any { it == null }) continue
            if (ways.any { it == true }) ready += id else skipped += id
        }
        return ready to skipped
    }

    /** What a step receives as `{{input}}`: the output of the steps that led into it. */
    fun inputOf(id: String, outputs: Map<String, StepState>): String =
        incoming[id].orEmpty().mapNotNull { outputs[it.source]?.output?.takeIf(String::isNotEmpty) }.joinToString("\n\n")
}
