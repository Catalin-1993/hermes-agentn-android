"""Runs the agent inside the iPhone app and serves the Hermes chat API to it.

Swift calls ``start`` when the app opens and ``use_model`` whenever the person picks a model, with JSON options.
"""

import asyncio
import json
import os
import secrets
import socket
import threading
from concurrent.futures import Future
from pathlib import Path

LOOPBACK = "127.0.0.1"
START_TIMEOUT_SECONDS = 120
# What works without a shell, which iOS does not allow.
TOOLSETS = ["memory", "todo", "skills", "session_search"]
# config.yaml refers to the key by this name. The key itself stays in the Keychain and in this process.
MODEL_KEY_VARIABLE = "BRAIN_MODEL_KEY"

_lock = threading.Lock()
_endpoint: dict[str, str] | None = None


def start(options: str) -> str:
    """Start the chat server; a second call returns the running one.

    ``options``: ``{"home": <folder for the agent's memory, skills and conversations>}``
    Returns ``{"address": ..., "key": ...}``. The server answers on this iPhone only, and only with the key.
    """
    global _endpoint
    with _lock:
        if _endpoint is None:
            home = Path(json.loads(options)["home"])
            home.mkdir(parents=True, exist_ok=True)
            # Hermes reads its home while it is imported, so this comes before the imports below.
            os.environ["HERMES_HOME"] = str(home)
            os.chdir(home)
            _endpoint = _serve()
        return json.dumps(_endpoint)


def use_model(options: str) -> None:
    """Answer the next messages with this model.

    ``options``: ``{"provider": ..., "model": ..., "base_url": ..., "api_key": ...}``
    """
    from hermes_cli.config import load_config, save_config

    choice = json.loads(options)
    os.environ[MODEL_KEY_VARIABLE] = choice["api_key"]
    config = load_config()
    config["model"] = {
        "provider": choice["provider"], "default": choice["model"], "base_url": choice["base_url"],
        "api_key": f"${{{MODEL_KEY_VARIABLE}}}",
    }
    save_config(config)


def _serve() -> dict[str, str]:
    from gateway.config import PlatformConfig
    from gateway.platforms.api_server import APIServerAdapter
    from hermes_cli.config import load_config, save_config

    config = load_config()
    config.setdefault("platform_toolsets", {})["api_server"] = TOOLSETS
    save_config(config)

    key = secrets.token_urlsafe(32)
    port = _free_port()
    server = APIServerAdapter(PlatformConfig(enabled=True, extra={"host": LOOPBACK, "port": port, "key": key}))
    started: Future[bool] = Future()

    def run() -> None:
        loop = asyncio.new_event_loop()
        asyncio.set_event_loop(loop)
        try:
            started.set_result(loop.run_until_complete(server.connect()))
        except BaseException as error:
            started.set_exception(error)
            return
        loop.run_forever()

    threading.Thread(target=run, name="agent-server", daemon=True).start()
    if not started.result(START_TIMEOUT_SECONDS):
        raise RuntimeError(f"The agent could not listen on port {port}.")
    return {"address": f"http://{LOOPBACK}:{port}", "key": key}


def _free_port() -> int:
    with socket.socket() as probe:
        probe.bind((LOOPBACK, 0))
        return probe.getsockname()[1]
