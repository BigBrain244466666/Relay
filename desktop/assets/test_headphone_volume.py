import unittest
from pathlib import Path
from audio_route import ReconnectVolumeGuard
class ReconnectGuardTests(unittest.TestCase):
    def setUp(self): self.g=ReconnectVolumeGuard();self.g.observe('headset',True,.32,0);self.g.observe('speaker',False,None,1)
    def test_unsafe_reconnect_holds_until_lowered(self):
        self.g.observe('headset',True,1,2);self.assertFalse(self.g.ready(2));self.g.observe('headset',True,1,20);self.assertFalse(self.g.ready(20));self.assertEqual(self.g.levels[('headset',True)],.32);self.g.observe('headset',True,.32,21);self.assertFalse(self.g.ready(21));self.assertTrue(self.g.ready(22))
    def test_late_reset(self):
        self.g.observe('headset',True,.32,2);self.assertFalse(self.g.ready(2));self.assertTrue(self.g.ready(2.8));self.g.observe('headset',True,1,3);self.assertFalse(self.g.ready(3))
    def test_new_device(self):
        self.g.observe('other',True,1,2);self.assertTrue(self.g.ready(2))
    def test_manual_adjustment(self):
        self.g.observe('headset',True,.2,2);self.g.observe('headset',True,1,10);self.assertTrue(self.g.ready(10));self.assertEqual(self.g.levels[('headset',True)],1)
    def test_invalid(self):
        for x in (None,float('nan'),-1,2):self.g.observe('headset',True,x,2)
        self.assertEqual(self.g.levels[('headset',True)],.32)
    def test_no_system_write(self):
        s=Path(__file__).with_name('audio_route.py').read_text();self.assertNotIn('method(endpoint_volume,7',s);self.assertNotIn('method(endpoint_volume,6',s)
if __name__=='__main__':unittest.main()
