"""Private device pairing and bounded, metadata-only library replication."""
import hashlib, ipaddress, json, math, re, secrets, socket, threading, time, os, shutil, subprocess
from pathlib import Path
from http.cookies import SimpleCookie

FIELDS = ('favorite', 'played', 'position')
VID = re.compile(r'^[A-Za-z0-9_-]{11}$')
LAN = [ipaddress.ip_network(x) for x in ('10.0.0.0/8','172.16.0.0/12','192.168.0.0/16','169.254.0.0/16','100.64.0.0/10')]
def private_ip(s):
    try: return any(ipaddress.ip_address(s) in net for net in LAN)
    except ValueError: return False

def vpn_ip(s):
    try: return ipaddress.ip_address(s) in ipaddress.ip_network("100.64.0.0/10")
    except ValueError: return False

def tailscale_addresses():
    # Enumerate via the installed client; never install or authenticate silently.
    candidates=[shutil.which('tailscale')]
    if os.name=='nt':
        candidates.append(str(Path(os.environ.get('ProgramFiles',r'C:\Program Files'))/'Tailscale'/'tailscale.exe'))
    for exe in candidates:
        if not exe or not Path(exe).is_file(): continue
        try:
            out=subprocess.run([exe,'ip','-4'],capture_output=True,text=True,timeout=4,check=True)
            return {x.strip() for x in out.stdout.splitlines() if vpn_ip(x.strip())}
        except (OSError,subprocess.SubprocessError): continue
    return set()

_address_lock = threading.Condition()
_address_snapshot = None
_address_busy = False

def _refresh_addresses():
    global _address_snapshot, _address_busy
    try:
        found = _scan_addresses()
        with _address_lock:
            _address_snapshot = (time.monotonic(), found)
        return list(found)
    finally:
        with _address_lock:
            _address_busy = False
            _address_lock.notify_all()

def addresses():
    # Reuse one interface scan across QR generation, health checks and sync.
    # Keep returning recent addresses during background refresh on Windows.
    global _address_busy
    if os.name != 'nt':
        return _scan_addresses()
    with _address_lock:
        snapshot = _address_snapshot
        if snapshot and time.monotonic()-snapshot[0] < 8:
            return list(snapshot[1])
        if _address_busy:
            if snapshot:
                return list(snapshot[1])
            _address_lock.wait_for(lambda: not _address_busy, timeout=6)
            return list(_address_snapshot[1]) if _address_snapshot else []
        _address_busy = True
        if snapshot and time.monotonic()-snapshot[0] < 45:
            threading.Thread(target=_refresh_addresses,daemon=True).start()
            return list(snapshot[1])
    return _refresh_addresses()

def _scan_addresses():
    found=tailscale_addresses()
    if os.name=='nt':
        # Include newly joined Wi-Fi Direct / USB tethering interface addresses.
        try:
            exe=str(Path(os.environ['SystemRoot'])/'System32'/'WindowsPowerShell'/'v1.0'/'powershell.exe')
            out=subprocess.run([exe,'-NoProfile','-NonInteractive','-Command','Get-NetIPAddress -AddressFamily IPv4 | Where-Object {$_.AddressState -eq "Preferred"} | Select-Object -ExpandProperty IPAddress'],capture_output=True,text=True,timeout=4,creationflags=subprocess.CREATE_NO_WINDOW,check=True)
            found.update(x.strip() for x in out.stdout.splitlines() if private_ip(x.strip()))
        except (KeyError,OSError,subprocess.SubprocessError): pass
    try: found.update(x[4][0] for x in socket.getaddrinfo(socket.gethostname(),None,socket.AF_INET))
    except OSError: pass
    try:
        with socket.socket(socket.AF_INET,socket.SOCK_DGRAM) as s:
            s.connect(('192.0.2.1',80)); found.add(s.getsockname()[0])
    except OSError: pass
    return sorted((x for x in found if private_ip(x)),key=lambda x:(not vpn_ip(x),x))

