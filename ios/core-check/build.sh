#!/usr/bin/env bash
# Builds the iOS testbed app with the Hermes core inside and runs check_core.py in the simulator.
# Needs macOS with Xcode, rustup and Python 3.13. Usage: ios/core-check/build.sh <work directory>
set -euo pipefail

REPO="$(cd "$(dirname "$0")/../.." && pwd)"
CHECK="$REPO/ios/core-check"
mkdir -p "$1"
WORK="$(cd "$1" && pwd)"
PYTHON="${PYTHON:-python3.13}"
export IPHONEOS_DEPLOYMENT_TARGET=17.0
# The simulator runs the Mac's own architecture; a real iPhone is always arm64.
case "$(uname -m)" in
  arm64) SIMULATOR_ARCH=arm64 SIMULATOR_TARGET=aarch64-apple-ios-sim ;;
  x86_64) SIMULATOR_ARCH=x86_64 SIMULATOR_TARGET=x86_64-apple-ios ;;
esac

fetch() { # url sha256 directory
  curl -fsSL --retry 4 -o "$WORK/download.tgz" "$1"
  echo "$2  $WORK/download.tgz" | shasum -a 256 -c -
  mkdir -p "$WORK/$3"
  tar xzf "$WORK/download.tgz" -C "$WORK/$3" ${4:+--strip-components="$4"}
}

fetch "https://briefcase-support.s3.amazonaws.com/python/3.13/iOS/Python-3.13-iOS-support.b9.tar.gz" \
  3fdc9fe31c5d0bc109c2c998847c4a2390ea5d61d66405144fc15ef16fc19ed2 runtime
fetch "https://files.pythonhosted.org/packages/9c/0f/34f9ce4ba701dd0b815033ef94d99b56f66200e578ee6052aa3ac26f064e/pydantic_core-2.50.4.tar.gz" \
  aead3b74b68396bf0feab5d57e050b730ded7df55853c1e048a87e00aaf033c6 pydantic-core 1
fetch "https://files.pythonhosted.org/packages/67/de/8dfd06a2153d8ab6a83a8ca8f8ae3ff860ce2fe324ee6a5d05294b621c2a/jiter-0.19.0.tar.gz" \
  ba3064f8be276d7cfb83c2fb85c858be533da2c2f80f9b048c3781b45a57a195 jiter 1
fetch "https://files.pythonhosted.org/packages/05/8e/961c0007c59b8dd7729d542c61a4d537767a59645b82a0b521206e1e25c2/pyyaml-6.0.3.tar.gz" \
  d76623373421df22fb4cf8817020cbb7ef15c725b9d5e45f17e189bfc384190f pyyaml 1

cat > "$WORK/pyo3.cfg" <<'CFG'
implementation=CPython
version=3.13
shared=true
abi3=false
suppress_build_script_link_lines=true
CFG

rust_extension() { # crate directory, library name, target, framework slice, output file
  (cd "$WORK/$1" && PYO3_CONFIG_FILE="$WORK/pyo3.cfg" CARGO_TARGET_DIR="$WORK/target" \
    RUSTFLAGS="-C strip=symbols -C link-arg=-F$WORK/runtime/Python.xcframework/$4 -C link-arg=-framework -C link-arg=Python" \
    cargo rustc --release --lib --locked --target "$3" --crate-type cdylib)
  mkdir -p "$(dirname "$5")"
  cp "$WORK/target/$3/release/lib$2.dylib" "$5"
}

packages() { # sdk name, rust target, framework slice, output directory, architecture
  "$PYTHON" -m pip install --quiet --target "$4" --no-deps --only-binary=:all: --python-version 3.13 \
    --implementation cp --abi cp313 --abi none --platform "ios_13_0_$5_$1" --platform any \
    -r "$CHECK/requirements.txt"
  cp -R "$WORK/pydantic-core/python/pydantic_core" "$4/"
  cp -R "$WORK/pyyaml/lib/yaml" "$4/"
  mkdir -p "$4/jiter"
  echo "from .jiter import *" > "$4/jiter/__init__.py"
  rust_extension pydantic-core _pydantic_core "$2" "$3" "$4/pydantic_core/_pydantic_core.cpython-313-$1.so"
  rust_extension jiter/crates/jiter-python jiter_python "$2" "$3" "$4/jiter/jiter.cpython-313-$1.so"
}

core() { # output directory
  mkdir -p "$1"
  cp "$REPO"/*.py "$1/"
  (cd "$REPO" && tar cf - --exclude __pycache__ --exclude node_modules --exclude tests \
    acp_adapter agent cron gateway hermes_android hermes_cli plugins providers tools) | tar xf - -C "$1"
}

rustup target add aarch64-apple-ios "$SIMULATOR_TARGET"
packages iphonesimulator "$SIMULATOR_TARGET" ios-arm64_x86_64-simulator "$WORK/simulator-packages" "$SIMULATOR_ARCH"
packages iphoneos aarch64-apple-ios ios-arm64 "$WORK/device-packages" arm64
core "$WORK/core"
# Compiled ahead of time: an installed app is read-only, so Python could never cache this itself.
"$PYTHON" -m compileall -q --invalidation-mode unchecked-hash "$WORK/core" "$WORK/simulator-packages"

"$PYTHON" "$WORK/runtime/testbed" clone "$WORK/app"
cp -R "$WORK/core/." "$CHECK/check_core.py" "$WORK/app/iOSTestbed/app/"
cp -R "$WORK/simulator-packages/." "$WORK/app/iOSTestbed/app_packages/"

echo "Device build of the native libraries:"
find "$WORK/device-packages" -name '*.so' -exec ls -l {} \; -exec file {} \;

# The testbed's own runner clones a simulator per run, which Xcode 26 loses track of. Boot one and use it.
DEVICE="$(xcrun simctl list devices available -j | "$PYTHON" -c '
import json, sys
runtimes = json.load(sys.stdin)["devices"]
newest = max((r for r in runtimes if ".iOS-" in r and runtimes[r]), key=lambda r: [int(n) for n in r.split("iOS-")[1].split("-")])
print(next(d["udid"] for d in runtimes[newest] if d["name"].startswith("iPhone")))')"
xcrun simctl bootstatus "$DEVICE" -b
plutil -replace TestArgs -json '["check_core"]' "$WORK/app/iOSTestbed/iOSTestbed-Info.plist"
RESULT=0
xcodebuild test -quiet -project "$WORK/app/iOSTestbed.xcodeproj" -scheme iOSTestbed \
  -destination "id=$DEVICE" -parallel-testing-enabled NO -derivedDataPath "$WORK/derived" || RESULT=$?
cat "$(xcrun simctl get_app_container "$DEVICE" org.python.iOSTestbed data)/Documents/core-check.txt"
exit "$RESULT"
