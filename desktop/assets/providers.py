"""Optional Cobalt-compatible media API adapter. Only use authorized providers/content."""
import json, os, time, subprocess, shutil, http.client
from pathlib import Path
from urllib.request import Request, build_opener, HTTPRedirectHandler
from urllib.parse import urlsplit
from urllib.error import HTTPError, URLError

ROOT=Path(__file__).resolve().parent
class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

OPENER=build_opener(NoRedirect())

def origin(url):
    u=urlsplit(url)
    return (u.scheme.lower(),u.hostname,u.port or (443 if u.scheme=='https' else 80))

def config():
    path=ROOT/'provider-config.json'
    try: settings=json.loads(path.read_text(encoding='utf-8-sig')) if path.exists() else {}
    except (OSError,ValueError): raise RuntimeError('Invalid provider-config.json. Check the README.') from None
    if not isinstance(settings,dict): raise RuntimeError('Provider config must be a JSON object.')
    endpoint=os.environ.get('RELAY_COBALT_URL') or settings.get('cobalt_url','')
    key=os.environ.get('RELAY_COBALT_KEY') or settings.get('cobalt_key','')
    if not isinstance(endpoint,str) or not isinstance(key,str): raise RuntimeError('Provider URL and key must be strings.')
    if not endpoint: return None
    try:
        u=urlsplit(endpoint)
        if not u.hostname or u.username or u.password or u.query or u.fragment or u.path not in ('','/') or (u.scheme!='https' and not (u.scheme=='http' and u.hostname in ('127.0.0.1','localhost','::1'))): raise ValueError()
        if u.hostname=='api.cobalt.tools': raise ValueError()
        origin(endpoint)
    except ValueError: raise RuntimeError('Set an approved API origin (HTTPS or loopback HTTP), not the public cobalt.tools API.') from None
    return endpoint.rstrip('/')+'/',key

def status():
    try: c=config(); return {'configured':bool(c),'detail':'Configured (not yet connection-tested)' if c else 'Not configured'}
    except RuntimeError as e: return {'configured':False,'detail':str(e)}

def request(req,timeout=40):
    try: return OPENER.open(req,timeout=timeout)
    except HTTPError as e: raise RuntimeError(f'Cobalt HTTP {e.code}. If using native Cobalt, inspect the Relay terminal for FFmpeg or upstream errors.') from None
    except (URLError,TimeoutError): raise RuntimeError('Cobalt provider connection timed out or is unavailable.') from None

def tool(name):
    # The native launcher passes verified absolute paths; standalone server still supports PATH.
    explicit=os.environ.get('RELAY_'+name.upper())
    return explicit if explicit and Path(explicit).is_file() else shutil.which(name)

def cobalt_download(vid,quality,limit,directory,report):
    # Upstream disconnects are not browser disconnects. Never leak signed URLs.
    try:
        return _cobalt_download(vid,quality,limit,directory,report)
    except http.client.IncompleteRead as e:
        raise RuntimeError(f'Cobalt closed the audio stream prematurely (IncompleteRead; {len(e.partial)} bytes in last chunk). Check the Cobalt terminal for the upstream failure.') from None
    except (http.client.HTTPException, ConnectionError, TimeoutError) as e:
        raise RuntimeError(f'Cobalt connection failed during the request ({type(e).__name__}). Check the Cobalt terminal; the previous cached mix is unchanged.') from None

