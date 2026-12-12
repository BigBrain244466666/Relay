import json, tempfile, threading, time, unittest
from http.client import HTTPConnection
from http.server import ThreadingHTTPServer
from pathlib import Path
import devices, server

class Pairing(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory(); self.store=devices.DeviceStore(Path(self.temp.name)/'state.json'); server.DEVICE_STORE=self.store
        self.local=ThreadingHTTPServer(('127.0.0.1',0),server.Handler)
        self.remote=ThreadingHTTPServer(('127.0.0.1',0),server.Handler); self.remote.paired=True; self.remote.secure=True
        for s in (self.local,self.remote): threading.Thread(target=s.serve_forever,daemon=True).start()
    def tearDown(self):
        for s in (self.local,self.remote): s.shutdown(); s.server_close()
        server.DEVICE_STORE=None; self.temp.cleanup()
    def req(self,s,path,body=None,cookie=None,headers=None):
        conn=HTTPConnection('127.0.0.1',s.server_port,timeout=5); h=dict(headers or {})
        if body is not None: h['Content-Type']='application/json'
        if cookie: h['Cookie']=cookie
        conn.request('POST' if body is not None else 'GET',path,None if body is None else json.dumps(body),headers=h); r=conn.getresponse(); raw=r.read(); out=(r.status, json.loads(raw),r.getheader('Set-Cookie')); conn.close(); return out
    def row(self,stamp,**fields):
        return dict(track={'youtubeId':'abcdefghijk','title':'Test','artist':'Test'},clock={f:stamp for f in fields},**fields)
    def test_pair_revoke_persist(self):
        self.assertEqual(self.req(self.remote,'/api/health')[0],401)
        self.assertEqual(self.req(self.remote,'/api/search?q=x')[0],401)
        self.assertEqual(self.req(self.remote,'/api/sync',{'rows':[]})[0],401)
        self.assertEqual(self.req(self.remote,'/api/mp3',{})[0],401)
        code=self.store.invite(); self.assertEqual(self.req(self.remote,'/api/pair',{'code':'wrong'})[0],403)
        status,_,cookie=self.req(self.remote,'/api/pair',{'code':code,'name':'phone'}); self.assertEqual(status,200); self.assertIn('HttpOnly',cookie); cookie=cookie.split(';')[0]
        self.assertEqual(self.req(self.remote,'/api/pair',{'code':code})[0],403)
        self.assertEqual(self.req(self.remote,'/api/health',cookie=cookie)[0],200)
        self.assertEqual(self.req(self.remote,'/api/devices/revoke',{},cookie)[0],403)
        self.assertTrue(devices.DeviceStore(self.store.path).authorized(cookie))
        self.assertEqual(self.req(self.local,'/api/devices/revoke',{})[0],200)
        self.assertEqual(self.req(self.remote,'/api/health',cookie=cookie)[0],401)
    def test_sync(self):
        code=self.store.invite(); _,_,cookie=self.req(self.remote,'/api/pair',{'code':code}); cookie=cookie.split(';')[0]
        now=int(time.time()*1000)
        self.req(self.local,'/api/sync',{'rows':[self.row(now-10,favorite=True,played=now-10,position=300)]})
        status,body,_=self.req(self.remote,'/api/sync',cookie=cookie); self.assertEqual(status,200); self.assertEqual(body['rows'][0]['position'],300)
        self.req(self.remote,'/api/sync',{'rows':[self.row(now,favorite=False,position=420)]},cookie)
        self.req(self.local,'/api/sync',{'rows':[self.row(now-1,favorite=True,position=2)]})
        _,body,_=self.req(self.local,'/api/sync'); row=body['rows'][0]; self.assertFalse(row['favorite']); self.assertEqual(row['position'],420); self.assertEqual(row['played'],now-10)
        self.assertEqual(devices.DeviceStore(self.store.path).sync()['rows'][0]['position'],420)
    def test_origins(self):
        self.assertEqual(self.req(self.local,'/api/devices',headers={'Host':'attacker.example'})[0],403)
        self.assertEqual(self.req(self.local,'/api/devices/invite',{},headers={'Origin':'https://attacker.example'})[0],403)
        self.assertEqual(self.req(self.remote,'/api/pair',{},headers={'Sec-Fetch-Site':'cross-site'})[0],403)
    def test_pair_status_no_token_required(self):
        self.assertEqual(self.req(self.remote,'/api/pair-status')[:2],(200,{'ready':True}))
        self.assertEqual(self.req(self.local,'/api/pair-status')[0],403)
        self.assertEqual(self.req(self.remote,'/api/connection')[0],401)
    def test_expiration(self):
        code=self.store.invite(); self.store.expires=0; self.assertIsNone(self.store.pair(code,'phone'))
if __name__=='__main__': unittest.main()
