package com.mobilefork.hermesagent.ui.brain

import com.mobilefork.hermesagent.HermesApplication
import org.json.JSONObject

/** What the agent's Python tools call into: one JSON object in, one JSON object out. */
object BrainAgentBridge {
    @JvmStatic
    fun libraryJson(argsJson: String): String = run(argsJson) { tools, args -> tools.library(args) }

    @JvmStatic
    fun calendarJson(argsJson: String): String = run(argsJson) { tools, args -> tools.calendar(args) }

    /** Whether a change can be made, before the person is asked; see [BrainAgentTools.check]. */
    @JvmStatic
    fun checkJson(tool: String, argsJson: String): String = run(argsJson) { tools, args -> tools.check(tool, args) }

    /** Proof the tools work: the app answers and says how much it holds. */
    @JvmStatic
    fun statusJson(): String = runCatching {
        val context = HermesApplication.instance.applicationContext
        JSONObject()
            .put("ok", true)
            .put("library_items", BrainDataStore.library(context).size)
            .put("calendar_events", BrainDataStore.calendar(context).size)
            .toString()
    }.getOrElse { JSONObject().put("error", it.message ?: it.javaClass.simpleName).toString() }

    private fun run(argsJson: String, call: (BrainAgentTools, JSONObject) -> JSONObject): String {
        val args = runCatching { JSONObject(argsJson) }.getOrNull()
            ?: return JSONObject().put("error", "The tool's arguments were not valid JSON.").toString()
        return call(BrainAgentTools(HermesApplication.instance.applicationContext), args).toString()
    }
}
