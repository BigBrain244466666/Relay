from pathlib import Path
import unittest, re, json
ROOT = Path(__file__).resolve().parents[1]
SOURCE = (ROOT / 'app/src/main/java/com/relaymusic/player/MainActivity.java').read_text()
class PlaybackRoutes(unittest.TestCase):
    def test_default_in_app_video(self):
        self.assertIn('BuildConfig.FULL&&!lib.prefs.getBoolean("externalYouTube",false)', SOURCE)
        self.assertIn('putBoolean("externalYouTube",i==1)', SOURCE)
        self.assertIn('EmbeddedVideoActivity.class', SOURCE)
    def test_native_audio_visible_and_routed(self):
        self.assertIn('quick?"Auto":"Play audio"', SOURCE)
        self.assertIn('quick?"Play audio":"Auto"', SOURCE)
        self.assertIn('if(quick)playOnline(r,false);else openYouTube(r);', SOURCE)
        self.assertIn('h.online.setOnClickListener(v->playOnline(r,shared))', SOURCE)
        self.assertIn('if(BuildConfig.FULL&&!shared){startStandalone(r);return;}', SOURCE)
    def test_audio_default_and_preference(self):
        self.assertEqual(SOURCE.count('getBoolean("quickVideo",false)'), 4)
        warm=SOURCE.split("void warmFirst(JSONArray hits)",1)[1].split("void startStandalone",1)[0]
        for token in ['getBoolean("quickVideo",false)','getBoolean("onlineConsent",false)','isActiveNetworkMetered()', 'getBoolean("quickStart",true)']:
            self.assertIn(token,warm)
        self.assertIn('putBoolean("quickVideo",i==0)', SOURCE)
    def test_scan_navigation(self):
        self.assertIn('fullTab("library","Library",()->showFullLibrary(lastLibraryTab.equals("saved")?"all":lastLibraryTab))', SOURCE)
        self.assertIn('tab=which;lastLibraryTab=which;', SOURCE)
        scan=SOURCE.split('void scanDeviceMusic(){',1)[1].split('\n',1)[0]
        self.assertIn('showFullLibrary("local")',scan)
        self.assertIn('if(visible&&localTab())render()',scan)
        self.assertNotIn('tab="local"',scan)
        player=ROOT/'app/src/main/java/com/relaymusic/player'
        self.assertIn('DeviceMusic.list()', (player/'Library.java').read_text())
        self.assertIn('view.local.add(row)', (player/'BrowseIndex.java').read_text())
        self.assertIn('tracks.addAll(browse.local)',SOURCE)
        self.assertIn('BrowseIndex next=lib.browse()',SOURCE)
        self.assertNotIn('lib.saved()',SOURCE.split('void render(){')[-1].split('class TrackAdapter')[0])
    def test_preserve_identity(self):
        gradle=(ROOT/'app/build.gradle').read_text()
        self.assertIn("applicationId 'com.relaymusic.player'",gradle)
        self.assertIn("applicationIdSuffix '.full'",gradle)
        version=re.search(r'CURRENT="([^"]+)"', (ROOT / "app/src/main/java/com/relaymusic/player/ReleaseUpdates.java").read_text()).group(1)
        release=ROOT.parent/"desktop/assets/release.json"
        if release.is_file(): self.assertEqual(version,json.loads(release.read_text())["version"])
        self.assertEqual(re.search(r"versionName '([^']+)'",gradle).group(1),version)
        self.assertGreater(int(re.search(r"versionCode (\d+)",gradle).group(1)),609)
if __name__=='__main__': unittest.main()
