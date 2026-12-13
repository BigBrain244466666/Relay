import hashlib,io,pathlib,tempfile,unittest
from unittest.mock import patch
import release_update as r

def release(v,platform='Desktop',**changes):
    tag='v'+v; name=f'Relay-{platform}-{v}'+('.exe' if platform=='Desktop' else '.zip')
    a={'name':name,'state':'uploaded','browser_download_url':r.BASE+tag+'/'+name,'digest':'sha256:'+'a'*64,'size':42};a.update(changes)
    return {'tag_name':tag,'body':'New feature','draft':False,'prerelease':True,'assets':[a]}
class Releases(unittest.TestCase):
    def test_order(self):self.assertEqual(r.select([release('5.9.9'),release('5.9.10'),release('5.9.6')],'Desktop')['version'],'5.9.10')
    def test_wrong_edition(self):self.assertIsNone(r.select([release('6.0.0','macOS')],'Desktop'))
    def test_bad_asset(self):
        for changes in ({'digest':None},{'state':'new'},{'browser_download_url':'https://example.org/x'},{'size':r.MAX+1}):self.assertIsNone(r.select([release('6.0.0',**changes)],'Desktop'))
    def test_draft(self):
        x=release('6.0.0');x['draft']=True;self.assertIsNone(r.select([x],'Desktop'))
    def test_old(self):self.assertIsNone(r.select([release('5.9.5'),release('5.9.6')],'Desktop'))
    def test_download_checksum(self):
        data=b'MZtest'; rel={'url':'unused','size':len(data),'digest':hashlib.sha256(data).hexdigest()}
        with tempfile.TemporaryDirectory() as d, patch.object(r,'fetch',side_effect=lambda u:io.BytesIO(data)):
            target=pathlib.Path(d)/'update';r.download(rel,target);self.assertEqual(target.read_bytes(),data)
            with self.assertRaises(ValueError):r.download(dict(rel,digest='0'*64),target)
            with self.assertRaises(ValueError):r.download(dict(rel,size=1),target)
    def test_apply_and_rollback(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d);stage=p/'stage';stage.mkdir();target=p/'relay.exe';target.write_bytes(b'old');ready=stage/'new';ready.write_bytes(b'new')
            with patch.object(r,'alive',return_value=False),patch.object(r.subprocess,'Popen',side_effect=OSError('launch failed')):
                with self.assertRaises(OSError):r.apply('Desktop',stage,ready,target,1)
                self.assertEqual(target.read_bytes(),b'old')
            with patch.object(r,'alive',return_value=False),patch.object(r.subprocess,'Popen'):
                r.apply('Desktop',stage,ready,target,1);self.assertEqual(target.read_bytes(),b'new');self.assertEqual((stage/'previous').read_bytes(),b'old')
if __name__=='__main__':unittest.main()
