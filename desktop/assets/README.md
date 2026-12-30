# Relay Music 5.21.1

The visualizer shows available cover art while larger images load. For local MP3s it can also read an embedded ID3 picture within the first 4 MiB.

# Relay Music 5.21.0

Open the three-dot menu for additional track actions. Fast separation uses a single Demucs model with fewer overlapping sections. Install updates when idle is optional.

## Earlier versions

# Relay Music 5.20.0

Open Up next to edit the queue. Use Settings to find the optional Whisper upgrade on Windows, or Split vocals & instrumental on a saved song in the desktop player. The optional separator installs local CPU dependencies on demand and needs several GB of free space.

# Relay Music 5.19.0

Find 8D sound in Settings. Open Lyrics on saved audio to regenerate or correct text, choose a language and adjust timing. Direct playback may bypass audio effects.

# Relay Music 5.18.1

Search Settings for Orbit or Library beat pulse. Your profile now uses a stacked layout. Desktop transcription can use up to four threads.

# Relay Music 5.18.0

Choose Your profile for Winter glass, Forgotten favourites and Quick start. Now playing → More includes five spectrum styles. The Windows 11 frame follows the artwork on compatible installations.

# Relay Music 5.17.2

Synced lyrics show the whole current line in bold immediately. A small accent marker tracks the line in the full reader.

# Relay Music 5.17.1

In Settings → Appearance, turn off Pointer lighting to keep the tinted glass without the mouse reflection. Reduce motion and Reduce transparency also disable pointer lighting.

# Relay Music 5.17.0

In Windows Settings → Downloads & storage, choose a folder for new songs. Existing files stay in place. Local Whisper captions now accept tracks up to six hours and 2 GiB, processed in ten-minute sections. The visualizer keeps artwork when leaving Lyrics.

# Relay Music 5.16.0

In Now Playing, choose Lyrics to follow a synced lyric sheet. Click a timed line to seek. Press Escape or select Visualizer to return. Edit lyrics opens the caption tools.

On Windows x64, open Settings → Playback to choose headphones, adjust visualizer timing and install or remove optional local Whisper captions. Paired phone transcription needs the same track saved on the PC. After sleep, check Windows volume and press Play to resume.

> Relay 5.10.19: Cobalt has been retired. The historical notes below describe older versions, not current setup instructions.

# Relay Desktop 5.1

Current connection: use certificate-pinned HTTPS on port 8766; same LAN or private Tailscale network. See repository docs/REMOTE-SYNC.md. Do not port-forward. The remainder of this file is historical release notes, not current setup instructions.

# 4.3.0 local conversion progress

Local yt-dlp downloads a source file first; Relay then runs FFmpeg separately and measures encoding progress, speed and ETA. A 90-second no-progress timeout stops stalled conversion. Existing nightly installs are retained; no extraction bypass changes. Windows runtime and live downloads are unverified.

# 4.2.5 upstream diagnostics

The native Cobalt tunnel now logs upstream HTTP status, MIME type and length, without URLs or response bodies. Empty/error responses no longer masquerade as HTTP 200 audio. Access refusals are not retried by the patched chunk handler. This update is diagnostic, not a guarantee of YouTube access.

# 4.2.4 download transport repair

Upstream HTTP truncation and disconnects become explicit errors, with job-stage logging and browser-side status recovery. Previous cached audio is retained. No upstream verification or access changes. Close the previous launcher before starting this EXE. Live Windows and Cobalt requests remain unverified.

# 4.2.3 native conversion repair

The native Cobalt renderer uses the verified RELAY_FFMPEG executable and standard output (pipe:1), reports errors with URLs redacted, and does not finalize a stream successfully if FFmpeg exits unsuccessfully or writes zero bytes. The launcher reapplies the patch to existing installations. Live Windows and upstream retrieval are unverified. No access-control changes.

## 4.2.2 Cobalt audio compatibility fix

Cobalt's FFmpeg tunnel may omit Content-Type. Relay now accepts a missing header on an approved same-origin tunnel, enforces the same byte limit, and requires FFprobe to verify the MP3 container and audio codec before saving. Explicit non-audio MIME types, empty streams, and invalid MP3 data remain errors. No access restrictions are bypassed. Close the old launcher and run the new EXE.

## 4.2.2 startup hotfix

Fixed asset extraction: only explicit runtime files are embedded, and directories are skipped. No change to dependency installation or existing local data.

