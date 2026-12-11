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

    def test_config_and_http(self):
        with tempfile.TemporaryDirectory() as tmp:
            fixture=Path(tmp)/'fixture.mp3'
            subprocess.run(['ffmpeg','-v','error','-f','lavfi','-i','sine=frequency=440:duration=1','-b:a','96k',str(fixture)],check=True)
            audio=fixture.read_bytes()
            class Fake(BaseHTTPRequestHandler):
                mode='success'
                def do_POST(self):
                    d=json.loads(self.rfile.read(int(self.headers['Content-Length'])))
                    assert d['downloadMode']=='audio' and d['audioFormat']=='mp3'
                    assert self.headers.get('Authorization')=='Api-Key mock-key'
                    if self.mode=='denied': result={'status':'error','error':{'code':'error.example.refused'}}
                    elif self.mode=='bad_origin': result={'status':'tunnel','url':'https://example.org/tunnel'}
                    else: result={'status':'tunnel','url':f'http://127.0.0.1:{self.server.server_port}/tunnel'}
                    body=json.dumps(result).encode(); self.send_response(200); self.send_header('Content-Length',str(len(body)));self.end_headers();self.wfile.write(body)
                def do_GET(self):
                    assert self.headers.get('Authorization') is None
                    if self.mode=='truncated_chunk':
                        self.send_response(200); self.send_header('Transfer-Encoding','chunked'); self.end_headers(); self.wfile.write(b'1000\r\nabc'); self.close_connection=True; return
                    if self.mode=='disconnect':
                        self.close_connection=True; return
                    body=b'<html>not audio</html>' if self.mode in ('html','bad_bytes') else b'' if self.mode=='empty' else audio
                    self.send_response(200)
                    if self.mode=='html': self.send_header('Content-Type','text/html')
                    elif self.mode not in ('no_type','bad_bytes','empty'): self.send_header('Content-Type','audio/mpeg')
                    if self.mode!='no_type': self.send_header('Content-Length',str(len(body)))
                    self.end_headers();self.wfile.write(body)
            fake=ThreadingHTTPServer(('127.0.0.1',0),Fake); relay=ThreadingHTTPServer(('127.0.0.1',0),server.Handler)
            for svc in (fake,relay): threading.Thread(target=svc.serve_forever,daemon=True).start()
            try:
                with patch.dict(os.environ,{'RELAY_COBALT_URL':f'http://127.0.0.1:{fake.server_port}','RELAY_COBALT_KEY':'mock-key'}):
                    base=f'http://127.0.0.1:{relay.server_port}'
                    def req(**changes):
                        body=dict(id='abcdefghijk',quality=96,limit=20,authorized=True,job='a'*32,provider='cobalt');body.update(changes)
                        for attempt in range(30):
                            try: return urlopen(Request(base+'/api/mp3',data=json.dumps(body).encode(),headers={'Content-Type':'application/json'}))
                            except HTTPError as e:
                                if e.code!=429 or attempt==29: raise
                                e.close(); time.sleep(.05)
                    with urlopen(base+'/api/health') as r: self.assertTrue(json.load(r)['providers']['cobalt']['configured'])
                    with req() as r: self.assertEqual(r.read(),audio)
                    with urlopen(base+'/api/progress?job='+'a'*32) as r: self.assertEqual(json.load(r)['stage'],'sent')
                    Fake.mode='no_type'
                    with req() as r: self.assertEqual(r.read(),audio)
                    for mode in ('denied','bad_origin','html','bad_bytes','empty','truncated_chunk','disconnect'):
                        Fake.mode=mode
                        with self.assertRaises(HTTPError) as c: req()
                        self.assertEqual(c.exception.code,502)
                        error=json.load(c.exception)['error']
                        if mode=='html': self.assertIn('text/html',error)
                        if mode=='bad_bytes': self.assertIn('invalid or unsupported MP3',error)
                        if mode=='empty': self.assertIn('empty audio stream',error)
                        if mode=='truncated_chunk': self.assertIn('IncompleteRead',error)
                        if mode=='disconnect': self.assertIn('RemoteDisconnected',error)
                        with urlopen(base+'/api/progress?job='+'a'*32) as r: self.assertEqual(json.load(r)['stage'],'failed')
                    for changes in ({'authorized':False},{'provider':'invalid'}):
                        with self.assertRaises(HTTPError) as c: req(**changes)
                        self.assertEqual(c.exception.code,400)
                    with self.assertRaises(HTTPError) as c: req(quality=192)
                    self.assertEqual(c.exception.code,502)
                    with patch.dict(os.environ,{'RELAY_COBALT_URL':'https://api.cobalt.tools'}): self.assertFalse(providers.status()['configured'])
            finally:
                for svc in (fake,relay): svc.shutdown();svc.server_close()
if __name__=='__main__': unittest.main()
