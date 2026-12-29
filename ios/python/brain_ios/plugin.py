"""The iPhone's plugin for the shared core. ``agent_server`` enables it."""

from typing import Any

from brain_ios import app
from hermes_android.change_approval import review_change


def register(ctx: Any) -> None:
    ctx.register_hook("pre_tool_call", _review)


def _review(tool_name: str, args: dict[str, Any], session_id: str, **_: Any) -> dict[str, Any] | None:
    """Every change waits for the person, by the same rules as on Android."""

    def ask(change: dict[str, Any]) -> dict[str, Any]:
        # A list keeps the agent's order, which Swift's dictionaries do not.
        change = {**change, "fields": list(change["fields"].items())}
        return app.ask("approve", {"conversation": session_id, "change": change})

    refusal, edited = review_change(tool_name, args, ask)
    if refusal:
        return {"action": "block", "message": refusal}
    return {"action": "modify", "args": edited} if edited else None
