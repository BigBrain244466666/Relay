"""Exercise the actual SQL strings in persistence.rs against an Alpha 1.4 database."""
import json
import re
import sqlite3
import tempfile
import unittest
from pathlib import Path

SOURCE = (Path(__file__).resolve().parents[1] / "src-tauri/src/persistence.rs").read_text(encoding="utf-8")
DDL = re.search(r'execute_batch\("([^"]+)"\)', SOURCE).group(1)
UPSERT = re.search(r'execute\("(INSERT INTO native_session[^"]+)"', SOURCE).group(1)
SELECT = re.search(r'query_row\("(SELECT payload[^"]+)"', SOURCE).group(1)
OLD_DDL = DDL.split(";")[0]

class SessionMigration(unittest.TestCase):
    def test_upgrade_is_additive_and_restart_preserves_order(self):
        with tempfile.TemporaryDirectory() as td:
            p = Path(td) / "library.sqlite"
            db = sqlite3.connect(p)
            db.execute(OLD_DDL)
            db.executemany("INSERT INTO tracks VALUES(?,?,?,?,?,?)", [(1,"a","a","A","",""),(2,"b","b","B","","")])
            db.commit()
            before = db.execute("SELECT * FROM tracks ORDER BY seq").fetchall()
            db.executescript(DDL)
            db.executescript(DDL)
            self.assertIsNone(db.execute(SELECT).fetchone())
            session = {"queue":["b","a"],"current":"b","favorites":["a"],"playlists":[{"name":"Mix","tracks":["b","a"]}],"light":True}
            db.execute(UPSERT,(json.dumps(session),))
            session["volume"] = 0.2
            db.execute(UPSERT,(json.dumps(session),))
            db.commit()
            db.close()
            db = sqlite3.connect(p)
            self.assertEqual(json.loads(db.execute(SELECT).fetchone()[0]), session)
            self.assertEqual(db.execute("SELECT * FROM tracks ORDER BY seq").fetchall(), before)
            self.assertEqual(db.execute("PRAGMA integrity_check").fetchone()[0],"ok")
            self.assertEqual(db.execute("SELECT COUNT(*) FROM native_session").fetchone()[0],1)
            db.close()
if __name__ == "__main__":
    unittest.main()
