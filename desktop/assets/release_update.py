"""Only published, checksum-verified Relay releases; never accepts arbitrary URLs from UI."""
import hashlib, json, os, pathlib, re, shutil, subprocess, sys, tempfile, time, urllib.request, urllib.parse, zipfile
REPO='BigBrain244466666/Relay'
BASE='https://github.com/'+REPO+'/releases/download/'
API='https://api.github.com/repos/'+REPO+'/releases?per_page=100'
VERSION='5.10.11'
MAX=512*1024*1024

def version(s):
    m=re.fullmatch(r'v?(\d{1,8})\.(\d{1,8})\.(\d{1,8})',s or '')
    return tuple(map(int,m.groups())) if m else ()
class GithubRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        u=urllib.parse.urlparse(newurl)
        if u.scheme!='https' or not (u.hostname in ('github.com','api.github.com') or (u.hostname or '').endswith('.githubusercontent.com')): raise ValueError('Untrusted release redirect')
        return super().redirect_request(req,fp,code,msg,headers,newurl)
def fetch(url):
    return urllib.request.build_opener(GithubRedirect()).open(urllib.request.Request(url,headers={'User-Agent':'RelayMusic/'+VERSION,'Accept':'application/vnd.github+json' if 'api.github.com' in url else 'application/octet-stream'}),timeout=25)
def combined_notes(releases, current, target, complete=True):
    history={}
    for r in releases:
        v=version(r.get('tag_name'))
        if r.get('draft') or not v or not version(current)<v<=version(target): continue
        body=r.get('body') or 'No release notes supplied.'
        history.setdefault(v,body.strip() or 'No release notes supplied.')
    notes='\n\n'.join('v'+'.'.join(map(str,v))+'\n'+history[v] for v in sorted(history,reverse=True))
    if len(notes)>128000: notes=notes[:128000]+'\n\n[More notes on GitHub Releases.]'
    if not complete: notes+='\n\n[Release history limit reached; older notes may be missing. See GitHub Releases.]'
    return notes or 'No release notes supplied.'

def select(releases, platform, current=VERSION, complete=True):
    if platform not in ('Desktop','macOS'): return None
    choices=[]
    for r in releases:
        tag=r.get('tag_name',''); v=version(tag)
        if r.get('draft') or not v or v<=version(current): continue
        name='Relay-'+platform+'-'+tag.removeprefix('v')+('.exe' if platform=='Desktop' else '.zip')
        for a in r.get('assets',[]):
            if a.get('name')==name and a.get('state')=='uploaded' and a.get('browser_download_url')==BASE+tag+'/'+name and re.fullmatch(r'sha256:[a-fA-F0-9]{64}',a.get('digest') or '') and 0<a.get('size',0)<=MAX:
                choices.append((v,{'version':tag.removeprefix('v'),'url':a['browser_download_url'],'digest':a['digest'][7:].lower(),'size':a['size']}))
    if not choices: return None
    best=max(choices,key=lambda x:x[0])[1]
    best['notes']=combined_notes(releases,current,best['version'],complete)
    return best

def check(platform):
    releases=[]
    for page in range(1,11):
        with fetch(API+'&page='+str(page)) as f:
            data=f.read(4*1024*1024+1)
            if len(data)>4*1024*1024: raise ValueError('Release response too large')
            batch=json.loads(data)
            if not isinstance(batch,list): raise ValueError('Invalid release response')
        releases.extend(batch)
        if len(batch)<100: return select(releases,platform)
    return select(releases,platform,complete=False)
def download(release, destination):
    h=hashlib.sha256(); n=0
    with fetch(release['url']) as src, open(destination,'wb') as out:
        while True:
            b=src.read(256*1024)
            if not b: break
            n+=len(b)
            if n>release['size'] or n>MAX: raise ValueError('Unexpected update size')
            h.update(b); out.write(b)
        out.flush(); os.fsync(out.fileno())
    if n!=release['size'] or h.hexdigest()!=release['digest']: raise ValueError('Update checksum mismatch')
