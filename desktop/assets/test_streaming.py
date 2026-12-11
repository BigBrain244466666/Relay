import unittest,sys,tempfile,subprocess,pathlib,shutil
import streaming
@unittest.skipUnless(shutil.which('ffmpeg') and shutil.which('ffprobe'),'FFmpeg unavailable')
class StreamingTests(unittest.TestCase):
    def test_real_stream(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d)/'input.wav'
            subprocess.run(['ffmpeg','-v','error','-f','lavfi','-i','sine=frequency=440:duration=1','-y',str(p)],check=True)
            data=b''.join(streaming.chunks([sys.executable,'-c','import sys; sys.stdout.buffer.write(open(sys.argv[1],"rb").read())',str(p)],'ffmpeg',timeout=10))
            self.assertGreater(len(data),1000)
            o=pathlib.Path(d)/'out.mp3';o.write_bytes(data)
            r=subprocess.check_output(['ffprobe','-v','error','-show_entries','stream=codec_name','-of','csv=p=0',str(o)])
            self.assertIn(b'mp3',r)
    def test_refusal(self):
        with self.assertRaisesRegex(RuntimeError,'403'):
            list(streaming.chunks([sys.executable,'-c','import sys; print("HTTP Error 403: Forbidden",file=sys.stderr); sys.exit(1)'],'ffmpeg',timeout=10))
