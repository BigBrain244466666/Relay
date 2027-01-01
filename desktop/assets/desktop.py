"""Dedicated Windows WebView2 shell with a native application/taskbar icon."""
import os, pathlib, ctypes, uuid, json
from ctypes import wintypes

from windows_identity import APP_ID, register_start_shortcut, set_taskbar_properties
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

if os.environ.get("RELAY_AUTO_DIR"):
    os.environ["WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS"]="--autoplay-policy=no-user-gesture-required"
import webview
if os.environ.get("RELAY_AUTO_DIR"):
    import auto_benchmark
    auto_benchmark.setup()
# The launcher validates the isolated media engine before starting this host.
# Reuse the UI interpreter for HTTP/library services; yt-dlp still runs separately on demand.
_local_server=None
_local_thread=None
if os.name=='nt' and os.environ.get('RELAY_EMBED_SERVER')=='1':
    import server, threading
    _local_server=server.create_local_server()
    _local_thread=threading.Thread(target=_local_server.serve_forever,name='relay-local-http',daemon=True)
    _local_thread.start()
webview.settings['ALLOW_DOWNLOADS'] = True
webview.settings['OPEN_EXTERNAL_LINKS_IN_BROWSER'] = True
webview.settings['OPEN_DEVTOOLS_IN_DEBUG'] = False
class Bridge:
    def native_output(self,action,value=None):
        from native_output import bridge_command
        return bridge_command(action,value)
    def music_folder(self,action='status'):
        # A web caller can request a native picker, never supply a filesystem path.
        from disk_library import LIBRARY
        try:
            if action=='pick':
                selected=window.create_file_dialog(webview.FOLDER_DIALOG,allow_multiple=False)
                if selected:LIBRARY.choose_folder(selected if isinstance(selected,str) else selected[0])
            elif action=='reset':LIBRARY.choose_folder()
            return LIBRARY.folder()
        except Exception:
            return {'error':'Could not use this location. Check drive access and free space.'}
    def stem_progress(self):
        import stems
        return stems.progress()
    def separate_audio(self, ident, local, fine, install=False, fast=False):
        import stems
        from local_music import CATALOG
        from disk_library import LIBRARY
        import providers
        try:
            source,_,_=(CATALOG if local else LIBRARY).open(ident)
            with source:
                if not stems.available(root) and not install:return {'setup':True}
                picked=window.create_file_dialog(webview.FOLDER_DIALOG,allow_multiple=False)
                if not picked:return {'message':'Cancelled'}
                folder=pathlib.Path(picked if isinstance(picked,str) else picked[0])
                return {'message':stems.export(root,source,folder,providers.tool('ffmpeg'),fine,install,fast)}
        except Exception as exc:
            return {'error':True,'message':str(exc) if isinstance(exc,ValueError) else 'Opening separation files failed: '+str(getattr(exc,'strerror',None) or type(exc).__name__)}
    def speech_setup(self, action):
        import speech_setup
        return speech_setup.manage(root,action)
    def sound_settings(self):
        if os.name=='nt':
            os.startfile('ms-settings:sound')
    def tint_frame(self, rgb, light):
        """Use native DWM colours so snapping, caption controls and resizing stay native."""
        if os.name != 'nt' or not isinstance(rgb,list) or len(rgb)!=3 or type(light)!=bool:
            return False
        try:
            hwnd=wintypes.HWND(int(window.native.Handle.ToInt64()))
            setter=ctypes.WinDLL('dwmapi').DwmSetWindowAttribute
            setter.argtypes=[wintypes.HWND,wintypes.DWORD,ctypes.c_void_p,wintypes.DWORD]
            setter.restype=ctypes.c_long
            def attr(n,value):
                data=wintypes.DWORD(value)
                return setter(hwnd,n,ctypes.byref(data),ctypes.sizeof(data))==0
            def blend(base,weight):
                return sum(round(v*(1-weight)+max(0,min(255,int(rgb[i])))*weight)<<(i*8) for i,v in enumerate(base))
            base=(248,250,253) if light else (16,22,34)
            attr(20,int(not light))
            attr(34,blend(base,.56))
            attr(36,0x312619 if light else 0xFAF8F6)
            return attr(35,blend(base,.14))
        except (AttributeError,TypeError,ValueError,OverflowError,OSError):
            return False
    def custom_chrome(self):
        return False  # Native Windows caption handles resize, maximize and minimize.
    def window_action(self, action):
        if os.name != 'nt': return False
        from System import Action
        from System.Windows.Forms import FormWindowState
        def change():
            if action == 'minimize': window.native.WindowState=FormWindowState.Minimized
            elif action == 'toggle': window.native.WindowState=FormWindowState.Normal if window.native.WindowState==FormWindowState.Maximized else FormWindowState.Maximized
            elif action == 'close': window.native.Close()
        window.native.BeginInvoke(Action(change))
        return True
    def resize_edge(self, edge):
        hits={'w':10,'e':11,'n':12,'nw':13,'ne':14,'s':15,'sw':16,'se':17}
        if os.name!='nt' or edge not in hits:return False
        from System import Action
        from System.Windows.Forms import FormWindowState
        def resize():
            if window.native.WindowState!=FormWindowState.Normal:return
            user=ctypes.WinDLL('user32',use_last_error=True)
            user.SendMessageW.argtypes=[wintypes.HWND,wintypes.UINT,wintypes.WPARAM,wintypes.LPARAM]
            user.SendMessageW.restype=ctypes.c_ssize_t
            pt=wintypes.POINT();user.GetCursorPos(ctypes.byref(pt));user.ReleaseCapture()
            user.SendMessageW(int(window.native.Handle.ToInt64()),0xA1,hits[edge],((pt.y&0xffff)<<16)|(pt.x&0xffff))
        window.native.BeginInvoke(Action(resize));return True
    def check_release(self):
        if os.environ.get('RELAY_MIGRATION_ALPHA') == '1': return {'error':'Migration Alpha uses separate test builds.'}
        import release_update
        try: return {'release':release_update.check('Desktop' if os.name=='nt' else 'macOS')}
        except Exception as e: return {'error':str(e)}
    def automatic_updates(self, enabled=None):
        if os.environ.get('RELAY_MIGRATION_ALPHA') == '1': return False
        flag=root/'automatic-updates.enabled'
        if enabled is True and not flag.exists():
            if window.create_confirmation_dialog('Automatic updates','Allow Relay to install verified GitHub releases and restart when idle?'):
                flag.write_text('enabled')
        elif enabled is False:flag.unlink(missing_ok=True)
        return flag.is_file()
    def install_release(self, version, automatic=False):
        if os.environ.get('RELAY_MIGRATION_ALPHA') == '1': return {'error':'Migration Alpha uses separate test builds.'}
        import release_update, threading
        platform='Desktop' if os.name=='nt' else 'macOS'
        target=os.environ.get('RELAY_LAUNCHER_EXE' if os.name=='nt' else 'RELAY_MAC_APP','')
        try:
            if not target: raise ValueError('Open Relay from its installed app first.')
            release=release_update.check(platform)
            if not release or release['version']!=version: raise ValueError('Release changed; check again.')
            if automatic:
                import stems
                if not self.automatic_updates() or stems._SLOT.locked():return {'cancelled':True}
            elif not window.create_confirmation_dialog('Relay update', 'Install Relay '+version+' and restart now?'): return {'cancelled':True}
            stage,ready,helper=release_update.prepare(platform,release,target)
            if automatic and (not self.automatic_updates() or not window.evaluate_js('Boolean(window.relayIdleForUpdate?.())')):
                return {'cancelled':True}
            release_update.handoff(platform,stage,ready,helper,target,os.getppid())
            def quit_update():
                global _quitting
                _quitting=True
                window.destroy()
            threading.Timer(.5,quit_update).start()
            return {'ok':True}
        except Exception as e: return {'error':str(e)}
    def rollback_status(self):
        if os.environ.get('RELAY_MIGRATION_ALPHA') == '1': return {'backup':None}
        import release_update
        platform='Desktop' if os.name=='nt' else 'macOS'
        target=os.environ.get('RELAY_LAUNCHER_EXE' if os.name=='nt' else 'RELAY_MAC_APP','')
        try:
            choices=release_update.rollback_candidates(platform,target) if target else []
            return {'backup':choices[0] if choices else None}
        except Exception as e:return {'error':str(e)}
    def rollback_release(self, backup_id):
        if os.environ.get('RELAY_MIGRATION_ALPHA') == '1': return {'error':'Migration Alpha uses separate test builds.'}
        import release_update, threading
        platform='Desktop' if os.name=='nt' else 'macOS'
        target=os.environ.get('RELAY_LAUNCHER_EXE' if os.name=='nt' else 'RELAY_MAC_APP','')
        try:
            if not target:raise ValueError('Open the installed Relay app first.')
            b=next((x for x in release_update.rollback_candidates(platform,target) if x['id']==backup_id),None)
            if not b:raise ValueError('Backup is no longer available.')
            message='Restore Relay '+b['version']+' and restart? Music and settings are not replaced.'
            if b['legacy']:message+='\nOlder backup (not linked to a specific executable): '+b['path']+'\nConfirm this is your previous Relay installation.'
            if not window.create_confirmation_dialog('Roll back Relay',message):return {'cancelled':True}
            stage,ready,helper=release_update.prepare_rollback(platform,target,backup_id)
            if automatic and (not self.automatic_updates() or not window.evaluate_js('Boolean(window.relayIdleForUpdate?.())')):
                return {'cancelled':True}
            release_update.handoff(platform,stage,ready,helper,target,os.getppid())
            def quit_rollback():
                global _quitting
                _quitting=True
                window.destroy()
            threading.Timer(.5,quit_rollback).start()
            return {'ok':True}
        except Exception as e:return {'error':str(e)}
    def audio_route(self, protect_volume=True):
        from audio_route import personal_output
        return personal_output(protect_volume is True)
    def audio_route_status(self, protect_volume=True, confirm_epoch=None):
        from audio_route import route_status
        return route_status(protect_volume is True, confirm_epoch)
    def other_audio(self):
        from audio_activity import other_audio
        return other_audio()
    def halo_live(self, action, token="", seq=0, values=None):
        import halo_live
        return halo_live.command(action, token, seq, values)
    def python_heap_probe(self, action):
        from heap_probe import probe
        return probe(action)
    def show_mini(self):
        show_mini_window()

