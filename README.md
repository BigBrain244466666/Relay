# Relay 5.10.0 — Library engine

**5.10.0:** See [Library Engine](docs/LIBRARY-ENGINE.md) before migrating existing music. Old audio copies are retained.


Full restores in-app video as Auto and exposes native Play audio. Choose the preferred button in Online playback preference; official YouTube is optional. Existing library protection and Huawei update compatibility remain unchanged.

Related music is optional; desktop recovery restores local backups. See docs/UPDATES.md for platform limits. The library and search fixes from 5.9.10 remain intact.

# Relay 5.9.10 — library rendering repair

Fixes a missing empty-state paragraph that prevented desktop/web track rows from rendering. No storage migration or deletion.

# Relay 5.9.9 — In-app GitHub updates

See [release notes](docs/releases/5.9.9.md) and [update and signing setup](docs/UPDATES.md).

# Relay 5.9.5 — Smooth speed and Windows tray

- Auto speed mode uses natural rate/pitch conversion at 0.65× and below, avoiding the pitch-preserving time-stretch splices. Original pitch remains selectable; Smooth follows playback speed at any rate. At half speed, Smooth lowers pitch by one octave. Desktop and Android Full commit slider changes on release. Android Lite remains minimal (normal speed only). Original audio files remain unchanged.
- Windows native close button hides the player in the notification area, retaining the existing audio and server. Double-click the icon, select Open Relay, or launch the EXE again to restore it. Right-click → Quit Relay stops the player and backend. If tray initialization fails, closing exits normally. macOS and iOS do not acquire a native Windows tray; web audio modes are shared. Actual Windows tray and phone listening tests are still required.
- Shorter interface copy; existing controls, access permissions, storage, visualizer and headphone handling are retained. YouTube verification errors stop retries and offer official playback or authorized file import, not a bypass. The official embedded player remains independent of Relay effects.
- The supplied 5.9.3 CI log shows a Maven Central HTTP 429 while resolving kotlin-bom:1.8.0. CI now retries dependency 429/502/503/504 with bounded backoff and excludes AndroidX groups from Central; it does not retry Java errors. Android compilation remains unverified here. Use the existing signing key and install over the old app. Tag v5.9.5 after CI succeeds.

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

# Relay Music 5.9.0 — Embedded video on desktop and Android Full

Desktop YouTube search results, recommendations and Now Playing now include **Video**, opening the official YouTube player in an in-app dialog. This uses the existing WebView, without an extraction request or permanent download. Audio playback stops before video starts; closing the dialog destroys the iframe. Manual offline downloads are not cancelled. The player uses the browser-generated Referer with strict-origin-when-cross-origin policy. Autoplay, embedding availability and client identity enforcement are controlled by YouTube; actual WebView2/WKWebView playback requires device testing. Video mode uses YouTube controls, not Relay audio effects. Android Full retains its 5.8.9 embedded player; Lite remains unchanged except for the version number. No new accounts or hosting configuration. Tag `v5.9.0` to build and publish all editions. Keep your existing LICENSE and signing keys.

# Relay 5.8.9 — Embedded video and Android download tuning

Full search results now offer **Audio** (standalone audio streaming for authorized sources) and **Video** (plays the official YouTube embedded player inside Relay Full, without Relay extraction or saving). YouTube playback uses Android WebView and the official embed with the app identity Referer header. Leaving the video screen stops playback. Autoplay may require a tap; videos with embedding disabled may not play. Relay audio effects and background playback are unavailable in Video mode. Lite retains its original external YouTube option. Android downloads now use a persistent extractor cache, larger initial HTTP buffer, up to six concurrent fragments where the protocol supports them, and throttled progress reporting with the actual engine transfer rate when available. Artwork remains automatically cached in the background. Caption jobs defer while media is resolving or downloading. Paired Full users can optionally download through their reachable PC. Full audio validation and offline metadata are retained. No live network speed benchmark or Android build was performed locally. Desktop unchanged. Tag `v5.8.9`.

# Relay Music 5.8.7 — Offline library parity

Android Full keeps downloaded and local artwork and palettes, caches available captions in the background, and supports persistent local-track favorites, history, folders, playlists and metadata edits. MediaStore is refreshed on resume with audio permission. Offline search uses saved and local tracks. Internet-only discovery, streaming and downloads still require connectivity. Local files are not copied or modified. Android compilation and physical-device tests remain required. Desktop unchanged.

