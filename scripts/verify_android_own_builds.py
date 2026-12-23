#!/usr/bin/env python3
"""Check the Standard and the Full APK before anyone installs them.

Both must be release builds with the same ID, version and signing key; the Standard one must not declare
the two accesses that Play Protect stops in an APK that did not come from a store.
"""
from __future__ import annotations

import os
import re
import subprocess
import sys
from pathlib import Path

PACKAGE = "com.mobilefork.hermesagent"
SENSITIVE = (
    "android.permission.BIND_ACCESSIBILITY_SERVICE",
    "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
    "android.accessibilityservice.AccessibilityService",
    "android.service.notification.NotificationListenerService",
)


def check(name: str, badging: str, manifest: str, certificates: str, *, standard: bool) -> tuple[str, str]:
    """Return the version line and the signer of one APK, or raise ValueError."""
    package = re.search(r"^package: name='([^']+)' versionCode='([^']*)' versionName='([^']*)'", badging, re.M)
    if not package or package[1] != PACKAGE:
        raise ValueError(f"{name}: unexpected package")
    if re.search(r"^application-debuggable", badging, re.M):
        raise ValueError(f"{name}: this is a debug build")
    signers = re.findall(r"certificate SHA-256 digest: ([0-9a-f]{64})", certificates)
    if len(set(signers)) != 1:
        raise ValueError(f"{name}: expected one signing key, found {len(set(signers))}")
    if "CN=Android Debug" in certificates:
        raise ValueError(f"{name}: signed with a debug key")
    declared = [word for word in SENSITIVE if word in manifest]
    if standard and declared:
        raise ValueError(f"{name}: the Standard build declares {', '.join(declared)}")
    if not standard and len(declared) != len(SENSITIVE):
        raise ValueError(f"{name}: the Full build lost its screen or notification access")
    return f"{package[3]} ({package[2]})", signers[0]


def main(standard: str, full: str) -> None:
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ""
    tools = Path(sdk) / "build-tools" / "36.0.0"

    def run(tool: str, *args: str) -> str:
        return subprocess.run([str(tools / tool), *args], check=True, capture_output=True, text=True).stdout

    found = [
        check(
            Path(apk).name, run("aapt2", "dump", "badging", apk),
            run("aapt2", "dump", "xmltree", "--file", "AndroidManifest.xml", apk),
            run("apksigner", "verify", "--print-certs", apk), standard=is_standard,
        )
        for apk, is_standard in ((standard, True), (full, False))
    ]
    if found[0] != found[1]:
        raise ValueError(f"the two APKs differ in version or key: {found}")
    print(f"Standard and Full: version {found[0][0]}, signer {found[0][1]}")


if __name__ == "__main__":
    main(*sys.argv[1:])
