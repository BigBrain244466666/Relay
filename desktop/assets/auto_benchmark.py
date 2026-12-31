"""Private, allowlisted file IPC enabled only by automatic benchmark launcher."""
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
ACTIONS={"ping","prepare","status","seek","measure","end","parity","finish","quit"}
PHASES={"halo_browser","halo_rust_quiet","halo_trim","halo_fft","halo_fft_fast","halo_native_lights","halo_integrated","halo_browser_repeat"}
_started=False
def start(window,quit_app):
    global _started
    if not RUN or _started:return
    _started=True
    root=pathlib.Path(RUN).resolve()
    def work():
        last=0
        while True:
            try:
                p=root/"request.json"
                if not p.exists():time.sleep(.15);continue
                if p.stat().st_size>4096:raise ValueError("Oversized benchmark request")
                req=json.loads(p.read_text(encoding="utf-8-sig"))
                ident=req.get("id")
                if type(ident) is not int or ident<=last:time.sleep(.15);continue
                last=ident
                action=req.get("action");phase=req.get("phase","")
                if action not in ACTIONS or (action=="prepare" and phase not in PHASES):raise ValueError("Invalid benchmark command")
                if action=="quit":result={"ok":True}
                else:
                    payload=json.dumps({"action":action,"phase":phase},ensure_ascii=True)
                    result=window.evaluate_js("window.relayAutoCommand ? window.relayAutoCommand("+payload+") : ({ok:false,error:'Frontend not ready'})")
                    if isinstance(result,str):result=json.loads(result)
                response={"id":ident,"result":result}
                tmp=root/"response.tmp";tmp.write_text(json.dumps(response,allow_nan=False),encoding="utf8");os.replace(tmp,root/"response.json")
                if action=="quit":quit_app();return
            except Exception as exc:
                if last:
                    try:
                        tmp=root/"response.tmp";tmp.write_text(json.dumps({"id":last,"result":{"ok":False,"error":str(exc)[:300]}}),encoding="utf8");os.replace(tmp,root/"response.json")
                    except OSError:pass
                time.sleep(.25)
            time.sleep(.1)
    threading.Thread(target=work,daemon=True,name="relay-auto-benchmark").start()
