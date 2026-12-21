"""Seekable native audio for authorized finite YouTube tracks; no disk cache.
Only extractor-selected HTTPS Google video CDN URLs are accepted; no redirects.
"""
import http.client, json, re, threading, time, math
from urllib.parse import parse_qs
from urllib.parse import urlsplit

class Unsupported(RuntimeError): pass
CACHE={}
LOCK=threading.Lock()
RESOLVE_LOCKS=[threading.Lock() for _ in range(32)]
DURATIONS={}
MIMES={'webm':'audio/webm','m4a':'audio/mp4'}
RANGE=re.compile(r'bytes=(\d{1,18})-(\d{0,18})|bytes=-(\d{1,18})')

def prune(now):
    for k,(_,expiry) in list(CACHE.items()):
        if expiry<=now: CACHE.pop(k,None); DURATIONS.pop(k,None)
    for k in list(DURATIONS):
        if k not in CACHE: DURATIONS.pop(k,None)

def peek(vid, fmt, scope):
    key=(vid,fmt,scope)
    with LOCK:
        prune(time.monotonic())
        if key in CACHE and key in DURATIONS:return CACHE[key][0],DURATIONS[key]
    return None

def resolve(vid, fmt, scope, extract):
    key=(vid,fmt,scope)
    # Duplicate browser range requests and an intentional prewarm share one extraction.
    with RESOLVE_LOCKS[hash(key)%len(RESOLVE_LOCKS)]:
        return _resolve(vid,fmt,scope,extract)

def _resolve(vid, fmt, scope, extract):
    key=(vid,fmt,scope)
    with LOCK:
        now=time.monotonic()
        prune(now)
        if key in CACHE:return CACHE[key][0]
    # Resolve outside the global cache lock so unrelated tracks can start concurrently.
    selector='bestaudio[ext=webm][acodec=opus][protocol=https]' if fmt=='webm' else 'bestaudio[ext=m4a][protocol=https]'
    try: info=json.loads(extract(['--no-playlist','--skip-download','--extractor-args','youtube:skip=hls,dash','--dump-single-json','-f',selector,'--','https://www.youtube.com/watch?v='+vid]))
    except ValueError:raise Unsupported('Invalid native audio metadata') from None
    if not isinstance(info,dict):raise Unsupported('Invalid native audio metadata')
    u=urlsplit(info.get('url') or '')
    if u.scheme!='https' or not u.hostname or not u.hostname.endswith('.googlevideo.com') or u.username or u.password or u.port not in (443,None) or info.get('ext')!=fmt or fmt not in MIMES or info.get('vcodec') not in ('none',None) or info.get('is_live') is True or not isinstance(info.get('duration'),(int,float)) or not math.isfinite(info['duration']) or info['duration']<=0:
        raise Unsupported('No compatible finite native audio stream')
    headers={k:v for k,v in (info.get('http_headers') or {}).items() if k.lower() in ('user-agent','referer','origin','accept','accept-language') and isinstance(v,str) and '\r' not in v and '\n' not in v}
    item=(u,MIMES[fmt],headers)
    ttl=300
    try:ttl=min(ttl,float(parse_qs(u.query).get('expire',['inf'])[0])-time.time()-60)
    except (ValueError,OverflowError):pass
    if ttl>0:
        with LOCK:
            while len(CACHE)>=32:
                k=next(iter(CACHE));CACHE.pop(k);DURATIONS.pop(k,None)
            CACHE[key]=(item,time.monotonic()+ttl);DURATIONS[key]=info['duration']
    return item

def open_audio(item, byte_range):
    u,mime,headers=item
    if byte_range and not RANGE.fullmatch(byte_range):raise ValueError('Only single byte ranges are supported')
    c=http.client.HTTPSConnection(u.hostname,443,timeout=20)
    try:
        h={**headers,'Accept-Encoding':'identity'}
        if byte_range:h['Range']=byte_range
        c.request('GET',u.path+('?' +u.query if u.query else ''),headers=h)
        r=c.getresponse()
        if r.status==416:return c,r,mime
        if r.status not in (200,206):raise RuntimeError('Source returned HTTP '+str(r.status))
        length=r.getheader('Content-Length')
        if length is None or not length.isdigit() or int(length)<=0:raise Unsupported('Source did not provide a finite audio length')
        if r.status==206:
            m=re.fullmatch(r'bytes (\d+)-(\d+)/(\d+)',r.getheader('Content-Range',''))
            if not m:raise Unsupported('Source returned invalid byte range')
            start,end,total=map(int,m.groups())
            if not (0<=start<=end<total and end-start+1==int(length)):raise Unsupported('Source returned inconsistent audio range')
            if byte_range:
                match=RANGE.fullmatch(byte_range)
                wanted_start,wanted_end,suffix=match.groups()
                if wanted_start is not None and (start!=int(wanted_start) or (wanted_end and end>int(wanted_end))):raise Unsupported('Source did not honor audio range')
                if suffix is not None and (start!=max(0,total-int(suffix)) or end!=total-1):raise Unsupported('Source did not honor suffix range')
        elif byte_range and byte_range!='bytes=0-':raise Unsupported('Source does not support seeking')
        return c,r,mime
    except BaseException:
        c.close();raise


def save_cached(vid, scope, folder, limit_bytes, supported, report):
    """Reuse a recently resolved finite source; never change routes after a refusal."""
    from pathlib import Path
    for fmt in ('webm','m4a'):
        if MIMES[fmt] not in supported:continue
        cached=peek(vid,fmt,scope)
        if not cached:continue
        item,duration=cached
        conn=None
        try:
            conn,r,mime=open_audio(item,None)
            if r.status!=200:raise Unsupported('Source did not return the complete audio')
            total=int(r.getheader('Content-Length'))
            if not 0<total<=limit_bytes:raise Unsupported('Source needs normal storage-budget processing')
            path=Path(folder)/('source.'+fmt);start=time.monotonic();last=0;size=0
            report('connecting',total=total,downloaded=0)
            with path.open('xb') as out:
                while size<total:
                    block=r.read1(min(65536,total-size))
                    if not block:raise RuntimeError('Incomplete audio transfer.')
                    out.write(block);size+=len(block);now=time.monotonic()
                    if now-last>=.15 or size==total:
                        speed=size/max(.001,now-start);report('downloading',downloaded=size,total=total,percent=100*size/total,speed=speed,eta=(total-size)/speed);last=now
            return path,duration
        except Unsupported:
            # Format/size incompatibility before a save is safe to route to normal processing.
            return None
        finally:
            if conn:conn.close()
    return None
