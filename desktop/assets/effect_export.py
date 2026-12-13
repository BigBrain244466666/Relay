"""Render an independent MP3 from user-supplied saved audio, never the original file."""
import math, subprocess
from pathlib import Path
import track_level

MAX_INPUT = 512 * 1024 * 1024
MAX_OUTPUT = 1024 * 1024 * 1024

def settings(value):
    if not isinstance(value, dict): raise ValueError('Invalid sound settings')
    def num(key, default, low, high):
        x=value.get(key,default)
        if isinstance(x,bool) or not isinstance(x,(float,int)) or not math.isfinite(x) or not low<=x<=high: raise ValueError('Invalid '+key)
        return float(x)
    mode=value.get('speedMode','auto')
    if mode not in ('auto','smooth','original'): raise ValueError('Invalid speed mode')
    normalize=value.get('normalize',True)
    if not isinstance(normalize,bool): raise ValueError('Invalid normalization setting')
    return dict(rate=num('rate',1,.5,2),reverb=num('reverb',0,0,1),volume=num('volume',.85,0,2),speedMode=mode,normalize=normalize)

def graph(value, gain=1):
    s=settings(value); rate=s['rate']; wet=s['reverb']; smooth=s['speedMode']=='smooth' or s['speedMode']=='auto' and rate<1
    speed=f'asetrate={round(48000*rate)},aresample=48000' if smooth else f'atempo={rate:.6f}'
    chain=f'[0:a:0]aresample=48000,aformat=channel_layouts=stereo,{speed},volume={gain if s["normalize"] else 1:.6f}'
    if wet:
        # One dry branch and five filtered reflections; no random noise or feedback.
        chain+=',asplit=2[dry][echo];[dry]volume='+f'{1-.36*wet:.6f}'+'[d];[echo]lowpass=f=3400,asplit=5'+''.join(f'[e{i}]' for i in range(5))+';'
        for i,(delay,amp) in enumerate(((76,.27),(143,.18),(219,.12),(337,.08),(491,.05))):
            chain+=f'[e{i}]adelay={delay}|{delay+5},volume={.6*wet*amp:.6f}[r{i}];'
        chain+='[d]'+''.join(f'[r{i}]' for i in range(5))+'amix=inputs=6:duration=longest:normalize=0:dropout_transition=0'
    return chain+f',volume={s["volume"]:.6f},alimiter=limit=0.95:level=0:latency=1[out]'

def render(ffmpeg, source, output, value):
    s=settings(value)
    if not ffmpeg: raise RuntimeError('FFmpeg is unavailable')
    with Path(source).open('rb') as f: gain=track_level.analyze(ffmpeg,f.read(8*1024*1024)) if s['normalize'] else 1
    # Only local, explicitly provided audio; no remote protocols or shell expansion.
    cmd=[ffmpeg,'-nostdin','-v','error','-protocol_whitelist','file,pipe','-format_whitelist','mp3,mov,mp4,m4a,3gp,3g2,mj2,matroska,webm,ogg,wav,flac,aac','-i',str(source),'-filter_complex',graph(s,gain),'-map','[out]','-vn','-sn','-dn','-map_metadata','-1','-c:a','libmp3lame','-q:a','2','-fs',str(MAX_OUTPUT),'-y',str(output)]
    try: subprocess.run(cmd,check=True,stdout=subprocess.DEVNULL,stderr=subprocess.PIPE,timeout=1800)
    except (subprocess.CalledProcessError,subprocess.TimeoutExpired) as e: raise RuntimeError('Could not render adjusted audio') from e
    size=Path(output).stat().st_size
    if not 0<size<MAX_OUTPUT-1024*1024: raise RuntimeError('Adjusted audio is empty or exceeds the export limit')
