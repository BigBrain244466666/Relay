#!/bin/bash
set -euo pipefail
export PATH="/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin:$PATH"
umask 077
BASE="$HOME/Library/Application Support/Relay Music"
mkdir -p "$BASE"
exec >>"$BASE/relay.log" 2>&1
show_error(){ /usr/bin/osascript -e 'display alert "Relay Music" message "Relay could not start. Install Homebrew Python, FFmpeg and Deno as described in the README. See Library/Application Support/Relay Music/relay.log for details." as critical' || true; }
trap show_error ERR
export RELAY_MAC_APP="$(cd "$(dirname "$0")/../.." && pwd)"
RESOURCE="$(cd "$(dirname "$0")/../Resources" && pwd)"
for dep in python3 ffmpeg ffprobe deno; do command -v "$dep" >/dev/null || { echo "Missing $dep"; show_error; exit 1; }; done
# Do not attach to an existing unknown service.
if /usr/bin/nc -z 127.0.0.1 8765; then echo 'Port 8765 is occupied'; show_error; exit 1; fi
mkdir -p "$BASE/assets"
cp -R "$RESOURCE/assets/." "$BASE/assets/"
if [ ! -x "$BASE/venv/bin/python" ]; then python3 -m venv "$BASE/venv"; fi
PY="$BASE/venv/bin/python"
if ! "$PY" -c 'import webview, yt_dlp' ; then "$PY" -m pip install 'pywebview==6.1' 'yt-dlp[default]'; fi
if [ ! -s "$BASE/relay-cert.pem" ] || [ ! -s "$BASE/relay-key.pem" ]; then
 /usr/bin/openssl req -x509 -newkey rsa:2048 -nodes -days 1825 -subj '/CN=Relay Music private device server' -keyout "$BASE/relay-key.pem" -out "$BASE/relay-cert.pem"
fi
chmod 600 "$BASE/relay-key.pem"
export RELAY_FFMPEG="$(command -v ffmpeg)" RELAY_FFPROBE="$(command -v ffprobe)" RELAY_DENO="$(command -v deno)"
"$PY" "$BASE/assets/server.py" &
SERVER=$!
trap 'kill "$SERVER" 2>/dev/null || true; wait "$SERVER" 2>/dev/null || true' EXIT
for i in $(seq 1 60); do
 kill -0 "$SERVER" || { show_error; exit 1; }
 if /usr/bin/curl -fsS --max-time 1 http://127.0.0.1:8765/api/health >/dev/null 2>&1; then break; fi
 sleep .5
done
/usr/bin/curl -fsS --max-time 2 http://127.0.0.1:8765/api/health >/dev/null
"$PY" "$BASE/assets/desktop.py"