def migrate_previous_backup():
    if os.name!='nt':return
    source=os.environ.get('RELAY_MIGRATED_FROM');target=os.environ.get('RELAY_LAUNCHER_EXE')
    if not source or not target or pathlib.Path(source).resolve()==pathlib.Path(target).resolve():return
    import release_update, shutil, tempfile
    for candidate in release_update.rollback_candidates('Desktop',source):
        if candidate.get('legacy'):continue
        try:
            backup=pathlib.Path(candidate['path']);digest=release_update.fingerprint(backup)
            if digest!=candidate['digest']:continue
            if any(b.get('digest')==digest for b in release_update.rollback_candidates('Desktop',target)):return
            stage=pathlib.Path(tempfile.mkdtemp(prefix='.relay-update-',dir=pathlib.Path(target).parent))
            try:
                shutil.copy2(backup,stage/'previous')
                if release_update.fingerprint(stage/'previous')!=digest:raise ValueError('Backup copy mismatch')
                (stage/'backup.json').write_text(json.dumps({'platform':'Desktop','version':candidate['version'],'target':str(pathlib.Path(target).resolve()),'digest':digest}),encoding='utf-8')
            except Exception:
                shutil.rmtree(stage,ignore_errors=True);raise
            return
        except Exception as e:print('Previous backup migration:',e,flush=True)
