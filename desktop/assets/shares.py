"""Explicit, temporary copies of user-selected cached audio. Host-only upload."""
import hashlib, json, threading, time, os, re, tempfile
from pathlib import Path
MAX_FILE=500_000_000
MAX_TOTAL=2_000_000_000
TTL=86400
KEY=re.compile(r'^[a-f0-9]{64}$')
class Shares:
    def __init__(self,root):
        self.root=Path(root); self.root.mkdir(parents=True,exist_ok=True); self.lock=threading.RLock()
        for p in self.root.glob('*.part'): p.unlink(missing_ok=True)
        for p in self.root.glob('*.audio'):
            if not p.with_suffix('.json').exists(): p.unlink(missing_ok=True)
    def prune(self):
        with self.lock:
            now=time.time(); rows=[]
            for p in self.root.glob('*.json'):
                try:
                    r=json.loads(p.read_text()); k=p.stem; f=self.root/(k+'.audio')
                    if not KEY.fullmatch(k) or not f.is_file() or r['expires']<=now or r['size']!=f.stat().st_size: raise ValueError()
                    if not r.get('sha256'):
                        with f.open('rb') as stream: r['sha256']=hashlib.file_digest(stream,'sha256').hexdigest()
                        p.write_text(json.dumps(r),encoding='utf-8')
                    rows.append(r)
                except (ValueError,KeyError,OSError,TypeError):
                    p.unlink(missing_ok=True); (self.root/(p.stem+'.audio')).unlink(missing_ok=True)
            return sorted(rows,key=lambda r:r['expires'],reverse=True)
    def upload(self,reader,n,track,probe,mime_for):
        if not 0<n<=MAX_FILE or not isinstance(track,dict): raise ValueError('Invalid audio or track; maximum 500 MB per share.')
        ident=track.get('id'); title=track.get('title'); artist=track.get('artist','Unknown artist')
        if not isinstance(ident,str) or not 0<len(ident)<=2048 or not isinstance(title,str): raise ValueError('Invalid track metadata')
        if not isinstance(artist,str): artist='Unknown artist'
        k=hashlib.sha256(ident.encode()).hexdigest()
        with self.lock:
            rows=self.prune()
            if sum(r['size'] for r in rows if r['key']!=k)+n>MAX_TOTAL: raise ValueError('Temporary share storage is full. Clear existing shares first.')
            fd,tmp=tempfile.mkstemp(dir=self.root,suffix='.part'); os.close(fd); p=Path(tmp)
            try:
                left=n; digest=hashlib.sha256()
                with p.open('wb') as f:
                    while left:
                        b=reader.read(min(left,65536))
                        if not b: raise ValueError('Incomplete upload')
                        f.write(b); digest.update(b); left-=len(b)
                meta=probe(p); mime=mime_for(meta)
                if not mime: raise ValueError('Share MP3, AAC/M4A, Ogg or Opus/WebM audio.')
                r={'key':k,'id':ident,'title':title[:500],'artist':artist[:500],'duration':meta['duration'],'size':n,'sha256':digest.hexdigest(),'mime':mime,'codec':meta['codec'],'kbps':meta['kbps'],'expires':time.time()+TTL}
                if re.fullmatch(r'yt-[A-Za-z0-9_-]{11}',ident): r['youtubeId']=ident[3:]
                p.replace(self.root/(k+'.audio')); (self.root/(k+'.json')).write_text(json.dumps(r),encoding='utf-8'); return r
            finally: p.unlink(missing_ok=True)
    def open(self,key):
        with self.lock:
            if not KEY.fullmatch(key): raise ValueError('Invalid share key')
            r=next((x for x in self.prune() if x['key']==key),None)
            if not r: raise FileNotFoundError('Share expired or removed')
            return r,(self.root/(key+'.audio')).open('rb')
    def clear(self):
        with self.lock:
            for p in self.root.iterdir():
                if p.suffix in ('.json','.audio','.part'): p.unlink(missing_ok=True)
