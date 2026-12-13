"""Explicit, host-only audio indexing. No copies and no caller-controlled paths."""
import os, threading, hashlib, secrets, mimetypes, re, stat, json
from pathlib import Path
from datetime import datetime
EXT={'.mp3','.m4a','.aac','.wav','.flac','.opus','.ogg','.oga','.webm','.aiff','.aif','.wma','.alac','.m4b'}
MIME={'.m4a':'audio/mp4','.m4b':'audio/mp4','.opus':'audio/ogg','.flac':'audio/flac','.webm':'audio/webm','.wma':'audio/x-ms-wma'}
SKIP={'$recycle.bin','system volume information','windows','program files','program files (x86)','appdata','.git','node_modules','__pycache__','proc','sys','dev'}
class Catalog:
    def __init__(self, storage=None):
        self.lock=threading.Lock();self.rows={};self.scanning=False;self.salt=secrets.token_bytes(32);self.storage=storage
        if storage:
            try:
                data=json.loads(storage.read_text(encoding='utf8'));self.salt=bytes.fromhex(data['salt']);self.rows={r['id']:(r,Path(path)) for r,path in data['rows'] if r['id'].startswith('disk-') and Path(path).suffix.lower() in EXT}
            except (OSError,ValueError,KeyError,TypeError):pass
    def roots(self):
        if os.name=='nt':
            import ctypes
            mask=ctypes.windll.kernel32.GetLogicalDrives()
            return [Path(chr(65+i)+':\\') for i in range(26) if mask&(1<<i) and ctypes.windll.kernel32.GetDriveTypeW(chr(65+i)+':\\')==3]
        return [Path.home()] + ([Path('/Volumes')] if Path('/Volumes').is_dir() else [])
    def begin(self):
        with self.lock:
            if self.scanning:return
            self.scanning=True
        threading.Thread(target=self.scan,args=(self.roots(),),daemon=True).start()
    def scan(self,roots):
        found={}
        try:
            for root in roots:
                for folder,dirs,files in os.walk(root,followlinks=False):
                    def allowed(n):
                        if n.casefold() in SKIP:return False
                        try:
                            st=os.lstat(os.path.join(folder,n));return not stat.S_ISLNK(st.st_mode) and not (getattr(st,'st_file_attributes',0)&0x400)
                        except OSError:return False
                    dirs[:]=[n for n in dirs if allowed(n)]
                    for name in files:
                        path=Path(folder)/name
                        if path.suffix.lower() not in EXT:continue
                        try:
                            st=path.lstat()
                            if not stat.S_ISREG(st.st_mode) or not st.st_size or getattr(st,'st_file_attributes',0)&0x400:continue
                            key='disk-'+hashlib.sha256(self.salt+os.fsencode(str(path))).hexdigest()[:32]
                            row={'id':key,'title':path.stem,'artist':'Local file','folder':str(path.parent),'size':st.st_size,'date':datetime.fromtimestamp(st.st_mtime).date().isoformat(),'duration':0,'disk':True,'local':True,'provider':'Local disk'}
                            found[key]=(row,path)
                        except (OSError,ValueError,OverflowError):continue
                    if len(found)>=50000:break
                if len(found)>=50000:break
        finally:
            with self.lock:self.rows=found;self.scanning=False
            if self.storage:
                try:
                    tmp=self.storage.with_suffix('.tmp');tmp.write_text(json.dumps({'salt':self.salt.hex(),'rows':[(row,str(path)) for row,path in found.values()]},ensure_ascii=False),encoding='utf8');os.replace(tmp,self.storage)
                except OSError:pass
    def listing(self):
        with self.lock:return {'scanning':self.scanning,'tracks':[v[0] for v in self.rows.values()]}
    def open(self,key):
        with self.lock:item=self.rows.get(key)
        if not item:raise FileNotFoundError()
        _,path=item
        # Reject replacements with symlinks or junctions after indexing.
        if path.resolve()!=path.absolute():raise FileNotFoundError()
        f=path.open('rb');return f,os.fstat(f.fileno()).st_size,MIME.get(path.suffix.lower(),mimetypes.guess_type(str(path))[0] or 'application/octet-stream')
CATALOG=Catalog(Path(__file__).resolve().parent.parent/"local-music-index.json")
def send_audio(handler,key,catalog=None):
    if catalog is None:catalog=CATALOG
    try:f,size,mime=catalog.open(key)
    except (OSError,RuntimeError):return handler.send_json(404,{'error':'Local audio missing; scan again'})
    with f:
        start,end=0,size-1; r=handler.headers.get('Range');partial=bool(r)
        if r:
            m=re.fullmatch(r'bytes=(\d*)-(\d*)',r)
            if m and (m[1] or m[2]):
                if m[1]:start=int(m[1]);end=min(end,int(m[2])) if m[2] else end
                else:start=max(0,size-int(m[2]))
            else:start=size
        if not 0<=start<=end<size:
            handler.send_response(416);handler.send_header('Content-Range',f'bytes */{size}');handler.send_header('Content-Length','0');handler.end_headers();return
        count=end-start+1;handler.send_response(206 if partial else 200);handler.send_header('Content-Type',mime);handler.send_header('Content-Length',str(count));handler.send_header('Accept-Ranges','bytes');handler.send_header('Cache-Control','no-store');handler.send_header('Cross-Origin-Resource-Policy','same-origin')
        if partial:handler.send_header('Content-Range',f'bytes {start}-{end}/{size}')
        handler.end_headers();f.seek(start)
        try:
            while count:
                chunk=f.read(min(count,65536))
                if not chunk:break
                handler.wfile.write(chunk);count-=len(chunk)
        except OSError:pass
