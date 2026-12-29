"""Optional, isolated CPU separation for user-selected local files. No audio uploads."""
from pathlib import Path
import os, shutil, subprocess, sys, tempfile, threading, uuid, math

_SLOT=threading.Lock()
_work=None
_stage=''
def progress():
    work=_work
    if work is not None:
        try:
            step,total=map(int,(work/'chunks.txt').read_text().strip().split())
            return {'stage':'Separating','chunks':step,'percent':min(98,round(step*98/total)) if total>0 else None}
        except (OSError,ValueError):pass
    return {'stage':_stage,'percent':99 if _stage=='Encoding FLAC' else None}

def executable(root):
    return Path(root)/'stem-engine'/('Scripts/python.exe' if os.name=='nt' else 'bin/python')
def available(root):
    return executable(root).is_file() and (Path(root)/'stem-engine'/'ready').is_file()
def run(args,env):
    import re
    cmd=list(map(str,args))
    phase=env.get('RELAY_PHASE') or ('Demucs inference' if '--worker' in cmd else 'FLAC export')
    # Keep only a short diagnostic. Never include the command or complete user paths.
    with tempfile.TemporaryFile() as log:
        try:
            proc=subprocess.run(cmd,env=env,stdin=subprocess.DEVNULL,stdout=log,stderr=subprocess.STDOUT,
                                timeout=14400 if '--worker' in cmd else 1800,
                                creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
        except subprocess.TimeoutExpired:raise ValueError(f'{phase} timed out. Check connectivity and retry.')
        except OSError as exc:raise ValueError(f'{phase} could not start ({exc.errno}): {exc.strerror}')
        log.seek(max(0,log.tell()-12000))
        text=log.read().decode('utf8','replace').strip()
        if proc.returncode:
            lines=[s.strip() for s in text.splitlines() if s.strip() and not s.startswith('[notice]')]
            relevant=[s for s in lines if any(k in s.lower() for k in ('error','exception','failed','denied','could not','no matching','not supported','dll','timeout'))]
            detail=' • '.join((relevant or lines)[-3:]) or 'No diagnostic output'
            detail=re.sub(r'https?://[^\s]+','[download]',detail.replace(str(Path.home()),'~'))[-540:]
            tip=' Install the Microsoft Visual C++ x64 runtime and retry.' if 'dll' in detail.lower() and os.name=='nt' else ''
            raise ValueError(f'{phase} failed (exit {proc.returncode}). {detail}{tip}')
        return text

def setup(root,env):
    base=Path(root)/'stem-engine'
    py=executable(root)
    def step(stage,*cmd):
        return run(cmd,dict(env,RELAY_PHASE=stage))
    # Use an isolated interpreter when the host is too new for the model wheels.
    host=getattr(sys,'_base_executable',sys.executable)
    if not (3,10)<=sys.version_info[:2]<=(3,12) or sys.maxsize<2**32:
        tools=base.parent/'stem-tools'
        step('Python helper installation',sys.executable,'-m','pip','install','--target',tools,
             '--upgrade','--only-binary=:all:','--retries','4','uv>=0.6,<1')
        uv=next(tools.rglob('uv.exe' if os.name=='nt' else 'uv'),None)
        if not uv or not uv.is_file():
            uv=next((v for v in tools.rglob('uv') if v.is_file()),None)
        if not uv:raise ValueError('The Python helper installed without an executable.')
        env['UV_PYTHON_INSTALL_DIR']=str(base.parent/'stem-python')
        step('Private Python 3.11 download',uv,'python','install','3.11','--no-bin')
        host=step('Locating private Python',uv,'python','find','--managed-python','3.11').splitlines()[-1]
    if os.name=='nt':
        # A 64-bit PyTorch wheel loads the Microsoft runtime before any model is opened.
        import ctypes
        try:
            for dll in ('msvcp140.dll','vcruntime140_1.dll'):
                ctypes.WinDLL(str(Path(os.environ['SystemRoot'])/'System32'/dll))
        except OSError:
            winget=shutil.which('winget.exe')
            if not winget:raise ValueError('Microsoft Visual C++ x64 runtime is missing. Install it from https://aka.ms/vs/17/release/vc_redist.x64.exe and retry.')
            step('Microsoft Visual C++ x64 runtime',winget,'install','--id','Microsoft.VCRedist.2015+.x64','--exact','--source','winget','--accept-source-agreements','--accept-package-agreements')
    step('Creating the isolated environment',host,'-I','-m','venv','--clear',base)
    pip=[py,'-I','-m','pip','install','--disable-pip-version-check','--no-cache-dir','--retries','4','--timeout','90']
    step('Installing build tools',*pip,'--upgrade','pip','setuptools<81','wheel')
    cpu=[] if sys.platform=='darwin' else ['--index-url','https://download.pytorch.org/whl/cpu']
    try:
        step('Installing PyTorch CPU',*pip,'torch==2.8.0','torchaudio==2.8.0',*cpu)
    except ValueError as first:
        try:
            version='2.2.2' if sys.platform=='darwin' and os.uname().machine=='x86_64' else '2.7.1'
            step('Installing compatible PyTorch CPU',*pip,'torch=='+version,'torchaudio=='+version,*cpu)
        except ValueError as second:raise ValueError(str(first)+' • '+str(second))
    step('Installing Demucs and audio dependencies',*pip,'--no-build-isolation','numpy<2',
         'soundfile','imageio-ffmpeg','demucs==4.0.1')
    step('Checking dependency versions',py,'-I','-m','pip','check')
    step('Loading Demucs',py,'-I','-c','import torch, torchaudio, numpy, soundfile; from demucs.pretrained import get_model; from demucs.apply import apply_model')
    (base/'ready').touch()

def separate_windows(reader,files,estimate,window=90*44100,context=3*44100,blend=22050):
    """Feed a single loaded model, retain stereo, blend adjacent estimates at the same samples."""
    import numpy as np
    peak=0.
    def block(frames):
        data=reader.read(frames*8)
        if len(data)%8:raise ValueError('Incomplete PCM frame.')
        return np.frombuffer(data,dtype='<f4').reshape(-1,2)
    def write(pair):
        nonlocal peak
        if pair.shape[1]:
            if not np.isfinite(pair).all():raise ValueError('Invalid model output.')
            peak=max(peak,float(np.max(np.abs(pair))))
            for handle,channel in zip(files,pair):handle.write(channel.astype('<f4',copy=False).tobytes())
    audio=block(window+context+blend)
    if not len(audio):raise ValueError('No decodable audio.')
    pre=0;tail=None
    while True:
        predicted=estimate(audio)
        if predicted.shape!=(2,len(audio),2):raise ValueError('Unexpected stem length.')
        current=predicted[:,pre:]
        if tail is not None:
            n=tail.shape[1]
            fade=np.linspace(0,1,n,dtype=np.float32)[None,:,None]
            current[:,:n]=tail*(1-fade)+current[:,:n]*fade
        if len(audio)<=pre+window+blend:
            write(current)
            return peak
        write(current[:,:window])
        tail=current[:,window:window+blend].copy()
        del current,predicted
        audio=np.concatenate((audio[pre+window-context:],block(window)))
        pre=context

def worker(ffmpeg,model_name,work):
    import torch
    from demucs.apply import apply_model
    from demucs.pretrained import get_model
    overlap=.2 if os.getenv("RELAY_FAST_SPLIT")=="1" else .5
    model=get_model(model_name).cpu().eval()
    # Count actual completed forward passes. Some inputs have no duration metadata.
    import re
    total=0
    try:
        raw=subprocess.run([ffmpeg,'-hide_banner','-protocol_whitelist','file,pipe','-i',str(work/'input.audio')],
            stdout=subprocess.DEVNULL,stderr=subprocess.PIPE,timeout=8,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
        match=re.search(rb'Duration: (\d+):(\d+):([0-9.]+)',raw.stderr)
        if match:
            h,m,s=map(float,match.groups());seconds=h*3600+m*60+s
            seconds+=max(0,math.ceil(seconds/90)-1)*6.5
            total=sum(math.ceil(seconds/(float(net.segment)*(1-overlap))) for net in getattr(model,'models',[model]))
    except (ValueError,OSError,subprocess.TimeoutExpired,ZeroDivisionError):pass
    chunks=0
    def report(net,inputs,output):
        nonlocal chunks
        chunks+=1
        try:(work/'chunks.txt').write_text(f'{chunks} {total}')
        except OSError:pass
    for net in getattr(model,'models',[model]):net.register_forward_hook(report)
    assert model.samplerate==44100 and model.audio_channels==2
    vocal=model.sources.index('vocals')
    @torch.inference_mode()
    def estimate(samples):
        signal=torch.tensor(samples.T,dtype=torch.float32)
        reference=signal.mean(0)
        scale=reference.std(unbiased=False).clamp_min(1e-6)
        offset=reference.mean()
        parts=apply_model(model,((signal-offset)/scale)[None],device='cpu',shifts=1,
                          split=True,overlap=overlap,progress=False,num_workers=0)[0]
        parts.mul_(scale).add_(offset)
        music=sum(parts[i] for i in range(len(parts)) if i!=vocal)
        return torch.stack((parts[vocal],music)).transpose(1,2).contiguous().numpy()
    cmd=[ffmpeg,'-nostdin','-v','error','-protocol_whitelist','file,pipe','-i',str(work/'input.audio'),
         '-vn','-ar','44100','-ac','2','-f','f32le','pipe:1']
    with (work/'vocals.raw').open('wb') as voice,(work/'no_vocals.raw').open('wb') as music:
        with subprocess.Popen(cmd,stdout=subprocess.PIPE,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0)) as decoder:
            try:
                peak=separate_windows(decoder.stdout,(voice,music),estimate)
                if decoder.wait():raise ValueError('Could not decode audio.')
            finally:
                if decoder.poll() is None:decoder.kill()
    (work/'peak.txt').write_text(str(peak))

def export(root,source,folder,ffmpeg,fine,install=False,fast=False):
    global _stage,_work
    if not _SLOT.acquire(False):raise ValueError('Another separation is running.')
    try:
        _stage='Preparing audio'
        env=os.environ.copy()
        env.update(OMP_NUM_THREADS='2',MKL_NUM_THREADS='2',PYTHONNOUSERSITE='1')
        for k in ('PYTHONHOME','PYTHONPATH','VIRTUAL_ENV','__PYVENV_LAUNCHER__','PIP_USER','PIP_TARGET'):
            env.pop(k,None)
        python=executable(root)
        if not available(root) or install:
            if not install:raise ValueError('Set up the separation engine first.')
            if shutil.disk_usage(root).free<4*1024**3:raise ValueError('Allow 4 GB free for the separation engine.')
            (Path(root)/'stem-engine'/'ready').unlink(missing_ok=True)
            _stage='Installing separation tools'
            setup(root,env)
        if not ffmpeg:
            ffmpeg=run([python,'-I','-c','import imageio_ffmpeg;print(imageio_ffmpeg.get_ffmpeg_exe())'],dict(env,RELAY_PHASE='Locating FFmpeg')).splitlines()[-1]
        env['PATH']=str(Path(ffmpeg).parent)+os.pathsep+env.get('PATH','')
        env['RELAY_FAST_SPLIT']='1' if fast else '0'
        model='htdemucs_ft' if fine and not fast else 'htdemucs'
        with tempfile.TemporaryDirectory(dir=folder,prefix='.relay-stage-') as tmp:
            work=Path(tmp);raw=work/'input.audio'
            with raw.open('xb') as dest:shutil.copyfileobj(source,dest,1024*1024)
            output=work/'pair';output.mkdir()
            names={'vocals':'Vocals','no_vocals':'Instrumental'}
            _stage='Loading model';_work=work
            run([python,'-I',Path(__file__).resolve(),'--worker',ffmpeg,model,work],env)
            _work=None;_stage='Encoding FLAC'
            peak=float((work/'peak.txt').read_text())
            if not math.isfinite(peak):raise ValueError('Invalid stem data.')
            # A single trim for both stems avoids both clipping and intermittent gain changes.
            gain=min(1.,.985/max(.000001,peak))
            expected=(work/'vocals.raw').stat().st_size
            for name,label in names.items():
                part=work/(name+'.raw')
                if not expected or expected%8 or part.stat().st_size!=expected:raise ValueError('Stem length mismatch.')
                run([ffmpeg,'-nostdin','-y','-f','f32le','-ar','44100','-ac',2,'-i',part,
                    '-af','volume=%.10f'%gain,'-sample_fmt','s32','-c:a','flac',output/(label+'.flac')],env)
            final=folder/('Relay stems '+uuid.uuid4().hex[:8]);output.rename(final)
            return 'Saved Vocals.flac and Instrumental.flac in '+final.name+'. Import either into Relay to play or sync.'
    except OSError as exc:
        raise ValueError(f'Separation file operation failed ({exc.errno}): {exc.strerror}')
    finally:
        _work=None;_stage='';_SLOT.release()

if __name__=='__main__' and len(sys.argv)==5 and sys.argv[1]=='--worker':
    worker(sys.argv[2],sys.argv[3],Path(sys.argv[4]))
