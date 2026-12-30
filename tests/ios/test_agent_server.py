"""The iPhone app's entry into the core, on the host: the same calls Swift makes, against a scripted model."""

import json
import sys
import types
from pathlib import Path

import httpx
import pytest

IOS = Path(__file__).resolve().parents[2] / "ios"
PROVIDERS = json.loads(
    (IOS / "Packages/HermesKit/Sources/HermesKit/Models/providers.json").read_text(encoding="utf-8"))
MODEL_KEY = "a-key-that-must-stay-in-memory"


class App:
    """The Swift side. ``answer`` is the person's; a real one takes minutes."""

    def __init__(self) -> None:
        self.asked: list[dict] = []
        self.answer = {"decision": "accept"}

    def ask(self, request: str, payload: str) -> str:
        self.asked.append({"request": request, **json.loads(payload)})
        return json.dumps(self.answer if request == "approve" else self.phone(json.loads(payload)["action"]))

    def phone(self, action: str) -> dict:
        event = {"title": "Dentist", "date": "2026-11-20", "start_time": "10:00"}
        return {"event": event} if action == "describe" else {"events": [event]}


# One agent for the whole file, as there is one in the app: it starts once and lives as long as the process.


@pytest.fixture(scope="module")
def app():
    return App()


@pytest.fixture(scope="module")
def home(tmp_path_factory):
    return tmp_path_factory.mktemp("app") / "Agent"


@pytest.fixture
def agent(app, home, monkeypatch):
    pytest.importorskip("aiohttp")
    monkeypatch.syspath_prepend(str(IOS / "python"))
    monkeypatch.syspath_prepend(str(IOS / "BrainTests"))
    monkeypatch.setitem(sys.modules, "_brain_app", types.SimpleNamespace(ask=app.ask))
    monkeypatch.setenv("HERMES_HOME", str(home))
    monkeypatch.chdir(home.parent)
    from brain_ios import agent_server

    return agent_server


def start(agent, home) -> httpx.Client:
    endpoint = json.loads(agent.start(json.dumps({"home": str(home), "library": str(home.parent / "Library")})))
    return httpx.Client(
        base_url=endpoint["address"], headers={"Authorization": f"Bearer {endpoint['key']}"}, timeout=60)


def play(agent, *steps, model: str = "scripted") -> None:
    import scripted_model

    address = scripted_model.play(json.dumps(steps))
    agent.use_model(json.dumps({"provider": "custom", "model": model, "base_url": address, "api_key": MODEL_KEY}))


def chat(client, message: str, session: str = "") -> list[dict]:
    session = session or client.post("/api/sessions", json={}).json()["session"]["id"]
    stream = client.post(f"/api/sessions/{session}/chat/stream", json={"message": message}).text
    assert "event: run.completed" in stream
    return client.get(f"/api/sessions/{session}/messages").json()["data"]


def test_a_change_waits_for_the_person_and_the_model_key_never_reaches_disk(agent, app, home):
    import scripted_model

    note = {"tool": "memory", "args": {"action": "add", "target": "user", "content": "Lives in Lisbon"}}
    with start(agent, home) as client:
        assert httpx.get(client.base_url.join("/api/sessions")).status_code == 401

        app.answer = {"decision": "accept", "arguments": {"content": "Lives in Porto"}}
        play(agent, note, {"text": "Saved."})
        assert chat(client, "I live in Lisbon")[-1]["content"] == "Saved."
        assert ["content", "Lives in Lisbon"] in app.asked[-1]["change"]["fields"]
        memory = home / "memories" / "USER.md"
        assert "Lives in Porto" in memory.read_text(encoding="utf-8")

        app.answer = {"decision": "reject"}
        play(agent, {**note, "args": {**note["args"], "content": "Likes rain"}}, {"text": "Fine."})
        chat(client, "I like rain")
        assert "rain" not in memory.read_text(encoding="utf-8")

    assert json.loads(scripted_model.last_request())["key"] == MODEL_KEY
    leaks = [file for file in home.rglob("*") if file.is_file() and MODEL_KEY.encode() in file.read_bytes()]
    assert leaks == []


def test_a_server_that_lost_its_port_comes_back_with_the_same_conversations(agent, home):
    with start(agent, home) as client:
        assert start(agent, home).base_url == client.base_url
        play(agent, {"text": "Hello."})
        chat(client, "Hi")
        before = client.get("/api/sessions").json()["data"]

    site = agent._server.adapter._site  # what iOS does to a suspended app
    agent._server.loop.call_soon_threadsafe(site._server.close)
    while agent._server.answers():
        pass

    with start(agent, home) as client:
        assert [row["id"] for row in client.get("/api/sessions").json()["data"]] == [row["id"] for row in before]


