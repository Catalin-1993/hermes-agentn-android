"""The phone's own Calendar and Reminders. Swift does the work in ``PhoneCalendar`` and ``PhoneReminders``."""

import json
from collections.abc import Callable
from typing import Any

from brain_ios import app

TOOLSET = "brain_calendar"


def register(ctx: Any) -> None:
    for name, (request, description, properties) in _TOOLS.items():
        schema = {"name": name, "description": description,
                  "parameters": {"type": "object", "properties": properties, "required": ["action"]}}
        ctx.register_tool(name, TOOLSET, schema, _asking(request, properties), description=description, override=True)


def meant_by(tool_name: str, args: dict[str, Any]) -> dict[str, Any] | None:
    """The event or reminder that a change is about, or ``{"error": ...}``. None for a new one and for other tools."""
    if tool_name not in _TOOLS or args.get("action") not in ("update", "delete"):
        return None
    request, _description, properties = _TOOLS[tool_name]
    found = app.ask(request, {**_said(args, properties), "action": "describe"})
    return found.get("event") or found.get("reminder") or found


def _asking(request: str, properties: dict[str, Any]) -> Callable[..., str]:
    def answer(args: dict[str, Any], **_: Any) -> str:
        return json.dumps(app.ask(request, _said(args, properties)), ensure_ascii=False)

    return answer


def _said(args: dict[str, Any], properties: dict[str, Any]) -> dict[str, Any]:
    """Without what a model left empty. An empty text stays where it clears a field."""
    return {key: value for key, value in args.items()
            if value is not None and not (value == "" and "enum" in properties.get(key, {}))}


def _day(what: str) -> dict[str, str]:
    return {"type": "string", "description": f"{what}, YYYY-MM-DD"}


def _time(what: str) -> dict[str, str]:
    return {"type": "string", "description": f"{what}, HH:MM in 24 hours, in the phone's time zone"}


_ACTION = {"type": "string", "enum": ["list", "create", "update", "delete"]}

# Tool: the name the app knows it by, description, properties.
_TOOLS: dict[str, tuple[str, str, dict[str, Any]]] = {
    "brain_calendar": (
        "calendar",
        "Read and change the phone's Calendar. "
        "list: the events from one day to another, the next 7 days when none is given. "
        "create: title and date; without start_time it lasts all day. "
        "update: id and the fields to change. delete: id. List first to find an id. "
        "For a repeating event also give on_date, the day meant, and scope.",
        {
            "action": _ACTION,
            "id": {"type": "string", "description": "The event's id, from a list."},
            "title": {"type": "string"},
            "date": _day("First day"),
            "end_date": _day("Last day, for an event over several days"),
            "start_time": _time("Start"),
            "end_time": _time("End; one hour after the start when missing"),
            "all_day": {"type": "boolean"},
            "location": {"type": "string"},
            "description": {"type": "string", "description": "Notes"},
            "repeat": {"type": "string", "enum": ["none", "daily", "weekdays", "weekly", "monthly", "yearly"]},
            "repeat_every": {"type": "integer", "description": "2 with weekly is every two weeks."},
            "repeat_until": _day("Last day it repeats"),
            "reminders": {"type": "array", "items": {"type": "integer"}, "description": "Minutes before; [] for none."},
            "on_date": _day("Which day of a repeating event"),
            "scope": {"type": "string", "enum": ["this", "following", "all"],
                      "description": "Only that day, that day and the later ones, or every one."},
            "from": _day("list: first day"),
            "to": _day("list: last day"),
        },
    ),
    "brain_reminders": (
        "reminders",
        "Read and change the phone's Reminders, which notify the person at their time. "
        "list: the open ones, or the done ones with done true. create: title, with a date and time when one is meant. "
        "update: id and the fields to change; done true ticks it off. delete: id. List first to find an id.",
        {
            "action": _ACTION,
            "id": {"type": "string", "description": "The reminder's id, from a list."},
            "title": {"type": "string"},
            "date": {"type": "string", "description": "Due day, YYYY-MM-DD; empty on update to remove it."},
            "time": _time("Due time"),
            "details": {"type": "string", "description": "Notes"},
            "done": {"type": "boolean"},
        },
    ),
}