try:migrate_previous_backup()
except Exception as e:print('Backup migration:',e,flush=True)

APP_VERSION = json.loads(pathlib.Path(__file__).with_name('release.json').read_text(encoding='utf-8'))['version']
window = webview.create_window('Relay Music', 'http://localhost:8765/?relay='+APP_VERSION+('&autoBenchmark=1' if os.environ.get('RELAY_AUTO_DIR') else ''), width=1180, height=800, min_size=(720,520), text_select=True, background_color='#11151d', frameless=False, easy_drag=False, js_api=Bridge())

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
    def hide(self): hide_mini_window()
    def restore(self): restore_main_window(); hide_mini_window()
mini=None

def create_mini_window():
    return webview.create_window('Relay mini player',html="""<!doctype html><meta charset=utf-8><style>
html,body{height:100%;overflow:hidden}html{--mini-accent:#99efcc}*{box-sizing:border-box}body{margin:0;padding:0;background:#171e28;color:#eef7f4;font:13px Inter,Segoe UI,system-ui,sans-serif}
.overlay{height:100%;display:flex;flex-direction:column;justify-content:center;padding:19px 24px;background:linear-gradient(180deg,rgba(21,27,36,.98),rgba(16,22,29,.98));border:0;border-radius:0;box-shadow:none}
.top{display:flex;align-items:center;gap:14px;min-width:0}.meta{min-width:0;flex:1}.title{font-size:15px;font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.time{margin-top:4px;color:#9db1ad;font-size:11px}
.actions{display:flex;gap:8px}.chip{width:38px;height:38px;display:grid;place-items:center;border:0;border-radius:14px;background:#23313d;color:#eff7f2;cursor:pointer;flex:none}.chip:hover{filter:brightness(1.08)}
.row{display:flex;align-items:center;gap:16px;margin-top:15px}.controls{display:flex;gap:10px;align-items:center;flex-shrink:0}.btn{width:42px;height:42px;display:grid;place-items:center;border:0;border-radius:14px;background:#23313d;color:#eff7f2;cursor:pointer;font-size:16px}.btn.big{width:54px;height:54px;border-radius:18px;background:var(--mini-accent);color:#12231d;font-size:21px;font-weight:800}
.volwrap{margin-left:auto;display:flex;align-items:center;gap:8px;min-width:150px}.volwrap input{flex:1;min-width:84px;accent-color:var(--mini-accent)}.pct{width:42px;text-align:right;color:#b9c9c5;font-size:12px}
.badge{width:40px;height:40px;border-radius:10px;background:#30404d;color:var(--mini-accent);display:grid;place-items:center;overflow:hidden;flex:none}.badge img{width:100%;height:100%;object-fit:cover}.mini-progress{height:3px;border-radius:99px;background:#ffffff20;overflow:hidden;margin-top:10px}.mini-progress i{display:block;background:var(--mini-accent);height:100%;width:0}.row{margin-top:10px}.btn,.chip{border-radius:50%}.btn.big{border-radius:50%}.volwrap input{height:4px}
</style><div class=overlay><div class=top><div class=badge id=art>♫</div><div class=meta><div id=t class=title>Relay Music</div><div id=tm class=time>0:00 / 0:00</div></div><div class=actions><button class=chip onclick="api('restore')" aria-label="Open full player">↗</button><button class=chip onclick="api('hide')" aria-label="Close mini player">✕</button></div></div><div class=mini-progress><i id=progress></i></div><div class=row><div class=controls><button class=btn onclick="cmd('prev')" aria-label="Previous">⏮</button><button id=play class="btn big" onclick="cmd('toggle')" aria-label="Play or pause">▶</button><button class=btn onclick="cmd('stop')" aria-label="Stop">■</button><button class=btn onclick="cmd('next')" aria-label="Next">⏭</button><button id=repeat class=btn onclick="cmd('repeat')" aria-label="Repeat one">↻1</button></div><div class=volwrap><input id=vol type=range min=0 max=200 value=85 aria-label="Volume"><div id=v class=pct>85%</div></div></div></div><script>let busy=false,drag=false;const el=id=>document.getElementById(id);function show(s){if(!s)return;if(s.accent)document.documentElement.style.setProperty('--mini-accent',s.accent);el('t').textContent=s.title;el('progress').style.width=(100*(s.progress||0))+'%';if(el('art').dataset.src!==(s.art||'')){el('art').dataset.src=s.art||'';el('art').textContent='♫';if((s.art||'').startsWith('https://')||(s.art||'').startsWith('http://')){const img=new Image();img.onload=()=>{if(el('art').dataset.src===s.art)el('art').replaceChildren(img)};img.src=s.art}}el('tm').textContent=s.position+' / '+s.duration;el('play').textContent=s.playing?'Ⅱ':'▶';el('repeat').style.color=s.repeatOne?'var(--mini-accent)':'';el('repeat').setAttribute('aria-pressed',String(s.repeatOne));if(!drag)el('vol').value=s.volume;el('v').textContent=(drag?el('vol').value:s.volume)+'%'}async function api(n){return window.pywebview.api[n]()}async function cmd(c,v=0){try{show(await window.pywebview.api.command(c,v))}catch{}}el('vol').onpointerdown=()=>drag=true;el('vol').oninput=()=>{el('v').textContent=el('vol').value+'%'};el('vol').onchange=()=>{drag=false;cmd('volume',Number(el('vol').value))};window.addEventListener('pywebviewready',()=>{setInterval(async()=>{if(busy||document.hidden)return;busy=true;try{show(await api('state'))}catch{}finally{busy=false}},700)})</script>""",width=564,height=196,min_size=(564,196),on_top=True,hidden=False,resizable=False,js_api=MiniBridge(),background_color='#171e28',frameless=True,easy_drag=True)
closing_main=False
_quitting=False
_tray=None
_tray_timer=None

