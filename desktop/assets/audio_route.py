"""Read the default local audio output without scanning Bluetooth or opening microphones."""
import ctypes as c
import os
import re
import sys
import uuid


def headphone_name(name):
    return bool(re.search(r'headphones?|headsets?|earbuds?|earphones?|airpods|buds\b|kopfhörer|casque|écouteurs', name or '', re.I))


def windows_route():
    class GUID(c.Structure):
        _fields_ = [('raw', c.c_ubyte * 16)]
        @classmethod
        def parse(cls, v): return cls.from_buffer_copy(uuid.UUID(v).bytes_le)
    class Key(c.Structure):
        _fields_ = [('fmtid', GUID), ('pid', c.c_uint32)]
    class Variant(c.Structure):
        _fields_ = [('vt', c.c_ushort), ('reserved', c.c_ushort * 3), ('value', c.c_void_p * 2)]
    # WinDLL avoids implicit HRESULT exceptions, allowing RPC_E_CHANGED_MODE.
    raw = c.WinDLL('ole32')
    raw.CoInitializeEx.argtypes = [c.c_void_p, c.c_uint32]
    raw.CoInitializeEx.restype = c.c_long
    hr = raw.CoInitializeEx(None, 0)
    if hr < 0 and hr & 0xffffffff != 0x80010106: return None
    def method(obj, slot, result, *args):
        vt = c.cast(obj, c.POINTER(c.POINTER(c.c_void_p))).contents
        return c.WINFUNCTYPE(result, c.c_void_p, *args)(vt[slot])
    def release(obj):
        if obj.value: method(obj, 2, c.c_ulong)(obj)
    def check(hr):
        if hr < 0: raise OSError(f'Core Audio HRESULT {hr:#x}')
    enumerator, device, store = c.c_void_p(), c.c_void_p(), c.c_void_p()
    try:
        clsid=GUID.parse('bcde0395-e52f-467c-8e3d-c4579291692e'); iid=GUID.parse('a95664d2-9614-4f35-a746-de8db63617e6')
        raw.CoCreateInstance.argtypes=[c.POINTER(GUID),c.c_void_p,c.c_uint32,c.POINTER(GUID),c.POINTER(c.c_void_p)]
        raw.CoCreateInstance.restype=c.c_long
        check(raw.CoCreateInstance(c.byref(clsid),None,1,c.byref(iid),c.byref(enumerator)))
        check(method(enumerator,4,c.c_long,c.c_int,c.c_int,c.POINTER(c.c_void_p))(enumerator,0,1,c.byref(device)))
        check(method(device,4,c.c_long,c.c_uint32,c.POINTER(c.c_void_p))(device,0,c.byref(store)))
        def prop(guid,pid):
            key=Key(GUID.parse(guid),pid);v=Variant()
            try:
                check(method(store,5,c.c_long,c.POINTER(Key),c.POINTER(Variant))(store,c.byref(key),c.byref(v)))
                if v.vt==19: return (v.value[0] or 0)&0xffffffff
                if v.vt==31 and v.value[0]: return c.wstring_at(v.value[0])
                return None
            finally: raw.PropVariantClear(c.byref(v))
        form=prop('1da5d803-d492-4edd-8c23-e0c0ffee7f0e',0)
        if form in (3,5): return True
        name=prop('a45c254e-df1c-4efd-8020-67d146a850e0',14)
        if headphone_name(name): return True
        return False if form is not None or name else None
    except (OSError,ValueError): return None
    finally:
        release(store);release(device);release(enumerator)
        if hr>=0: raw.CoUninitialize()


def mac_route():
    def four(s): return int.from_bytes(s.encode('ascii'),'big')
    class Address(c.Structure):
        _fields_=[('selector',c.c_uint32),('scope',c.c_uint32),('element',c.c_uint32)]
    audio=c.CDLL('/System/Library/Frameworks/CoreAudio.framework/CoreAudio')
    cf=c.CDLL('/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation')
    get=audio.AudioObjectGetPropertyData
    get.argtypes=[c.c_uint32,c.POINTER(Address),c.c_uint32,c.c_void_p,c.POINTER(c.c_uint32),c.c_void_p]
    get.restype=c.c_int32
    def read(obj,selector,scope,typ):
        addr=Address(four(selector),four(scope),0);v=typ();n=c.c_uint32(c.sizeof(v))
        return v.value if get(obj,c.byref(addr),0,None,c.byref(n),c.byref(v))==0 else None
    device=read(1,'dOut','glob',c.c_uint32)
    if not device: return None
    source=read(device,'ssrc','outp',c.c_uint32)
    if source==four('hdpn'): return True
    name_ref=read(device,'lnam','glob',c.c_void_p)
    name=''
    if name_ref:
        cf.CFStringGetCString.argtypes=[c.c_void_p,c.c_char_p,c.c_long,c.c_uint32];cf.CFStringGetCString.restype=c.c_bool
        cf.CFRelease.argtypes=[c.c_void_p];cf.CFRelease.restype=None
        try:
            buf=c.create_string_buffer(1024)
            if cf.CFStringGetCString(name_ref,buf,len(buf),0x08000100): name=buf.value.decode('utf8','replace')
        finally: cf.CFRelease(name_ref)
    if headphone_name(name): return True
    return False if name or source is not None else None


def personal_output():
    try:
        if os.name=='nt': return windows_route()
        if sys.platform=='darwin': return mac_route()
    except Exception: pass
    return None
