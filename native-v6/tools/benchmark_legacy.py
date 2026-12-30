"""Synthetic legacy SQLite/JSON metadata baseline. No real user files or audio."""
import json
import sqlite3
import statistics
import time
from contextlib import closing

def main():
    for count in (100,250,1000,5000,10000):
        with closing(sqlite3.connect(":memory:")) as db:
            db.execute("CREATE TABLE tracks(id TEXT PRIMARY KEY, filename TEXT, sha TEXT, size INTEGER, mime TEXT, metadata TEXT, used REAL)")
            db.executemany("INSERT INTO tracks VALUES (?,?,?,?,?,?,?)",[
                (str(i),f"{i}.wav","fixture",100,"audio/wav",json.dumps({"id":str(i),"title":f"Track {i:05}","artist":f"Artist {i%150}"}),i)
                for i in range(count)])
            db.commit()
            values=[]
            for _ in range(30):
                start=time.perf_counter_ns()
                tracks=[json.loads(r[0]) for r in db.execute("SELECT metadata FROM tracks ORDER BY used DESC")]
                values.append((time.perf_counter_ns()-start)/1e6)
            values.sort()
            print(f"{count:5} tracks | median {statistics.median(values):8.3f} ms | p95 {values[28]:8.3f} ms | {len(tracks)} rows")
if __name__=="__main__":
    main()
