"""Relay private local server. Run only for authorized downloads."""
import time, queue, math, http.client, ssl, hashlib, secrets, zipfile
import providers
import devices
import shares
import streaming
import media_proxy
import transfers
import nearby
import local_music
import disk_library
import caption_cache
import local_captions
import track_level
import effect_export
import pc_transfer
from internet_connect import InternetConnect
import base64
from importlib.metadata import version, PackageNotFoundError, distributions
import argparse, json, re, shutil, subprocess, sys, tempfile, threading, mimetypes, importlib.util, os, html
from urllib.request import urlopen
from urllib.parse import urlencode
from urllib.error import HTTPError, URLError
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit, parse_qs

ROOT = Path(__file__).resolve().parent
sys.path.insert(0,str(ROOT/"qr-lib.zip"))

def invite_qr(link):
    import qrcode
    qr=qrcode.QRCode(error_correction=qrcode.constants.ERROR_CORRECT_M, border=4, box_size=1)
    qr.add_data(link); qr.make(fit=True)
    matrix=qr.get_matrix(); n=len(matrix)
    path="".join(f"M{x} {y}h1v1h-1z" for y,row in enumerate(matrix) for x,on in enumerate(row) if on)
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {n} {n}" shape-rendering="crispEdges"><rect width="100%" height="100%" fill="white"/><path fill="black" d="{path}"/></svg>'

FILES = {'index.html','app.js','release-ui.js','release.json','style.css','sw.js','manifest.webmanifest','icon.svg','icon-192.png','icon-512.png'}
VIDEO_ID = re.compile(r'^[A-Za-z0-9_-]{11}$')
DOWNLOAD = threading.BoundedSemaphore(4)
SEARCH = threading.BoundedSemaphore(2)
METADATA = threading.BoundedSemaphore(1)
METADATA_CACHE = {}
METADATA_LOCK = threading.Lock()
CAPTION_CACHE = caption_cache.CaptionCache(ROOT.parent/'caption-cache.sqlite')
LEVEL = threading.BoundedSemaphore(1)
STREAM = threading.BoundedSemaphore(2)
WARM = threading.BoundedSemaphore(1)
STREAM_TICKETS = {}
STREAM_ERRORS = {}
TICKET_LOCK = threading.Lock()

def stream_ticket(vid,scope=None):
    with TICKET_LOCK:
        now=time.monotonic()
        for k,v in list(STREAM_TICKETS.items()):
            if v[1]<now: STREAM_TICKETS.pop(k,None)
        while len(STREAM_TICKETS)>=32: STREAM_TICKETS.pop(next(iter(STREAM_TICKETS)))
        for key in list(STREAM_ERRORS):
            if key[0] not in STREAM_TICKETS: STREAM_ERRORS.pop(key,None)
        token=secrets.token_urlsafe(24); STREAM_TICKETS[token]=(vid,now+(21600 if scope is None else 120),scope)
        return token

def valid_ticket(token,vid,scope=None):
    with TICKET_LOCK:
        item=STREAM_TICKETS.get(token)
        return bool(item and item[0]==vid and item[1]>=time.monotonic() and item[2]==scope)
def stream_error(ticket,vid,scope,mode,code,message):
    # Only ticket holders can see redacted diagnostics; bound memory by active tickets.
    with TICKET_LOCK:
        item=STREAM_TICKETS.get(ticket)
        if item and item[0]==vid and item[1]>=time.monotonic() and item[2]==scope:
            STREAM_ERRORS[(ticket,mode)]={'code':code,'error':re.sub(r'https?://[^\s]+','[URL redacted]',message)[:350]}

JOBS = {}
JOB_LOCK = threading.Lock()
JOB_ID = re.compile(r'^[a-f0-9]{32}$')
AUTH_BROWSER = None
DEVICE_STORE = None
SHARES = None
DEVICE_SERVER = None
DEVICE_LOCK = threading.Lock()
DEVICE_PORT = 8766
CONNECT = InternetConnect(ROOT.parent/"internet-connect.json", DEVICE_PORT)
TRANSFER_LOCK=threading.Lock()
TRANSFER_STATE={}

# Native GUI launch: suppress transient FFmpeg/Python console windows on Windows.
if os.name=='nt':
    _popen=subprocess.Popen
    def _quiet_popen(*args,**kwargs):
        kwargs['creationflags']=kwargs.get('creationflags',0)|subprocess.CREATE_NO_WINDOW
        return _popen(*args,**kwargs)
    subprocess.Popen=_quiet_popen

def tls_identity():
    cert=ROOT.parent/'relay-cert.pem'; key=ROOT.parent/'relay-key.pem'
    context=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); context.minimum_version=ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(str(cert),str(key))
    fp=hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text(encoding='ascii'))).hexdigest()
    return context,fp


def enable_devices():
    global DEVICE_SERVER
    with DEVICE_LOCK:
        if DEVICE_SERVER is None:
            context,_=tls_identity()
            new=ThreadingHTTPServer(('0.0.0.0',DEVICE_PORT),Handler)
            try: new.socket=context.wrap_socket(new.socket,server_side=True,do_handshake_on_connect=False)
            except Exception: new.server_close(); raise
            new.paired=True; new.secure=True; DEVICE_SERVER=new
            threading.Thread(target=DEVICE_SERVER.serve_forever,daemon=True).start()

def disable_devices():
    global DEVICE_SERVER
    with DEVICE_LOCK:
        if DEVICE_SERVER is not None:
            old=DEVICE_SERVER; DEVICE_SERVER=None; old.shutdown(); old.server_close()



def browser_args():
    return ['--cookies-from-browser', AUTH_BROWSER] if AUTH_BROWSER else []

def auth_help(message):
    low=message.lower()
    if 'confirm' in low and ('not a bot' in low or 'sign in' in low):
        return 'YouTube requires verification. Open YouTube to listen, or import an authorized file. No automatic retry.'
    if AUTH_BROWSER and ('cookie database' in low or 'dpapi' in low or 'decrypt' in low or 'cookies database' in low):
        return 'Could not read the selected browser session. Close that browser and retry, or try Firefox. Do not share or export session cookies.'
    return message

def diagnose(message):
    low=message.lower()
    if 'not a bot' in low or 'sign in' in low or 'sign-in' in low or 'captcha' in low:
        return 'authentication', 'YouTube requires verification. Open YouTube to listen, or import an authorized file. No automatic retry.'
    if '403' in low or 'forbidden' in low or 'provider refused' in low:
        return 'access_denied', ('The source refused the audio request (HTTP 403). This may be a compatibility or access restriction. Check Settings > Diagnostics for dependency status. If the request remains forbidden, play the video on YouTube or import an authorized audio file. Your previous cached mix is unchanged.')
    if '429' in low or 'too many requests' in low:
        return 'rate_limited', 'The source is rate limiting requests. Wait before trying again; Relay will not automatically retry this error.'
    if 'not a bot' in low or 'sign in' in low or 'cookie' in low or 'dpapi' in low:
        return 'authentication', auth_help(message)
    if any(x in low for x in ('timed out','timeout','connection reset','connection aborted','temporary failure','http error 502','http error 503','http error 504','network is unreachable','remote end closed','audio stream stalled','http error 408','http 408','http error 500','http 500','http 502','http 503','http 504','connection refused','name or service not known','failed to resolve','getaddrinfo failed','incomplete audio transfer','incompleteread','bytes read')):
        return 'transient', 'Temporary network or service failure. You can retry this download.'
    return 'other', auth_help(message)

# Keep the extractor's isolated environment even when the UI and server share a host.
ENGINE_PYTHON = os.environ.get('RELAY_ENGINE_PYTHON') or sys.executable
_engine_versions = None
def package_version(name):
    global _engine_versions
    if os.path.normcase(ENGINE_PYTHON) != os.path.normcase(sys.executable):
        if _engine_versions is None:
            site = Path(ENGINE_PYTHON).parent.parent / 'Lib' / 'site-packages'
            _engine_versions = {re.sub(r'[-_.]+','-',d.metadata.get('Name','')).lower():d.version for d in distributions(path=[str(site)])}
        return _engine_versions.get(re.sub(r'[-_.]+','-',name).lower())
    try: return version(name)
    except PackageNotFoundError: return None

def diagnostics():
    return {'version':'5.21.1','nativeCobalt':False,'providers':{'local':{'configured':True}},'browserSession':AUTH_BROWSER,'search':'YouTube Data API' if api_key() else 'yt-dlp','ffmpeg':bool(providers.tool('ffmpeg')),'ffprobe':bool(providers.tool('ffprobe')),'ffprobePath':providers.tool('ffprobe'),'ffmpegPath':providers.tool('ffmpeg'),'denoPath':providers.tool('deno'),'yt_dlp':package_version('yt-dlp'),'ejs':package_version('yt-dlp-ejs'),'deno':bool(providers.tool('deno')),'node':bool(shutil.which('node'))}

def progress(job, stage, **fields):
    if not job: return
    with JOB_LOCK:
        if job not in JOBS: return
        JOBS[job].update(stage=stage, updated=time.monotonic(), **fields)

def begin_job(job, vid):
    if not job: return
    with JOB_LOCK:
        now=time.monotonic()
        for k,v in list(JOBS.items()):
            if now-v['updated']>3600: del JOBS[k]
        JOBS[job]={'stage':'preparing','videoId':vid,'started':now,'updated':now,'downloaded':0,'total':None,'speed':None,'eta':None,'percent':None}

def finite(v):
    return v if isinstance(v,(int,float)) and math.isfinite(v) and v>=0 else None

def parse_progress(job,line):
    if 'RELAY_PROGRESS ' in line:
        try: d=json.loads(line.split('RELAY_PROGRESS ',1)[1])
        except ValueError: return
        if not isinstance(d,dict): return
        downloaded=finite(d.get('downloaded_bytes')) or 0
        total=finite(d.get('total_bytes')) or finite(d.get('total_bytes_estimate'))
        if d.get('status')=='finished':
            progress(job,'preparing_conversion',downloaded=downloaded,total=total,speed=None,eta=None,percent=None)
        else:
            progress(job,'downloading',downloaded=downloaded,total=total,speed=finite(d.get('speed')),eta=finite(d.get('eta')),percent=min(100,downloaded/total*100) if total else None)
    elif 'RELAY_POST ' in line or '[ExtractAudio]' in line:
        progress(job,'preparing_conversion',percent=None,speed=None,eta=None)

