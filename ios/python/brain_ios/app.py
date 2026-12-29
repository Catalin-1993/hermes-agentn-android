"""Reaches the app from Python. Swift answers in ``AppDoor``."""

import json
from typing import Any


def ask(request: str, payload: dict[str, Any]) -> dict[str, Any]:
    """Send ``request`` to the app and wait for its answer, which may be a person's."""
    import _brain_app  # built into the app by PythonRuntime.m, so it exists only there

    return json.loads(_brain_app.ask(request, json.dumps(payload, ensure_ascii=False)))
