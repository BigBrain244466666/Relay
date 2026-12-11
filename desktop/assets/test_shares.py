import hashlib, base64, io, json, tempfile, threading, time, unittest, subprocess, shutil
from http.client import HTTPConnection
from http.server import ThreadingHTTPServer
from pathlib import Path
import devices, server, shares, transfers
class ShareTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory(); self.root=Path(self.tmp.name); server.DEVICE_STORE=devices.DeviceStore(self.root/'device.json');server.SHARES=shares.Shares(self.root/'shares'); self.servers=[]
        for remote in (False,True):
            s=ThreadingHTTPServer(('127.0.0.1',0),server.Handler);s.paired=remote;s.secure=remote;threading.Thread(target=s.serve_forever,daemon=True).start();self.servers.append(s)
        self.local,self.remote=self.servers; code=server.DEVICE_STORE.invite(); self.cookie='relay_device='+server.DEVICE_STORE.pair(code,'phone')
    def tearDown(self):
        for s in self.servers:s.shutdown();s.server_close()
        server.SHARES=None;server.DEVICE_STORE=None;self.tmp.cleanup()
    def request(self,s,path,method='GET',body=None,headers=None):
        c=HTTPConnection('127.0.0.1',s.server_port,timeout=15);c.request(method,path,body,headers or {});r=c.getresponse();ret=r.status,r.read();c.close();return ret
    def test_real_share_and_auth(self):
        if not shutil.which('ffmpeg') or not shutil.which('ffprobe'):self.skipTest('FFmpeg not available')
        f=self.root/'sample.mp3';subprocess.run(['ffmpeg','-v','error','-f','lavfi','-i','sine=frequency=440:duration=1','-b:a','64k',str(f)],check=True);b=f.read_bytes();h={'X-Relay-Track':base64.b64encode(json.dumps({'id':'local-test','title':'Test','artist':'Local'}).encode()).decode(),'Content-Type':'application/octet-stream'}
        self.assertEqual(self.request(self.remote,'/api/audio-share','POST',b,{**h,'Cookie':self.cookie})[0],403)
        code,data=self.request(self.local,'/api/audio-share','POST',b,h);self.assertEqual(code,200,data);key=json.loads(data)['track']['key']
        self.assertEqual(self.request(self.remote,'/api/audio-shares')[0],401)
        self.assertEqual(self.request(self.remote,'/api/audio-share?key='+key)[0],401)
        self.assertEqual(self.request(self.remote,'/api/audio-share?key='+key,headers={'Cookie':self.cookie}),(200,b))
        status,raw=self.request(self.local,'/api/transfer-status'); self.assertEqual(status,200); state=json.loads(raw);self.assertEqual(state['sent'],len(b));self.assertEqual(state['stage'],'sent')
        self.assertEqual(self.request(self.remote,'/api/transfer-status',headers={'Cookie':self.cookie})[0],403)
        folder,n=transfers.stage(server.SHARES,[key],self.root/'exports');self.assertEqual(n,1);self.assertEqual(next(folder.iterdir()).read_bytes(),b)
        self.assertEqual(self.request(self.remote,'/api/audio-share?key='+key,headers={'Cookie':self.cookie,'Range':'bytes=0-99'}),(206,b[:100]))
        # Resume exactly the same bytes; stale validators trigger a full response.
        sha=hashlib.sha256(b).hexdigest();self.assertEqual(json.loads(data)['track']['sha256'],sha)
        c=HTTPConnection('127.0.0.1',self.remote.server_port,timeout=15);c.request('GET','/api/audio-share?key='+key,headers={'Cookie':self.cookie,'Range':'bytes=100-','If-Range':'"'+sha+'"'});r=c.getresponse();self.assertEqual(r.status,206);self.assertEqual(r.getheader('ETag'),'"'+sha+'"');self.assertEqual(r.getheader('Content-Range'),f'bytes 100-{len(b)-1}/{len(b)}');self.assertEqual(b[:100]+r.read(),b);c.close()
        self.assertEqual(self.request(self.remote,'/api/audio-share?key='+key,headers={'Cookie':self.cookie,'Range':'bytes=100-','If-Range':'"stale"'}),(200,b))
        self.assertEqual(self.request(self.remote,'/api/audio-share?key='+key,headers={'Cookie':self.cookie,'Range':'bytes=-100'}),(206,b[-100:]))
        self.assertEqual(self.request(self.remote,'/api/audio-share?key='+key,headers={'Cookie':self.cookie,'Range':'bytes=99999999-'}),(416,b''))
        self.assertEqual(self.request(self.remote,'/api/stream?id=abcdefghijk')[0],401)
        self.assertEqual(self.request(self.remote,'/api/stream?id=abcdefghijk',headers={'Cookie':self.cookie})[0],400)
        self.assertEqual(self.request(self.remote,'/api/audio-shares/clear','POST',b'{}',{'Cookie':self.cookie,'Content-Type':'application/json'})[0],403)
        self.assertEqual(self.request(self.local,'/api/audio-shares/clear','POST',b'{}',{'Content-Type':'application/json'})[0],200)
        self.assertEqual(self.request(self.remote,'/api/audio-share?key='+key,headers={'Cookie':self.cookie})[0],404)
    def test_limits_and_expiry(self):
        s=server.SHARES; probe=lambda p:{'duration':1,'codec':'mp3','kbps':64}; mime=lambda m:'audio/mpeg'; row={'id':'t','title':'T'}
        with self.assertRaises(ValueError):s.upload(io.BytesIO(b'x'),shares.MAX_FILE+1,row,probe,mime)
        with self.assertRaises(ValueError):s.upload(io.BytesIO(b'x'),2,row,probe,mime)
        r=s.upload(io.BytesIO(b'xx'),2,row,probe,mime);p=s.root/(r['key']+'.json');r['expires']=time.time()-1;p.write_text(json.dumps(r));self.assertEqual(s.prune(),[]);self.assertFalse((s.root/(r['key']+'.audio')).exists())
if __name__=='__main__':unittest.main()
