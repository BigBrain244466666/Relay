"""Host-only staging for Windows MTP/USB and OS Bluetooth transfers."""
import os, re, shutil, subprocess, time, tempfile, zipfile, hashlib, json, uuid
from offline_sync import clean_metadata
from pathlib import Path
EXT={'audio/mpeg':'mp3','audio/mp4':'m4a','audio/webm':'webm','audio/ogg':'ogg','audio/aac':'aac','audio/wav':'wav','audio/flac':'flac'}
def filename(row):
    name=re.sub(r'[<>:"/\\|?*\x00-\x1f]','_',row['title']).strip(' .')[:90].rstrip(' .') or 'Untitled'
    ident=row['id']; prefix='Relay '+ident+' -- ' if re.fullmatch(r'yt-[A-Za-z0-9_-]{11}',ident) else 'Relay -- '
    ext=EXT.get(row['mime'],'audio')
    return prefix+name+'.'+ext

def prune(root):
    root=Path(root)
    if root.is_dir():
        for old in root.glob("Relay-*"):
            try:
                if old.is_dir() and time.time()-old.stat().st_mtime>86400: shutil.rmtree(old,ignore_errors=True)
            except OSError: pass

def stage(shares,keys,root):
    if not isinstance(keys,list) or not 1<=len(keys)<=500 or len(set(keys))!=len(keys):raise ValueError('Select saved tracks first.')
    root=Path(root); root.mkdir(parents=True,exist_ok=True)
    prune(root)
    dest=Path(tempfile.mkdtemp(prefix='Relay-',dir=root)); n=0
    try:
        for key in keys:
            row,f=shares.open(key)
            with f:
                name=filename(row); target=dest/name; i=1
                while target.exists():target=dest/(Path(name).stem+' ('+str(i)+')'+Path(name).suffix);i+=1
                try:os.link(shares.root/(key+'.audio'),target)
                except OSError:
                    with target.open('wb') as out:shutil.copyfileobj(f,out,65536)
            n+=1
        return dest,n
    except Exception:shutil.rmtree(dest,ignore_errors=True);raise

def make_bundle(folder,shares,keys,metadata=None,additive=False,device_id=None):
    """Standard ZIP with bounded manifest, stable IDs, and per-track SHA-256."""
    folder=Path(folder); rows=[]; sources=[]
    if not isinstance(keys,list) or len(keys)>500 or len(set(keys))!=len(keys): raise ValueError('Invalid track selection')
    metadata=clean_metadata(metadata or [])
    if not keys and not metadata: raise ValueError('Nothing to transfer')
    for i,key in enumerate(keys):
        row,stream=shares.open(key)
        with stream:
            h=hashlib.sha256()
            while True:
                chunk=stream.read(65536)
                if not chunk: break
                h.update(chunk)
        item={k:row[k] for k in ('id','title','artist','duration','size','codec','kbps') if k in row}
        if 'youtubeId' in row:item['youtubeId']=row['youtubeId']
        item.update(entry=f'audio/{i:04d}.{EXT.get(row["mime"],"audio")}',sha256=h.hexdigest())
        rows.append(item);sources.append(shares.root/(key+'.audio'))
    path=folder/('Relay-transfer-'+uuid.uuid4().hex[:12]+'.zip')
    with zipfile.ZipFile(path,'w',compression=zipfile.ZIP_STORED,allowZip64=True) as z:
        z.writestr('relay.json',json.dumps({'format':'relay-music-1','tracks':rows,'metadata':metadata,'additive':additive,'deviceId':device_id},ensure_ascii=False))
        for row,src in zip(rows,sources):z.write(src,row['entry'])
        z.writestr('relay.complete','complete')
    # Keep only the bundle in the OS transfer folder (share originals remain intact).
    for f in folder.iterdir():
        if f!=path and f.is_file():f.unlink()
    return path

def bundle_stage(shares,keys,root,metadata=None,additive=False,device_id=None):
    root=Path(root); root.mkdir(parents=True,exist_ok=True); prune(root)
    folder=Path(tempfile.mkdtemp(prefix='Relay-',dir=root))
    try: return folder,make_bundle(folder,shares,keys,metadata,additive,device_id)
    except Exception: shutil.rmtree(folder,ignore_errors=True); raise

