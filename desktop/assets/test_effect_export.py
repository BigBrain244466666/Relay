import tempfile, unittest, shutil, subprocess, wave, math, struct
from pathlib import Path
import effect_export

class EffectExport(unittest.TestCase):
    def test_settings_and_pitch_policy(self):
        for invalid in [{'rate':0},{'reverb':float('nan')},{'volume':3},{'speedMode':'invalid'},{'normalize':'yes'}]:
            with self.assertRaises(ValueError):effect_export.settings(invalid)
        self.assertIn('asetrate=24000',effect_export.graph({'rate':.5}))
        self.assertIn('atempo=0.500000',effect_export.graph({'rate':.5,'speedMode':'original'}))
        self.assertIn('atempo=1.500000',effect_export.graph({'rate':1.5}))
        self.assertIn('adelay=491|496',effect_export.graph({'reverb':1}))
        self.assertNotIn('adelay',effect_export.graph({'reverb':0}))
    @unittest.skipUnless(shutil.which('ffmpeg') and shutil.which('ffprobe'),'requires ffmpeg and ffprobe')
    def test_real_render(self):
        with tempfile.TemporaryDirectory() as d:
            source=Path(d)/'source.wav';output=Path(d)/'result.mp3'
            with wave.open(str(source),'wb') as w:
                w.setnchannels(1);w.setsampwidth(2);w.setframerate(16000)
                w.writeframes(b''.join(struct.pack('<h',round(5000*math.sin(2*math.pi*440*i/16000))) for i in range(32000)))
            before=source.read_bytes()
            effect_export.render(shutil.which('ffmpeg'),source,output,{'rate':.5,'reverb':.8,'volume':1,'normalize':False})
            duration=float(subprocess.check_output(['ffprobe','-v','error','-show_entries','format=duration','-of','default=nw=1:nk=1',str(output)]))
            self.assertTrue(4.4<duration<4.7,duration)
            self.assertEqual(source.read_bytes(),before)
            effect_export.render(shutil.which('ffmpeg'),source,output,{'rate':1.5,'speedMode':'original','normalize':True})
            duration=float(subprocess.check_output(['ffprobe','-v','error','-show_entries','format=duration','-of','default=nw=1:nk=1',str(output)]))
            self.assertTrue(1.2<duration<1.5,duration)
            self.assertEqual(source.read_bytes(),before)
if __name__=='__main__':unittest.main()
