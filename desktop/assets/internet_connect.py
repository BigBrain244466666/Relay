"""Outbound transport to a user-selected HTTPS relay. Inner TLS remains PC-to-phone."""
import hashlib, json, os, re, secrets, socket, ssl, subprocess, sys, threading, time
from pathlib import Path
from urllib.parse import urlsplit
HOST=re.compile(r'(?=.{4,180}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z][a-z0-9-]{1,62}\Z')
def public_host(url):
    if not isinstance(url,str):raise ValueError("Invalid relay service URL")
    u=urlsplit(url.strip().lower()); h=u.hostname or ''
    if u.scheme!='https' or u.netloc!=h or u.path not in ('','/') or u.query or u.fragment or not HOST.fullmatch(h) or h.endswith(('.local','.localhost','.invalid','.internal','.test')): raise ValueError('Use the HTTPS URL of your deployed Relay Connect service (no path or port).')
    return h

class InternetConnect:
    def __init__(self,path,port=8766,test_endpoint=None):
        self.path=Path(path); self.port=port; self.lock=threading.RLock(); self.stop_event=threading.Event(); self.stop_event.set(); self.ws=None; self.state='Disabled'; self.active=False; self.worker=None; self.bridges=set(); self.slots=threading.BoundedSemaphore(8); self.test_endpoint=test_endpoint
        self.config={}
        try:self.config=json.loads(self.path.read_text())
        except (OSError,ValueError):pass
    def route(self):
        with self.lock:
            if not self.config.get('enabled') or not self.config.get('secret'):return ''
            rid=hashlib.sha256(self.config['secret'].encode()).hexdigest()[:48]
            return f'https://{rid}.{self.config["host"]}.relay.invalid:8766'
    def status(self):
        with self.lock:return {'url':('https://'+self.config['host']) if self.config.get('host') else '', 'enabled':bool(self.config.get('enabled')), 'connected':self.active, 'status':self.state}
    def save(self):
        tmp=self.path.with_suffix('.tmp'); tmp.write_text(json.dumps(self.config),encoding='utf-8'); os.chmod(tmp,0o600); tmp.replace(self.path)
    def configure(self,url,key):
        host=public_host(url)
        if not isinstance(key,str) or not 32<=len(key)<=256 or not re.fullmatch(r'[A-Za-z0-9_+/=.-]+',key):raise ValueError('Paste the RELAY_CONNECT_KEY from your hosting dashboard.')
        self.stop(); self.config={'host':host,'key':key,'secret':self.config.get('secret') if self.config.get('host')==host and self.config.get('secret') else secrets.token_hex(32),'enabled':True};self.save();self.start()
    def disable(self):
        self.stop();self.config['enabled']=False;self.save()
    def start(self):
        with self.lock:
            if not self.config.get('enabled') or self.worker and self.worker.is_alive():return
            self.stop_event=threading.Event();self.state='Connecting to relay service…';self.worker=threading.Thread(target=self.run,args=(dict(self.config),self.stop_event),daemon=True);self.worker.start()
    def stop(self):
        with self.lock:
            self.stop_event.set(); self.active=False;self.state='Disabled';ws=self.ws; bridges=list(self.bridges);worker=self.worker;self.worker=None
        if ws:
            try:ws.abort()
            except Exception:pass
        for s,w in bridges:
            try:s.shutdown(socket.SHUT_RDWR)
            except OSError:pass
            try:w.abort()
            except Exception:pass
    def headers(self,c):return ['Authorization: Bearer '+c['secret'],'X-Relay-Access: '+c['key']]
    def open(self,c,path):
        import websocket
        return websocket.create_connection((self.test_endpoint or 'wss://'+c['host'])+path,header=self.headers(c),timeout=15,enable_multithread=True,sslopt={'cert_reqs':ssl.CERT_REQUIRED,'check_hostname':True})
    def run(self,c,stop):
        try:import websocket
        except ImportError:
            try:
                if stop.is_set():return
                with self.lock:self.state='Installing built-in connection dependency…'
                subprocess.run([sys.executable,'-m','pip','install','--disable-pip-version-check','websocket-client==1.9.0'],check=True,timeout=120,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
                import websocket
            except Exception:
                if not stop.is_set():self.state='Connection dependency installation failed. Retry setup.'
                return
        rid=hashlib.sha256(c['secret'].encode()).hexdigest()[:48]; delay=2
        while not stop.is_set():
            ws=None
            try:
                ws=self.open(c,'/host/'+rid)
                with self.lock:
                    if stop.is_set():return
                    self.ws=ws
                if ws.recv()!='ready':raise OSError('Registration failed')
                with self.lock:
                    if stop.is_set():return
                    self.active=True;self.state='Internet relay connected';delay=2
                ws.settimeout(35);last=time.monotonic()
                while not stop.is_set():
                    try:msg=ws.recv()
                    except websocket.WebSocketTimeoutException:ws.send('ping');continue
                    if not msg:break
                    if msg=='pong':continue
                    if isinstance(msg,str) and re.fullmatch(r'[a-f0-9]{32}',msg) and self.slots.acquire(False):threading.Thread(target=self.bridge,args=(c,rid,msg,stop),daemon=True).start()
                    if time.monotonic()-last>30:ws.send('ping');last=time.monotonic()
            except Exception as e:
                if not stop.is_set():
                    with self.lock:self.state='Relay unavailable; retrying ('+type(e).__name__+')'
            finally:
                if ws:
                    try:ws.close(timeout=1)
                    except Exception:pass
                with self.lock:
                    if self.stop_event is stop:self.active=False;self.ws=None
            stop.wait(delay);delay=min(delay*2,30)
    def bridge(self,c,rid,ticket,stop):
        ws=s=None
        try:
            if stop.is_set():return
            s=socket.create_connection(('127.0.0.1',self.port),5);s.settimeout(None)
            ws=self.open(c,'/attach/'+rid+'/'+ticket)
            with self.lock:
                if stop.is_set():return
                self.bridges.add((s,ws))
            if ws.recv()!='ready':return
            ws.settimeout(None)
            def outgoing():
                try:
                    while not stop.is_set():
                        b=s.recv(32768)
                        if not b:break
                        ws.send_binary(b)
                except Exception:pass
                finally:
                    try:ws.close(timeout=1)
                    except Exception:pass
                    try:s.shutdown(socket.SHUT_RDWR)
                    except OSError:pass
            t=threading.Thread(target=outgoing,daemon=True);t.start()
            while not stop.is_set():
                b=ws.recv()
                if not isinstance(b,bytes):break
                s.sendall(b)
        except Exception:pass
        finally:
            with self.lock:self.bridges.discard((s,ws))
            if s:
                try:s.shutdown(socket.SHUT_RDWR)
                except OSError:pass
                s.close()
            if ws:
                try:ws.close(timeout=1)
                except Exception:pass
            self.slots.release()
