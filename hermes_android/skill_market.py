"""Skills from outside Hermes: found on skills.sh, fetched from GitHub, scanned, then installed on the person's word.

The steps are Hermes' own (quarantine, ``skills_guard`` scan, install policy, lock file, audit log). They are taken
one at a time here because the app shows what the scan found between fetching and installing.
"""
from __future__ import annotations

import json
import re
import secrets
import shutil
import threading
from typing import Any

from hermes_android.capabilities_bridge import _err, _ok, _quiet, _use_home, list_capabilities

SEARCH_URL = "https://skills.sh/api/search"
MAX_FILES = 150
MAX_BYTES = 8 * 1024 * 1024
_REPOSITORY_SKILL = re.compile(r"^[A-Za-z0-9][A-Za-z0-9-]*/[A-Za-z0-9._-]+/[^/\s]+$")

_checked: dict[str, dict[str, Any]] = {}
_guard = threading.Lock()


def _github():
    """GitHub as Hermes reads it, but files come from its download host: the API allows 60 reads an hour."""
    import httpx
    from urllib.parse import quote

    from tools.skills_hub_github import GitHubAuth, GitHubSource

    class PhoneGitHub(GitHubSource):
        def _get_repo_tree(self, repo):
            if repo in self._tree_cache:
                return self._tree_cache[repo]
            head = self._github_json(f"https://api.github.com/repos/{repo}/commits/HEAD")
            revision = str((head or {}).get("sha") or "")
            if not re.fullmatch(r"[0-9a-f]{40}", revision):
                return None
            tree = self._github_json(f"https://api.github.com/repos/{repo}/git/trees/{revision}", params={"recursive": "1"}, timeout=30.0)
            if tree is None or tree.get("truncated"):
                return None
            self._tree_revisions[repo] = revision
            self._tree_cache[repo] = (revision, tree.get("tree", []))
            return self._tree_cache[repo]

        def _fetch_file_bytes(self, repo, path, ref=None):
            if ref is None:
                return None  # every file belongs to the one revision that was looked at
            self.files_read = getattr(self, "files_read", 0) + 1
            if self.files_read > MAX_FILES:
                raise ValueError("too_large")
            with httpx.stream("GET", f"https://raw.githubusercontent.com/{repo}/{ref}/{quote(path, safe='/')}",
                              timeout=20, follow_redirects=False) as response:
                if response.status_code != 200:
                    return None
                content = b""
                for chunk in response.iter_bytes():
                    content += chunk
                    self.bytes_read = getattr(self, "bytes_read", 0) + len(chunk)
                    if self.bytes_read > MAX_BYTES:
                        raise ValueError("too_large")
                return content

    return PhoneGitHub(auth=GitHubAuth())


def _problem(error: BaseException) -> str:
    import httpx

    if str(error) in {"too_large"}:
        return str(error)
    return "network" if isinstance(error, httpx.HTTPError) else "failed"


def search_skills(query: str, hermes_home: str) -> str:
    import httpx

    try:
        _use_home(hermes_home)
        from tools.skills_guard import _resolve_trust_level

        response = httpx.get(SEARCH_URL, params={"q": query.strip()[:120], "limit": 40}, timeout=15, follow_redirects=False)
        response.raise_for_status()
        here = {str(item.get("identifier", "")) for item in _lock().list_installed()}
        found = []
        for item in response.json().get("skills", []):
            identifier = str(item.get("id") or "")
            # Entries from a website instead of a GitHub repository have no revision to pin or review.
            if not _REPOSITORY_SKILL.match(identifier):
                continue
            owner, repository, _ = identifier.split("/")
            installs = item.get("installs")
            found.append({
                "id": identifier, "name": str(item.get("name") or identifier.rsplit("/", 1)[1]), "repo": f"{owner}/{repository}",
                "installs": installs if isinstance(installs, int) else 0,
                "trusted": _resolve_trust_level(identifier) == "trusted", "installed": "skills-sh/" + identifier in here,
            })
        found.sort(key=lambda item: not item["trusted"])  # stable: otherwise the most used first
        return _ok(skills=found)
    except Exception as error:  # noqa: BLE001 - surfaced to the Android UI
        return _err(_problem(error))


def _taken(home, name: str, identifier: str) -> bool:
    """Another skill the agent already has answers to this name; two would confuse it, and one could replace the other."""
    from hermes_android.capabilities_bridge import _skills

    if any(item["identifier"] == identifier for item in _lock().list_installed()):
        return False
    return any(item["state"] != "available" and name.lower() in {item["name"].lower(), item["installed_as"].lower()} for item in _skills(home))