# Relay Music 5.8.6 — Android visualizer recovery

Android Full now shares a single session-bound audio capture effect between the spectrum and volume stabilization. Capture waits until playback starts, retries initialization and read failures, and makes bounded recovery attempts if FFT frames remain silent. New player generations reset the frequency envelope, including repeat playback. No application restart should be needed. Actual device audio-effect support and behavior still require testing. Desktop behavior and Lite playback are unchanged; release tag `v5.8.6`.

# Relay Music 5.8.5 — Android offline repair

Android Full saves a complete audio-only download using the built-in media downloader rather than copying a single resolved stream response. The library validates exact byte counts when known, the expected source duration and a readable audio sample near the end of a YouTube track before replacing an existing file. Shared validation also applies to Lite. In Android Full, open a saved YouTube track’s **Add to… / track actions → Repair / download complete song** after stopping that track, while online. Old incomplete files cannot be repaired without retrieving the missing audio. The old copy is retained unless a valid replacement is committed.

Full stores artwork in private persistent storage for saved tracks (64 MB cap, separate from audio storage), promotes previously fetched covers, and retries missing covers while online. Offline playback reads the cached artwork first; tracks without artwork have a stable color palette. Existing tracks need an online opportunity to retrieve missing covers. A clean offline launch opens the saved library. Android Lite stays lightweight; it shares audio validation but not the artwork UI or standalone downloader.

No explicit 30-minute playback cap was found. Complete-file validation mitigates truncated downloads, not all possible device-specific battery/audio focus or decoder issues. Actual Android build and long offline playback require device verification. Desktop 5.8.4 playback behavior is retained. Tag `v5.8.5` to publish the automatic release.

# Relay Music 5.8.4 — Online playback compatibility hotfix

Native seekable streaming is still preferred; browser playback failures trigger one automatic retry with a separate MP3 stream URL. Source authorization, rate-limit and authentication errors are reported rather than automatically retried. MP3 fallback streams do not support arbitrary seeking.

# Relay Music 5.8.3 — Seekable online audio and compact player

**New in 5.8.3:** Desktop native online audio supports real byte-range seeking when the authorized source supports it. Manual downloads continue across song changes; optional extractor reporting failures no longer abort an otherwise valid download. The player hides secondary controls in narrow windows (all remain in Now Playing), and desktop/Android Full visualizers use separate adaptive bass and treble envelopes. Original fallback streams remain non-seekable; actual provider compatibility and physical device performance need testing.

**New in 5.8.2:** On Windows, open Send to phone → Sync to phone. Set up USB or Bluetooth once via the expandable setup panel; choose the trusted PC on Android. USB requires File transfer mode and the Music / Relay Inbox folder granted once. Bluetooth uses authenticated, encrypted RFCOMM directly (no Windows send wizard). Keep Relay open on Android during transfer. A fresh inventory skips matching audio, and the PC waits for a verified import receipt. Native Bluetooth and MTP require physical device testing; legacy export is still under Advanced. No hosting or VPN is necessary for nearby sync.

This update enables the media engine’s reusable extractor cache, streams compatible original WebM/Opus audio on desktop without transcoding, and combines duration filtering, metadata reporting and downloading in one engine process. MP3 conversion validates input and output once each. Android Full shares concurrent same-track resolutions and retains valid stream URLs for up to five minutes on the same network. Automatic captions wait for playback startup. Remote Android streaming retains MP3 compatibility. Cold provider response times, long downloads and source refusals are not guaranteed to improve.

**No external service is needed for nearby transfers.** Windows USB File Transfer (MTP) is the recommended connection for isolated public Wi-Fi. Android Full and Lite receive verified bundles and maintain a phone inventory. Once you choose Music / Relay Inbox, the Windows client attempts to read the inventory automatically, skipping identical audio on later transfers. Bluetooth uses the native system file transfer wizard, and experimental Wi-Fi Direct creates an Android-owned private group for Windows to join. See [Universal Sync instructions](docs/UNIVERSAL-SYNC.md).

Playlist memberships are merged additively, empty folders filled, and newer timestamped favorites exchanged for existing saved tracks. Offline retry skips verified tracks, not arbitrary partially copied ZIP bytes. Direct wireless and Windows MTP need real-device testing. Remote internet sync remains optional.

## Optional internet transport (introduced in 5.7)