def source_hint(info):
    if not isinstance(info,dict): raise RuntimeError('No downloadable finite-length audio returned.')
    dur=finite(info.get('duration'))
    if not dur or info.get('is_live') is True: raise RuntimeError('Live streams and unknown-length videos are not supported.')
    hint={'codec':str(info.get('acodec') or 'unknown'),'kbps':finite(info.get('abr')),'size':finite(info.get('filesize')) or finite(info.get('filesize_approx')),'duration':dur,'sampleRate':finite(info.get('asr')),'channels':finite(info.get('audio_channels')),'estimated':True}
    if not hint['size'] and hint['kbps']: hint['size']=round(dur*hint['kbps']*125)
    return hint

def download_options(folder,url):
    return ['--no-playlist','--retries','0','--extractor-retries','0','--fragment-retries','0','--concurrent-fragments','6','--abort-on-unavailable-fragments','--continue','-f','bestaudio','--max-filesize','750M','--fixup','never','--match-filter','!is_live & duration > 0','--no-simulate','--print','before_dl:RELAY_INFO %(duration,acodec,abr,filesize,filesize_approx,asr,audio_channels,is_live)j','-o',str(Path(folder)/'source.%(ext)s'),'--',url]

def run_with_progress(args, job, timeout=1800):
    # Read output on a separate thread so a quiet subprocess cannot defeat the timeout.
    cmd=BASE+browser_args()+['--newline','--progress','--progress-template','download:RELAY_PROGRESS %(progress)j','--progress-template','postprocess:RELAY_POST %(progress)j']+args
    proc=subprocess.Popen(cmd,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,encoding='utf-8',errors='replace',bufsize=1)
    lines=queue.Queue()
    def read():
        try:
            for line in proc.stdout: lines.put(line)
        finally: lines.put(None)
    reader=threading.Thread(target=read,daemon=True); reader.start()
    deadline=time.monotonic()+timeout; last_error=''; info=None
    try:
        while True:
            remaining=deadline-time.monotonic()
            if remaining<=0: raise RuntimeError('Audio download or conversion timed out.')
            try: line=lines.get(timeout=min(1,remaining))
            except queue.Empty: continue
            if line is None: break
            if line.lstrip().startswith('RELAY_INFO '):
                try:
                    info=json.loads(line.lstrip()[len('RELAY_INFO '):]); hint=source_hint(info)
                    progress(job,'connecting',sourceAudio=hint)
                except (ValueError,TypeError,RuntimeError):
                    # Metadata reporting is optional; the extractor filter and final probe still validate audio.
                    if isinstance(info,dict) and info.get('is_live') is True:raise RuntimeError('Live broadcasts cannot be saved as finite audio.')
                    info=None
                continue
            parse_progress(job,line)
            if 'RELAY_PROGRESS ' not in line and 'RELAY_POST ' not in line:
                print(line.rstrip(),file=sys.stderr,flush=True)
                if 'ERROR:' in line: last_error=line.strip()[:350]
        if proc.wait(timeout=max(.1,deadline-time.monotonic())): raise RuntimeError(last_error or 'Audio download failed. See the Relay terminal.')
        return info
    except subprocess.TimeoutExpired: raise RuntimeError('Audio download or conversion timed out.') from None
    finally:
        if proc.poll() is None: proc.kill(); proc.wait()
        reader.join(timeout=2)
        proc.stdout.close()

def audio_info(path):
    probe=providers.tool('ffprobe')
    if not probe: raise RuntimeError('FFprobe is required to inspect audio.')
    try:
        result=subprocess.run([probe,'-v','error','-show_entries','format=duration,format_name:stream=codec_name,codec_type,sample_rate,channels,bit_rate','-of','json',str(path)],capture_output=True,text=True,encoding='utf-8',errors='replace',timeout=30)
        if result.returncode: raise ValueError()
        data=json.loads(result.stdout); streams=data.get('streams',[])
        audio=next(x for x in streams if x.get('codec_type')=='audio')
        if any(x.get('codec_type')=='video' for x in streams): raise ValueError()
        duration=float(data['format']['duration']); size=path.stat().st_size
        if not math.isfinite(duration) or duration<=0 or size<=0: raise ValueError()
        # Measured average includes container overhead, not a claim of perceptual quality.
        avg=size*8/duration/1000
        try: stream_rate=float(audio.get('bit_rate',''))/1000
        except (TypeError,ValueError): stream_rate=avg
        rate=min(avg,stream_rate) if math.isfinite(stream_rate) and stream_rate>0 else avg
        return {'codec':audio.get('codec_name','unknown'),'kbps':round(rate,1),'size':size,'duration':duration,'sampleRate':int(audio.get('sample_rate') or 0),'channels':audio.get('channels',0),'container':data['format']['format_name']}
    except (ValueError,KeyError,TypeError,StopIteration,OSError,subprocess.TimeoutExpired):
        raise RuntimeError('FFprobe could not validate the downloaded audio.') from None

def original_type(meta):
    c=meta['codec']; f=meta['container'].split(',')
    if c=='opus' and 'webm' in f: return 'audio/webm'
    if c in ('opus','vorbis') and 'ogg' in f: return 'audio/ogg'
    if c=='aac' and ('mp4' in f or 'm4a' in f): return 'audio/mp4'
    if c=='mp3' and 'mp3' in f: return 'audio/mpeg'
    return None

def choose_mp3_rate(meta, requested, limit):
    # Cap against measured source bitrate and cache budget; use valid MPEG bitrates.
    ceiling=min(requested,meta['kbps'],meta['size']*8/meta['duration']/1000,limit*1000000*.98*8/meta['duration']/1000)
    rates=(8,16,24,32,40,48,56,64,80,96,112,128,160,192)
    supported=[r for r in rates if r<=ceiling]
    if not supported: raise RuntimeError('Audio is too long for this storage limit or source bitrate is too low. Increase the limit or use original audio.')
    return supported[-1]

def process_local_audio(source, folder, quality, limit, job, expected_duration, mode='mp3', supported=()):
    progress(job,'preparing_conversion',percent=None,speed=None,eta=None)
    meta=audio_info(source)
    if expected_duration and meta['duration']<expected_duration-max(2,expected_duration*.02): raise RuntimeError('Downloaded source audio is incomplete.')
    mime=original_type(meta)
    progress(job,'preparing_conversion',sourceAudio=meta,percent=None,speed=None,eta=None)
    if mode=='auto' and mime in supported and meta['size']<=limit*1000000:
        progress(job,'validating',sourceAudio=meta,outputAudio=meta,conversionSkipped=True,percent=None,speed=None,eta=None)
        return source,mime,meta,meta,True
    rate=choose_mp3_rate(meta,quality,limit)
    progress(job,'preparing_conversion',sourceAudio=meta,outputEstimate={'codec':'mp3','kbps':rate,'size':round(meta['duration']*rate*125)},conversionSkipped=False)
    output={}
    target=convert_mp3(source,Path(folder)/'audio.mp3',rate,limit,job,expected_duration,source_meta=meta,output_meta=output)
    return target,'audio/mpeg',meta,output,False

def convert_mp3(source, target, quality, limit, job, expected_duration=None, idle_timeout=90, timeout=1800, *, source_meta=None, output_meta=None):
    """Encode a completed local file, measure encoded media time, and validate output."""
    ffmpeg, probe = providers.tool('ffmpeg'), providers.tool('ffprobe')
    if not ffmpeg or not probe: raise RuntimeError('FFmpeg and FFprobe are required for conversion.')
    progress(job,'preparing_conversion',percent=None,speed=None,eta=None,encodeSpeed=None,encodedSeconds=None,mediaSeconds=None)
    metadata=source_meta if source_meta is not None else audio_info(source)
    duration=finite(metadata.get('duration')) or finite(expected_duration)
    if not duration: raise RuntimeError('Cannot determine audio duration for conversion.')
    if duration*quality*125>limit*1000000: raise RuntimeError('Estimated MP3 exceeds the cache limit.')
    cmd=[ffmpeg,'-hide_banner','-nostdin','-loglevel','error','-progress','pipe:1','-nostats','-i',str(source),'-map','0:a:0','-vn','-map_metadata','-1','-c:a','libmp3lame','-b:a',f'{quality}k']+(['-ar','24000'] if 16<=quality<64 else ['-ar','8000'] if quality<16 else [])+['-y',str(target)]
    print(f'[Relay conversion] Starting local MP3 encode: {duration:.1f}s at {quality} kbps',flush=True)
    proc=subprocess.Popen(cmd,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,encoding='utf-8',errors='replace',bufsize=1)
    lines=queue.Queue()
    def read():
        try:
            for line in proc.stdout: lines.put(line.rstrip())
        finally: lines.put(None)
    reader=threading.Thread(target=read,daemon=True);reader.start()
    start=last_activity=time.monotonic(); last_encoded=0; block={}; errors=[]
    progress(job,'converting',percent=0,downloaded=0,total=None,speed=None,eta=None,encodedSeconds=0,mediaSeconds=duration,encodeSpeed=None)
    try:
        while True:
            now=time.monotonic()
            if now-start>timeout: raise RuntimeError('MP3 conversion exceeded its time limit.')
            if now-last_activity>idle_timeout: raise RuntimeError('MP3 conversion stalled: no encoding progress for 90 seconds.' if idle_timeout==90 else 'MP3 conversion stalled: no encoding progress.')
            try: line=lines.get(timeout=.25)
            except queue.Empty: continue
            if line is None: break
            key,sep,value=line.partition('=')
            if sep and key in ('bitrate','total_size','out_time_us','out_time_ms','out_time','speed','progress','frame','fps','stream_0_0_q','dup_frames','drop_frames'):
                block[key]=value.strip()
                if key!='progress': continue
                try: encoded=max(0,float(block.get('out_time_us','0'))/1000000)
                except ValueError: encoded=last_encoded
                encoded=min(duration,max(last_encoded,encoded))
                if encoded>last_encoded: last_activity=time.monotonic();last_encoded=encoded
                try: rate=finite(float(block.get('speed','').rstrip('x').strip()))
                except ValueError: rate=None
                try: size=max(0,int(block.get('total_size','0')))
                except ValueError: size=target.stat().st_size if target.exists() else 0
                if size>limit*1000000: raise RuntimeError('Audio exceeds the storage limit.')
                progress(job,'converting',percent=min(99.9,encoded/duration*100),downloaded=size,total=None,speed=None,eta=(duration-encoded)/rate if rate else None,encodedSeconds=encoded,mediaSeconds=duration,encodeSpeed=rate)
                block={}
            elif line:
                errors.append(line[:250]);errors=errors[-4:]
        try: rc=proc.wait(timeout=5)
        except subprocess.TimeoutExpired: raise RuntimeError('FFmpeg did not exit after closing its progress stream.') from None
        if rc: raise RuntimeError('FFmpeg conversion failed: '+('; '.join(errors) or f'exit code {rc}'))
    finally:
        if proc.poll() is None: proc.kill();proc.wait()
        reader.join(timeout=2);proc.stdout.close()
    if not target.is_file() or not 0<target.stat().st_size<=limit*1000000: raise RuntimeError('Conversion output is missing or exceeds the storage limit.')
    progress(job,'validating',percent=None,speed=None,eta=None,encodeSpeed=None,encodedSeconds=None,mediaSeconds=None)
    metadata=audio_info(target)
    if original_type(metadata)!='audio/mpeg': raise RuntimeError('FFmpeg output is not a valid MP3.')
    actual=metadata['duration']
    if actual<duration-max(2,duration*.01): raise RuntimeError('Encoded MP3 is incomplete.')
    if output_meta is not None: output_meta.update(metadata)
    print(f'[Relay conversion] Validated {target.stat().st_size} bytes in {time.monotonic()-start:.1f}s',flush=True)
    return target