def _lock():
    from tools.skills_hub import HubLockFile

    return HubLockFile()


def check_skill(identifier: str, hermes_home: str) -> str:
    """Fetch and scan, without installing. The answer names the check; :func:`install_checked` takes it back."""
    try:
        home = _use_home(hermes_home)
        if not _REPOSITORY_SKILL.match(identifier or ""):
            return _err("not_found")
        from tools.skills_guard import should_allow_install
        from tools.skills_hub import ensure_hub_dirs
        from tools.skills_hub_github import GitHubAuth
        from tools.skills_hub_install import quarantine_bundle
        from tools.skills_hub_models import _parse_frontmatter
        from tools.skills_hub_skillssh import SkillsShSource

        ensure_hub_dirs()
        github = _github()
        source = SkillsShSource(auth=GitHubAuth())
        source.github = github
        repository, name = identifier.rsplit("/", 1)
        path = github._find_skill_in_repo_tree(repository, name)
        bundle = github.fetch(path) if path else None
        if bundle is not None:
            bundle.source, bundle.identifier = "skills.sh", "skills-sh/" + identifier
        elif repository in github._tree_cache:
            bundle = source.fetch(identifier)  # its folder is named otherwise than the skill
        if bundle is None:
            return _err("busy" if github.is_rate_limited else "unusable" if path else "not_found")
        if _taken(home, bundle.name, bundle.identifier):
            return _err("name_taken")
        quarantined = quarantine_bundle(bundle)
        from hermes_cli.skills_hub import _scan_quarantined
        from rich.console import Console

        with _quiet() as sink:
            result = _scan_quarantined(Console(file=sink), quarantined, bundle, None, bundle.identifier)
        allowed, _ = should_allow_install(result)
        possible, _ = should_allow_install(result, force=True)
        front = _parse_frontmatter(str(bundle.files.get("SKILL.md", "")))
        key = secrets.token_urlsafe(9)
        with _guard:
            for old in _checked.values():
                shutil.rmtree(old["path"], ignore_errors=True)
            _checked.clear()
            _checked[key] = {"bundle": bundle, "path": quarantined, "result": result, "possible": bool(possible)}
        serious = [item for item in result.findings if item.severity in {"critical", "high"}]
        return _ok(check=key, name=bundle.name, description=str(front.get("description") or "")[:1200],
                   files=len(bundle.files), scripts=sum(name.endswith((".py", ".sh", ".js", ".ts", ".rb", ".pl")) for name in bundle.files),
                   source=str(bundle.metadata.get("source_url") or ""), trusted=result.trust_level == "trusted",
                   verdict="clean" if allowed else "warn" if possible else "blocked",
                   findings=[{"text": item.description, "file": item.file} for item in serious[:6]])
    except Exception as error:  # noqa: BLE001
        return _err(_problem(error))


def install_checked(check: str, hermes_home: str) -> str:
    """Install exactly the files that were scanned. The person has seen a warning, if there was one."""
    try:
        home = _use_home(hermes_home)
        from tools.skills_hub_install import install_from_quarantine

        with _guard:
            item = _checked.pop(check, None)
        if item is None:
            return _err("not_found")
        if not item["possible"]:
            shutil.rmtree(item["path"], ignore_errors=True)
            return _err("blocked")
        install_from_quarantine(item["path"], item["bundle"].name, "", item["bundle"], item["result"])
        from hermes_cli.skills_hub import _clear_skills_cache

        _clear_skills_cache()
        return list_capabilities(str(home))
    except Exception as error:  # noqa: BLE001
        return _err(_problem(error))


def discard_check(check: str) -> str:
    with _guard:
        item = _checked.pop(check, None)
    if item is not None:
        shutil.rmtree(item["path"], ignore_errors=True)
    return _ok()


def remove_skill(name: str, hermes_home: str) -> str:
    """Only what was installed from the Marketplace can be removed; Hermes' own skills are switched off instead."""
    try:
        home = _use_home(hermes_home)
        from tools.skills_hub_install import uninstall_skill

        with _quiet():
            removed, message = uninstall_skill(name)
        return list_capabilities(str(home)) if removed else _err(message)
    except Exception as error:  # noqa: BLE001
        return _err(_problem(error))
