"""Real CLI smoke test, no audio endpoint required; generated PCM signal only."""
import io,json,math,subprocess,sys,wave,struct
from pathlib import Path
exe=Path(sys.argv[1]).resolve()
buf=io.BytesIO()
with wave.open(buf,'wb') as w:
    w.setparams((1,2,8000,0,'NONE',''))
    w.writeframes(b''.join(struct.pack('<h',int(12000*math.sin(i*.2))) for i in range(16000)))
r=subprocess.run([str(exe),'analyze-prefix'],input=buf.getvalue(),capture_output=True,timeout=10,check=True)
gain=json.loads(r.stdout)['gain']
assert .4<gain<.7,gain
r=subprocess.run([str(exe),'analyze-prefix'],input=b'invalid',capture_output=True,timeout=10)
assert r.returncode!=0
print('Real native gain and invalid-input smoke test passed',gain)
