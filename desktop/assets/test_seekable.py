import io,json,sys,threading,unittest
from http.server import ThreadingHTTPServer
from http.client import HTTPConnection
from unittest.mock import patch,Mock
import media_proxy,server

class Seekable(unittest.TestCase):
    def setUp(self): media_proxy.CACHE.clear()
    def metadata(self):
        return json.dumps(dict(url='https://r1.googlevideo.com/videoplayback?x=1',ext='webm',vcodec='none',duration=30,http_headers={'User-Agent':'test','Cookie':'not forwarded'}))
    def test_metadata_cache_and_origin_validation(self):
        extract=Mock(return_value=self.metadata()); item=media_proxy.resolve('abcdefghijk','webm',None,extract)
        self.assertEqual(media_proxy.resolve('abcdefghijk','webm',None,extract),item);extract.assert_called_once()
        self.assertNotIn('Cookie',item[2]);self.assertEqual(item[1],'audio/webm')
        for url in ('https://evil.example/videoplayback','http://r1.googlevideo.com/a','https://r1.googlevideo.com.evil/a'):
            media_proxy.CACHE.clear();d=json.loads(self.metadata());d['url']=url
            with self.assertRaises(media_proxy.Unsupported):media_proxy.resolve('abcdefghijk','webm',None,lambda _:json.dumps(d))
    def test_real_http_handler_forwards_partial_bytes(self):
        s=ThreadingHTTPServer(('127.0.0.1',0),server.Handler);threading.Thread(target=s.serve_forever,daemon=True).start()
        token=server.stream_ticket('abcdefghijk');url='/api/stream?id=abcdefghijk&ticket='+token+'&seekable=webm'
        body=io.BytesIO(b'2345');headers={'Content-Length':'4','Content-Range':'bytes 2-5/10','Accept-Ranges':'bytes'}
        r=Mock(status=206);r.getheader.side_effect=lambda k,default=None:headers.get(k,default);r.read1.side_effect=body.read
        closed=threading.Event();conn=Mock();conn.close.side_effect=closed.set;conn.getresponse.return_value=r
        try:
            with patch.object(server,'run',return_value=self.metadata()),patch.object(media_proxy.http.client,'HTTPSConnection',return_value=conn):
                c=HTTPConnection('127.0.0.1',s.server_port,timeout=5);c.request('GET',url,headers={'Range':'bytes=2-5'});res=c.getresponse();self.assertEqual(res.status,206);self.assertEqual(res.getheader('Content-Range'),'bytes 2-5/10');self.assertEqual(res.read(),b'2345');c.close()
                self.assertEqual(conn.request.call_args.kwargs['headers']['Range'],'bytes=2-5');self.assertTrue(closed.wait(2));conn.close.assert_called_once()
        finally:s.shutdown();s.server_close()
    def test_reject_ignored_nonzero_range(self):
        item=media_proxy.resolve('abcdefghijk','webm',None,lambda _:self.metadata());c=Mock();r=c.getresponse.return_value;r.status=200;r.getheader.return_value='10'
        with patch.object(media_proxy.http.client,'HTTPSConnection',return_value=c):
            with self.assertRaisesRegex(media_proxy.Unsupported,'seeking'):media_proxy.open_audio(item,'bytes=2-')
        c.close.assert_called_once()
    def test_metadata_report_failure_nonfatal(self):
        code='print("RELAY_INFO invalid")'
        with patch.object(server,'BASE',[sys.executable,'-c',code]):self.assertIsNone(server.run_with_progress([],None,5))
    def test_live_metadata_rejected(self):
        with self.assertRaises(RuntimeError):server.source_hint({'duration':10,'is_live':True})
        self.assertEqual(server.source_hint({'duration':10,'is_live':'NA'})['duration'],10)
