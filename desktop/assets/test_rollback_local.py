import json,pathlib,tempfile,unittest
from unittest.mock import patch
import release_update as r

class LocalRollback(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.addCleanup(self.tmp.cleanup)
        self.root=pathlib.Path(self.tmp.name);self.target=self.root/'Relay.exe';self.target.write_bytes(b'MZnew');self.music=self.root/'music';self.music.write_bytes(b'unchanged')
    def fixture(self, name='.relay-update-a', version='5.9.10', target=None):
        stage=self.root/name;stage.mkdir();b=stage/'previous';b.write_bytes(b'MZold');(stage/'backup.json').write_text(json.dumps({'version':version,'target':str(target or self.target),'platform':'Desktop','digest':r.fingerprint(b)}));return stage
    def test_restore_preserves_data_and_backup(self):
        old=self.fixture(); choices=r.rollback_candidates('Desktop',self.target);self.assertEqual(choices[0]['version'],'5.9.10')
        stage,ready,_=r.prepare_rollback('Desktop',self.target,choices[0]['id']);self.assertEqual(ready.read_bytes(),b'MZold')
        with patch.object(r,'alive',return_value=False),patch.object(r.subprocess,'Popen'):r.apply('Desktop',stage,ready,self.target,1)
        self.assertEqual(self.target.read_bytes(),b'MZold');self.assertEqual((old/'previous').read_bytes(),b'MZold');self.assertEqual((stage/'previous').read_bytes(),b'MZnew');self.assertEqual(self.music.read_bytes(),b'unchanged')
        self.assertEqual(json.loads((stage/'backup.json').read_text())['version'],r.VERSION)
    def test_tampered_backup(self):
        stage=self.fixture();(stage/'previous').write_bytes(b'MZtampered')
        with self.assertRaisesRegex(ValueError,'integrity'):r.prepare_rollback('Desktop',self.target,stage.name)
        self.assertEqual(self.target.read_bytes(),b'MZnew')
    def test_wrong_target_and_newer_version_and_error(self):
        self.fixture('.relay-update-wrong',target=self.root/'Other.exe');self.fixture('.relay-update-new',version='6.0.0');e=self.fixture('.relay-update-error');(e/'update-error.txt').touch()
        self.assertEqual(r.rollback_candidates('Desktop',self.target),[])
        with self.assertRaises(ValueError):r.prepare_rollback('Desktop',self.target,'../../other')
    def test_legacy_and_ambiguous(self):
        for n in ['one','two']:
            d=self.root/('.relay-update-'+n);d.mkdir();(d/'previous').write_bytes(b'MZold');(d/'release_update.py').write_bytes(b'legacy')
            with patch.object(r,'LEGACY_HELPER_SHA',r.fingerprint(d/'release_update.py')):
                choices=r.rollback_candidates('Desktop',self.target)
                if n=='one':self.assertTrue(choices[0]['legacy']);self.assertEqual(choices[0]['version'],'5.9.10')
                else:self.assertEqual(choices,[])
if __name__=='__main__':unittest.main()