# Relay 4.2.2 dependency repair

Close the old Relay terminal and run Relay-Music-Native-4.2.2.exe. The launcher verifies Python, FFmpeg, FFprobe and Deno on every launch and installs missing packages via Windows Package Manager (WinGet). Native Cobalt uses the existing compatible Node.js 24 or a private checksum-verified Node.js download. No Docker or WSL. Internet is needed on first setup; Windows may request administrator approval. WinGet must be available (Microsoft App Installer). Existing packages and browser data are reused. The launcher refreshes its own PATH and supplies explicit FFprobe/FFmpeg/Deno paths to the backend. No system PATH edits by Relay. If setup fails, the terminal names the failing dependency. Live Windows installation and YouTube access are not guaranteed.

# Relay Music 4.2.2 Native Windows (experimental)

Double-click Relay-Music-Native.exe after closing old Relay windows. It uses the existing Python 3.10+, FFmpeg/ffprobe and Deno installations. It creates a private Python venv, fetches yt-dlp dependencies, and uses existing Node.js 24 or fetches a checksummed portable Node.js 24 distribution from nodejs.org. It installs pnpm 9.6.0 and Cobalt 11.7.1's pinned dependencies in your LocalAppData directory. Internet is needed for the initial setup and online searches/downloads. No Docker, WSL, Google sign-in or public Cobalt service is used. Keep the console open; Ctrl+C stops the app. The browser origin remains http://localhost:8765 to preserve browser storage. Cobalt runs on a dynamically assigned loopback port. If Cobalt setup fails, the local provider remains available. The --local option skips Cobalt startup; it is optional. Native Cobalt may need Windows C++ build tools if the isolated-vm prebuilt addon is unavailable. No guarantee of download access; access refusals are not automatically retried with another provider. Only use authorized downloads. The launcher changes Cobalt's version-info helper to report source archive provenance rather than requiring git. Original source and AGPL license are embedded in the executable; build source is available separately. Live Windows startup and downloads have not been verified.

---

# Relay Music 4.0 — YouTube search and rotating MP3 cache

A private, local-first music player. Search YouTube, choose a video you are authorized to download, and cache the MP3 on your current device. Openverse and audio imports still work. No permanent server audio library is created.

## Windows quick start
1. Install Python 3.10+ from python.org (enable Add Python to PATH).
2. Install FFmpeg and ffprobe, e.g. open a terminal and run `winget install --id Gyan.FFmpeg -e`. Reopen the terminal after installation. Check `ffmpeg -version` and `ffprobe -version`.
3. Extract this ZIP into a folder and double-click `Start-Windows.bat`. It installs/updates yt-dlp and starts the local server at http://localhost:8765. Keep the terminal open while searching or converting.
4. Search for a title, artist, or long mix. Tap **MP3 ↓** to cache it, or **▶** to cache and play. Confirm that the video is authorized for download. Use the Offline tab to play cached tracks. If autoplay is blocked, tap Play again.
5. In Chrome/Edge, use the browser's install app option when available. For offline reopening, load the app online first so the service worker can cache the app shell.

## macOS / Linux / manual start
Install Python, FFmpeg and ffprobe using your operating system's package manager, then run in this folder:

```
python3 -m pip install -U 'yt-dlp[default]'
python3 server.py
```

If pip reports an externally managed environment, create a virtual environment first (`python3 -m venv .venv`, activate it, then install dependencies). Open http://localhost:8765.

## Phone
This is a web app, not an APK or iOS native application. For testing on your private home Wi-Fi, run `python server.py --host 0.0.0.0` on your computer and open `http://<computer-LAN-IP>:8765` from your phone. Only allow access on a trusted private network; this mode is not authenticated or encrypted. Do not forward the port to the internet. Plain LAN HTTP does not support full offline installation, so it is for testing only.

For full offline reopening on mobile, use a private HTTPS reverse proxy or an authenticated private-network HTTPS tunnel to the computer's localhost port. It must forward both the web app and `/api/` endpoints on the same HTTPS origin, preserve the external Host header, and allow long-running responses. Add the HTTPS app to your home screen from Safari or Chrome after first loading it online. The computer must be on and reachable to search and convert new music, but successfully cached audio can play offline on that device. Mobile browsers may evict offline data or limit background playback. Each device maintains a separate cache/history. Do not deploy these files alone to GitHub Pages: the Python API must run for YouTube features.