def read_usb_inventory():
    """Try to copy a receipt from exactly one unlocked Windows MTP device.

    Shell CopyHere is asynchronous. Never mistake a missing receipt for success.
    No ADB, USB debugging, driver installation or arbitrary file access.
    """
    if os.name!='nt': return None
    with tempfile.TemporaryDirectory(prefix='Relay-receipt-') as tmp:
        env=os.environ.copy(); env['RELAY_RECEIPT_FOLDER']=tmp
        script=r"""$ErrorActionPreference='Stop';[Console]::OutputEncoding=[System.Text.Encoding]::UTF8;$s=New-Object -ComObject Shell.Application;$hits=@();$stores=0;foreach($d in $s.NameSpace(17).Items()){if(!$d.IsFolder -or $d.IsFileSystem){continue};try{foreach($st in $d.GetFolder.Items()){if(!$st.IsFolder){continue};$music=$st.GetFolder.ParseName('Music');if(!$music){continue};$stores++;$inbox=$music.GetFolder.ParseName('Relay Inbox');if($inbox){$f=$inbox.GetFolder.ParseName('Relay-library.json');if($f){$hits+=@(@{file=$f; target=[string]$st.Path})}}}}catch{}};if($hits.Count -ne 1){exit 0};$dst=$s.NameSpace($env:RELAY_RECEIPT_FOLDER);if(!$dst){exit 0};$dst.CopyHere($hits[0].file,20);$p=Join-Path $env:RELAY_RECEIPT_FOLDER 'Relay-library.json';for($i=0;$i -lt 30;$i++){Start-Sleep -Milliseconds 200;if(Test-Path -LiteralPath $p){try{$v=Get-Content -LiteralPath $p -Raw -Encoding UTF8|ConvertFrom-Json;if($v.format -eq 'relay-inventory-1'){[Console]::WriteLine($hits[0].target);exit 0}}catch{}}}"""
        try:
            result=subprocess.run([str(Path(os.environ['SystemRoot'])/'System32'/'WindowsPowerShell'/'v1.0'/'powershell.exe'),'-NoProfile','-STA','-NonInteractive','-Command',script],env=env,timeout=12,capture_output=True,creationflags=subprocess.CREATE_NO_WINDOW)
            p=Path(tmp)/'Relay-library.json'
            if not p.is_file() or p.stat().st_size>2_000_000:return None
            data=json.loads(p.read_text(encoding='utf-8-sig'))
            if not isinstance(data,dict) or data.get('format')!='relay-inventory-1' or not isinstance(data.get('tracks'),list) or len(data['tracks'])>500:return None
            target=result.stdout.decode('utf-8',errors='replace').strip()
            if not target:return None
            data['usbTarget']=target
            return data
        except (OSError,ValueError,subprocess.SubprocessError):return None

def launch_transfer(folder,mode):
    if os.name!='nt':raise RuntimeError('Windows transfer dialogs are only available in the desktop app.')
    if mode=='usb':
        env=os.environ.copy();env['RELAY_TRANSFER_FOLDER']=str(folder)
        # Automatically select a single connected MTP phone and create Music/Relay Inbox.
        # Fall back to the Windows folder chooser when the destination is ambiguous.
        script=r"""$ErrorActionPreference='Stop'; $s=New-Object -ComObject Shell.Application; $src=$s.NameSpace($env:RELAY_TRANSFER_FOLDER); if(!$src){throw 'No source files'}; $pc=$s.NameSpace(17); $hits=@(); foreach($d in $pc.Items()){ if(!$d.IsFolder -or $d.IsFileSystem){continue}; try { $device=$d.GetFolder; foreach($st in $device.Items()){if(!$st.IsFolder){continue}; $storage=$st.GetFolder; $music=$storage.ParseName('Music'); if($music){$hits+=@($music.GetFolder)} } } catch {} }; $dst=$null; if($hits.Count -eq 1){try{$music=$hits[0];$inbox=$music.ParseName('Relay Inbox');if(!$inbox){$music.NewFolder('Relay Inbox');Start-Sleep -Milliseconds 1000;$inbox=$music.ParseName('Relay Inbox')};if($inbox){$dst=$inbox.GetFolder}}catch{}}; if(!$dst){$dst=$s.BrowseForFolder(0,'Choose phone > Internal storage > Music > Relay Inbox (create if needed)',0,17)}; if($dst){$dst.CopyHere($src.Items(),0)}"""
        subprocess.Popen([str(Path(os.environ['SystemRoot'])/'System32'/'WindowsPowerShell'/'v1.0'/'powershell.exe'),'-NoProfile','-STA','-Command',script],env=env)
    elif mode=='bluetooth':
        os.startfile(str(folder)); subprocess.Popen([str(Path(os.environ['SystemRoot'])/'System32'/'fsquirt.exe')])
    elif mode=='folder':os.startfile(str(folder))
    else:raise ValueError('Unknown transfer method.')


