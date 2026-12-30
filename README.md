# Relay Music 5.21.1

[Visualizer artwork, playback controls and scrolling](docs/releases/5.21.1.md)

# Relay Music 5.21.0

[Player, library performance, separation and update notes](docs/releases/5.21.0.md)

## Earlier versions

# Relay Music 5.20.2

[Android playback controls, Discover preloading and live lyrics](docs/releases/5.20.2.md)

# Relay Music 5.20.1

[Phone separation, desktop setup repair, adaptive EQ and player updates](docs/releases/5.20.1.md)

# Relay Music 5.20.0

[Queue controls, Discover, Mirror, Whisper upgrades and local stem export](docs/releases/5.20.0.md)

# Relay Music 5.19.0

[8D headphone sound, editable AI drafts, Android interruptions and network retries](docs/releases/5.19.0.md)

# Relay Music 5.18.1

[Orbit, library pulse and settings search](docs/releases/5.18.1.md)

# Relay Music 5.18.0

[Winter Glass release notes, setup and controls](docs/releases/5.18.0.md)

# Relay Music 5.17.2

[Clearer synced lyrics](docs/releases/5.17.2.md)

# Relay Music 5.17.1

[Desktop glass and pointer lighting](docs/releases/5.17.1.md)

# Relay Music 5.17.0

[Android library performance, download locations, daylight glass, bass response and long AI lyrics](docs/releases/5.17.0.md)

# Relay Music 5.16.0

[Full lyrics, library layout, Android scrolling and Liquid Halo timing](docs/releases/5.16.0.md)

# Relay Music 5.15.0

[Playback devices, headset recovery, Android changes and optional Whisper setup](docs/releases/5.15.0.md)

# Relay Music 5.14.5 — Faster captions and rendering resource reuse

[5.14.5 release notes, optional local AI caption setup, and build instructions](docs/releases/5.14.5.md).

Experimental WebGL2 halo renderer uses persistent contour texture and fixed shader programs, with Canvas fallback and Classic mode retained. Fixed-radius artwork and background glow layers animate opacity instead of shadow radius. Ctrl+Shift+F9 compares hybrid, software and browser Canvas paths; reports requested and actual stage backend. The original frequency geometry, audio processing, library and Android rendering are retained. The diagnostic panel also offers an opt-in Python heap probe and remembers a chosen backend only on explicit request. Windows device memory and visual parity remain to be measured.

# Relay Music 5.14.1 — Rendering Optimization

- Variable-width mirrored spectral ribbon, with a thinner defined core and a longer, low-opacity outer fade.
- Good beats pulse the ribbon and cover; whole-stage motion requires an unusually strong bass transient.
- Paired upward crests emerge in heavy sections. Adaptive rendering, appearance modes and Android manifest fix retained.
- Real-device rendering and Android APK compilation remain to be verified.

# Relay Music 5.13.3 — Wide Halo Experiment

- Triple nominal glow spread relative to 5.13.2, with a 30% thicker core.

# Relay Music 5.13.2 — Dissolved Halo

- A 31% narrower defined core and a wider, softly feathered aura (up to 41% wider depending on bass intensity). Opacity builds gradually inward; no bright outer border.
- Desktop and Android share the same glow profile. Android reduces drawing layers at lower quality settings.
- Existing contour geometry, timing, beat accents, motion gate, lyrics, theme modes, and the Android Full manifest merge fix are retained.
- Real-device rendering, Android APK compilation and signing require verification.

# Relay Music 5.13.1 — Wave Dynamics

- Stronger individual beat accents, larger peak-to-trough contrast and traveling wave detail; no continuous whole-stage drift.
- Lyrics visibility toggle in desktop Now Playing and Settings, and Android Full Now Playing → More / Appearance. Lyrics remain cached.
- Desktop settings grouped into seven sections; existing options preserved.

## 5.13.0: Studio preview, visualizer dynamics and crossfades
- Settings → Relay Studio: desktop/web preview of up to eight saved/imported audio tracks, waveform preview, offset, trim, gain, stereo pan, rate (changes pitch), bass/treble EQ, fade edges, mute/solo, local JSON projects and stereo WAV export. Tracks and exports are limited to 10 minutes and a decoded-memory budget; project restore currently resolves saved-library IDs, not externally imported files. Originals are unchanged.
- Android Full Studio: foreground preview of up to four saved tracks, offset/trim, gain/pan, rate, mute/solo, one local project; no Android export or full timeline editor yet.
- Settings → Track crossfade: 0–12 seconds on desktop and preset choices on Android Full. Saved-track transitions only; streaming and unsupported routes retain ordinary transitions. Overlap is bounded and cancelled on safety interruptions. Real-device testing is required.
- Halo: left/right mirroring only, traveling contour detail, independent hit accent, thicker ribbon; adaptive drawing modes and heavy-bass shake gate retained.
- Android: listening dashboard, structured update notes, progress percentage, neutral system bars on non-player pages, accent-themed dialog actions.
- Contributors: Victor Jiao (project creator/development); Israel Samson (testing and feedback).

