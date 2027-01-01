"""Device-free actual helper capability test, no third-party dependencies."""
import base64, hashlib, math, os, secrets, socket, struct, subprocess, sys

def exact(sock, n):
    data=b''
    while len(data)<n:
        part=sock.recv(n-len(data))
        if not part: raise EOFError('Helper closed socket')
        data+=part
    return data

def send(sock,payload,op=2):
    mask=os.urandom(4); n=len(payload)
    header=bytes([128|op,128|n]) if n<126 else bytes([128|op,128|126])+struct.pack('!H',n)
    sock.sendall(header+mask+bytes(v^mask[i%4] for i,v in enumerate(payload)))

def recv(sock):
    a,b=exact(sock,2); assert a==130 and not b&128,(a,b)
    n=b&127
    if n==126:n=struct.unpack('!H',exact(sock,2))[0]
    elif n==127:n=struct.unpack('!Q',exact(sock,8))[0]
    assert n<=10000
    return exact(sock,n)

def probe(exe):
    token=secrets.token_urlsafe(32)
    p=subprocess.Popen([exe,'--integrated'],env={**os.environ,'RELAY_HALO_SOCKET_TOKEN':token},stdout=subprocess.PIPE,stderr=subprocess.PIPE,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
    try:
        # The helper announces a loopback port immediately. Bound startup even for stale executables.
        import concurrent.futures
        import threading,queue
        q=queue.Queue();threading.Thread(target=lambda:q.put(p.stdout.readline()),daemon=True).start()
        portline=q.get(timeout=8);assert portline.startswith(b'PORT '),portline
        port=int(portline[5:]);key=base64.b64encode(os.urandom(16)).decode()
        with socket.create_connection(('127.0.0.1',port),timeout=5) as sock:
            sock.sendall((f'GET /{token} HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\nOrigin: http://localhost:8765\r\n\r\n').encode())
            hdr=b''
            while not hdr.endswith(b'\r\n\r\n'):
                hdr+=exact(sock,1);assert len(hdr)<8192
            assert b' 101 ' in hdr,hdr
            expected=base64.b64encode(hashlib.sha1((key+'258EAFA5-E914-47DA-95CA-C5AB0DC85B11').encode()).digest())
            assert expected in hdr
            for seq in (1,2,3):
                pcm=[0.5*math.sin(2*math.pi*37*i/2048) for i in range(2048)]
                send(sock,struct.pack('<III2048f',0,seq,1,*pcm));reply=recv(sock)
                assert len(reply)==4108 and struct.unpack_from('<II',reply)==(0,seq)
                db=struct.unpack_from('<1024f',reply,12);assert all(math.isfinite(x) and -160<=x<=30 for x in db)
                assert max(range(1024),key=db.__getitem__)==37
                send(sock,struct.pack('<I521f',seq,*([0.0]*521)));reply=recv(sock)
                assert len(reply)==1548 and struct.unpack_from('<I',reply)[0]==seq
            send(sock,b'',8)
        print('Real integrated helper: authenticated WebSocket, 3 FFT tone peaks and interleaved contour ACKs passed')
    finally:
        if p.poll() is None:p.terminate()
        p.wait(timeout=5)
        p.stdout.close();p.stderr.close()

if __name__=='__main__':probe(sys.argv[1])
