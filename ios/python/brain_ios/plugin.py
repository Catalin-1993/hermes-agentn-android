"""The iPhone's plugin for the shared core. ``agent_server`` enables it."""

from typing import Any

from brain_ios import app, calendar_tools, library
from hermes_android.change_approval import review_change


def register(ctx: Any) -> None:
    ctx.register_hook("pre_tool_call", _review)
    library.register(ctx)
    calendar_tools.register(ctx)


def _review(tool_name: str, args: dict[str, Any], session_id: str, **_: Any) -> dict[str, Any] | None:
    """Every change waits for the person, by the same rules as on Android."""

    meant = calendar_tools.meant_by(tool_name, args)
    if meant and "error" in meant:
        return {"action": "block", "message": meant["error"]}

    def ask(change: dict[str, Any]) -> dict[str, Any]:
        # A list keeps the agent's order, which Swift's dictionaries do not.
        change = {**change, "fields": list(change["fields"].items())}
        if meant:  # an id says nothing to a person
            now = [meant["title"], meant.get("date"), meant.get("start_time") or meant.get("time")]
            change["fields"].insert(0, ("now", " · ".join(filter(None, now))))
        if tool_name == "write_file" and library.replaces(args.get("path", "")):
            change["note"] = "This replaces the file that is there now."
        return app.ask("approve", {"conversation": session_id, "change": change})

    refusal, edited = review_change(tool_name, args, ask)
    if refusal:
        return {"action": "block", "message": refusal}
    return {"action": "modify", "args": edited} if edited else None