def copy_usb(folder,target):
    """Request MTP copying only to the storage discovered in the fresh receipt."""
    if os.name!='nt':raise RuntimeError('USB sync is available on Windows only')
    if not isinstance(target,str) or not target or len(target)>4096:raise ValueError('USB phone not ready; set up its receiving folder first')
    env=os.environ.copy();env['RELAY_TRANSFER_FOLDER']=str(folder);env['RELAY_USB_TARGET']=target
    script=r"""$ErrorActionPreference='Stop';$s=New-Object -ComObject Shell.Application;$src=$s.NameSpace($env:RELAY_TRANSFER_FOLDER);if(!$src){throw 'Missing bundle'};$hits=@();foreach($d in $s.NameSpace(17).Items()){if(!$d.IsFolder -or $d.IsFileSystem){continue};try{foreach($st in $d.GetFolder.Items()){if(!$st.IsFolder -or $st.Path -ne $env:RELAY_USB_TARGET){continue};$music=$st.GetFolder.ParseName('Music');if(!$music){continue};$inbox=$music.GetFolder.ParseName('Relay Inbox');if($inbox){$hits+=@($inbox.GetFolder)}}}catch{}};if($hits.Count -ne 1){throw 'USB phone disconnected or receiving folder unavailable'};$hits[0].CopyHere($src.Items(),1556);Write-Output 'requested'"""
    try:
        r=subprocess.run([str(Path(os.environ['SystemRoot'])/'System32'/'WindowsPowerShell'/'v1.0'/'powershell.exe'),'-NoProfile','-STA','-NonInteractive','-Command',script],env=env,timeout=20,capture_output=True,creationflags=subprocess.CREATE_NO_WINDOW)
    except subprocess.TimeoutExpired:raise RuntimeError('Windows USB copy did not respond; unlock the phone and retry')
    if r.returncode or b'requested' not in r.stdout:raise RuntimeError('USB receiving folder unavailable; unlock your phone and reconnect it in File transfer mode')

# USB return path: unique request/receipt, only read the selected phone's Relay inbox.
def usb_request(target,device_id,ids,root):
    if not isinstance(device_id,str) or not re.fullmatch(r'[a-fA-F0-9-]{36}',device_id):raise ValueError('Invalid phone identity')
    if not isinstance(ids,list) or not 1<=len(ids)<=500 or any(not isinstance(x,str) or not 0<len(x)<=2048 for x in ids) or len(set(ids))!=len(ids):raise ValueError('Invalid return track selection')
    root=Path(root);root.mkdir(parents=True,exist_ok=True);prune(root)
    folder=Path(tempfile.mkdtemp(prefix='Relay-',dir=root)); token=uuid.uuid4().hex[:12]
    (folder/f'Relay-request-{token}.json').write_text(json.dumps(dict(format='relay-usb-request-1',deviceId=device_id,ids=ids,token=token)),encoding='utf-8')
    copy_usb(folder,target)
    return token

