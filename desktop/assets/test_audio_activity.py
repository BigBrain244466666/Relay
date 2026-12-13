import unittest
from audio_activity import descendants
class AudioActivityTest(unittest.TestCase):
    def test_excludes_own_process_tree(self):
        self.assertEqual(descendants({1:0,2:1,3:2,4:3,5:1,6:5},2),{2,3,4})
    def test_missing_root(self):
        self.assertEqual(descendants({},9),{9})
