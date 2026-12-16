import ast, unittest
from pathlib import Path
from types import SimpleNamespace

class Event:
    def __iadd__(self,fn): return self

class Window:
    def __init__(self): self.visible=True; self.destroyed=False; self.events=SimpleNamespace(closing=Event(),closed=Event())
    def show(self): self.visible=True
    def hide(self): self.visible=False
    def destroy(self): self.destroyed=True

class MiniLifecycle(unittest.TestCase):
    def setup_shell(self):
        tree=ast.parse(Path(__file__).with_name('desktop.py').read_text())
        names={'show_mini_window','restore_main_window','hide_mini_window','close_to_tray','close_mini','mini_closed'}
        self.scope={'window':Window(),'mini':None,'create_mini_window':Window,'os':SimpleNamespace(name='posix'),'_quitting':False,'_tray':None,'main_hidden':False,'mini_visible':False,'closing_main':False}
        exec(compile(ast.Module(body=[n for n in tree.body if isinstance(n,ast.FunctionDef) and n.name in names],type_ignores=[]),'desktop.py','exec'),self.scope)
    def test_mini_stays_on_main_close(self):
        self.setup_shell(); s=self.scope;self.assertIsNone(s['mini']);s['show_mini_window']();self.assertFalse(s['close_to_tray']());self.assertFalse(s['window'].visible);self.assertTrue(s['mini'].visible);self.assertFalse(s['window'].destroyed)
        self.assertTrue(s['close_mini']());self.assertTrue(s['window'].visible);s['mini_closed']();self.assertIsNone(s['mini'])
    def test_quit_and_no_recovery(self):
        self.setup_shell();s=self.scope;self.assertTrue(s['close_to_tray']());s['show_mini_window']();s['_quitting']=True;self.assertTrue(s['close_to_tray']())
    def test_tray_keeps_mini(self):
        self.setup_shell();s=self.scope;s['_tray']=object();s['show_mini_window']();self.assertFalse(s['close_to_tray']());self.assertTrue(s['mini'].visible);s['hide_mini_window']();self.assertFalse(s['window'].visible);self.assertTrue(s['mini'].destroyed);s['mini_closed']();self.assertIsNone(s['mini'])
if __name__=='__main__':unittest.main()