mini_visible=False
main_hidden=False

def show_mini_window():
    global mini, mini_visible
    if mini is None:
        mini=create_mini_window()
        mini.events.closing += close_mini
        mini.events.closed += mini_closed
    else:
        mini.show()
    mini_visible=True

def restore_main_window():
    global main_hidden
    window.show()
    main_hidden=False

def hide_mini_window():
    global mini_visible
    # Without a tray, the last visible window must never disappear.
    if main_hidden and _tray is None and not _quitting:
        restore_main_window()
    mini_visible=False
    if mini is not None:
        mini.destroy()

def close_to_tray():
    global main_hidden
    if _quitting or (_tray is None and not mini_visible):
        return True
    try:
        # Keep the hidden main WebView alive: it owns the audio engine.
        if os.name == 'nt' and _tray is not None:
            from System import Action
            window.native.BeginInvoke(Action(lambda: window.native.Hide()))
        else:
            window.hide()
        main_hidden=True
        return False
    except Exception as e:
        print('Window hide:', e, flush=True)
        return True

def close_main():
    global closing_main
    closing_main=True
    if _tray_timer is not None:
        _tray_timer.Stop()
        _tray_timer.Dispose()
    if _tray is not None:
        _tray.Visible=False
        _tray.Dispose()
    if mini is not None:
        mini.destroy()
