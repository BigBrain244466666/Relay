import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import local_captions
import speech_setup as setup


class SpeechSetupTest(unittest.TestCase):
    def test_fails_closed(self):
        with tempfile.TemporaryDirectory() as tmp:
            target=Path(tmp)/'incomplete'
            with patch.object(setup,'fetch',return_value=io.BytesIO(b'mismatch')):
                with self.assertRaisesRegex(ValueError,'integrity'):
                    setup.download('unused',target,'0'*64,100,0)
            self.assertFalse(local_captions.ready(tmp))

    def test_extract_only_engine_and_dll(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder=Path(tmp)/'engine'
            folder.mkdir()
            archive=Path(tmp)/'engine.zip'
            with zipfile.ZipFile(archive,'w') as z:
                z.writestr('Release/whisper-cli.exe',b'cli')
                z.writestr('Release/ggml-cpu.dll',b'lib')
                z.writestr('../other.exe',b'unrelated')
            setup.extract(archive,folder)
            self.assertEqual(sorted(p.name for p in folder.iterdir()),['ggml-cpu.dll','whisper-cli.exe'])
            self.assertFalse((folder.parent/'other.exe').exists())

    def test_managed_removal_preserves_manual_install(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);folder=root/'speech';bundle=folder/'relay-whisper';bundle.mkdir(parents=True)
            for f in ['relay-installed.txt','whisper-cli.exe',setup.MODEL]:
                (bundle/f).touch()
            (folder/'ggml-base.bin').touch()
            self.assertTrue(setup.manage(root,'allow')['paired'])
            self.assertTrue(local_captions.ready(root))
            self.assertTrue(local_captions.SLOT.acquire(False))
            setup.work(folder,'remove')
            self.assertTrue((folder/'ggml-base.bin').exists())
            self.assertFalse(bundle.exists())
            self.assertFalse(setup.manage(root)['paired'])
