import json, socket, struct, threading, tempfile, unittest
from pathlib import Path
from contextlib import contextmanager
import nearby

@contextmanager
def peer(handler):
    a,b=socket.socketpair();a.settimeout(3);b.settimeout(3);errors=[]
    def run():
        try:
            with b:handler(b)
        except Exception as e:errors.append(e)
    t=threading.Thread(target=run);t.start()
    try:
        with a:yield a
    finally:t.join(4)
    if errors:raise errors[0]

def reply(s,obj):
    b=json.dumps(obj).encode();s.sendall(struct.pack('>I',len(b))+b)

class TestNearby(unittest.TestCase):
    def test_wire_address(self):
        a=nearby.address_bytes('ABCDEF123456');self.assertEqual(len(a),30);self.assertEqual(struct.unpack('<HQ',a[:10]),(32,0xABCDEF123456));self.assertEqual(a[10:26],nearby.SERVICE.bytes_le);self.assertEqual(a[26:],b'\0'*4)
        with self.assertRaises(ValueError):nearby.address_bytes('wrong')
    def test_inventory(self):
        def phone(s):
            self.assertEqual(nearby.exact(s,5),b'RLY1\x01');reply(s,{'format':'relay-inventory-1','tracks':[],'deviceId':'test'})
        self.assertEqual(nearby.inventory('test',connect=lambda _:peer(phone))['deviceId'],'test')
    def test_verified_bundle(self):
        payload=b'fixture'*10000
        def phone(s):
            self.assertEqual(nearby.exact(s,5),b'RLY1\x02');n=struct.unpack('>Q',nearby.exact(s,8))[0];reply(s,{'ready':True});self.assertEqual(nearby.exact(s,n),payload);reply(s,{'received':True,'count':1})
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)/'bundle.zip';p.write_bytes(payload);self.assertEqual(nearby.send_bundle('test',p,connect=lambda _:peer(phone))['count'],1)
    def test_no_false_success(self):
        def phone(s):
            nearby.exact(s,13);reply(s,{'error':'Phone busy'})
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)/'bundle.zip';p.write_bytes(b'data')
            with self.assertRaisesRegex(RuntimeError,'Phone busy'):nearby.send_bundle('test',p,connect=lambda _:peer(phone))
    def test_invalid_size(self):
        def phone(s):nearby.exact(s,5);s.sendall(struct.pack('>I',2_000_001))
        with self.assertRaises(ValueError):nearby.inventory('test',connect=lambda _:peer(phone))
if __name__=='__main__':unittest.main()
