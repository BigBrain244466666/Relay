import json, threading, unittest, tempfile
from unittest.mock import patch
from http.client import HTTPConnection
from http.server import ThreadingHTTPServer
from pathlib import Path
import devices, server

class NewFeatures(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();server.DEVICE_STORE=devices.DeviceStore(Path(self.tmp.name)/'devices.json');self.servers=[]
        self.cookie='relay_device='+server.DEVICE_STORE.pair(server.DEVICE_STORE.invite(),'phone')
        for paired in (False,True):
            s=ThreadingHTTPServer(('127.0.0.1',0),server.Handler);s.paired=paired;s.secure=paired;threading.Thread(target=s.serve_forever,daemon=True).start();self.servers.append(s)
        self.local,self.remote=self.servers
    def tearDown(self):
        for s in self.servers:s.shutdown();s.server_close()
        server.DEVICE_STORE=None;self.tmp.cleanup()
    def req(self,s,path,body=None,headers=None):
        h=dict(headers or {});data=None
        if body is not None:h['Content-Type']='application/json';data=json.dumps(body)
        c=HTTPConnection('127.0.0.1',s.server_port,timeout=8);c.request('POST' if body is not None else 'GET',path,data,h);r=c.getresponse();result=(r.status,r.read());c.close();return result
    def test_connection_requires_pairing(self):
        self.assertEqual(self.req(self.remote,'/api/connection')[0],401)
        with patch.object(devices,'addresses',return_value=['100.99.12.13','192.168.1.5']):
            status,data=self.req(self.remote,'/api/connection',headers={'Cookie':self.cookie});self.assertEqual(status,200);self.assertEqual(json.loads(data)['addresses'],['https://100.99.12.13:8766','https://192.168.1.5:8766'])
    def test_stream_grant_and_http_body(self):
        vid='abcdefghijk';payload={'id':vid,'authorized':True}
        self.assertEqual(self.req(self.local,'/api/stream-ticket',{'id':vid})[0],400)
        self.assertEqual(self.req(self.remote,'/api/stream-ticket',payload)[0],401)
        rs,rr=self.req(self.remote,'/api/stream-ticket',payload,{'Cookie':self.cookie});self.assertEqual(rs,200);remote_ticket=json.loads(rr)['ticket']
        status,raw=self.req(self.local,'/api/stream-ticket',payload);self.assertEqual(status,200);ticket=json.loads(raw)['ticket']
        url='/api/stream?id='+vid+'&ticket='+ticket
        self.assertEqual(self.req(self.local,'/api/stream?id='+vid)[0],400)
        self.assertEqual(self.req(self.remote,url,headers={'Cookie':self.cookie})[0],400)
        self.assertEqual(self.req(self.local,url.replace(vid,'zyxwvutsrqp'))[0],400)
        with patch.object(server.providers,'tool',return_value='ffmpeg'),patch.object(server.streaming,'chunks',side_effect=lambda *a,**k:iter([b'123',b'456'])):
            # A closeable generator, as the real streaming function returns.
            def gen(*a,**k):yield b'123';yield b'456'
            with patch.object(server.streaming,'chunks',side_effect=gen):
                self.assertEqual(self.req(self.local,url,headers={'Range':'bytes=0-'}),(200,b'123456'))
                self.assertEqual(self.req(self.remote,'/api/stream?id='+vid+'&ticket='+remote_ticket,headers={'Cookie':self.cookie}),(200,b'123456'))
                self.assertEqual(self.req(self.local,'/api/stream?id='+vid+'&ticket='+remote_ticket)[0],400)
                self.assertEqual(self.req(self.remote,'/api/stream?id='+vid,headers={'Cookie':self.cookie,'X-Relay-Authorized':'true'}),(200,b'123456'))

    def test_local_music_host_only_and_range(self):
        import local_music
        root=Path(self.tmp.name); (root/'song.mp3').write_bytes(b'0123456789')
        catalog=local_music.Catalog();catalog.scan([root]);id=catalog.listing()['tracks'][0]['id']
        with patch.object(local_music,'CATALOG',catalog):
            self.assertEqual(self.req(self.local,'/api/local-library')[0],200)
            self.assertEqual(self.req(self.remote,'/api/local-library',headers={'Cookie':self.cookie})[0],403)
            self.assertEqual(self.req(self.remote,'/api/local-audio?id='+id,headers={'Cookie':self.cookie})[0],403)
            self.assertEqual(self.req(self.remote,'/api/local-scan',{},headers={'Cookie':self.cookie})[0],403)
            self.assertEqual(self.req(self.local,'/api/local-audio?id='+id,headers={'Range':'bytes=3-5'}),(206,b'345'))
            self.assertEqual(self.req(self.local,'/api/local-audio?id='+id,headers={'Range':'bytes=20-'})[0],416)
