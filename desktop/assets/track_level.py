"""Bounded local analysis of an audio prefix, with one fixed gain for playback."""
import array, math, subprocess, sys

def pcm_gain(samples, rate=8000):
    block=max(1,rate//4); energy=0.; active=0; peak=0.
    for start in range(0,len(samples),block):
        chunk=samples[start:start+block]
        if not chunk: continue
        peak=max(peak,max(abs(x)/32768 for x in chunk))
        e=sum((x/32768)**2 for x in chunk)/len(chunk)
        if e>.0001: energy+=e;active+=1
    return max(.25,min(2.,.14/math.sqrt(energy/active),.94/peak)) if active and peak else 1.

def analyze(ffmpeg, data):
    if not ffmpeg or not data:return 1.
    try:
        # No nested network or file access from untrusted media. Cap decode time/output.
        proc=subprocess.run([ffmpeg,'-nostdin','-v','error','-protocol_whitelist','pipe','-threads','1','-filter_threads','1','-i','pipe:0','-map','0:a:0','-vn','-sn','-dn','-t','30','-ac','1','-ar','8000','-f','s16le','pipe:1'],input=data,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,timeout=2)
        raw=proc.stdout[:480000];pcm=array.array('h');pcm.frombytes(raw[:len(raw)//2*2])
        if sys.byteorder!='little':pcm.byteswap()
        return pcm_gain(pcm) if len(pcm)>=4000 else 1.
    except (OSError,ValueError,subprocess.TimeoutExpired):return 1.
