"""The iPhone app's entry into the core, on the host: the same calls Swift makes, against a scripted model."""

import json
import sys
from pathlib import Path

import httpx
import pytest

IOS = Path(__file__).resolve().parents[2] / "ios"
MODEL_KEY = "a-key-that-must-stay-in-memory"


@pytest.fixture
def agent(tmp_path, monkeypatch):
    pytest.importorskip("aiohttp")
    monkeypatch.syspath_prepend(str(IOS / "python"))
    monkeypatch.syspath_prepend(str(IOS / "BrainTests"))
    monkeypatch.setenv("HERMES_HOME", str(tmp_path / "before-start"))
    monkeypatch.setenv("BRAIN_MODEL_KEY", "")
    monkeypatch.chdir(tmp_path)
    from brain_ios import agent_server

    return agent_server


def test_a_chat_uses_the_phone_tools_and_the_model_key_never_reaches_disk(agent, tmp_path):
    import scripted_model

    home = tmp_path / "Agent"
    endpoint = json.loads(agent.start(json.dumps({"home": str(home)})))
    assert json.loads(agent.start(json.dumps({"home": str(home)}))) == endpoint
    assert httpx.get(f"{endpoint['address']}/api/sessions").status_code == 401

    address = scripted_model.play(json.dumps([
        {"tool": "memory", "args": {"action": "add", "target": "user", "content": "Lives in Lisbon"}},
        {"text": "Saved."},
    ]))
    agent.use_model(json.dumps(
        {"provider": "custom", "model": "scripted", "base_url": address, "api_key": MODEL_KEY}))
    headers = {"Authorization": f"Bearer {endpoint['key']}"}
    with httpx.Client(base_url=endpoint["address"], headers=headers, timeout=60) as client:
        session = client.post("/api/sessions", json={}).json()["session"]["id"]
        stream = client.post(f"/api/sessions/{session}/chat/stream", json={"message": "I live in Lisbon"}).text
        assert "event: run.completed" in stream
        assert client.get(f"/api/sessions/{session}/messages").json()["data"][-1]["content"] == "Saved."

    assert "Lives in Lisbon" in (home / "memories" / "USER.md").read_text(encoding="utf-8")
    assert json.loads(scripted_model.last_request())["key"] == MODEL_KEY
    leaks = [file for file in home.rglob("*") if file.is_file() and MODEL_KEY.encode() in file.read_bytes()]
    assert leaks == []
