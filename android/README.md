# Relay Music 5.21.1

Android build 668. Full and Lite previews install separately from earlier previews. Keep the existing app and its library. Scroll up or press Back to restore controls while browsing.

# Relay Music 5.21.0

Android build 667. Full and Lite keep their production IDs. The 5.21.0 previews use separate IDs. Back up your library in the previous installation before restoring it in the new one. See Settings → Light / dark mode and Settings → Automatic updates.

## Earlier versions

# Relay Music 5.20.2 for Android

Build 666. Install the matching preview over 5.20.1 Preview. Full and Lite keep their separate app IDs. Full includes Now Playing, Discover and the lyric reader. Lite keeps its simpler player.

- Full has a dedicated 56 dp centre button with high-contrast vector play and pause icons. The compact player shares the icons. Both editions update the play state faster.
- Discover keeps up to 30 suggestions for quick reopening. When Related music, Quick start and prior online consent are enabled, Relay can fetch a first page of metadata in the background on unmetered connections. Saved music can fill the first page while waiting. Use Refresh to regenerate the full mix.
- Opening timed lyrics snaps to the playing line and follows it. Scroll to browse, tap Go live to return or tap a timed line to seek. Untimed lyrics remain manually scrollable.

Use the Gradle property -PrelayPreview with a debug build for the preview package IDs. An update also requires the same signing key. Signing keys are excluded from this archive.

# Relay Music 5.20.1

Build 665. Full and Lite include optional on-device vocal separation. Choose Full for the updated player and queue. The preview APKs install separately. Keep the old app installed and use Back up music and Restore music backup under Settings → Backup & updates. See CHANGES.md in the Android package.

# Relay Music 5.20.0

Build 664. Full adds saved queues, search scopes, grid view and optional English Whisper Base and Small models. Android previews use separate app data. See CHANGES.md in the Android build package.

# Relay Music 5.19.0

Build 663. Full adds 8D sound and reverb presets, refreshed AI drafts and saved lyric timing. Lite adds channel movement. Both editions improve audio focus handling. See CHANGES.md in the build package.

# Relay Music 5.18.1

Build 662. Search Settings for any category or option. Full adds Orbit, Library beat pulse and a private cache for completed AI drafts. See CHANGES.md in the Android package for details.

# Relay Music 5.18.0

Build 661. Tap the profile badge for your local name, Winter glass and Forgotten favourites. On Full, choose More → Edit lyrics → AI lyrics on this phone for a saved track. Whisper Tiny English downloads about 104 MB after confirmation. See the release notes for the pinned runtime and offline build setting.

# Relay Music 5.17.2

Version code 660. Full highlights the current lyric in heavy type with a coloured marker in the reader. The .preview5172 editions install separately with empty libraries.

# Relay Music 5.17.0 · Android

Version code 658. Choose where new songs go in Settings → Library → Offline storage on Full, or Storage on Lite. Removable storage uses Relay’s app directory. Back up your music before uninstalling. The .preview5170 editions install separately with empty libraries.

# Relay Music 5.16.0 — Library scrolling and full lyrics

Version code 657. Full and Lite keep the standard release identities. Use -PrelayPreview for separate test packages. On Full, tap the current lyric to open synced lyrics or choose Full lyrics in the player menu. Tap Visualizer to return.

# Relay Music 5.15.0 — Playback devices and refreshed player

See CAPTIONS.md in the Android build ZIP or docs/releases/5.15.0.md in the source tree for the optional paired-PC transcription setup. Both Android editions retain their existing playback and update identities; versionCode 656.

# Relay Music 5.13.8 — Beat-Locked Wave Mapping

- Triple the nominal glow spread compared with 5.13.2; increase the solid core by 30%.
- Preserve the feathered opacity profile, existing beat timing, contour geometry and motion gate. At large peaks the wide faint glow can reach the viewport edge.
- Keep adaptive rendering passes, themes, lyrics and Android manifest merge fix.
- Real-device rendering and Android APK compilation remain to be verified.

# Relay Music 5.13.2 — Dissolved Halo

- A 31% narrower defined core and a wider, softly feathered aura (up to 41% wider depending on bass intensity). Opacity builds gradually inward; no bright outer border.
- Desktop and Android share the same glow profile. Android reduces drawing layers at lower quality settings.
- Existing contour geometry, timing, beat accents, motion gate, lyrics, theme modes, and the Android Full manifest merge fix are retained.
- Real-device rendering, Android APK compilation and signing require verification.

## 5.13.1 visualizer performance

