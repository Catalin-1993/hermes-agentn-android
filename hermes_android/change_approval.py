"""Nothing changes on the phone until the person accepts it (Kotlin: approval/ChangeApprovalBridge).

Every tool call passes ``hermes_cli.plugins._dispatch_pre_tool_call_hooks``; inside the Android app
that asks :func:`review_change` first. A call that would save, change or delete something becomes a
proposal the app shows as a card with Accept, Edit and Reject. The call waits for the answer: Accept
runs it (with the person's edits), Reject or no answer blocks it and tells the model so. A prompt
cannot talk its way past this, because the model never decides whether a call needs approval.
"""
from __future__ import annotations

import json
import re
import shlex
from typing import Any, Callable

from hermes_android.device_bridge import _call_android_bridge

_BRIDGE_CLASS = "com.mobilefork.hermesagent.approval.ChangeApprovalBridge"
_CHECK_CLASS = "com.mobilefork.hermesagent.ui.brain.BrainAgentBridge"
_PREVIEW_CHARS = 4_000

# Programs that only look. Anything else, any redirection or command chaining, needs approval.
_READ_ONLY_PROGRAMS = frozenset({
    "ls", "cat", "head", "tail", "grep", "egrep", "fgrep", "rg", "wc", "pwd", "echo", "printf",
    "stat", "file", "du", "df", "date", "whoami", "id", "uname", "which", "type", "env", "printenv",
    "ps", "top", "free", "uptime", "tree", "less", "more", "sort", "uniq", "cut", "tr", "diff",
    "md5sum", "sha256sum", "basename", "dirname", "realpath", "readlink", "jq", "cal", "true",
})
_SHELL_WRITES = re.compile(r">|`|\$\(|;|&&|\|\||\btee\b|-delete\b|-exec\b|--output\b|\bsed\s+-i")


def _is_read_only_command(command: str) -> bool:
    if not command.strip() or _SHELL_WRITES.search(command):
        return False
    for segment in command.split("|"):
        try:
            words = shlex.split(segment)
        except ValueError:
            return False
        if not words or words[0].rsplit("/", 1)[-1] not in _READ_ONLY_PROGRAMS:
            return False
    return True


def _action(args: dict[str, Any]) -> str:
    return str(args.get("action") or "").strip().lower()


def _library(args: dict[str, Any]) -> dict[str, Any] | None:
    action = _action(args)
    titles = {"create": "Add to Library", "update": "Change a Library note", "append": "Add to a Library page",
              "move": "Move a Library page", "delete": "Delete from Library", "restore": "Bring back from the trash"}
    if action not in titles:
        return None
    target = args.get("title") or args.get("id") or ""
    editable = {"create": ["title", "content", "tags"], "update": ["title", "content", "tags"], "append": ["content"]}.get(action, [])
    note = "Pages inside this one go to the trash with it, for 30 days." if action == "delete" else ""
    return {"kind": action, "title": titles[action], "target": str(target), "editable": editable, "note": note,
            "emptied": _emptied(args, "parent_id")}


def _emptied(args: dict[str, Any], *names: str) -> dict[str, str]:
    """What the call takes away. An empty value is said on the card as well, or the person would accept it unseen."""
    return {name: "none" for name in names if name in args and args[name] in ("", [])}


def _calendar(args: dict[str, Any]) -> dict[str, Any] | None:
    action = _action(args)
    titles = {"create": "Add a calendar event", "update": "Change a calendar event", "delete": "Delete a calendar event"}
    if action not in titles:
        return None
    editable = [] if action == "delete" else ["title", "date", "start_time", "end_time", "location", "description"]
    return {"kind": action, "title": titles[action], "target": str(args.get("title") or args.get("id") or ""),
            "editable": editable, "emptied": {} if action != "update" else _emptied(
                args, "location", "description", "repeat", "repeat_until", "reminders", "page_id")}


def _goals(args: dict[str, Any]) -> dict[str, Any] | None:
    action = _action(args)
    titles = {"create": "Add a goal", "update": "Change a goal", "delete": "Delete a goal"}
    if action not in titles:
        return None
    editable = [] if action == "delete" else ["title", "details", "deadline", "steps"]
    return {"kind": action, "title": titles[action], "target": str(args.get("title") or args.get("id") or ""),
            "editable": editable}