def close_mini():
    global mini_visible
    if not closing_main and main_hidden and _tray is None and not _quitting:
        restore_main_window()
    mini_visible=False
    return True

def mini_closed():
    global mini, mini_visible
    mini=None
    mini_visible=False
window.events.closing += close_to_tray
window.events.closed += close_main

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
        launcher=os.environ.get('RELAY_LAUNCHER_EXE','')
        if launcher and pathlib.Path(launcher).is_file():
            try: register_start_shortcut(launcher)
            except Exception as e: print('Start menu registration:',e,flush=True)
        try: set_taskbar_properties(hwnd, launcher, icon_path)
        except Exception as e: print('Taskbar shell properties:', e, flush=True)
        print('Relay native window icon assigned:', icon_path, flush=True)
    except Exception as e: print('Window icon:', e, flush=True)

def install_tray():
    global _tray, _tray_timer
    if os.name != 'nt' or _tray is not None: return
    try:
        from System import Action
        from System.Drawing import Icon
        from System.Windows.Forms import NotifyIcon, ContextMenuStrip, ToolStripMenuItem, Timer, FormWindowState
        form=window.native
        def create():
            global _tray, _tray_timer
            tray=NotifyIcon()
            tray.Icon=_native_icon if _native_icon is not None else Icon(str(icon_path))
            tray.Text='Relay Music'
            menu=ContextMenuStrip()
            def restore(sender=None,event=None):
                global main_hidden
                main_hidden=False
                form.Show()
                if form.WindowState == FormWindowState.Minimized: form.WindowState=FormWindowState.Normal
                form.Activate()
            def quit_app(sender,event):
                global _quitting
                _quitting=True
                form.Close()
            open_item=ToolStripMenuItem('Open Relay'); open_item.Click += restore
            exit_item=ToolStripMenuItem('Quit Relay'); exit_item.Click += quit_app
            update_item=ToolStripMenuItem('Check for updates')
            def check_updates(sender,event):
                restore()
                import threading
                def check():
                    try: window.evaluate_js("document.getElementById('settingsOpen')?.click(); document.getElementById('manualUpdateCheck')?.click()")
                    except Exception as e: print('Update menu:',e,flush=True)
                threading.Thread(target=check,daemon=True).start()
            update_item.Click += check_updates
            menu.Items.Add(open_item); menu.Items.Add(update_item); menu.Items.Add(exit_item)
            tray.ContextMenuStrip=menu
            tray.DoubleClick += restore
            tray.Visible=True
            _tray=tray
            marker=root/'show-window'
            timer=Timer(); timer.Interval=750
            def check_show(sender,event):
                try:
                    if marker.exists():
                        marker.unlink(); restore()
                except OSError: pass
            timer.Tick += check_show
            timer.Start(); _tray_timer=timer
        if form.InvokeRequired: form.Invoke(Action(create))
        else: create()
    except Exception as e:
        print('Tray unavailable; close will quit:', e, flush=True)

