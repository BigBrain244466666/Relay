#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="${1:-$PWD/Relay-macOS.zip}"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
APP="$TMP/Relay Music.app"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources/assets"
cp macos/Info.plist "$APP/Contents/Info.plist"
cp macos/launch.sh "$APP/Contents/MacOS/Relay"
chmod 755 "$APP/Contents/MacOS/Relay"
for f in desktop/assets/*; do case "$f" in */test_*|*/__pycache__) continue;; esac; [ -f "$f" ] && cp "$f" "$APP/Contents/Resources/assets/"; done
cp THIRD-PARTY-NOTICES.md "$APP/Contents/Resources/"
cp -R licenses "$APP/Contents/Resources/licenses"
[ ! -f LICENSE ] || cp LICENSE "$APP/Contents/Resources/"
if [ "$(uname)" = Darwin ]; then
 /usr/bin/plutil -lint "$APP/Contents/Info.plist"
 /usr/bin/ditto -c -k --keepParent "$APP" "$OUT"
else
 (cd "$TMP" && zip -qr "$OUT" 'Relay Music.app')
fi
