import unittest, tempfile, hashlib, json, zipfile
from pathlib import Path
from disk_library import DiskLibrary
from transfers import import_usb_return

class USBMerge(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.root=Path(self.tmp.name); self.lib=DiskLibrary(self.root/'library'); self.bundle=self.root/'bundle.zip'; self.token='0123456789ab';self.device='phone'
    def pack(self, tracks, invalid=False, wrong=False):
        rows=[]
        with zipfile.ZipFile(self.bundle,'w') as z:
            for i,(id,data) in enumerate(tracks):
                entry=f'audio/{i:04d}.mp3';rows.append(dict(id=id,title=id,entry=entry,size=len(data),sha256=hashlib.sha256(b'bad' if invalid else data).hexdigest(),mime='audio/mpeg'));z.writestr(entry,data)
            z.writestr('relay.json',json.dumps(dict(format='relay-music-1',deviceId='other' if wrong else self.device,token=self.token,tracks=rows)));z.writestr('relay.complete','complete')
    def receive(self,ids,budget=10000):return import_usb_return(self.bundle,self.lib,self.device,self.token,ids,budget)
    def test_union_and_idempotence(self):
        import io
        self.lib.save(dict(id='local',track=dict(id='local',title='Local'),mime='audio/mpeg'),io.BytesIO(b'original'),8)
        self.pack([('local',b'different'),('phone',b'phone audio')]);self.assertEqual([r['id'] for r in self.receive(['local','phone'])],['phone']);self.assertEqual(self.receive(['local','phone']),[])
        f,_,_=self.lib.open('local');self.assertEqual(f.read(),b'original');f.close();self.assertEqual({r['id'] for r in self.lib.list()['tracks']},{'local','phone'})
    def test_bad_hash_no_write(self):
        self.pack([('a',b'a')],invalid=True)
        with self.assertRaises(ValueError):self.receive(['a'])
        self.assertEqual(self.lib.list()['tracks'],[])
    def test_wrong_device(self):
        self.pack([('a',b'a')],wrong=True)
        with self.assertRaises(ValueError):self.receive(['a'])
    def test_missing_track(self):
        self.pack([('a',b'a')])
        with self.assertRaises(ValueError):self.receive(['a','b'])
    def test_budget(self):
        self.pack([('a',b'a')]);
        with self.assertRaises(ValueError):self.receive(['a'],0)
        self.assertEqual(self.lib.list()['tracks'],[])
if __name__=='__main__':unittest.main()
