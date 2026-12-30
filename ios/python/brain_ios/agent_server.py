"""Runs the agent inside the iPhone app and serves the Hermes chat API to it.

Swift calls ``start`` when the app opens or comes back, and ``use_model`` whenever the person picks a model, with
JSON options.
"""

import asyncio
import json
import os
import secrets
import socket
import threading
from concurrent.futures import Future
from contextlib import suppress
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from brain_ios import calendar_tools, library

LOOPBACK = "127.0.0.1"
START_TIMEOUT_SECONDS = 120
STOP_TIMEOUT_SECONDS = 10
# What works without a shell, which iOS does not allow. "file" is the Library; "web" needs no key of its own.
TOOLSETS = ["memory", "todo", "skills", "session_search", "web", "file", calendar_tools.TOOLSET]
# What the core cannot know: which app shows its replies, and what the phone allows.
APP_HINT = """\
You run inside Brain, an iPhone app that carries the agent itself: your memory, skills and files are on this phone.
Replies appear in a chat that draws Markdown: headings, lists, bold, links, quotes and code blocks, but not \
tables: use a list. The screen is narrow, so keep paragraphs short.
read_file, write_file, patch and search_files work in the Library, a folder the person opens in this app and in the \
Files app. When asked for a document, page or note, save it there as Markdown with a clear name, such as \
Recipes/bread.md, and say where it is instead of pasting all of it. Name files by their path in the Library, never by \
an absolute path.
brain_calendar and brain_reminders are the phone's own Calendar and Reminders.
The app asks the person on a card before every change, so make the call right away and do not ask in the chat as well.
There is no terminal and no code to run: never say you ran something. iOS pauses the app soon after it leaves the \
screen, so you cannot do anything later by yourself; offer a reminder or an event instead."""
# config.yaml refers to the key of a provider the core does not know by this name. No key is ever in a file: they
# stay in the Keychain and in this process.
MODEL_KEY_VARIABLE = "BRAIN_MODEL_KEY"


@dataclass
class _Server:
    adapter: Any
    loop: asyncio.AbstractEventLoop
    port: int
    key: str

    def answers(self) -> bool:
        """False after iOS took the port away, which it may do while the app is suspended."""
        with suppress(OSError), socket.create_connection((LOOPBACK, self.port), timeout=2):
            return True
        return False


_lock = threading.Lock()
_server: _Server | None = None
_key_variable = MODEL_KEY_VARIABLE


def start(options: str) -> str:
    """Start the chat server. A later call returns the running one, or a new one if that no longer answers.

    ``options``: ``{"home": <folder for the agent's memory, skills and conversations>, "library": <folder it shares
    with the person>}``
    Returns ``{"address": ..., "key": ...}``. The server answers on this iPhone only, and only with the key.
    """
    global _server
    with _lock:
        if _server is None:
            folders = json.loads(options)
            home = Path(folders["home"])
            home.mkdir(parents=True, exist_ok=True)
            library.use_folder(folders["library"])
            # Hermes reads its home while it is imported, so this comes before the imports below.
            os.environ["HERMES_HOME"] = str(home)
            os.chdir(folders["library"])
            _configure()
            _server = _serve()
        elif not _server.answers():
            _stop(_server)
            _server = _serve()
        return json.dumps({"address": f"http://{LOOPBACK}:{_server.port}", "key": _server.key})


def use_model(options: str) -> None:
    """Answer the next messages with this model.

    ``options``: ``{"provider": ..., "model": ..., "base_url": ..., "api_key": ...}``. A provider the core does not
    know by name is used through its address.
    """
    global _key_variable
    from hermes_cli.auth import PROVIDER_REGISTRY, AuthError, resolve_provider
    from hermes_cli.config import load_config, save_config

    choice = json.loads(options)
    try:
        provider = resolve_provider(choice["provider"], explicit_api_key=choice["api_key"])
    except AuthError:
        provider = "custom"
    if provider == "openrouter":
        variable = "OPENROUTER_API_KEY"
    else:
        known = PROVIDER_REGISTRY.get(provider)
        variable = next(iter(known.api_key_env_vars if known else ()), "")
    model = {"provider": provider, "default": choice["model"], "base_url": choice["base_url"]}
    if not variable:
        variable = MODEL_KEY_VARIABLE
        model.update(provider="custom", api_key=f"${{{MODEL_KEY_VARIABLE}}}")

    os.environ.pop(_key_variable, None)
    os.environ[variable] = choice["api_key"]
    _key_variable = variable

    config = load_config()
    config["model"] = model
    save_config(config)


def _configure() -> None:
    from hermes_cli.config import load_config, save_config
    from hermes_cli.plugins import has_hook

    config = load_config()
    config.setdefault("platform_toolsets", {})["api_server"] = TOOLSETS
    config["memory"]["provider"] = ""  # the core's own memory; the others need a server or a compiler
    config["security"]["allow_lazy_installs"] = False
    config["tools"]["tool_search"]["enabled"] = "off"  # so few tools need no search among them
    config["platform_hints"] = {"api_server": {"replace": APP_HINT}}
    config["plugins"] = {
        **config.get("plugins", {}),
        "enabled": ["brain_ios"],
        "entries": {"brain_ios": {"allow_tool_override": True}},  # the Library and Calendar replace the core's own
        # A change waits for the person as long as the app shows it, so the core sets no limit of its own.
        "hook_callback_timeout": 0,
    }
    save_config(config)
    if not has_hook("pre_tool_call"):
        raise RuntimeError("The agent did not start: its changes could not be shown to you first.")


def _serve() -> _Server:
    from gateway.config import PlatformConfig
    from gateway.platforms.api_server import APIServerAdapter

    key = secrets.token_urlsafe(32)
    port = _free_port()
    adapter = APIServerAdapter(PlatformConfig(enabled=True, extra={"host": LOOPBACK, "port": port, "key": key}))
    loop = asyncio.new_event_loop()
    started: Future[bool] = Future()

    def run() -> None:
        asyncio.set_event_loop(loop)
        try:
            started.set_result(loop.run_until_complete(adapter.connect()))
        except BaseException as error:
            started.set_exception(error)
            return
        loop.run_forever()

    threading.Thread(target=run, name="agent-server", daemon=True).start()
    if not started.result(START_TIMEOUT_SECONDS):
        raise RuntimeError(f"The agent could not listen on port {port}.")
    return _Server(adapter, loop, port, key)


def _stop(server: _Server) -> None:
    # Its sockets are dead already, so a failure here has nothing left to save.
    with suppress(Exception):
        asyncio.run_coroutine_threadsafe(server.adapter.disconnect(), server.loop).result(STOP_TIMEOUT_SECONDS)
    server.loop.call_soon_threadsafe(server.loop.stop)


def _free_port() -> int:
    with socket.socket() as probe:
        probe.bind((LOOPBACK, 0))
        return probe.getsockname()[1]
