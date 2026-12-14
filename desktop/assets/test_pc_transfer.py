import unittest,tempfile,io,hashlib,time
from unittest.mock import patch
from pathlib import Path
import pc_transfer as p
from disk_library import DiskLibrary
class TestPC(unittest.TestCase):
 def test_invite(self):
  self.assertEqual(p.parse_invite('https://192.168.1.7:8766/#pair='+'a'*24+'&pin='+'b'*64)[0],'192.168.1.7')
  for host in ['127.0.0.1','example.com','8.8.8.8']:
   with self.assertRaises(ValueError):p.parse_invite('https://'+host+':8766/#pair='+'a'*24+'&pin='+'b'*64)
 def test_receive(self):
  data=b'audio data';row=dict(id='track-a',title='A',artist='B',key='a'*64,sha256=hashlib.sha256(data).hexdigest(),size=len(data),mime='audio/mpeg')
  class Conn:
   def close(self):pass
  class Peer:
   def tracks(self):return [row]
   def request(self,path):return Conn(),io.BytesIO(data)
  with tempfile.TemporaryDirectory() as d,patch.dict(p._sessions,{'s':(Peer(),time.monotonic()+1000)}):
   lib=DiskLibrary(Path(d));self.assertRaises(ValueError,p.receive,'s',row['key'],0,lib)
   r=p.receive('s',row['key'],100,lib);self.assertEqual(r['track']['sha256'],row['sha256']);self.assertTrue(p.receive('s',row['key'],100,lib)['skipped'])
   row['sha256']='b'*64;self.assertTrue(p.receive('s',row['key'],100,lib)['conflict']);self.assertEqual(lib.list()['tracks'][0]['sha256'],r['track']['sha256'])
   row['id']='new';self.assertRaises(ValueError,p.receive,'s',row['key'],100,lib);self.assertEqual(len(lib.list()['tracks']),1)
if __name__=='__main__':unittest.main()
