import hashlib,json
from pathlib import Path
root=Path(__file__).resolve().parent.parent
manifest=json.loads((root/'migration-v6/frontend-hashes.json').read_text(encoding='utf8'))
for name,digest in manifest.items():
    assert hashlib.sha256((root/name).read_bytes()).hexdigest()==digest,name
print(f'{len(manifest)} original frontend assets verified byte-for-byte')
