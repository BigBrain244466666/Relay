import json,os,pathlib, tempfile, time, unittest, importlib, wave
class AutoTest(unittest.TestCase):
    def test_fixture_and_allowlisted_ipc(self):
        with tempfile.TemporaryDirectory() as td:
            root=pathlib.Path(td)
            from unittest.mock import patch
            with patch.dict(os.environ,{"RELAY_AUTO_DIR":td,"RELAY_MUSIC_DIR":str(root/"music")}):
                import auto_benchmark as a
                from disk_library import DiskLibrary
                a.RUN=td;a.LIBRARY=DiskLibrary(root/"music");a._started=False
                a.setup()
                with wave.open(str(root/"test-signal.wav")) as f:
                    self.assertEqual(f.getnframes(),85*24000)
                self.assertEqual(a.LIBRARY.list()["tracks"][0]["id"],a.TRACK["id"])
                calls=[];done=[]
                class Window:
                    def evaluate_js(self,js):calls.append(js);return {"ok":True}
                a.start(Window(),lambda:done.append(True))
                def request(i,action,phase=""):
                    tmp=root/"request.tmp";tmp.write_text(json.dumps({"id":i,"action":action,"phase":phase}));os.replace(tmp,root/"request.json")
                    start=time.monotonic()
                    while time.monotonic()-start<5:
                        try:
                            d=json.loads((root/"response.json").read_text())
                            if d["id"]==i:return d["result"]
                        except (OSError,ValueError):pass
                        time.sleep(.05)
                    self.fail("No response")
                self.assertTrue(request(1,"ping")["ok"])
                self.assertFalse(request(2,"prepare","evil")["ok"])
                self.assertTrue(request(3,"prepare","halo_integrated")["ok"])
                self.assertTrue(request(4,"quit")["ok"])
                time.sleep(.2)
                self.assertEqual(len(calls),2);self.assertEqual(done,[True])
