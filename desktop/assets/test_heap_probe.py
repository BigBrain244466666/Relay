import unittest
import tracemalloc
import heap_probe

class HeapProbeTests(unittest.TestCase):
    def tearDown(self):
        if heap_probe._started is not None:
            heap_probe.probe('cancel')
    def test_opt_in_measurement_and_stop(self):
        self.assertFalse(tracemalloc.is_tracing())
        self.assertTrue(heap_probe.probe('start')['active'])
        data = bytearray(2 * 1048576)
        self.assertIn('error', heap_probe.probe('start'))
        report = heap_probe.probe('stop')
        self.assertGreaterEqual(report['new_live_python_mib'], 2)
        self.assertFalse(report['active'])
        self.assertFalse(tracemalloc.is_tracing())
        self.assertTrue(all('/' not in k and '\\' not in k for k in report['groups_mib']))
        self.assertEqual(len(data), 2 * 1048576)
    def test_cancel_and_invalid(self):
        self.assertIn('error', heap_probe.probe('stop'))
        self.assertIn('error', heap_probe.probe('bad'))
        heap_probe.probe('start')
        self.assertFalse(heap_probe.probe('cancel')['active'])
        self.assertFalse(tracemalloc.is_tracing())
