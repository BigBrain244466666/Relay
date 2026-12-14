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
