import sys, unittest, tempfile, subprocess, shutil
from pathlib import Path
from unittest.mock import patch
import server, streaming

class FastAudio(unittest.TestCase):
    def test_native_stream_preserves_bytes(self):
        original=b'\x1a\x45\xdf\xa3'+b'original audio'*4000
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'sample.webm';p.write_bytes(original)
            cmd=[sys.executable,'-c','import sys; sys.stdout.buffer.write(open(sys.argv[1],"rb").read())',str(p)]
            self.assertEqual(b''.join(streaming.native_chunks(cmd,timeout=5)),original)
    def test_native_refusal(self):
        with self.assertRaisesRegex(RuntimeError,'403'):
            list(streaming.native_chunks([sys.executable,'-c','import sys; print("HTTP 403 Forbidden",file=sys.stderr); sys.exit(1)'],timeout=5))
    def test_one_process_download_options(self):
        args=server.download_options('/tmp','https://www.youtube.com/watch?v=abcdefghijk')
        self.assertIn('--no-simulate',args);self.assertIn('!is_live & duration > 0',args)
        self.assertIn('--max-filesize',args);self.assertNotIn('--load-info-json',args)
        self.assertEqual(server.source_hint({'duration':10,'abr':80})['size'],100000)
        for info in (None,{}, {'duration':0},{'duration':10,'is_live':True}):
            with self.assertRaises(RuntimeError):server.source_hint(info)
    def test_progress_metadata(self):
        code='print(\'RELAY_INFO {"duration":10,"abr":80}\')'
        with patch.object(server,'BASE',[sys.executable,'-c',code]):
            self.assertEqual(server.run_with_progress([],None,5)['duration'],10)
    @unittest.skipUnless(shutil.which('ffmpeg') and shutil.which('ffprobe'),'FFmpeg unavailable')
    def test_conversion_only_two_probes(self):
        with tempfile.TemporaryDirectory() as d:
            src=Path(d)/'source.webm'
            subprocess.run(['ffmpeg','-v','error','-f','lavfi','-i','sine=duration=3','-c:a','libopus',str(src)],check=True)
            with patch.object(server,'audio_info',wraps=server.audio_info) as probe:
                _,mime,_,out,skip=server.process_local_audio(src,d,128,20,None,3,'mp3',[])
                self.assertEqual(probe.call_count,2);self.assertEqual(mime,'audio/mpeg');self.assertEqual(out['codec'],'mp3');self.assertFalse(skip)
