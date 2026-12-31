import hashlib
import sqlite3
import tempfile
import unittest
from contextlib import closing
from pathlib import Path
from export_legacy import export

class MigrationTests(unittest.TestCase):
    def test_readonly_valid_missing_and_hash_mismatch(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); music=root/"Songs";music.mkdir()
            db_path=root/"library.sqlite";payload=b"fixture not playable audio"
            sha=hashlib.sha256(payload).hexdigest()
            def name(i):return hashlib.sha256(str(i).encode()).hexdigest()+"-"+sha+".wav"
            with closing(sqlite3.connect(db_path)) as db, db:
                db.execute("CREATE TABLE tracks(id TEXT,filename TEXT,sha TEXT,size INTEGER,mime TEXT,metadata TEXT,used REAL)")
                db.execute("CREATE TABLE locations(filename TEXT,folder TEXT)")
                for i in range(3):
                    db.execute("INSERT INTO tracks VALUES(?,?,?,?,?,?,?)",(str(i),name(i),sha,len(payload),"audio/wav",'{"id":"'+str(i)+'","title":"Fixture","playlists":["Mix"]}',i))
            (music/name(0)).write_bytes(payload)
            (music/name(2)).write_bytes(b"x"*len(payload))
            before=db_path.read_bytes()
            result=export(db_path,root,True)
            self.assertEqual([r["id"] for r in result["tracks"]],["0"])
            self.assertEqual(result["tracks"][0]["legacy_metadata"]["playlists"],["Mix"])
            self.assertEqual(len(result["missing"]),2)
            self.assertEqual(db_path.read_bytes(),before)
            self.assertEqual((music/name(0)).read_bytes(),payload)
            self.assertEqual((music/name(2)).read_bytes(),b"x"*len(payload))
    def test_reject_wal(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);db=root/"library.sqlite";db.touch()
            Path(str(db)+"-wal").touch()
            with self.assertRaises(ValueError):export(db,root)

if __name__=="__main__":unittest.main()
