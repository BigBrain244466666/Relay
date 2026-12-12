import unittest,threading,json
from http.client import HTTPConnection
from http.server import ThreadingHTTPServer
from unittest.mock import patch
import server, media_proxy

class OnlineFallback(unittest.TestCase):
    def setUp(self):
        self.s=ThreadingHTTPServer(('127.0.0.1',0),server.Handler)
        threading.Thread(target=self.s.serve_forever,daemon=True).start()
        self.vid='abcdefghijk';self.ticket=server.stream_ticket(self.vid)
        self.query='?id='+self.vid+'&ticket='+self.ticket
    def tearDown(self):self.s.shutdown();self.s.server_close()
    def get(self,path,headers=None):
        c=HTTPConnection('127.0.0.1',self.s.server_port,timeout=6)
        try:
            c.request('GET',path,headers=headers or {});r=c.getresponse();return r.status,r.getheader('Content-Type'),r.read()
        finally:c.close()
    def test_separate_representation(self):
        with patch.object(media_proxy,'resolve',side_effect=media_proxy.Unsupported('no range')),patch.object(server.streaming,'chunks') as encoder:
            code,typ,body=self.get('/api/stream'+self.query+'&seekable=webm',{'Range':'bytes=0-'})
            self.assertEqual(code,415);encoder.assert_not_called()
            self.assertEqual(json.loads(self.get('/api/stream-status'+self.query+'&mode=webm')[2])['code'],'unsupported')
        with patch.object(server.providers,'tool',return_value='ffmpeg'),patch.object(server.streaming,'chunks',return_value=iter([b'mp3 bytes'])):
            self.assertEqual(self.get('/api/stream'+self.query+'&format=mp3',{'Range':'bytes=0-'}),(200,'audio/mpeg',b'mp3 bytes'))
        self.assertEqual(json.loads(self.get('/api/stream-status'+self.query+'&mode=mp3')[2]),{})
    def test_refusal_status(self):
        with patch.object(media_proxy,'resolve',side_effect=RuntimeError('HTTP 403 https://secret.example/a')):
            self.assertEqual(self.get('/api/stream'+self.query+'&seekable=webm')[0],502)
        detail=json.loads(self.get('/api/stream-status'+self.query+'&mode=webm')[2]);self.assertEqual(detail['code'],'access_denied');self.assertNotIn('secret.example',detail['error'])
    def test_status_requires_ticket(self):
        self.assertEqual(self.get('/api/stream-status?id='+self.vid+'&ticket=wrong&mode=webm')[0],403)
