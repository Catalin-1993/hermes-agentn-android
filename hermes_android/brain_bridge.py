"""The agent's door to the app: library and calendar (Kotlin: ui/brain/BrainAgentBridge), goals (goals/
GoalAgentBridge) and the browser it shares with the person (browser/AgentBrowserBridge)."""
from __future__ import annotations

import json
from typing import Any

from hermes_android.device_bridge import _bridge_json_result, _call_android_bridge

_BRAIN_BRIDGE_CLASS = "com.mobilefork.hermesagent.ui.brain.BrainAgentBridge"
_GOALS_BRIDGE_CLASS = "com.mobilefork.hermesagent.goals.GoalAgentBridge"
_BROWSER_BRIDGE_CLASS = "com.mobilefork.hermesagent.browser.AgentBrowserBridge"


def _call_brain_bridge(method_name: str, *args: Any) -> Any:
    return _call_android_bridge(_BRAIN_BRIDGE_CLASS, method_name, *args)


def _app_answer(method_name: str, *args: Any) -> dict[str, Any]:
    """What the app answered, its own errors included: those already say what to correct. Only a call
    that never reached the app is explained here, so the model reports it instead of guessing a cause."""
    failed: list[Exception] = []

    def call(method: str, *values: Any) -> Any:
        try:
            return _call_brain_bridge(method, *values)
        except Exception as exc:
            failed.append(exc)
            raise

    result = _bridge_json_result(call, method_name, *args)
    if not failed:
        return result
    return {
        "error": f"The app's Library and Calendar bridge failed: {failed[0]}",
        "bridge": "unreachable",
        "note": "This is a fault inside the app, not a missing toolset or an unconnected gateway. "
                "Tell the person this exact error; do not search files for the cause.",
    }


def library_action(arguments: dict[str, Any]) -> dict[str, Any]:
    return _app_answer("libraryJson", json.dumps(arguments, ensure_ascii=False))


def calendar_action(arguments: dict[str, Any]) -> dict[str, Any]:
    return _app_answer("calendarJson", json.dumps(arguments, ensure_ascii=False))


def goals_action(arguments: dict[str, Any]) -> dict[str, Any]:
    return _bridge_json_result(
        lambda method, payload: _call_android_bridge(_GOALS_BRIDGE_CLASS, method, payload),
        "goalsJson",
        json.dumps(arguments, ensure_ascii=False),
    )


def browser_action(arguments: dict[str, Any]) -> dict[str, Any]:
    return _bridge_json_result(
        lambda method, payload: _call_android_bridge(_BROWSER_BRIDGE_CLASS, method, payload),
        "browserJson",
        json.dumps(arguments, ensure_ascii=False),
    )


def bridge_status() -> dict[str, Any]:
    """Whether the app answers, and how many notes and events it holds: the quickest proof the tools work."""
    return _app_answer("statusJson")
