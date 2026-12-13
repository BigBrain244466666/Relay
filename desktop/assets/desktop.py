"""Dedicated Windows WebView2 shell with a native application/taskbar icon."""
import os, pathlib, ctypes, uuid
from ctypes import wintypes

APP_ID = 'RelayMusic.Desktop.Player'
root = pathlib.Path(__file__).resolve().parent.parent
icon_path = pathlib.Path(__file__).resolve().with_name('relay.ico')
# Identify the actual window-host process, not just the Go launcher.
if os.name == 'nt':
    try:
        fn = ctypes.WinDLL('shell32').SetCurrentProcessExplicitAppUserModelID
        fn.argtypes = [wintypes.LPCWSTR]
        fn.restype = ctypes.c_long
        hr = fn(APP_ID)
        if hr < 0: raise OSError(f'AppUserModelID HRESULT {hr:#x}')
    except Exception as e: print('Process identity:', e, flush=True)

import webview
webview.settings['ALLOW_DOWNLOADS'] = True
webview.settings['OPEN_EXTERNAL_LINKS_IN_BROWSER'] = True
webview.settings['OPEN_DEVTOOLS_IN_DEBUG'] = False
class Bridge:
    def audio_route(self):
        from audio_route import personal_output
        return personal_output()
    def show_mini(self):
        mini.show()

window = webview.create_window('Relay Music', 'http://localhost:8765', width=1180, height=800, min_size=(720,520), text_select=True, background_color='#11151d', js_api=Bridge())

# A separate native always-on-top window controls the existing player, not a second audio engine.
class MiniBridge:
    def state(self):
        try: return window.evaluate_js('window.relayMiniState && window.relayMiniState()')
        except Exception: return None
    def command(self, command, value=0):
        import json
        if command not in ('toggle','stop','prev','next','volume','repeat'): return None
        if command=='volume': value=max(0,min(200,int(value)))
        try: return window.evaluate_js('window.relayMiniCommand('+json.dumps(command)+','+json.dumps(value)+')')
        except Exception: return None
    def hide(self): mini.hide()
    def restore(self): window.show(); mini.hide()
mini=webview.create_window('Relay mini player',html="""<!doctype html><meta charset=utf-8><style>
html,body{height:100%;overflow:hidden}html{--mini-accent:#99efcc}*{box-sizing:border-box}body{margin:0;padding:0;background:transparent;color:#eef7f4;font:13px Inter,Segoe UI,system-ui,sans-serif}
.overlay{height:100%;display:flex;flex-direction:column;justify-content:center;padding:10px;background:linear-gradient(180deg,rgba(21,27,36,.98),rgba(16,22,29,.98));border:1px solid rgba(168,245,209,.22);border-radius:22px;box-shadow:0 18px 45px rgba(0,0,0,.34), inset 0 1px 0 rgba(255,255,255,.03)}
.top{display:flex;align-items:center;gap:10px;min-width:0}.meta{min-width:0;flex:1}.title{font-size:15px;font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.time{margin-top:4px;color:#9db1ad;font-size:11px}
.actions{display:flex;gap:8px}.chip{width:38px;height:38px;display:grid;place-items:center;border:0;border-radius:14px;background:#23313d;color:#eff7f2;cursor:pointer;flex:none}.chip:hover{filter:brightness(1.08)}
.row{display:flex;align-items:center;gap:10px;margin-top:12px}.controls{display:flex;gap:8px;align-items:center}.btn{width:42px;height:42px;display:grid;place-items:center;border:0;border-radius:14px;background:#23313d;color:#eff7f2;cursor:pointer;font-size:16px}.btn.big{width:54px;height:54px;border-radius:18px;background:var(--mini-accent);color:#12231d;font-size:21px;font-weight:800}
.volwrap{margin-left:auto;display:flex;align-items:center;gap:8px;min-width:150px}.volwrap input{flex:1;min-width:84px;accent-color:var(--mini-accent)}.pct{width:42px;text-align:right;color:#b9c9c5;font-size:12px}
.badge{width:12px;height:12px;border-radius:50%;background:var(--mini-accent);box-shadow:0 0 18px rgba(153,239,204,.55)}
</style><div class=overlay><div class=top><div class=badge></div><div class=meta><div id=t class=title>Relay Music</div><div id=tm class=time>0:00 / 0:00</div></div><div class=actions><button class=chip onclick="api('restore')" aria-label="Open full player">↗</button><button class=chip onclick="api('hide')" aria-label="Close mini player">✕</button></div></div><div class=row><div class=controls><button class=btn onclick="cmd('prev')" aria-label="Previous">⏮</button><button id=play class="btn big" onclick="cmd('toggle')" aria-label="Play or pause">▶</button><button class=btn onclick="cmd('stop')" aria-label="Stop">■</button><button class=btn onclick="cmd('next')" aria-label="Next">⏭</button><button id=repeat class=btn onclick="cmd('repeat')" aria-label="Repeat one">↻1</button></div><div class=volwrap><input id=vol type=range min=0 max=200 value=85 aria-label="Volume"><div id=v class=pct>85%</div></div></div></div><script>let busy=false,drag=false;const el=id=>document.getElementById(id);function show(s){if(!s)return;if(s.accent)document.documentElement.style.setProperty('--mini-accent',s.accent);el('t').textContent=s.title;el('tm').textContent=s.position+' / '+s.duration;el('play').textContent=s.playing?'Ⅱ':'▶';el('repeat').style.color=s.repeatOne?'var(--mini-accent)':'';el('repeat').setAttribute('aria-pressed',String(s.repeatOne));if(!drag)el('vol').value=s.volume;el('v').textContent=(drag?el('vol').value:s.volume)+'%'}async function api(n){return window.pywebview.api[n]()}async function cmd(c,v=0){try{show(await window.pywebview.api.command(c,v))}catch{}}el('vol').onpointerdown=()=>drag=true;el('vol').oninput=()=>{el('v').textContent=el('vol').value+'%'};el('vol').onchange=()=>{drag=false;cmd('volume',Number(el('vol').value))};window.addEventListener('pywebviewready',()=>{setInterval(async()=>{if(busy||document.hidden)return;busy=true;try{show(await api('state'))}catch{}finally{busy=false}},700)})</script>""",width=500,height=146,min_size=(500,146),on_top=True,hidden=True,resizable=False,js_api=MiniBridge(),background_color='#000000',frameless=True,easy_drag=True)
closing_main=False
def close_main():
    global closing_main
    closing_main=True
    mini.destroy()
