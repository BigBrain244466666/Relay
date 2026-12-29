"""Optional Windows CPU backend. Only exposed by the native shell."""
import hashlib
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import tempfile
import threading
import urllib.request
import zipfile

import local_captions

TAG = 'v1.8.3'
ASSET = 'whisper-bin-x64.zip'
MODEL = 'ggml-base-q5_1.bin'
MODEL_SHA = '422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898'
MODEL_URL = 'https://huggingface.co/ggerganov/whisper.cpp/resolve/main/' + MODEL
LOCK = threading.Lock()
state = dict(busy=False, message='', done=0, total=0)


def report(**data):
    with LOCK:
        state.update(data)


def fetch(url):
    request = urllib.request.Request(url, headers={'User-Agent':'RelayMusic-SpeechSetup'})
    response = urllib.request.urlopen(request, timeout=45)
    if not response.geturl().startswith('https://'):
        response.close()
        raise ValueError('Insecure download redirect')
    return response


def download(url, dest, digest, limit, offset):
    sha = hashlib.sha256()
    length = 0
    with fetch(url) as src, dest.open('xb') as out:
        for part in iter(lambda: src.read(256*1024), b''):
            length += len(part)
            if length > limit:
                raise ValueError('Download exceeds limit')
            sha.update(part)
            out.write(part)
            report(done=offset+length)
    if sha.hexdigest() != digest:
        raise ValueError('Download failed integrity verification')
    return length


def extract(archive, folder):
    remaining = 180_000_000
    with zipfile.ZipFile(archive) as z:
        for item in z.infolist():
            name = Path(item.filename).name.lower()
            if name != 'whisper-cli.exe' and not re.fullmatch(r'[a-z0-9_.+-]+\.dll', name):
                continue
            remaining -= item.file_size
            if remaining < 0:
                raise ValueError('Engine archive too large')
            with z.open(item) as src, (folder/name).open('xb') as dst:
                shutil.copyfileobj(src, dst)
    if not (folder/'whisper-cli.exe').is_file():
        raise ValueError('Missing whisper-cli.exe')


def install(folder):
    url = 'https://github.com/ggml-org/whisper.cpp/releases/download/'+TAG+'/'+ASSET
    digest = 'd824b1e37599f882b396e73f1ee0bfd5d0529f700314c48311dcbd00b803321d'
    report(message='Downloading whisper.cpp', total=3_968_674+59_707_625)
    with tempfile.TemporaryDirectory(dir=folder, prefix='.install-') as tmp:
        archive = Path(tmp)/ASSET
        bundle = Path(tmp)/'bundle'
        bundle.mkdir()
        offset = download(url,archive,digest,3_968_674,0)
        extract(archive,bundle)
        subprocess.run([str(bundle/'whisper-cli.exe'), '--help'], cwd=bundle,
                       check=True, timeout=15, stdout=subprocess.DEVNULL,
                       stderr=subprocess.DEVNULL, creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
        report(message='Downloading multilingual Base model')
        size = download(MODEL_URL,bundle/MODEL,MODEL_SHA,61_000_000,offset)
        (bundle/'relay-installed.txt').write_text(TAG)
        bundle.rename(folder/'relay-whisper')
        report(message='Whisper ready', total=offset+size)


def work(folder, action):
    try:
        folder.mkdir(parents=True,exist_ok=True)
        bundle = folder/'relay-whisper'
        if action == 'install':
            install(folder)
        elif action == 'small':
            from hashlib import sha1
            if not local_captions.ready(folder.parent):raise ValueError("Install Whisper first.")
            report(message='Downloading Whisper Small', total=487601967)
            with tempfile.TemporaryDirectory(dir=folder) as tmp:
                dest=Path(tmp)/'small.bin'
                check=sha1()
                with fetch(MODEL_URL.rsplit('/',1)[0]+'/ggml-small.bin') as source,dest.open('xb') as out:
                    while True:
                        part=source.read(262144)
                        if not part:break
                        out.write(part);check.update(part);report(done=out.tell())
                        if out.tell()>510000000:raise ValueError('Oversized model')
                if check.hexdigest()!='55356645c2b361a969dfd0ef2c5a50d530afd8d5':raise ValueError('Whisper model verification failed.')
                dest.replace(folder/'relay-small.bin')
            report(message='Whisper Small enabled for the next transcription.')
        elif action == 'base':
            (folder/'relay-small.bin').unlink(missing_ok=True)
            report(message='Standard model enabled.')
        elif action == 'remove':
            if not (bundle/'relay-installed.txt').is_file() or bundle.is_symlink():
                raise ValueError('Only a Relay installation can be removed')
            shutil.rmtree(bundle)
            (folder/'relay-small.bin').unlink(missing_ok=True)
            (folder/'allow-paired.txt').unlink(missing_ok=True)
            report(message='Whisper removed. Saved captions kept.')
    except Exception as exc:
        report(message='Setup failed. '+(str(exc) if isinstance(exc,ValueError) else 'Check your connection, disk space and Windows runtime, then retry.'))
    finally:
        local_captions.SLOT.release()
        report(busy=False)


def manage(root, action='status'):
    folder = Path(root)/'speech'
    supported = os.name=='nt' and platform.machine().upper() in ('AMD64','X86_64')
    paired = folder/'allow-paired.txt'
    with LOCK:
        if action in ('allow','deny') and not state['busy']:
            if action=='allow' and local_captions.ready(root):
                folder.mkdir(parents=True,exist_ok=True)
                paired.touch()
            elif action=='deny':
                paired.unlink(missing_ok=True)
        if supported and action in ('install','remove','base','small') and not state['busy']:
            if local_captions.SLOT.acquire(False):
                state.update(busy=True,message='Preparing Whisper…',done=0,total=0)
                threading.Thread(target=work,args=(folder,action),daemon=True).start()
            else:
                state.update(message='Wait for transcription to finish.')
        return dict(state, small=(folder/'relay-small.bin').is_file(), supported=supported, ready=local_captions.ready(root),
                    managed=(folder/'relay-whisper'/'relay-installed.txt').is_file(), paired=paired.is_file())
