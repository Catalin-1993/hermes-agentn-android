#!/usr/bin/env bash
# Builds everything the app embeds, into ios/build/:
#   Python.xcframework          Python 3.13 for iOS, without its tests and desktop tools
#   packages.iphoneos           the libraries for an iPhone
#   packages.iphonesimulator    the libraries for this Mac's simulator
#   core                        the Hermes core and brain_ios
# Needs macOS with Xcode, rustup and Python 3.13. Run it once, and again when the core or a version changes.
# "ios/scripts/build-core.sh core" refreshes only the core, which takes seconds.
set -euo pipefail

IOS="$(cd "$(dirname "$0")/.." && pwd)"
BUILD="$IOS/build"
WORK="$BUILD/work"
export PYTHON="${PYTHON:-python3.13}"
export IPHONEOS_DEPLOYMENT_TARGET=18.0
mkdir -p "$WORK"

"$IOS/scripts/assemble-core.sh" "$BUILD/core"
[ "${1:-}" = core ] && exit 0

# The simulator runs the Mac's own architecture; a real iPhone is always arm64.
case "$(uname -m)" in
  arm64) SIMULATOR_ARCH=arm64 SIMULATOR_TARGET=aarch64-apple-ios-sim ;;
  x86_64) SIMULATOR_ARCH=x86_64 SIMULATOR_TARGET=x86_64-apple-ios ;;
esac

fetch() { # url, sha256, directory, leading path parts to drop
  curl -fsSL --retry 4 -o "$WORK/download.tgz" "$1"
  echo "$2  $WORK/download.tgz" | shasum -a 256 -c -
  rm -rf "${WORK:?}/$3"
  mkdir -p "$WORK/$3"
  tar xzf "$WORK/download.tgz" -C "$WORK/$3" --strip-components="${4:-0}"
}

fetch "https://briefcase-support.s3.amazonaws.com/python/3.13/iOS/Python-3.13-iOS-support.b9.tar.gz" \
  3fdc9fe31c5d0bc109c2c998847c4a2390ea5d61d66405144fc15ef16fc19ed2 runtime
fetch "https://files.pythonhosted.org/packages/9c/0f/34f9ce4ba701dd0b815033ef94d99b56f66200e578ee6052aa3ac26f064e/pydantic_core-2.50.4.tar.gz" \
  aead3b74b68396bf0feab5d57e050b730ded7df55853c1e048a87e00aaf033c6 pydantic-core 1
fetch "https://files.pythonhosted.org/packages/67/de/8dfd06a2153d8ab6a83a8ca8f8ae3ff860ce2fe324ee6a5d05294b621c2a/jiter-0.19.0.tar.gz" \
  ba3064f8be276d7cfb83c2fb85c858be533da2c2f80f9b048c3781b45a57a195 jiter 1
fetch "https://files.pythonhosted.org/packages/05/8e/961c0007c59b8dd7729d542c61a4d537767a59645b82a0b521206e1e25c2/pyyaml-6.0.3.tar.gz" \
  d76623373421df22fb4cf8817020cbb7ef15c725b9d5e45f17e189bfc384190f pyyaml 1

only_bytecode() { # directory: keeps the compiled files alone, about half the size
  find "$1" -name __pycache__ -prune -exec rm -rf {} +
  "$PYTHON" -m compileall -q -b "$1"
  find "$1" -name '*.py' -delete
}

rm -rf "$BUILD/Python.xcframework"
cp -R "$WORK/runtime/Python.xcframework" "$BUILD/"
for library in "$BUILD"/Python.xcframework/*/lib/python3.13; do
  (cd "$library" && rm -rf test idlelib tkinter turtledemo turtle.py ensurepip pydoc_data \
    lib-dynload/_test* lib-dynload/_ctypes_test* lib-dynload/_xx* lib-dynload/xx*)
  only_bytecode "$library"
done

cat > "$WORK/pyo3.cfg" <<'CFG'
implementation=CPython
version=3.13
shared=true
abi3=false
suppress_build_script_link_lines=true
CFG

rust_extension() { # crate directory, library name, target, framework slice, output file
  (cd "$WORK/$1" && PYO3_CONFIG_FILE="$WORK/pyo3.cfg" CARGO_TARGET_DIR="$WORK/target" \
    RUSTFLAGS="-C strip=symbols -C link-arg=-F$BUILD/Python.xcframework/$4 -C link-arg=-framework -C link-arg=Python" \
    cargo rustc --release --lib --locked --target "$3" --crate-type cdylib)
  mkdir -p "$(dirname "$5")"
  cp "$WORK/target/$3/release/lib$2.dylib" "$5"
}

packages() { # sdk name, architecture, rust target, framework slice
  local out="$BUILD/packages.$1"
  rm -rf "$out"
  "$PYTHON" -m pip install --quiet --target "$out" --no-deps --only-binary=:all: --python-version 3.13 \
    --implementation cp --abi cp313 --abi none --platform "ios_13_0_$2_$1" --platform any \
    -r "$IOS/python/requirements.txt"
  rm -rf "$out/bin"
  cp -R "$WORK/pydantic-core/python/pydantic_core" "$WORK/pyyaml/lib/yaml" "$out/"
  mkdir -p "$out/jiter"
  echo "from .jiter import *" > "$out/jiter/__init__.py"
  only_bytecode "$out"
  rust_extension pydantic-core _pydantic_core "$3" "$4" "$out/pydantic_core/_pydantic_core.cpython-313-$1.so"
  rust_extension jiter/crates/jiter-python jiter_python "$3" "$4" "$out/jiter/jiter.cpython-313-$1.so"
}

rustup target add aarch64-apple-ios "$SIMULATOR_TARGET"
packages iphoneos arm64 aarch64-apple-ios ios-arm64
packages iphonesimulator "$SIMULATOR_ARCH" "$SIMULATOR_TARGET" ios-arm64_x86_64-simulator
du -sh "$BUILD/core" "$BUILD"/packages.* "$BUILD"/Python.xcframework/ios-arm64
