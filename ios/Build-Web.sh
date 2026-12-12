#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="${1:-$PWD/Relay-iOS-Web.zip}"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
for f in index.html style.css app.js manifest.webmanifest sw.js icon.svg icon-192.png icon-512.png; do cp "desktop/assets/$f" "$TMP/"; done
python3 - "$TMP/index.html" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1]); s=p.read_text().replace('<body>','<body data-standalone="true">').replace('RELAY DESKTOP · 5.8.3','RELAY WEB · 5.8.3').replace('Search YouTube for a song or long mix','Search openly licensed music').replace('<option value="youtube">YouTube videos</option><option value="openverse">Openverse audio</option>','<option value="youtube" disabled>YouTube requires a paired host</option><option value="openverse" selected>Openverse audio</option>').replace('YouTube search and audio processing via your private Relay server. Download only when authorized.','Standalone web edition: search openly licensed audio, import your own files, or use authorized direct audio links.').replace('</head>','<style>body[data-standalone] #devicesOpen,body[data-standalone] #miniOpen,body[data-standalone] #sessionStatus,body[data-standalone] .session-settings,body[data-standalone] #deviceHost{display:none!important}</style></head>');p.write_text(s)
PY
(cd "$TMP" && zip -q "$OUT" *)