BASE = [ENGINE_PYTHON,'-m','yt_dlp','--ignore-config','--cache-dir',str(ROOT.parent/'extractor-cache'),'--no-colors','--socket-timeout','20']
# PATH already includes verified tool directories; explicitly select Deno and co-located FFmpeg tools.
if os.environ.get('RELAY_DENO') and providers.tool('deno'): BASE += ['--js-runtimes','deno:'+providers.tool('deno')]
if os.environ.get('RELAY_FFMPEG') and providers.tool('ffmpeg') and providers.tool('ffprobe') and Path(providers.tool('ffmpeg')).parent == Path(providers.tool('ffprobe')).parent: BASE += ['--ffmpeg-location',str(Path(providers.tool('ffmpeg')).parent)]

def retry_media(operation, job=None):
    for attempt in range(4):
        try:
            return operation()
        except (RuntimeError, OSError, http.client.HTTPException) as exc:
            if attempt == 3 or diagnose(str(exc))[0] != 'transient':
                raise
            if job: progress(job,'retrying',percent=None,speed=None,eta=None,attempt=attempt+2)
            time.sleep(.4 * 2**attempt)
            if job: progress(job,'connecting',percent=None,speed=None,eta=None)

def start_stream(factory):
    def attempt():
        iterator = factory()
        try:
            return iterator, next(iterator)
        except Exception:
            if hasattr(iterator,'close'): iterator.close()
            raise
    return retry_media(attempt)

def media_run(args,timeout,authenticated=False):
    return retry_media(lambda:run(['--retries','0','--extractor-retries','0']+args,timeout,authenticated=authenticated))

def run(args, timeout, authenticated=False):
    try:
        p = subprocess.run(BASE + (browser_args() if authenticated else []) + args, capture_output=True, text=True, encoding='utf-8', errors='replace', timeout=timeout)
    except subprocess.TimeoutExpired:
        raise RuntimeError('YouTube request timed out. Try a shorter mix or retry later.')
    if p.stderr.strip(): print(p.stderr.strip(), file=sys.stderr, flush=True)
    if p.returncode:
        detail = next((x.strip() for x in reversed(p.stderr.splitlines()) if 'ERROR:' in x), '')
        raise RuntimeError(detail[:350] or 'YouTube request failed. See the Relay server terminal for details.')
    return p.stdout

def fetch_captions(video):
    if not VIDEO_ID.fullmatch(video): raise ValueError('Invalid video ID')
    with tempfile.TemporaryDirectory(prefix='relay-captions-') as folder:
        args=['--no-playlist','--skip-download','--ignore-no-formats-error','--retries','1','--extractor-retries','1','--socket-timeout','10','--write-subs','--write-auto-subs','--sub-langs','en','--sub-format','vtt','--output',str(Path(folder)/'caption.%(ext)s'),'https://www.youtube.com/watch?v='+video]
        # Skip A/V manifest retrieval in the common case, not caption tracks or access checks.
        try:
            run(['--extractor-args','youtube:skip=hls,dash']+args,20)
        except RuntimeError:
            for incomplete in Path(folder).glob('*.vtt'):incomplete.unlink(missing_ok=True)
        files=sorted(Path(folder).glob('*.vtt'))
        if not files:
            # Preserve the original manifest path for videos whose captions require it.
            run(args,35)
            files=sorted(Path(folder).glob('*.vtt'))
        if not files: raise caption_cache.CaptionMissing('No English captions available for this video. Generate locally or import an LRC/TXT file.')
        if files[0].stat().st_size>1_000_000: raise ValueError('Caption file too large')
        return files[0].read_text(encoding='utf-8-sig',errors='replace')

def api_key():
    key = os.environ.get('YOUTUBE_API_KEY','').strip()
    file = ROOT / 'youtube-api-key.txt'
    return key or (file.read_text(encoding='utf-8-sig').strip() if file.is_file() else '')

def api_get(resource, key, **params):
    url = 'https://www.googleapis.com/youtube/v3/' + resource + '?' + urlencode(dict(params,key=key))
    try:
        with urlopen(url, timeout=25) as response: return json.load(response)
    except HTTPError as e:
        try: detail = json.load(e).get('error',{}).get('message','')
        except Exception: detail = ''
        raise RuntimeError(f'YouTube Data API HTTP {e.code}: {detail.replace(key,"[redacted]")[:250]}') from None
    except (URLError, TimeoutError): raise RuntimeError('Cannot reach the YouTube Data API. Check your internet connection.') from None

def seconds(iso):
    m = re.fullmatch(r'P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?',iso or '')
    return sum(int(x or 0)*v for x,v in zip(m.groups(),(86400,3600,60,1))) if m else 0

def published_date(e):
    import datetime
    value=e.get('upload_date') or e.get('release_date') or e.get('published_at') or ''
    try:
        if isinstance(value,str) and re.fullmatch(r'\d{8}',value): return datetime.datetime.strptime(value,'%Y%m%d').date().isoformat()
        if isinstance(value,str) and re.match(r'^\d{4}-\d{2}-\d{2}',value): return datetime.date.fromisoformat(value[:10]).isoformat()
        ts=e.get('timestamp') or e.get('release_timestamp')
        if isinstance(ts,(int,float)) and ts>0: return datetime.datetime.fromtimestamp(ts,datetime.timezone.utc).date().isoformat()
    except (ValueError,OverflowError,OSError): pass
    return ''

def music_category(e):
    categories=e.get('categories') or []
    if isinstance(categories,list) and categories:
        return 'Music' if 'Music' in categories else str(categories[0])
    return str(e.get('categoryId') or '')

def normalize_entries(entries):
    result=[]; seen=set()
    for e in entries:
        if not isinstance(e,dict): continue
        vid=e.get('id')
        if not isinstance(vid,str) or not VIDEO_ID.fullmatch(vid) or vid in seen: continue
        if e.get('live_status') in ('is_live','is_upcoming'): continue
        dur=e.get('duration')
        if not isinstance(dur,(int,float)) or not 0<=dur<1e9: dur=0
        seen.add(vid)
        result.append({'id':vid,'title':html.unescape(e.get('title') or 'Untitled'),'artist':html.unescape(e.get('channel') or e.get('uploader') or 'YouTube'),'channelId':e.get('channel_id') or '', 'duration':dur,'published':published_date(e),'musicCategory':music_category(e),'musicTrack':bool(e.get('track') and e.get('artist')),'art':f'https://i.ytimg.com/vi/{vid}/mqdefault.jpg'})
    return result

def video_metadata(video):
    if not VIDEO_ID.fullmatch(video): raise ValueError('Invalid video ID')
    with METADATA_LOCK:
        old=METADATA_CACHE.get(video)
        if old and old[0]>time.monotonic():return old[1]
    raw=media_run(['--no-playlist','--skip-download','--dump-single-json','--','https://www.youtube.com/watch?v='+video],25)
    data=json.loads(raw)
    result={'published':published_date(data),'duration':max(0,data.get('duration') or 0) if isinstance(data.get('duration'),(int,float)) else 0}
    if music_category(data): result['musicCategory']=music_category(data)
    if data.get('track') and data.get('artist'): result['musicTrack']=True
    with METADATA_LOCK:
        while len(METADATA_CACHE)>=128:METADATA_CACHE.pop(next(iter(METADATA_CACHE)))
        METADATA_CACHE[video]=(time.monotonic()+86400,result)
    return result


def channel_latest(video):
    if not VIDEO_ID.fullmatch(video): raise ValueError('Invalid video ID')
    anchor=json.loads(media_run(['--skip-download','--no-playlist','--dump-single-json','--','https://www.youtube.com/watch?v='+video],45))
    channel=anchor.get('channel_id') or ''
    if not re.fullmatch(r'UC[A-Za-z0-9_-]{22}',channel): raise ValueError('Public channel identity unavailable')
    raw=media_run(['--flat-playlist','--playlist-end','24','--skip-download','--dump-single-json','--','https://www.youtube.com/channel/'+channel+'/videos'],45)
    data=json.loads(raw)
    return normalize_entries(data.get('entries') or [])


