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
            self.assertEqual(args[-2],'htdemucs' if env['RELAY_FAST_SPLIT']=='1' else 'htdemucs_ft')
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
            stream.seek(0)
            stems.export(folder,stream,folder,'ffmpeg',False,fast=True)
            self.assertEqual(len(list(folder.glob('Relay stems *'))),2)

    def test_progress(self):
        with tempfile.TemporaryDirectory() as tmp,patch.object(stems,'_work',Path(tmp)):
            step=Path(tmp)/'chunks.txt'
            step.write_text('4 8')
            self.assertEqual(stems.progress()['percent'],49)
            step.write_text('7 0')
            self.assertEqual(stems.progress()['chunks'],7)
            self.assertIsNone(stems.progress()['percent'])
            step.write_text('25 20')
            self.assertEqual(stems.progress()['percent'],98)

    def test_different_window_lengths(self):
        try:import numpy as np
        except ImportError:self.skipTest('NumPy is an optional worker dependency')
        for n in (1,31,35,36,37,72,151):
            x=np.arange(n*2,dtype='<f4').reshape(n,2)
            files=[io.BytesIO(),io.BytesIO()]
            stems.separate_windows(io.BytesIO(x.tobytes()),files,lambda a:np.stack([a,-a]),32,6,4)
            for f,sign in zip(files,[1,-1]):
                np.testing.assert_allclose(np.frombuffer(f.getvalue(),dtype='<f4'),sign*x.ravel(),rtol=2e-6)

class SetupDiagnostics(unittest.TestCase):
    def test_detailed_private_errors(self):
        import sys,os
        env=dict(os.environ,RELAY_PHASE="Dependency verification")
        with self.assertRaises(ValueError) as raised:
            stems.run([sys.executable,'-c','import sys;print("ERROR: no matching wheel https://server/path?private=test");sys.exit(7)'],env)
        detail=str(raised.exception)
        self.assertIn("Dependency verification failed (exit 7)",detail)
        self.assertIn("no matching wheel",detail)
        self.assertNotIn("private=test",detail)
    def test_cpu_fallback_and_failed_validation(self):
        import os
        with tempfile.TemporaryDirectory() as tmp:
            base=Path(tmp)/"stem-engine";base.mkdir()
            stages=[]
            def test_command(cmd,env):
                phase=env["RELAY_PHASE"];stages.append(phase)
                if phase=="Installing PyTorch CPU":raise ValueError("No matching wheel")
                if phase=="Loading Demucs":raise ValueError("Library missing")
            with patch.object(stems,"run",test_command),patch.object(stems.sys,"version_info",(3,11)):
                with self.assertRaisesRegex(ValueError,"Library missing"):
                    stems.setup(Path(tmp),os.environ.copy())
            self.assertIn("Installing compatible PyTorch CPU",stages)
            self.assertFalse((base/"ready").exists())
