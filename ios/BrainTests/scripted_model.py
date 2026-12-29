"""A model provider that plays back a script, so tests need no account, key or network.

It speaks the OpenAI-compatible streaming API and runs inside the process under test. A step is either
``{"tool": <name>, "args": {...}}`` or ``{"text": <the reply>}``.
"""

import http.server
import json
import threading

_server: "_ScriptedModel | None" = None


def play(steps: str) -> str:
    """Play these steps next. Returns the address to use as the provider's ``base_url``."""
    global _server
    if _server is None:
        _server = _ScriptedModel()
    _server.steps = json.loads(steps)
    return f"http://127.0.0.1:{_server.server_port}/v1"


def last_request(_: str = "") -> str:
    """What the agent asked last: ``{"key": ..., "model": ..., "system": <instructions>, "tool_results": [...]}``."""
    assert _server is not None
    request, key = _server.requests[-1]
    return json.dumps({
        "key": key,
        "model": request["model"],
        "system": str(request["messages"][0]["content"]),
        "tool_results": [message["content"] for message in request["messages"] if message["role"] == "tool"],
    })


class _ScriptedModel(http.server.ThreadingHTTPServer):
    def __init__(self) -> None:
        super().__init__(("127.0.0.1", 0), _Handler)
        self.steps: list[dict] = []
        self.requests: list[tuple[dict, str]] = []
        threading.Thread(target=self.serve_forever, daemon=True).start()


class _Handler(http.server.BaseHTTPRequestHandler):
    server: _ScriptedModel

    def log_message(self, *args) -> None:
        pass

    def do_GET(self) -> None:
        self._json({"object": "list", "data": [{"id": "scripted", "context_length": 200_000}]})

    def do_POST(self) -> None:
        request = json.loads(self.rfile.read(int(self.headers["content-length"])))
        step = {"text": "ok"}
        # Only the agent's own turns bring tools. Side jobs, such as naming the chat, get the plain answer.
        if request.get("tools"):
            self.server.requests.append((request, self.headers["authorization"].removeprefix("Bearer ")))
            step = self.server.steps.pop(0)
        if not request.get("stream"):
            message = {"role": "assistant", "content": step["text"]}
            self._json({"id": "c", "object": "chat.completion", "created": 1, "model": "scripted",
                        "choices": [{"index": 0, "finish_reason": "stop", "message": message}]})
            return
        self.send_response(200)
        self.send_header("content-type", "text/event-stream")
        self.end_headers()
        self._chunk({"role": "assistant", "content": ""})
        if "tool" in step:
            function = {"name": step["tool"], "arguments": json.dumps(step["args"])}
            call = {"index": 0, "id": f"call_{len(self.server.requests)}", "type": "function", "function": function}
            self._chunk({"tool_calls": [call]})
            self._chunk({}, "tool_calls")
        else:
            for word in step["text"].split(" "):
                self._chunk({"content": word + " "})
            self._chunk({}, "stop")
        self.wfile.write(b"data: [DONE]\n\n")

    def _json(self, payload: dict) -> None:
        body = json.dumps(payload).encode()
        self.send_response(200)
        self.send_header("content-type", "application/json")
        self.send_header("content-length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _chunk(self, delta: dict, finish: str | None = None) -> None:
        chunk = {"id": "c", "object": "chat.completion.chunk", "created": 1, "model": "scripted",
                 "choices": [{"index": 0, "delta": delta, "finish_reason": finish}]}
        self.wfile.write(b"data: " + json.dumps(chunk).encode() + b"\n\n")
        self.wfile.flush()
