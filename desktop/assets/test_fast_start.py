import io,json,tempfile,threading,time,unittest
from unittest.mock import Mock,patch
import media_proxy,server

class FastStart(unittest.TestCase):
    def setUp(self):
        media_proxy.CACHE.clear();media_proxy.DURATIONS.clear()
    def metadata(self,expire=None):
        return json.dumps(dict(url='https://r1.googlevideo.com/videoplayback'+('' if expire is None else '?expire='+str(expire)),ext='webm',vcodec='none',duration=30,http_headers={'User-Agent':'test'}))
    def warm(self):
        return media_proxy.resolve('abcdefghijk','webm',None,lambda args:self.metadata())
    def test_same_track_concurrent_extract_once(self):
        started=threading.Event();release=threading.Event();results=[]
        def extract(args):
            started.set();release.wait(2);return self.metadata()
        f=Mock(side_effect=extract)
        def worker():results.append(media_proxy.resolve('abcdefghijk','webm',None,f))
        a=threading.Thread(target=worker);b=threading.Thread(target=worker);a.start();self.assertTrue(started.wait(1));b.start();release.set();a.join(2);b.join(2)
        self.assertEqual(len(results),2);self.assertEqual(results[0],results[1]);f.assert_called_once()
    def test_cache_scope_expiration(self):
        self.warm();self.assertIsNotNone(media_proxy.peek('abcdefghijk','webm',None));self.assertIsNone(media_proxy.peek('abcdefghijk','webm','other'))
        media_proxy.CACHE.clear();media_proxy.resolve('abcdefghijk','webm',None,lambda _:self.metadata(int(time.time())+20));self.assertIsNone(media_proxy.peek('abcdefghijk','webm',None))
    def test_download_reuses_cached_audio(self):
        item=self.warm();data=b'cached-source-bytes';r=Mock(status=200);r.getheader.return_value=str(len(data));r.read1.side_effect=io.BytesIO(data).read;c=Mock();report=Mock()
        with tempfile.TemporaryDirectory() as d,patch.object(media_proxy,'open_audio',return_value=(c,r,'audio/webm')) as get:
            path,dur=media_proxy.save_cached('abcdefghijk',None,d,1000,['audio/webm'],report)
            self.assertEqual(path.read_bytes(),data);self.assertEqual(dur,30);get.assert_called_once_with(item,None);c.close.assert_called_once();self.assertEqual(report.call_args.kwargs['downloaded'],len(data))
    def test_no_match_or_access_refusal_does_not_retry(self):
        with tempfile.TemporaryDirectory() as d,patch.object(media_proxy,'open_audio',side_effect=RuntimeError('HTTP 403')) as get:
            self.assertIsNone(media_proxy.save_cached('abcdefghijk',None,d,1000,['audio/webm'],Mock()));get.assert_not_called();self.warm()
            with self.assertRaisesRegex(RuntimeError,'403'):media_proxy.save_cached('abcdefghijk',None,d,1000,['audio/webm'],Mock())
            get.assert_called_once()
    def test_incomplete_download_rejected(self):
        self.warm();r=Mock(status=200);r.getheader.return_value='100';r.read1.side_effect=io.BytesIO(b'partial').read;c=Mock()
        with tempfile.TemporaryDirectory() as d,patch.object(media_proxy,'open_audio',return_value=(c,r,'audio/webm')):
            with self.assertRaisesRegex(RuntimeError,'Incomplete'):media_proxy.save_cached('abcdefghijk',None,d,1000,['audio/webm'],Mock())
            c.close.assert_called_once()
    def test_budget_or_format_skips_warm_path(self):
        self.warm();r=Mock(status=200);r.getheader.return_value='100';c=Mock()
        with tempfile.TemporaryDirectory() as d,patch.object(media_proxy,'open_audio',return_value=(c,r,'audio/webm')) as get:
            self.assertIsNone(media_proxy.save_cached('abcdefghijk',None,d,10,['audio/mp4'],Mock()));get.assert_not_called()
            self.assertIsNone(media_proxy.save_cached('abcdefghijk',None,d,10,['audio/webm'],Mock()));c.close.assert_called_once();r.read1.assert_not_called()
if __name__=='__main__':unittest.main()
