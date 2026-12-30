"""Device-free Alpha 1.3 integration checks of the external decoder contract.
Does not compile or exercise the Rust wrapper."""
import hashlib
import pathlib
import subprocess
import tempfile
import unittest
import wave

class DecoderContract(unittest.TestCase):
    def test_webm_and_ogg_opus_mislabeled_mp3(self):
        for container in ("webm", "ogg"):
            with self.subTest(container=container), tempfile.TemporaryDirectory() as d:
                p = pathlib.Path(d)
                src, out = p / "fixture.mp3", p / "decoded.wav"
                subprocess.run(["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error",
                                "-f", "lavfi", "-i", "anullsrc=r=48000:cl=mono",
                                "-t", "0.25", "-c:a", "libopus", "-f", container, str(src)], check=True)
                original = hashlib.sha256(src.read_bytes()).digest()
                self.assertTrue(src.read_bytes().startswith(bytes.fromhex("1a45dfa3") if container == "webm" else b"OggS"))
                subprocess.run(["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error",
                                "-protocol_whitelist", "file,pipe", "-i", str(src),
                                "-map", "0:a:0", "-vn", "-ac", "2", "-ar", "48000",
                                "-c:a", "pcm_s16le", "-fs", "536870912", "-f", "wav", "-n", str(out)], check=True)
                with wave.open(str(out), "rb") as f:
                    self.assertEqual(f.getframerate(), 48000)
                    self.assertEqual(f.getnchannels(), 2)
                    self.assertEqual(f.getsampwidth(), 2)
                    self.assertGreater(f.getnframes(), 0)
                self.assertEqual(hashlib.sha256(src.read_bytes()).digest(), original)

if __name__ == "__main__":
    unittest.main()
