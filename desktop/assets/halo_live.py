"""Opt-in Alpha 2.5 native Halo subprocess. No HTTP listeners or music data."""
import math, os, pathlib, queue, struct, subprocess, threading, time

VALUES=390
PACKET=struct.Struct('<I390f')

def encode_frame(seq, values):
    if type(seq) is not int or not 0<seq<=0xffffffff or not isinstance(values,list) or len(values)!=VALUES:
        raise ValueError('Invalid contour frame size or sequence')
    for i,v in enumerate(values):
        limit=2 if i<384 or i>=387 else 255
        if type(v) not in (int,float) or not math.isfinite(v) or not 0<=v<=limit:
            raise ValueError('Invalid contour value')
    return PACKET.pack(seq,*values)

class Session:
    def __init__(self, token, argv):
        self.token=token
        self.p=subprocess.Popen(argv,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,
                                bufsize=0,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
        self.queue=queue.Queue(maxsize=1)
        self.done=threading.Event()
        self.ack=0; self.seq=0; self.dropped=0; self.sent=0
        self.last_push=time.monotonic()
        self.thread=threading.Thread(target=self._write,daemon=True,name='relay-halo-writer')
        self.reader=threading.Thread(target=self._read,daemon=True,name='relay-halo-reader')
        self.thread.start(); self.reader.start()
    def _write(self):
        try:
            while not self.done.is_set():
                try: data=self.queue.get(timeout=.2)
                except queue.Empty:
                    if time.monotonic()-self.last_push>10: break
                    continue
                while data and not self.done.is_set():
                    n=self.p.stdin.write(data)
                    if not n: raise BrokenPipeError()
                    data=data[n:]
        except (OSError,ValueError): pass
        finally:
            self.done.set()
            try:self.p.stdin.close()
            except (OSError,ValueError):pass
    def _read(self):
        try:
            while not self.done.is_set():
                line=self.p.stdout.readline(64)
                if not line:break
                if line.startswith(b'FRAME '):
                    try:
                        n=int(line[6:])
                        if self.ack<n<=self.seq:self.ack=n
                    except ValueError:pass
        except (OSError,ValueError):pass
        finally:self.done.set()
    def push(self,seq,values):
        if self.done.is_set() or self.p.poll() is not None: return {'ok':False,'error':'Native renderer closed'}
        if type(seq) is not int or seq<=self.seq: return {'ok':False,'error':'Out of order frame'}
        data=encode_frame(seq,values)
        self.seq=seq
        self.last_push=time.monotonic()
        try:self.queue.put_nowait(data)
        except queue.Full:
            try:self.queue.get_nowait();self.dropped+=1
            except queue.Empty:pass
            self.queue.put_nowait(data)
        self.sent+=1
        return {'ok':True,'ack':self.ack,'dropped':self.dropped,'accepted':self.sent,'pid':self.p.pid}
    def stop(self):
        self.done.set()
        try:
            if self.p.poll() is None:self.p.kill()
            self.p.wait(timeout=1)
        except (OSError,subprocess.TimeoutExpired):pass
        self.thread.join(timeout=.25);self.reader.join(timeout=.25)
        for stream in (self.p.stdin,self.p.stdout):
            try:stream.close()
            except (OSError,ValueError):pass

_lock=threading.Lock()
_active=None

def command(action,token='',seq=0,values=None):
    global _active
    # Only the Alpha 2.5 launcher supplies the absolute sibling executable path.
    exe=os.environ.get('RELAY_HALO_LIVE_EXE','')
    if not isinstance(token,str) or not 1<=len(token)<=64:return {'ok':False,'error':'Invalid session'}
    try:
        with _lock:
            if action=='start':
                if _active is not None:_active.stop();_active=None
                if not exe or not pathlib.Path(exe).is_file():return {'ok':False,'error':'Native live renderer not installed alongside Relay'}
                _active=Session(token,[exe,'--live'])
                return {'ok':True,'pid':_active.p.pid}
            if _active is None or _active.token!=token:return {'ok':False,'error':'No matching native session'}
            if action=='frame':return _active.push(seq,values)
            if action=='stop':
                _active.stop();_active=None;return {'ok':True}
            return {'ok':False,'error':'Unknown native renderer action'}
    except (OSError,ValueError,OverflowError) as e:return {'ok':False,'error':str(e)}

def shutdown():
    global _active
    with _lock:
        if _active is not None:_active.stop();_active=None
