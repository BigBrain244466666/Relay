import json,subprocess,sys,tempfile
from pathlib import Path
with tempfile.TemporaryDirectory() as d:
    missing=Path(d)/"missing.wav"
    p=subprocess.run([sys.argv[1],"session",str(missing),"0"],input=b"",stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=22)
    assert p.returncode==0,(p.returncode,p.stderr)
    r=json.loads(p.stdout)
    assert r["ok"] is False and "file_open" in r["error"],r
    print("Native session missing-file failure closed without audio device")