def digest(token): return hashlib.sha256(token.encode()).hexdigest()
def finite(n): return isinstance(n,(int,float)) and not isinstance(n,bool) and math.isfinite(n)
def clean_row(row):
    if not isinstance(row,dict) or not isinstance(row.get('track'),dict): return None
    t=row['track']; v=t.get('youtubeId')
    if not isinstance(v,str) or not VID.fullmatch(v): return None
    def s(k,default):
        val=t.get(k); return val[:500] if isinstance(val,str) and val else default
    art=s('art',''); art=art if art.startswith(('https://i.ytimg.com/','https://img.youtube.com/')) else ''
    duration=t.get('duration',0); duration=duration if finite(duration) and 0<=duration<=604800 else 0
    out={'track':{'id':'yt-'+v,'youtubeId':v,'title':s('title','Untitled'),'artist':s('artist','Unknown artist'),'source':'https://www.youtube.com/watch?v='+v,'art':art,'provider':'YouTube','local':False,'duration':duration,'size':0},'clock':{}}
    clocks=row.get('clock',{}); now=int(time.time()*1000)
    if not isinstance(clocks,dict): return None
    for field in FIELDS:
        stamp=clocks.get(field); value=row.get(field)
        if not finite(stamp) or not 0<stamp<=now+300000: continue
        if field=='favorite':
            if not isinstance(value,bool): continue
        elif not finite(value) or value<0 or value>(604800 if field=='position' else now+300000): continue
        out[field]=value; out['clock'][field]=int(stamp)
    return out if out['clock'] else None

class DeviceStore:
    def __init__(self,path):
        self.path=Path(path); self.lock=threading.RLock(); self.code=None; self.expires=0
        self.data={'devices':{},'library':{},'enabled':False}
        try:
            d=json.loads(self.path.read_text(encoding='utf-8'))
            if isinstance(d.get('devices'),dict) and isinstance(d.get('library'),dict): self.data=d
        except (OSError,ValueError,AttributeError): pass
    def save(self):
        self.path.parent.mkdir(parents=True,exist_ok=True)
        tmp=self.path.with_suffix('.tmp'); tmp.write_text(json.dumps(self.data,ensure_ascii=False),encoding='utf-8'); tmp.replace(self.path)
    def invite(self):
        with self.lock:
            self.code=secrets.token_urlsafe(24); self.expires=time.time()+600
            return self.code
    def pair(self,code,name):
        with self.lock:
            if not isinstance(code,str) or not self.code or time.time()>self.expires or not secrets.compare_digest(code,self.code): return None
            if len(self.data['devices'])>=16: return None
            self.code=None; self.expires=0
            token=secrets.token_urlsafe(32); self.data['devices'][digest(token)]={'name':name[:64] if isinstance(name,str) and name.strip() else 'Paired device','paired':int(time.time())}; self.save(); return token
    def authorized(self,cookie):
        try:
            c=SimpleCookie(); c.load(cookie or ''); token=c['relay_device'].value
        except Exception: return False
        with self.lock: return digest(token) in self.data['devices']
    def revoke(self):
        with self.lock: self.code=None; self.expires=0; self.data['devices']={}; self.save()
    def set_enabled(self,value):
        with self.lock: self.data['enabled']=bool(value); self.save()
    def count(self):
        with self.lock: return len(self.data['devices'])
    def sync(self,rows=None):
        with self.lock:
            lib=self.data['library']; changed=False
            for raw in rows or []:
                row=clean_row(raw)
                if not row: continue
                key=row['track']['id']; prev=lib.get(key,{'track':row['track'],'clock':{}}); touched=False
                for f,stamp in row['clock'].items():
                    if stamp>prev['clock'].get(f,0): prev[f]=row[f]; prev['clock'][f]=stamp; touched=True
                if touched: prev['track']=row['track']; lib[key]=prev; changed=True
            if changed:
                ordered=sorted(lib,key=lambda k:max(lib[k]['clock'].values(),default=0),reverse=True)
                for k in ordered[1000:]: del lib[k]
                self.save()
            return {'rows':list(lib.values())}