def close_mini():
    if not closing_main:
        mini.hide()
        return False
window.events.closed += close_main
mini.events.closing += close_mini

class GUID(ctypes.Structure):
    _fields_ = [('bytes', ctypes.c_ubyte * 16)]
    @classmethod
    def parse(cls, value): return cls.from_buffer_copy(uuid.UUID(value).bytes_le)

class PROPERTYKEY(ctypes.Structure):
    _fields_ = [('fmtid', GUID), ('pid', ctypes.c_uint32)]

class PROPVARIANT(ctypes.Structure):
    # Native PROPVARIANT layout (VT_LPWSTR uses the first union pointer).
    _fields_ = [('vt',ctypes.c_ushort), ('reserved',ctypes.c_ushort*3), ('value',ctypes.c_void_p*2)]


def set_taskbar_properties(hwnd):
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
        launcher = os.environ.get('RELAY_LAUNCHER_EXE', '')
        if launcher and pathlib.Path(launcher).is_file():
            values.insert(0, (2, '"'+launcher+'"'))
        values.append((5, APP_ID))  # Explicit window ID must be set last.
        for pid, value in values:
            key = PROPERTYKEY(fmtid, pid)
            pv = PROPVARIANT()
            buf = ctypes.create_unicode_buffer(value)
            pv.vt = 31  # VT_LPWSTR; SetValue copies the string.
            pv.value[0] = ctypes.addressof(buf)
            check(set_value(store, ctypes.byref(key), ctypes.byref(pv)))
    finally: release(store)

_native_icon = None

def install_icon():
    global _native_icon
    if os.name != 'nt': return
    try:
        # pywebview 6.1 exposes the actual WinForms Form in before_show.
        from System.Drawing import Icon
        form = window.native
        _native_icon = Icon(str(icon_path))
        form.Icon = _native_icon
        form.ShowIcon = True
        form.ShowInTaskbar = True
        hwnd = int(form.Handle.ToInt64())
        try: set_taskbar_properties(hwnd)
        except Exception as e: print('Taskbar shell properties:', e, flush=True)
        print('Relay native window icon assigned:', icon_path, flush=True)
    except Exception as e: print('Window icon:', e, flush=True)

def ready():
    marker = os.environ.get('RELAY_DESKTOP_READY')
    if marker: pathlib.Path(marker).write_text('ready', encoding='utf-8')

window.events.before_show += install_icon
window.events.loaded += ready
webview.start(gui='edgechromium' if os.name=='nt' else None, private_mode=False, storage_path=str(root/'desktop-profile'), debug=False)
