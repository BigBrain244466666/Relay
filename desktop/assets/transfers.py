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

def make_bundle(folder,shares,keys,metadata=None):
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
        z.writestr('relay.json',json.dumps({'format':'relay-music-1','tracks':rows,'metadata':metadata},ensure_ascii=False))
        for row,src in zip(rows,sources):z.write(src,row['entry'])
        z.writestr('relay.complete','complete')
    # Keep only the bundle in the OS transfer folder (share originals remain intact).
    for f in folder.iterdir():
        if f!=path and f.is_file():f.unlink()
    return path

def bundle_stage(shares,keys,root,metadata=None):
    root=Path(root); root.mkdir(parents=True,exist_ok=True); prune(root)
    folder=Path(tempfile.mkdtemp(prefix='Relay-',dir=root))
    try: return folder,make_bundle(folder,shares,keys,metadata)
    except Exception: shutil.rmtree(folder,ignore_errors=True); raise

def read_usb_inventory():
    """Try to copy a receipt from exactly one unlocked Windows MTP device.

    Shell CopyHere is asynchronous. Never mistake a missing receipt for success.
    No ADB, USB debugging, driver installation or arbitrary file access.
    """
    if os.name!='nt': return None
    with tempfile.TemporaryDirectory(prefix='Relay-receipt-') as tmp:
        env=os.environ.copy(); env['RELAY_RECEIPT_FOLDER']=tmp
        script=r"""$ErrorActionPreference='Stop';$s=New-Object -ComObject Shell.Application;$hits=@();$stores=0;foreach($d in $s.NameSpace(17).Items()){if(!$d.IsFolder -or $d.IsFileSystem){continue};try{foreach($st in $d.GetFolder.Items()){if(!$st.IsFolder){continue};$music=$st.GetFolder.ParseName('Music');if(!$music){continue};$stores++;$inbox=$music.GetFolder.ParseName('Relay Inbox');if($inbox){$f=$inbox.GetFolder.ParseName('Relay-library.json');if($f){$hits+=@(@{file=$f; target=[string]$st.Path})}}}}catch{}};if($stores -ne 1 -or $hits.Count -ne 1){exit 0};$dst=$s.NameSpace($env:RELAY_RECEIPT_FOLDER);if(!$dst){exit 0};$dst.CopyHere($hits[0].file,20);$p=Join-Path $env:RELAY_RECEIPT_FOLDER 'Relay-library.json';for($i=0;$i -lt 30;$i++){Start-Sleep -Milliseconds 200;if(Test-Path -LiteralPath $p){try{$v=Get-Content -LiteralPath $p -Raw -Encoding UTF8|ConvertFrom-Json;if($v.format -eq 'relay-inventory-1'){[Console]::WriteLine($hits[0].target);exit 0}}catch{}}}"""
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
    script=r"""$ErrorActionPreference='Stop';$s=New-Object -ComObject Shell.Application;$src=$s.NameSpace($env:RELAY_TRANSFER_FOLDER);if(!$src){throw 'Missing bundle'};$hits=@();foreach($d in $s.NameSpace(17).Items()){if(!$d.IsFolder -or $d.IsFileSystem){continue};try{foreach($st in $d.GetFolder.Items()){if(!$st.IsFolder -or $st.Path -ne $env:RELAY_USB_TARGET){continue};$music=$st.GetFolder.ParseName('Music');if(!$music){continue};$inbox=$music.GetFolder.ParseName('Relay Inbox');if($inbox){$hits+=@($inbox.GetFolder)}}}catch{}};if($hits.Count -ne 1){throw 'USB phone disconnected or receiving folder unavailable'};$hits[0].CopyHere($src.Items(),20);Write-Output 'requested'"""
    try:
        r=subprocess.run([str(Path(os.environ['SystemRoot'])/'System32'/'WindowsPowerShell'/'v1.0'/'powershell.exe'),'-NoProfile','-STA','-NonInteractive','-Command',script],env=env,timeout=20,capture_output=True,creationflags=subprocess.CREATE_NO_WINDOW)
    except subprocess.TimeoutExpired:raise RuntimeError('Windows USB copy did not respond; unlock the phone and retry')
    if r.returncode or b'requested' not in r.stdout:raise RuntimeError('USB receiving folder unavailable; unlock your phone and reconnect it in File transfer mode')