def search_videos(q, limit=20):
    limit=max(1,min(300,int(limit)))
    key=api_key()
    if key:
        data=api_get('search',key,part='snippet',q=q,type='video',maxResults=min(50,limit))
        items=data.get('items',[])
        seen_tokens=set()
        while len(items)<limit and data.get('nextPageToken') and data['nextPageToken'] not in seen_tokens:
            token=data['nextPageToken']; seen_tokens.add(token)
            data=api_get('search',key,part='snippet',q=q,type='video',maxResults=min(50,limit-len(items)),pageToken=token)
            extra=data.get('items',[])
            if not extra: break
            items+=extra
        items=items[:limit]
        ids=[x.get('id',{}).get('videoId','') for x in items]
        ids=[x for x in ids if VIDEO_ID.fullmatch(x)]
        details={}
        if ids:
            try:
                for start in range(0,len(ids),50):
                    details.update({x['id']:(seconds(x.get('contentDetails',{}).get('duration')),x.get('snippet',{}).get('categoryId','')) for x in api_get('videos',key,part='contentDetails,snippet',id=','.join(ids[start:start+50])).get('items',[])})
            except RuntimeError as e: print('Duration lookup:',e,file=sys.stderr,flush=True)
        entries=[{'id':x.get('id',{}).get('videoId'),'title':x.get('snippet',{}).get('title'),'channel':x.get('snippet',{}).get('channelTitle'),'published_at':x.get('snippet',{}).get('publishedAt'),'channel_id':x.get('snippet',{}).get('channelId'),'duration':details.get(x.get('id',{}).get('videoId'),(0,''))[0],'categoryId':details.get(x.get('id',{}).get('videoId'),(0,''))[1],'live_status':{'live':'is_live','upcoming':'is_upcoming'}.get(x.get('snippet',{}).get('liveBroadcastContent'))} for x in items]
        return normalize_entries(entries),'YouTube Data API'
    raw=media_run(['--flat-playlist','--dump-json','--skip-download','--',f'ytsearch{limit}:{q}'],90)
    entries=[]
    for line in raw.splitlines():
        if not line.strip(): continue
        try: obj=json.loads(line)
        except ValueError: continue
        if isinstance(obj,dict):
            entries.extend(obj.get('entries') or [obj])
    result=normalize_entries(entries)
    if not result: raise RuntimeError('YouTube returned no usable videos. Check the Relay terminal for warnings, update yt-dlp, or configure the official YouTube Data API key (README).')
    return result,'yt-dlp'


PLAYLIST_ID = re.compile(r'[A-Za-z0-9_-]{10,100}')
PLAYLIST_LIMIT = 250

def normalize_playlist_results(entries):
    rows=[]; seen=set()
    for item in entries:
        if not isinstance(item,dict): continue
        # Flat search entries point to playlists, not individual videos. Never
        # treat a video with a list parameter as a playlist search result.
        raw=item.get('url') or item.get('webpage_url') or ''
        if not isinstance(raw,str): continue
        try: u=urlsplit(raw)
        except ValueError: continue
        if u.scheme!='https' or u.hostname not in ('www.youtube.com','youtube.com','m.youtube.com','music.youtube.com') or u.path!='/playlist': continue
        pid=parse_qs(u.query).get('list',[''])[0]
        if not PLAYLIST_ID.fullmatch(pid) or pid in seen: continue
        seen.add(pid)
        art=item.get('thumbnail') or ''
        if not art and isinstance(item.get('thumbnails'),list):
            art=next((t.get('url','') for t in reversed(item['thumbnails']) if isinstance(t,dict) and isinstance(t.get('url'),str) and t['url'].startswith('https://')), '')
        if not isinstance(art,str) or not art.startswith('https://'): art=''
        rows.append({'id':pid,'title':html.unescape(str(item.get('title') or 'Playlist')),'artist':html.unescape(str(item.get('channel') or item.get('uploader') or 'YouTube')),'art':art})
    return rows

def playlist_search(q):
    q=q.strip()
    if not 0<len(q)<=200: raise ValueError('Enter a search of 1–200 characters.')
    key=api_key()
    if key:
        data=api_get('search',key,part='snippet',q=q,type='playlist',maxResults=50)
        rows=[]; seen=set()
        for item in data.get('items',[]):
            pid=item.get('id',{}).get('playlistId','')
            if not PLAYLIST_ID.fullmatch(pid) or pid in seen: continue
            seen.add(pid); sn=item.get('snippet',{})
            rows.append({'id':pid,'title':html.unescape(sn.get('title') or 'Playlist'),'artist':html.unescape(sn.get('channelTitle') or 'YouTube'),'art':sn.get('thumbnails',{}).get('medium',{}).get('url','')})
        return rows
    # Public filtered search only; don't download or expand nested playlists.
    # YouTube's playlist filter is double URL encoded, as in yt-dlp's search URL extractor.
    url='https://www.youtube.com/results?'+urlencode({'search_query':q,'sp':'EgIQAw%3D%3D'})
    raw=media_run(['--flat-playlist','--skip-download','--dump-single-json','--playlist-end','50','--',url],90)
    try: data=json.loads(raw)
    except ValueError: raise RuntimeError('Playlist search returned invalid metadata. Try again later or open a public playlist link.') from None
    if not isinstance(data,dict) or not isinstance(data.get('entries'),list):
        raise RuntimeError('Playlist search returned no result list. Try a public playlist link.')
    return normalize_playlist_results(data['entries'])[:50]


def playlist_tracks(pid):
    if not isinstance(pid,str) or not PLAYLIST_ID.fullmatch(pid): raise ValueError('Invalid YouTube playlist ID')
    # Public metadata only. No credentials or retries to bypass access restrictions.
    key=api_key(); entries=[]; title='YouTube playlist'; truncated=False
    if key:
        info=api_get('playlists',key,part='snippet,contentDetails',id=pid).get('items',[])
        if not info: raise ValueError('Playlist not available')
        title=info[0].get('snippet',{}).get('title') or title
        token=None; pages=0
        while True:
            pages+=1
            params=dict(part='snippet,contentDetails',playlistId=pid,maxResults=50)
            if token: params['pageToken']=token
            data=api_get('playlistItems',key,**params)
            for item in data.get('items',[]):
                sn=item.get('snippet',{}); vid=item.get('contentDetails',{}).get('videoId','')
                if sn.get('title') in ('Private video','Deleted video'):continue
                entries.append({'id':vid,'title':sn.get('title'),'channel':sn.get('videoOwnerChannelTitle') or sn.get('channelTitle')})
            token=data.get('nextPageToken')
            if not token: break
            if pages>=5 or len(entries)>=PLAYLIST_LIMIT: truncated=True; break
        ids=[e['id'] for e in entries if isinstance(e['id'],str) and VIDEO_ID.fullmatch(e['id'])][:PLAYLIST_LIMIT]
        details={}
        for i in range(0,len(ids),50):
            for x in api_get('videos',key,part='contentDetails,snippet',id=','.join(ids[i:i+50])).get('items',[]):
                details[x['id']]=(seconds(x.get('contentDetails',{}).get('duration')),x.get('snippet',{}).get('liveBroadcastContent'))
        for e in entries:
            duration,live=details.get(e['id'],(0,None));e['duration']=duration;e['live_status']={'live':'is_live','upcoming':'is_upcoming'}.get(live)
    else:
        raw=media_run(['--flat-playlist','--skip-download','--dump-single-json','--playlist-end',str(PLAYLIST_LIMIT+1),'--','https://www.youtube.com/playlist?list='+pid],90)
        data=json.loads(raw);title=data.get('title') or title;entries=data.get('entries') or []
        truncated=len(entries)>PLAYLIST_LIMIT or (data.get('playlist_count') or 0)>PLAYLIST_LIMIT
    return {'title':html.unescape(str(title)),'results':normalize_entries(entries[:PLAYLIST_LIMIT]),'truncated':truncated,'limit':PLAYLIST_LIMIT}


EFFECT_EXPORT=threading.BoundedSemaphore(1)

