from pathlib import Path
import unittest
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
        self.assertEqual(SOURCE.count('getBoolean("quickVideo",false)'), 2)
        self.assertIn('putBoolean("quickVideo",i==0)', SOURCE)
    def test_preserve_identity(self):
        gradle=(ROOT/'app/build.gradle').read_text()
        self.assertIn("applicationId 'com.relaymusic.player'",gradle)
        self.assertIn("applicationIdSuffix '.full'",gradle)
        self.assertIn("versionCode 607; versionName '5.9.17'",gradle)
if __name__=='__main__': unittest.main()
