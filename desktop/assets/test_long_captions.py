import unittest
from pathlib import Path
from unittest.mock import patch
from tempfile import TemporaryDirectory
import wave
import local_captions as speech
from caption_cache import CaptionCache

class LongCaptions(unittest.TestCase):
    def test_past_hour(self):
        with TemporaryDirectory() as tmp:
            root=Path(tmp);folder=root/'speech';folder.mkdir()
            for name in ('whisper-cli','ggml-base.bin'):(folder/name).touch()
            song=root/'track';song.write_bytes(b'audio')
            offsets=[]
            def run(args,**kw):
                if args[0]=='ffmpeg':
                    start=int(args[args.index('-ss')+1]);offsets.append(start)
                    with wave.open(args[-1],'wb') as w:
                        w.setnchannels(1);w.setsampwidth(2);w.setframerate(10)
                        w.writeframes(bytes(20*(601 if start<3600 else 178)))
                else:
                    self.assertEqual(args[args.index('-t')+1],'4')
                    Path(args[args.index('-of')+1]+'.vtt').write_text('WEBVTT\n\n00:00.120 --> 00:01.980\nLine '+str(offsets[-1])+'\n\n00:10:00.100 --> 00:10:00.800\noverlap')
            with patch.object(speech.os,"cpu_count",return_value=8),patch.object(speech.subprocess,'run',side_effect=run),song.open('rb') as f:
                out=speech.transcribe(root,f,'ffmpeg',CaptionCache(root/'test.db'))
            self.assertEqual(offsets,list(range(0,3601,600)))
            self.assertIn('01:00:00.120 --> 01:00:01.980\nLine 3600',out)
            self.assertNotIn('overlap',out)
            self.assertEqual(out.count('WEBVTT'),1)
