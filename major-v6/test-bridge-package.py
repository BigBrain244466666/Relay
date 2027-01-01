"""Test the actual desktop Bridge and isolated catalogue against a packaged helper.
Default: device-free missing-file/availability checks. --device: real paused open.
"""
import argparse,ast,json,os,pathlib,sys,tempfile,wave
ap=argparse.ArgumentParser()
ap.add_argument("helper",type=pathlib.Path)
ap.add_argument("--device",action="store_true")
ap.add_argument("--launcher",type=pathlib.Path)
args=ap.parse_args()
helper=args.helper.resolve(strict=True)
assets=pathlib.Path(__file__).resolve().parent.parent/"desktop/assets"
sys.path.insert(0,str(assets))
if args.launcher:
    # Go embed stores the actual source bytes in the launcher. Match complete
    # assets, not a method name that might occur elsewhere in the executable.
    binary=args.launcher.resolve(strict=True).read_bytes()
    for name in ("desktop.py","native_output.py","app.js","auto_benchmark.py"):
        raw=(assets/name).read_bytes()
        assert raw in binary, f"Packaged launcher contains stale/missing {name}"
    print("Actual packaged launcher embeds all four corrected source assets")
with tempfile.TemporaryDirectory(prefix="relay-bridge-") as td:
    root=pathlib.Path(td)
    os.environ.update(RELAY_AUTO_DIR=td,RELAY_MUSIC_DIR=str(root/"music"),RELAY_MIGRATION_ALPHA="1",RELAY_RUST_AUDIO=str(helper),RELAY_LAUNCHER_EXE=str(helper.with_name("RelayAuto6301.exe")))
    from disk_library import LIBRARY
    from native_output import SESSION
    tree=ast.parse((assets/"desktop.py").read_text(encoding="utf8"))
    cls=next(n for n in tree.body if isinstance(n,ast.ClassDef) and n.name=="Bridge")
    ns={};exec(compile(ast.Module(body=[cls],type_ignores=[]),"desktop.py","exec"),ns)
    b=ns["Bridge"]()
    def call(action,value=None):
        r=b.native_output(action,value);assert r.get("ok"),r;return r
    try:
        d=call("available");assert d["available"] and d["benchmark_isolated"],d
        track={"id":"relay-auto-test-v1","local":False,"position":0}
        missing=b.native_output("start",track);assert not missing["ok"] and not missing["session_alive"],missing
        call("stop")
        assert not b.native_output("start",{"id":"other","local":False,"position":0})["ok"]
        os.environ["RELAY_RUST_AUDIO"]=str(root/"missing.exe")
        assert not call("available")["available"]
        assert not b.native_output("start",track)["ok"];call("stop")
        os.environ["RELAY_RUST_AUDIO"]=str(helper)
        # Real helper error reply across boundary, no audio device needed.
        try:SESSION.start_file(root/"missing.wav",0)
        except RuntimeError as e:assert SESSION.proc is None,str(e)
        else:raise AssertionError("Missing-file helper unexpectedly opened")
        call("stop")
        if args.device:
            f=root/"fixture.wav"
            with wave.open(str(f),"wb") as w:
                w.setparams((1,2,24000,0,"NONE","not compressed"));w.writeframes(bytes(24000*2*2))
            with f.open("rb") as handle:
                LIBRARY.save({"id":track["id"],"track":{"id":track["id"],"title":"Silent test"},"mime":"audio/wav","used":0},handle,f.stat().st_size)
            reply=call("start",track);assert reply["paused"] and not reply["playing"] and reply["duration"]>1 and reply["helper_pid"],reply
            assert call("status")["helper_pid"]==reply["helper_pid"]
            call("stop");assert SESSION.proc is None
            print("Actual packaged helper: isolated catalogue -> exact Bridge -> Rust paused open/status/stop passed")
        print("Packaged helper availability, missing catalogue, missing executable, invalid ID, real helper missing-file and recovery passed")
    finally:SESSION.stop()
