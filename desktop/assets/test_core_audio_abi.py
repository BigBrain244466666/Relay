"""Cross-platform ABI reuse and COM lifecycle simulation."""
import ctypes as c
import unittest
from unittest.mock import patch, Mock
import core_audio_abi as abi
import audio_route as route
import audio_activity as activity

class CoreAudioTests(unittest.TestCase):
    def test_fixed_types_and_bounded_signatures(self):
        before = c.POINTER(abi.GUID)
        with patch.object(c, 'WINFUNCTYPE', c.CFUNCTYPE, create=True):
            abi.prototype.cache_clear()
            try:
                first = abi.prototype(c.c_long, (before,))
                for i in range(2000):
                    self.assertIs(c.POINTER(abi.GUID), before)
                    self.assertIs(abi.prototype(c.c_long, (before,)), first)
                    g = abi.GUID.parse('bcde0395-e52f-467c-8e3d-c4579291692e')
                    self.assertEqual(g.raw[0], 0x95)
                    g.raw[0] = 0
                self.assertEqual(abi.prototype.cache_info().currsize, 1)
                self.assertLessEqual(abi._guid_bytes.cache_info().currsize, 32)
            finally:
                abi.prototype.cache_clear()

    def test_cleanup_continues_after_error(self):
        raw=Mock(); refs=[c.c_void_p(i) for i in (1,2,3)]; seen=[]
        def cleanup(obj):
            seen.append(obj.value)
            if obj.value == 2: raise OSError('failed release')
        with patch.object(abi,'release',side_effect=cleanup):
            with self.assertRaises(OSError): abi.finish(raw,0,refs)
        self.assertEqual(seen,[1,2,3]);raw.CoUninitialize.assert_called_once()
        raw.reset_mock()
        with patch.object(abi,'release'):
            abi.finish(raw,-2147417850,refs)
        raw.CoUninitialize.assert_not_called()

    def test_no_endpoint_releases_enumerator(self):
        raw=Mock();raw.CoInitializeEx.return_value=0
        def create(*args): args[-1]._obj.value=11;return 0
        raw.CoCreateInstance.side_effect=create
        with patch.object(route,'ole32',return_value=raw),patch.object(route,'method',return_value=lambda *a:-2147023728),patch.object(abi,'release') as release:
            for _ in range(1000): self.assertIs(route.windows_route(False),False)
        self.assertEqual(raw.CoUninitialize.call_count,1000)
        self.assertEqual(sum(1 for call in release.call_args_list if call.args[0].value==11),1000)

    def test_activity_empty_collection_releases_every_poll(self):
        raw=Mock();raw.CoInitializeEx.return_value=0
        def create(*args):args[-1]._obj.value=11;return 0
        raw.CoCreateInstance.side_effect=create
        def method(obj,slot,*args):
            def invoke(*values):
                values[-1]._obj.value=22 if obj.value==11 else 0
                return 0
            return invoke
        seen=[]
        with patch.object(activity,'ole32',return_value=raw),patch.object(activity,'own_processes',return_value={1}),patch.object(activity,'method',side_effect=method),patch.object(abi,'release',side_effect=lambda p:seen.append(p.value)):
            for _ in range(1000):self.assertIsNone(activity.windows_audio())
        self.assertEqual(raw.CoUninitialize.call_count,1000)
        self.assertEqual(seen,[22,11]*1000)

    def test_headphone_level_and_endpoint_cleanup(self):
        raw=Mock();raw.CoInitializeEx.return_value=0
        raw.CoCreateInstance.side_effect=lambda *args:set_value(args[-1],11)
        name=c.create_unicode_buffer('test endpoint'); level=[.32]; seen=[]
        def set_value(out,value): out._obj.value=value;return 0
        def method(obj,slot,*types):
            def invoke(*args):
                out=args[-1]; key=(obj.value,slot)
                if key==(11,4):return set_value(out,22)
                if key==(22,4):return set_value(out,33)
                if key==(33,5):
                    out._obj.vt=19;out._obj.value[0]=3;return 0
                if key==(22,5):return set_value(out,c.addressof(name))
                if key==(22,3):return set_value(out,44)
                if key==(44,9):return set_value(out,level[0])
                if key==(44,7):
                    self.assertIsNone(args[2])
                    self.assertLess(args[1],level[0])
                    level[0]=args[1]
                    return 0
                raise AssertionError(key)
            return invoke
        guard=route.ReconnectVolumeGuard()
        with patch.object(route,'_guard',guard),patch.object(route,'ole32',return_value=raw),patch.object(route,'method',side_effect=method),patch.object(abi,'release',side_effect=lambda p:seen.append(p.value)):
            self.assertTrue(route.windows_route(True))
            guard.observe('speaker',False,None,route.time.monotonic())
            level[0]=1.0
            self.assertFalse(route.windows_route(True))
            self.assertTrue(guard.blocked)
            self.assertEqual(level[0],1.0)
            guard.power_event(True,route.time.monotonic())
            guard.power_event(False,route.time.monotonic())
            self.assertFalse(route.windows_route(True))
            self.assertAlmostEqual(level[0],.32)
            self.assertFalse(guard.wake_blocked)
        self.assertEqual(seen,[44,33,22,11]*3)
        self.assertEqual(raw.CoTaskMemFree.call_count,3)
        self.assertEqual(raw.PropVariantClear.call_count,6)
        self.assertEqual(raw.CoUninitialize.call_count,3)

    def test_audio_activity_classification(self):
        raw=Mock();raw.CoInitializeEx.return_value=0
        def write(out,val):out._obj.value=val;return 0
        raw.CoCreateInstance.side_effect=lambda *args:write(args[-1],11)
        system=[True]; peak=[.5]; pid=[9]; seen=[]
        # QueryInterface dispatch must only inspect GUIDs for slot zero.
        def method(obj,slot,*types):
            def invoke(*args):
                key=(obj.value,slot)
                if key==(66,15):return 0 if system[0] else 1
                if key==(60,0):return write(args[-1],66 if bytes(args[1]._obj.raw)==bytes(abi.GUID.parse('bfb7ff88-7239-4fc9-8fa2-07c950be9c6d').raw) else 77)
                val={(11,3):22,(22,3):1,(22,4):33,(33,3):44,(44,5):55,(55,3):1,(55,4):60,(60,3):1,(66,14):pid[0],(77,3):peak[0]}.get(key)
                if val is None:raise AssertionError(key)
                return write(args[-1],val)
            return invoke
        with patch.object(activity,'ole32',return_value=raw),patch.object(activity,'own_processes',return_value={1}),patch.object(activity,'method',side_effect=method),patch.object(abi,'release',side_effect=lambda p:seen.append(p.value)):
            self.assertEqual(activity.windows_audio(),'notification')
            system[0]=False
            self.assertEqual(activity.windows_audio(),'unknown')
            peak[0]=0
            self.assertIs(activity.windows_audio(),False)
            pid[0]=1;peak[0]=.5
            self.assertIs(activity.windows_audio(),False)
        self.assertEqual(raw.CoUninitialize.call_count,4)
        self.assertEqual(seen[:7],[77,66,60,55,44,33,22])

    def test_process_snapshot_reuses_entry_type_and_closes_handle(self):
        kernel=Mock();kernel.CreateToolhelp32Snapshot.return_value=123
        def first(handle,entry):
            self.assertIs(type(entry._obj),abi.ProcessEntry)
            entry._obj.pid=5;entry._obj.parent=2;return True
        kernel.Process32FirstW.side_effect=first;kernel.Process32NextW.return_value=False
        with patch.object(activity,'kernel32',return_value=kernel):
            for _ in range(200):self.assertEqual(activity.windows_processes(),{5:2})
        self.assertEqual(kernel.CloseHandle.call_count,200)

if __name__=='__main__':unittest.main()