The Studio and crossfade additions are previews, not a fully featured DAW. Android APK signing and compilation are handled by the existing GitHub workflow. The Windows hibernation-volume root cause is still unresolved; existing guards remain.


- Android Full selects timestamped PCM spectrum frames by Media3 playback position instead of showing audio queued ahead of playback. Optional audio/visual sync offset (-200 to +500 ms) in Settings > Appearance; positive values delay the visuals. Bluetooth endpoint latency is not measured directly.
- Android FFT uses precomputed coefficients and reusable work buffers. Renderer caches gradients, spectrum magnitudes and drawing objects; uses display-aligned updates, adaptive 60/45/30 fps targets, and lower particle/stroke counts at reduced quality. Paused visuals do not redraw continuously. Analysis is disabled while Now Playing is not active.
- Desktop uses Web Audio output timestamps where available, with latency-based fallback. Both renderers use coherent low-frequency deformation and faster attack while retaining shaking thresholds and the 5.12.0 layout.
- Existing app IDs, signing, library, audio transport and recommendation features preserved. Windows wake-volume issue remains under investigation.
- Real-device performance and synchronization, signed Android builds and driver-specific output latency remain unverified.

---

# Relay Music 5.12.0 — Mobile Refresh

- Android Full: compact mini-player, separate Discover/Library/Downloads/Devices navigation, larger headings, native font-weight hierarchy, flat track rows, overflow menus and cleaner settings. Now Playing owns the full transport controls. Native system typefaces, not bundled Apple fonts; translucent gradients rather than expensive live blur. Lite retains its basic layout.
- Android Full/Lite: bulk download selection across all loaded results, select all/clear, selection count, queue limits and retry failed jobs; saved tracks support selection, playlist/folder actions and confirmed removal. Existing activity-owned queue continues while activity is alive, not a persistent background service.
- Music discovery: conservative metadata/title filter on recommendations, including cached suggestions, and music-oriented queries. Explicit music metadata preferred; unknown classifications may be omitted. General searches unchanged. No dedicated YouTube Music API integration or perfect classification guarantee.
- More pronounced bass-dependent halo lobes and waveform deformation on desktop and Android; existing shaking threshold unchanged.
- Existing application IDs, signing configuration, libraries, safety/volume policies and startup behavior retained. The 100% Windows wake-volume issue remains under investigation.
- Android Gradle compilation and real-device UI/playback testing are required; no native Android runtime available locally.

---

<p align="center">
  <img src="desktop/assets/icon-512.png" alt="Relay Music logo" width="96" />
</p>

<h1 align="center">Relay Music</h1>

<p align="center">
  <strong>Your music. Your devices. Your library.</strong>
  <br />
  A local-first music player for discovering, organizing, playing and transferring audio.
</p>

<p align="center">
  <a href="https://github.com/BigBrain244466666/Relay/releases"><img src="https://img.shields.io/badge/Download-Releases-68d6b1?style=flat-square" alt="Downloads" /></a>
  <a href="https://github.com/BigBrain244466666/Relay/actions/workflows/build.yml"><img src="https://github.com/BigBrain244466666/Relay/actions/workflows/build.yml/badge.svg" alt="Build Relay Music" /></a>
  <a href="https://github.com/BigBrain244466666/Relay/releases"><img src="https://img.shields.io/github/v/release/BigBrain244466666/Relay?include_prereleases&amp;sort=semver&amp;style=flat-square" alt="Release version" /></a>
</p>

<p align="center">
  <a href="https://github.com/BigBrain244466666/Relay/releases"><strong>Download Relay</strong></a>
  &nbsp;·&nbsp;
  <a href="https://bigbrain244466666.github.io/Relay/">Open Web App</a>
  &nbsp;·&nbsp;
  <a href="#documentation">Documentation</a>
  &nbsp;·&nbsp;
  <a href="https://github.com/BigBrain244466666/Relay/issues">Report an Issue</a>
