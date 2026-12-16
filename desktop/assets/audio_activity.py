"""Windows playback activity only; no recording, process titles or media content."""
import ctypes as c
import os
import uuid
import time
import threading


def descendants(parents, root):
    own = {root}
    while True:
        more = {pid for pid, parent in parents.items() if parent in own} - own
        if not more:
            return own
        own.update(more)


def windows_processes():
    from ctypes import wintypes as w
    class Entry(c.Structure):
        _fields_ = [('size', w.DWORD), ('usage', w.DWORD), ('pid', w.DWORD),
                    ('heap', c.c_size_t), ('module', w.DWORD), ('threads', w.DWORD),
                    ('parent', w.DWORD), ('priority', w.LONG), ('flags', w.DWORD),
                    ('name', w.WCHAR * 260)]
    k = c.WinDLL('kernel32', use_last_error=True)
    k.CreateToolhelp32Snapshot.argtypes = [w.DWORD, w.DWORD]
    k.CreateToolhelp32Snapshot.restype = w.HANDLE
    k.CloseHandle.argtypes = [w.HANDLE]
    for name in ('Process32FirstW', 'Process32NextW'):
        fn = getattr(k, name); fn.argtypes = [w.HANDLE, c.POINTER(Entry)]; fn.restype = w.BOOL
    snap = k.CreateToolhelp32Snapshot(2, 0)
    if snap == c.c_void_p(-1).value or not snap:
        raise OSError('Process snapshot unavailable')
    try:
        entry = Entry(); entry.size = c.sizeof(entry); parents = {}
        ok = k.Process32FirstW(snap, c.byref(entry))
        if not ok: raise OSError('Process list unavailable')
        while ok:
            parents[entry.pid] = entry.parent
            ok = k.Process32NextW(snap, c.byref(entry))
        return parents
    finally:
        k.CloseHandle(snap)


def other_audio():
    """notification for system sounds, unknown for other audible output, False if silent; None if unavailable."""
    if os.name != 'nt': return None
    try: return windows_audio()
    except Exception: return None


_process_cache = (0.0, set())
_process_lock = threading.Lock()

def own_processes():
    global _process_cache
    with _process_lock:
        now=time.monotonic()
        if not _process_cache[1] or now-_process_cache[0]>=2.0:
            _process_cache=(now,descendants(windows_processes(),os.getpid()))
        return _process_cache[1]

def windows_audio():
    own = own_processes()
    class GUID(c.Structure):
        _fields_ = [('raw', c.c_ubyte * 16)]
        @classmethod
        def parse(cls, v): return cls.from_buffer_copy(uuid.UUID(v).bytes_le)
    raw = c.WinDLL('ole32')
    raw.CoInitializeEx.argtypes = [c.c_void_p, c.c_uint32]; raw.CoInitializeEx.restype = c.c_long
    hr = raw.CoInitializeEx(None, 0)
    if hr < 0 and hr & 0xffffffff != 0x80010106: return None
    refs = []
    def ptr():
        p = c.c_void_p(); refs.append(p); return p
    def method(obj, slot, result, *args):
        vt = c.cast(obj, c.POINTER(c.POINTER(c.c_void_p))).contents
        return c.WINFUNCTYPE(result, c.c_void_p, *args)(vt[slot])
    def check(hr):
        if hr < 0: raise OSError(f'Core Audio HRESULT {hr:#x}')
    def query(obj, guid):
        p = ptr(); g = GUID.parse(guid)
        check(method(obj,0,c.c_long,c.POINTER(GUID),c.POINTER(c.c_void_p))(obj,c.byref(g),c.byref(p)))
        return p
    try:
        enumerator = ptr(); clsid = GUID.parse('bcde0395-e52f-467c-8e3d-c4579291692e'); iid = GUID.parse('a95664d2-9614-4f35-a746-de8db63617e6')
        raw.CoCreateInstance.argtypes = [c.POINTER(GUID),c.c_void_p,c.c_uint32,c.POINTER(GUID),c.POINTER(c.c_void_p)]
        raw.CoCreateInstance.restype = c.c_long
        check(raw.CoCreateInstance(c.byref(clsid),None,1,c.byref(iid),c.byref(enumerator)))
        collection = ptr()
        check(method(enumerator,3,c.c_long,c.c_int,c.c_uint32,c.POINTER(c.c_void_p))(enumerator,0,1,c.byref(collection)))
        count = c.c_uint32(); check(method(collection,3,c.c_long,c.POINTER(c.c_uint32))(collection,c.byref(count)))
        if count.value == 0: return None
        unknown = False
        notification = False
        external = False
        for i in range(count.value):
            device=ptr(); check(method(collection,4,c.c_long,c.c_uint32,c.POINTER(c.c_void_p))(collection,i,c.byref(device)))
            manager=ptr(); g=GUID.parse('77aa99a0-1bd6-484f-8bc7-2c654c9a9b6f')
            check(method(device,3,c.c_long,c.POINTER(GUID),c.c_uint32,c.c_void_p,c.POINTER(c.c_void_p))(device,c.byref(g),23,None,c.byref(manager)))
            sessions=ptr(); check(method(manager,5,c.c_long,c.POINTER(c.c_void_p))(manager,c.byref(sessions)))
            n=c.c_int(); check(method(sessions,3,c.c_long,c.POINTER(c.c_int))(sessions,c.byref(n)))
            for j in range(n.value):
                try:
                    control=ptr(); check(method(sessions,4,c.c_long,c.c_int,c.POINTER(c.c_void_p))(sessions,j,c.byref(control)))
                    state=c.c_int(); check(method(control,3,c.c_long,c.POINTER(c.c_int))(control,c.byref(state)))
                    if state.value!=1: continue
                    control2=query(control,'bfb7ff88-7239-4fc9-8fa2-07c950be9c6d')
                    system_sound=method(control2,15,c.c_long)(control2)==0
                    pid=c.c_uint32(); result=method(control2,14,c.c_long,c.POINTER(c.c_uint32))(control2,c.byref(pid)); check(result)
                    if not system_sound and (not pid.value or pid.value in own): continue
                    if result!=0 and not system_sound: unknown=True; continue  # multi-process session cannot be attributed safely
                    meter=query(control,'c02216f6-8c67-4b5b-9d00-d008e73e0064')
                    peak=c.c_float(); check(method(meter,3,c.c_long,c.POINTER(c.c_float))(meter,c.byref(peak)))
                    if peak.value>=0.001:
                        if system_sound: notification=True
                        else: external=True
                except OSError: unknown=True
        return "unknown" if external else "notification" if notification else None if unknown else False
    finally:
        for obj in reversed(refs):
            if obj.value: method(obj,2,c.c_ulong)(obj)
        if hr>=0: raw.CoUninitialize()