def _write_file(args: dict[str, Any]) -> dict[str, Any]:
    return {"kind": "write", "title": "Write a file", "target": str(args.get("path") or ""), "editable": ["content"]}


def _patch(args: dict[str, Any]) -> dict[str, Any]:
    editable = ["patch"] if str(args.get("mode") or "") == "patch" else ["new_string"]
    return {"kind": "update", "title": "Change a file", "target": str(args.get("path") or ""), "editable": editable}


def _shared_folder_write(args: dict[str, Any]) -> dict[str, Any]:
    return {"kind": "write", "title": "Write to a shared folder", "target": str(args.get("relative_path") or args.get("path") or ""),
            "editable": ["content"]}


def _memory(args: dict[str, Any]) -> dict[str, Any]:
    action = _action(args) or "update"
    titles = {"add": "Remember something", "replace": "Change something remembered", "remove": "Forget something"}
    editable = ["content"] if action in ("add", "replace") and "content" in args else []
    return {"kind": "delete" if action == "remove" else action, "title": titles.get(action, "Change memory"),
            "target": str(args.get("target") or "memory"), "editable": editable}


def _skill(args: dict[str, Any]) -> dict[str, Any]:
    action = _action(args) or "change"
    editable = [key for key in ("content", "file_content", "new_string") if key in args]
    return {"kind": "delete" if action in ("delete", "remove_file") else "update",
            "title": f"Skill: {action.replace('_', ' ')}", "target": str(args.get("name") or ""), "editable": editable}


def _terminal(args: dict[str, Any]) -> dict[str, Any] | None:
    command = str(args.get("command") or "")
    if _is_read_only_command(command):
        return None
    return {"kind": "run", "title": "Run a command that can change the phone", "target": "", "editable": ["command"]}


def _process(args: dict[str, Any]) -> dict[str, Any] | None:
    if _action(args) not in ("kill", "write", "submit"):
        return None
    return {"kind": "run", "title": f"Process: {_action(args)}", "target": str(args.get("session_id") or ""), "editable": []}


_CHANGE_RULES: dict[str, Callable[[dict[str, Any]], dict[str, Any] | None]] = {
    "brain_library": _library,
    "brain_calendar": _calendar,
    # brain_browser is not here: only the app knows what a press on the page does, so it asks there.
    "brain_goals": _goals,
    "write_file": _write_file,
    "patch": _patch,
    "android_shared_folder_write": _shared_folder_write,
    "memory": _memory,
    "skill_manage": _skill,
    "terminal": _terminal,
    "process_manage": _process,
}


_DESTRUCTIVE_WORDS = re.compile(r"delete|remove|archive|cancel|revoke|refund|purge|drop", re.IGNORECASE)

_MONEY_WORDS = frozenset({
    "pay", "payment", "payments", "payout", "payouts", "charge", "charges", "purchase", "buy", "checkout", "order", "orders",
    "transfer", "transfers", "refund", "refunds", "donate", "subscribe", "subscription", "subscriptions",
})
_SEND_WORDS = frozenset({
    "send", "reply", "forward", "post", "publish", "message", "messages", "email", "mail", "invite", "comment", "share",
})


def _connector(tool_name: str, args: dict[str, Any]) -> dict[str, Any] | None:
    """A connected service: anything but reading touches the person's real account."""
    from hermes_android.mcp_config import TOOL_FACTS

    facts = TOOL_FACTS.get(tool_name)
    if facts is None or facts["reads"]:
        return None
    from hermes_android.connectors_bridge import label_for

    service = label_for(facts["server"])
    action = re.sub(r"[_\-.]+", " ", re.sub(r"(?<=[a-z0-9])(?=[A-Z])", " ", facts["tool"])).strip().lower()
    action = re.sub(rf"^{re.escape(facts['server'].lower())}\s+", "", action)
    words = set(action.split())
    if _DESTRUCTIVE_WORDS.search(facts["tool"]) and "refund" not in words:
        kind = "delete"
    elif words & _MONEY_WORDS:
        kind = "pay"  # money leaves: the app also asks for the fingerprint or the PIN
    else:
        kind = "send" if words & _SEND_WORDS else "update"
    return {"kind": kind, "title": f"{service}: {action}",
            "target": service, "editable": [key for key, value in args.items() if isinstance(value, str)]}


