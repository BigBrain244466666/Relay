import sys,time,unittest
from halo_live import Session
class DirectStartup(unittest.TestCase):
    def test_direct_start_no_writer(self):
        s=Session('test',[sys.executable,'-u','-c','import os,time; assert os.environ["RELAY_HALO_SOCKET_TOKEN"]=="test-token"; print("PORT 54321",flush=True); time.sleep(30)'],'test-token')
        try:
            self.assertTrue(s.ready.wait(5)); self.assertEqual(s.port,54321)
            self.assertIsNone(s.thread); self.assertFalse(s.push(1,[])['ok'])
        finally: s.stop()
        self.assertIsNotNone(s.p.poll())
