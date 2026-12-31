"""Device-free black-box validation of the FFmpeg transport contract.
These tests exercise executable commands, not the Rust Source or sound device."""
import hashlib
import json
import pathlib
import statistics
import subprocess
import tempfile
import time
import unittest

FLAGS = ["-nostdin", "-hide_banner", "-loglevel", "error"]
PCM_BYTES = 48_000 * 2 * 2
def create(path, duration, codec, container):
    subprocess.run(["ffmpeg", *FLAGS, "-f", "lavfi", "-i", "anullsrc=r=48000:cl=mono",
                    "-t", str(duration), "-c:a", codec, "-f", container, "-n", str(path)], check=True, timeout=180)
def launch(path, offset=0):
    args = ["ffmpeg", *FLAGS, "-protocol_whitelist", "file,pipe"]
    if offset: args += ["-ss", str(offset)]
    args += ["-i", str(path), "-map", "0:a:0", "-vn", "-sn", "-dn", "-ac", "2", "-ar", "48000",
             "-c:a", "pcm_s16le", "-f", "s16le", "pipe:1"]
    return subprocess.Popen(args, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
def take(path, offset=0, count=3840):
    start=time.perf_counter()
    with launch(path,offset) as proc:
        try:
            raw=proc.stdout.read(count)
            assert len(raw)==count, (len(raw),proc.poll())
            return (time.perf_counter()-start)*1000
        finally:
            if proc.poll() is None: proc.kill()
            proc.wait(timeout=5)

class StreamingContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp=tempfile.TemporaryDirectory()
        cls.root=pathlib.Path(cls.temp.name)
        cls.long=cls.root/"two-hour-recording.mp3"
        create(cls.long,7200,"libopus","webm")
        cls.hash=hashlib.sha256(cls.long.read_bytes()).hexdigest()
    @classmethod
    def tearDownClass(cls): cls.temp.cleanup()
    def test_long_webm_seek_and_cancel(self):
        self.assertTrue(self.long.read_bytes()[:4]==bytes.fromhex("1a45dfa3"))
        duration=float(subprocess.check_output(["ffprobe","-v","error","-show_entries","format=duration","-of","default=noprint_wrappers=1:nokey=1",str(self.long)],text=True))
        self.assertGreaterEqual(duration,7199)
        print(f"Long WebM: {self.long.stat().st_size:,} compressed bytes, {duration:.3f}s, theoretical PCM bytes {duration*PCM_BYTES:,.0f}")
        timings=[take(self.long,t,PCM_BYTES//5) for t in (0,3600,7100,7199)]
        print("Long-stream first 200ms PCM / seek / cancellation ms:", [round(v,2) for v in timings])
        self.assertEqual(hashlib.sha256(self.long.read_bytes()).hexdigest(),self.hash)
    def test_compatibility(self):
        cases=[("mp3","libmp3lame","mp3"),("flac","flac","flac"),("wav","pcm_s16le","wav"),
               ("m4a","aac","mp4"),("ogg","libvorbis","ogg"),("opus","libopus","ogg"),("aac","aac","adts")]
        for ext,codec,container in cases:
            with self.subTest(ext=ext):
                p=self.root/f"fixture.{ext}";create(p,1,codec,container);take(p)
    def test_100_repeated_open_and_cancel_20_seeks(self):
        a=self.root/"stress.ogg";create(a,5,"libopus","ogg")
        timings=[take(self.long if i%2 else a) for i in range(100)]
        seeks=[take(self.long,1+(i*359)%7100) for i in range(20)]
        self.assertEqual(hashlib.sha256(self.long.read_bytes()).hexdigest(),self.hash)
        print("100 process start/read/kill timings ms (median/max):",round(statistics.median(timings),2),round(max(timings),2))
        print("20 seek/read/kill timings ms (median/max):",round(statistics.median(seeks),2),round(max(seeks),2))

if __name__=="__main__": unittest.main(verbosity=2)