_shell_recovery_attempted=False
def ready():
    global _shell_recovery_attempted
    try:
        displayed=window.evaluate_js("document.querySelector('meta[name=relay-version]')?.content || ''")
        build=window.evaluate_js("document.querySelector('meta[name=relay-build]')?.content || ''")
        if (displayed!=APP_VERSION or build!='opt1') and not _shell_recovery_attempted:
            _shell_recovery_attempted=True
            print('Stale frontend:',displayed,'expected:',APP_VERSION,flush=True)
            target=json.dumps('http://localhost:8765/?relay='+APP_VERSION+'&refresh='+uuid.uuid4().hex+('&autoBenchmark=1' if os.environ.get('RELAY_AUTO_DIR') else ''))
            window.evaluate_js("(async()=>{try{if(navigator.serviceWorker){for(const reg of await navigator.serviceWorker.getRegistrations()){if(new URL(reg.scope).origin===location.origin)await reg.unregister()}}if(window.caches){for(const key of await caches.keys())if(key.startsWith('relay-shell-'))await caches.delete(key)}}catch(e){console.warn(e)}finally{location.replace("+target+")}})(); true")
            return
        print('Relay frontend version:',displayed, 'expected:',APP_VERSION,flush=True)
    except Exception as e: print('Frontend version check:',e,flush=True)
    marker = os.environ.get('RELAY_DESKTOP_READY')
    if marker: pathlib.Path(marker).write_text('ready', encoding='utf-8')
    if os.environ.get("RELAY_AUTO_DIR"):
        def quit_benchmark():
            global _quitting
            _quitting=True
            window.destroy()
        window.evaluate_js("window.relayAutoEnable && window.relayAutoEnable()")
        auto_benchmark.start(window,quit_benchmark)

_power_handler = None

def install_power_monitor():
    global _power_handler
    if os.name != 'nt' or _power_handler is not None: return
    try:
        from Microsoft.Win32 import SystemEvents, PowerModes
        import threading
        from audio_route import power_event
        def on_power(sender, event):
            if event.Mode not in (PowerModes.Suspend, PowerModes.Resume): return
            if event.Mode == PowerModes.Suspend:
                from native_output import SESSION
                threading.Thread(target=SESSION.stop,daemon=True).start()
            epoch = power_event(event.Mode == PowerModes.Suspend)
            def notify():
                try: window.evaluate_js('window.relayPowerEvent && window.relayPowerEvent('+str(epoch)+')')
                except Exception: pass
            threading.Thread(target=notify, daemon=True).start()
        _power_handler = on_power
        SystemEvents.PowerModeChanged += _power_handler
    except Exception as e: print('Power monitor unavailable:', e, flush=True)

_memory_policy_installed=False
def install_memory_policy():
    global _memory_policy_installed
    if os.name!='nt' or _memory_policy_installed: return
    try:
        from System.Windows.Forms import FormWindowState
        from Microsoft.Web.WebView2.Core import CoreWebView2MemoryUsageTargetLevel as Level
        form=window.native
        last=[None]
        def cores(control):
            core=getattr(control,'CoreWebView2',None)
            if core is not None: yield core
            for child in control.Controls: yield from cores(child)
        def apply(sender=None,event=None):
            try:
                low=not form.Visible or form.WindowState==FormWindowState.Minimized
                if last[0]==low:return
                found=False
                for core in cores(form):
                    core.MemoryUsageTargetLevel=Level.Low if low else Level.Normal
                    found=True
                if found:last[0]=low
            except Exception: pass  # Older WebView2 runtimes keep normal behavior.
        form.VisibleChanged += apply
        form.Resize += apply
        form.Activated += apply
        _memory_policy_installed=True
    except Exception: pass

window.events.before_show += install_power_monitor
if not os.environ.get("RELAY_AUTO_DIR"): window.events.before_show += install_icon
if not os.environ.get("RELAY_AUTO_DIR"): window.events.before_show += install_tray
window.events.before_show += install_memory_policy
window.events.loaded += ready
try:
    webview.start(gui='edgechromium' if os.name=='nt' else None, private_mode=False, storage_path=str(pathlib.Path(os.environ['RELAY_AUTO_DIR'])/'profile' if os.environ.get('RELAY_AUTO_DIR') else root/'desktop-profile'), debug=False)
finally:
    from native_output import SESSION
    try:SESSION.stop()
    except Exception as e:print("Native shutdown:",e,flush=True)
    import halo_live
    halo_live.shutdown()
    if _local_server is not None:
        _local_server.shutdown()
        _local_server.server_close()
        server.CONNECT.stop()
        server.disable_devices()
