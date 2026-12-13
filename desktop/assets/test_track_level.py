import unittest, array, io, wave, shutil, math
from track_level import pcm_gain, analyze
class TrackLevelTest(unittest.TestCase):
    def test_fixed_gain(self):
        self.assertAlmostEqual(pcm_gain(array.array('h',[2294]*8000)),2,places=2)
        self.assertAlmostEqual(pcm_gain(array.array('h',[9175]*8000)),.5,places=2)
        self.assertEqual(pcm_gain(array.array('h',[0]*8000)),1)
    @unittest.skipUnless(shutil.which('ffmpeg'),'ffmpeg unavailable')
    def test_decoder(self):
        b=io.BytesIO()
        with wave.open(b,'wb') as w:
            w.setparams((1,2,8000,0,'NONE',''));w.writeframes(array.array('h',[int(12000*math.sin(i*0.2)) for i in range(16000)]).tobytes())
        self.assertTrue(.4<analyze(shutil.which('ffmpeg'),b.getvalue())<.7)
        self.assertEqual(analyze(shutil.which('ffmpeg'),b'not audio'),1)
