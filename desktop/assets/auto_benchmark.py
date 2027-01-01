"""Private, allowlisted authenticated loopback IPC enabled only by automatic benchmark launcher."""
import socket, socketserver, struct, hmac, re
import json, os, pathlib, threading, time, math, wave, array, hashlib
from disk_library import LIBRARY
RUN=os.environ.get("RELAY_AUTO_DIR")
TRACK={"id":"relay-auto-test-v1","title":"Relay diagnostic signal","artist":"Local benchmark","duration":85,"local":True,"art":""}
def setup():
    if not RUN:return
    root=pathlib.Path(RUN).resolve()
    if pathlib.Path(os.environ["RELAY_MUSIC_DIR"]).resolve()!=root/"music":raise RuntimeError("Benchmark library isolation failed")
    fixture=root/"test-signal.wav"
    # Deterministic non-musical signal: varying multi-band test tones, no user files.
    with wave.open(str(fixture),"wb") as f:
        f.setparams((1,2,24000,0,"NONE","not compressed"))
        for sec in range(85):
            block=array.array("h")
            for j in range(24000):
                t=sec+j/24000
                pulse=(.3+.7*math.exp(-6*((t*1.7)%1)))
                y=.22*pulse*math.sin(2*math.pi*73*t)+.10*math.sin(2*math.pi*337*t)+.08*math.sin(2*math.pi*(1800*t+3*t*t))
                block.append(round(y*32767))
            if os.sys.byteorder!="little":block.byteswap()
            f.writeframes(block.tobytes())
    with fixture.open("rb") as f:LIBRARY.save({"id":TRACK["id"],"track":TRACK,"mime":"audio/wav","used":0},f,fixture.stat().st_size)
    (root/"fixture.json").write_text(json.dumps({"fixture":"synthetic-test-signal-v1","sha256":hashlib.sha256(fixture.read_bytes()).hexdigest(),"duration":85,"rate":24000}),encoding="utf8")
ACTIONS={"ping","native_preflight","native_preflight_status","prepare","status","seek","measure","end","parity","finish","quit"}
PHASES={"halo_browser","halo_rust_quiet","halo_trim","halo_fft","halo_fft_fast","halo_native_lights","halo_integrated","halo_native_audio","halo_browser_repeat"}

MAX_REQUEST=4096
MAX_RESPONSE=8*1024*1024
def receive_exact(sock,n,deadline):
    data=bytearray()
    while len(data)<n:
        remaining=deadline-time.monotonic()
        if remaining<=0:raise TimeoutError("Request deadline")
        sock.settimeout(remaining)
        chunk=sock.recv(n-len(data))
        if not chunk:raise EOFError("Incomplete request")
        data.extend(chunk)
    return bytes(data)

class CommandServer(socketserver.TCPServer):
    # One serial command lane: even a retry arriving while a command is executing
    # cannot duplicate that command. Only the newest response is retained.
    allow_reuse_address=False
    request_queue_size=8
    def __init__(self,token,dispatch,quit_app):
        if not re.fullmatch(r'[0-9a-f]{64}',token):raise ValueError('Invalid benchmark token')
        self.token=token;self.dispatch=dispatch;self.quit_app=quit_app
        self.last=0;self.last_command=None;self.last_response=None;self.quitting=False
        super().__init__(('127.0.0.1',0),CommandHandler)
    def execute(self,req):
        if not isinstance(req,dict):raise ValueError('Invalid request')
        token=req.get('token')
        if not isinstance(token,str) or not hmac.compare_digest(token,self.token):raise ValueError('Unauthorized')
        ident=req.get('id');action=req.get('action');phase=req.get('phase','')
        if type(ident) is not int or not 0<ident<=9007199254740991:raise ValueError('Invalid ID')
        if not isinstance(action,str) or not isinstance(phase,str):raise ValueError('Invalid command')
        command=(action,phase)
        if ident==self.last:
            if command!=self.last_command:raise ValueError('Request ID collision')
            return self.last_response
        if ident<self.last:raise ValueError('Stale request ID')
        try:
            if action not in ACTIONS or (action=='prepare' and phase not in PHASES):
                raise ValueError('Invalid benchmark command')
            result={'ok':True} if action=='quit' else self.dispatch(action,phase)
            if not isinstance(result,dict) or not isinstance(result.get('ok'),bool):
                raise ValueError('Invalid frontend response')
            response=json.dumps({'id':ident,'result':result},allow_nan=False).encode('utf8')
            if len(response)>MAX_RESPONSE:raise ValueError('Response too large')
        except Exception as exc:
            response=json.dumps({'id':ident,'result':{'ok':False,'error':str(exc)[:300]}}).encode('utf8')
        self.last=ident;self.last_command=command;self.last_response=response
        if action=='quit':self.quitting=True
        return response

class CommandHandler(socketserver.BaseRequestHandler):
    def handle(self):
        sock=self.request
        try:
            deadline=time.monotonic()+2
            size=struct.unpack('!I',receive_exact(sock,4,deadline))[0]
            if not 0<size<=MAX_REQUEST:raise ValueError('Invalid frame size')
            req=json.loads(receive_exact(sock,size,deadline))
            response=self.server.execute(req)
            sock.settimeout(3)
            sock.sendall(struct.pack('!I',len(response))+response)
        except (OSError,EOFError,ValueError,TypeError):
            pass # No state change/cached result lost on network error.
        finally:
            if self.server.quitting:
                self.server.quitting=False
                # Quit after attempting acknowledgement, only once.
                self.server.quit_app()

_started=False
def start(window,quit_app):
    global _started
    if not RUN or _started:return
    token=os.environ.get('RELAY_AUTO_SOCKET_TOKEN','')
    def dispatch(action,phase):
        payload=json.dumps({'action':action,'phase':phase},ensure_ascii=True)
        result=window.evaluate_js("window.relayAutoCommand ? window.relayAutoCommand("+payload+") : ({ok:false,error:'Frontend not ready'})")
        return json.loads(result) if isinstance(result,str) else result
    server=CommandServer(token,dispatch,quit_app)
    try:
        # Immutable discovery metadata only; never used for requests or replies.
        root=pathlib.Path(RUN).resolve()
        with (root/'socket-endpoint.json').open('x',encoding='utf8') as f:
            json.dump({'port':server.server_address[1],'protocol':1},f)
        _started=True
        threading.Thread(target=server.serve_forever,daemon=True,name='relay-auto-socket').start()
    except Exception:
        server.server_close()
        raise
    return server
