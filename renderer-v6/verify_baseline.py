import hashlib,json
from pathlib import Path
root=Path(__file__).resolve().parent.parent
m=json.loads((root/'renderer-v6/baseline.json').read_text(encoding='utf8'))
sha=lambda b:hashlib.sha256(b).hexdigest()
for name,digest in m['unchanged'].items():
    data=(root/name).read_bytes()
    if sha(data)!=digest and name in m['normalize_lf']:data=data.replace(b'\r\n',b'\n')
    assert sha(data)==digest,name
for name,hashes in m['changed'].items():
    data=(root/name).read_bytes()
    if sha(data)!=hashes['alpha24'] and name!='desktop/assets/app.js':data=data.replace(b'\r\n',b'\n')
    assert sha(data)==hashes['alpha24'],name
    data.decode('utf8')
print(f"{len(m['unchanged'])} baseline files checked; {len(m['changed'])} intentional modifications verified")
