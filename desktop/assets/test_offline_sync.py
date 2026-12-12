import hashlib, io, json, tempfile, unittest, zipfile
from pathlib import Path
import transfers
from offline_sync import clean_metadata
class FakeShares:
    def __init__(self,root):
        self.root=Path(root); self.root.mkdir()
        self.data=b'authorized music fixture'; (self.root/'abc.audio').write_bytes(self.data)
    def open(self,key):
        assert key=='abc'
        return {'id':'track-1','title':'Track','artist':'Artist','size':len(self.data),'mime':'audio/mpeg','duration':3}, io.BytesIO(self.data)
class TestUniversalSync(unittest.TestCase):
    def test_full_bundle(self):
        with tempfile.TemporaryDirectory() as root:
            root=Path(root); shares=FakeShares(root/'shares'); folder,bundle=transfers.bundle_stage(shares,['abc'],root/'exports',[{'id':'track-1','playlists':['Study','Study'],'favorite':True,'favoriteClock':123}])
            self.assertEqual(list(folder.iterdir()),[bundle])
            with zipfile.ZipFile(bundle) as z:
                self.assertEqual(z.namelist(),['relay.json','audio/0000.mp3','relay.complete']); manifest=json.loads(z.read('relay.json'))
                self.assertEqual(manifest['format'],'relay-music-1'); self.assertEqual(manifest['tracks'][0]['sha256'],hashlib.sha256(shares.data).hexdigest()); self.assertEqual(z.read('audio/0000.mp3'),shares.data); self.assertEqual(manifest['metadata'][0]['playlists'],['Study']); self.assertEqual(z.read('relay.complete'),b'complete'); self.assertIsNone(z.testzip())
    def test_metadata_only(self):
        with tempfile.TemporaryDirectory() as root:
            root=Path(root); shares=FakeShares(root/'shares'); _,bundle=transfers.bundle_stage(shares,[],root/'exports',[{'id':'track-1','folder':'Focus'}])
            with zipfile.ZipFile(bundle) as z:
                m=json.loads(z.read('relay.json')); self.assertEqual(m['tracks'],[]); self.assertEqual(m['metadata'],[{'id':'track-1','folder':'Focus'}]); self.assertEqual(z.namelist(),['relay.json','relay.complete'])
    def test_malformed_metadata(self):
        for value in [None,{},[{'id':''}],[{'id':'a'},{'id':'a'}],[{'id':'a'*2049}]]:
            with self.subTest(value=value):
                with self.assertRaises(ValueError):clean_metadata(value)
        self.assertEqual(clean_metadata([{'id':'a','favorite':1,'favoriteClock':True,'playlists':['ok',{},'ok'],'folder':'x'*1000,'arbitrary':'ignored'}]),[{'id':'a','playlists':['ok'],'folder':'x'*500}])
    def test_empty_transfer_cleanup(self):
        with tempfile.TemporaryDirectory() as root:
            root=Path(root); shares=FakeShares(root/'shares')
            with self.assertRaises(ValueError):transfers.bundle_stage(shares,[],root/'exports',[])
            self.assertEqual(list((root/'exports').iterdir()),[])
if __name__=='__main__':unittest.main()
