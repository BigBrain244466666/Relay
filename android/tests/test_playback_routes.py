from pathlib import Path
import unittest, re, json
ROOT = Path(__file__).resolve().parents[1]
SOURCE = (ROOT / 'app/src/main/java/com/relaymusic/player/MainActivity.java').read_text()
class PlaybackRoutes(unittest.TestCase):
    def test_visible_transport(self):
        row = SOURCE.split("fullTransport=controls;",1)[1].split("player.addView(controls);",1)[0]
        self.assertEqual(row.count("transportAction(controls,"),4)
        actions = ["relay_order", "relay_previous", "nowPlay=transportToggle", "relay_next", "relay_repeat"]
        offsets = [row.index(name) for name in actions]
        self.assertEqual(offsets, sorted(offsets))
        buttons = SOURCE.split("private void transportIcon(",1)[1].split("private void orderStyle",1)[0]
        self.assertIn("button.setImageResource(resource)",buttons)
        self.assertIn("LayoutParams(0,dp(52),1f)",buttons)
        self.assertNotIn("setForeground(",buttons)

    def test_search_stays_outside_collapsed_bands(self):
        group = SOURCE.split("private void groupControls()",1)[1].split("private void applyChrome",1)[0]
        self.assertIn("stickyQuery=(View)search.getParent()",group)
        self.assertIn("child==stickyQuery||child==list",group)
        self.assertIn("if(visualPage)compactHeader(false,false)",SOURCE)
        self.assertIn("if(collapsed){compactHeader(false,true);return;}",SOURCE)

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
    def test_update_foreground_installer(self):
        updates=(ROOT/'app/src/main/java/com/relaymusic/player/ReleaseUpdates.java').read_text()
        self.assertIn('Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")',updates)
        self.assertIn('FLAG_GRANT_READ_URI_PERMISSION',updates)
        self.assertIn('part.renameTo(file)',updates)
        self.assertNotIn('InstallJournal.stage(a,r.version,part)',updates)
        self.assertIn('UpdateIdentity.error',updates)
        self.assertIn('hexDigest(sha).equals(r.digest)',updates)
    def test_scroll_top_only(self):
        scroll=SOURCE.split('private void installScroll()',1)[1].split('private Button lyricsControl',1)[0]
        self.assertIn('if(y<e.getRawY()){if(!v.canScrollVertically(-1))compactHeader(false,true);}',scroll)
        self.assertIn('first==0&&!v.canScrollVertically(-1)',scroll)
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
