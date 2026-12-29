"""Runs the Hermes agent core inside an iOS app and reports what works.

Started by the iOS testbed as ``python -m check_core``. The model is a scripted server inside the same
process, so no account or key is needed. Exit code 0 means every required check passed.
"""

import asyncio
import http.server
import json
import os
import platform
import resource
import subprocess
import sys
import tempfile
import threading
import time
import traceback
from pathlib import Path

HOME = Path(tempfile.mkdtemp(prefix="hermes-core-"))
os.environ["HERMES_HOME"] = str(HOME)
TOOLSETS = ["memory", "todo", "skills", "session_search"]
# iOS sends stdout to the system log, so the report also goes to a file that the Mac can read afterwards.
REPORT = Path(os.environ["HOME"]) / "Documents" / "core-check.txt" if sys.platform == "ios" else HOME / "report.txt"
FAILED: list[str] = []


def write(line: str) -> None:
    print(line, flush=True)
    REPORT.parent.mkdir(parents=True, exist_ok=True)
    with REPORT.open("a", encoding="utf-8") as out:
        out.write(line + "\n")


def report(name: str, passed: bool, detail: object = "", required: bool = True) -> None:
    state = "ok" if passed else ("FAIL" if required else "unavailable")
    write(f"CORE-CHECK {state} | {name} | {detail}")
    if required and not passed:
        FAILED.append(name)


class ScriptedModel(http.server.ThreadingHTTPServer):
    """An OpenAI-compatible streaming endpoint that plays back tool calls, then an answer."""

    def __init__(self) -> None:
        super().__init__(("127.0.0.1", 0), _ScriptedModelHandler)
        self.steps: list[dict] = []
        self.agent_requests: list[dict] = []
        threading.Thread(target=self.serve_forever, daemon=True).start()

    @property
    def url(self) -> str:
        return f"http://127.0.0.1:{self.server_port}/v1"


