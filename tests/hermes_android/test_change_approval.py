"""Inside the Android app, a call that changes something runs only after the person accepts it."""
import json

from hermes_android import change_approval
from hermes_android.change_approval import proposal_for, review_change


def _never_asked(proposal):
    raise AssertionError(f"a read was sent for approval: {proposal}")


def test_reads_pass_without_a_card():
    for tool, args in [
        ("brain_library", {"action": "list"}),
        ("brain_library", {"action": "read", "id": "l-1"}),
        ("brain_library", {"action": "trash"}),
        ("brain_calendar", {"action": "list", "date": "2026-11-19"}),
        ("brain_calendar", {"action": "free", "date": "2026-11-19"}),
        ("brain_goals", {"action": "read", "id": "g-1"}),
        ("read_file", {"path": "/x"}),
        ("terminal", {"command": "ls -la | grep notes"}),
    ]:
        assert review_change(tool, args, ask=_never_asked) == (None, None)


def test_every_change_waits_for_the_person():
    changes = [
        ("brain_library", {"action": "create", "title": "Grafice", "content": "x"}),
        ("brain_library", {"action": "append", "id": "l-1", "content": "- [ ] milk"}),
        ("brain_library", {"action": "move", "id": "l-1", "parent_id": "l-2"}),
        ("brain_library", {"action": "delete", "id": "l-1"}),
        ("brain_library", {"action": "restore", "id": "l-1"}),
        ("brain_calendar", {"action": "update", "id": "e1", "title": "Dentist"}),
        ("brain_goals", {"action": "update", "id": "g-1", "steps": "Run 1 km"}),
        ("write_file", {"path": "/sdcard/a.html", "content": "<p>"}),
        ("patch", {"path": "/a", "old_string": "a", "new_string": "b"}),
        ("android_shared_folder_write", {"relative_path": "a.txt", "content": "x"}),
        ("memory", {"action": "add", "target": "memory", "content": "rule"}),
        ("skill_manage", {"action": "delete", "name": "x"}),
        ("terminal", {"command": "rm -rf notes"}),
        ("terminal", {"command": "echo hi > notes.txt"}),
        ("terminal", {"command": "ls; rm x"}),
    ]
    for tool, args in changes:
        asked = []
        message, _ = review_change(tool, args, ask=lambda p: asked.append(p) or {"decision": "reject"})
        assert asked and asked[0]["tool"] == tool, tool
        assert message and "rejected" in message, tool


def test_accept_runs_the_call_with_only_the_fields_the_card_lets_the_person_edit():
    args = {"action": "create", "title": "Old", "content": "draft"}
    answer = {"decision": "accept", "arguments": {"title": "New", "content": "final", "action": "delete"}}
    message, edited = review_change("brain_library", args, ask=lambda p: answer)
    assert message is None
    assert edited == {"action": "create", "title": "New", "content": "final"}


def test_no_answer_or_no_app_means_no_change():
    assert review_change("write_file", {"path": "/a", "content": "x"}, ask=lambda p: {})[0]

    def unreachable(proposal):
        raise RuntimeError("bridge unavailable")

    assert "could not be shown" in review_change("write_file", {"path": "/a"}, ask=unreachable)[0]


def test_every_dispatch_path_asks_inside_the_app(monkeypatch):
    from hermes_cli import plugins

    monkeypatch.setenv("HERMES_ANDROID_BOOTSTRAP", "1")
    monkeypatch.setattr(change_approval, "_ask_the_person", lambda p: {"decision": "reject"})
    monkeypatch.setattr(change_approval.review_change, "__defaults__", (change_approval._ask_the_person,))
    message, _ = plugins._dispatch_pre_tool_call_hooks("brain_calendar", {"action": "delete", "id": "e1"})
    assert message and "rejected" in message
    assert plugins._dispatch_pre_tool_call_hooks("brain_calendar", {"action": "list"})[0] is None


def test_outside_the_app_nothing_is_asked(monkeypatch):
    from hermes_cli import plugins

    monkeypatch.delenv("HERMES_ANDROID_BOOTSTRAP", raising=False)
    monkeypatch.setattr(change_approval.review_change, "__defaults__", (_never_asked,))
    assert plugins._dispatch_pre_tool_call_hooks("write_file", {"path": "/a", "content": "x"})[0] is None