def prepare(platform,release,target):
    target=pathlib.Path(target).resolve()
    if not target.exists(): raise ValueError('Original app not found')
    if platform=='Desktop' and target.suffix.lower()!='.exe': raise ValueError('Not a Relay executable')
    if platform=='macOS' and target.suffix!='.app': raise ValueError('Not an app bundle')
    # Same volume: rename is atomic, and user data lives outside the executable/bundle.
    stage=pathlib.Path(tempfile.mkdtemp(prefix='.relay-update-',dir=target.parent))
    try:
        payload=stage/'payload'; download(release,payload)
        if platform=='Desktop':
            with payload.open('rb') as f:
                if f.read(2)!=b'MZ': raise ValueError('Invalid Windows executable')
            ready=payload
        else:
            with zipfile.ZipFile(payload) as z:
                total=0
                for entry in z.infolist():
                    p=pathlib.PurePosixPath(entry.filename); total+=entry.file_size
                    if not p.parts or p.parts[0]!='Relay Music.app' or '..' in p.parts or '\\' in entry.filename or (entry.external_attr>>16)&0o170000==0o120000 or total>MAX: raise ValueError('Unsafe app archive')
                z.extractall(stage)
                for entry in z.infolist():
                    if not entry.is_dir(): os.chmod(stage/entry.filename,0o755 if entry.filename.endswith('/Contents/MacOS/Relay') else 0o644)
            ready=stage/'Relay Music.app'
            import plistlib
            with (ready/'Contents/Info.plist').open('rb') as f: info=plistlib.load(f)
            if info.get('CFBundleIdentifier')!='com.relaymusic.desktop' or info.get('CFBundleShortVersionString')!=release['version']: raise ValueError('Wrong app identity or version')
        helper=stage/'release_update.py'; shutil.copyfile(__file__,helper)
        return stage,ready,helper
    except BaseException:
        shutil.rmtree(stage,ignore_errors=True); raise

# Backups stay next to the installation; no profile, database or audio files are touched.
LEGACY_HELPER_SHA='7c1314b23ed39744df0789451ad788ed886d2dcb26ce34ab4d7af70223beaf78'
def fingerprint(path):
    path=pathlib.Path(path); h=hashlib.sha256()
    files=[path] if path.is_file() else sorted(path.rglob('*'))
    for f in files:
        if f.is_symlink(): raise ValueError('Unsafe backup link')
        if not f.is_file(): continue
        if f!=path: h.update(str(f.relative_to(path)).encode()+b'\0')
        with f.open('rb') as src:
            for b in iter(lambda:src.read(256*1024),b''): h.update(b)
    return h.hexdigest()
def valid_backup(platform,p):
    if p.is_symlink(): return False
    if platform=='Desktop':
        if not p.is_file():return False
        with p.open('rb') as f:return f.read(2)==b'MZ'
    if platform=='macOS':
        import plistlib
        with (p/'Contents/Info.plist').open('rb') as f: info=plistlib.load(f)
        return info.get('CFBundleIdentifier')=='com.relaymusic.desktop' and (p/'Contents/MacOS/Relay').is_file()
    return False

def rollback_candidates(platform,target):
    target=pathlib.Path(target).resolve(); out=[]; legacy=[]
    if not target.exists():return []
    for stage in target.parent.glob('.relay-update-*'):
        try:
            if stage.is_symlink() or not stage.is_dir() or (stage/'update-error.txt').exists():continue
            backup=stage/'previous'; marker=stage/'backup.json'
            if not valid_backup(platform,backup):continue
            if marker.is_file():
                m=json.loads(marker.read_text()); v=m['version']
                if m['platform']!=platform or pathlib.Path(m['target']).resolve()!=target or not version(v) or version(v)>=version(VERSION):continue
                out.append({'version':v,'id':stage.name,'path':str(backup),'digest':m['digest'],'legacy':False})
            # 5.9.10's helper did not record the original target. Offer only a single
            # recognizable legacy backup and explicitly disclose its location.
            elif version(VERSION)>version('5.9.10') and (stage/'release_update.py').is_file() and fingerprint(stage/'release_update.py')==LEGACY_HELPER_SHA:
                legacy.append({'version':'5.9.10','id':stage.name,'path':str(backup),'legacy':True})
        except (OSError,ValueError,KeyError,TypeError):continue
    if not out and len(legacy)==1:out=legacy
    return sorted(out,key=lambda x:version(x['version']),reverse=True)