## Cache and quality
Default: one track, 100 MB audio limit, 96 kbps MP3 (~43.2 MB/hour). Settings allow 64/96/128/192 kbps and up to 500 MB. A successful cache transaction removes the previous cached song if the limit is one. Failed downloads leave the prior cached audio intact. History and favorites retain metadata only. Audio is stored in IndexedDB, not your Downloads folder. Conversion briefly uses disk space on the server, then deletes its temporary directory after sending the MP3. The browser may temporarily hold both old and new audio while replacing the cache. Removing a cached track does not immediately stop playback if it is already loaded in memory. Canceling a browser request does not immediately cancel conversion on the server; it will finish or time out and clean up.

## Limitations and authorization
Only download material you have authorization to download, including any required platform permissions. YouTube Premium's built-in offline feature does not authorize exporting arbitrary videos to MP3. This app uses yt-dlp and FFmpeg, not an official YouTube download API. Guest mode does not use login cookies. Optional browser-session mode uses a locally selected browser session; it does not bypass DRM or grant download rights. Availability is not guaranteed; YouTube changes can break search/conversion. Some videos cannot be fetched. Updating yt-dlp can fix compatibility changes, but do not circumvent restrictions. Live streams are not supported. The local engine rejects unknown duration; the API adapter enforces the actual file-size limit. Search returns up to 20 results per query. Long conversion jobs may take time; the private server accepts one conversion at a time. A current supported JavaScript runtime may be required by yt-dlp for YouTube compatibility; consult https://github.com/yt-dlp/yt-dlp for official dependency documentation. No public hosting is included.

## Tests
Python and JS syntax checked. Local HTTP integration tests use a mocked yt-dlp subprocess, including search, download response, duration limit, invalid ID and authorization. Live YouTube calls and mobile/offline browser behavior have not been verified in the development environment.

## Fixing YouTube search in 3.1
- Close the old server terminal, extract the new ZIP, run Start-Windows.bat, and open http://localhost:8765 (not index.html). Hard-refresh with Ctrl+F5 if the old interface appears.
- The app now prints yt-dlp errors in its terminal and shows a useful search error instead of falsely reporting zero results. Check http://localhost:8765/api/health to confirm version 4.0.
- If keyless search is unavailable, enable the official YouTube Data API v3 at https://console.cloud.google.com/apis/library/youtube.googleapis.com and create an API key in Credentials. Restrict it to YouTube Data API v3. Save just the key in a text file named `youtube-api-key.txt` beside server.py (or set YOUTUBE_API_KEY in the server environment). Never share the key. Restart Relay. This provides official search metadata; it does not authorize or enable MP3 extraction of restricted videos. API quota applies.
- If keyless search fails, send the error displayed in Relay or the terminal (remove credentials). Do not circumvent access restrictions.

## Live downloads (3.2)
The download card shows the active title, cover, phase, bytes, speed, estimated remaining time and elapsed time. yt-dlp supplies real source-download metrics; the browser measures the finished-file transfer separately. ETA applies to the displayed phase only. During video checks, MP3 conversion and local saving, progress is indeterminate when no reliable estimate is available. The panel retains the completed or failed state until dismissed. One download per server is supported. Switching tracks cancels the browser request, not necessarily the server conversion; a subsequent request may be busy until that conversion finishes. The previous cached mix remains until a new cache write succeeds. Use the same address and port as before to retain browser data.

## Optional YouTube sign-in (3.3)
For videos you are authorized to download, the YouTube sign-in error can sometimes be resolved using an existing browser session. Sign in on youtube.com normally, preferably in Firefox, using a regular browser profile. Close the old Relay terminal and run `Start-With-YouTube-Sign-In.bat`. Choose Firefox, Chrome or Edge and explicitly confirm session access. Keep the new terminal open. Relay Settings displays whether the session mode is enabled, not whether authentication succeeded. Retry the authorized download. Chrome and Edge may be unable to read encrypted or locked cookies; close the selected browser if necessary, or use Firefox. If the service still refuses the request, use YouTube directly.

