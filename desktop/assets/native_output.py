"""Bounded native-output experiment. Only catalogue IDs cross the WebView bridge."""
import json, math, os, pathlib, queue, subprocess, threading
class NativeSession:
    def __init__(self, command=None):
        self.command=command
        self.lock=threading.RLock()
        self.proc=None
        self.responses=None
    def available(self):
        p=pathlib.Path(os.environ.get('RELAY_RUST_AUDIO',''))
        return os.environ.get('RELAY_MIGRATION_ALPHA')=='1' and not os.environ.get('RELAY_AUTO_DIR') and p.is_absolute() and p.is_file()
    def _close(self):
        p=self.proc
        self.proc=None
        if not p:return
        try:
            p.stdin.close()
            try:p.wait(timeout=3)
            except subprocess.TimeoutExpired:p.kill();p.wait(timeout=3)
        finally:
            p.stdout.close()
    def stop(self):
        with self.lock:
            self._close()
            return {'ok':True}
    def _reader(self,p,q):
        try:
            while True:
                raw=p.stdout.readline(8193)
                if not raw or len(raw)>8192 or not raw.endswith(b'\n'):break
                q.put_nowait(json.loads(raw))
        except (OSError,ValueError,queue.Full):pass
        finally:
            try:q.put_nowait({'ok':False,'error':'Native helper closed'})
            except queue.Full:pass
    def _read(self,timeout):
        value=self.responses.get(timeout=timeout)
        if not isinstance(value,dict) or value.get('ok') is not True:raise RuntimeError(str(value.get('error','Native playback failed'))[:200] if isinstance(value,dict) else 'Invalid native response')
        if value.get('error'):raise RuntimeError(str(value['error'])[:200])
        return value
    def start_file(self,path,offset):
        with self.lock:
            self._close()
            cmd=self.command or [os.environ['RELAY_RUST_AUDIO'],'session']
            try:
                self.responses=queue.Queue(2)
                self.proc=subprocess.Popen([*cmd,str(path),str(offset)],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
                threading.Thread(target=self._reader,args=(self.proc,self.responses),daemon=True).start()
                return self._read(18)
            except Exception:
                self._close()
                raise
    def request(self,action,value=None):
        if action not in ('status','pause','resume','seek','volume','stop'):raise ValueError('Invalid action')
        if action=='stop':return self.stop()
        if action in ('seek','volume') and (type(value) not in (int,float) or not math.isfinite(value) or value<0 or value>(.2 if action=='volume' else 1e9)):raise ValueError('Invalid value')
        with self.lock:
            if not self.proc:raise RuntimeError('No native session')
            try:
                self.proc.stdin.write((json.dumps({'action':action,'value':value})+'\n').encode('utf8'));self.proc.stdin.flush()
                return self._read(18 if action=='seek' else 3)
            except Exception:
                self._close()
                raise
    def start(self,ident,local,offset):
        if not self.available():raise RuntimeError('Native output unavailable')
        if not isinstance(ident,str) or not 0<len(ident)<=8192 or type(local) is not bool or type(offset) not in (int,float) or not math.isfinite(offset) or not 0<=offset<=1e9:raise ValueError('Invalid track request')
        from local_music import CATALOG
        from disk_library import LIBRARY
        f,_,_=(CATALOG if local else LIBRARY).open(ident)
        # The only path comes from the validated catalogue, never a web argument.
        with f:return self.start_file(pathlib.Path(f.name).resolve(strict=True),offset)
SESSION=NativeSession()