In Android Full, open Settings → Appearance → Visualizer quality to select Auto, High (60 fps), Balanced (45 fps), or Performance (30 fps). These are targets; actual frame rate depends on device and display. Audio / visual sync offers a -200 to +500 ms visual offset (positive delays the visual), intended for residual Bluetooth or wired output latency. Start at zero. The timestamped analyzer rests when Now Playing is closed. No microphone is used.

# Relay Music 5.13.1 — Studio Preview

- Android Full: compact mini-player, separate Discover/Library/Downloads/Devices navigation, larger headings, native font-weight hierarchy, flat track rows, overflow menus and cleaner settings. Now Playing owns the full transport controls. Native system typefaces, not bundled Apple fonts; translucent gradients rather than expensive live blur. Lite retains its basic layout.
- Android Full/Lite: bulk download selection across all loaded results, select all/clear, selection count, queue limits and retry failed jobs; saved tracks support selection, playlist/folder actions and confirmed removal. Existing activity-owned queue continues while activity is alive, not a persistent background service.
- Music discovery: conservative metadata/title filter on recommendations, including cached suggestions, and music-oriented queries. Explicit music metadata preferred; unknown classifications may be omitted. General searches unchanged. No dedicated YouTube Music API integration or perfect classification guarantee.
- More pronounced bass-dependent halo lobes and waveform deformation on desktop and Android; existing shaking threshold unchanged.
- Existing application IDs, signing configuration, libraries, safety/volume policies and startup behavior retained. The 100% Windows wake-volume issue remains under investigation.
- Android Gradle compilation and real-device UI/playback testing are required; no native Android runtime available locally.

---

# Relay 5.10.4 — Library engine

Full restores in-app video as Auto and exposes native Play audio. Choose the preferred button in Online playback preference; official YouTube is optional. Existing library protection and Huawei update compatibility remain unchanged.

Related music is optional; desktop recovery restores local backups. See docs/UPDATES.md for platform limits. The library and search fixes from 5.9.10 remain intact.

# Relay 5.9.10 — library rendering repair

Fixes a missing empty-state paragraph that prevented desktop/web track rows from rendering. No storage migration or deletion.

# Relay Android 5.9.9