</p>

---

> **5.11.6 — Classic startup:** restore the 5.11.4 splash and direct handoff, remove the custom title-bar divider, retain recommendations, audio fades and all previous features. The headphone master-volume reset remains under investigation.

> **5.11.5 — Glass launch:** circular stage loader with resolution-independent logo, expand/fade handoff, custom Windows title bar, fade-only Now Playing transitions, local recommendation ranking, duration and verified upload date labels, short audio fades.

> **5.11.4 — Safe wake & soft glass:** suspend/resume headphone protection, a separate Pages artifact preparation job, a feathered halo, mixed recommendations, scene transitions, bass-gated lighting and refined startup styling.

> **5.11.3 — Stable glass:** remove live backdrop sampling and hover filters from persistent desktop/web panels to avoid hover-related compositor flicker, preserving the 16 px clearance and audio behaviour. The halo has a thicker, bass-reactive ribbon on desktop and Android. [Release notes](docs/releases/5.11.3.md).

> **5.11.2 — Glass spacing and bass-gated halo:** adaptive panel clearance prevents the sidebar from overlapping the playback bar. [Release notes](docs/releases/5.11.2.md).

> **5.11.1 — Relay Glass / Living Halo:** translucent navigation and player surfaces, organic non-mirrored spectrum, faster bass attack, sustained heavy-section motion, mini-player spacing and read-only headphone reconnect protection. [Release notes](docs/releases/5.11.1.md).

## About

Relay Music brings local music, online discovery and offline playback into a single library. It is designed around device-local storage, a customizable player and optional transfers between computers and phones, without requiring a Relay account or a subscription to Relay.

Keep your music organized, personalize how it sounds and take saved tracks with you. Online providers may impose their own access requirements, and available features depend on the platform.

## Features

| | |
| --- | --- |
| **Your music library** | Import local files and folders, organize tracks into playlists, browse favourites and listen offline. |
| **Personalized playback** | Adjust playback speed, choose pitch-preserving or smooth slowdown, use echo-style reverb and match track loudness. |
| **Immersive Now Playing** | Album artwork, bass-responsive visualization, adaptive colours and available timed lyrics. Empty lyric panels stay hidden. |
| **Playlist migration** | Import compatible Spotify JSON, Apple Music XML, CSV and M3U exports; reuse saved tracks and find authorized audio matches. |
| **Device transfers** | Move music from a computer to Android over paired Wi-Fi, USB or Bluetooth, with optional private remote connectivity. |
| **Library protection** | Verified file copies, backup and recovery tools, and storage limits that do not automatically erase saved music. |
| **In-app updates** | Release notifications, cumulative changelogs, manual update checks and desktop rollback when a compatible backup is available. |

## Download & install

