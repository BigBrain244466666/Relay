import json,sqlite3,subprocess,sys,tempfile
from pathlib import Path
with tempfile.TemporaryDirectory() as d:
    p=Path(d)/"library.sqlite"
    with sqlite3.connect(p) as db:
        db.execute("CREATE TABLE tracks(id TEXT,filename TEXT,sha TEXT,size INTEGER,mime TEXT,metadata TEXT,used REAL)")
        db.execute("INSERT INTO tracks VALUES(?,?,?,?,?,?,?)",("song","file","digest",42,"audio/wav",json.dumps({"title":"test"}),3))
    db.close()
    db.close()
    before=p.read_bytes()
    result=json.loads(subprocess.check_output([sys.argv[1],"library-list",str(p)],timeout=10))
    assert result["ok"] and result["rows"]==[["song","file","digest",42,"audio/wav",{"title":"test"},3]]
    assert p.read_bytes()==before
    print("Compiled Rust library read-only projection verified")
