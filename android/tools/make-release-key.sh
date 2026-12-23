#!/usr/bin/env bash
# Makes the app's own signing key, once. Android accepts an update only from the same key, so keep the
# folder it writes somewhere safe and private: whoever has it can publish updates of the app, and without
# it nobody can. Needs Java (keytool).
#   android/tools/make-release-key.sh [folder]      default: ~/hermes-cheie
set -euo pipefail
umask 077
dir="${1:-$HOME/hermes-cheie}"
[ ! -e "$dir/release.keystore" ] || { echo "There is a key in $dir already; it was left as it is." >&2; exit 1; }
if git -C "$(dirname "$dir")" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  echo "Choose a folder outside a git repository, so the key is never committed." >&2; exit 1
fi
mkdir -p "$dir"
password="$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')"
KEY_PASS="$password" keytool -genkeypair -keystore "$dir/release.keystore" -storetype PKCS12 \
  -alias hermes-agent -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=Hermes Agent" \
  -storepass:env KEY_PASS -keypass:env KEY_PASS
printf '%s' "$password" > "$dir/ANDROID_KEYSTORE_PASSWORD.txt"
base64 < "$dir/release.keystore" | tr -d '\n' > "$dir/ANDROID_KEYSTORE_BASE64.txt"
echo "The key is in $dir."
echo "On GitHub: Settings > Secrets and variables > Actions > New repository secret, once for each of"
echo "  ANDROID_KEYSTORE_PASSWORD   the content of ANDROID_KEYSTORE_PASSWORD.txt"
echo "  ANDROID_KEYSTORE_BASE64     the content of ANDROID_KEYSTORE_BASE64.txt"
