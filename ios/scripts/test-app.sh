#!/usr/bin/env bash
# Builds the app and runs its tests in the newest iPhone simulator. Run scripts/build-core.sh once before.
# With SCREENS=<folder> it also leaves a picture of every screen there.
set -euo pipefail

IOS="$(cd "$(dirname "$0")/.." && pwd)"

DEVICE="$(xcrun simctl list devices available -j | python3 -c '
import json, sys
runtimes = json.load(sys.stdin)["devices"]
newest = max((r for r in runtimes if ".iOS-" in r and runtimes[r]), key=lambda r: [int(n) for n in r.split("iOS-")[1].split("-")])
print(next(d["udid"] for d in runtimes[newest] if d["name"].startswith("iPhone")))')"
xcrun simctl bootstatus "$DEVICE" -b
# Two steps, because only a quiet build shows where an error is.
app=(-project "$IOS/Brain.xcodeproj" -scheme Brain -destination "id=$DEVICE" -derivedDataPath "$IOS/build/derived")
xcodebuild build-for-testing -quiet "${app[@]}"
# The tests use the simulator's own Calendar and Reminders, and nobody is there to allow it.
xcrun simctl install "$DEVICE" "$IOS/build/derived/Build/Products/Debug-iphonesimulator/Brain.app"
for service in calendar reminders; do xcrun simctl privacy "$DEVICE" grant "$service" com.mobilefork.hermesagent; done
TEST_RUNNER_SCREENS="${SCREENS:-}" xcodebuild test-without-building "${app[@]}" \
  -parallel-testing-enabled NO -testLanguage ro
