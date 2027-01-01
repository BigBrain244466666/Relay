"""User-owned audio files and a durable SQLite index, separate from app/profile updates."""
import hashlib, json, os, re, sqlite3, tempfile, threading, subprocess
from pathlib import Path
from contextlib import closing

MIMES = {'audio/mp3':'.mp3','audio/mpeg':'.mp3','audio/mp4':'.m4a','audio/x-m4a':'.m4a','audio/aac':'.aac','audio/ogg':'.ogg','audio/opus':'.opus','audio/webm':'.webm','audio/wav':'.wav','audio/x-wav':'.wav','audio/flac':'.flac','audio/x-flac':'.flac','video/webm':'.webm','video/mp4':'.m4a','application/ogg':'.ogg'}
MAX_META=4*1024*1024
MAX_FILE=2*1024**3

def digest(path):
    h=hashlib.sha256()
    with path.open('rb') as f:
        for block in iter(lambda:f.read(1024*1024),b''):h.update(block)
    return h.hexdigest()

class DiskLibrary:
    def __init__(self,root):
        self.root=Path(root).expanduser().absolute(); self.lock=threading.RLock()
    def connect(self):
        self.root.mkdir(parents=True,exist_ok=True)
        (self.root/'Songs').mkdir(exist_ok=True)
        db=sqlite3.connect(self.root/'library.sqlite',timeout=30)
        db.execute('PRAGMA synchronous=FULL')
        db.execute('CREATE TABLE IF NOT EXISTS tracks (id TEXT PRIMARY KEY, filename TEXT NOT NULL, sha TEXT NOT NULL, size INTEGER NOT NULL, mime TEXT NOT NULL, metadata TEXT NOT NULL, used REAL NOT NULL)')
        db.execute('CREATE TABLE IF NOT EXISTS locations (filename TEXT PRIMARY KEY, folder TEXT NOT NULL)')
        db.execute('CREATE TABLE IF NOT EXISTS destination (slot INTEGER PRIMARY KEY, folder TEXT NOT NULL)')
        db.commit(); return db
    def _destination(self,db):
        row=db.execute('SELECT folder FROM destination WHERE slot=1').fetchone()
        return Path(row[0]) if row else self.root/'Songs'
    def folder(self):
        with self.lock,closing(self.connect()) as db:
            target=self._destination(db)
            return dict(folder=str(target),available=target.is_dir() and not target.is_symlink(),default=target==self.root/'Songs')
    def choose_folder(self,parent=None):
        with self.lock,closing(self.connect()) as db,db:
            if parent is None:
                db.execute('DELETE FROM destination')
                return
            parent=Path(parent).resolve(strict=True)
            target=parent/'Relay Songs'
            if target.is_symlink():raise OSError('Choose a different folder.')
            target.mkdir(exist_ok=True)
            with tempfile.TemporaryFile(dir=target):pass
            db.execute('INSERT OR REPLACE INTO destination VALUES (1,?)',(str(target),))
    def _path(self,name,db=None,folder=None):
        if not re.fullmatch(r'[0-9a-f]{64}-[0-9a-f]{64}\.[a-z0-9]+',name):raise ValueError('Invalid saved file')
        if folder is None:
            if db is None:
                with self.lock,closing(self.connect()) as conn:return self._path(name,conn)
            row=db.execute('SELECT folder FROM locations WHERE filename=?',(name,)).fetchone()
            folder=Path(row[0]) if row else self.root/'Songs'
        if folder.is_symlink():raise OSError('Saved directory is a symbolic link')
        p=folder/name
        if p.is_symlink():raise OSError('Saved file is a symbolic link')
        return p
    @staticmethod
    def row(r):
        id,name,sha,size,mime,metadata,used=r
        return dict(id=id,track=json.loads(metadata),size=size,mime=mime,used=used,sha256=sha,native=True)
    def _native_rows(self):
        # Opt-in migration only. The Rust reader cannot mutate SQLite. Legacy
        # validates every file and remains authoritative for all changes.
        helper=os.environ.get('RELAY_RUST_AUDIO','')
        if os.environ.get('RELAY_MIGRATION_ALPHA')!='1' or os.environ.get('RELAY_NATIVE_LIBRARY')!='1' or not helper or not Path(helper).is_absolute():return None
        try:
            result=subprocess.run([helper,'library-list',str(self.root/'library.sqlite')],stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,timeout=5,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
            if result.returncode or len(result.stdout)>8*1024*1024+1024:return None
            data=json.loads(result.stdout)
            if data.get('ok') is not True or not isinstance(data.get('rows'),list):return None
            rows=[]
            for row in data['rows']:
                if not isinstance(row,list) or len(row)!=7 or not isinstance(row[5],dict):return None
                row[5]=json.dumps(row[5],ensure_ascii=False,allow_nan=False);rows.append(row)
            return rows
        except (OSError,ValueError,TypeError,AttributeError,subprocess.TimeoutExpired):return None
    def list(self):
        with self.lock, closing(self.connect()) as db:
            out=[];missing=[]
            rows=self._native_rows()
            for r in (rows if rows is not None else db.execute('SELECT * FROM tracks ORDER BY used DESC')):
                try:
                    if self._path(r[1],db).stat().st_size!=r[3]:raise OSError('size mismatch')
                    out.append(self.row(r))
                except (OSError,ValueError):missing.append(r[0])
            return {'storage':'relay-disk-1','root':str(self.root),'tracks':out,'missing':missing}
    def save(self,meta,source,length):
        id=meta.get('id'); track=meta.get('track'); mime=str(meta.get('mime','')).split(';')[0].lower(); used=meta.get('used',0)
        if not isinstance(id,str) or not id or len(id)>8192 or not isinstance(track,dict) or track.get('id')!=id or not isinstance(used,(int,float)) or not 0<=length<=MAX_FILE:raise ValueError('Invalid track metadata')
        data=json.dumps(track,ensure_ascii=False,allow_nan=False)
        if len(data.encode())>MAX_META:raise ValueError('Track metadata too large')
        with self.lock, closing(self.connect()) as db:
            old=db.execute('SELECT * FROM tracks WHERE id=?',(id,)).fetchone()
            if not length:
                if not old or self._path(old[1],db).stat().st_size!=old[3]:raise OSError('Saved audio missing')
                with db:db.execute('UPDATE tracks SET metadata=?, used=? WHERE id=?',(data,used,id))
            else:
                if not mime or mime not in MIMES:mime='application/octet-stream'
                ext=MIMES.get(mime,'.audio')
                folder=self._path(old[1],db).parent if old else self._destination(db)
                if not folder.is_dir() or folder.is_symlink():raise OSError('Music drive unavailable. Reconnect it or change the download folder.')
                fd,tmp=tempfile.mkstemp(prefix='.incoming-',dir=folder); tmp=Path(tmp)
                try:
                    h=hashlib.sha256(); remaining=length
                    with os.fdopen(fd,'wb') as f:
                        while remaining:
                            chunk=source.read(min(remaining,1024*1024))
                            if not chunk:raise OSError('Incomplete audio transfer')
                            f.write(chunk);h.update(chunk);remaining-=len(chunk)
                        f.flush();os.fsync(f.fileno())
                    sha=h.hexdigest()
                    if digest(tmp)!=sha or tmp.stat().st_size!=length:raise OSError('Audio verification failed')
                    if mime=='application/octet-stream':
                        with tmp.open('rb') as f:head=f.read(16)
                        if head[4:8]==b'ftyp':mime='audio/mp4'
                        elif head.startswith(b'OggS'):mime='audio/ogg'
                        elif head.startswith(b'fLaC'):mime='audio/flac'
                        elif head.startswith(b'\x1a\x45\xdf\xa3'):mime='audio/webm'
                        elif head.startswith(b'RIFF') and head[8:12]==b'WAVE':mime='audio/wav'
                        elif head.startswith(b'ID3'):mime='audio/mpeg'
                        elif len(head)>1 and head[0]==255 and head[1]&0xf6==0xf0:mime='audio/aac'
                        elif len(head)>1 and head[0]==255 and head[1]&0xe0==0xe0:mime='audio/mpeg'
                        ext=MIMES.get(mime,'.audio')
                    name=hashlib.sha256(id.encode()).hexdigest()+'-'+sha+ext
                    dest=self._path(name,db,folder)
                    # Content-addressed versions are kept until explicit cleanup, not silently overwritten.
                    if dest.exists():
                        if dest.stat().st_size!=length or digest(dest)!=sha:raise OSError('Existing audio differs; refusing to overwrite')
                    else:os.replace(tmp,dest)
                    with db:
                        db.execute('INSERT OR REPLACE INTO locations VALUES (?,?)',(name,str(folder)))
                        db.execute('INSERT OR REPLACE INTO tracks VALUES (?,?,?,?,?,?,?)',(id,name,sha,length,mime,data,used))
                finally:tmp.unlink(missing_ok=True)
            return self.row(db.execute('SELECT * FROM tracks WHERE id=?',(id,)).fetchone())
    def open(self,id):
        with self.lock,closing(self.connect()) as db:
            r=db.execute('SELECT * FROM tracks WHERE id=?',(id,)).fetchone()
            if not r:raise FileNotFoundError()
            p=self._path(r[1],db); f=p.open('rb'); size=os.fstat(f.fileno()).st_size
            if size!=r[3]:f.close();raise OSError('Saved file size changed')
            return f,size,r[4]
    def remove(self,ids):
        if not isinstance(ids,list) or any(not isinstance(i,str) or len(i)>8192 for i in ids):raise ValueError('Invalid track IDs')
        with self.lock, closing(self.connect()) as db:
            # Unindex first. Move audio to a recoverable folder, never permanently erase it.
            for id in ids:
                r=db.execute('SELECT * FROM tracks WHERE id=?',(id,)).fetchone()
                if not r:continue
                p=self._path(r[1],db)
                with db:
                    db.execute('DELETE FROM tracks WHERE id=?',(id,))
                    db.execute('DELETE FROM locations WHERE filename=?',(r[1],))
                try:
                    trash=(self.root if p.parent==self.root/'Songs' else p.parent)/'Removed'
                    if trash.is_symlink():continue
                    trash.mkdir(exist_ok=True)
                    target=trash/r[1]
                    if not target.exists():os.replace(p,target)
                except OSError:pass # Unindexed file remains on disk for manual recovery.
    
LIBRARY=DiskLibrary(os.environ.get('RELAY_MUSIC_DIR') or Path.home()/'Music'/'Relay')
