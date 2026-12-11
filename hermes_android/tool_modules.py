"""The tool modules the Android agent runs with, imported by name.

Everywhere else ``discover_builtin_tools`` finds them by scanning ``tools/*.py``. The APK ships bytecode
only, so on a phone that scan found no file, no tool was registered, and the agent truthfully answered
that brain_library and brain_calendar were not in the conversation.
"""
from __future__ import annotations

import importlib
import logging

logger = logging.getLogger(__name__)

# One entry per module that registers a tool of the "hermes-android-app" toolset.
ANDROID_TOOL_MODULES = (
    "tools.android_brain_tool",
    "tools.android_device_tool",
    "tools.file_tools",
    "tools.memory_tool",
    "tools.process_registry",
    "tools.session_search_tool",
    "tools.skill_manager_tool",
    "tools.skills_tool",
    "tools.terminal_tool",
    "tools.todo_tool",
)


def import_android_tools() -> list[str]:
    """Import every module above; one that fails takes only its own tools with it."""
    imported = []
    for name in ANDROID_TOOL_MODULES:
        try:
            importlib.import_module(name)
            imported.append(name)
        except Exception:
            logger.exception("Android tool module %s could not be imported", name)
    return imported
