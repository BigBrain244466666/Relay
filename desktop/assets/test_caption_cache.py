import concurrent.futures
import tempfile
import threading
import unittest
from pathlib import Path
from unittest.mock import patch

import caption_cache
import local_captions

class CacheTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root=Path(self.tmp.name)
        self.cache=caption_cache.CaptionCache(self.root/'captions.sqlite',capacity=2)
    def test_reuse_and_persistence(self):
        self.assertEqual(self.cache.get('yt:one',lambda:'hello'),'hello')
        other=caption_cache.CaptionCache(self.root/'captions.sqlite')
        self.assertEqual(other.get('yt:one',lambda:self.fail('unexpected fetch')),'hello')
    def test_single_flight(self):
        entered=threading.Event();release=threading.Event();calls=[]
        def fetch():
            calls.append(1);entered.set();release.wait(2);return 'same'
        with concurrent.futures.ThreadPoolExecutor(4) as pool:
            a=pool.submit(self.cache.get,'yt:one',fetch)
            self.assertTrue(entered.wait(2))
            others=[pool.submit(self.cache.get,'yt:one',fetch) for _ in range(3)]
            release.set()
            self.assertEqual([x.result(3) for x in [a,*others]],['same']*4)
        self.assertEqual(len(calls),1)
    def test_confirmed_missing_and_transient(self):
        def missing():raise caption_cache.CaptionMissing('no')
        with self.assertRaises(caption_cache.CaptionMissing):self.cache.get('missing',missing)
        with self.assertRaises(caption_cache.CaptionMissing):self.cache.get('missing',lambda:self.fail('negative cache missed'))
        def error():raise RuntimeError('network')
        with self.assertRaises(RuntimeError):self.cache.get('error',error)
        self.assertEqual(self.cache.get('error',lambda:'retried'),'retried')
    def test_bounded(self):
        for i in range(4):self.cache.get(str(i),lambda:'text')
        self.assertEqual(self.cache.read('0'),(False,None))
        self.assertEqual(self.cache.read('3'),(True,'text'))
    def test_transcription_is_optional_and_releases_worker(self):
        source=self.root/'song.mp3';source.write_bytes(b'mock audio')
        with source.open('rb') as f:
            with self.assertRaisesRegex(RuntimeError,'not set up'):
                local_captions.transcribe(self.root,f,'ffmpeg',self.cache)
        folder=self.root/'speech';folder.mkdir();(folder/'whisper-cli').touch();(folder/'ggml-base.bin').touch()
        def command(args,**kw):
            if args[0]=='ffmpeg':
                import wave
                with wave.open(args[-1],'wb') as w:w.setnchannels(1);w.setsampwidth(2);w.setframerate(16000);w.writeframes(bytes(3200))
            else:
                self.assertIn('-ng',args);self.assertIn('-ovtt',args)
                Path(args[args.index('-of')+1]+'.vtt').write_text('WEBVTT\n\n00:00.000 --> 00:00.100\nhello')
        with patch.object(local_captions.subprocess,'run',side_effect=command) as run:
            with source.open('rb') as f:self.assertIn('hello',local_captions.transcribe(self.root,f,'ffmpeg',self.cache))
            with source.open('rb') as f:self.assertIn('hello',local_captions.transcribe(self.root,f,'ffmpeg',self.cache))
            self.assertEqual(run.call_count,2)
            with source.open('rb') as f:self.assertIn('hello',local_captions.transcribe(self.root,f,'ffmpeg',self.cache,force=True))
            self.assertEqual(run.call_count,4)
            with source.open('rb') as f:local_captions.transcribe(self.root,f,'ffmpeg',self.cache,filter_bass=True,language='en')
            self.assertEqual(run.call_count,6)
            self.assertIn('highpass=f=100',run.call_args_list[-2].args[0])
            self.assertIn('en',run.call_args.args[0])
            with source.open('rb') as f:local_captions.transcribe(self.root,f,'ffmpeg',self.cache)
            self.assertEqual(run.call_count,6)
        self.assertTrue(local_captions.SLOT.acquire(False));local_captions.SLOT.release()
