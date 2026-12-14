import unittest,json
from unittest.mock import patch
import server
class FavoriteChannelTests(unittest.TestCase):
    def test_public_channel_uploads(self):
        channel='UC'+'a'*22
        anchor={'channel_id':channel}
        uploads={'entries':[{'id':'abcdefghijk','title':'New','channel':'Artist'}, {'id':'abcdefghijk','title':'Duplicate'}, {'id':'ABCDEFGHIJK','live_status':'is_live'}, {'id':'12345678901','title':'Older'}]}
        with patch.object(server,'run',side_effect=[json.dumps(anchor),json.dumps(uploads)]) as run:
            rows=server.channel_latest('00000000000')
            self.assertEqual([r['id'] for r in rows],['abcdefghijk','12345678901'])
            self.assertIn('https://www.youtube.com/channel/'+channel+'/videos',run.call_args.args[0])
            self.assertIn('--skip-download',run.call_args.args[0])
    def test_bad_identity(self):
        with patch.object(server,'run') as run:
            with self.assertRaises(ValueError):server.channel_latest('https://other.site')
            run.assert_not_called()
        with patch.object(server,'run',return_value=json.dumps({'channel_id':'https://other.site'})) as run:
            with self.assertRaises(ValueError):server.channel_latest('abcdefghijk')
            self.assertEqual(run.call_count,1)
if __name__=='__main__':unittest.main()

class RecommendationMetadataTests(unittest.TestCase):
    def test_dates_not_invented(self):
        self.assertEqual(server.published_date({'upload_date':'20261208'}),'2026-12-08')
        self.assertEqual(server.published_date({'published_at':'2026-12-10T12:00:00Z'}),'2026-12-10')
        self.assertEqual(server.published_date({'upload_date':'20260230'}),'')
        self.assertEqual(server.published_date({}),'')
    def test_metadata_bounded_cache(self):
        server.METADATA_CACHE.clear()
        with patch.object(server,'run',return_value=json.dumps({'upload_date':'20261208','duration':3650})) as run:
            expected={'published':'2026-12-08','duration':3650}
            self.assertEqual(server.video_metadata('abcdefghijk'),expected)
            self.assertEqual(server.video_metadata('abcdefghijk'),expected)
            self.assertEqual(run.call_count,1)
        server.METADATA_CACHE.clear()
