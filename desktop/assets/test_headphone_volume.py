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
    def test_hibernate_same_endpoint_reset(self):
        g=ReconnectVolumeGuard();g.observe('headset',True,.32,0);g.power_event(True,5);g.observe('headset',True,1,6)
        self.assertFalse(g.ready(6));epoch=g.power_event(False,1000);g.observe('headset',True,1,1001)
        self.assertFalse(g.ready(1001));self.assertEqual(g.levels[('headset',True)],.32);self.assertFalse(g.confirm_wake(epoch,1001))
        g.observe('headset',True,.32,1002);self.assertFalse(g.ready(1002));g.observe('headset',True,.32,1003);self.assertTrue(g.ready(1003))
        g.observe('headset',True,1,1020);self.assertFalse(g.ready(1020));self.assertFalse(g.confirm_wake(epoch,1020))
        g.observe('headset',True,.32,1021);g.observe('headset',True,.32,1022);self.assertTrue(g.confirm_wake(epoch,1022));self.assertFalse(g.wake_pending)
        g.observe('headset',True,1,1030);self.assertFalse(g.ready(1030))
    def test_missed_power_event(self):
        g=ReconnectVolumeGuard();g.poll(0);g.observe('headset',True,.4,0);g.poll(100);g.observe('headset',True,1,100)
        self.assertGreater(g.power_epoch,0);self.assertFalse(g.ready(100))
    def test_wall_clock_gap(self):
        g=ReconnectVolumeGuard();g.poll(0,100);g.observe('headset',True,.4,0);g.poll(1,1000);g.observe('headset',True,1,1)
        self.assertFalse(g.ready(1))
    def test_speaker_wake(self):
        g=ReconnectVolumeGuard();g.observe('speaker',False,None,0);g.power_event(True,1);epoch=g.power_event(False,50);g.observe('speaker',False,None,51)
        self.assertTrue(g.confirm_wake(epoch,51))
    def test_no_automatic_speaker_fallback(self):
        g=ReconnectVolumeGuard();g.observe('headset',True,.4,0);g.power_event(True,1);epoch=g.power_event(False,50);g.observe('speaker',False,None,51)
        self.assertFalse(g.confirm_wake(epoch,51))
    def test_stale_epoch_and_missing_read(self):
        g=ReconnectVolumeGuard();g.observe('headset',True,.4,0);g.power_event(True,1);epoch=g.power_event(False,50);g.observe('headset',True,.4,51);g.observe('headset',True,.4,52)
        self.assertFalse(g.confirm_wake(epoch-1,52));g.wake_observed=False;self.assertFalse(g.confirm_wake(epoch,52))
    def test_same_headset_verified_and_bounded(self):
        g=self.g
        g.observe('headset', True, .32, 2)
        g.power_event(True,4)
        g.power_event(False,100)
        writes=[]
        levels=iter([1,1,.32])
        self.assertEqual(g.recover('headset',101,lambda:next(levels),writes.append),.32)
        self.assertEqual(writes,[.32])
        self.assertEqual(g.recover('other',102,lambda:1,writes.append),1)
        self.assertEqual(g.recover('headset',102,lambda:.15,writes.append),.15)
        self.assertEqual(g.recover('headset',131,lambda:1,writes.append),1)
        self.assertEqual(len(writes),1)
        for i in range(103,120):
            g.observe('headset',True,g.recover('headset',i,lambda:1,writes.append),i)
        self.assertEqual(len(writes),3)
        self.assertFalse(g.ready(120))
    def test_no_write_on_speaker_or_ordinary_reconnect(self):
        self.assertEqual(self.g.recover('headset',1,lambda:1,self.fail),1)
        self.g.power_event(True,2)
        self.g.power_event(False,102)
        self.assertEqual(self.g.recover('headset',103,lambda:1,self.fail),1)
if __name__=='__main__':unittest.main()
