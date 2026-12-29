#!/usr/bin/env bash
# Builds the app and runs its tests in the newest iPhone simulator. Run scripts/build-core.sh once before.
set -euo pipefail

IOS="$(cd "$(dirname "$0")/.." && pwd)"

DEVICE="$(xcrun simctl list devices available -j | python3 -c '
import json, sys
runtimes = json.load(sys.stdin)["devices"]
newest = max((r for r in runtimes if ".iOS-" in r and runtimes[r]), key=lambda r: [int(n) for n in r.split("iOS-")[1].split("-")])
print(next(d["udid"] for d in runtimes[newest] if d["name"].startswith("iPhone")))')"
xcrun simctl bootstatus "$DEVICE" -b
xcodebuild test -project "$IOS/Brain.xcodeproj" -scheme Brain -destination "id=$DEVICE" \
  -parallel-testing-enabled NO -derivedDataPath "$IOS/build/derived"
