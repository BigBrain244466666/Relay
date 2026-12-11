import unittest, tempfile, subprocess
from pathlib import Path
from unittest.mock import patch
import server

class SmartAudio(unittest.TestCase):
    def fixture(self,d):
        p=Path(d)/'source.webm'
        subprocess.run(['ffmpeg','-v','error','-f','lavfi','-i','sine=frequency=440:duration=8','-c:a','libopus','-b:a','96k','-vbr','off',str(p)],check=True)
        return p
    def test_original(self):
        with tempfile.TemporaryDirectory() as d:
            source=self.fixture(d)
            with patch.object(server,'convert_mp3',side_effect=AssertionError('unnecessary conversion')):
                path,mime,meta,out,skipped=server.process_local_audio(source,d,192,20,None,8,'auto',['audio/webm'])
            self.assertEqual(path,source); self.assertEqual(mime,'audio/webm'); self.assertTrue(skipped);self.assertEqual(meta,out);self.assertEqual(meta['codec'],'opus')
    def test_mp3_cap(self):
        with tempfile.TemporaryDirectory() as d:
            source=self.fixture(d)
            path,mime,meta,out,skipped=server.process_local_audio(source,d,192,20,None,8,'mp3',['audio/webm'])
            self.assertEqual(mime,'audio/mpeg');self.assertFalse(skipped);self.assertEqual(out['codec'],'mp3');self.assertLessEqual(out['kbps'],meta['kbps']+1)
    def test_browser_fallback(self):
        with tempfile.TemporaryDirectory() as d:
            source=self.fixture(d)
            path,mime,meta,out,skipped=server.process_local_audio(source,d,192,20,None,8,'auto',['audio/mpeg'])
            self.assertEqual(mime,'audio/mpeg');self.assertFalse(skipped)
    def test_budget(self):
        meta={'kbps':128,'size':115200000,'duration':7200}
        self.assertEqual(server.choose_mp3_rate(meta,192,100),96)
        self.assertEqual(server.choose_mp3_rate(meta,192,200),128)
        self.assertEqual(server.choose_mp3_rate(meta,64,200),64)
if __name__=='__main__': unittest.main()
