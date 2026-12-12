"""Seekable native audio for authorized finite YouTube tracks; no disk cache.
Only extractor-selected HTTPS Google video CDN URLs are accepted; no redirects.
"""
import http.client, json, re, threading, time
from urllib.parse import urlsplit

class Unsupported(RuntimeError): pass
CACHE={}
LOCK=threading.Lock()
MIMES={'webm':'audio/webm','m4a':'audio/mp4'}
RANGE=re.compile(r'bytes=(\d{1,18})-(\d{0,18})|bytes=-(\d{1,18})')

def resolve(vid, fmt, scope, extract):
    key=(vid,fmt,scope)
    with LOCK:
        now=time.monotonic()
        for k,(_,expiry) in list(CACHE.items()):
            if expiry<=now: CACHE.pop(k,None)
        if key in CACHE:return CACHE[key][0]
    # Resolve outside the global cache lock so unrelated tracks can start concurrently.
    selector='bestaudio[ext=webm][acodec=opus][protocol=https]' if fmt=='webm' else 'bestaudio[ext=m4a][protocol=https]'
    try: info=json.loads(extract(['--no-playlist','--skip-download','--dump-single-json','-f',selector,'--','https://www.youtube.com/watch?v='+vid]))
    except ValueError:raise Unsupported('Invalid native audio metadata') from None
    if not isinstance(info,dict):raise Unsupported('Invalid native audio metadata')
    u=urlsplit(info.get('url') or '')
    if u.scheme!='https' or not u.hostname or not u.hostname.endswith('.googlevideo.com') or u.username or u.password or u.port not in (443,None) or info.get('ext')!=fmt or fmt not in MIMES or info.get('vcodec') not in ('none',None) or info.get('is_live') is True or not isinstance(info.get('duration'),(int,float)) or info['duration']<=0:
        raise Unsupported('No compatible finite native audio stream')
    headers={k:v for k,v in (info.get('http_headers') or {}).items() if k.lower() in ('user-agent','referer','origin','accept','accept-language') and isinstance(v,str) and '\r' not in v and '\n' not in v}
    item=(u,MIMES[fmt],headers)
    with LOCK:
        while len(CACHE)>=32:CACHE.pop(next(iter(CACHE)))
        CACHE[key]=(item,time.monotonic()+300)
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
