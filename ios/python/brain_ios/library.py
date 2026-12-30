"""The agent's files on the iPhone: one folder, the Library, which the person sees in the app and in Files.

iOS has no shell, which the core's own file tools need. These take their names, so whatever knows the names, such as
the approval rules, works unchanged.
"""

import difflib
import fnmatch
import json
import os
import re
from collections.abc import Callable, Iterator
from pathlib import Path
from typing import Any

MAX_CHARS = 60_000
MAX_LINE = 400

_root = Path()


def use_folder(path: str) -> None:
    global _root
    _root = Path(path).resolve()
    _root.mkdir(parents=True, exist_ok=True)


def register(ctx: Any) -> None:
    for name, (handler, description, parameters, required) in _TOOLS.items():
        schema = {"name": name, "description": description,
                  "parameters": {"type": "object", "properties": parameters, "required": required}}
        ctx.register_tool(name, "file", schema, _answering(handler), description=description, override=True)


def replaces(path: str) -> bool:
    """Whether writing here would replace a file."""
    try:
        return _place(path).is_file()
    except ValueError:
        return False


def _answering(handler: Callable[..., dict[str, Any]]) -> Callable[..., str]:
    def answer(args: dict[str, Any], **_: Any) -> str:
        try:
            result = handler(**args)
        except (OSError, TypeError, ValueError) as error:
            result = {"error": str(error)}
        return json.dumps(result, ensure_ascii=False)

    return answer


def _place(path: str) -> Path:
    place = (_root / path).resolve()
    if place != _root and _root not in place.parents:
        raise ValueError("Only files in the Library can be used. Give a path relative to it, such as Notes/bread.md.")
    return place


def _name(place: Path) -> str:
    return place.relative_to(_root).as_posix()


def _text(place: Path) -> str:
    if place.is_dir():
        raise ValueError(f"{_name(place)} is a folder. Use search_files with target \"files\" to see what is in it.")
    if not place.is_file():
        raise ValueError(f"There is no file {_name(place)}. Use search_files with target \"files\" to find it.")
    try:
        return place.read_bytes().decode("utf-8-sig")
    except UnicodeDecodeError:
        raise ValueError(f"{_name(place)} is not a text file, so it cannot be read here.") from None


def _files(folder: Path) -> Iterator[Path]:
    for parent, folders, names in os.walk(folder):
        folders[:] = sorted(name for name in folders if not name.startswith("."))
        yield from (Path(parent, name) for name in sorted(names) if not name.startswith("."))


def _save(place: Path, text: str) -> None:
    place.parent.mkdir(parents=True, exist_ok=True)
    draft = place.with_name(f".{place.name}.draft")
    draft.write_text(text, encoding="utf-8", newline="")
    draft.replace(place)


def _read_file(path: str, offset: int = 1, limit: int = 2000) -> dict[str, Any]:
    place = _place(path)
    lines = _text(place).splitlines()
    start = max(1, int(offset))
    part: list[str] = []
    size = 0
    for line in lines[start - 1:start - 1 + max(1, int(limit))]:
        size += len(line) + 1
        if part and size > MAX_CHARS:
            break
        part.append(line[:MAX_CHARS])
    end = start - 1 + len(part)
    result = {"path": _name(place), "content": "\n".join(part), "total_lines": len(lines)}
    return {**result, "next_offset": end + 1} if end < len(lines) else result


def _write_file(path: str, content: str) -> dict[str, Any]:
    place = _place(path)
    if place.is_dir():
        raise ValueError(f"{path} is a folder.")
    _save(place, content)
    return {"success": True, "path": _name(place)}


def _patch(path: str, old_string: str, new_string: str, replace_all: bool = False) -> dict[str, Any]:
    from tools.fuzzy_match import fuzzy_find_and_replace

    place = _place(path)
    before = _text(place)
    after, _count, _strategy, error = fuzzy_find_and_replace(before, old_string, new_string, replace_all)
    if error:
        raise ValueError(error)
    _save(place, after)
    diff = difflib.unified_diff(before.splitlines(), after.splitlines(), lineterm="", n=1)
    return {"success": True, "path": _name(place), "diff": "\n".join(list(diff)[2:])[:MAX_CHARS]}


def _search_files(pattern: str, target: str = "content", path: str = ".", file_glob: str = "*",
                  limit: int = 50) -> dict[str, Any]:
    folder = _place(path)
    if not folder.exists():
        raise ValueError(f"There is no {path} in the Library.")
    files = _files(folder) if folder.is_dir() else iter([folder])
    if target == "files":
        found = (_name(file) for file in files
                 if fnmatch.fnmatch(file.name, pattern) or fnmatch.fnmatch(_name(file), pattern))
    else:
        found = _matching_lines(files, pattern, file_glob)
    matches = [match for match, _ in zip(found, range(int(limit) + 1))]
    return {"matches": matches[:int(limit)], "more": len(matches) > int(limit)}


def _matching_lines(files: Iterator[Path], pattern: str, file_glob: str) -> Iterator[dict[str, Any]]:
    try:
        words = re.compile(pattern, re.IGNORECASE)
    except re.error:
        words = re.compile(re.escape(pattern), re.IGNORECASE)
    for file in files:
        if not fnmatch.fnmatch(file.name, file_glob):
            continue
        try:
            text = _text(file)
        except ValueError:
            continue
        for number, line in enumerate(text.splitlines(), 1):
            if words.search(line):
                yield {"path": _name(file), "line": number, "text": line.strip()[:MAX_LINE]}


_PATH = {"type": "string", "description": "Path in the Library, such as Notes/bread.md."}

_TOOLS: dict[str, tuple[Callable[..., dict[str, Any]], str, dict[str, Any], list[str]]] = {
    "read_file": (
        _read_file,
        "Read a text file from the Library. A long one comes in parts: go on from next_offset.",
        {"path": _PATH, "offset": {"type": "integer", "description": "First line, counted from 1."},
         "limit": {"type": "integer", "description": "How many lines; 2000 when missing."}},
        ["path"],
    ),
    "write_file": (
        _write_file,
        "Write a whole text file to the Library. It creates folders as needed and replaces a file of that name, so "
        "read an existing one first or change it with patch.",
        {"path": _PATH, "content": {"type": "string", "description": "The whole text. Pages are Markdown."}},
        ["path", "content"],
    ),
    "patch": (
        _patch,
        "Replace a part of a text file in the Library and keep the rest.",
        {"path": _PATH,
         "old_string": {"type": "string", "description": "The text to replace, with enough around it to be unique."},
         "new_string": {"type": "string", "description": "The text to put there; empty to delete."},
         "replace_all": {"type": "boolean", "description": "Replace every place instead of the only one."}},
        ["path", "old_string", "new_string"],
    ),
    "search_files": (
        _search_files,
        "Find files in the Library by name, or lines by what they say.",
        {"pattern": {"type": "string", "description": "target content: words or a regular expression; "
                                                      "target files: a name with wildcards, such as *.md or *."},
         "target": {"type": "string", "enum": ["content", "files"]},
         "path": {"type": "string", "description": "Folder to look in; the whole Library when missing."},
         "file_glob": {"type": "string", "description": "With content: only files with such a name, as *.md."},
         "limit": {"type": "integer"}},
        ["pattern"],
    ),
}
