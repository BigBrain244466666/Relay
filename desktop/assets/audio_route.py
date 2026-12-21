"""Read the default local audio output without scanning Bluetooth or opening microphones."""
import ctypes as c
import os
import re
import sys
import time
import threading
import math
from core_audio_abi import GUID, Key, Variant, ole32, method, check, finish


def headphone_name(name):
    return bool(re.search(r'headphones?|headsets?|earbuds?|earphones?|airpods|buds\b|kopfhörer|casque|écouteurs', name or '', re.I))


class ReconnectVolumeGuard:
    """Guard playback and recover a full-scale reset on the exact pre-sleep output."""
    def __init__(self):
        self.levels = {}
        self.active = None
        self.expected = None
        self.deadline = 0.0
        self.settle_until = 0.0
        self.blocked = False
        self.power_epoch = 0
        self.restore_key = None
        self.restore_until = 0
        self.attempts = self.retry_at = 0
        self.suspended = False
        self.wake_pending = False
        self.wake_blocked = False
        self.wake_expected = None
        self.last_poll = None
        self.last_wall = None
        self.wake_headphones = False
        self.wake_observed = False

    def power_event(self, suspended, now):
        # Preserve endpoint levels across sleep even when the device ID is unchanged.
        if suspended:
            if self.suspended: return self.power_epoch
            self.suspended = True
            self.wake_expected = self.levels.get(self.active)
            self.wake_headphones = bool(self.active and self.active[1])
        else:
            if not self.suspended and self.wake_pending: return self.power_epoch
            if not self.suspended:
                self.restore_key = None
                self.wake_expected = self.levels.get(self.active)
                self.wake_headphones = bool(self.active and self.active[1])
            self.suspended = False
        if suspended or not self.restore_key:
            self.restore_key = self.active if self.wake_headphones else None
        self.restore_until = 0 if suspended else now + 30
        self.attempts = 0
        self.retry_at = 0
        self.power_epoch += 1
        self.wake_pending = True
        self.wake_blocked = True
        self.wake_observed = False
        self.last_poll = now
        return self.power_epoch

    def poll(self, now, wall=None):
        # Fallback when the system event was missed (e.g. WebView frozen).
        gap = (self.last_poll is not None and now-self.last_poll > 8) or (wall is not None and self.last_wall is not None and wall-self.last_wall > 8)
        if gap and not self.suspended and not self.wake_pending:
            self.power_event(False, now)
        self.last_poll = now
        self.last_wall = wall

    def recover(self, key, now, read, write):
        level = read()
        target = self.wake_expected
        if (self.suspended or (key, True) != self.restore_key or now > self.restore_until
                or target is None or not 0 <= target < .995 or self.attempts >= 3
                or now < self.retry_at or not .995 <= level <= 1):
            return level
        # Re-check immediately before writing. Respect a concurrent manual reduction.
        level = read()
        if not .995 <= level <= 1:
            return level
        self.attempts += 1
        self.retry_at = now + 1
        try:
            write(target)
            level = read()
        except (ValueError, OSError):
            return 1.0
        if not 0 <= level <= target + .015:
            return 1.0
        self.settle_until = now + .75
        return level

    def observe(self, endpoint, headphones, level, now):
        key = (endpoint, headphones)
        if self.suspended:
            return
        if self.wake_pending:
            self.wake_observed = True
            if not headphones:
                # Do not unexpectedly resume through speakers after losing headphones.
                self.wake_blocked = self.wake_headphones
                if not self.wake_blocked:
                    self.active = key
                    self.blocked = False
                    self.settle_until = now
                return
            if level is None or not math.isfinite(level) or not 0 <= level <= 1:
                self.wake_blocked = True
                return
            expected = self.levels.get(key, self.wake_expected)
            if level >= .995 and (expected is None or expected < .995):
                self.wake_blocked = True
                return
            if self.wake_blocked or key != self.active:
                self.settle_until = now + .75
            self.wake_blocked = False
            self.active = key
            self.expected = level
            self.blocked = False
            # Keep the old level reference until the user confirms playback.
            return
        if key != self.active:
            self.active = key
            self.expected = self.levels.get(key) if headphones else None
            self.deadline = now + 3.0
            self.settle_until = now + .75 if headphones and self.expected is not None else now
            self.blocked = False
        if not headphones:
            return
        if level is None or not math.isfinite(level) or not 0 <= level <= 1:
            return
        if self.expected is not None and self.expected < .995:
            if level >= .995 and (now <= self.deadline or self.blocked):
                self.blocked = True
                return
            if self.blocked and level < .995:
                self.blocked = False
                self.settle_until = now + .35
            if level < .995 and abs(level-self.expected) > .015:
                self.expected = level
        self.levels[key] = level
        if len(self.levels)>64:
            self.levels.pop(next(iter(self.levels)))
        if now > self.deadline and not self.blocked:
            self.expected = None

    def ready(self, now):
        return not self.suspended and not self.wake_blocked and not self.blocked and (not self.wake_pending or self.wake_observed) and now >= self.settle_until

    def confirm_wake(self, epoch, now):
        if epoch != self.power_epoch or not self.ready(now): return False
        if self.wake_pending:
            self.wake_pending = False
            if self.active and self.active[1] and self.expected is not None:
                self.levels[self.active] = self.expected
                self.deadline = max(self.restore_until, now + 15.0)
        return True


