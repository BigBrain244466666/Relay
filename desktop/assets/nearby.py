"""Native Windows Bluetooth RFCOMM; no OBEX wizard or external dependencies.
Only explicitly selected, authenticated OS-paired devices are accepted.
"""
import ctypes as C
import json, os, re, struct, uuid
from pathlib import Path

SERVICE=uuid.UUID('655ae6ef-0d82-4ce5-91fd-9a09291df006')
MAX_JSON=2_000_000
MAX_BUNDLE=2_100_000_000
class BluetoothAddress(C.Structure):
    _pack_=1
    _fields_=[('family',C.c_uint16),('address',C.c_uint64),('service',C.c_ubyte*16),('port',C.c_uint32)]
class SystemTime(C.Structure):
    _fields_=[(x,C.c_uint16) for x in ('year','month','dow','day','hour','minute','second','millis')]
class DeviceInfo(C.Structure):
    _fields_=[('size',C.c_uint32),('address',C.c_uint64),('deviceClass',C.c_uint32),('connected',C.c_int32),('remembered',C.c_int32),('authenticated',C.c_int32),('lastSeen',SystemTime),('lastUsed',SystemTime),('name',C.c_uint16*248)]
class SearchParams(C.Structure):
    _fields_=[('size',C.c_uint32),('authenticated',C.c_int32),('remembered',C.c_int32),('unknown',C.c_int32),('connected',C.c_int32),('inquiry',C.c_int32),('timeout',C.c_ubyte),('radio',C.c_void_p)]

def paired_devices():
    if os.name!='nt': return []
    b=C.WinDLL('bthprops.cpl',use_last_error=True)
    first=b.BluetoothFindFirstDevice; first.argtypes=[C.POINTER(SearchParams),C.POINTER(DeviceInfo)];first.restype=C.c_void_p
    nxt=b.BluetoothFindNextDevice;nxt.argtypes=[C.c_void_p,C.POINTER(DeviceInfo)];nxt.restype=C.c_int
    close=b.BluetoothFindDeviceClose;close.argtypes=[C.c_void_p];close.restype=C.c_int
    p=SearchParams();p.size=C.sizeof(p);p.authenticated=1;p.remembered=1
    d=DeviceInfo();d.size=C.sizeof(d);h=first(C.byref(p),C.byref(d));result=[]
    if not h:return result
    try:
        while True:
            if d.authenticated:
                addr=f'{d.address:012X}';name=bytes(d.name).decode('utf-16-le',errors='replace').split('\0',1)[0]
                if re.fullmatch('[0-9A-F]{12}',addr):result.append({'address':addr,'name':name or addr})
            d.size=C.sizeof(d)
            if not nxt(h,C.byref(d)):break
    finally:close(h)
    return list({x['address']:x for x in result}.values())

def address_bytes(address):
    if not isinstance(address,str) or not re.fullmatch('[0-9A-Fa-f]{12}',address):raise ValueError('Select a paired Bluetooth phone first')
    a=BluetoothAddress();a.family=32;a.address=int(address,16);a.service[:]=SERVICE.bytes_le;a.port=0
    return bytes(a)

class NativeSocket:
    def __init__(self,address):
        if os.name!='nt':raise RuntimeError('Direct Bluetooth is available on Windows only')
        if not isinstance(address,str) or address.upper() not in {d['address'] for d in paired_devices()}:raise ValueError('Pair this phone in Windows Bluetooth settings first')
        self.w=C.WinDLL('Ws2_32.dll');w=self.w; self.h=None;self.started=False
        def fn(name,restype,args):
            f=getattr(w,name);f.restype=restype;f.argtypes=args;return f
        H=C.c_size_t;I=C.c_int;P=C.c_void_p
        self.start=fn('WSAStartup',I,[C.c_ushort,P]);self.cleanup=fn('WSACleanup',I,[]);self.err=fn('WSAGetLastError',I,[])
        sock=fn('socket',H,[I,I,I]);self.closefn=fn('closesocket',I,[H]);connect=fn('connect',I,[H,P,I]);opt=fn('setsockopt',I,[H,I,I,P,I]);self.sendfn=fn('send',I,[H,P,I,I]);self.recvfn=fn('recv',I,[H,P,I,I]);
        data=C.create_string_buffer(512)
        if self.start(0x202,data):raise OSError('Windows Bluetooth socket initialization failed')
        self.started=True
        try:
            h=sock(32,1,3)
            if h==H(-1).value:raise self.failure('Bluetooth adapter unavailable')
            self.h=h
            def option(level,key,value):
                v=C.c_uint32(value)
                if opt(h,level,C.c_int(key).value,C.byref(v),4):raise self.failure('Bluetooth socket configuration')
            option(3,0x80000001,1) # SOL_RFCOMM / SO_BTH_AUTHENTICATE
            option(0xffff,0x1005,60000);option(0xffff,0x1006,180000)
            addr=C.create_string_buffer(address_bytes(address))
            if connect(h,addr,30):raise self.failure('Cannot reach Relay on phone; open Relay and enable Bluetooth sync')
            option(3,2,1) # SO_BTH_ENCRYPT, require encrypted link before exchanging data
        except BaseException:self.close();raise
    def failure(self,msg):return OSError(f'{msg} (Windows Bluetooth error {self.err()})')
    def close(self):
        if self.h is not None:self.closefn(self.h);self.h=None
        if self.started:self.cleanup();self.started=False
    def __enter__(self):return self
    def __exit__(self,*args):self.close()
    def sendall(self,b):
        while b:
            n=self.sendfn(self.h,b,len(b),0)
            if n<=0:raise self.failure('Bluetooth send interrupted')
            b=b[n:]
    def recv(self,n):
        b=C.create_string_buffer(n);r=self.recvfn(self.h,b,n,0)
        if r<0:raise self.failure('Bluetooth receive interrupted')
        return b.raw[:r]

def exact(s,n):
    out=bytearray()
    while len(out)<n:
        b=s.recv(min(65536,n-len(out)))
        if not b:raise OSError('Phone disconnected before confirming transfer')
        out.extend(b)
    return bytes(out)
def read_json(s):
    n=struct.unpack('>I',exact(s,4))[0]
    if not 0<n<=MAX_JSON:raise ValueError('Invalid phone response length')
    d=json.loads(exact(s,n).decode('utf-8'))
    if not isinstance(d,dict):raise ValueError('Invalid phone response')
    if d.get('error'):raise RuntimeError(str(d['error'])[:300])
    return d

def inventory(address,connect=NativeSocket):
    with connect(address) as s:
        s.sendall(b'RLY1\x01');return read_json(s)

def send_bundle(address,path,connect=NativeSocket,progress=None):
    path=Path(path);n=path.stat().st_size
    if not 0<n<=MAX_BUNDLE:raise ValueError('Bundle too large for nearby transfer')
    with connect(address) as s:
        s.sendall(b'RLY1\x02'+struct.pack('>Q',n));ready=read_json(s)
        if ready.get('ready') is not True:raise RuntimeError('Phone is not ready')
        sent=0
        with path.open('rb') as f:
            while True:
                b=f.read(65536)
                if not b:break
                s.sendall(b);sent+=len(b)
                if progress:progress(sent,n)
        result=read_json(s)
        if result.get('received') is not True:raise RuntimeError('Phone did not verify the music bundle')
        return result
