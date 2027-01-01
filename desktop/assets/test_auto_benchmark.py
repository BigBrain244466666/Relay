import json,os,pathlib,tempfile,time,unittest,wave,socket,struct,threading,subprocess
from unittest.mock import patch
import auto_benchmark as a
TOKEN='a'*64

def wire(port,req,timeout=5):
    b=json.dumps(req).encode()
    with socket.create_connection(('127.0.0.1',port),timeout=timeout) as s:
        s.sendall(struct.pack('!I',len(b))+b)
        deadline=time.monotonic()+timeout
        n=struct.unpack('!I',a.receive_exact(s,4,deadline))[0]
        return json.loads(a.receive_exact(s,n,deadline))

def req(i,action='status',phase='',token=TOKEN):
    return dict(id=i,action=action,phase=phase,token=token)

class AutoTest(unittest.TestCase):
    def test_fixture_and_allowlisted_ipc(self):
        with tempfile.TemporaryDirectory() as td:
            root=pathlib.Path(td)
            with patch.dict(os.environ,{'RELAY_AUTO_DIR':td,'RELAY_MUSIC_DIR':str(root/'music'),'RELAY_AUTO_SOCKET_TOKEN':TOKEN}):
                from disk_library import DiskLibrary
                with patch.multiple(a,RUN=td,LIBRARY=DiskLibrary(root/'music'),_started=False):
                    a.setup()
                    with wave.open(str(root/'test-signal.wav')) as f:self.assertEqual(f.getnframes(),85*24000)
                    self.assertEqual(a.LIBRARY.list()['tracks'][0]['id'],a.TRACK['id'])
                    calls=[];done=threading.Event()
                    class Window:
                        def evaluate_js(self,js):calls.append(js);return {'ok':True}
                    server=a.start(Window(),done.set)
                    try:
                        port=json.loads((root/'socket-endpoint.json').read_text())['port']
                        self.assertEqual(port,server.server_address[1])
                        self.assertTrue(wire(port,req(1,'ping'))['result']['ok'])
                        self.assertFalse(wire(port,req(2,'prepare','evil'))['result']['ok'])
                        self.assertTrue(wire(port,req(3,'prepare','halo_integrated'))['result']['ok'])
                        self.assertTrue(wire(port,req(4,'native_preflight'))['result']['ok'])
                        self.assertTrue(wire(port,req(5,'native_preflight_status'))['result']['ok'])
                        self.assertTrue(wire(port,req(6,'quit'))['result']['ok'])
                        self.assertTrue(done.wait(2));self.assertEqual(len(calls),4)
                        self.assertFalse((root/'response.json').exists())
                    finally:server.shutdown();server.server_close()

    def test_real_socket_stress_and_failures(self):
        calls=[]
        def dispatch(action,phase):
            calls.append((action,phase))
            if phase=='slow':time.sleep(.25)
            if phase=='exception':raise RuntimeError('Injected frontend error')
            return {'ok':True,'count':len(calls)}
        server=a.CommandServer(TOKEN,dispatch,lambda:None)
        t=threading.Thread(target=server.serve_forever,daemon=True);t.start();port=server.server_address[1]
        try:
            for i in range(1,1001):
                r=wire(port,req(i));self.assertEqual(r['result']['count'],i)
            self.assertEqual(wire(port,req(1000))['result']['count'],1000)
            self.assertEqual(len(calls),1000)
            for bad in (req(1000,'seek'),req(1),req(1001,token='b'*64)):
                with self.assertRaises((EOFError,OSError)):wire(port,bad)
            self.assertEqual(len(calls),1000)
            # Force lost reply by closing immediately after full write.
            b=json.dumps(req(1001,'seek','slow')).encode()
            with socket.create_connection(('127.0.0.1',port)) as sock:
                sock.sendall(struct.pack('!I',len(b))+b)
            self.assertEqual(wire(port,req(1001,'seek','slow'))['result']['count'],1001)
            self.assertEqual(len(calls),1001)
            # Bounded client timeout while server runs, then replay same request.
            with self.assertRaises((TimeoutError,OSError)):wire(port,req(1002,'measure','slow'),.05)
            self.assertEqual(wire(port,req(1002,'measure','slow'))['result']['count'],1002)
            # Partial frame and oversize must not dispatch.
            with socket.create_connection(('127.0.0.1',port)) as sock:sock.sendall(struct.pack('!I',100)+b'{')
            with socket.create_connection(('127.0.0.1',port)) as sock:sock.sendall(struct.pack('!I',4097))
            r=wire(port,req(1003,'status','exception'));self.assertFalse(r['result']['ok'])
            self.assertEqual(wire(port,req(1003,'status','exception')),r)
            self.assertEqual(wire(port,req(1004))['result']['count'],1004)
            print('1000 successful real TCP exchanges + duplicates, disconnect, timeout, malformed, unauthorized and dispatch failure recovery')
        finally:server.shutdown();server.server_close();t.join(2)

    @unittest.skipUnless(os.name=='nt','Windows PowerShell client test')
    def test_actual_windows_runner_client(self):
        calls=[]
        def dispatch(action,phase):
            calls.append(action)
            if phase=='slow':time.sleep(2.7)
            return {'ok':True,'count':len(calls)}
        server=a.CommandServer(TOKEN,dispatch,lambda:None)
        t=threading.Thread(target=server.serve_forever,daemon=True);t.start()
        try:
            script=pathlib.Path(__file__).resolve().parents[2]/'major-v6/benchmark/Test-SocketClient.ps1'
            result=subprocess.run(['powershell.exe','-NoProfile','-ExecutionPolicy','Bypass','-File',str(script),str(server.server_address[1]),TOKEN],capture_output=True,text=True,timeout=90)
            print(result.stdout,result.stderr)
            self.assertEqual(result.returncode,0)
            self.assertEqual(len(calls),1001) # delayed command is executed only once despite client retry
        finally:server.shutdown();server.server_close();t.join(2)