_guard = ReconnectVolumeGuard()
_guard_lock = threading.Lock()


def windows_route(protect_volume=False):
    raw = ole32()
    hr = raw.CoInitializeEx(None, 0)
    if hr < 0 and hr & 0xffffffff != 0x80010106: return None
    enumerator, device, store, endpoint_volume = c.c_void_p(), c.c_void_p(), c.c_void_p(), c.c_void_p()
    try:
        clsid=GUID.parse('bcde0395-e52f-467c-8e3d-c4579291692e'); iid=GUID.parse('a95664d2-9614-4f35-a746-de8db63617e6')
        check(raw.CoCreateInstance(c.byref(clsid),None,1,c.byref(iid),c.byref(enumerator)))
        hr_device = method(enumerator,4,c.c_long,c.c_int,c.c_int,c.POINTER(c.c_void_p))(enumerator,0,1,c.byref(device))
        if hr_device & 0xffffffff == 0x80070490:  # no default endpoint
            if protect_volume: _guard.active = None
            return False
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
                raw.CoTaskMemFree(endpoint_id)
        if not key: return headphones
        now = time.monotonic()
        if not headphones:
            _guard.observe(key, False, None, now)
            return False
        try:
            # IAudioEndpointVolume scalar methods. Mute is independent and untouched.
            iid = GUID.parse('5cdf2c82-841e-4546-9722-0cf74078229a')
            check(method(device,3,c.c_long,c.POINTER(GUID),c.c_uint32,c.c_void_p,c.POINTER(c.c_void_p))(device,c.byref(iid),23,None,c.byref(endpoint_volume)))
            def read_level():
                value = c.c_float()
                check(method(endpoint_volume,9,c.c_long,c.POINTER(c.c_float))(endpoint_volume,c.byref(value)))
                return float(value.value)
            def lower_level(target):
                check(method(endpoint_volume,7,c.c_long,c.c_float,c.c_void_p)(endpoint_volume,target,None))
            level = _guard.recover(key, now, read_level, lower_level)
            _guard.observe(key, True, level, now)
            return _guard.ready(now)
        except (OSError,ValueError):
            return headphones if _guard.ready(now) and not _guard.wake_pending else False
    except (OSError,ValueError): return None
    finally:
        finish(raw, hr, (endpoint_volume, store, device, enumerator))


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


_protection = False

def _watch_wake(epoch):
    for _ in range(60):
        with _guard_lock:
            if not _protection or epoch != _guard.power_epoch or _guard.suspended:
                return
            try: windows_route(True)
            except Exception: pass
        time.sleep(.5)

def power_event(suspended):
    with _guard_lock:
        if suspended and _protection and not _guard.suspended:
            # Some drivers drop their endpoint as Suspend is delivered.
            # Preserve the last valid snapshot when the fresh read has no device.
            before = _guard.active
            try: windows_route(True)
            except Exception: pass
            if _guard.active is None:
                _guard.active = before
        epoch = _guard.power_event(suspended, time.monotonic())
    if not suspended and _protection:
        threading.Thread(target=_watch_wake,args=(epoch,),daemon=True).start()
    return epoch


def route_status(protect_volume=True, confirm_epoch=None):
    if os.name != 'nt':
        return {'connected': personal_output(protect_volume), 'epoch': 0, 'blocked': False}
    global _protection, _guard
    with _guard_lock:
        if _protection and not protect_volume:
            _guard = ReconnectVolumeGuard()
        _protection = protect_volume
        if protect_volume:
            _guard.poll(time.monotonic(), time.time())
            _guard.wake_observed = False
        try: connected = windows_route(protect_volume)
        except Exception: connected = None
        now = time.monotonic()
        blocked = bool(protect_volume and (_guard.suspended or _guard.wake_blocked or _guard.blocked or (_guard.wake_pending and not _guard.ready(now))))
        if protect_volume and confirm_epoch is not None and _guard.wake_pending:
            blocked = blocked or not _guard.confirm_wake(confirm_epoch, now)
        return {'connected': connected, 'epoch': _guard.power_epoch, 'blocked': blocked}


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