class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        super().log_message(fmt, *(re.sub(r"ticket=[A-Za-z0-9_-]+","ticket=[redacted]",a) if isinstance(a,str) else a for a in args))
    def setup(self):
        if getattr(self.server,"paired",False): self.request.settimeout(30)
        super().setup()
    def send_json(self, code, obj):
        data = json.dumps(obj, ensure_ascii=False).encode('utf-8')
        self.send_response(code); self.send_header('Content-Type','application/json; charset=utf-8'); self.send_header('Cache-Control','no-store'); self.send_header('Content-Length',str(len(data))); self.end_headers(); self.wfile.write(data)
    def same_origin(self):
        origin = self.headers.get('Origin')
        return (not origin or urlsplit(origin).netloc == self.headers.get('Host')) and self.headers.get('Sec-Fetch-Site','same-origin') in ('same-origin','none')
    def remote(self): return getattr(self.server,'paired',False)
    def valid_host(self):
        host=self.headers.get('Host','').lower(); peer=self.client_address[0]
        if not self.remote(): return peer=='127.0.0.1' and host in {f'localhost:{self.server.server_port}',f'127.0.0.1:{self.server.server_port}'}
        if not (devices.private_ip(peer) or peer=='127.0.0.1'): return False
        if peer=='127.0.0.1' and CONNECT.route() and host==urlsplit(CONNECT.route()).netloc: return True
        if peer=='127.0.0.1' and (re.fullmatch(r'[a-z0-9.-]+\.ts\.net(?::443)?',host) or host==f'127.0.0.1:{self.server.server_port}' or host==f'localhost:{self.server.server_port}'): return True
        name,sep,port=host.rpartition(':'); return bool(sep and port==str(self.server.server_port) and devices.private_ip(name))
    def device_auth(self): return not self.remote() or (DEVICE_STORE is not None and DEVICE_STORE.authorized(self.headers.get('Cookie')))
    def json_body(self,limit):
        n=int(self.headers.get('Content-Length','0'))
        if not 0<n<=limit or self.headers.get('Content-Type','').split(';')[0]!='application/json': raise ValueError('Invalid body')
        value=json.loads(self.rfile.read(n))
        if not isinstance(value,dict): raise ValueError('Invalid body')
        return value
    def device_info(self):
        return {'host':not self.remote(),'paired':self.device_auth(),'enabled':DEVICE_SERVER is not None,'count':DEVICE_STORE.count() if DEVICE_STORE and self.device_auth() else 0,'links':[]}
    def do_GET(self):
        if not self.valid_host(): return self.send_json(403,{'error':'Invalid Relay host'})
        u=urlsplit(self.path)
        if u.path.startswith('/api/') and not self.same_origin(): return self.send_json(403,{'error':'Cross-origin request denied'})
        if self.remote() and not getattr(self.server,'secure',False): return self.send_json(403,{'error':'Encrypted pairing required'})
        if u.path=='/api/pair-status':
            if not self.remote() or not DEVICE_STORE or AUTH_BROWSER: return self.send_json(403,{'error':'Pairing unavailable; use guest mode on the PC.'})
            return self.send_json(200,{'ready':True})
        if u.path=='/api/devices': return self.send_json(200,self.device_info())
        if u.path=='/api/devices/connect':
            if self.remote(): return self.send_json(403,{'error':'Host only'})
            return self.send_json(200,CONNECT.status())
        if u.path.startswith('/api/') and not self.device_auth(): return self.send_json(401,{'error':'Pair this device with Relay on your computer first.'})
        if u.path in ('/api/saved-library','/api/saved-audio'):
            if self.remote():return self.send_json(403,{'error':'Host only'})
            try:
                if u.path=='/api/saved-library':return self.send_json(200,disk_library.LIBRARY.list())
                return local_music.send_audio(self,parse_qs(u.query).get('id',[''])[0],disk_library.LIBRARY)
            except Exception as e:return self.send_json(500,{'error':'Disk library unavailable: '+str(e)})
        if u.path in ('/api/local-library','/api/local-audio'):
            if self.remote(): return self.send_json(403,{'error':'Host only'})
            if u.path=='/api/local-library':return self.send_json(200,local_music.CATALOG.listing())
            return local_music.send_audio(self,parse_qs(u.query).get('id',[''])[0])
        if u.path=='/api/transfer-status':
            if self.remote(): return self.send_json(403,{'error':'Host only'})
            with TRANSFER_LOCK: snapshot=dict(TRANSFER_STATE)
            return self.send_json(200,snapshot)
        if u.path=='/api/connection':
            return self.send_json(200,{'version':'5.21.1','addresses':([CONNECT.route()] if CONNECT.status()['connected'] else [])+[f'https://{ip}:{DEVICE_PORT}' for ip in devices.addresses()], 'shares':len(SHARES.prune()) if SHARES else 0})
        if u.path=='/api/audio-shares': return self.send_json(200,{'tracks':SHARES.prune() if SHARES else []})
        if u.path=='/api/stream-status':
            query=parse_qs(u.query);vid=query.get('id',[''])[0];ticket=query.get('ticket',[''])[0];mode=query.get('mode',[''])[0]
            if mode not in ('webm','m4a','mp3') or not valid_ticket(ticket,vid,self.headers.get('Cookie') if self.remote() else None):return self.send_json(403,{'error':'Invalid stream ticket'})
            with TICKET_LOCK: detail=dict(STREAM_ERRORS.get((ticket,mode),{}))
            return self.send_json(200,detail)
        if u.path=='/api/stream':
            vid=parse_qs(u.query).get('id',[''])[0]
            ticket=parse_qs(u.query).get('ticket',[''])[0]
            authorized=self.headers.get('X-Relay-Authorized')=='true' or valid_ticket(ticket,vid,self.headers.get('Cookie') if self.remote() else None)
            if not VIDEO_ID.fullmatch(vid) or not authorized: return self.send_json(400,{'error':'Invalid stream or missing authorization confirmation.'})
            # Local native browser playback can seek using real upstream byte ranges.
            query=parse_qs(u.query); byte_range=self.headers.get('Range'); scope=self.headers.get('Cookie') if self.remote() else None
            mode=query.get('seekable',['mp3'])[0] if not self.remote() else 'mp3'
            if not self.remote() and query.get('seekable',[''])[0] in ('webm','m4a'):
                if byte_range and not media_proxy.RANGE.fullmatch(byte_range):return self.send_json(416,{'error':'Invalid byte range'})
                conn=None; started=False
                try:
                    fmt=query['seekable'][0]
                    item=media_proxy.resolve(vid,fmt,AUTH_BROWSER,lambda args:media_run(args,45,authenticated=True))
                    conn,r,mime=retry_media(lambda:media_proxy.open_audio(item,byte_range))
                    self.send_response(r.status);self.send_header('Content-Type',mime);self.send_header('Cache-Control','no-store');self.send_header('Connection','close');self.close_connection=True
                    if r.status==416:self.send_header('Content-Length','0')
                    else:self.send_header('Content-Length',r.getheader('Content-Length'))
                    self.send_header('Accept-Ranges','bytes' if r.status==206 or r.getheader('Accept-Ranges')=='bytes' else 'none')
                    cr=r.getheader('Content-Range');
                    if cr and re.fullmatch(r'bytes (?:\d+-\d+/\d+|\*/\d+)',cr):self.send_header('Content-Range',cr)
                    self.end_headers();started=True
                    if r.status!=416:
                        self.connection.settimeout(20)
                        while True:
                            chunk=r.read1(32768)
                            if not chunk:break
                            self.wfile.write(chunk)
                    return
                except (BrokenPipeError,ConnectionResetError,TimeoutError):
                    if not started:
                        try:self.send_json(502,{'error':'Native audio connection interrupted. Retry.'})
                        except OSError:pass
                    return
                except (media_proxy.Unsupported,RuntimeError,ValueError,OSError,http.client.HTTPException) as e:
                    if started:return
                    # Compatibility fallback only, never retry upstream access refusals via another route.
                    if not isinstance(e,media_proxy.Unsupported) and 'requested format is not available' not in str(e).lower():
                        code,msg=diagnose(str(e));stream_error(ticket,vid,scope,mode,code,msg);return self.send_json(502,{'error':re.sub(r'https?://[^\s]+','[URL redacted]',msg)[:350],'code':code})
                    # Do not change the representation under a seekable URL: the browser may
                    # already have native bytes cached. The client retries a separate MP3 URL.
                    stream_error(ticket,vid,scope,mode,'unsupported','Native audio is not seekable or compatible.')
                    return self.send_json(415,{'error':'Native audio unavailable; use the compatibility stream.'})
                finally:
                    if conn is not None:conn.close()
            if byte_range not in (None,'bytes=0-'): return self.send_json(416,{'error':'This stream is not seekable. Save offline to seek.'})
            ffmpeg=providers.tool('ffmpeg')
            if not ffmpeg:
                stream_error(ticket,vid,scope,'mp3','other','FFmpeg unavailable. Check Settings > Diagnostics.')
                return self.send_json(503,{'error':'FFmpeg unavailable'})
            if not STREAM.acquire(timeout=2): return self.send_json(429,{'error':'Another online stream is active. Stop it first.'})
            started=False; iterator=None
            try:
                common=BASE+browser_args()+['--no-playlist','--no-progress','--no-warnings','--retries','0','--extractor-retries','0','--fragment-retries','0','--abort-on-unavailable-fragments']
                suffix=['-o','-','--','https://www.youtube.com/watch?v='+vid]
                mime='audio/mpeg'
                if not self.remote() and parse_qs(u.query).get('format',[''])[0]=='webm':
                    try:
                        iterator,first=start_stream(lambda:streaming.native_chunks(common+['-f','bestaudio[ext=webm][acodec=opus][protocol=https]']+suffix))
                        mime='audio/webm'
                    except RuntimeError as e:
                        iterator=None
                        if 'requested format is not available' not in str(e).lower(): raise
                if iterator is None:
                    iterator,first=start_stream(lambda:streaming.chunks(common+['-f','bestaudio']+suffix,ffmpeg))
                self.connection.settimeout(20)
                self.send_response(200); self.send_header('Content-Type',mime); self.send_header('Cache-Control','no-store'); self.send_header('Accept-Ranges','none'); self.send_header('Connection','close'); self.end_headers(); started=True; self.close_connection=True
                self.wfile.write(first)
                for data in iterator: self.wfile.write(data)
            except (BrokenPipeError,ConnectionResetError,TimeoutError): pass
            except Exception as e:
                code,msg=diagnose(str(e)); msg=re.sub(r'https?://[^\s]+','[URL redacted]',msg)[:350]
                print('[Relay stream] '+msg,flush=True)
                stream_error(ticket,vid,scope,'mp3',code,msg)
                if not started:
                    try: self.send_json(502,{'error':msg,'code':code})
                    except OSError: pass
            finally:
                if iterator is not None and callable(getattr(iterator,'close',None)): iterator.close()
                STREAM.release()
            return
        if u.path=='/api/audio-share':
            if not SHARES: return self.send_json(404,{'error':'No shared audio'})
            try: row,f=SHARES.open(parse_qs(u.query).get('key',[''])[0])
            except (ValueError,FileNotFoundError): return self.send_json(404,{'error':'Share expired or removed'})
            with f:
                size=row['size']; start=0; end=size-1; partial=False
                r=self.headers.get('Range')
                etag='"'+row['sha256']+'"'
                if self.headers.get('If-Range') not in (None,etag): r=None
                if r:
                    m=re.fullmatch(r'bytes=(\d*)-(\d*)',r)
                    if m and (m[1] or m[2]):
                        if m[1]: start=int(m[1]); end=min(end,int(m[2])) if m[2] else end
                        else: start=max(0,size-int(m[2]))
                        partial=True
                    if not partial or not 0<=start<=end<size:
                        self.send_response(416); self.send_header('Content-Range',f'bytes */{size}'); self.send_header('Content-Length','0'); self.end_headers(); return
                count=end-start+1
                transfer_id=__import__('secrets').token_hex(8); transfer_start=time.monotonic(); total=size; segment=count
                def report(sent,stage):
                    if self.remote():
                        with TRANSFER_LOCK:
                            if stage=='sending' and sent==0 or TRANSFER_STATE.get('id')==transfer_id:
                                elapsed=max(.001,time.monotonic()-transfer_start); rate=sent/elapsed; sent+=start
                                TRANSFER_STATE.update(id=transfer_id,title=row['title'],sent=sent,total=total,stage=stage,speed=rate,eta=(total-sent)/rate if rate>0 else None)
                report(0,'sending')
                self.send_response(206 if partial else 200); self.send_header('Content-Type',row['mime']); self.send_header('Content-Length',str(count)); self.send_header('Accept-Ranges','bytes'); self.send_header('ETag',etag); self.send_header('Cache-Control','no-store')
                if partial: self.send_header('Content-Range',f'bytes {start}-{end}/{size}')
                self.end_headers()
                try:
                    f.seek(start)
                    while count:
                        data=f.read(min(65536,count))
                        if not data: break
                        self.wfile.write(data); count-=len(data); report(segment-count,"sending")
                    report(segment-count,"sent" if count==0 else "interrupted")
                except OSError: report(segment-count,"interrupted")
            return
        if u.path=='/api/sync': return self.send_json(200,DEVICE_STORE.sync() if DEVICE_STORE else {'rows':[]})
        if u.path == '/api/captions':
            video=parse_qs(u.query).get('video',[''])[0]
            if not VIDEO_ID.fullmatch(video): return self.send_json(400,{'error':'Invalid video ID'})
            try: self.send_json(200,{'vtt':CAPTION_CACHE.get('yt:'+video,lambda:fetch_captions(video)),'source':'video captions'})
            except caption_cache.CaptionMissing as e: self.send_json(404,{'error':str(e),'code':'no_captions'})
            except (caption_cache.CaptionBusy,TimeoutError) as e: self.send_json(429,{'error':str(e) or 'Caption lookup busy. Try again shortly.'})
            except (ValueError,RuntimeError,OSError) as e: self.send_json(502,{'error':'Caption retrieval failed: '+str(e)[:300]})
            return
        if u.path == '/api/caption-engine':
            return self.send_json(200,{'ready':local_captions.ready(ROOT.parent),'remoteEnabled':(ROOT.parent/'speech'/'allow-paired.txt').is_file()})
        if u.path in ('/api/playlist-search','/api/playlist-tracks'):
            if not self.same_origin(): return self.send_json(403,{'error':'Cross-origin request denied'})
            if not SEARCH.acquire(False): return self.send_json(429,{'error':'Search busy. Try again shortly.'})
            try:
                params=parse_qs(u.query)
                if u.path=='/api/playlist-search':
                    q=params.get('q',[''])[0].strip()
                    if not 0<len(q)<=200: raise ValueError('Enter a search of 1–200 characters.')
                    return self.send_json(200,{'results':playlist_search(q)})
                return self.send_json(200,playlist_tracks(params.get('id',[''])[0]))
            except (ValueError,RuntimeError,TypeError) as e: return self.send_json(502,{'error':str(e)})
            finally: SEARCH.release()
        if u.path == '/api/video-metadata':
            if not self.same_origin(): return self.send_json(403,{'error':'Cross-origin request denied'})
            if not METADATA.acquire(False): return self.send_json(429,{'error':'Metadata busy'})
            try: return self.send_json(200,video_metadata(parse_qs(u.query).get('video',[''])[0]))
            except (ValueError,RuntimeError,TypeError,OSError) as e: return self.send_json(502,{'error':str(e)[:300]})
            finally: METADATA.release()
        if u.path == '/api/channel-latest':
            if not self.same_origin(): return self.send_json(403,{'error':'Cross-origin request denied'})
            if not SEARCH.acquire(False): return self.send_json(429,{'error':'Search busy. Try again shortly.'})
            try: return self.send_json(200,{'results':channel_latest(parse_qs(u.query).get('video',[''])[0])})
            except (ValueError,RuntimeError,TypeError,OSError) as e: return self.send_json(502,{'error':str(e)[:300]})
            finally: SEARCH.release()
        if u.path == '/api/search':
            if not self.same_origin(): return self.send_json(403,{'error':'Cross-origin request denied'})
            q = parse_qs(u.query).get('q',[''])[0].strip()
            if not q or len(q)>200: return self.send_json(400,{'error':'Enter a search of 1–200 characters.'})
            if not SEARCH.acquire(False): return self.send_json(429,{'error':'Search busy. Try again shortly.'})
            try:
                limit=parse_qs(u.query).get('limit',['20'])[0]
                result, provider = search_videos(q,int(limit))
                self.send_json(200,{'results':result,'provider':provider})
            except (RuntimeError, ValueError) as e: self.send_json(502,{'error':str(e)})
            finally: SEARCH.release()
            return
        if u.path == '/api/progress':
            if not self.same_origin(): return self.send_json(403,{'error':'Cross-origin request denied'})
            job=parse_qs(u.query).get('job',[''])[0]
            if not JOB_ID.fullmatch(job): return self.send_json(400,{'error':'Invalid job ID'})
            with JOB_LOCK: state=dict(JOBS.get(job,{}))
            if not state: return self.send_json(404,{'error':'Job not started or expired'})
            state['elapsed']=max(0,time.monotonic()-state.pop('started')); state.pop('updated',None)
            return self.send_json(200,state)
        if u.path == '/api/health':
            return self.send_json(200,{k:v for k,v in diagnostics().items() if not self.remote() or not k.endswith('Path')})
        name = 'index.html' if u.path=='/' else u.path.lstrip('/')
        if name not in FILES: return self.send_json(404,{'error':'Not found'})
        data=(ROOT/name).read_bytes(); typ=mimetypes.guess_type(name)[0] or 'application/octet-stream'
        self.send_response(200); self.send_header('Content-Type',typ); self.send_header('Content-Length',str(len(data))); self.send_header('Cache-Control','no-store, max-age=0'); self.end_headers(); self.wfile.write(data)
    def do_POST(self):
        if not self.valid_host() or not self.same_origin(): return self.send_json(403,{'error':'Invalid host or cross-origin request denied'})
        if self.path=='/api/pair':
            if not self.remote() or not getattr(self.server,'secure',False) or AUTH_BROWSER or not DEVICE_STORE: return self.send_json(403,{'error':'Pairing not available'})
            try: data=self.json_body(4096); token=DEVICE_STORE.pair(data.get('code'),data.get('name'))
            except (ValueError,TypeError,OSError): return self.send_json(400,{'error':'Invalid pairing request'})
            if not token: return self.send_json(403,{'error':'Pairing link invalid, used or expired. Generate a new link on the computer.'})
            self.send_response(200); self.send_header('Content-Type','application/json'); self.send_header('Cache-Control','no-store'); self.send_header('Set-Cookie','relay_device='+token+'; Path=/; HttpOnly; SameSite=Strict; Max-Age=31536000'+'; Secure'); self.end_headers(); self.wfile.write(b'{"paired":true}'); return
        if self.remote() and not getattr(self.server,'secure',False): return self.send_json(403,{'error':'Encrypted pairing required'})
        if not self.device_auth(): return self.send_json(401,{'error':'Pair this device first.'})
        if self.path=='/api/generate-captions':
            if self.headers.get('X-Relay-Library')!='1':return self.send_json(403,{'error':'Explicit Relay request required'})
            if self.remote() and not (ROOT.parent/'speech'/'allow-paired.txt').is_file():return self.send_json(403,{'error':'Enable paired transcription on your PC first (see README).'})
            try:
                data=self.json_body(16384); ident=data.get('id')
                if not isinstance(ident,str) or not 0<len(ident)<=8192:raise ValueError('Invalid track.')
                if self.remote() and not re.fullmatch(r'yt-[A-Za-z0-9_-]{11}',ident):raise ValueError('Paired transcription requires a matching downloaded YouTube track on the PC.')
                catalog=local_music.CATALOG if data.get('local') is True and not self.remote() else disk_library.LIBRARY
                try: source,_,_=catalog.open(ident)
                except (OSError,ValueError):return self.send_json(404,{'error':'Download or sync this track to the PC first.'})
                with source:
                    value=local_captions.transcribe(ROOT.parent,source,providers.tool('ffmpeg'),CAPTION_CACHE,
                        force=data.get('force') is True,filter_bass=data.get('filterBass') is True,language=data.get('language','auto'))
                return self.send_json(200,{'vtt':value,'source':'local AI transcription'})
            except BlockingIOError as e:return self.send_json(429,{'error':str(e)})
            except (ValueError,RuntimeError,OSError) as e:return self.send_json(400,{'error':str(e)[:300]})
        if self.path in ('/api/pc-connect','/api/pc-receive'):
            if self.remote() or self.headers.get('X-Relay-Library')!='1':return self.send_json(403,{'error':'Host only'})
            try:
                data=self.json_body(8192)
                result=pc_transfer.connect(data.get('link')) if self.path=='/api/pc-connect' else pc_transfer.receive(data.get('session'),data.get('key'),data.get('budget'),disk_library.LIBRARY)
                return self.send_json(200,result)
            except (ValueError,RuntimeError,OSError,TypeError,KeyError,http.client.HTTPException) as e:return self.send_json(400,{'error':str(e)[:300]})
        if self.path=='/api/export-adjusted':
            if self.remote() or self.headers.get('X-Relay-Library')!='1':return self.send_json(403,{'error':'Host only'})
            started=False
            if not EFFECT_EXPORT.acquire(False):return self.send_json(429,{'error':'Another adjusted export is running'})
            try:
                n=int(self.headers.get('Content-Length','0'));raw=self.headers.get('X-Relay-Effects','')
                if not 0<n<=effect_export.MAX_INPUT or len(raw)>1024 or self.headers.get('Content-Type')!='application/octet-stream':raise ValueError('Invalid export or input exceeds 512 MB')
                opts=effect_export.settings(json.loads(raw));self.connection.settimeout(120)
                with tempfile.TemporaryDirectory(prefix='relay-adjusted-') as folder:
                    source=Path(folder)/'input.audio';output=Path(folder)/'adjusted.mp3'
                    with source.open('wb') as f:
                        left=n
                        while left:
                            block=self.rfile.read(min(left,65536))
                            if not block:raise ValueError('Incomplete input audio')
                            f.write(block);left-=len(block)
                    effect_export.render(providers.tool('ffmpeg'),source,output,opts)
                    started=True;self.send_response(200);self.send_header('Content-Type','audio/mpeg');self.send_header('Content-Length',str(output.stat().st_size));self.send_header('Cache-Control','no-store');self.end_headers()
                    with output.open('rb') as f:shutil.copyfileobj(f,self.wfile,65536)
                    return
            except Exception as e:
                if not started:return self.send_json(400,{'error':str(e)[:300]})
                return
            finally:EFFECT_EXPORT.release()
        if self.path in ('/api/saved-write','/api/saved-remove'):
            if self.remote() or self.headers.get('X-Relay-Library')!='1':return self.send_json(403,{'error':'Host only'})
            try:
                if self.path=='/api/saved-remove':
                    disk_library.LIBRARY.remove(self.json_body(disk_library.MAX_META).get('ids'));return self.send_json(200,{'ok':True})
                n=int(self.headers.get('Content-Length','0'));m=int(self.headers.get('X-Relay-Metadata-Bytes','0'))
                if not 0<m<=disk_library.MAX_META or not 0<=n-m<=disk_library.MAX_FILE or self.headers.get('Content-Type')!='application/octet-stream':raise ValueError('Invalid disk write')
                self.connection.settimeout(120);meta=json.loads(self.rfile.read(m))
                return self.send_json(200,{'entry':disk_library.LIBRARY.save(meta,self.rfile,n-m)})
            except Exception as e:return self.send_json(400,{'error':str(e)})
        if self.path=='/api/track-level':
            if self.remote():return self.send_json(403,{'error':'Host only'})
            try:n=int(self.headers.get('Content-Length','0'))
            except ValueError:return self.send_json(400,{'error':'Invalid sample'})
            if not 0<n<=8*1024*1024 or self.headers.get('Content-Type')!='application/octet-stream':return self.send_json(400,{'error':'Invalid sample'})
            if not LEVEL.acquire(False):return self.send_json(429,{'error':'Audio analysis busy'})
            try:
                self.connection.settimeout(3)
                data=self.rfile.read(n)
                return self.send_json(200,{'gain':track_level.analyze(providers.tool('ffmpeg'),data) if len(data)==n else 1})
            except OSError:return
            finally:LEVEL.release()
        if self.path=='/api/local-scan':
            if self.remote():return self.send_json(403,{'error':'Host only'})
            try:self.json_body(4096)
            except (ValueError,TypeError):return self.send_json(400,{'error':'Invalid request'})
            local_music.CATALOG.begin();return self.send_json(202,{'scanning':True})
        if self.path=='/api/stream-warm':
            if self.remote():return self.send_json(403,{'error':'Host only'})
            try:
                data=self.json_body(4096);vid=data.get('id','');fmt=data.get('format','')
                if not isinstance(vid,str) or not VIDEO_ID.fullmatch(vid) or fmt not in ('webm','m4a') or data.get('authorized') is not True:raise ValueError()
            except (ValueError,TypeError,AttributeError):return self.send_json(400,{'error':'Invalid warm request'})
            if not WARM.acquire(False):return self.send_json(429,{'error':'Audio preparation busy'})
            try:
                media_proxy.resolve(vid,fmt,AUTH_BROWSER,lambda args:media_run(args,45,authenticated=True))
                return self.send_json(200,{'ready':True})
            except (RuntimeError,ValueError,OSError):return self.send_json(502,{'ready':False})
            finally:WARM.release()
        if self.path=='/api/stream-ticket':
            try:
                data=self.json_body(4096); vid=data.get('id','')
                if not isinstance(vid,str) or not VIDEO_ID.fullmatch(vid) or data.get('authorized') is not True: raise ValueError()
                return self.send_json(200,{'ticket':stream_ticket(vid,self.headers.get('Cookie') if self.remote() else None)})
            except (ValueError,TypeError): return self.send_json(400,{'error':'Invalid video or missing authorization'})
        if self.path=='/api/nearby-devices':
            if self.remote():return self.send_json(403,{'error':'Host only'})
            try:self.json_body(4096);return self.send_json(200,{'bluetooth':nearby.paired_devices()})
            except (ValueError,OSError,RuntimeError):return self.send_json(400,{'error':'Cannot list paired Bluetooth devices'})
        if self.path=='/api/nearby-inventory':
            if self.remote():return self.send_json(403,{'error':'Host only'})
            try:
                data=self.json_body(4096);mode=data.get('mode')
                if mode=='usb':inventory=transfers.read_usb_inventory()
                elif mode=='bluetooth':inventory=nearby.inventory(data.get('address',''))
                else:raise ValueError('Invalid nearby mode')
                return self.send_json(200,{'inventory':inventory})
            except (ValueError,OSError,RuntimeError,TypeError) as e:return self.send_json(400,{'error':str(e)[:300]})
        if self.path=='/api/nearby-send':
            if self.remote() or not SHARES:return self.send_json(403,{'error':'Host only'})
            try:
                data=self.json_body(2000000);mode=data.get('mode')
                if mode not in ('usb','bluetooth'):raise ValueError('Invalid nearby mode')
                if mode=='usb':
                    fresh=transfers.read_usb_inventory()
                    if not fresh or fresh.get('deviceId')!=data.get('deviceId') or fresh.get('usbTarget')!=data.get('target'):raise ValueError('Connected phone changed; retry sync')
                folder,bundle=transfers.bundle_stage(SHARES,data.get('keys'),ROOT.parent/'transfer-exports',data.get('metadata',[]),additive=mode=='usb',device_id=data.get('deviceId') if mode=='usb' else None)
                if mode=='usb':
                    transfers.copy_usb(folder,data.get('target'));result={'requested':True,'bundle':bundle.name}
                else:
                    result=nearby.send_bundle(data.get('address',''),bundle)
                return self.send_json(200,result)
            except (ValueError,OSError,RuntimeError,TypeError) as e:return self.send_json(400,{'error':str(e)[:300]})
        if self.path in ('/api/usb-return-request','/api/usb-return-import'):
            if self.remote():return self.send_json(403,{'error':'Host only'})
            try:
                data=self.json_body(2000000);fresh=transfers.read_usb_inventory()
                if not fresh or fresh.get('deviceId')!=data.get('deviceId') or fresh.get('usbTarget')!=data.get('target') or fresh.get('usbTwoWay') is not True:raise ValueError('Connected phone changed or does not support two-way sync')
                if self.path.endswith('request'):
                    token=transfers.usb_request(fresh['usbTarget'],fresh['deviceId'],data.get('ids'),ROOT.parent/'transfer-exports')
                    return self.send_json(200,{'token':token})
                token=data.get('token');expected=fresh.get('exportBytes')
                if not isinstance(token,str) or fresh.get('lastExport')!='Relay-return-'+token+'.zip':raise ValueError('Phone has not prepared this return bundle')
                with tempfile.TemporaryDirectory(prefix='Relay-return-') as tmp:
                    path=transfers.pull_usb(fresh['usbTarget'],token,expected,tmp)
                    saved=transfers.import_usb_return(path,disk_library.LIBRARY,fresh['deviceId'],token,data.get('ids'),data.get('budget'))
                return self.send_json(200,{'tracks':saved})
            except (ValueError,OSError,RuntimeError,TypeError,KeyError,subprocess.SubprocessError,zipfile.BadZipFile) as e:return self.send_json(400,{'error':str(e)[:300]})
        if self.path=='/api/usb-inventory':
            if self.remote(): return self.send_json(403,{'error':'Host only'})
            try: self.json_body(4096)
            except (ValueError,TypeError): return self.send_json(400,{'error':'Invalid request'})
            return self.send_json(200,{'inventory':transfers.read_usb_inventory()})
        if self.path=='/api/transfer-export':
            if self.remote() or not SHARES: return self.send_json(403,{'error':'Host only'})
            try:
                data=self.json_body(2000000); mode=data.get('mode');
                if mode not in ('usb','bluetooth','folder'): raise ValueError('Invalid transfer mode')
                keys=data.get('keys'); metadata=data.get('metadata',[])
                if mode in ('usb','bluetooth'):
                    folder,_=transfers.bundle_stage(SHARES,keys,ROOT.parent/'transfer-exports',metadata); n=len(keys)
                else: folder,n=transfers.stage(SHARES,keys,ROOT.parent/'transfer-exports')
                transfers.launch_transfer(folder,mode)
                return self.send_json(200,{'count':n,'folder':str(folder)})
            except (ValueError,RuntimeError,OSError,TypeError) as e: return self.send_json(400,{'error':str(e)[:300]})
        if self.path in ('/api/audio-share','/api/audio-shares/clear'):
            if self.remote() or not SHARES: return self.send_json(403,{'error':'Only the host may share audio.'})
            try:
                if self.path.endswith('/clear'):
                    self.json_body(4096); SHARES.clear(); return self.send_json(200,{'ok':True})
                n=int(self.headers.get('Content-Length','0')); encoded=self.headers.get('X-Relay-Track','')
                if len(encoded)>12000: raise ValueError('Track metadata too large')
                track=json.loads(base64.b64decode(encoded,validate=True)); self.connection.settimeout(60)
                row=SHARES.upload(self.rfile,n,track,audio_info,original_type); return self.send_json(200,{'track':row})
            except (ValueError,RuntimeError,OSError,TypeError) as e: return self.send_json(400,{'error':str(e)[:300]})
        if self.path=='/api/sync':
            try:
                data=self.json_body(2000000); rows=data.get('rows')
                if not isinstance(rows,list) or len(rows)>500: raise ValueError('Invalid library')
                return self.send_json(200,DEVICE_STORE.sync(rows) if DEVICE_STORE else {'rows':[]})
            except (ValueError,TypeError,OSError): return self.send_json(400,{'error':'Could not sync library'})
        if self.path.startswith('/api/devices/'):
            if self.remote() or AUTH_BROWSER or not DEVICE_STORE: return self.send_json(403,{'error':'Manage devices on your computer in guest mode.'})
            try:
                data=self.json_body(4096)
                if self.path=='/api/devices/connect':
                    if data.get('enabled') is False: CONNECT.disable(); return self.send_json(200,CONNECT.status())
                    enable_devices(); CONNECT.configure(data.get('url',''),data.get('key','')); DEVICE_STORE.set_enabled(True); return self.send_json(200,CONNECT.status())
                if self.path=='/api/devices/invite':
                    enable_devices(); DEVICE_STORE.set_enabled(True); code=DEVICE_STORE.invite(); info=self.device_info(); info['code']=code; _,fp=tls_identity(); info['links']=[f'https://{ip}:{DEVICE_PORT}/#pair={code}&pin={fp}' for ip in devices.addresses()]; info['qr']=[base64.b64encode(invite_qr(link).encode()).decode() for link in info['links']]; ips=[urlsplit(link).hostname for link in info['links']][:6]; info['autoLink']=(info['links'][0]+'&alt='+','.join(ips[1:])) if len(ips)>1 else (info['links'][0] if ips else ''); info['autoQR']=base64.b64encode(invite_qr(info['autoLink']).encode()).decode() if info['autoLink'] else ''; route=CONNECT.route() if CONNECT.status()['connected'] else ''; info['internetLink']=route+'/#pair='+code+'&pin='+fp+('&alt='+','.join(ips[:5]) if ips else '') if route else ''; info['internetQR']=base64.b64encode(invite_qr(info['internetLink']).encode()).decode() if route else ''; return self.send_json(200,info)
                if self.path=='/api/devices/disable': CONNECT.disable(); disable_devices(); DEVICE_STORE.set_enabled(False); return self.send_json(200,self.device_info())
                if self.path=='/api/devices/revoke': DEVICE_STORE.revoke(); return self.send_json(200,self.device_info())
            except (OSError,ValueError,TypeError) as e: return self.send_json(400,{'error':f'Device setup failed: {e}'})
            return self.send_json(404,{'error':'Not found'})
        if self.path != '/api/mp3': return self.send_json(404,{'error':'Not found'})
        try:
            n=int(self.headers.get('Content-Length','0'))
            if not 0<n<=4096 or self.headers.get('Content-Type','').split(';')[0]!='application/json': raise ValueError()
            data=json.loads(self.rfile.read(n)); vid=data['id']; quality=int(data['quality']); limit=int(data['limit']); job=data.get('job'); provider=data.get('provider','local'); mode=data.get('mode','mp3'); supported=data.get('supported',[])
            if job is not None and (not isinstance(job,str) or not JOB_ID.fullmatch(job)): raise ValueError()
            if mode not in ('auto','mp3') or not isinstance(supported,list) or any(x not in ('audio/webm','audio/ogg','audio/mp4','audio/mpeg') for x in supported) or provider != 'local' or not isinstance(vid,str) or not VIDEO_ID.fullmatch(vid) or quality not in (64,96,128,192) or not 20<=limit<=500 or data.get('authorized') is not True: raise ValueError()
        except (KeyError,ValueError,TypeError,AttributeError): return self.send_json(400,{'error':'Invalid request or missing authorization confirmation.'})
        if not DOWNLOAD.acquire(False): return self.send_json(429,{'error':'Download slots are busy. Try again after a download finishes.'})
        begin_job(job,vid)
        progress(job,'preparing',provider=provider)
        print(f'[Relay download] Started job {job or "none"} via {provider}',flush=True)
        response_started=False
        try:
            with tempfile.TemporaryDirectory(prefix='relay-audio-') as d:
                mime='audio/mpeg'; source_meta=None; output_meta=None; skipped=False
                url='https://www.youtube.com/watch?v='+vid
                # One extractor process performs the duration filter, metadata report and fetch.
                # The report contains only public technical fields, never source URLs or cookies.
                # If a stream was resolved recently, skip a second extractor startup.
                fast=retry_media(lambda:media_proxy.save_cached(vid,AUTH_BROWSER,d,limit*1000000,supported,lambda stage,**fields:progress(job,stage,**fields)),job) if mode=='auto' and not self.remote() else None
                if fast:
                    source,dur=fast
                else:
                    download_args=download_options(d, url)
                    info=retry_media(lambda:run_with_progress(download_args,job,1800),job)
                    dur=source_hint(info)['duration'] if info else None
                    candidates=[p for p in Path(d).glob('source.*') if p.is_file() and p.suffix not in ('.part','.ytdl','.tmp') and p.name.count('.')==1]
                    if len(candidates)!=1: raise RuntimeError('Download did not produce a single completed source audio file.')
                    source=candidates[0]
                path,mime,source_meta,output_meta,skipped=process_local_audio(source,d,quality,limit,job,dur,mode,supported)
                if not path.is_file(): raise RuntimeError('Processing did not produce audio.')
                size=path.stat().st_size
                if not 0<size<=limit*1000000: raise RuntimeError('Audio exceeds the storage limit.')
                progress(job,'transferring',percent=None,downloaded=0,total=size,speed=None,eta=None,sourceAudio=source_meta,outputAudio=output_meta,conversionSkipped=skipped)
                response_started=True
                self.send_response(200); self.send_header('Content-Type',mime); self.send_header('X-Relay-Audio',json.dumps({'source':source_meta,'output':output_meta,'skipped':skipped},separators=(',',':'),ensure_ascii=True)); self.send_header('Content-Length',str(size)); self.send_header('Cache-Control','no-store'); self.end_headers()
                with path.open('rb') as f: shutil.copyfileobj(f,self.wfile,65536)
                progress(job,'sent',percent=100,downloaded=size,total=size)
        except Exception as e:
            # A failed upstream request must not silently close the browser's POST.
            # Once audio headers were sent, a second HTTP response is not valid.
            if response_started:
                message='Audio transfer to the browser was interrupted. The previous cached mix is unchanged.'
                code='transfer_interrupted'
            elif isinstance(e,(RuntimeError,ValueError,OSError,http.client.HTTPException)):
                code,message=diagnose(str(e))
            else:
                code='internal_error'; message=f'Relay internal download error ({type(e).__name__}). See the terminal.'
            message=re.sub(r'https?://[^\s\"<>]+','[URL redacted]',message)[:350]
            print(f'[Relay download] Failed job {job or "none"}: {type(e).__name__}: {message}',flush=True)
            progress(job,'failed',error=message,code=code,percent=None,speed=None,eta=None)
            if not response_started:
                try: self.send_json(502,{'error':message,'code':code})
                except OSError: pass
            else: self.close_connection=True
        finally: DOWNLOAD.release()

