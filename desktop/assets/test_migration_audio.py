import json, os, subprocess, tempfile, unittest
from pathlib import Path
from unittest.mock import patch
import track_level

class MigrationAudio(unittest.TestCase):
    def test_native_adapter_preserves_gain(self):
        with tempfile.TemporaryDirectory() as d:
            exe=Path(d)/"helper.exe";exe.touch()
            with patch.dict(os.environ, {"RELAY_RUST_ANALYSIS":"1","RELAY_RUST_AUDIO":str(exe)}):
                with patch("track_level.subprocess.run",return_value=subprocess.CompletedProcess([],0,b'{"gain":0.75}')):
                    self.assertEqual(track_level.analyze(None,b"fixture"),.75)
                for output in [b'{"gain":99}',b'{"gain":NaN}',b'{"gain":true}',b'bad',b'{}']:
                    with patch("track_level.subprocess.run",return_value=subprocess.CompletedProcess([],0,output)):
                        self.assertEqual(track_level.analyze(None,b"fixture"),1.)
                with patch("track_level.subprocess.run",side_effect=subprocess.TimeoutExpired("helper",2)):
                    self.assertEqual(track_level.analyze(None,b"fixture"),1.)
    def test_disabled_never_calls_native(self):
        with patch.dict(os.environ, {"RELAY_RUST_ANALYSIS":"0"}):
            with patch("track_level.subprocess.run") as run:
                self.assertEqual(track_level.analyze(None,b"x"),1.);run.assert_not_called()
    def test_rejected_input_never_calls_native(self):
        with patch.dict(os.environ, {"RELAY_RUST_ANALYSIS":"1"}):
            with patch("track_level.subprocess.run") as run:
                self.assertIsNone(track_level.rust_analyze(b"x"*(8*1024*1024+1)));run.assert_not_called()
if __name__=="__main__":unittest.main()
