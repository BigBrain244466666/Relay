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
    def test_keyless_search(self):
        from urllib.parse import urlsplit,parse_qs
        entry={'id':'PLabcdefghijk','url':'https://www.youtube.com/playlist?list=PLabcdefghijk','title':'A &amp; B','uploader':'Creator','thumbnails':[{'url':'https://i.ytimg.com/example.jpg'}]}
        video={'id':'abcdefghijk','url':'https://www.youtube.com/watch?v=abcdefghijk&list=PLabcdefghijk'}
        raw=json.dumps({'entries':[None,entry,entry,video,{'url':'https://evil.test/playlist?list=PLabcdefghijk'},{'url':'https://www.youtube.com/playlist?list=bad'}]})
        with patch.object(server,'api_key',return_value=''),patch.object(server,'run',return_value=raw) as run:
            rows=server.playlist_search('nightcore & chill')
            self.assertEqual(rows,[{'id':'PLabcdefghijk','title':'A & B','artist':'Creator','art':'https://i.ytimg.com/example.jpg'}])
            args=run.call_args.args[0]; self.assertIn('--flat-playlist',args); self.assertIn('--skip-download',args); self.assertIn('--playlist-end',args)
            self.assertEqual(parse_qs(urlsplit(args[-1]).query),{'search_query':['nightcore & chill'],'sp':['EgIQAw%3D%3D']})
    def test_no_verification_bypass(self):
        with patch.object(server,'api_key',return_value=''),patch.object(server,'run',side_effect=RuntimeError('Sign in to confirm')) as run:
            with self.assertRaisesRegex(RuntimeError,'Sign in'):server.playlist_search('music')
            run.assert_called_once()
    def test_empty_and_invalid_search(self):
        with patch.object(server,'api_key',return_value=''),patch.object(server,'run',return_value='{"entries":[]}'):
            self.assertEqual(server.playlist_search('music'),[])
            with self.assertRaises(ValueError):server.playlist_search(' ')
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
