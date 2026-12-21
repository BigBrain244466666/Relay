"""Stable ctypes ABI definitions for Windows audio monitoring and guarded volume recovery.

Only type descriptions, GUID values and DLL entry points are cached. COM
interface pointers are never cached across requests, threads or device changes.
The module can be imported on non-Windows systems for tests.
"""
import ctypes as c
from ctypes import wintypes as w
from functools import lru_cache
import uuid

class GUID(c.Structure):
    _fields_ = [('raw', c.c_ubyte * 16)]

    @classmethod
    def parse(cls, value):
        return cls.from_buffer_copy(_guid_bytes(value))

@lru_cache(maxsize=32)
def _guid_bytes(value):
    return uuid.UUID(value).bytes_le

class Key(c.Structure):
    _fields_ = [('fmtid', GUID), ('pid', c.c_uint32)]

class Variant(c.Structure):
    _fields_ = [('vt', c.c_ushort), ('reserved', c.c_ushort * 3), ('value', c.c_void_p * 2)]

class ProcessEntry(c.Structure):
    _fields_ = [('size', w.DWORD), ('usage', w.DWORD), ('pid', w.DWORD),
                ('heap', c.c_size_t), ('module', w.DWORD), ('threads', w.DWORD),
                ('parent', w.DWORD), ('priority', w.LONG), ('flags', w.DWORD),
                ('name', w.WCHAR * 260)]

@lru_cache(maxsize=1)
def ole32():
    raw = c.WinDLL('ole32')
    raw.CoInitializeEx.argtypes = [c.c_void_p, c.c_uint32]
    raw.CoInitializeEx.restype = c.c_long
    raw.CoUninitialize.argtypes = []
    raw.CoUninitialize.restype = None
    raw.CoCreateInstance.argtypes = [c.POINTER(GUID), c.c_void_p, c.c_uint32, c.POINTER(GUID), c.POINTER(c.c_void_p)]
    raw.CoCreateInstance.restype = c.c_long
    raw.PropVariantClear.argtypes = [c.POINTER(Variant)]
    raw.PropVariantClear.restype = c.c_long
    raw.CoTaskMemFree.argtypes = [c.c_void_p]
    raw.CoTaskMemFree.restype = None
    return raw

@lru_cache(maxsize=1)
def kernel32():
    k = c.WinDLL('kernel32', use_last_error=True)
    k.CreateToolhelp32Snapshot.argtypes = [w.DWORD, w.DWORD]
    k.CreateToolhelp32Snapshot.restype = w.HANDLE
    k.CloseHandle.argtypes = [w.HANDLE]
    k.CloseHandle.restype = w.BOOL
    for name in ('Process32FirstW', 'Process32NextW'):
        fn = getattr(k, name)
        fn.argtypes = [w.HANDLE, c.POINTER(ProcessEntry)]
        fn.restype = w.BOOL
    return k

@lru_cache(maxsize=32)
def prototype(result, args):
    # Only a fixed set of ABI types from the two audio monitors reaches here.
    # Never cache a vtable address or an interface instance.
    return c.WINFUNCTYPE(result, c.c_void_p, *args)

def method(obj, slot, result, *args):
    vt = c.cast(obj, c.POINTER(c.POINTER(c.c_void_p))).contents
    return prototype(result, args)(vt[slot])

def check(hr):
    if hr < 0:
        raise OSError(f'Core Audio HRESULT {hr:#x}')

def release(obj):
    if obj.value:
        method(obj, 2, c.c_ulong)(obj)
        obj.value = None

def finish(raw, hr, refs):
    # A failed Release must not skip the remaining references or CoUninitialize.
    first_error = None
    try:
        for obj in refs:
            try:
                release(obj)
            except Exception as exc:
                if first_error is None:
                    first_error = exc
    finally:
        if hr >= 0:
            raw.CoUninitialize()
    if first_error is not None:
        raise first_error

def cache_counts():
    return {'guid_values': _guid_bytes.cache_info().currsize,
            'com_prototypes': prototype.cache_info().currsize,
            'ole32_bindings': ole32.cache_info().currsize,
            'kernel32_bindings': kernel32.cache_info().currsize}