**Internet pairing without a separate VPN app.** 5.7 adds an optional self-hosted outbound WebSocket relay for Windows/macOS desktop and Android Full/Lite. Local LAN, USB and existing VPN routes remain available. The relay forwards the existing PC-to-phone pinned TLS connection as opaque bytes; the pairing code, device session and audio remain encrypted inside that connection. This is not a general-purpose network proxy.

**One-time hosting required:** deploy the included `render.yaml` from this repository (or run `connect/server.py` behind your own HTTPS WebSocket-capable host), then enter the service HTTPS URL and its deployment access key in Desktop → Send to phone → Relay Connect. Wait for `Internet relay connected`, generate a new QR, and scan the Internet QR with Android 5.7.0 or later. See [the deployment guide](docs/RELAY-CONNECT.md). A server is not bundled as a publicly hosted service; GitHub releases alone cannot provide it. Use only where network policy permits. Free hosting has sleep, quotas and bandwidth limits. No claim of unlimited free relaying.

The PC must stay awake and Relay must be running for PC-assisted playback and transfers. Android Full remains standalone for direct media playback; internet pairing is optional. iOS web does not support the new pinned WebSocket transport. The Windows build and local broker/PC TLS integration test are verified; hosted WSS and physical Android operation require testing. Build APKs through GitHub Actions, then use tag `v5.8.1` for the usual automatic prerelease.

---

# Relay Music 5.6 — Immersive player & library update

**New:** duration-aware stream timelines, pitch-preserving rate control, adaptive loudness, room reverb, folder import, library grouping/sorting, named playlists, lyrics attachment, artwork-tinted UI and stronger bass-responsive lighting. Desktop Now Playing hides the duplicate bottom player. Android Full integrates its controls under the spectrum.

- **Desktop:** open Offline, select Scan music folder to copy supported files into the managed library. Existing files are not removed by a folder scan; increase the storage budget first if needed. Use Add to… on a saved track to select or create playlists and folders; use `•••` for metadata. Select a group and play a track to queue that group. MP3 ID3v2.3/2.4 common tags, small artwork and embedded lyrics are imported when available. Same-name LRC files in a scanned folder are attached automatically. Now Playing → Lyrics also imports LRC/TXT; timestamped LRC displays the current line. Available English video captions can be retrieved from Lyrics.
- **Android Full:** Library → Scan folder uses Android's folder picker to import audio without deleting originals. Embedded audio metadata is read by Android. Tap Add to… on a saved track to select or create a playlist or folder, or edit metadata. Library → Organize selects a group/sort; play a track to queue the group. Playing → Effects controls normalization and reverb; audio-analysis permission is required for normalization and audio effects are device-dependent. Playing → Lyrics fetches available English video captions and highlights the timed line; pasted lyrics remain supported. Full retains optional PC sync.
- **Audio:** pitch stays at 1× when playback speed changes; extreme speeds may produce artifacts. Desktop adaptive gain and convolution reverb apply to cached and Relay-hosted audio, not arbitrary cross-origin streams. Android effects are best-effort, not measured LUFS mastering. Known-length online tracks show progress even if seeking isn't supported; genuinely unknown duration remains elapsed-time only.
- **Performance:** smaller streamed chunks, no artificial FFmpeg read-rate cap, parallel segmented downloads and reuse of extracted media info for local downloads. First playback and download times still depend on network, provider, source length and format; instant streaming and a ten-second maximum cannot be guaranteed.
- **Publishing:** commit source in GitHub Desktop, tag `v5.6.0`, push origin. Automatic pre-release builds are retained. Apple support remains experimental; Android Lite does not get the Studio effects or library UI.

---

# Relay Music 5.4.0 — Playback speed and Apple preview

Local-first personal music playback and secure device sync. Windows desktop + Android Full and Lite. Use audio you own or are authorized to retrieve, copy or share; remote media services can refuse access. Relay does not guarantee access to YouTube media.

## Install