Download the package for your device from [GitHub Releases](https://github.com/BigBrain244466666/Relay/releases). Select the newest suitable published version, rather than an individual CI artifact.

| Platform | Package | Getting started |
| --- | --- | --- |
| Windows x64 | `Relay-Desktop-<version>.exe` | Run the executable; Relay registers a Start menu shortcut and installs to a stable per-user path. |
| Android Full | `Relay-Android-Full-<version>.apk` | Install the signed APK. Android 8.0 or later. Independent audio engine and enhanced player. |
| Android Lite | `Relay-Android-Lite-<version>.apk` | Install the signed APK. Android 8.0 or later. Smaller player with offline playback and optional PC pairing. |
| macOS (experimental) | `Relay-macOS-<version>.zip` | Extract the application bundle and follow the [macOS setup guide](docs/APPLE.md). |
| iOS / iPadOS / Web | [Hosted web app](https://bigbrain244466666.github.io/Relay/) | Open the deployed site in a compatible browser. On iPhone or iPad, use Safari → Share → Add to Home Screen. |

**Windows:** Internet access may be required during first-run setup to install missing media dependencies. Pin Relay Music from the Start menu, rather than pinning its Python backend. Closing the player can keep it running in the notification area; use **Quit Relay** from the tray to exit completely.

**Android:** Keep the same edition and signing identity when updating. Full and Lite have separate libraries. Install updates over the existing app, not by uninstalling it first. Back up saved music before updating. On Huawei/Honor or older Android versions, use the recommended browser-based update route; see [compatibility guidance](docs/ANDROID-COMPATIBILITY.md).

**Apple:** The macOS bundle is experimental, unsigned and unnotarized, and requires additional local dependencies. The iOS edition is a web app, not an APK or native IPA. The hosted site is available when Pages deployment is enabled and successful. Standalone web playback supports local and authorized sources; PC-assisted YouTube functionality requires a reachable Relay host. See [Apple setup](docs/APPLE.md).

## Platform capabilities

| Capability | Windows | macOS¹ | Android Full | Android Lite | Web / iOS¹ |
| --- | :---: | :---: | :---: | :---: | :---: |
| Local/offline playback | ✓ | ✓ | ✓ | ✓ | ✓² |
| Independent YouTube discovery / audio engine³ | ✓ | ✓ | ✓ | PC-assisted | PC-assisted |
| Speed controls and enhanced audio effects⁴ | ✓ | ✓ | ✓ | — | Limited |
| Bass visualizer and artwork | ✓ | ✓ | ✓ | — | Browser-dependent |
| Playlist file import | ✓ | ✓ | ✓ | — | ✓ |
| Native Wi-Fi device pairing | Host | Host | ✓ | ✓ | Host-connected web |
| Windows USB / Bluetooth transfer | Host | — | Receive | Receive | — |
| In-app update checks | ✓ | ✓ | ✓ | ✓ | ✓ |
| Local application rollback | ✓ | ✓ | — | — | — |

¹ Experimental platforms; device and browser support may vary. ² Subject to browser storage quotas and eviction. ³ Source authorization, verification and media compatibility apply; not all media is available. ⁴ Effects apply to Relay's audio player, not third-party embedded video. Unmeasured streams may retain original loudness.

## Your library stays local

GitHub hosts Relay's code and release packages, not users' music collections. Saved audio is stored on the device, and transfers are optional.

| Platform | Library storage |
| --- | --- |
| Windows / macOS | Audio files in `~/Music/Relay/Songs`, indexed by `library.sqlite`. Legacy browser copies remain during migration. |
| Android | Private playback files, redundant library metadata and optional verified copies in a user-selected shared music folder. |
| Web / iOS | Origin Private File System (OPFS) where supported, with IndexedDB fallback. Storage remains browser-managed. |

Existing audio is copied and verified before the new desktop or web storage path is used. The original copies are retained as a migration safety net. Lowering the storage allowance prevents additional saves rather than deleting existing songs.

Keep independent backups, particularly before upgrading or clearing browser data. Desktop storage can be relocated with `RELAY_MUSIC_DIR`; Android shared-folder copies and portable ZIP backups are available in Settings. See the [Library Engine guide](docs/LIBRARY-ENGINE.md) for migration details and current limitations.

## Bring your playlists

Import supported metadata exports from Spotify, Apple Music, YouTube Music and other services. Relay checks your saved library first and searches openly licensed audio sources for matching tracks. Uncertain or unavailable tracks remain in the import queue.

- Desktop and web: **Offline library → Import playlists**.
- Android Full: **Settings → Import playlists** (JSON, CSV or extended M3U; convert Apple XML to CSV first).

On desktop and host-connected web, choose **YouTube playlists** in the search source menu to discover public playlists without an API key, or use **Open playlist link**. Preview and save authorized tracks using the download queue. Standalone GitHub Pages and native Android do not have YouTube playlist discovery. Direct service-account connections and subscription-audio extraction are not provided. Matching cannot guarantee that every commercial track is available. See [Playlist Import](docs/PLAYLIST-IMPORT.md).

## Connect your devices

Relay can transfer saved music from a computer to an Android device using authenticated pairing or local file transfers. Music already saved on the phone works without the computer.

| Connection | Recommended use |
| --- | --- |
| Wi-Fi | Nearby devices on a reachable private network. |
| USB | Large libraries and networks that isolate devices. |
| Bluetooth | Small transfers without Wi-Fi. |
| Private VPN / Relay Connect | Optional remote access, with additional setup and a reachable running host. |

Start with **Send to phone** on desktop and the connection or receiving options on Android. Transfers support verification and duplicate detection; network transfers can resume when interrupted. This is not a fully bidirectional cloud library. Do not expose the local admin interface or publicly forward Relay's ports.

On Windows, **Protect headphone volume** restores the previous level if the same default headset returns at full volume shortly after wake. Relay never raises the level or unmutes the device. Check Windows volume and press Play to resume.

See [transfer instructions](docs/UNIVERSAL-SYNC.md), [remote connectivity](docs/REMOTE-SYNC.md) and [self-hosted Relay Connect](docs/RELAY-CONNECT.md).

## Updates & recovery

Open **Settings → Check for updates** to find a published release. Relay can combine release notes for skipped versions and download the newest compatible package. Choose **Later** to defer the prompt.

Windows and writable macOS installations support local application rollback when a compatible backup exists. Android relies on the system installer, consistent signing and verified library backups; older-device compatibility mode may open a browser instead. iOS web updates depend on deployment of the same hosted origin.

For recovery instructions, signing and release setup, see [Updates](docs/UPDATES.md). Version-specific changes are in [release notes](docs/releases/) and [GitHub Releases](https://github.com/BigBrain244466666/Relay/releases).

## Development

Relay combines a Go desktop launcher, Python media backend and web interface with a native Java Android application. The Windows player uses WebView2; macOS uses WebKit. Android Full uses Media3 for enhanced audio playback.

```text
Relay/
├── desktop/       Desktop launcher, backend, interface and tests
├── android/       Native Full and Lite applications
├── macos/         macOS application packaging
├── ios/           Standalone web application packaging
├── connect/       Optional self-hosted relay service
├── docs/          Guides and release notes
├── licenses/      Third-party license materials
└── .github/       Automated build and release workflow
```

Clone the repository:

```bash
git clone https://github.com/BigBrain244466666/Relay.git
cd Relay
```

| Target | Build command | Toolchain |
| --- | --- | --- |
| Windows x64 | `bash desktop/Build-Windows.sh` | Go 1.23+, Python 3, Bash (Linux/macOS) |
| Android | `android\Build-APK.bat` | Windows, JDK 17, Gradle 8.9, Android SDK 35 |
| macOS | `bash macos/Build-Mac.sh` | macOS, Bash |
| Web | `bash ios/Build-Web.sh` | Bash, Python 3 |

See [GitHub Actions](https://github.com/BigBrain244466666/Relay/actions) for build logs, regression tests and artifacts. Push source changes to `main`, verify the build, then push the matching `vX.Y.Z` tag to publish versioned binaries and SHA-256 checksums. Tagged Android releases require persistent signing credentials. Optional Pages deployment requires `RELAY_PAGES=true` and a deployment environment that permits release tags.

Never commit app data, audio collections, API credentials, browser sessions or signing keys.

## Documentation

| Guide | Description |
| --- | --- |
| [Windows application](docs/WINDOWS-APP.md) | Installation, taskbar pinning and application identity |
| [Apple platforms](docs/APPLE.md) | macOS, iPhone, iPad and web installation |
| [Android compatibility](docs/ANDROID-COMPATIBILITY.md) | Older devices and update troubleshooting |
| [Library Engine](docs/LIBRARY-ENGINE.md) | Storage, migration, backups and recovery |
| [Playlist Import](docs/PLAYLIST-IMPORT.md) | Supported formats and matching behavior |
| [Universal Sync](docs/UNIVERSAL-SYNC.md) | USB, Bluetooth and Wi-Fi transfers |
| [Remote Sync](docs/REMOTE-SYNC.md) · [Relay Connect](docs/RELAY-CONNECT.md) | Private remote connections and self-hosting |
| [Connection troubleshooting](docs/Connection-Troubleshooting.md) | Pairing, routing and firewall checks |
| [Updates](docs/UPDATES.md) · [Release notes](docs/releases/) | Publishing, signing, update behavior and recovery |

## Feedback & responsible use

Report bugs or suggest features through [GitHub Issues](https://github.com/BigBrain244466666/Relay/issues). For bug reports, include your Relay version, platform, steps to reproduce and any relevant redacted diagnostics. Do not attach passwords, tokens, private pairing codes or personal media.

Relay is intended for authorized personal media playback and transfers. Respect copyright, source licenses and service terms. Provider restrictions and verification requirements may prevent retrieval; Relay does not guarantee access or bypass those restrictions.

Third-party components retain their respective licenses and notices. See [Third-party notices](THIRD-PARTY-NOTICES.md). No license for original Relay code is asserted by this README; refer to any repository license provided by the project owner.

---

<p align="center"><strong>Relay Music</strong> · <a href="https://github.com/BigBrain244466666/Relay/releases">Releases</a> · <a href="https://github.com/BigBrain244466666/Relay/issues">Feedback</a></p>

### 5.13.1 appearance refresh
Settings → Appearance → Color theme: Dark (default), Light, or System. The choice is saved locally. Android recreates the activity to apply native colors; active transfers defer the change until reopening. Playback and library data are not changed.

## Previous visualizer refinements

Heavy transient pulse gate, smooth decay, upward rounded crests, treble-dependent fine peaks, variable-width ribbon and wider feathered haze. Classic lines remain unchanged.

## 5.13.6 beat-locked mapping

- Fixed logarithmic pitch positions, low end at the top and treble at the bottom, mirrored left/right.
- Strong bass attacks launch upward traveling crests; no free-running contour waves.
- Broader low-frequency motion, faster attack and gentler high-frequency detail; physical spectrum levels avoid display saturation.
- Extreme-hit stage movement gate, haze, and classic mode retained.

## 5.13.8 section-adaptive spectrum

- Padded desktop drawing surface and unclipped stage; Android parent clipping disabled.
- Section-relative per-frequency ranges with 1.6/2.4-second time constants; retain absolute signal floor.
- Expanded bass pitch arc, higher mid/treble contrast, inward valleys, extra radius headroom.
- Stronger extreme-hit shake; beat-driven themed background glow and subtle particles.

### 5.13.8
Inward bass folds, selective high-frequency detail, lower renderer workload and viewport-fit Now Playing.

### 5.13.8 desktop optimized refresh (opt1)
This same-version refresh preserves the 5.13.8 bass fold, filtering and layout. The mini WebView is created on demand and destroyed on close; hidden Now Playing surfaces release their backing buffers and HD cover, drawing budgets are 520k and 160k pixels, background lighting is rendered at reduced resolution, and slow frames fall back to 30 FPS with recovery. The static backdrop uses theme gradients instead of live full-screen image blur. Native audio process snapshots are cached for two seconds, idle route polls are reduced without changing active protection cadence, and zero echo bypasses the wet input. Native Android source is unchanged. The actual Windows working set and private memory still require measurement; no guaranteed 100 MB claim. Quit Relay from the tray before launching this refresh; same-version automatic update detection will not install it.

### 5.13.9 — Layout and bass fold correction
Explicit artwork and control grid placement prevents wide-screen overlap. A stronger inward bass fold responds to heavy sustained bass and strong beat accents, with raised shoulders. Retains the 5.13.8 low-memory rendering changes.

### 5.13.10
Broad bass contraction replaces artificial raised shoulders, native Windows window controls replace custom caption, and speculative hover extraction and startup recommendation fetching are disabled. Explicit search, playback, downloads and recommendation refresh still work. Memory reduction requires a Windows measurement; Deno remains available for real YouTube requests.

### 5.14.0
Windows shares the local server and window host in one Python interpreter by default. The selected media-engine environment remains isolated and is invoked only for extraction. `--separate-server` restores the previous architecture for troubleshooting. WebView2 is asked to reduce memory when minimized or hidden, where supported; audio and scripts are not suspended. Unchanged embedded files are not rewritten at each launch. The visualizer, playback, UI, library and sync features are unchanged. Windows working-set and commit measurements are required to quantify savings.

### 5.14.1 — Rendering optimization
The desktop/web renderer requests software-backed Canvas 2D surfaces to avoid generating changing GPU path resources every frame; browser compositing remains accelerated where supported. A bounded per-context gradient cache reuses the existing colors and opacity profiles. Shape geometry, frequency mapping, pulse timing, haze passes, particles, audio and Android rendering are unchanged. Windows memory/CPU improvements are not guaranteed until measured. Press Ctrl+Shift+F9 on desktop to open a temporary renderer isolation panel; choose Optimized or Browser default with all effects, or isolate the stage, lights or CSS effects. The panel reports phase times and JS frame timings; copy its report before closing. Close restores normal behavior. The external two-minute monitor measures actual process memory; JS timing does not measure deferred GPU work.


### 5.14.3 diagnostic hotfix
Correct the render timing counter to use the measured frame interval, and isolate diagnostic sampling failures from the animation loop. No waveform, audio, or normal renderer changes.

### 5.14.4 — Backend allocation optimization
Windows audio monitoring reuses fixed ctypes ABI definitions, bounded GUID/signature caches and DLL bindings. COM interface pointers are still acquired and released within each poll; no endpoint or session is cached across device changes. Existing poll intervals, headphone safety and interruption decisions are unchanged. The optional heap probe includes cache counts. The hybrid renderer and frontend are unchanged except for version identifiers. Native Go/event-driven audio monitoring is deferred pending Windows measurements; the change is tested with simulated COM calls, not Windows hardware.
