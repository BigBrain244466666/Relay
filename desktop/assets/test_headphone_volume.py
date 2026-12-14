import unittest
from audio_route import ReconnectVolumeGuard

class ReconnectGuardTests(unittest.TestCase):
    def setUp(self): self.g = ReconnectVolumeGuard()
    def disconnect(self): self.g.observe('speakers', False, .9, 1)
    def known(self, level=.32):
        self.g.observe('headset', True, level, 0)
        self.disconnect()
    def test_restore_only_same_device(self):
        self.known()
        self.assertEqual(self.g.observe('headset', True, 1, 2), .32)
        self.assertFalse(self.g.ready(2))
        self.g.result(.32, 2, True)
        self.assertIsNone(self.g.observe('headset', True, .32, 4))
        self.assertTrue(self.g.ready(5))
    def test_late_reset(self):
        self.known()
        self.assertIsNone(self.g.observe('headset', True, .32, 2))
        self.assertEqual(self.g.observe('headset', True, 1, 3), .32)
    def test_new_device_no_write(self):
        self.known()
        self.assertIsNone(self.g.observe('different', True, 1, 2))
        self.assertTrue(self.g.ready(2))
    def test_never_raise(self):
        self.known(.7)
        self.assertIsNone(self.g.observe('headset', True, .2, 2))
        self.assertTrue(self.g.ready(2))
        self.assertIsNone(self.g.observe('headset', True, 1, 3))
    def test_manual_max_outside_reconnect(self):
        self.known()
        self.g.observe('headset', True, .32, 2)
        self.assertIsNone(self.g.observe('headset', True, 1, 10))
        self.assertEqual(self.g.levels[('headset',True)],1)
    def test_old_max_preserved(self):
        self.known(1)
        self.assertIsNone(self.g.observe('headset', True, 1, 2))
    def test_zero_preserved(self):
        self.known(0)
        self.assertEqual(self.g.observe('headset', True, 1, 2), 0)
    def test_speaker_never_modified(self):
        self.known()
        self.assertIsNone(self.g.observe('speakers', False, 1, 2))
    def test_repeat_reset(self):
        self.known()
        self.assertEqual(self.g.observe('headset',True,1,2),.32)
        self.g.result(.32,2,True)
        self.assertEqual(self.g.observe('headset',True,1,3),.32)
        self.g.result(.32,3,True)
        self.assertIsNone(self.g.observe('headset',True,1,4))
        self.assertFalse(self.g.ready(5))
        self.assertIsNone(self.g.observe('headset',True,.32,6))
        self.assertTrue(self.g.ready(6))
    def test_failed_write_holds_resume(self):
        self.known()
        self.assertEqual(self.g.observe('headset',True,1,2),.32)
        self.g.result(1,2,False)
        self.assertFalse(self.g.ready(5))
        self.assertIsNone(self.g.observe('headset',True,1,6))
        self.assertEqual(self.g.levels[('headset',True)],.32)
        self.assertIsNone(self.g.observe('headset',True,.32,7))
        self.assertTrue(self.g.ready(7))
    def test_missing_endpoint(self):
        self.g.observe('headset',True,.32,0)
        self.g.active=None
        self.assertEqual(self.g.observe('headset',True,1,2),.32)
    def test_invalid_volume(self):
        for level in (None,float('nan'),-1,2):
            self.assertIsNone(self.g.observe('headset',True,level,0))
        self.assertFalse(self.g.levels)

if __name__ == '__main__': unittest.main()
