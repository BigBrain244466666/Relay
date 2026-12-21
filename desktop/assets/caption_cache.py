"""Small durable cache and single-flight network lookups; no persistent worker."""
import sqlite3
import threading
import time
from concurrent.futures import Future
from contextlib import closing

class CaptionMissing(ValueError):
    pass

class CaptionBusy(RuntimeError):
    pass

class CaptionCache:
    def __init__(self, path, capacity=64):
        self.path=path
        self.capacity=capacity
        self.lock=threading.Lock()
        self.active={}
        self.slots=threading.BoundedSemaphore(2)

    def connect(self):
        db=sqlite3.connect(str(self.path),timeout=3)
        db.execute('CREATE TABLE IF NOT EXISTS captions (key TEXT PRIMARY KEY, text TEXT, expires REAL, touched REAL)')
        return db

    def read(self,key):
        try:
            with closing(self.connect()) as db, db:
                now=time.time()
                row=db.execute('SELECT text FROM captions WHERE key=? AND expires>?',(key,now)).fetchone()
                if row:
                    db.execute('UPDATE captions SET touched=? WHERE key=?',(now,key))
                    return True,row[0]
        except (OSError,sqlite3.Error):
            pass
        return False,None

    def write(self,key,text,ttl):
        if text is not None and len(text.encode('utf-8'))>1_000_000:return
        try:
            with closing(self.connect()) as db, db:
                now=time.time()
                db.execute('DELETE FROM captions WHERE expires<=?',(now,))
                db.execute('INSERT OR REPLACE INTO captions VALUES (?,?,?,?)',(key,text,now+ttl,now))
                db.execute('DELETE FROM captions WHERE key IN (SELECT key FROM captions ORDER BY touched DESC LIMIT -1 OFFSET ?)',(self.capacity,))
        except (OSError,sqlite3.Error):
            pass

    def get(self,key,fetch):
        with self.lock:
            found,value=self.read(key)
            if found:
                if value is None:raise CaptionMissing('No English captions available for this video.')
                return value
            future=self.active.get(key)
            owner=future is None
            if owner:
                if not self.slots.acquire(False):raise CaptionBusy('Caption lookup busy. Try again shortly.')
                future=self.active[key]=Future()
        if not owner:
            return future.result(timeout=65)
        try:
            value=fetch()
            self.write(key,value,30*86400)
            future.set_result(value)
            return value
        except CaptionMissing as exc:
            self.write(key,None,6*3600)
            future.set_exception(exc)
            raise
        except BaseException as exc:
            future.set_exception(exc)
            raise
        finally:
            with self.lock:
                self.active.pop(key,None)
                self.slots.release()
