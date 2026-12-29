#!/usr/bin/env bash
# Collects the Python code the app carries: the shared Hermes core minus core-excludes.txt, plus brain_ios.
# Runs on macOS and Linux. Usage: ios/scripts/assemble-core.sh <output directory>
set -euo pipefail

IOS="$(cd "$(dirname "$0")/.." && pwd)"
REPO="$(cd "$IOS/.." && pwd)"
PYTHON="${PYTHON:-python3.13}"

rm -rf "$1"
mkdir -p "$1"
OUT="$(cd "$1" && pwd)"

cp "$REPO"/*.py "$OUT/"
(cd "$REPO" && tar cf - --exclude __pycache__ --exclude node_modules --exclude tests \
  acp_adapter agent cron gateway hermes_android hermes_cli plugins providers tools) | tar xf - -C "$OUT"
cp -R "$IOS"/python/brain_ios* "$OUT/"

while IFS= read -r path; do
  case "$path" in '' | '#'*) continue ;; esac
  # Unquoted on purpose: an entry may be a pattern. One that matches nothing is out of date.
  # shellcheck disable=SC2086
  (cd "$OUT" && ls -d $path > /dev/null && rm -rf $path)
done < "$IOS/python/core-excludes.txt"

find "$OUT" -name __pycache__ -prune -exec rm -rf {} +
# An installed app is read-only, so Python could never cache compiled code itself. Only the folders where the
# core finds its tools and plugins by reading sources keep them; the rest ships compiled, a third smaller.
cd "$OUT"
"$PYTHON" -W ignore -m compileall -q --invalidation-mode unchecked-hash plugins providers tools
"$PYTHON" -W ignore -m compileall -q -b -l .
"$PYTHON" -W ignore -m compileall -q -b acp_adapter agent brain_ios cron gateway hermes_android hermes_cli
find . \( -path ./plugins -o -path ./providers -o -path ./tools \) -prune -o -name '*.py' -exec rm {} +
