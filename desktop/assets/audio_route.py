"""Read the default local audio output without scanning Bluetooth or opening microphones."""
import ctypes as c
import os
import re
import sys
import uuid
import time
import threading
import math


def headphone_name(name):
    return bool(re.search(r'headphones?|headsets?|earbuds?|earphones?|airpods|buds\b|kopfhörer|casque|écouteurs', name or '', re.I))


class ReconnectVolumeGuard:
    """Short, per-headset protection against a driver restoring maximum volume.

    Never increase volume, never change mute, never copy between devices.
    A new device or a normal user adjustment is left alone.
    """
    def __init__(self):
        self.levels = {}
        self.active = None
        self.expected = None
        self.deadline = 0.0
        self.settle_until = 0.0
        self.failed = False
        self.corrections = 0

    def observe(self, endpoint, headphones, level, now):
        key = (endpoint, headphones)
        changed = key != self.active
        if changed:
            self.active = key
            self.expected = self.levels.get(key) if headphones else None
            self.deadline = now + 3.0
            self.settle_until = now + 3.0 if self.expected is not None and self.expected < .98 else now
            self.failed = False
            self.corrections = 0
        if not headphones or level is None or not math.isfinite(level) or not 0 <= level <= 1:
            return None
        if self.expected is not None and self.expected < .98:
            if level >= .995:
                if now <= self.deadline and self.corrections < 2:
                    return self.expected
                if self.failed or (now <= self.deadline and self.corrections >= 2):
                    self.failed = True
                    return None  # do not learn an unresolved reset as a preference
            elif self.failed or abs(level - self.expected) > .015:
                # A different, non-maximal level is a normal user/OS adjustment.
                self.expected = None
                self.settle_until = now
                self.failed = False
        self.levels[key] = level
        if len(self.levels) > 64:
            self.levels.pop(next(iter(self.levels)))
        if now > self.deadline and not self.failed:
            self.expected = None
        return None

    def result(self, level, now, success):
        self.failed = not success
        if success:
            self.corrections += 1
            self.levels[self.active] = level
        # Delay autoplay while the endpoint settles, or if a detected reset could not be fixed.
        self.settle_until = max(self.settle_until, now + .35)

    def ready(self, now):
        return not self.failed and now >= self.settle_until


_guard = ReconnectVolumeGuard()
_guard_lock = threading.Lock()


def windows_route(protect_volume=False):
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
    enumerator, device, store, endpoint_volume = c.c_void_p(), c.c_void_p(), c.c_void_p(), c.c_void_p()
    try:
        clsid=GUID.parse('bcde0395-e52f-467c-8e3d-c4579291692e'); iid=GUID.parse('a95664d2-9614-4f35-a746-de8db63617e6')
        raw.CoCreateInstance.argtypes=[c.POINTER(GUID),c.c_void_p,c.c_uint32,c.POINTER(GUID),c.POINTER(c.c_void_p)]
        raw.CoCreateInstance.restype=c.c_long
        check(raw.CoCreateInstance(c.byref(clsid),None,1,c.byref(iid),c.byref(enumerator)))
        hr_device = method(enumerator,4,c.c_long,c.c_int,c.c_int,c.POINTER(c.c_void_p))(enumerator,0,1,c.byref(device))
        if hr_device & 0xffffffff == 0x80070490:  # no default endpoint
            if protect_volume: _guard.active = None
            return None
        check(hr_device)
        check(method(device,4,c.c_long,c.c_uint32,c.POINTER(c.c_void_p))(device,0,c.byref(store)))
        def prop(guid,pid):
            key=Key(GUID.parse(guid),pid);v=Variant()
            try:
                check(method(store,5,c.c_long,c.POINTER(Key),c.POINTER(Variant))(store,c.byref(key),c.byref(v)))
                if v.vt==19: return (v.value[0] or 0)&0xffffffff
                if v.vt==31 and v.value[0]: return c.wstring_at(v.value[0])
                return None
            finally: raw.PropVariantClear(c.byref(v))
        try: form=prop('1da5d803-d492-4edd-8c23-e0c0ffee7f0e',0)
        except OSError: form=None
        try: name=prop('a45c254e-df1c-4efd-8020-67d146a850e0',14)
        except OSError: name=None
        headphones = True if form in (3,5) or headphone_name(name) else (False if form is not None or name else None)
        if not protect_volume or headphones is None:
            return headphones
        # IMMDevice::GetId identifies the exact endpoint, not its friendly name.
        endpoint_id = c.c_void_p()
        try:
            check(method(device,5,c.c_long,c.POINTER(c.c_void_p))(device,c.byref(endpoint_id)))
            key = c.wstring_at(endpoint_id.value) if endpoint_id.value else None
        finally:
            if endpoint_id.value:
                raw.CoTaskMemFree.argtypes = [c.c_void_p]
                raw.CoTaskMemFree.restype = None
                raw.CoTaskMemFree(endpoint_id)
        if not key: return headphones
        now = time.monotonic()
        if not headphones:
            _guard.observe(key, False, None, now)
            return False
        try:
            # IAudioEndpointVolume: read the master scalar; only write on a
            # recognized maximum-volume reconnect. Never write mute or session volume.
            iid = GUID.parse('5cdf2c82-841e-4546-9722-0cf74078229a')
            check(method(device,3,c.c_long,c.POINTER(GUID),c.c_uint32,c.c_void_p,c.POINTER(c.c_void_p))(device,c.byref(iid),23,None,c.byref(endpoint_volume)))
            def read_level():
                value = c.c_float()
                check(method(endpoint_volume,9,c.c_long,c.POINTER(c.c_float))(endpoint_volume,c.byref(value)))
                return float(value.value)
            level = read_level()
            target = _guard.observe(key, True, level, now)
            if target is not None:
                try:
                    # Re-read immediately; a concurrent volume adjustment wins.
                    actual = read_level()
                    if actual >= .995 and target < actual:
                        check(method(endpoint_volume,7,c.c_long,c.c_float,c.c_void_p)(endpoint_volume,c.c_float(target),None))
                        actual = read_level()
                    _guard.result(actual, now, actual < .995)
                except (OSError,ValueError):
                    _guard.result(level, now, False)
            return True if _guard.ready(now) else None
        except (OSError,ValueError):
            return headphones if _guard.ready(now) else None
    except (OSError,ValueError): return None
    finally:
        release(endpoint_volume);release(store);release(device);release(enumerator)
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


def personal_output(protect_volume=False):
    global _guard
    try:
        if os.name=='nt':
            with _guard_lock:
                if not protect_volume:
                    _guard = ReconnectVolumeGuard()
                return windows_route(protect_volume)
        if sys.platform=='darwin': return mac_route()
    except Exception: pass
    return None
