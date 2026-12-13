import unittest,json
from unittest.mock import patch
import server
class PlaylistTests(unittest.TestCase):
    def test_public_metadata_only(self):
        raw=json.dumps({'title':'Test','entries':[{'id':'abcdefghijk','title':'Track','duration':120},{'id':'abcdefghijk','title':'Duplicate'},{'id':'ABCDEFGHIJK','title':'Live','live_status':'is_live'}]})
        with patch.object(server,'api_key',return_value=''),patch.object(server,'run',return_value=raw) as run:
            result=server.playlist_tracks('PLabcdefghijk')
            self.assertEqual(result['title'],'Test');self.assertEqual(len(result['results']),1)
            self.assertIn('--skip-download',run.call_args.args[0]);self.assertFalse(result['truncated'])
    def test_bad_input(self):
        with self.assertRaises(ValueError):server.playlist_tracks('https://bad.invalid/')
    def test_requires_key(self):
        with patch.object(server,'api_key',return_value=''):
            with self.assertRaises(ValueError):server.playlist_search('music')
    def test_api_pagination(self):
        def api(resource,key,**kw):
            if resource=='playlists':return {'items':[{'snippet':{'title':'Example'}}]}
            if resource=='videos':return {'items':[{'id':x,'contentDetails':{'duration':'PT2M'}} for x in kw['id'].split(',')]}
            if resource=='search':return {'items':[{'id':{'playlistId':'PLabcdefghijk'},'snippet':{'title':'Example'}}]}
            n=1 if kw.get('pageToken') else 0
            return {'items':[{'contentDetails':{'videoId':f'{n:011d}'},'snippet':{'title':'Song'}}],**({'nextPageToken':'next'} if n==0 else {})}
        with patch.object(server,'api_key',return_value='key'),patch.object(server,'api_get',side_effect=api):
            self.assertEqual(len(server.playlist_search('music')),1)
            r=server.playlist_tracks('PLabcdefghijk');self.assertEqual(len(r['results']),2);self.assertEqual(r['results'][1]['duration'],120)
