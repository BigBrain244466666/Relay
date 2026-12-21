"""Opt-in whisper.cpp transcription. Runs only on demand, in a bounded subprocess."""
from pathlib import Path
import hashlib
import os
import shutil
import subprocess
import tempfile
import threading
import wave

MAX_SECONDS=3600
MAX_BYTES=512*1024*1024
SLOT=threading.BoundedSemaphore(1)

def engine(root):
    folder=Path(root)/'speech'
    managed=folder/'relay-whisper'
    if (managed/'relay-installed.txt').is_file() and (managed/'whisper-cli.exe').is_file():
        return str(managed/'whisper-cli.exe'), managed/'ggml-base-q5_1.bin'
    exe=next((p for p in (folder/'whisper-cli.exe',folder/'whisper-cli') if p.is_file()),None)
    command=str(exe) if exe else shutil.which('whisper-cli')
    model=folder/'ggml-base.bin'
    return command,model

def ready(root):
    exe,model=engine(root)
    return bool(exe and model.is_file())

def transcribe(root,source,ffmpeg,cache):
    exe,model=engine(root)
    if not exe or not model.is_file():
        raise RuntimeError('Local transcription is not set up. Install whisper.cpp and ggml-base.bin in Relay’s speech folder (see README).')
    if not ffmpeg:raise RuntimeError('FFmpeg is required for local transcription.')
    info=os.fstat(source.fileno())
    if not 0<info.st_size<=MAX_BYTES:raise ValueError('Audio must be under 512 MiB.')
    # The saved file name is content-addressed; local imports also invalidate on size/mtime.
    key='speech:'+hashlib.sha256(repr((str(source.name),info.st_size,info.st_mtime_ns,model.stat().st_mtime_ns)).encode()).hexdigest()
    saved=Path(root)/'generated-captions'/((hashlib.sha256(repr((str(source.name),info.st_size,info.st_mtime_ns)).encode()).hexdigest())+'.vtt')
    if saved.is_file() and saved.stat().st_size<=1_000_000:
        return saved.read_text(encoding='utf-8')
    found,value=cache.read(key)
    if found and value:return value
    if not SLOT.acquire(False):raise BlockingIOError('Another local transcription is running.')
    try:
        flags=(subprocess.CREATE_NO_WINDOW | subprocess.BELOW_NORMAL_PRIORITY_CLASS) if os.name=='nt' else 0
        with tempfile.TemporaryDirectory(prefix='relay-speech-') as temp:
            wav=Path(temp)/'input.wav'; output=Path(temp)/'captions'
            # Read only the already-open local audio; never fetch a remote URL or send audio elsewhere.
            with (Path(temp)/'input.audio').open('wb') as f:
                shutil.copyfileobj(source,f,1024*1024)
            subprocess.run([ffmpeg,'-nostdin','-hide_banner','-loglevel','error','-y','-protocol_whitelist','file,pipe','-i',str(Path(temp)/'input.audio'),'-vn','-ac','1','-ar','16000','-c:a','pcm_s16le','-t',str(MAX_SECONDS+1),str(wav)],creationflags=flags,check=True,timeout=120,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
            with wave.open(str(wav),'rb') as w:
                if w.getnframes()>MAX_SECONDS*w.getframerate():raise ValueError('Local transcription supports tracks up to one hour.')
            subprocess.run([exe,'-m',str(model),'-f',str(wav),'-l','auto','-t',str(min(2,os.cpu_count() or 1)),'-ng','-ovtt','-of',str(output)],creationflags=flags,check=True,timeout=1200,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
            vtt=output.with_suffix('.vtt')
            if not vtt.exists() or vtt.stat().st_size>1_000_000:raise ValueError('No usable generated captions.')
            value=vtt.read_text(encoding='utf-8-sig',errors='replace')
            if '-->' not in value:raise ValueError('No vocals or speech could be recognized.')
            saved.parent.mkdir(exist_ok=True)
            temp_file=saved.with_suffix('.tmp')
            temp_file.write_text(value,encoding='utf-8')
            temp_file.replace(saved)
            cache.write(key,value,30*86400)
            return value
    except subprocess.TimeoutExpired:
        raise RuntimeError('Local transcription timed out. Try a shorter track.')
    except subprocess.CalledProcessError:
        raise RuntimeError('Local transcription failed. Check the whisper.cpp installation and audio file.')
    finally:
        SLOT.release()