def pull_usb(target,token,expected,dest):
    if os.name!='nt':raise RuntimeError('USB sync requires Windows')
    if not isinstance(target,str) or not target or len(target)>4096 or not re.fullmatch(r'[a-f0-9]{12}',token) or type(expected)!=int or not 0<expected<=2_100_000_000:raise ValueError('Invalid USB receipt')
    name=f'Relay-return-{token}.zip';env=os.environ.copy();env.update(RELAY_USB_TARGET=target,RELAY_RETURN_NAME=name,RELAY_RETURN_DIR=str(dest),RELAY_RETURN_SIZE=str(expected))
    script=r'''$ErrorActionPreference='Stop';$s=New-Object -ComObject Shell.Application;$hits=@();foreach($d in $s.NameSpace(17).Items()){if(!$d.IsFolder -or $d.IsFileSystem){continue};try{foreach($st in $d.GetFolder.Items()){if(!$st.IsFolder -or $st.Path -ne $env:RELAY_USB_TARGET){continue};$music=$st.GetFolder.ParseName('Music');if(!$music){continue};$inbox=$music.GetFolder.ParseName('Relay Inbox');if(!$inbox){continue};$f=$inbox.GetFolder.ParseName($env:RELAY_RETURN_NAME);if($f){$hits+=@($f)}}}catch{}};if($hits.Count -ne 1){throw 'Return bundle not visible on USB'};$dst=$s.NameSpace($env:RELAY_RETURN_DIR);$dst.CopyHere($hits[0],1556);$p=Join-Path $env:RELAY_RETURN_DIR $env:RELAY_RETURN_NAME;for($i=0;$i -lt 1200;$i++){Start-Sleep -Milliseconds 500;if(Test-Path -LiteralPath $p){if((Get-Item -LiteralPath $p).Length -eq [long]$env:RELAY_RETURN_SIZE){Write-Output 'complete';exit 0}}};throw 'USB copy timed out' '''
    r=subprocess.run([str(Path(os.environ['SystemRoot'])/'System32'/'WindowsPowerShell'/'v1.0'/'powershell.exe'),'-NoProfile','-STA','-NonInteractive','-Command',script],env=env,timeout=630,capture_output=True,creationflags=subprocess.CREATE_NO_WINDOW)
    p=Path(dest)/name
    if r.returncode or not p.is_file() or p.stat().st_size!=expected:raise OSError('Phone return copy incomplete; reconnect and retry sync')
    return p

def import_usb_return(path,library,device_id,token,requested,budget):
    """Validate the entire return archive before adding anything. Never overwrite an existing ID."""
    if not isinstance(requested,list) or len(requested)>500 or any(not isinstance(x,str) or not x or len(x)>2048 for x in requested) or type(budget)!=int or budget<0:raise ValueError('Invalid import request')
    with zipfile.ZipFile(path) as z:
        names=z.namelist()
        if len(names)!=len(set(names)) or len(names)>502 or 'relay.json' not in names or 'relay.complete' not in names or z.getinfo('relay.json').file_size>2_000_000 or z.getinfo('relay.complete').file_size!=8 or z.read('relay.complete')!=b'complete':raise ValueError('Incomplete return bundle')
        m=json.loads(z.read('relay.json'));rows=m.get('tracks')
        if m.get('format')!='relay-music-1' or m.get('deviceId')!=device_id or m.get('token')!=token or not isinstance(rows,list) or len(rows)>500:raise ValueError('Wrong phone or transfer receipt')
        seen=set(); entries=set(); total=0
        for row in rows:
            id=row.get('id');entry=row.get('entry');size=row.get('size');sha=row.get('sha256')
            if not isinstance(id,str) or id not in requested or id in seen or not isinstance(entry,str) or not re.fullmatch(r'audio/[0-9]{4}\.[a-z0-9]+',entry) or entry in entries or type(size)!=int or not 0<size<=500_000_000 or not isinstance(sha,str) or not re.fullmatch(r'[a-f0-9]{64}',sha) or z.getinfo(entry).file_size!=size:raise ValueError('Invalid return track')
            seen.add(id);entries.add(entry);total+=size
            if total>2_000_000_000:raise ValueError('Return batch too large')
            h=hashlib.sha256()
            with z.open(entry) as f:
                for b in iter(lambda:f.read(65536),b''):h.update(b)
            if h.hexdigest()!=sha:raise ValueError('Return audio checksum mismatch')
        if set(names)!=entries|{'relay.json','relay.complete'} or seen!=set(requested):raise ValueError('Phone library changed during transfer; retry sync')
        with library.lock:
            existing={r['id'] for r in library.list()['tracks']};new=[r for r in rows if r['id'] not in existing]
            if sum(r['size'] for r in new)>budget:raise ValueError('Not enough desktop library space; existing music kept')
            saved=[]
            for row in new:
                id=row['id']; track={k:row[k] for k in ('id','title','artist','album','date','folder','playlists','favorite','favoriteClock','duration','youtubeId','codec','kbps') if k in row}
                track.setdefault('title','Imported audio');track.setdefault('artist','Phone');track['local']=True;track['provider']='USB';track['size']=row['size']
                with z.open(row['entry']) as f:saved.append(library.save(dict(id=id,track=track,mime=row.get('mime',''),used=time.time()*1000),f,row['size']))
            return saved
