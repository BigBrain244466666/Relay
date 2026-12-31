"""Windows shell identity and per-user Start menu registration."""
import os, pathlib, ctypes, uuid
from ctypes import wintypes
APP_ID = "RelayMusic.IntegratedHaloAlpha.Player" if os.environ.get("RELAY_MIGRATION_ALPHA") == "1" else "RelayMusic.Desktop.Player"

class GUID(ctypes.Structure):
    _fields_ = [('bytes', ctypes.c_ubyte * 16)]
    @classmethod
    def parse(cls, value): return cls.from_buffer_copy(uuid.UUID(value).bytes_le)

class PROPERTYKEY(ctypes.Structure):
    _fields_ = [('fmtid', GUID), ('pid', ctypes.c_uint32)]

class PROPVARIANT(ctypes.Structure):
    # Native PROPVARIANT layout (VT_LPWSTR uses the first union pointer).
    _fields_ = [('vt',ctypes.c_ushort), ('reserved',ctypes.c_ushort*3), ('value',ctypes.c_void_p*2)]


def set_taskbar_properties(hwnd, launcher, icon_path):
    """Set per-window shell properties before showing the native form."""
    shell = ctypes.WinDLL('shell32')
    get = shell.SHGetPropertyStoreForWindow
    get.argtypes = [wintypes.HWND, ctypes.POINTER(GUID), ctypes.POINTER(ctypes.c_void_p)]
    get.restype = ctypes.c_long
    iid = GUID.parse('886d8eeb-8cf2-4446-8d02-cdba1dbdcf99')
    fmtid = GUID.parse('9f4c2855-9f79-4b39-a8d0-e1d42de1d5f3')
    store = ctypes.c_void_p()
    def check(hr):
        if hr < 0: raise OSError(f'Property store HRESULT {hr:#x}')
    check(get(hwnd, ctypes.byref(iid), ctypes.byref(store)))
    vtable = ctypes.cast(store, ctypes.POINTER(ctypes.POINTER(ctypes.c_void_p))).contents
    release = ctypes.WINFUNCTYPE(ctypes.c_ulong, ctypes.c_void_p)(vtable[2])
    set_value = ctypes.WINFUNCTYPE(ctypes.c_long, ctypes.c_void_p, ctypes.POINTER(PROPERTYKEY), ctypes.POINTER(PROPVARIANT))(vtable[6])
    try:
        values = [(3, str(icon_path)+',0')]
        if launcher and pathlib.Path(launcher).is_file():
            values = [(2, '"'+launcher+'"'), (3, launcher+',0'), (4, '@'+launcher+',-1')]
        values.append((5, APP_ID))  # Explicit window ID must be set last.
        for pid, value in values:
            key = PROPERTYKEY(fmtid, pid)
            pv = PROPVARIANT()
            buf = ctypes.create_unicode_buffer(value)
            pv.vt = 31  # VT_LPWSTR; SetValue copies the string.
            pv.value[0] = ctypes.addressof(buf)
            check(set_value(store, ctypes.byref(key), ctypes.byref(pv)))
    finally: release(store)

def _register_start_shortcut(launcher, folder):
    """Create a Start menu link with the same explicit AppUserModelID as the window."""
    ole=ctypes.WinDLL('ole32'); link=ctypes.c_void_p()
    def check(hr):
        if hr < 0: raise OSError(f'Shell link HRESULT {hr:#x}')
    def method(obj,index,result,*args):
        vt=ctypes.cast(obj,ctypes.POINTER(ctypes.POINTER(ctypes.c_void_p))).contents
        return ctypes.WINFUNCTYPE(result,ctypes.c_void_p,*args)(vt[index])
    def release(obj): method(obj,2,ctypes.c_ulong)(obj)
    def query(obj,iid):
        out=ctypes.c_void_p();g=GUID.parse(iid)
        check(method(obj,0,ctypes.c_long,ctypes.POINTER(GUID),ctypes.POINTER(ctypes.c_void_p))(obj,ctypes.byref(g),ctypes.byref(out)));return out
    ole.CoCreateInstance.argtypes=[ctypes.POINTER(GUID),ctypes.c_void_p,ctypes.c_uint32,ctypes.POINTER(GUID),ctypes.POINTER(ctypes.c_void_p)]
    ole.CoCreateInstance.restype=ctypes.c_long
    cls=GUID.parse('00021401-0000-0000-c000-000000000046'); iid=GUID.parse('000214f9-0000-0000-c000-000000000046')
    check(ole.CoCreateInstance(ctypes.byref(cls),None,1,ctypes.byref(iid),ctypes.byref(link)))
    try:
        for index,value in [(20,launcher),(9,str(pathlib.Path(launcher).parent)),(7,'Relay Music')]:
            check(method(link,index,ctypes.c_long,wintypes.LPCWSTR)(link,value))
        check(method(link,17,ctypes.c_long,wintypes.LPCWSTR,ctypes.c_int)(link,launcher,0))
        store=query(link,'886d8eeb-8cf2-4446-8d02-cdba1dbdcf99')
        try:
            key=PROPERTYKEY(GUID.parse('9f4c2855-9f79-4b39-a8d0-e1d42de1d5f3'),5);pv=PROPVARIANT();buf=ctypes.create_unicode_buffer(APP_ID);pv.vt=31;pv.value[0]=ctypes.addressof(buf)
            check(method(store,6,ctypes.c_long,ctypes.POINTER(PROPERTYKEY),ctypes.POINTER(PROPVARIANT))(store,ctypes.byref(key),ctypes.byref(pv)))
            check(method(store,7,ctypes.c_long)(store))
        finally:release(store)
        persist=query(link,'0000010b-0000-0000-c000-000000000046')
        try:
            folder=pathlib.Path(folder);folder.mkdir(parents=True,exist_ok=True)
            check(method(persist,6,ctypes.c_long,wintypes.LPCWSTR,wintypes.BOOL)(persist,str(folder/'Relay Music.lnk'),True))
        finally:release(persist)
    finally:release(link)

def register_start_shortcut(launcher, folder=None):
    if os.environ.get("RELAY_MIGRATION_ALPHA") == "1": return None
    # before_show may run on a worker thread; initialize COM on that thread.
    ole=ctypes.WinDLL('ole32'); ole.CoInitializeEx.argtypes=[ctypes.c_void_p,ctypes.c_uint32];ole.CoInitializeEx.restype=ctypes.c_long
    hr=ole.CoInitializeEx(None,2)
    if hr < 0 and (hr & 0xffffffff)!=0x80010106:raise OSError(f'COM initialization HRESULT {hr:#x}')
    try:
        if folder is None:folder=pathlib.Path(os.environ['APPDATA'])/'Microsoft/Windows/Start Menu/Programs'
        _register_start_shortcut(str(launcher),folder)
    finally:
        if hr>=0:ole.CoUninitialize()
