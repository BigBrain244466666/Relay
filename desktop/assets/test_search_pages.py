import unittest
from unittest.mock import patch
import server

class SearchPages(unittest.TestCase):
    def test_flat_search_count(self):
        with patch.object(server,'api_key',return_value=None), patch.object(server,'run',return_value='{"id":"abcdefghijk","title":"Song"}') as run:
            rows,provider=server.search_videos('example',60)
            self.assertIn('ytsearch60:example',run.call_args.args[0]);self.assertEqual(len(rows),1)
            server.search_videos('example',1000);self.assertIn('ytsearch300:example',run.call_args.args[0])
    def test_official_page_and_detail_batch(self):
        calls=[]
        def api(resource,key,**kw):
            calls.append((resource,kw))
            if resource=='videos':return {'items':[]}
            start=50 if kw.get('pageToken') else 0
            count=kw['maxResults'];return {'items':[{'id':{'videoId':f'{i:011d}'},'snippet':{'title':str(i)}} for i in range(start,start+count)],'nextPageToken':'next'}
        with patch.object(server,'api_key',return_value='key'),patch.object(server,'api_get',side_effect=api):
            rows,_=server.search_videos('example',60)
        self.assertEqual(len(rows),60)
        self.assertEqual([kw['maxResults'] for name,kw in calls if name=='search'],[50,10]);self.assertEqual([len(kw['id'].split(',')) for name,kw in calls if name=='videos'],[50,10])
