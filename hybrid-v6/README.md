# Relay 6.0.0-alpha.2.2 Hybrid (experimental source)

**Status: source candidate, not a verified Windows executable.** The original
5.21.2 UI is preserved as source; WebView2 runtime appearance and all live
playback integration remain to be tested in Windows CI and on a real device.

## Baseline and architecture

- Native checkout: clean native-v6 at commit
  15a0a3e745f89f736536b85ab7527a0f3a4c7651 ("Recover from native decoder initialization panics").
  The checkout is newer than the earlier Alpha 2.1 source ZIP.
- Legacy: RelayMusic-5.21.2-GitHub-Source.zip (370 entries, CRC check passed).
  Ten reference frontend files verified byte-for-byte against the archive.
  The shipped runtime stylesheet, SVG and raster/ICO icons are byte-identical.
- Tauri 2 / WebView2 local frontend, no Python server or browser audio playback.
  Original HTML markup modified to load the new bridge and remove the manifest,
  inline executable handlers, and old scripts. The exact original JS, HTML and
  assets remain under reference/ for inspection; they do not execute at runtime.
- Rust owns native audio, background initialization, FFmpeg streaming, seek,
  cancellation, prefetch, import, metadata, artwork, and SQLite.
  Corrected Alpha 2.1 audio and streaming implementation retained; only the
  egui namespace was changed where needed, without linking eframe renderers.
- Hybrid data is stored in %LOCALAPPDATA%\RelayHybridAlpha (library.sqlite,
  logs). Native and legacy data directories are not changed. Settings includes
  an explicit read-only import of the NativeAlpha DB into an empty Hybrid DB.
  It copies tracks and session state transactionally, not media files.

## Install and build

Extract the entire source ZIP to a separate directory, not over the repository.
From PowerShell in the extracted directory run (change repo path when needed):

    powershell -ExecutionPolicy Bypass -File .\Install-Hybrid-Branch.ps1 -Repository "C:\Users\Victor\Documents\GitHub\Relay" -Push

The script requires a clean repo, native-v6 containing the corrected commit,
and no existing hybrid-v6 branch. It creates and commits a new hybrid-v6
branch, adds only hybrid-v6 files, appends Git line-ending rules, and adds the
brand-new workflow. With -Push it pushes that new branch. Without -Push it
does not contact the remote. The original branch stays unchanged. The workflow
runs on hybrid-v6 pushes and supports manual dispatch. Download its artifact
relay-hybrid-windows-alpha-2.2-test only after **all** jobs pass.

Alternatively, install Rust stable/MSVC Build Tools, WebView2 Runtime, Node,
Python and FFmpeg/FFprobe. Run hybrid-v6/Build-Windows.ps1 -Release.
The CI release build is a portable unsigned exe, not an installer; it requires
WebView2 Runtime. Setup-Codecs scripts check or optionally install FFmpeg
and FFprobe via WinGet; no third-party binaries were bundled. The first
successful Cargo resolution should commit its Cargo.lock for repeatability.

## Current frontend scope

Working-in-source adapters: file/folder picker, drag drop, local track list,
search, paged rows (100), grid, favorites, playlist creation/add/remove,
queue navigation/edit, manual seek and +/-30 s, play/pause/stop, volume
0-100%, shuffle/repeat, light/dark, artwork, now playing and RMS halo.
The old CSS and icons are intact, but the original app.js is not a drop-in:
its hundreds of UI flows expect a Python server and Web Audio. The hybrid
implements a subset with a Rust IPC bridge. Native-v6 retains both original
native renderers; hybrid uses only WebView2. No online search or download,
service worker, browser cache, account/profile, listening stats, recommendations,
lyrics/captions, stems, audio mixer, EQ/reverb/speed/pitch/crossfade, 8D,
device selection/volume protection, mini-player, remote/phone sync, sharing,
export, auto-updates, legacy playlist import, or exact FFT/liquid visualizer
behavior is implemented. Local playlists and favorites use native SQLite.
Exact adaptive colors, saved queue sets, advanced sorting/grouping and original
virtualization are not ported. Feature flags hide selected unsupported controls;
there may still be inert remnants from the reference UI. Visual parity is unverified.

## Performance reporting and next tests

Settings > Export process-tree diagnostics captures rolling 1-second samples
of host, observed descendants (including WebView2 when attributable), and
registered FFmpeg children, with per-PID private commit, working set, accumulated
CPU, sampled counts, coverage and software starvation frames. CPU percentage
is normalized by logical CPU count and omitted on incomplete/PID-changing
intervals. Working-set sum can double-count shared pages; short-lived or shared
WebView2 processes not descended from the host may be missed. Reports retain
3600 samples and count discarded samples; audio events retained up to 16384
and dropped counts are reported. Hardware underruns, true audible latency,
browser GPU-present timing and automatic timed hybrid benchmark are unimplemented.
Export diagnostics after testing and inspect personal paths/device error text
before sharing.

Manual validation after CI: launch, compare V5 and hybrid at 1200x800 and narrow
windows; import 10-20 local songs, restart, copy native DB in a clean separate
Hybrid data directory if needed, play MP3/FLAC/WAV/M4A/WebM (including mislabeled
2-hour file), seek near end, rapid next/previous, confirm queue/favorites/playlists
persist, pause and minimize, drag/drop, artwork/halo, Bluetooth. Export reports
after 1 minute idle, 2 minutes playback, and several track switches. Do not
delete existing native or legacy data or run destructive migration.

## License/dependencies

Original project license is AGPL-3.0 as supplied in the checkout. Legacy
third-party notices remain in reference/ for attribution. Rust packages:
Tauri 2, egui 0.31.1 (no eframe), Rodio 0.20.1/Symphonia/CPAL, Lofty 0.22.4,
rusqlite 0.32.1 bundled SQLite, image 0.25, rfd 0.15.3, base64 0.22, serde,
tempfile. Tauri generally uses MIT/Apache-2.0; WebView2 is Microsoft's external
runtime. Exact resolved transitive licenses and vulnerabilities need inspection
after the first Cargo resolution; FFmpeg distribution/licensing varies by
build and is not bundled. No new claim of a full legal or supply-chain audit.