In-app release updates require the same signing key as the installed app. See [update setup](https://github.com/BigBrain244466666/Relay/blob/main/docs/UPDATES.md).

# Relay Android 5.9.5

Full: new Auto / Original pitch / Smooth modes. Auto uses natural rate/pitch conversion at 0.65× and below. Smooth is deeper at slow speeds and avoids pitch-preserving time-stretch splices; Original pitch remains available. Lite stays normal-speed. Existing tracks, signing and IDs preserved. Android build and physical listening tests are not verified locally.

# Relay 5.9.4 — Headphone-aware playback

- Android Full and Lite now track confirmed personal audio-output connection transitions. Losing the last recognized headphone route pauses only active/pending playback; reconnecting resumes only the same automatically paused track. Manual play/pause, track changes and stop cancel the pending resume. Generic USB device/accessory events and charger-only events no longer trigger the route policy. A genuine audio-focus loss can still pause playback. A USB DAC that Android reports as a generic USB device is deliberately not treated as headphones.
- Windows and experimental macOS desktop use a local native default-output query via the existing WebView bridge, with a browser device-label fallback. No microphone permission or Bluetooth scan. Integrated analog jacks that do not expose a route change may be undetectable. iOS is currently a web edition, not a native app: the browser may hide device labels or omit events, and autoplay policy may block automatic resume. Embedded third-party video is not controlled by the Relay audio state machine.
- Retains Media3 PCM visualizer and Sonic speed processing from 5.9.3. Explicit imports for the pinned Media3 API; CI now saves detailed Gradle logs on failure and attempts both editions with `--continue`. The 5.9.3 summary did not include the actual Gradle diagnostic; no Android SDK/Gradle is available in this environment, so Android compilation is not verified and the previous root cause is not confirmed fixed.
- Java and JavaScript headphone transition tests are included in CI. Keep application IDs, existing signing key, and data; install over the existing app. Tag `v5.9.4` only after a successful build on main.

# Relay 5.9.3 — Decoded audio and clearer player

Android Full uses Media3 ExoPlayer 1.5.1 with a PCM audio tap and software Sonic time stretching (pitch 1.0). The analyzer reads decoded audio directly; no microphone permission, no separate Android Visualizer effect. The normal playback title is 20sp and Now Playing is 24sp with two lines. Speed changes commit on slider release, and the original audio file is not modified. The effects apply to Relay Audio mode, not the official embedded video player. Lite retains MediaPlayer; long-track fixes, existing app IDs and offline storage are preserved. PCM processing may increase Full CPU use; extreme slowing may still introduce artifacts. Android compilation and device playback are not verified. Tag `v5.9.3`.

# Relay 5.9.2 — Timeline audit and faster playback options

Full and Lite clamp long media-session seek values and metadata durations before narrowing to Android's int millisecond interface. Full defaults to Quick play (visible official YouTube player, no media extraction or permanent download); native Audio remains a separate button and can be preferred in Settings. No hidden/background YouTube embed. Settings → Download quality → Fast / smaller prefers available audio up to 96 kbps, with original-quality fallback if unavailable. Original is the default; no audio re-encoding. Larger initial download buffer and explicit progress output, separate fetch/check timing, and delayed background caption work reduce contention or clarify delays. No guaranteed transfer rate or instant playback; actual performance depends on the source and device. Full-length validation and offline storage are unchanged. Android build and device tests required. Tag `v5.9.2`. Preserve signing key and app data.

# Relay 5.9.1 — Long-track seeking and Android audio analysis repair

Both Android editions now use 64-bit timeline arithmetic before division, preventing the signed integer overflow that made seeks beyond about 35:47 jump to zero or the wrong position. Existing full-length local and downloaded files require no re-download. Actual player position is used while the interface is active; a pending seek retains its requested position until completion or timeout. Older truly incomplete files still need repair. Full uses real waveform FFT as a fallback if native session FFT is empty, frequency bands based on sample rate, and recurring capture recovery with capped backoff. The visualizer displays capture/permission status rather than faking movement. Embedded video still uses the official YouTube player without Relay audio effects. Android hardware playback and Gradle compilation require device/CI validation. No library migration or change in app IDs. Tag `v5.9.1` to publish. Preserve the existing signing key and library data.

# Relay Android 5.9.0

Same Android features as 5.8.9, version bumped to match desktop. The local builder produces 5.9.0 Full and Lite APKs.

# Relay 5.8.9 — Embedded video and Android download tuning

Full search results now offer **Audio** (standalone audio streaming for authorized sources) and **Video** (plays the official YouTube embedded player inside Relay Full, without Relay extraction or saving). YouTube playback uses Android WebView and the official embed with the app identity Referer header. Leaving the video screen stops playback. Autoplay may require a tap; videos with embedding disabled may not play. Relay audio effects and background playback are unavailable in Video mode. Lite retains its original external YouTube option. Android downloads now use a persistent extractor cache, larger initial HTTP buffer, up to six concurrent fragments where the protocol supports them, and throttled progress reporting with the actual engine transfer rate when available. Artwork remains automatically cached in the background. Caption jobs defer while media is resolving or downloading. Paired Full users can optionally download through their reachable PC. Full audio validation and offline metadata are retained. No live network speed benchmark or Android build was performed locally. Desktop unchanged. Tag `v5.8.9`.

# Relay Android 5.8.9

Run `Build-APK.bat` on Windows to create `Relay-Music-Android-lite-5.8.9.apk` and `Relay-Music-Android-full-5.8.9.apk`, or use GitHub Actions. Full bundles the on-device yt-dlp wrapper and uses normal internet connectivity for search, discovery, compatible audio streams and authorized offline saves. It does not require a PC; pairing is optional. Settings → Update media engine installs the upstream stable engine update. Lite stays PC-assisted and does not bundle the native engine. Both editions support persistent Repeat 1. Existing app IDs are retained. Use matching signing keys to upgrade. Full is larger and native-library compatibility varies by device. Real Android compilation and device playback are not verified locally.

Universal Sync: Receive files → Choose receiving folder (once), select Music / Relay Inbox. Then USB • receive from inbox watches for bundles for three minutes while the app is open. Export phone inventory allows Bluetooth or manual receipt exchange. Wi-Fi Direct is experimental.

5.8.5: Full uses the complete-file media downloader and caches saved artwork on disk. Use the saved track actions to repair truncated older files while online. Both editions reject incomplete source durations before committing.

5.8.6: Full shares audio capture and retries failed visualizer attachments when playback starts or changes.

5.8.7: Offline artwork and color persistence, background caption cache, local-file favorites and groups, local search and LRC import. Online discovery and streaming require internet.

### 5.13.1 appearance refresh
Settings → Appearance → Color theme: Dark (default), Light, or System. The choice is saved locally. Android recreates the activity to apply native colors; active transfers defer the change until reopening. Playback and library data are not changed.
