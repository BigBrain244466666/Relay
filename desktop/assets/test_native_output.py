import unittest, tempfile, pathlib, sys, textwrap
from native_output import NativeSession
FAKE="""import sys,json,time
print(json.dumps({'ok':True,'paused':True,'position':0,'duration':8}),flush=True)
for line in sys.stdin:
    req=json.loads(line)
    if req['action']=='seek' and req['value']==7:
        print(json.dumps({'ok':False,'error':'injected failure'}),flush=True);break
    if req['action']=='status' and sys.argv[-1]=='3':
        sys.exit(1)
    print(json.dumps({'ok':True,'position':req.get('value'),'playing':req['action']=='resume'}),flush=True)
"""
class NativeOutputTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.root=pathlib.Path(self.tmp.name)
        p=self.root/'fake.py';p.write_text(FAKE)
        self.s=NativeSession([sys.executable,str(p)])
    def tearDown(self):self.s.stop();self.tmp.cleanup()
    def test_controls_and_cleanup(self):
        self.assertTrue(self.s.start_file(self.root/'test.wav',0)['paused'])
        self.assertTrue(self.s.request('resume')['playing'])
        self.assertEqual(self.s.request('seek',2)['position'],2)
        self.s.request('pause')
        p=self.s.proc
        self.s.stop();self.assertIsNotNone(p.poll());self.assertIsNone(self.s.proc)
    def test_invalid_commands(self):
        for action,value in [('exec',1),('seek',float('nan')),('volume',.21),('seek',-1),('volume',True)]:
            with self.assertRaises(ValueError):self.s.request(action,value)
    def test_error_closes_and_recovery(self):
        self.s.start_file(self.root/'test.wav',0)
        with self.assertRaises(RuntimeError):self.s.request('seek',7)
        self.assertIsNone(self.s.proc)
        self.assertTrue(self.s.start_file(self.root/'test.wav',0)['ok'])
    def test_disconnect_closes(self):
        self.s.start_file(self.root/'test.wav',3)
        with self.assertRaises(RuntimeError):self.s.request('status')
        self.assertIsNone(self.s.proc)
    def test_replace_closes_prior(self):
        self.s.start_file(self.root/'test.wav',0)
        old=self.s.proc
        self.s.start_file(self.root/'test.wav',0)
        self.assertIsNotNone(old.poll())
        self.assertIsNot(self.s.proc,old)
    def test_persistent_mock_switch_seek_and_dsp(self):
        first=self.s.start_file(self.root/'test.wav',0)['helper_pid']
        for i in range(1000):
            self.assertEqual(self.s.request('open',{'path':str(self.root/'test.wav'),'position':0})['helper_pid'],first)
            if i%2==0:
                self.assertEqual(self.s.request('seek',2)['helper_pid'],first)
        self.assertEqual(self.s.request('prefetch',str(self.root/'test.wav'))['helper_pid'],first)
        self.assertEqual(self.s.request('spectrum')['helper_pid'],first)
        self.assertEqual(self.s.request('dsp',{'gain':1,'bass':1,'treble':1,'width':1,'reverb':0})['helper_pid'],first)
        with self.assertRaises(ValueError):self.s.request('dsp',{'gain':float('nan')})
        self.assertEqual(self.s.proc.pid,first)
if __name__=='__main__':unittest.main()