def test_a_field_too_long_to_show_whole_cannot_be_edited():
    long_text = "x" * 10_000
    proposal = proposal_for("write_file", {"path": "/a", "content": long_text})
    assert "content" in proposal["truncated"] and "content" not in proposal["editable"]
    answer = {"decision": "accept", "arguments": {"content": "short"}}
    _, edited = review_change("write_file", {"path": "/a", "content": long_text}, ask=lambda p: answer)
    assert edited is None or edited["content"] == long_text


def test_what_a_call_takes_away_is_said_on_the_card():
    moved = proposal_for("brain_library", {"action": "move", "id": "l-1", "parent_id": ""})
    assert moved["fields"]["parent_id"] == "none"
    event = proposal_for("brain_calendar", {"action": "update", "id": "e-1", "location": "", "reminders": [], "start_time": "10:00"})
    assert (event["fields"]["location"], event["fields"]["reminders"]) == ("none", "none")
    assert event["editable"] == ["start_time"]


def test_no_action_that_changes_something_is_offered_without_a_card():
    import tools.android_brain_tool  # noqa: F401  registers the tools
    from tools.registry import registry

    looks = {"list", "read", "free", "trash", "status"}
    for name in ("brain_library", "brain_calendar"):
        entry = registry.get_entry(name) if hasattr(registry, "get_entry") else registry._tools[name]
        for action in set(entry.schema["parameters"]["properties"]["action"]["enum"]) - looks:
            assert proposal_for(name, {"action": action, "id": "x"}), f"{name} {action}"


def test_a_card_shows_what_will_change():
    proposal = proposal_for("brain_calendar", {"action": "create", "title": "Dentist", "date": "2026-11-20"})
    assert proposal["title"] and proposal["fields"]["title"] == "Dentist"
    assert "date" in proposal["editable"]


def test_a_connected_service_says_whether_it_sends_deletes_or_pays(monkeypatch):
    from hermes_android import connectors_bridge
    from hermes_android.mcp_config import TOOL_FACTS

    monkeypatch.setattr(connectors_bridge, "label_for", lambda server: server.title())
    expected = {
        "send_email": "send", "createPayment": "pay", "create_refund": "pay", "cancel_subscription": "delete",
        "delete_page": "delete", "update_page": "update",
    }
    for tool, kind in expected.items():
        monkeypatch.setitem(TOOL_FACTS, f"mcp_{tool}", {"server": "shop", "tool": tool, "reads": False})
        assert proposal_for(f"mcp_{tool}", {"a": "b"})["kind"] == kind, tool


def test_what_cannot_be_done_or_is_done_already_is_not_asked(monkeypatch):
    """A page change without its page was accepted, failed, and was asked again and again."""
    call = {"action": "update", "content": "# Shopping"}
    looks = []

    def app(answer):
        def bridge(class_name, method, tool, payload):
            looks.append((method, tool, json.loads(payload)))
            return json.dumps(answer)
        monkeypatch.setattr(change_approval, "_call_android_bridge", bridge)

    app({"error": "Give the item's id."})
    message, edited = review_change("brain_library", call, ask=_never_asked)
    assert "Give the item's id." in message and "rejected" not in message and edited is None
    assert looks == [("checkJson", "brain_library", call)]

    app({"unchanged": True})
    assert "already" in review_change("brain_library", {**call, "id": "l-1"}, ask=_never_asked)[0]

    app({})
    asked = []
    answer = review_change("brain_library", {**call, "id": "l-1"}, ask=lambda p: asked.append(p) or {"decision": "accept"})
    assert answer == (None, None) and len(asked) == 1


def test_when_the_app_cannot_tell_the_person_is_asked(monkeypatch):
    def broken(*args):
        raise RuntimeError("no bridge")

    monkeypatch.setattr(change_approval, "_call_android_bridge", broken)
    asked = []
    review_change("brain_library", {"action": "delete", "id": "l-1"}, ask=lambda p: asked.append(p) or {"decision": "reject"})
    assert len(asked) == 1
