"""Bounded, progressive MP3 stream for authorized media. No local file cache."""
import subprocess, queue, threading, time, re


def stop(p):
    if p is None: return
    if p.poll() is None:
        p.terminate()
        try: p.wait(timeout=2)
        except subprocess.TimeoutExpired: p.kill(); p.wait(timeout=3)
    for f in (p.stdout,p.stderr,p.stdin):
        if f is not None:
            try: f.close()
            except OSError: pass


def chunks(source_cmd, ffmpeg, *, timeout=45):
    source=encoder=None
    done=threading.Event(); q=queue.Queue(maxsize=8); errors={"source":[],"encoder":[]}
    def read_errors(p,label):
        for line in p.stderr:
            msg=line.decode('utf8','replace').strip()
            if msg: errors[label].append(re.sub(r'https?://\S+','[URL redacted]',msg)[:250]); del errors[label][:-8]
    def put(x):
        while not done.is_set():
            try: q.put(x,timeout=.25); return
            except queue.Full: continue
    def read_audio():
        try:
            while not done.is_set():
                data=encoder.stdout.read1(4096)
                if not data: break
                put(data)
        finally: put(None)
    try:
        source=subprocess.Popen(source_cmd,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
        # Smaller demux probe and faster bounded initial delivery; no full-file download.
        encoder=subprocess.Popen([ffmpeg,'-nostdin','-hide_banner','-loglevel','error','-probesize','65536','-analyzeduration','500000','-i','pipe:0','-vn','-c:a','libmp3lame','-b:a','96k','-f','mp3','-write_xing','0','-flush_packets','1','pipe:1'],stdin=source.stdout,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
        source.stdout.close()
        readers=[]
        for p,label in ((source,"source"),(encoder,"encoder")):
            t=threading.Thread(target=read_errors,args=(p,label),daemon=True);t.start();readers.append(t)
        threading.Thread(target=read_audio,daemon=True).start()
        total=0
        while True:
            try: data=q.get(timeout=timeout)
            except queue.Empty: raise RuntimeError('Audio stream stalled.') from None
            if data is None: break
            total+=len(data); yield data
        rc=encoder.wait(timeout=5); sr=source.wait(timeout=5)
        for t in readers: t.join(timeout=1)
        if not total or rc or sr:
            raise RuntimeError(' '.join(errors["source"][-3:]+errors["encoder"][-3:]) or 'Source did not provide playable audio.')
    finally:
        done.set()
        stop(encoder); stop(source)


def native_chunks(source_cmd, *, timeout=45):
    """Pass supported original audio through without a transcoder, bounded in memory."""
    proc=subprocess.Popen(source_cmd,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
    q=queue.Queue(maxsize=8); done=threading.Event(); errors=[]
    def put(value):
        while not done.is_set():
            try: q.put(value,timeout=.25); return
            except queue.Full: continue
    def read_audio():
        try:
            while not done.is_set():
                data=proc.stdout.read1(8192)
                if not data: break
                put(data)
        finally: put(None)
    def read_errors():
        for line in proc.stderr:
            errors.append(re.sub(r'https?://\S+','[URL redacted]',line.decode('utf8','replace').strip())[:250]); del errors[:-8]
    reader=threading.Thread(target=read_audio,daemon=True); err=threading.Thread(target=read_errors,daemon=True)
    reader.start(); err.start(); total=0
    try:
        while True:
            try: data=q.get(timeout=timeout)
            except queue.Empty: raise RuntimeError('Audio stream stalled.') from None
            if data is None: break
            total+=len(data); yield data
        rc=proc.wait(timeout=5); err.join(timeout=1)
        if rc or not total: raise RuntimeError(' '.join(errors[-3:]) or 'Source did not provide playable audio.')
    finally:
        done.set(); stop(proc); reader.join(timeout=1); err.join(timeout=1)