def create_local_server(host='127.0.0.1', port=8765, youtube_browser=None):
    """Bind and initialize before the GUI navigates. Standalone mode uses this too."""
    global AUTH_BROWSER, DEVICE_STORE, SHARES
    if host!='127.0.0.1': raise ValueError('Use Settings > Devices for authenticated LAN access.')
    listener=ThreadingHTTPServer((host,port),Handler)
    try:
        AUTH_BROWSER=youtube_browser
        if AUTH_BROWSER: print(f'Optional local browser-session mode: {AUTH_BROWSER}. No cookie file is exported. Only authorized downloads. Account restrictions are possible.',flush=True)
        if not providers.tool('deno') and not shutil.which('node'): print('NOTICE: No Deno or Node runtime detected. See the official yt-dlp EJS dependency guide in README.',flush=True)
        if not providers.tool('ffmpeg') or not providers.tool('ffprobe'): print('WARNING: FFmpeg/ffprobe missing. Search still works; MP3 conversion requires both.',flush=True)
        DEVICE_STORE=devices.DeviceStore(ROOT.parent/'device-state.json')
        migration=ROOT.parent/'tls-pairing-v1'
        if not migration.exists():
            DEVICE_STORE.revoke(); DEVICE_STORE.set_enabled(False); migration.write_text('TLS only',encoding='ascii')
        SHARES=shares.Shares(ROOT.parent/'audio-shares'); SHARES.prune()
        def expire_shares():
            while True:
                time.sleep(300); SHARES.prune(); transfers.prune(ROOT.parent/"transfer-exports")
        threading.Thread(target=expire_shares,daemon=True).start()
        if DEVICE_STORE.data.get('enabled') and not AUTH_BROWSER:
            if os.name=='nt':threading.Thread(target=devices.addresses,daemon=True).start()
            try: enable_devices(); CONNECT.start(); print(f'Paired device access enabled on private network port {DEVICE_PORT}.',flush=True)
            except OSError as e: print(f'Device listener unavailable: {e}',flush=True)
        print(f'Relay Music 5.21.1: http://{host}:{listener.server_port}',flush=True)
        return listener
    except BaseException:
        listener.server_close()
        raise

if __name__=='__main__':
    p=argparse.ArgumentParser(); p.add_argument('--port',type=int,default=8765); p.add_argument('--host',default='127.0.0.1'); p.add_argument('--youtube-browser',choices=('firefox','chrome','edge')); args=p.parse_args()
    if args.host!='127.0.0.1': p.error('Use Settings > Devices for authenticated LAN access.')
    if importlib.util.find_spec('yt_dlp') is None: sys.exit('Install dependencies: python -m pip install -U "yt-dlp[default]"')
    with create_local_server(args.host,args.port,args.youtube_browser) as listener:
        listener.serve_forever()
