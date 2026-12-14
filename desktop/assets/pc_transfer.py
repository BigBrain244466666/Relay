"""Opt-in desktop receive via a pinned private-network Relay invitation."""
import hashlib, http.client, ssl, json, re, secrets, time, threading, tempfile
from urllib.parse import urlsplit, parse_qs
from http.cookies import SimpleCookie
import devices

KEY=re.compile(r'[a-f0-9]{64}')
TOKEN=re.compile(r'[A-Za-z0-9_-]{20,100}')
LIMIT=500_000_000

def parse_invite(link):
    if not isinstance(link,str) or len(link)>2048: raise ValueError('Paste a local Relay pairing link')
    u=urlsplit(link); p=parse_qs(u.fragment)
    if u.scheme!='https' or not devices.private_ip(u.hostname or '') or u.port!=8766 or u.username or u.password or u.path not in ('','/') or u.query: raise ValueError('Use the local network pairing link from the other computer')
    code=p.get('pair',[''])[0]; pin=p.get('pin',[''])[0].lower()
    if not TOKEN.fullmatch(code) or not KEY.fullmatch(pin): raise ValueError('Invalid pairing link')
    return u.hostname,code,pin

class Peer:
    def __init__(self,host,pin):self.host=host;self.pin=pin;self.cookie=''
    def request(self,path,body=None):
        ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT);ctx.check_hostname=False;ctx.verify_mode=ssl.CERT_NONE;ctx.minimum_version=ssl.TLSVersion.TLSv1_2
        c=http.client.HTTPSConnection(self.host,8766,context=ctx,timeout=30)
        try:
            c.connect()
            if not secrets.compare_digest(hashlib.sha256(c.sock.getpeercert(binary_form=True)).hexdigest(),self.pin):raise ValueError('Other computer certificate changed; generate a new link')
            headers={'Cookie':self.cookie} if self.cookie else {}
            if body is not None:headers['Content-Type']='application/json';body=json.dumps(body).encode()
            c.request('GET' if body is None else 'POST',path,body,headers);r=c.getresponse()
            if r.status!=200:raise ValueError('Other Relay computer rejected the request ('+str(r.status)+')')
            return c,r
        except Exception:c.close();raise
    def json(self,path,body=None):
        c,r=self.request(path,body)
        try:
            raw=r.read(4_000_001)
            if len(raw)>4_000_000:raise ValueError('Share list too large')
            if path=='/api/pair':
                cookie=SimpleCookie();cookie.load(r.getheader('Set-Cookie',''));token=cookie['relay_device'].value
                if not TOKEN.fullmatch(token):raise ValueError('Invalid pairing response')
                self.cookie='relay_device='+token
            return json.loads(raw)
        finally:c.close()
    def tracks(self):
        rows=self.json('/api/audio-shares').get('tracks',[])
        if not isinstance(rows,list) or len(rows)>5000:raise ValueError('Invalid share list')
        return [r for r in rows if valid_row(r)]

def valid_row(r):
    return isinstance(r,dict) and isinstance(r.get('id'),str) and 0<len(r['id'])<=2048 and isinstance(r.get('title'),str) and isinstance(r.get('key'),str) and KEY.fullmatch(r['key']) and isinstance(r.get('sha256'),str) and KEY.fullmatch(r['sha256']) and type(r.get('size')) is int and 0<r['size']<=LIMIT and isinstance(r.get('mime'),str) and r['mime'] in ('audio/mpeg','audio/mp3','audio/mp4','audio/aac','audio/ogg','audio/webm','audio/opus','audio/x-m4a')

_sessions={};_lock=threading.Lock()
def connect(link):
    host,code,pin=parse_invite(link);peer=Peer(host,pin);peer.json('/api/pair',{'code':code,'name':'Relay computer'})
    rows=peer.tracks();session=secrets.token_urlsafe(24)
    with _lock:
        for k,(_,t) in list(_sessions.items()):
            if t<time.monotonic():del _sessions[k]
        if len(_sessions)>=8:_sessions.pop(next(iter(_sessions)))
        _sessions[session]=(peer,time.monotonic()+3600)
    return {'session':session,'tracks':rows}

def receive(session,key,budget,library):
    if not isinstance(session,str) or not isinstance(key,str) or not KEY.fullmatch(key) or type(budget) is not int or budget<0:raise ValueError('Invalid transfer selection')
    with _lock: item=_sessions.get(session)
    if not item or item[1]<time.monotonic():raise ValueError('Connection expired; pair again')
    peer=item[0];row=next((r for r in peer.tracks() if r['key']==key),None)
    if not row:raise ValueError('Share expired; prepare it again on the sending computer')
    with library.lock:
        known=next((r for r in library.list()['tracks'] if r['id']==row['id']),None)
        if known:return {'skipped':True,'conflict':known['sha256']!=row['sha256']}
    if row['size']>budget:raise ValueError('Storage limit reached')
    c,r=peer.request('/api/audio-share?key='+key)
    try:
        with tempfile.TemporaryFile() as f:
            n=0;h=hashlib.sha256()
            while n<row['size']:
                b=r.read(min(65536,row['size']-n))
                if not b:raise ValueError('Incomplete transfer')
                f.write(b);h.update(b);n+=len(b)
            if r.read(1) or h.hexdigest()!=row['sha256']:raise ValueError('Audio checksum mismatch')
            track={k:row[k] for k in ('id','title','artist','duration','youtubeId') if k in row};track.update(provider='Shared audio',local=False)
            f.seek(0)
            with library.lock:
                existing=next((r for r in library.list()['tracks'] if r['id']==row['id']),None)
                if existing:return {'skipped':True,'conflict':existing['sha256']!=row['sha256']}
                return {'track':library.save({'id':row['id'],'track':track,'mime':row['mime'],'used':time.time()*1000},f,n)}
    finally:c.close()