class _ScriptedModelHandler(http.server.BaseHTTPRequestHandler):
    server: ScriptedModel

    def log_message(self, *args) -> None:
        pass

    def _json(self, payload: dict) -> None:
        body = json.dumps(payload).encode()
        self.send_response(200)
        self.send_header("content-type", "application/json")
        self.send_header("content-length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self) -> None:
        self._json({"object": "list", "data": [{"id": "scripted", "context_length": 200_000}]})

    def do_POST(self) -> None:
        request = json.loads(self.rfile.read(int(self.headers["content-length"])))
        step = {"text": "ok"}
        if request.get("tools"):
            self.server.agent_requests.append(request)
            step = self.server.steps.pop(0)
        if not request.get("stream"):
            self._json({"id": "c", "object": "chat.completion", "created": 1, "model": "scripted", "choices": [
                {"index": 0, "finish_reason": "stop", "message": {"role": "assistant", "content": step.get("text", "ok")}}]})
            return
        self.send_response(200)
        self.send_header("content-type", "text/event-stream")
        self.end_headers()
        self._chunk({"role": "assistant", "content": ""})
        if "tool" in step:
            call_id = f"call_{len(self.server.agent_requests)}"
            self._chunk({"tool_calls": [{"index": 0, "id": call_id, "type": "function",
                                         "function": {"name": step["tool"], "arguments": ""}}]})
            arguments = json.dumps(step["args"])
            for start in range(0, len(arguments), 16):
                self._chunk({"tool_calls": [{"index": 0, "function": {"arguments": arguments[start:start + 16]}}]})
            self._chunk({}, "tool_calls")
        else:
            for word in step["text"].split(" "):
                self._chunk({"content": word + " "})
            self._chunk({}, "stop")
        self.wfile.write(b"data: [DONE]\n\n")

    def _chunk(self, delta: dict, finish: str | None = None) -> None:
        chunk = {"id": "c", "object": "chat.completion.chunk", "created": 1, "model": "scripted",
                 "choices": [{"index": 0, "delta": delta, "finish_reason": finish}]}
        self.wfile.write(b"data: " + json.dumps(chunk).encode() + b"\n\n")
        self.wfile.flush()


def tool_results(result: dict) -> list[dict]:
    return [json.loads(m["content"]) for m in result["messages"] if m["role"] == "tool"]


def check_core() -> None:
    started = time.monotonic()
    from hermes_state import SessionDB
    from run_agent import AIAgent

    report("the core imports", True, f"{time.monotonic() - started:.2f} s, {len(sys.modules)} modules")

    model = ScriptedModel()
    database = SessionDB(HOME / "state.db")

    def talk(session: str, message: str, steps: list[dict], toolsets: list[str]) -> tuple[dict, str]:
        streamed: list[str] = []
        model.steps = list(steps)
        agent = AIAgent(
            base_url=model.url, api_key="unused", model="scripted", provider="custom", api_mode="chat_completions",
            quiet_mode=True, platform="ios", session_db=database, session_id=session, enabled_toolsets=toolsets,
            stream_delta_callback=lambda text: streamed.append(text or ""), max_iterations=12)
        return agent.run_conversation(message), "".join(streamed)

    started = time.monotonic()
    skill = "---\nname: phone-note\ndescription: A skill written on the phone\n---\n# Steps\nSay hello.\n"
    result, streamed = talk("first", "I live in Lindau, remember it", [
        {"tool": "memory", "args": {"action": "add", "target": "user", "content": "Lives in Lindau"}},
        {"tool": "todo_list", "args": {"todos": [{"id": "1", "content": "Say hello", "status": "pending"}]}},
        {"tool": "skill_manage", "args": {"action": "create", "name": "phone-note", "content": skill}},
        {"tool": "skill_view", "args": {"name": "phone-note"}},
        {"text": "Everything is saved."},
    ], TOOLSETS)
    memory, todo, created, viewed = tool_results(result)
    report("a turn with four tool calls", bool(result.get("completed")), f"{time.monotonic() - started:.2f} s")
    report("the reply streams", "Everything is saved." in streamed)
    report("memory is written", memory.get("success") is True)
    report("the step list is kept", todo.get("summary", {}).get("total") == 1)
    report("a skill is created and read", bool(created.get("success") and viewed.get("success")))

    result, _ = talk("second", "Where do I live?", [
        {"tool": "session_search", "args": {"query": "Lindau"}},
        {"text": "In Lindau."},
    ], TOOLSETS)
    system_prompt = str(model.agent_requests[-1]["messages"][0]["content"])
    report("a new chat knows the memory", "Lives in Lindau" in system_prompt)
    report("a new chat lists the skill", "phone-note" in system_prompt)
    found = tool_results(result)[0]
    report("past chats can be searched", found.get("success") is True and found.get("count", 0) >= 1, found.get("count"))

    result, _ = talk("third", "Write a file", [
        {"tool": "write_file", "args": {"path": str(HOME / "note.txt"), "content": "hello\n"}},
        {"text": "Done."},
    ], ["file"])
    outcome = (tool_results(result) or [{}])[0]
    report("file tools", (HOME / "note.txt").exists(), outcome.get("error", ""), required=False)


def check_server() -> None:
    """The chat API the app will talk to: the same one the desktop gateway serves, on this device only."""
    started = time.monotonic()
    import httpx
    from gateway.config import PlatformConfig
    from gateway.platforms.api_server import APIServerAdapter

    model = ScriptedModel()
    model.steps = [{"tool": "todo_list", "args": {"todos": [{"id": "1", "content": "Say hello", "status": "pending"}]}},
                   {"text": "Hello from the phone."}]
    (HOME / "config.yaml").write_text(json.dumps({
        "model": {"default": "scripted", "provider": "custom", "base_url": model.url, "api_key": "unused",
                  "context_length": 200_000},
        "platform_toolsets": {"api_server": TOOLSETS}}), encoding="utf-8")
    key = "core-check-key-0123456789"
    server = APIServerAdapter(PlatformConfig(enabled=True, extra={"host": "127.0.0.1", "port": 18642, "key": key}))
    loop = asyncio.new_event_loop()
    threading.Thread(target=loop.run_forever, daemon=True).start()
    connected = asyncio.run_coroutine_threadsafe(server.connect(), loop).result(120)
    report("the chat server starts", connected is True, f"{time.monotonic() - started:.2f} s")

    address = "http://127.0.0.1:18642"
    report("the server refuses a missing key", httpx.get(f"{address}/api/sessions").status_code == 401)
    with httpx.Client(base_url=address, headers={"Authorization": f"Bearer {key}"}, timeout=120) as client:
        session = client.post("/api/sessions", json={"title": "Phone"}).json()["session"]["id"]
        events: list[str] = []
        with client.stream("POST", f"/api/sessions/{session}/chat/stream", json={"message": "Hello"}) as stream:
            for line in stream.iter_lines():
                if line.startswith("event: "):
                    events.append(line.removeprefix("event: "))
        wanted = {"run.started", "tool.started", "tool.completed", "assistant.delta", "assistant.completed", "run.completed"}
        report("a chat streams its steps and reply", wanted <= set(events), " ".join(dict.fromkeys(events)))


def check_platform() -> None:
    report("platform", sys.platform == "ios", f"{sys.platform}, Python {platform.python_version()}")
    try:
        subprocess.run(["/bin/ls"], check=False)
        report("child processes", True, required=False)
    except OSError as error:
        report("child processes", False, error, required=False)
    try:
        import httpx

        response = httpx.get("https://openrouter.ai/api/v1/models", timeout=30)
        report("HTTPS to a model provider", response.status_code == 200, f"HTTP {response.status_code}", required=False)
    except Exception as error:
        report("HTTPS to a model provider", False, repr(error), required=False)


def main() -> int:
    for check in (check_platform, check_core, check_server):
        try:
            check()
        except Exception:
            write(traceback.format_exc())
            report(check.__name__, False, "raised")
    peak = resource.getrusage(resource.RUSAGE_SELF).ru_maxrss / (1024 if sys.platform.startswith("linux") else 1024 * 1024)
    report("peak memory", True, f"{peak:.0f} MB")
    write(f"CORE-CHECK {'FAILED: ' + ', '.join(FAILED) if FAILED else 'PASSED'}")
    return 1 if FAILED else 0


if __name__ == "__main__":
    sys.exit(main())
