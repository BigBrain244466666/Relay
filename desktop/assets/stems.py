"""Optional, isolated CPU separation for user-selected local files. No audio uploads."""
from pathlib import Path
import os, shutil, subprocess, sys, tempfile, threading, uuid, math

_SLOT=threading.Lock()
def executable(root):
    return Path(root)/'stem-engine'/('Scripts/python.exe' if os.name=='nt' else 'bin/python')
def available(root):
    return executable(root).is_file() and (Path(root)/'stem-engine'/'ready').is_file()
def run(args,env):
    subprocess.run(list(map(str,args)),check=True,env=env,stdin=subprocess.DEVNULL,
                   stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,timeout=14400,
                   creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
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
    model=get_model(model_name).cpu().eval()
    assert model.samplerate==44100 and model.audio_channels==2
    vocal=model.sources.index('vocals')
    @torch.inference_mode()
    def estimate(samples):
        signal=torch.tensor(samples.T,dtype=torch.float32)
        reference=signal.mean(0)
        scale=reference.std(unbiased=False).clamp_min(1e-6)
        offset=reference.mean()
        parts=apply_model(model,((signal-offset)/scale)[None],device='cpu',shifts=1,
                          split=True,overlap=.5,progress=False,num_workers=0)[0]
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

def export(root,source,folder,ffmpeg,fine,install=False):
    if not _SLOT.acquire(False):raise ValueError('Another separation is running.')
    try:
        env=os.environ.copy()
        env.update(OMP_NUM_THREADS='2',MKL_NUM_THREADS='2',PYTHONNOUSERSITE='1')
        if not ffmpeg:raise ValueError('Install FFmpeg to export stems.')
        env['PATH']=str(Path(ffmpeg).parent)+os.pathsep+env.get('PATH','')
        python=executable(root)
        if not available(root):
            if not install:raise ValueError('Set up the separation engine first.')
            if shutil.disk_usage(root).free<4*1024**3:raise ValueError('Allow 4 GB free for the separation engine.')
            base=Path(root)/'stem-engine'
            try:
                run([sys.executable,'-m','venv',base],env)
                pip=[python,'-m','pip','install','--no-cache-dir','--disable-pip-version-check']
                run(pip+['torch==2.8.0','torchaudio==2.8.0']+(['--index-url','https://download.pytorch.org/whl/cpu'] if sys.platform!='darwin' else []),env)
                run(pip+['demucs==4.0.1','soundfile','numpy>=2.1,<2.4' if sys.version_info>=(3,13) else 'numpy<2'],env)
                run([python,'-I','-c','from demucs.pretrained import get_model; from demucs.apply import apply_model'],env)
                (base/'ready').touch()
            except (OSError,subprocess.SubprocessError):
                raise ValueError('Demucs setup failed. Check the connection, disk space and Python compatibility (3.10–3.13).')
        model='htdemucs_ft' if fine else 'htdemucs'
        with tempfile.TemporaryDirectory(dir=folder,prefix='.relay-stage-') as tmp:
            work=Path(tmp);raw=work/'input.audio'
            with raw.open('xb') as dest:shutil.copyfileobj(source,dest,1024*1024)
            output=work/'pair';output.mkdir()
            names={'vocals':'Vocals','no_vocals':'Instrumental'}
            run([python,'-I',Path(__file__).resolve(),'--worker',ffmpeg,model,work],env)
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
    except subprocess.SubprocessError:
        raise ValueError('Separation failed. Check model download access, available memory and disk space.')
    finally:_SLOT.release()

if __name__=='__main__' and len(sys.argv)==5 and sys.argv[1]=='--worker':
    worker(sys.argv[2],sys.argv[3],Path(sys.argv[4]))
