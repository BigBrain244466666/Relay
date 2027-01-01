import base64,struct,unittest,os,tempfile,json
from pathlib import Path
from unittest.mock import patch
from types import SimpleNamespace
from native_output import compact_spectrum
from disk_library import DiskLibrary
class Alpha31(unittest.TestCase):
 def test_lossless_bridge(self):
  bins=[i-1024 for i in range(1024)]
  state={'spectrum':{'db10':bins,'seq':200}}
  packed=compact_spectrum(state)
  self.assertEqual(list(struct.unpack('<1024h',base64.b64decode(packed['spectrum']['db10_le']))),bins)
  self.assertEqual(state['spectrum']['db10'],bins)
  self.assertEqual(packed['spectrum']['seq'],200)
  self.assertLess(len(json.dumps(packed)),len(json.dumps(state)))
 def test_malformed_legacy_passthrough(self):
  for x in (None,[],{},[float('nan')]*1024,[32768]*1024):
   state={'spectrum':{'db10':x}}
   self.assertIs(compact_spectrum(state),state)
 def test_library_native_fallback(self):
  with tempfile.TemporaryDirectory() as td:
   lib=DiskLibrary(td)
   with patch.dict(os.environ,{'RELAY_MIGRATION_ALPHA':'1','RELAY_NATIVE_LIBRARY':'1','RELAY_RUST_AUDIO':str(Path(td)/'helper.exe')}):
    for output in (b'null',b'{}',b'{"ok":true,"rows":[null]}',b'invalid'):
     with patch('disk_library.subprocess.run',return_value=SimpleNamespace(returncode=0,stdout=output)):
      self.assertEqual(lib.list()['tracks'],[])
    with patch('disk_library.subprocess.run',return_value=SimpleNamespace(returncode=0,stdout=b'{"ok":true,"rows":[]}')):
     self.assertEqual(lib._native_rows(),[])
if __name__=='__main__':unittest.main()