def test_an_old_conversation_goes_on_with_the_model_picked_since(agent, home):
    import scripted_model

    with start(agent, home) as client:
        play(agent, {"text": "Hello."}, model="first-model")
        session = chat(client, "Hi")[0]["session_id"]
        play(agent, {"text": "Hello again."}, model="second-model")
        assert chat(client, "Still there?", session)[-1]["content"] == "Hello again."
    assert json.loads(scripted_model.last_request())["model"] == "second-model"


def test_the_agent_keeps_files_in_the_library_and_nowhere_else(agent, app, home):
    page = home.parent / "Library/Recipes/bread.md"
    write = {"tool": "write_file", "args": {"path": "Recipes/bread.md", "content": "# Bread\n\nRest it 8 hours.\n"}}
    with start(agent, home) as client:
        app.answer = {"decision": "accept"}
        play(agent, write,
             {"tool": "patch", "args": {"path": "Recipes/bread.md", "old_string": "8 hours", "new_string": "12 hours"}},
             {"tool": "search_files", "args": {"pattern": "REST"}},
             {"tool": "read_file", "args": {"path": "Recipes/bread.md"}},
             {"tool": "read_file", "args": {"path": "../Agent/config.yaml"}},
             {"tool": "write_file", "args": {"path": "/etc/brain", "content": "x"}},
             {"text": "Done."})
        results = [json.loads(row["content"]) for row in chat(client, "Save my bread") if row["role"] == "tool"]
        assert page.read_text(encoding="utf-8") == "# Bread\n\nRest it 12 hours.\n"
        assert results[2]["matches"] == [{"path": "Recipes/bread.md", "line": 3, "text": "Rest it 12 hours."}]
        assert "12 hours" in results[3]["content"]
        assert all("Library" in result["error"] for result in results[4:6])

        app.answer = {"decision": "reject"}
        play(agent, {**write, "args": {**write["args"], "content": "Empty"}}, {"text": "Kept."})
        chat(client, "Throw it away")
        assert "replaces" in app.asked[-1]["change"]["note"]
        assert "12 hours" in page.read_text(encoding="utf-8")


def test_the_phone_answers_for_its_calendar_and_only_changes_wait_for_the_person(agent, app, home):
    with start(agent, home) as client:
        app.answer = {"decision": "accept", "arguments": {"title": "Call Ana"}}
        app.asked.clear()
        play(agent, {"tool": "brain_calendar", "args": {"action": "list", "from": "2026-11-20"}},
             {"tool": "brain_reminders", "args": {"action": "create", "title": "Call", "date": "2026-11-20"}},
             {"text": "Done."})
        rows = chat(client, "What is on, and remind me to call")
    assert [ask["request"] for ask in app.asked] == ["calendar", "approve", "reminders"]
    assert app.asked[-1]["title"] == "Call Ana"
    assert any("Dentist" in row["content"] for row in rows if row["role"] == "tool")


def test_a_card_names_the_event_it_deletes_and_a_missing_one_asks_nobody(agent, app, home):
    delete = {"tool": "brain_calendar", "args": {"action": "delete", "id": "e1", "scope": ""}}
    with start(agent, home) as client:
        app.answer = {"decision": "accept"}
        app.asked.clear()
        play(agent, delete, {"text": "Gone."})
        chat(client, "Cancel the dentist")
        assert [ask["request"] for ask in app.asked] == ["calendar", "approve", "calendar"]
        assert ["now", "Dentist · 2026-11-20 · 10:00"] in app.asked[1]["change"]["fields"]
        assert "scope" not in app.asked[2]

        app.asked.clear()
        app.phone = lambda action: {"error": "There is no such event."}
        play(agent, delete, {"text": "It is not there."})
        chat(client, "Cancel it again")
        assert [ask["request"] for ask in app.asked] == ["calendar"]
        del app.phone


@pytest.mark.parametrize("provider", PROVIDERS, ids=lambda provider: provider["id"])
def test_every_offered_provider_gets_its_own_address_and_key(agent, home, provider):
    suggested = provider["suggestedModel"]
    with start(agent, home):
        agent.use_model(json.dumps({
            "provider": provider["id"], "model": suggested or "a-model",
            "base_url": provider["address"], "api_key": MODEL_KEY}))
    from hermes_cli.models import _PROVIDER_MODELS
    from hermes_cli.runtime_provider import resolve_runtime_provider

    runtime = resolve_runtime_provider()
    assert (runtime["base_url"].rstrip("/"), runtime["api_key"]) == (provider["address"], MODEL_KEY)
    if known := _PROVIDER_MODELS.get(runtime["provider"]) or _PROVIDER_MODELS.get(provider["id"]):
        assert suggested in known
