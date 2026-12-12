"""Optional Linux/JDK smoke test; requires openssl and a private IPv4 interface."""
import hashlib,ssl,subprocess,tempfile,threading,socket,os
from http.server import ThreadingHTTPServer,BaseHTTPRequestHandler
from pathlib import Path
class Handler(BaseHTTPRequestHandler):
 def do_GET(self):
  if self.path=='/api/health':self.send_response(200);self.send_header('Content-Length','2');self.end_headers();self.wfile.write(b'ok');return
  if self.path.startswith('/api/audio-share?') and self.headers.get('Cookie')=='relay_device='+'b'*43 and self.headers.get('Range')=='bytes=1-3':
   self.send_response(206);self.send_header('Content-Type','audio/mpeg');self.send_header('Content-Length','3');self.send_header('Content-Range','bytes 1-3/4');self.end_headers();self.wfile.write(bytes([2,3,4]));return
  if self.path=='/api/stream?id=abcdefghijk' and self.headers.get('Cookie')=='relay_device='+'b'*43 and self.headers.get('X-Relay-Authorized')=='true':
   self.send_response(200);self.send_header('Content-Type','audio/mpeg');self.end_headers();self.wfile.write(bytes([1,2,3,4]));return
  self.send_error(403)
with tempfile.TemporaryDirectory() as tmp:
 t=Path(tmp);cert=t/'cert.pem';key=t/'key.pem';subprocess.run(['openssl','req','-x509','-newkey','ec','-pkeyopt','ec_paramgen_curve:P-256','-nodes','-days','1','-subj','/CN=Relay smoke','-keyout',str(key),'-out',str(cert)],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
 ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);ctx.load_cert_chain(cert,key);s=ThreadingHTTPServer(('0.0.0.0',8766),Handler);s.socket=ctx.wrap_socket(s.socket,server_side=True,do_handshake_on_connect=False);threading.Thread(target=s.serve_forever,daemon=True).start()
 try:
  ip=socket.gethostbyname(socket.gethostname());fp=hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text())).hexdigest();d=Path(__file__).resolve().parent.parent/'app/src/main/java/com/relaymusic/player';cp=os.environ.get('RELAY_ANDROID_TEST_CLASSPATH','');
  if not cp:raise SystemExit('Set RELAY_ANDROID_TEST_CLASSPATH to the OkHttp, Okio and Kotlin runtime JARs from Gradle cache.')
  subprocess.run(['javac','-cp',cp,'-d',tmp,str(d/'InternetTunnel.java'),str(d/'PinnedConnection.java'),str(d/'LocalAudioProxy.java'),str(Path(__file__).with_name('PinSmoke.java'))],check=True);subprocess.run(['java','-cp',tmp+os.pathsep+cp,'com.relaymusic.player.PinSmoke',f'https://{ip}:8766',fp],check=True,timeout=20)
 finally:s.shutdown();s.server_close()
