import unittest
from pathlib import Path
from unittest.mock import patch
import server

class CaptionsTests(unittest.TestCase):
    def test_invalid_id(self):
        with patch.object(server,'run') as run:
            with self.assertRaises(ValueError): server.fetch_captions('../evil')
            run.assert_not_called()
    def test_reads_vtt(self):
        def fake(args,timeout):
            self.assertIn('--skip-download',args)
            path=Path(args[args.index('--output')+1]).parent/'caption.en.vtt'
            path.write_text('WEBVTT\n\n00:01.000 --> 00:02.000\nTest cue\n')
        with patch.object(server,'run',side_effect=fake):
            self.assertIn('Test cue',server.fetch_captions('abcdefghijk'))
    def test_missing(self):
        with patch.object(server,'run'):
            with self.assertRaisesRegex(ValueError,'No English captions'):server.fetch_captions('abcdefghijk')
