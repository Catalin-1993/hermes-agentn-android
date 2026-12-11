"""The agent on a phone gets its tools from a bytecode-only install, where no ``tools/*.py`` exists."""
import compileall
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]

PROBE = """
import json, sys
sys.meta_path = [finder for finder in sys.meta_path if "__editable__" not in type(finder).__module__ + repr(finder)]
sys.path[:0] = [sys.argv[1], sys.argv[2]]
import model_tools, tools
from toolsets import resolve_toolset
offered = model_tools.get_tool_definitions(enabled_toolsets=["hermes-android-app"], quiet_mode=True, skip_tool_search_assembly=True)
print(json.dumps({
    "tools_package": tools.__file__,
    "offered": sorted(tool["function"]["name"] for tool in offered),
    "promised": sorted(resolve_toolset("hermes-android-app", include_registry=False)),
}))
"""


def test_every_promised_tool_reaches_the_agent_without_python_sources(tmp_path):
    package = tmp_path / "apk" / "tools"
    shutil.copytree(REPO_ROOT / "tools", package, ignore=shutil.ignore_patterns("__pycache__"))
    assert compileall.compile_dir(package, legacy=True, quiet=2, workers=0)
    for source in package.rglob("*.py"):
        source.unlink()

    home = tmp_path / "home"
    home.mkdir()
    result = subprocess.run(
        [sys.executable, "-c", PROBE, str(package.parent), str(REPO_ROOT)],
        cwd=tmp_path, capture_output=True, text=True, timeout=120,
        env={**os.environ, "HERMES_ANDROID_BOOTSTRAP": "1", "HERMES_HOME": str(home)},
    )
    assert result.returncode == 0, result.stderr
    seen = json.loads(result.stdout.strip().splitlines()[-1])
    assert seen["tools_package"].startswith(str(package))
    assert {"brain_library", "brain_calendar"} <= set(seen["offered"])
    assert set(seen["promised"]) - set(seen["offered"]) == set(), result.stderr[-3000:]
