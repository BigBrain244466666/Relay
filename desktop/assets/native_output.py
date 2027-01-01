"""Bounded native-output experiment. Only catalogue IDs cross the WebView bridge."""
import json, math, os, pathlib, queue, subprocess, threading, base64, struct

def compact_spectrum(value):
    q=value.get("spectrum")
    if isinstance(q,dict):
        bins=q.get("db10")
        if isinstance(bins,list) and len(bins)==1024 and all(type(x) is int and -32768<=x<=32767 for x in bins):
            q=dict(q);q["db10_le"]=base64.b64encode(struct.pack("<1024h",*bins)).decode("ascii");del q["db10"];value=dict(value,spectrum=q)
    return value
class NativeSession:
    def __init__(self, command=None):
        self.command=command
        self.lock=threading.RLock()
        self.proc=None
        self.responses=None
    def diagnostics(self):
        raw=os.environ.get('RELAY_RUST_AUDIO','')
        launcher=os.environ.get('RELAY_LAUNCHER_EXE','')
        p=pathlib.Path(raw)
        enabled=os.environ.get('RELAY_MIGRATION_ALPHA')=='1'
        exists=bool(raw and p.is_absolute() and p.is_file())
        reason=None if enabled and exists else 'Migration mode not enabled' if not enabled else 'RELAY_RUST_AUDIO not configured' if not raw else 'Helper path not absolute' if not p.is_absolute() else 'Helper executable missing'
        return {'ok':True,'available':enabled and exists,'reason':reason,'helper_path':raw,'launcher_path':launcher,'helper_exists':exists,'migration_enabled':enabled,'host_pid':os.getpid(),'benchmark_isolated':bool(os.environ.get('RELAY_AUTO_DIR'))}
    def available(self):
        return self.diagnostics()['available']
    def _close(self):
        p=self.proc
        if not p:return
        try:
            try:p.stdin.close()
            except OSError:pass
            try:p.wait(timeout=3)
            except subprocess.TimeoutExpired:p.kill();p.wait(timeout=3)
        finally:
            if p.poll() is not None:
                self.proc=None
                p.stdout.close()
                if p.stderr:p.stderr.close()
    def stop(self):
        with self.lock:
            self._close()
            return {'ok':True}
    def _reader(self,p,q):
        try:
            while True:
                raw=p.stdout.readline(16385)
                if not raw or len(raw)>16384 or not raw.endswith(b'\n'):break
                q.put_nowait(json.loads(raw))
        except (OSError,ValueError,queue.Full):pass
        finally:
            try:q.put_nowait({'ok':False,'error':'Native helper closed'})
            except queue.Full:pass
    def _read(self,timeout):
        try:value=self.responses.get(timeout=timeout)
        except queue.Empty:raise RuntimeError('Native helper response timed out') from None
        if not isinstance(value,dict) or value.get('ok') is not True:raise RuntimeError(str(value.get('error','Native playback failed'))[:200] if isinstance(value,dict) else 'Invalid native response')
        if value.get('error'):raise RuntimeError(str(value['error'])[:200])
        if self.proc:value["helper_pid"]=self.proc.pid
        return value
    def _stderr(self,p,tail):
        try:
            while True:
                b=p.stderr.read(512)
                if not b:break
                tail.extend(b)
                if len(tail)>2048:del tail[:-2048]
        except (OSError,ValueError):pass
    def _fail(self,exc):
        p=self.proc
        self._close()
        tail=bytes(getattr(self,'stderr_tail',b'')).decode('utf8','replace').strip()
        code=p.poll() if p else None
        return RuntimeError(f'{exc} (helper exit={code})'+(': '+tail[-1000:] if tail else ''))
    def start_file(self,path,offset):
        with self.lock:
            self._close()
            cmd=self.command or [os.environ['RELAY_RUST_AUDIO'],'session']
            try:
                self.responses=queue.Queue(2)
                env=os.environ.copy()
                if env.get('RELAY_MUSIC_DIR'):env['RELAY_NATIVE_CACHE_DB']=str(pathlib.Path(env['RELAY_MUSIC_DIR'])/'native-metadata-cache.sqlite')
                self.proc=subprocess.Popen([*cmd,str(path),str(offset)],env=env,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
                self.stderr_tail=bytearray()
                threading.Thread(target=self._stderr,args=(self.proc,self.stderr_tail),daemon=True).start()
                threading.Thread(target=self._reader,args=(self.proc,self.responses),daemon=True).start()
                return self._read(18)
            except Exception as exc:
                raise self._fail(exc) from exc
    def request(self,action,value=None):
        if action not in ('status','spectrum','pause','resume','seek','volume','stop','dsp','speed','open','prefetch','metadata'):raise ValueError('Invalid action')
        if action=='stop':return self.stop()
        if action in ('seek','volume') and (type(value) not in (int,float) or not math.isfinite(value) or value<0 or value>(.2 if action=='volume' else 1e9)):raise ValueError('Invalid value')
        if action=='speed' and (type(value) not in (int,float) or not math.isfinite(value) or not .5<=value<=2):raise ValueError('Invalid speed')
        if action=='dsp':
            limits={'gain':2,'bass':2,'treble':2,'width':2,'reverb':1}
            if not isinstance(value,dict) or set(value)!=set(limits) or any(type(value[k]) not in (int,float) or not math.isfinite(value[k]) or not 0<=value[k]<=v for k,v in limits.items()):raise ValueError('Invalid DSP')
        with self.lock:
            if not self.proc:raise RuntimeError('No native session')
            try:
                self.proc.stdin.write((json.dumps({'action':action,'value':value})+'\n').encode('utf8'));self.proc.stdin.flush()
                return self._read(18 if action in ('seek','open','metadata','speed') else 3)
            except Exception as exc:
                raise self._fail(exc) from exc
    def start(self,ident,local,offset,operation="start"):
        if not self.available():raise RuntimeError(self.diagnostics()['reason'])
        if not isinstance(ident,str) or not 0<len(ident)<=8192 or type(local) is not bool or type(offset) not in (int,float) or not math.isfinite(offset) or not 0<=offset<=1e9:raise ValueError('Invalid track request')
        if os.environ.get('RELAY_AUTO_DIR') and (ident!='relay-auto-test-v1' or local):raise ValueError('Benchmark fixture only')
        from local_music import CATALOG
        from disk_library import LIBRARY
        f,_,_=(CATALOG if local else LIBRARY).open(ident)
        # The only path comes from the validated catalogue, never a web argument.
        with f:
            path=pathlib.Path(f.name).resolve(strict=True)
            if operation=='prefetch':return self.request('prefetch',str(path))
            if operation=='open':return self.request('open',{'path':str(path),'position':offset})
            return self.start_file(path,offset)
SESSION=NativeSession()

def bridge_command(action,value=None,session=None):
    """Single allowlisted WebView bridge; never accepts a filesystem path."""
    session=SESSION if session is None else session
    try:
        if action=='available':return session.diagnostics()
        if action=='stop':return session.stop()  # even if helper discovery now fails
        if action in ('start','open','prefetch'):
            if not isinstance(value,dict) or set(value)!={'id','local','position'}:
                raise ValueError('Invalid catalogue request')
            return session.start(value['id'],value['local'],value['position'],action)
        if action not in ('status','spectrum','pause','resume','seek','volume','dsp','speed','metadata'):
            raise ValueError('Invalid native action')
        result=session.request(action,value)
        return compact_spectrum(result) if action=="spectrum" else result
    except Exception as exc:
        # Report a confirmed stopped session, not merely an exception; browser must
        # not resume if termination could not be established.
        return {'ok':False,'error':str(exc)[:1500] or type(exc).__name__,'action':str(action)[:40],
                'session_alive':session.proc is not None,'diagnostics':session.diagnostics()}

