import unittest, tempfile, subprocess, shutil, os, sys, time
from pathlib import Path
from unittest.mock import patch
import server

class ConversionTests(unittest.TestCase):
    def test_real_encode_and_progress(self):
        with tempfile.TemporaryDirectory() as d:
            source=Path(d)/'source.wav'; target=Path(d)/'audio.mp3'; job='f'*32
            subprocess.run(['ffmpeg','-v','error','-f','lavfi','-i','sine=frequency=440:duration=60',str(source)],check=True)
            server.begin_job(job,'abcdefghijk')
            with patch.object(server,'progress',wraps=server.progress) as report:
                self.assertEqual(server.convert_mp3(source,target,96,20,job,60),target)
                steps=[c.kwargs for c in report.call_args_list if c.args[1]=='converting']
                self.assertTrue(any(x['encodedSeconds']>0 for x in steps))
                self.assertTrue(any(x['encodeSpeed'] and x['encodeSpeed']>0 for x in steps))
            self.assertGreater(target.stat().st_size,600000)
            self.assertEqual(server.JOBS[job]['stage'],'validating')
    def test_bad_input(self):
        with tempfile.TemporaryDirectory() as d:
            source=Path(d)/'source.wav'; source.write_text('not audio')
            with self.assertRaisesRegex(RuntimeError,'FFprobe'):
                server.convert_mp3(source,Path(d)/'audio.mp3',96,20,None,60)
    def test_idle_timeout(self):
        with tempfile.TemporaryDirectory() as d:
            source=Path(d)/'source.wav'; target=Path(d)/'audio.mp3'
            subprocess.run(['ffmpeg','-v','error','-f','lavfi','-i','sine=frequency=440:duration=1',str(source)],check=True)
            fake=Path(d)/'ffmpeg'; fake.write_text('#!'+sys.executable+'\nimport time\ntime.sleep(10)\n'); fake.chmod(0o755)
            with patch.dict(os.environ,{'RELAY_FFMPEG':str(fake)}):
                with self.assertRaisesRegex(RuntimeError,'stalled'):
                    server.convert_mp3(source,target,96,20,None,1,idle_timeout=.5)
if __name__=='__main__': unittest.main()
