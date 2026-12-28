package com.mobilefork.hermesagent.ui.brain

import android.content.Context
import org.json.JSONObject

/**
 * What the agent can do with the person's library and calendar. Both tools take one JSON object with an
 * `action`, and always answer with a JSON object: the result, or `{"error": …}` saying what to fix.
 */
class BrainAgentTools(private val context: Context) {
    fun library(args: JSONObject): JSONObject = LibraryAgentTool(context).run(args)

    fun calendar(args: JSONObject): JSONObject = CalendarAgentTool(context).run(args)
}
