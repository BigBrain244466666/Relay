import hashlib,json
from pathlib import Path
root=Path(__file__).resolve().parent.parent
m=json.loads((root/'automatic-v6/baseline.json').read_text(encoding='utf8'))
for name,record in m['files'].items():
    raw=(root/name).read_bytes()
    if record['mode']=='lf':raw=raw.replace(b'\r\n',b'\n')
    assert hashlib.sha256(raw).hexdigest()==record['sha256'],name
for name in m['changed']:(root/name).read_bytes().decode('utf8')
print(len(m['files']),'baseline file checks passed, intentional edits:',m['changed'])



