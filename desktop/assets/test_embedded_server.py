"""In-process local HTTP lifecycle and selected-engine isolation."""
import http.client
from contextlib import closing
import json
import tempfile
import threading
import unittest
from pathlib import Path
from unittest.mock import patch
import server

class EmbeddedServerTests(unittest.TestCase):
    def test_shared_host_serves_health_and_releases_port(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)/'app';root.mkdir()
            (root/'index.html').write_text('<html>Relay</html>',encoding='utf8')
            with patch.object(server,'ROOT',root), patch.object(server,'DEVICE_STORE',None), patch.object(server,'SHARES',None), patch.object(server,'AUTH_BROWSER',None):
                listener=server.create_local_server(port=0)
                port=listener.server_port
                thread=threading.Thread(target=listener.serve_forever,daemon=True);thread.start()
                try:
                    with closing(http.client.HTTPConnection('127.0.0.1',port,timeout=3)) as c:
                        c.request('GET','/api/health');r=c.getresponse();self.assertEqual(r.status,200);self.assertEqual(json.loads(r.read())['version'],'5.14.4')
                        c.request('GET','/');r=c.getresponse();self.assertEqual(r.status,200);self.assertIn(b'Relay',r.read())
                        c.request('GET','/api/health',headers={'Host':'untrusted.example'});r=c.getresponse();self.assertEqual(r.status,403);r.read()
                finally:
                    listener.shutdown();listener.server_close();thread.join(3)
                self.assertFalse(thread.is_alive())
                with server.ThreadingHTTPServer(('127.0.0.1',port),server.Handler): pass
    def test_selected_engine_metadata_isolated(self):
        with tempfile.TemporaryDirectory() as tmp:
            engine=Path(tmp)/'engine-a'/'Scripts'/'python.exe'
            site=engine.parent.parent/'Lib'/'site-packages'
            pkg=site/'yt_dlp-1.2.3.dist-info';pkg.mkdir(parents=True)
            (pkg/'METADATA').write_text('Metadata-Version: 2.1\nName: yt-dlp\nVersion: 1.2.3\n',encoding='utf8')
            with patch.object(server,'ENGINE_PYTHON',str(engine)),patch.object(server,'_engine_versions',None):
                self.assertEqual(server.package_version('yt-dlp'),'1.2.3')
                self.assertIsNone(server.package_version('yt-dlp-ejs'))
    def test_nonlocal_listener_rejected(self):
        with self.assertRaises(ValueError):server.create_local_server(host='0.0.0.0',port=0)
