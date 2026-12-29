import io,shutil,tempfile,unittest,wave
from pathlib import Path
from unittest.mock import patch
import stems

class StemExport(unittest.TestCase):
    @unittest.skipUnless(shutil.which('ffmpeg'),'This integration test needs ffmpeg')
    def test_export_pair(self):
        real=stems.run
        def fake_model(args,env):
            if '--worker' not in args:return real(args,env)
            folder=args[-1]
            for name in ('vocals.raw','no_vocals.raw'):
                real(['ffmpeg','-i',folder/'input.audio','-f','f32le',folder/name],env)
            (folder/'peak.txt').write_text("0.0")
        with tempfile.TemporaryDirectory() as tmp,patch.object(stems,'run',fake_model):
            folder=Path(tmp)
            stream=io.BytesIO()
            with wave.open(stream,'wb') as f:
                f.setparams((2,2,44100,0,'NONE','NONE'))
                f.writeframes(bytes(44100*4))
            stream.seek(0)
            with self.assertRaisesRegex(ValueError,'Set up'):stems.export(folder,stream,folder,'ffmpeg',True)
            exe=stems.executable(folder);exe.parent.mkdir(parents=True);exe.touch()
            (exe.parent.parent/'ready').touch()
            stems.export(folder,stream,folder,'ffmpeg',True)
            out=next(folder.glob('Relay stems *'))
            self.assertEqual(sorted(x.name for x in out.iterdir()),['Instrumental.flac','Vocals.flac'])
            for path in out.iterdir():self.assertEqual(path.read_bytes()[:4],b'fLaC')
            self.assertFalse(list(folder.glob('.relay-stage-*')))

    def test_different_window_lengths(self):
        try:import numpy as np
        except ImportError:self.skipTest('NumPy is an optional worker dependency')
        for n in (1,31,35,36,37,72,151):
            x=np.arange(n*2,dtype='<f4').reshape(n,2)
            files=[io.BytesIO(),io.BytesIO()]
            stems.separate_windows(io.BytesIO(x.tobytes()),files,lambda a:np.stack([a,-a]),32,6,4)
            for f,sign in zip(files,[1,-1]):
                np.testing.assert_allclose(np.frombuffer(f.getvalue(),dtype='<f4'),sign*x.ravel(),rtol=2e-6)
