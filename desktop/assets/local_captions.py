"""Opt-in whisper.cpp transcription. Runs only on demand, in a bounded subprocess."""
from pathlib import Path
import hashlib
import os
import shutil
import subprocess
import tempfile
import threading
import wave
import re

MAX_SECONDS=6*3600
CHUNK_SECONDS=600
MAX_BYTES=2*1024**3
MAX_VTT=2_000_000
SLOT=threading.BoundedSemaphore(1)

def engine(root):
    folder=Path(root)/'speech'
    managed=folder/'relay-whisper'
    small=folder/'relay-small.bin'
    if (managed/'relay-installed.txt').is_file() and (managed/'whisper-cli.exe').is_file():
        return str(managed/'whisper-cli.exe'), small if small.is_file() else managed/'ggml-base-q5_1.bin'
    exe=next((p for p in (folder/'whisper-cli.exe',folder/'whisper-cli') if p.is_file()),None)
    command=str(exe) if exe else shutil.which('whisper-cli')
    model=folder/'ggml-base.bin'
    return command,small if small.is_file() else model

def ready(root):
    exe,model=engine(root)
    return bool(exe and model.is_file())

def _stamp(ms):
    seconds,ms=divmod(ms,1000)
    minutes,seconds=divmod(seconds,60)
    hours,minutes=divmod(minutes,60)
    return f'{hours:02}:{minutes:02}:{seconds:02}.{ms:03}'

def _millis(value):
    fields=value.replace(',','.').split(':')
    if len(fields) not in (2,3):raise ValueError('Invalid caption time')
    return int(fields[-2])*60000+round(float(fields[-1])*1000)+(int(fields[0])*3600000 if len(fields)==3 else 0)

def shifted(text,offset,duration):
    for block in re.split(r'\n\s*\n',text.replace('\r','')):
        lines=block.splitlines()
        for i,line in enumerate(lines):
            if '-->' not in line:continue
            start,end=line.split('-->',1)
            start=max(0,_millis(start.strip()))
            end=min(duration,_millis(end.strip().split()[0]))
            words=' '.join(lines[i+1:]).strip()
            if words and start<end:
                yield f'{_stamp(offset*1000+start)} --> {_stamp(offset*1000+end)}\n{words}'
            break

def transcribe(root,source,ffmpeg,cache,*,force=False,filter_bass=False,language="auto"):
    if not isinstance(language,str) or language not in {"auto","en","fr","es","de","it","ja","ko","pt","zh","hi"}:
        raise ValueError("Unsupported caption language.")
    exe,model=engine(root)
    if not exe or not model.is_file():
        raise RuntimeError('Local transcription is not set up. Install whisper.cpp and ggml-base.bin in Relay’s speech folder (see README).')
    if not ffmpeg:raise RuntimeError('FFmpeg is required for local transcription.')
    info=os.fstat(source.fileno())
    if not 0<info.st_size<=MAX_BYTES:raise ValueError('Audio must be at most 2 GiB.')
    # The saved file name is content-addressed; local imports also invalidate on size/mtime.
    signature=(str(source.name),info.st_size,info.st_mtime_ns,model.name,model.stat().st_mtime_ns,language,filter_bass,'phrases2')
    digest=hashlib.sha256(repr(signature).encode()).hexdigest()
    key='speech:'+digest
    saved=Path(root)/'generated-captions'/(digest+'.vtt')
    if not force and saved.is_file() and saved.stat().st_size<=MAX_VTT:
        return saved.read_text(encoding='utf-8')
    if not force:
        found,value=cache.read(key)
        if found and value:return value
    if not SLOT.acquire(False):raise BlockingIOError('Another local transcription is running.')
    try:
        # Leave room for playback. Keep the normal language and decoding settings.
        cores=os.cpu_count() or 2
        threads=min(cores,max(2,min(4,cores//2)))
        flags=(subprocess.CREATE_NO_WINDOW | subprocess.BELOW_NORMAL_PRIORITY_CLASS) if os.name=='nt' else 0
        with tempfile.TemporaryDirectory(prefix='relay-speech-') as temp:
            wav=Path(temp)/'input.wav'; output=Path(temp)/'captions'
            # Read only the already-open local audio; never fetch a remote URL or send audio elsewhere.
            with (Path(temp)/'input.audio').open('wb') as f:
                shutil.copyfileobj(source,f,1024*1024)
            blocks=['WEBVTT']
            length=0
            vtt=output.with_suffix('.vtt')
            for offset in range(0,MAX_SECONDS,CHUNK_SECONDS):
                # One second of lookahead distinguishes an exact boundary from EOF.
                # Reuse the same bounded WAV and discard overlapping cue tails.
                subprocess.run([ffmpeg,'-nostdin','-hide_banner','-loglevel','error','-y',
                    '-protocol_whitelist','file,pipe','-ss',str(offset),'-i',str(Path(temp)/'input.audio'),
                    '-vn',*(['-af','highpass=f=100'] if filter_bass else []),'-ac','1','-ar','16000','-c:a','pcm_s16le','-t',str(CHUNK_SECONDS+1),str(wav)],
                    creationflags=flags,check=True,timeout=180,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
                with wave.open(str(wav),'rb') as w:
                    frames=w.getnframes()
                    rate=w.getframerate()
                if not frames:break
                more=frames>rate*CHUNK_SECONDS
                if more and offset+CHUNK_SECONDS>=MAX_SECONDS:
                    raise ValueError('Local transcription supports tracks up to six hours.')
                vtt.unlink(missing_ok=True)
                subprocess.run([exe,'-m',str(model),'-f',str(wav),'-l',language,'-ml','46','-sow','-t',str(threads),'-ng','-ovtt','-of',str(output)],creationflags=flags,check=True,timeout=1200,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
                if not vtt.exists() or vtt.stat().st_size>MAX_VTT:raise ValueError('No usable generated captions.')
                for block in shifted(vtt.read_text(encoding='utf-8-sig',errors='replace'),offset,min(CHUNK_SECONDS*1000,frames*1000//rate)):
                    length+=len(block.encode('utf8'))+2
                    if length>MAX_VTT-16:raise ValueError('Generated caption file exceeds 2 MB.')
                    blocks.append(block)
                if not more:break
            if len(blocks)==1:raise ValueError('No vocals or speech could be recognized.')
            value='\n\n'.join(blocks)+'\n'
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