def prepare_rollback(platform,target,backup_id):
    target=pathlib.Path(target).resolve()
    candidate=next((x for x in rollback_candidates(platform,target) if x['id']==backup_id),None)
    if not candidate:raise ValueError('No compatible local backup found.')
    backup=pathlib.Path(candidate['path']); digest=fingerprint(backup)
    if not candidate['legacy'] and digest!=candidate['digest']:raise ValueError('Backup integrity check failed.')
    stage=pathlib.Path(tempfile.mkdtemp(prefix='.relay-update-',dir=target.parent))
    try:
        ready=stage/'payload'
        if platform=='Desktop':shutil.copy2(backup,ready)
        else:shutil.copytree(backup,ready,symlinks=False)
        if fingerprint(ready)!=digest:raise ValueError('Backup copy verification failed.')
        helper=stage/'release_update.py';shutil.copyfile(__file__,helper)
        return stage,ready,helper
    except BaseException:
        shutil.rmtree(stage,ignore_errors=True);raise

def handoff(platform,stage,ready,helper,target,parent):
    kwargs={'start_new_session':True} if os.name!='nt' else {'creationflags':0x00000008|0x00000200|0x08000000}
    subprocess.Popen([sys.executable,str(helper),'apply',platform,str(stage),str(ready),str(target),str(parent)],stdin=subprocess.DEVNULL,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,close_fds=True,**kwargs)
def alive(pid):
    if os.name=='nt':
        import ctypes
        k=ctypes.windll.kernel32; k.OpenProcess.restype=ctypes.c_void_p; k.WaitForSingleObject.argtypes=[ctypes.c_void_p,ctypes.c_ulong]; k.CloseHandle.argtypes=[ctypes.c_void_p]
        handle=k.OpenProcess(0x00100000,False,pid)
        if not handle:return False
        try:return k.WaitForSingleObject(handle,0)==258
        finally:k.CloseHandle(handle)
    try: os.kill(pid,0); return True
    except ProcessLookupError:return False
    except PermissionError:return True

def apply(platform,stage,ready,target,parent):
    stage,ready,target=map(pathlib.Path,(stage,ready,target)); backup=stage/'previous'
    for _ in range(120):
        if not alive(parent):break
        time.sleep(.5)
    else: raise RuntimeError('App did not exit; update left staged')
    try:
        os.replace(target,backup)
        try:
            marker={'target':str(target.resolve()),'platform':platform,'version':VERSION,'digest':fingerprint(backup)}
            (stage/'backup.json').write_text(json.dumps(marker),encoding='utf-8')
            os.replace(ready,target)
            if platform=='Desktop': subprocess.Popen([str(target)],close_fds=True)
            else: subprocess.Popen(['/usr/bin/open',str(target)],close_fds=True)
        except BaseException:
            if target.exists():os.replace(target,ready)
            os.replace(backup,target); (stage/'backup.json').unlink(missing_ok=True); raise
    finally:
        # Keep previous executable/bundle available for manual recovery after successful swap.
        pass
if __name__=='__main__' and len(sys.argv)==7 and sys.argv[1]=='apply':
    # arguments: apply, platform, stage, ready, target, parent
    try: apply(*sys.argv[2:6],int(sys.argv[6]))
    except Exception as e: (pathlib.Path(sys.argv[3])/'update-error.txt').write_text(str(e))
