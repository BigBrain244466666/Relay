#!/usr/bin/env bash
# Build from Linux/macOS with Go and Python 3. The GUI subsystem is required.
set -euo pipefail
cd "$(dirname "$0")"
out="${1:-RelayDesktop5160.exe}"
GO111MODULE=off GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -ldflags='-s -w -H=windowsgui' -o "$out" .
python3 patch_icon.py "$out"
python3 - "$out" <<'PY'
import struct,sys,pathlib
b=pathlib.Path(sys.argv[1]).read_bytes()
p=struct.unpack_from('<I',b,0x3c)[0]
assert b[p:p+4]==b'PE\0\0'
assert struct.unpack_from('<H',b,p+24+68)[0]==2, 'Must use Windows GUI subsystem'
print('Windows GUI subsystem verified.')
PY