def proposal_for(tool_name: str, args: dict[str, Any] | None) -> dict[str, Any] | None:
    """What the card shows for a call that changes something, or ``None`` for one that only reads."""
    rule = _CHANGE_RULES.get(tool_name)
    arguments = dict(args or {})
    proposal = rule(arguments) if rule else _connector(tool_name, arguments)
    if proposal is None:
        return None
    shown = {key: value for key, value in arguments.items() if value not in (None, "", [], {})}
    text = {key: _as_text(value) for key, value in shown.items()}
    preview = {**{key: value[:_PREVIEW_CHARS] for key, value in text.items()}, **proposal.pop("emptied", {})}
    # A shortened field stays read-only: accepting an edit of it would save the shortened text.
    truncated = [key for key, value in text.items() if len(value) > _PREVIEW_CHARS]
    proposal["editable"] = [key for key in proposal["editable"] if key in text and key not in truncated]
    return {"tool": tool_name, "fields": preview, "truncated": truncated, **proposal}


def _as_text(value: Any) -> str:
    if isinstance(value, str):
        return value
    if isinstance(value, list) and all(isinstance(item, str) for item in value):
        return ", ".join(value)
    return json.dumps(value, ensure_ascii=False)


_APP_TOOLS = frozenset({"brain_library", "brain_calendar", "brain_goals"})


def _not_worth_asking(tool_name: str, args: dict[str, Any]) -> str | None:
    """Why the person need not be asked: the change cannot be made as it is, or it is made already.

    Without this they accepted a change that then failed (a page without its id), and were asked
    again for each new try. When the app cannot tell, they are asked as always.
    """
    if tool_name not in _APP_TOOLS:
        return None
    try:
        given = {key: value for key, value in args.items() if value is not None}
        look = json.loads(str(_call_android_bridge(_CHECK_CLASS, "checkJson", tool_name, json.dumps(given, ensure_ascii=False))))
    except Exception:
        return None
    if not isinstance(look, dict):
        return None
    if look.get("error"):
        return f"Nothing was changed, and the person was not asked yet, because the call has to be corrected first: {look['error']}"
    if look.get("unchanged"):
        return "It is like this already: there is nothing left to change, so the person was not asked again. Tell them it is done."
    return None


def _ask_the_person(proposal: dict[str, Any]) -> dict[str, Any]:
    raw = _call_android_bridge(_BRIDGE_CLASS, "requestJson", json.dumps(proposal, ensure_ascii=False))
    answer = json.loads(str(raw))
    return answer if isinstance(answer, dict) else {}


def review_change(
    tool_name: str,
    args: dict[str, Any] | None,
    ask: Callable[[dict[str, Any]], dict[str, Any]] = _ask_the_person,
) -> tuple[str | None, dict[str, Any] | None]:
    """``(block_message, edited_args)``: ``(None, None)`` lets a read through untouched."""
    proposal = proposal_for(tool_name, args)
    if proposal is None:
        return None, None
    pointless = _not_worth_asking(tool_name, dict(args or {}))
    if pointless:
        return pointless, None
    try:
        answer = ask(proposal)
    except Exception as exc:  # no app to ask means no change
        return (f"Not done: the change could not be shown to the person for approval ({exc}).", None)
    if str(answer.get("decision") or "").lower() != "accept":
        reason = str(answer.get("reason") or "").strip()
        detail = f" ({reason})" if reason else ""
        return (
            "The person rejected this change, so nothing was saved, changed or deleted"
            f"{detail}. Do not retry it unless they ask; say briefly what you would have done.",
            None,
        )
    edited = answer.get("arguments")
    if isinstance(edited, dict):
        merged = dict(args or {})
        merged.update({key: edited[key] for key in proposal["editable"] if key in edited})
        return None, merged
    return None, None