def _cobalt_download(vid,quality,limit,directory,report):
    cfg=config()
    if not cfg: raise RuntimeError('Cobalt is not configured. See Settings > Media providers and README.')
    endpoint,key=cfg
    probe=tool('ffprobe')
    if not probe: raise RuntimeError('FFprobe is required to validate remote audio. Close and restart Relay to run dependency repair.')
    if quality==192: raise RuntimeError('Cobalt does not support 192 kbps. Choose 64, 96 or 128 kbps.')
    headers={'Accept':'application/json','Content-Type':'application/json'}
    if key: headers['Authorization']='Api-Key '+key
    payload={'url':'https://www.youtube.com/watch?v='+vid,'downloadMode':'audio','audioFormat':'mp3','audioBitrate':str(quality),'alwaysProxy':True}
    report('connecting',percent=None,speed=None,eta=None)
    print('[Relay provider] Requesting Cobalt conversion',flush=True)
    with request(Request(endpoint,data=json.dumps(payload).encode(),headers=headers)) as response:
        try: data=json.loads(response.read(65537))
        except ValueError: raise RuntimeError('Cobalt returned invalid JSON.') from None
    if not isinstance(data,dict): raise RuntimeError('Invalid provider response.')
    if data.get('status')=='error':
        error=data.get('error',{}); code=error.get('code','unknown') if isinstance(error,dict) else 'unknown'
        raise RuntimeError('Cobalt provider refused or failed the request: '+str(code)[:150])
    url=data.get('url','')
    # Restrict to the explicitly approved instance; no arbitrary redirects or credential forwarding.
    try:
        if data.get('status')!='tunnel' or not isinstance(url,str) or origin(url)!=origin(endpoint) or urlsplit(url).path!='/tunnel' or urlsplit(url).username or urlsplit(url).password: raise ValueError()
    except ValueError: raise RuntimeError('Provider must return a same-origin Cobalt tunnel URL; redirects are not supported.') from None
    print('[Relay provider] Cobalt accepted request; opening audio tunnel',flush=True)
    maxbytes=limit*1000000; path=Path(directory)/'audio.mp3'; started=time.monotonic(); deadline=started+1800; size=0
    with request(Request(url,headers={'Accept':'audio/mpeg, application/octet-stream'}),timeout=60) as response, path.open('wb') as f:
        # Cobalt's FFmpeg tunnel intentionally sends no explicit Content-Type.
        # email.message defaults a missing header to text/plain; distinguish
        # absence from an explicitly non-audio response. FFprobe remains mandatory.
        raw_type=response.headers.get('Content-Type')
        typ=response.headers.get_content_type() if raw_type else None
        if typ is not None and typ not in ('audio/mpeg','audio/mp3','audio/x-mp3','application/octet-stream','binary/octet-stream'):
            raise RuntimeError('Provider returned '+typ+' rather than audio. Check Cobalt logs.')
        try: total=int(response.headers.get('Content-Length','0')) or None
        except ValueError: total=None
        if total and not 0<total<=maxbytes: raise RuntimeError('MP3 exceeds the storage limit.')
        print('[Relay provider] Audio tunnel response:', response.status, 'content-type:', typ or '(missing)', 'length:', total,flush=True)
        report('downloading',downloaded=0,total=total,percent=0 if total else None,speed=None,eta=None)
        last=0
        while True:
            if time.monotonic()>deadline: raise RuntimeError('Provider transfer timed out.')
            chunk=response.read(65536)
            if not chunk: break
            size+=len(chunk)
            if size>maxbytes: raise RuntimeError('MP3 exceeds the storage limit.')
            f.write(chunk); now=time.monotonic(); speed=size/max(.001,now-started)
            if now-last>.15:
                report('downloading',downloaded=size,total=total,percent=min(100,100*size/total) if total else None,speed=speed,eta=max(0,(total-size)/speed) if total else None); last=now
    print('[Relay provider] Audio tunnel ended:',size,'bytes',flush=True)
    if not size: raise RuntimeError('Cobalt returned an empty audio stream. Check the Cobalt terminal for conversion or upstream errors.')
    if total and size!=total: raise RuntimeError('Incomplete provider audio transfer.')
    report('validating',downloaded=size,total=size,percent=None,speed=None,eta=None)
    try:
        result=subprocess.run([probe,'-v','error','-show_entries','stream=codec_name,codec_type:format=format_name','-of','json',str(path)],capture_output=True,text=True,timeout=30)
        metadata=json.loads(result.stdout); streams=metadata.get('streams',[])
    except (ValueError,subprocess.TimeoutExpired,OSError): raise RuntimeError('Could not validate provider MP3.') from None
    if result.returncode or metadata.get('format',{}).get('format_name')!='mp3' or not any(s.get('codec_type')=='audio' and s.get('codec_name')=='mp3' for s in streams) or any(s.get('codec_type')=='video' for s in streams): raise RuntimeError('Provider returned an invalid or unsupported MP3.')
    return path
