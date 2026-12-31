"""Bounded local analysis of an audio prefix, with one fixed gain for playback."""
import array, math, subprocess, sys, os, json
from pathlib import Path

def pcm_gain(samples, rate=8000):
    block=max(1,rate//4); energy=0.; active=0; peak=0.
    for start in range(0,len(samples),block):
        chunk=samples[start:start+block]
        if not chunk: continue
        peak=max(peak,max(abs(x)/32768 for x in chunk))
        e=sum((x/32768)**2 for x in chunk)/len(chunk)
        if e>.0001: energy+=e;active+=1
    return max(.25,min(2.,.14/math.sqrt(energy/active),.94/peak)) if active and peak else 1.

def rust_analyze(data):
    if os.environ.get('RELAY_RUST_ANALYSIS') != '1' or not 0 < len(data) <= 8*1024*1024:
        return None
    helper = os.environ.get('RELAY_RUST_AUDIO', '')
    if not helper or not Path(helper).is_absolute() or not Path(helper).is_file():
        return None
    try:
        result = subprocess.run([helper, 'analyze-prefix'], input=data, stdout=subprocess.PIPE,
                                stderr=subprocess.DEVNULL, timeout=2, check=True,
                                creationflags=getattr(subprocess, 'CREATE_NO_WINDOW', 0))
        if len(result.stdout) > 1024: return None
        gain = json.loads(result.stdout)['gain']
        if isinstance(gain,(int,float)) and not isinstance(gain,bool) and math.isfinite(gain) and .25 <= gain <= 2:
            return float(gain)
    except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError):
        pass
    return None

def analyze(ffmpeg, data):
    if data:
        gain = rust_analyze(data)
        if gain is not None: return gain
    if not ffmpeg or not data:return 1.
    try:
        # No nested network or file access from untrusted media. Cap decode time/output.
        proc=subprocess.run([ffmpeg,'-nostdin','-v','error','-protocol_whitelist','pipe','-threads','1','-filter_threads','1','-i','pipe:0','-map','0:a:0','-vn','-sn','-dn','-t','30','-ac','1','-ar','8000','-f','s16le','pipe:1'],input=data,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,timeout=2)
        raw=proc.stdout[:480000];pcm=array.array('h');pcm.frombytes(raw[:len(raw)//2*2])
        if sys.byteorder!='little':pcm.byteswap()
        return pcm_gain(pcm) if len(pcm)>=4000 else 1.
    except (OSError,ValueError,subprocess.TimeoutExpired):return 1.
