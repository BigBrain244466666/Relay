"""Integration test: real PC TLS/pairing and ranged transfer through opaque WS transport.
The client uses the same TLS over TCP over WS wire protocol as Android.
"""
import asyncio, hashlib, http.client, io, json, os, socket, ssl, subprocess, sys, tempfile, threading, time, unittest
from pathlib import Path
from aiohttp import web
import websocket
import server as broker
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'desktop'/'assets'))
# Distinct module name because the hosted broker is also named server.py.
import importlib.util
spec=importlib.util.spec_from_file_location('pc_server',Path(sys.path[0])/'server.py'); pc=importlib.util.module_from_spec(spec);spec.loader.exec_module(pc)
import devices,shares
from internet_connect import InternetConnect, public_host
from http.server import ThreadingHTTPServer

class TunnelTest(unittest.TestCase):
 def test_real_paired_tls_and_range(self):
  key='test-'+('a'*40); tmp=tempfile.TemporaryDirectory(); root=Path(tmp.name); app=root/'assets';app.mkdir()
  subprocess.run(['openssl','req','-x509','-newkey','rsa:2048','-nodes','-days','1','-subj','/CN=Relay test','-keyout',str(root/'relay-key.pem'),'-out',str(root/'relay-cert.pem')],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,check=True)
  pc.ROOT=app;pc.DEVICE_STORE=devices.DeviceStore(root/'devices.json');pc.SHARES=shares.Shares(root/'shares');ctx,pin=pc.tls_identity()
  s=ThreadingHTTPServer(('127.0.0.1',0),pc.Handler);s.paired=True;s.secure=True;s.socket=ctx.wrap_socket(s.socket,server_side=True,do_handshake_on_connect=False);threading.Thread(target=s.serve_forever,daemon=True).start()
  event=threading.Event(); loop=asyncio.new_event_loop(); info={}
  async def start():
   runner=web.AppRunner(broker.create_app(key));await runner.setup();site=web.TCPSite(runner,'127.0.0.1',0);await site.start();info.update(runner=runner,port=site._server.sockets[0].getsockname()[1]);event.set()
  def run():
   asyncio.set_event_loop(loop);loop.run_until_complete(start());loop.run_forever()
  t=threading.Thread(target=run,daemon=True);t.start();self.assertTrue(event.wait(5))
  origin='ws://127.0.0.1:'+str(info['port']);c=InternetConnect(root/'internet-connect.json',s.server_port,test_endpoint=origin);pc.CONNECT=c;c.config={'host':'connect.example.com','key':key,'secret':'b'*64,'enabled':True};c.start()
  rid=hashlib.sha256(c.config['secret'].encode()).hexdigest()[:48]; synthetic=c.route().split('://',1)[1]
  def request(path,body=None,cookie=None,range_header=None,wrong_pin=False):
   ws=websocket.create_connection(origin+'/client/'+rid,timeout=8);self.assertEqual(ws.recv(),'ready');a,b=socket.socketpair();a.settimeout(8)
   def send():
    try:
     while True:
      data=b.recv(32768)
      if not data:break
      ws.send_binary(data)
    except Exception:pass
   def recv():
    try:
     while True:
      data=ws.recv()
      if not isinstance(data,bytes):break
      b.sendall(data)
    except Exception:pass
    finally:
     try:b.shutdown(socket.SHUT_WR)
     except OSError:pass
   threading.Thread(target=send,daemon=True).start();threading.Thread(target=recv,daemon=True).start()
   tls=None
   try:
    trust=ssl.create_default_context(cafile=str(root/'relay-cert.pem'));trust.check_hostname=False;tls=trust.wrap_socket(a,server_hostname='relay.test');actual=hashlib.sha256(tls.getpeercert(binary_form=True)).hexdigest();self.assertEqual(actual,pin)
    if wrong_pin:
     if actual!='0'*64:raise ssl.SSLError('Client rejected wrong PC pin')
    h={'Host':synthetic,'Connection':'close'}
    if cookie:h['Cookie']=cookie
    if range_header:h['Range']=range_header
    data=b'' if body is None else json.dumps(body).encode()
    if body is not None:h.update({'Content-Type':'application/json','Content-Length':str(len(data))})
    request=('POST' if body is not None else 'GET')+' '+path+' HTTP/1.1\r\n'+''.join(k+': '+v+'\r\n' for k,v in h.items())+'\r\n';tls.sendall(request.encode()+data);r=http.client.HTTPResponse(tls);r.begin();return r.status,r.getheader('Set-Cookie'),r.read()
   finally:
    if tls:tls.close()
    else:a.close()
    b.close();ws.close(timeout=1)
  try:
   for _ in range(100):
    if c.status()['connected']:break
    time.sleep(.05)
   self.assertTrue(c.status()['connected'],c.status())
   self.assertEqual(request('/api/pair-status')[0],200)
   self.assertEqual(request('/api/health')[0],401)
   code=pc.DEVICE_STORE.invite();status,cookie,_=request('/api/pair',{'code':code,'name':'Test phone'});self.assertEqual(status,200);cookie=cookie.split(';')[0]
   self.assertEqual(request('/api/health',cookie=cookie)[0],200)
   audio=os.urandom(190000);row=pc.SHARES.upload(io.BytesIO(audio),len(audio),{'id':'test-audio','title':'Test'},lambda p:{'duration':10,'codec':'mp3','kbps':128},lambda m:'audio/mpeg');path='/api/audio-share?key='+row['key'];self.assertEqual(request(path,cookie=cookie,range_header='bytes=1000-')[2],audio[1000:]);self.assertEqual(request(path,cookie=cookie)[2],audio)
   self.assertEqual(request('/api/local-library',cookie=cookie)[0],403)
   with self.assertRaises(ssl.SSLError):request('/api/health',wrong_pin=True)
   with self.assertRaises(websocket.WebSocketBadStatusException):websocket.create_connection(origin+'/host/'+rid,header=['Authorization: Bearer '+'c'*64,'X-Relay-Access: '+key],timeout=3)
   with self.assertRaises(websocket.WebSocketBadStatusException):websocket.create_connection(origin+'/host/'+rid,header=['Authorization: Bearer '+c.config['secret'],'X-Relay-Access: '+('z'*40)],timeout=3)
   pc.DEVICE_STORE.revoke();self.assertEqual(request('/api/health',cookie=cookie)[0],401)
  finally:
   c.stop();s.shutdown();s.server_close();asyncio.run_coroutine_threadsafe(info['runner'].cleanup(),loop).result(10);loop.call_soon_threadsafe(loop.stop);t.join(2);loop.close();tmp.cleanup()
 def test_host_validation(self):
  self.assertEqual(public_host('https://relay-connect.onrender.com/'),'relay-connect.onrender.com')
  for bad in ('http://relay.example.com','https://localhost','https://127.0.0.1','https://example.com:444','https://user@example.com','https://example.com/path'):
   with self.assertRaises(ValueError):public_host(bad)

if __name__=='__main__':unittest.main()
