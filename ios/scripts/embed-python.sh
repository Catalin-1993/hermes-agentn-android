#!/usr/bin/env bash
# Xcode build phase: puts Python, its libraries and the Hermes core inside the app.
#
# iOS loads native code only from signed frameworks, so each Python extension (.so) moves into a framework of
# its own and leaves a .fwork file behind that says where it went. Python 3.13 reads those files on iOS. Same
# method as the testbed in CPython and BeeWare's Python-Apple-support.
set -euo pipefail

BUILD="$PROJECT_DIR/build"
APP="$CODESIGNING_FOLDER_PATH"
case "$PLATFORM_NAME" in
  iphoneos) SLICE=ios-arm64 ;;
  *) SLICE=ios-arm64_x86_64-simulator ;;
esac
if [ ! -d "$BUILD/packages.$PLATFORM_NAME" ]; then
  echo "error: Run ios/scripts/build-core.sh once before building the app."
  exit 1
fi

mkdir -p "$APP/python/lib" "$APP/packages" "$APP/core"
rsync -a --delete "$BUILD/Python.xcframework/$SLICE/lib/" "$APP/python/lib/"
rsync -a --delete "$BUILD/packages.$PLATFORM_NAME/" "$APP/packages/"
rsync -a --delete "$BUILD/core/" "$APP/core/"

move_to_framework() { # the extension, the folder Python imports it from
  local extension="$1" extension_in_app="${1#"$APP"/}" module="${1#"$2"/}" name framework privacy
  name="$(echo "${module%%.*}" | tr / .)"
  privacy="$2/${module%%.*}.xcprivacy"
  framework="Frameworks/$name.framework"
  mkdir -p "$APP/$framework"
  mv "$extension" "$APP/$framework/$name"
  cat > "$APP/$framework/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>CFBundleDevelopmentRegion</key><string>en</string>
	<key>CFBundleExecutable</key><string>$name</string>
	<key>CFBundleIdentifier</key><string>$PRODUCT_BUNDLE_IDENTIFIER.$(echo "$name" | tr _ -)</string>
	<key>CFBundleInfoDictionaryVersion</key><string>6.0</string>
	<key>CFBundlePackageType</key><string>FMWK</string>
	<key>CFBundleShortVersionString</key><string>1.0</string>
	<key>CFBundleSupportedPlatforms</key><array><string>$([ "$PLATFORM_NAME" = iphoneos ] && echo iPhoneOS || echo iPhoneSimulator)</string></array>
	<key>CFBundleVersion</key><string>1</string>
	<key>MinimumOSVersion</key><string>$IPHONEOS_DEPLOYMENT_TARGET</string>
</dict>
</plist>
PLIST
  if [ -f "$privacy" ]; then
    mv "$privacy" "$APP/$framework/PrivacyInfo.xcprivacy"
  fi
  echo "$framework/$name" > "${extension%.so}.fwork"
  echo "${extension_in_app%.so}.fwork" > "$APP/$framework/$name.origin"
  /usr/bin/codesign --force --sign "${EXPANDED_CODE_SIGN_IDENTITY:--}" --timestamp=none "$APP/$framework"
}

for folder in "$APP/python/lib/python3.13/lib-dynload" "$APP/packages"; do
  find "$folder" -name '*.so' | while IFS= read -r extension; do
    move_to_framework "$extension" "$folder"
  done
done
