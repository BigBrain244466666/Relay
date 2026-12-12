import unittest, tempfile
from pathlib import Path
from local_music import Catalog
class LocalMusicTest(unittest.TestCase):
    def test_recursive_index_and_no_copy(self):
        with tempfile.TemporaryDirectory() as t:
            root=Path(t);(root/'nested').mkdir();(root/'nested'/'song.wav').write_bytes(b'0123456789');(root/'not-audio.txt').write_text('ignore');(root/'AppData').mkdir();(root/'AppData'/'skip.mp3').write_bytes(b'ignored');(root/'fake.mp3').symlink_to(root/'not-audio.txt')
            c=Catalog(root/'index.json');c.scan([root]);rows=c.listing()['tracks'];self.assertEqual(len(rows),1);self.assertEqual(rows[0]['title'],'song');self.assertTrue(rows[0]['disk']);f,size,mime=c.open(rows[0]['id']);
            with f:self.assertEqual(f.read(),b'0123456789')
            self.assertEqual(size,10);self.assertEqual(len(Catalog(root/'index.json').listing()['tracks']),1)
            with self.assertRaises(FileNotFoundError):c.open('arbitrary-path')
            (root/'nested'/'song.wav').unlink()
            with self.assertRaises(FileNotFoundError):c.open(rows[0]['id'])
