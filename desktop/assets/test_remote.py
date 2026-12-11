import unittest
from unittest.mock import patch, Mock
import devices
class RemoteTests(unittest.TestCase):
    def test_private_range(self):
        for address in ('100.64.0.1','100.127.255.254'):
            self.assertTrue(devices.vpn_ip(address)); self.assertTrue(devices.private_ip(address))
        for address in ('100.63.0.1','100.128.0.1','8.8.8.8','192.168.1.2'):
            self.assertFalse(devices.vpn_ip(address))
    def test_discovery_prioritizes_vpn(self):
        with patch.object(devices,'tailscale_addresses',return_value={'100.99.12.13'}), patch.object(devices.socket,'getaddrinfo',return_value=[(0,0,0,'',('192.168.1.15',0))]), patch.object(devices.socket,'socket',side_effect=OSError):
            self.assertEqual(devices.addresses(),['100.99.12.13','192.168.1.15'])
    def test_cli_filters_output(self):
        with patch.object(devices.shutil,'which',return_value='/trusted/tailscale'), patch.object(devices.Path,'is_file',return_value=True), patch.object(devices.subprocess,'run',return_value=Mock(stdout='100.99.12.13\n8.8.8.8\ninvalid\n')):
            self.assertEqual(devices.tailscale_addresses(),{'100.99.12.13'})
