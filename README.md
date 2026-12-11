# Relay Music 5.3 — Standalone Full + Repeat One

Local-first personal music playback and secure device sync. Windows desktop + Android Full and Lite. Use audio you own or are authorized to retrieve, copy or share; remote media services can refuse access. Relay does not guarantee access to YouTube media.

## Install

- **Windows:** run the single Windows x64 GUI executable. It reuses the private Relay runtime, and may install missing prerequisites. Source and build script: `desktop/`.
- **Android:** run `android/Build-APK.bat` on Windows, or use the GitHub Actions workflow in this repository. The script builds both editions with the existing shared compiler in `%LOCALAPPDATA%\RelayMusic\android-build`. Android 8+ is required; Android 15 target SDK.
- **Lite** (`com.relaymusic.player`) retains the old package ID and local library when the signing key matches. It uses native playback, offline audio, resumable background sync, QR pairing, search and online streaming via the PC, and headphone disconnection protection.
- **Full** (`com.relaymusic.player.full`) installs alongside Lite with separate storage and settings. It adds a real session-based FFT spectrum, bass-transient pulses, embedded album artwork (fallback icon if absent), recent-query suggestions, favorites/recent saved tracks, adjustable volume gain up to 200% where supported, and Android picture-in-picture where supported. Full includes a local yt-dlp engine for independent YouTube search, compatible audio-only streaming and authorized offline saves. The visualizer requires the Android audio permission, requested only when opened; it uses the player's session rather than recording the microphone. Only Lite requires a PC for remote discovery and retrieval; Full uses the phone internet connection. PC sync remains optional for Full.

## New in 5.3
- Full uses an embedded `youtubedl-android` 0.18.1 engine (Python, yt-dlp and QuickJS), available only in the Full build. Search, related discovery, compatible HTTPS audio-only streaming and authorized offline saving run locally, without a PC or VPN. No service account or custom API key is required by Relay.
- Source restrictions, expired stream URLs and device decoding support can prevent playback. The Full Settings menu provides an explicit media-engine update to the upstream stable release; open the original video if access is refused. No login bypass or restriction circumvention is implemented.
- Full keeps original audio in compatible formats rather than including a separate FFmpeg runtime. Desktop-only tools such as Cobalt conversion, Openverse search and Windows desktop integration remain separate; this is not exact feature parity.
- Repeat one is persistent in Windows, Full and Lite, including the desktop mini-player and visualizer. Remote streams are reopened and Full obtains a new stream URL at the end of a track. A failed stream stops rather than endlessly retrying.
- Push a `v5.3.0` Git tag to build and publish a prerelease with all three binaries and SHA256SUMS.txt. Normal source commits build without publishing. Full is substantially larger than Lite; check corresponding-source and native dependency licensing before public distribution.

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