- **Windows:** run the single Windows x64 GUI executable. It reuses the private Relay runtime, and may install missing prerequisites. Source and build script: `desktop/`.
- **Android:** run `android/Build-APK.bat` on Windows, or use the GitHub Actions workflow in this repository. The script builds both editions with the existing shared compiler in `%LOCALAPPDATA%\RelayMusic\android-build`. Android 8+ is required; Android 15 target SDK.
- **Lite** (`com.relaymusic.player`) retains the old package ID and local library when the signing key matches. It uses native playback, offline audio, resumable background sync, QR pairing, search and online streaming via the PC, and headphone disconnection protection.
- **Full** (`com.relaymusic.player.full`) installs alongside Lite with separate storage and settings. It adds a real session-based FFT spectrum, bass-transient pulses, embedded album artwork (fallback icon if absent), recent-query suggestions, favorites/recent saved tracks, adjustable volume gain up to 200% where supported, and Android picture-in-picture where supported. Full includes a local yt-dlp engine for independent YouTube search, compatible audio-only streaming and authorized offline saves. The visualizer requires the Android audio permission, requested only when opened; it uses the player's session rather than recording the microphone. Only Lite requires a PC for remote discovery and retrieval; Full uses the phone internet connection. PC sync remains optional for Full.

## New in 5.4.0

- Desktop and Android Full have a persistent 0.5×–2× pitch-preserving speed slider.
- Lower FFmpeg demux probe budget and faster initial progressive stream delivery; provider extraction and device buffering still take time.
- Experimental macOS .app bundle and private iPhone/iPad home-screen web app: see [Apple setup](docs/APPLE.md). macOS requires Homebrew dependencies; iOS needs a host for YouTube media.
- Automatic releases include the macOS ZIP. No signed IPA or notarized Mac binary is provided. A separate standalone iOS web bundle supports Openverse, direct audio and imports without a PC.

- Full initializes the local engine off the UI thread and resolves online playback independently of recommendations/search. Stale queued search or playback requests are skipped. Updates remain exclusive.
- Recently resolved authorized audio URLs are kept only in RAM, for at most two minutes and only on the same active network. Failed direct streams invalidate their URL; repeat obtains a fresh URL. No audio is downloaded in advance or stored permanently by online play.
- Desktop and PC-assisted Lite use a smaller initial FFmpeg probe budget. Source extraction and network buffering still take time; startup latency has not been measured on a real phone or internet source.
- Tag `v5.4.0` to trigger the existing automatic release workflow.

## New in 5.3
- Full uses an embedded `youtubedl-android` 0.18.1 engine (Python, yt-dlp and QuickJS), available only in the Full build. Search, related discovery, compatible HTTPS audio-only streaming and authorized offline saving run locally, without a PC or VPN. No service account or custom API key is required by Relay.
- Source restrictions, expired stream URLs and device decoding support can prevent playback. The Full Settings menu provides an explicit media-engine update to the upstream stable release; open the original video if access is refused. No login bypass or restriction circumvention is implemented.
- Full keeps original audio in compatible formats rather than including a separate FFmpeg runtime. Desktop-only tools such as Cobalt conversion, Openverse search and Windows desktop integration remain separate; this is not exact feature parity.
- Repeat one is persistent in Windows, Full and Lite, including the desktop mini-player and visualizer. Remote streams are reopened and Full obtains a new stream URL at the end of a track. A failed stream stops rather than endlessly retrying.
- Push a `v5.4.0` Git tag to build and publish a prerelease with Windows, both Android APKs, macOS and iOS web assets, plus SHA256SUMS.txt. Normal source commits build without publishing. Full is substantially larger than Lite; check corresponding-source and native dependency licensing before public distribution.

## New in Android 5.2 (Full redesign)
- Native dark slate and mint interface with Discover, Library, Now Playing and Devices navigation.
- Artwork-rich track cards, search and recommendation controls, saved/favorite/recent views, a dedicated full-page spectrum, and a persistent compact playback strip.
- Embedded artwork when available; public YouTube thumbnails fetched over HTTPS as a fallback without sending Relay session credentials. Artwork may be unavailable offline.
- Settings and import controls moved out of the main playback layout. Lite keeps the original UI. The 5.2 redesign retained the 5.1 server protocols.
- Both APK editions retain their package IDs. Use the same signing key to update an installed app. Source syntax has been checked; APK compilation and device rendering require verification.

## New in 5.1
- Desktop Online button requests an authorized, progressive audio stream rather than requiring an offline copy. Auto-cache is optional. The original video link remains available if the media source rejects streaming.
- Full Android Discover loaded real related search results and supports online/offline actions, favorites and recent online tracks. Desktop For You retrieves a fresh related search, with refresh. Search recommendations are heuristic, not a platform recommendation API.
- Android learns authenticated alternate private addresses from the PC and prefers the VPN address. Connection tests report actual routing errors. Opt-in automatic sharing keeps cached audio available while the host is running.
- In 5.1, both apps required a reachable PC for remote discovery, streaming and syncing; Full no longer requires one in 5.3. Offline playback stays local. A permitted private VPN (such as Tailscale) is required across networks; no promise of access through every VPN or network. Live remote transfer, Windows GUI and Android compilation/playback still require CI/device verification.

