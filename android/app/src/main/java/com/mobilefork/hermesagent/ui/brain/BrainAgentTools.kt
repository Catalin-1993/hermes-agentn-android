package com.mobilefork.hermesagent.ui.brain

import android.content.Context
import com.mobilefork.hermesagent.goals.GoalAgentTools
import org.json.JSONObject

/**
 * What the agent can do with the person's library and calendar. Both tools take one JSON object with an
 * `action`, and always answer with a JSON object: the result, or `{"error": …}` saying what to fix.
 */
class BrainAgentTools(private val context: Context) {
    fun library(args: JSONObject): JSONObject = LibraryAgentTool(context).run(args)

    fun calendar(args: JSONObject): JSONObject = CalendarAgentTool(context).run(args)

    /**
     * Looks at a change before the person is asked about it, and saves nothing: `{"error": …}` when it could
     * not be made, `{"unchanged": true}` when it is made already, and an empty object when it is theirs to decide.
     */
    fun check(tool: String, args: JSONObject): JSONObject = when (tool) {
        "brain_library" -> LibraryAgentTool(context).check(args)
        "brain_calendar" -> CalendarAgentTool(context).check(args)
        "brain_goals" -> GoalAgentTools(context).check(args)
        else -> JSONObject()
    }
}
