import io, tempfile, unittest, hashlib, sqlite3
from pathlib import Path
from disk_library import DiskLibrary
class DiskLibraryTest(unittest.TestCase):
    def setUp(self):
        self.t=tempfile.TemporaryDirectory(); self.addCleanup(self.t.cleanup); self.root=Path(self.t.name)/'Music';self.lib=DiskLibrary(self.root)
    def meta(self,id='test',title='Track'):
        return {'id':id,'track':{'id':id,'title':title,'playlists':['Mix']},'mime':'audio/mpeg','used':1}
    def test_removable_storage(self):
        drive=self.root.parent/'Card'
        drive.mkdir()
        self.lib.save(self.meta(),io.BytesIO(b'old'),3)
        self.lib.choose_folder(drive)
        lib=DiskLibrary(self.root)
        lib.save(self.meta('other'),io.BytesIO(b'new'),3)
        self.assertEqual(len(list((drive/'Relay Songs').glob('*.mp3'))),1)
        drive.rename(self.root.parent/'Detached')
        self.assertFalse(lib.folder()['available'])
        self.assertEqual(len(lib.list()['missing']),1)
        with self.assertRaises(OSError):lib.save(self.meta('third'),io.BytesIO(b'123'),3)
        self.assertFalse(drive.exists())
        lib.choose_folder()
        (self.root.parent/'Detached').rename(drive)
        for key,data in [('test',b'old'),('other',b'new')]:
            with lib.open(key)[0] as stream:self.assertEqual(stream.read(),data)
        lib.remove(['other'])
        self.assertEqual(len(list((drive/'Relay Songs'/'Removed').glob('*.mp3'))),1)
    def test_copy_and_restart(self):
        audio=b'test audio bytes';e=self.lib.save(self.meta(),io.BytesIO(audio),len(audio));self.assertTrue(e['native']);self.assertEqual(e['sha256'],hashlib.sha256(audio).hexdigest());self.assertEqual(e['size'],len(audio));self.assertEqual(self.lib.list()['tracks'][0]['track']['playlists'],['Mix']);again=DiskLibrary(self.root);f,n,mime=again.open('test');self.assertEqual(mime,'audio/mpeg');self.assertEqual(n,len(audio));
        with f:self.assertEqual(f.read(),audio)
        self.assertEqual(len(list((self.root/'Songs').glob('*.mp3'))),1)
    def test_interrupted_copy_keeps_old_audio(self):
        self.lib.save(self.meta(),io.BytesIO(b'old'),3)
        with self.assertRaises(OSError):self.lib.save(self.meta(),io.BytesIO(b'bad'),10)
        f,_,_=self.lib.open('test')
        with f:self.assertEqual(f.read(),b'old')
        self.assertFalse(list((self.root/'Songs').glob('.incoming-*')))
    def test_metadata_and_remove(self):
        self.lib.save(self.meta(),io.BytesIO(b'old'),3);self.lib.save(self.meta(title='New title'),io.BytesIO(),0);self.assertEqual(self.lib.list()['tracks'][0]['track']['title'],'New title');self.lib.remove(['test']);self.assertEqual(self.lib.list()['tracks'],[]);self.assertEqual(len(list((self.root/'Removed').glob('*.mp3'))),1)
    def test_missing_file_does_not_erase_index(self):
        self.lib.save(self.meta(),io.BytesIO(b'old'),3);p=next((self.root/'Songs').glob('*.mp3'));p.unlink();self.assertEqual(self.lib.list()['missing'],['test']);self.assertEqual(self.lib.list()['tracks'],[])
    def test_path_safety(self):
        self.lib.save(self.meta('../outside'),io.BytesIO(b'old'),3);self.assertEqual(len(list((self.root/'Songs').glob('*.mp3'))),1);self.assertFalse((self.root.parent/'outside').exists())

class DiskRoutesTest(unittest.TestCase):
    def test_host_only_range_and_save(self):
        from test_v51 import NewFeatures
        from unittest.mock import patch
        from http.client import HTTPConnection
        import server, disk_library, json
        t=NewFeatures();t.setUp();self.addCleanup(t.tearDown)
        lib=DiskLibrary(Path(t.tmp.name)/'music')
        with patch.object(disk_library,'LIBRARY',lib):
            meta=json.dumps({'id':'song','track':{'id':'song','title':'Test'},'mime':'audio/mpeg','used':1}).encode();body=meta+b'0123456789'
            headers={'X-Relay-Library':'1','X-Relay-Metadata-Bytes':str(len(meta)),'Content-Type':'application/octet-stream'}
            c=HTTPConnection('127.0.0.1',t.local.server_port,timeout=5);c.request('POST','/api/saved-write',body,headers);r=c.getresponse();self.assertEqual(r.status,200);self.assertEqual(json.loads(r.read())['entry']['size'],10);c.close()
            self.assertEqual(t.req(t.local,'/api/saved-audio?id=song',headers={'Range':'bytes=2-4'}),(206,b'234'))
            self.assertEqual(t.req(t.remote,'/api/saved-library',headers={'Cookie':t.cookie})[0],403)
            self.assertEqual(t.req(t.remote,'/api/saved-audio?id=song',headers={'Cookie':t.cookie})[0],403)
            self.assertEqual(t.req(t.local,'/api/saved-remove',{'ids':['song']})[0],403)
            self.assertEqual(t.req(t.local,'/api/saved-remove',{'ids':['song']},headers={'X-Relay-Library':'1'})[0],200)
            self.assertEqual(lib.list()['tracks'],[])

if __name__=='__main__':unittest.main()