## Remote access

Same Wi-Fi works directly. For different Wi-Fi networks or permitted mobile data, install Tailscale on your PC and phone and connect them to the same private tailnet. See [remote setup](docs/REMOTE-SYNC.md). Keep Relay running on the PC. Audio already saved to your phone works offline, without Tailscale or the PC. No router port forwarding, public tunnel, or public hosting is required.

## Builds

- `desktop/Build-Windows.sh`: Linux/macOS shell, Go 1.23+, Python 3, builds Windows x64 EXE with GUI subsystem and correct icon resources.
- `android/Build-APK.bat`: Windows, uses JDK 17, Android API 35, Gradle 8.9.
- `.github/workflows/build.yml`: GitHub Actions builds the EXE and both debug APKs. Download the artifacts from the completed Actions run. These are unsigned Windows builds and debug-signed Android builds, not store-signed releases. Cloud debug signing keys may change between runs: use the same private signing key for upgrades or use your local compiler. Never commit the key.
- Test status: see the workflow output. Android Gradle compilation, standalone media retrieval, real Tailscale transfers, Android visualizer/PiP and Windows GUI runtime require device/CI testing.

## Repository layout

`desktop/` Go launcher, embedded frontend, Python backend, tests, dependency source archives; `android/` Gradle project, native player and tests; `docs/` setup; `licenses/` third-party license copies; `.github/workflows/` automated build. Do not upload personal audio, certificates/private keys, browser profiles, cookies, API keys, APK signing keys or app data. Upload all source files including the hidden `.github` directory. See [publishing instructions](docs/GITHUB.md) and [third-party notices](THIRD-PARTY-NOTICES.md).

## 5.6 improvements
- Now Playing fills the app viewport, with responsive columns on wide displays and stacked controls on narrow screens. Back to library returns to the previous view.
- Saved tracks have Add to… menus; create named playlists and folders independently or while assigning a track. A track may belong to multiple playlists and one custom folder.
- Desktop and Full use the existing yt-dlp engine to request available English video captions (manual or automatic). Captions are not verified lyrics, and may be absent or inaccurate. Only retrieve captions you are authorized to use. Imported lyrics remain available; automatic caption results are cached on the device. Timed captions follow the current playback position. iOS standalone has imported lyrics only.
- Desktop seeks once per completed slider gesture with a short fade/mute; Android mutes during the native seek. Unseekable online streams remain unseekable.
- Reverb maximum increased to 100%; desktop uses a 4.2 s decaying impulse and wet gain, Android uses a large-hall preset when supported.

## 5.6.1 pairing repair
Use a new QR from the updated desktop. The automatic QR advertises multiple private IPv4 addresses; Android probes them in parallel using the existing certificate pin, then submits the one-time code once. A failed metadata sync does not discard the pairing. Use Test connection / Copy details for troubleshooting. Guest mode is required for desktop pairing. Windows inbound TCP 8766 must be allowed for the intended private network; see docs/Connection-Troubleshooting.md. No public router port forwarding.

## 5.6.2 — Adaptive playback and local music
- Now Playing learns the observed per-track bass minimum and maximum (decaying extrema, not a pre-analysis of the complete recording). Inline lyrics display cached LRC/captions and automatically request available captions when opening Now Playing; no lyric text is fabricated.
- Desktop artwork palette now applies to sidebar selection, status badge, repeat, speed and other highlighted surfaces. Full Android adapts main navigation, play and seek colors.
- Desktop Local music > Scan all local folders indexes fixed Windows drives (macOS home and mounted volumes), skipping system/application folders and links. Original files are played in place, no storage quota used. Up to 50,000 audio files per scan; the local index stays on the host. No device access to this catalog. Rescan after moving/deleting files. Format support depends on playback engine; filenames and paths are searchable.
- Android Full Library > Local / Scan phone queries Android MediaStore with audio permission. Only indexed, accessible audio is shown. Original files are not copied. Use Import folder (copy) for files Android does not index.
- Offline and local search; switching tracks starts at zero, including queued tracks. Desktop startup restore remains optional.
