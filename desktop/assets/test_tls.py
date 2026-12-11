import hashlib,http.client,ssl,tempfile,threading,unittest,subprocess,json
from pathlib import Path
import server,devices,transfers
from http.server import ThreadingHTTPServer
class TLS(unittest.TestCase):
 def test_real_tls_pair_and_reject_wrong_cert(self):
  with tempfile.TemporaryDirectory() as tmp:
   root=Path(tmp); app=root/'app';app.mkdir(); orig=server.ROOT; server.ROOT=app; server.DEVICE_STORE=devices.DeviceStore(root/'devices.json')
   subprocess.run(['openssl','req','-x509','-newkey','rsa:2048','-nodes','-subj','/CN=Relay test','-days','1','-keyout',str(root/'relay-key.pem'),'-out',str(root/'relay-cert.pem')],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,check=True)
   ctx,fp=server.tls_identity();self.assertEqual(fp,hashlib.sha256(ssl.PEM_cert_to_DER_cert((root/'relay-cert.pem').read_text())).hexdigest()); self.assertEqual(ctx.minimum_version,ssl.TLSVersion.TLSv1_2)
   s=ThreadingHTTPServer(('127.0.0.1',0),server.Handler);s.paired=True;s.secure=True;s.socket=ctx.wrap_socket(s.socket,server_side=True);threading.Thread(target=s.serve_forever,daemon=True).start()
   try:
    good=ssl.create_default_context(cafile=str(root/'relay-cert.pem'));good.check_hostname=False
    def request(path,body=None,cookie=None):
     c=http.client.HTTPSConnection('127.0.0.1',s.server_port,context=good,timeout=3);h={}
     if body is not None:h['Content-Type']='application/json'
     if cookie:h['Cookie']=cookie
     c.request('POST' if body is not None else 'GET',path,json.dumps(body) if body is not None else None,h);r=c.getresponse();data=(r.status,r.getheader('Set-Cookie'),r.read());c.close();return data
    self.assertEqual(request('/api/health')[0],401)
    code=server.DEVICE_STORE.invite(); status,cookie,_=request('/api/pair',{'code':code});self.assertEqual(status,200);self.assertIn('Secure',cookie)
    self.assertEqual(request('/api/health',cookie=cookie.split(';')[0])[0],200)
    self.assertEqual(request('/api/pair',{'code':code})[0],403)
    bad=http.client.HTTPSConnection('127.0.0.1',s.server_port,timeout=3)
    with self.assertRaises(ssl.SSLCertVerificationError):bad.request('GET','/api/health')
   finally:s.shutdown();s.server_close();server.ROOT=orig;server.DEVICE_STORE=None
 def test_names(self):
  self.assertEqual(transfers.filename({'id':'yt-abcdefghijk','title':'Hi / Test','mime':'audio/mpeg'}),'Relay yt-abcdefghijk -- Hi _ Test.mp3')
if __name__=='__main__':unittest.main()
