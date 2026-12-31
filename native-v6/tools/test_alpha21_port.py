"""Device-free fallback duration/seek and source-derived UI token contract."""
import hashlib
import json
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
class PortContract(unittest.TestCase):
    def test_original_asset_and_tokens(self):
        base=ROOT/"desktop"
        ref=json.loads((base/"assets/source-reference.json").read_text(encoding="utf-8"))
        self.assertEqual(hashlib.sha256((base/"assets/relay-5.21.2-icon.svg").read_bytes()).hexdigest(),ref["sha256"]["icon.svg"])
        src=(base/"src/legacy_ui.rs").read_text(encoding="utf-8")
        for name,key in [("NAV_BREAKPOINT","nav_breakpoint"),("ROW_HEIGHT","row_intrinsic_height"),("COVER","cover_size")]:
            self.assertEqual(float(re.search(rf"{name}:f32=([\d.]+)",src).group(1)),ref["tokens"][key])
        self.assertIn("Color32::from_rgb(156,239,206)",src)
        self.assertIn("Color32::from_rgb(16,19,25)",src)
        self.assertNotIn("webview",(base/"Cargo.toml").read_text().lower())
    def test_generated_format_duration_and_seek(self):
        ff=shutil.which("ffmpeg")
        fp=shutil.which("ffprobe")
        self.assertTrue(ff and fp,"FFmpeg and FFprobe required")
        formats=[("mp3","libmp3lame"),("m4a","aac"),("flac","flac"),("ogg","libvorbis"),("wav","pcm_s16le"),("webm","libopus")]
        with tempfile.TemporaryDirectory() as td:
            for ext,codec in formats:
                with self.subTest(ext=ext):
                    p=Path(td)/f"fixture.{ext}"
                    subprocess.run([ff,"-nostdin","-v","error","-f","lavfi","-i","anullsrc=r=48000:cl=mono","-t","3","-c:a",codec,str(p)],check=True,timeout=15)
                    before=p.read_bytes()
                    d=float(subprocess.check_output([fp,"-v","error","-protocol_whitelist","file,pipe","-show_entries","format=duration","-of","default=noprint_wrappers=1:nokey=1","-i",str(p)],timeout=5))
                    self.assertAlmostEqual(d,3,delta=.4)
                    for offset in (0,1.5):
                        pcm=subprocess.check_output([ff,"-nostdin","-v","error","-ss",str(offset),"-i",str(p),"-t","0.2","-f","s16le","-ac","2","-ar","48000","pipe:1"],timeout=10)
                        self.assertGreaterEqual(len(pcm),38000)
                    self.assertEqual(p.read_bytes(),before)
if __name__=="__main__":unittest.main()