Relay does not ask for credentials, export cookies to a file, or make cookies available through an API. yt-dlp itself reads the chosen local browser profile, which can contain sensitive session data. A separate browser profile with only the intended session reduces exposure. The server uses this mode only for the requested video metadata and conversion, not search. Only enable it on your own trusted computer. It is restricted to localhost (no LAN, proxy or public exposure). To disable it, close the server and run normal Start-Windows.bat. On other desktop systems, use `python3 server.py --youtube-browser firefox`.

Warning: yt-dlp's maintainers warn of temporary or permanent YouTube account restrictions: https://github.com/yt-dlp/yt-dlp/wiki/Extractors#exporting-youtube-cookies. Sign-in does not guarantee access or authorize arbitrary MP3 downloads.

## 3.4: HTTP 403 and recovery
HTTP 403 means the source refused access; the cause cannot be inferred from the status alone. Settings > Connection diagnostics shows installed versions, detected runtime and conversion tools. The official yt-dlp setup guide describes its current runtime dependencies: https://github.com/yt-dlp/yt-dlp/wiki/EJS . Install the supported dependencies for your system from official sources. Startup continues if the dependency update fails and a usable installation already exists.

A transient transfer failure receives at most one automatic retry after three seconds, in the same temporary directory so partial files can be resumed when supported. 403, 429 and authentication errors do not trigger automatic retry. The failure panel provides an official YouTube playback link, diagnostics, and a manual retry for other failures. Old cached audio remains available in Offline. Openverse, direct authorized audio links, and local imports remain alternatives. No proxy rotation, alternate restricted extraction routes or automated sign-in changes are added. Official search API support remains optional. Full mobile and live source behavior remain unverified.

## 4.0: Media provider selection
Local yt-dlp remains the default, with the same optional sign-in mode. Open Settings > Media providers to select an explicitly configured Cobalt-compatible API instead for authorized media. Direct audio URLs, Openverse, local imports and official YouTube playback remain available. No automatic switching after a refusal or rate limit.

1. Obtain a Cobalt API instance you operate or have explicit permission to use. See https://github.com/imputnet/cobalt and its official docs. The public api.cobalt.tools service is not supported for third-party integration. This ZIP is a client adapter, not a deployed Cobalt instance.
2. Copy `provider-config.example.json` to `provider-config.json` beside server.py. Set `cobalt_url` to your approved API origin (HTTPS or HTTP loopback), and `cobalt_key` to your API key if required, otherwise empty. Do not share that file. Alternatively set `RELAY_COBALT_URL` and `RELAY_COBALT_KEY` environment variables. The key stays on the Relay server and is not sent to the browser.
3. Restart Relay. Open Settings > Media providers, select Cobalt-compatible API, and use 64, 96 or 128 kbps (192 is not supported by Cobalt). Search is independent of conversion provider. Confirm authorization before requesting a download.
4. Relay accepts only same-origin Cobalt tunnel responses, validates the returned MP3 with ffprobe, enforces the configured byte limit and removes temporary server files. Some instances may return unsupported responses or reject requests; Relay will report the error instead of bypassing restrictions. If the response lacks a content length, transfer percentage and ETA are unavailable, but transferred bytes and speed are shown.

The optional adapter was tested against a simulated API, not a live Cobalt or YouTube server. A configured provider is not proof of connectivity or permission. No commercial API account, hosted service, or Docker deployment is included.

## Automatic Nightly updates (4.3.0)
On each cold start, Relay checks official PyPI for yt-dlp pre-release updates. An update is staged in a separate private venv and checked for imports and CLI startup before being activated. The original venv is kept untouched. Update checks have time limits; failures retain the active engine. No automatic update of the Relay EXE itself or of Cobalt is included. Startup checks cannot guarantee live media retrieval. Use `--skip-update` to launch the current engine, or `--rollback-engine` to select the previous available engine for this launch. `--local` can be combined with either flag to skip Cobalt startup.

## Smart audio (4.3.0)

For the local provider, Smart / original is the default for both existing and new preferences unless an audio mode has already been selected. The app shows an estimated codec, bitrate and size when metadata is available before retrieval, then measures the actual downloaded file with FFprobe. Smart mode retains the original audio bytes if the browser advertises support for its format and the file fits the configured cache limit. Otherwise it uses MP3 with a bitrate ceiling based on the selected maximum, measured source rate and storage budget. Bitrate is not a measure of perceptual quality across codecs; MP3 encoding is lossy and may reduce quality. Size estimates exclude small encoding/container overhead. Cobalt continues to use its existing MP3-only behavior; source quality is not exposed by that provider. Cached output format, measured bitrate, sample rate, channel count and file size are retained in track metadata. Original format playback depends on browser support, which is not verified by the backend. The existing yt-dlp Nightly startup updater is unchanged. Only retrieve authorized content.

