import unittest, tempfile, threading, json, os, subprocess, shutil, time
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.request import Request, urlopen
from urllib.error import HTTPError
from unittest.mock import patch
import providers, server

class ProviderTests(unittest.TestCase):
    def test_explicit_probe_path_without_path(self):
        probe=shutil.which("ffprobe")
        self.assertTrue(probe)
        with patch.dict(os.environ,{"PATH":"","RELAY_FFPROBE":probe}):
            self.assertEqual(providers.tool("ffprobe"),probe)
            self.assertTrue(server.diagnostics()["ffprobe"])
            result=subprocess.run([providers.tool("ffprobe"),"-version"],capture_output=True)
            self.assertEqual(result.returncode,0)

    def test_retired_cobalt_route(self):
        relay=ThreadingHTTPServer(('127.0.0.1',0),server.Handler)
        threading.Thread(target=relay.serve_forever,daemon=True).start()
        try:
            base=f'http://127.0.0.1:{relay.server_port}'
            with patch.dict(os.environ,{'RELAY_COBALT_URL':'http://127.0.0.1:1','RELAY_COBALT_KEY':'unused'}), patch.object(providers,'cobalt_download') as retired:
                with urlopen(base+'/api/health') as r:
                    health=json.load(r);self.assertFalse(health['nativeCobalt']);self.assertNotIn('cobalt',health['providers'])
                body=dict(id='abcdefghijk',quality=96,limit=20,authorized=True,job='a'*32,provider='cobalt')
                with self.assertRaises(HTTPError) as e:
                    urlopen(Request(base+'/api/mp3',data=json.dumps(body).encode(),headers={'Content-Type':'application/json'}))
                self.assertEqual(e.exception.code,400);retired.assert_not_called()
        finally: relay.shutdown();relay.server_close()
if __name__=='__main__': unittest.main()