## 4.4.0 — Connect devices

Open Devices on the computer, choose Enable & pair a device, and allow Windows Firewall access on private networks only if prompted. On the same trusted Wi-Fi, open one of the generated links on your phone or another computer and press Pair this device. The one-use invitation expires after 10 minutes. Keep Relay running to search and download; device access is remembered across restarts. Use Devices on the computer to disable access or revoke every paired session. No audio is synchronized automatically; each device downloads to its own IndexedDB cache. YouTube favorites, history and playback position sync approximately every 12 seconds while the page is open. Imported files and direct URL histories remain local.

The LAN listener uses port 8766 and unencrypted HTTP, so only enable on trusted private networks. Never port-forward it. The desktop retains its separate localhost:8765 origin, keeping its previous cache and settings. Browsers typically require HTTPS for service-worker offline reload/install; on HTTP, a previously opened page can use cached audio but closing/reopening offline is not guaranteed. The listener also supports being placed behind a private Tailscale HTTPS Serve proxy (localhost:8766); use a one-time pairing code from the desktop in that private HTTPS page. This optional proxy is not installed automatically. Do not expose the local admin port or publish a public proxy. Browser storage and background playback remain subject to device OS restrictions.

Device records and library metadata are saved under device-state.json in the private Relay data directory; pairing cookies are HttpOnly and session tokens are stored as hashes. Sync uses per-field timestamps (keep devices' clocks accurate), not live remote control. The app's existing media provider authorization checks and failure behavior are unchanged.

## 4.5 — Android offline audio
The desktop cache now retains any number of tracks up to the byte budget (up to 2 GB). Existing budget settings are retained. Per downloaded/ shared track maximum remains 500 MB. In Devices, generate a pairing link, then Share all saved audio; alternatively share one track from the Offline library. Use only audio you have permission to copy. The Android companion (separate project/build tool) can copy these files to private phone storage and play without a PC connection. Temporary share files consume a separate budget of up to 2 GB on the host and expire after 24 hours; expired files are removed while Relay runs or on next startup. Clear shared audio manually to release them earlier. Use trusted private networks only: LAN transfer is unencrypted. Android app source was syntax-checked but requires a separate local Android SDK build and device testing.

## Android online streaming (4.5.4)
Paired Android Lite 4.5.4 can stream PC shares with byte range support, and authorized search results using the local engine and a 96 kbps progressive MP3 pipe. No file is saved by the live streaming endpoint. One live stream at a time; no seeking for live streams; no access-refusal retries. The computer must stay on. The desktop player remains unchanged.

## Offline transfer (4.5.4)
On PC, open Offline and click Export beside a saved track, or Export saved audio to choose a local folder (Chrome/Edge on localhost). Existing audio is copied as-is. Transfer the exported files with USB file transfer (MTP), Quick Share, Bluetooth, or removable storage. On Android, tap Import audio files (USB / Quick Share), select one or multiple audio files, and import. No pairing, Wi-Fi, internet, or running PC server is required for the import. Existing tracks are preserved; imports that exceed the remaining budget are skipped. Duplicate Relay YouTube IDs and repeated generic file content are skipped. Android media validation still applies. Exported files outside the app are separate copies; delete them after import to reclaim space. For network sync, a private phone hotspot can work without internet if both devices can reach each other; public/open networks may isolate devices and existing HTTP pairing is not encrypted. Do not use untrusted Wi-Fi for pairing.

## 4.6.0 desktop and secure devices
This Windows GUI build uses pywebview with the WebView2 runtime. It logs to `%LOCALAPPDATA%\RelayMusic\native\relay.log`; startup checks and first-time installs may delay opening. Closing the Relay window stops its child servers. The separate WebView profile stores new cache and settings; export tracks from your old browser before upgrading and import them into Relay if needed. Browser profile data is not automatically migrated. The automatic yt-dlp Nightly updater remains.

Network transfers use per-installation TLS with a certificate fingerprint in the pairing link. Paste the link into Android 4.6 Connect, not an ordinary browser. Existing HTTP pairings are revoked once. The PC's loopback-only UI remains HTTP. Public Wi-Fi can isolate devices, and certificate pinning does not overcome that. Use a trusted channel to copy pairing links. Do not expose the LAN port publicly.

Devices includes Transfer via USB (Windows shell folder picker and MTP copy), Send via Bluetooth (native file transfer wizard), and Open export folder. These stage audio from the existing saved library, then use Windows' own file-transfer UI; actual OS transfer completion and progress are not visible to Relay. The device dialog displays progress during preparation and encrypted network transfers; Android shows import/receive progress. Temporary staged copies expire after 24 hours while the server is running. Bluetooth and USB require phone-side import. Actual Windows UI, MTP, Bluetooth, and Android playback are not tested here.

## 4.7 Desktop refresh
The Windows launcher opens a native Win32 startup splash before dependency setup. The seven stage labels indicate the current task, not percentage completion. The main window signals readiness when its embedded page loads; startup failures display a dialog with the existing local log path. The private desktop profile and TLS/device storage are unchanged. A new sidebar, compact search area, and mint-on-slate color scheme are implemented with HTML/CSS and the existing WebView2 desktop host. No extra frontend framework is required. Android 4.6 remains compatible.

Build (Windows amd64 from Go source): `GO111MODULE=off GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -ldflags='-s -w -H=windowsgui' -o RelayDesktop47.exe .` followed by `python patch_icon.py RelayDesktop47.exe` (corrects the icon resource addresses and checks their bytes). The prebuilt COFF icon resource is included. Native Windows GUI execution must be tested on Windows.

## 4.7.1 taskbar hotfix
The desktop host sets an explicit Relay AppUserModelID before GUI initialization, assigns the WinForms form's native Icon before showing it, and sets the per-window shell relaunch icon and launcher path. Existing desktop storage is unchanged. Unpin and repin an old taskbar shortcut if necessary. Windows shell rendering needs device testing.

## 4.9.0
Send to phone: USB attempts to locate a single MTP phone and its Music/Relay Inbox, falling back to Windows folder selection. Bluetooth uses the Windows wizard; select the generated ZIP. Android 4.9 imports Relay bundles from its user-authorized receiving folder on foreground entry or Receive. A bundle is deleted from that folder only after all its tracks pass integrity and audio validation and are stored (duplicates already present are skipped). The actual MTP/Bluetooth copy UI belongs to Windows; the Relay progress display reports staging, network transfer and import separately. Wi-Fi uses QR-scanned pinned TLS invitations, without typed codes. QR generation uses vendored qrcode 8.2 (BSD license inside qr-lib.zip). Now-playing visualizer uses Web Audio FFT for local tracks, not microphone input. External direct streams remain on a separate audio element to avoid CORS-induced silence; their spectrum is unavailable. Missing/unreadable artwork uses the mint theme.

## Relay 4.9
- Discover keeps up to eight recent queries and sixty previous result records locally. Related search chips and prior-result recommendations are not YouTube's official recommendation feed.
- Now playing is an inline main view. Bass/frequency analysis and album art are unchanged in principle. Volume ranges to 200% (local audio only; a peak compressor controls clipping). Start low to avoid loud output. Direct external audio is capped at 100%.
- Mini player opens an always-on-top native WebView2 window which controls the original player. Close the mini player to hide it; close the main window to stop the app. No extra audio session.
- Android 4.9 Wi-Fi Sync is started from the phone and continues with a foreground service/notification. Share cached tracks on desktop, then tap Sync on the phone. Interrupted shares can resume using HTTP Range, If-Range and a SHA-256 identity; the phone verifies a completed file before import. Shares expire after 24h as before. PC must remain running. If the PC address changes, reconnect using QR. Android may limit background services, especially under battery saver/Doze; start Sync again to resume retained partials. No continuous background polling after sync finishes. Existing USB/Bluetooth bundles remain supported.

## Desktop 4.9.2
- GUI subsystem restored: no launcher console window. Child process output continues to go to the private relay.log; Windows dependency installers may still show their own approval UI.
- Splash is a borderless, rounded, DPI-scaled 960 × 540 logical pixel composition, constrained to the available desktop. Actual startup stages and elapsed time are shown, not an estimated completion percentage.
- Preserves the frameless mini player from Desktop 4.9.1. No Android update needed.
- Build using `Build-Windows.sh` to enforce the Windows GUI subsystem and repair the icon resource relocation.
