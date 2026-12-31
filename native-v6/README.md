# Relay 6.0.0-alpha.2.1 — original-source native UI port
This iteration uses actual 5.21.2 HTML/CSS/JS/SVG source as its design reference, not screenshot reconstruction. The native renderer remains egui, with no WebView. See [ALPHA-2.1.md](docs/ALPHA-2.1.md) for provenance, benchmark baseline, migration scope, tests and limitations. Earlier release notes below are historical.

# Relay 6.0.0-alpha.2.0 — native desktop
New: responsive glass-inspired collection UI, artwork-based tint, light and dark themes, favorites, playlists, queue, and persistent preferences. SQLite upgrades add one table to the existing native profile; legacy data is not modified. Settings contains import-by-path, diagnostics and automated benchmark controls. Glow and WGPU launchers and codec setup are unchanged.
See [ALPHA-2.0.md](docs/ALPHA-2.0.md) for results and test instructions. The material below is historical; later alpha releases supersede earlier claims.

# Alpha 1.4 update

- Bounded WebM/Opus and fallback decoding from FFmpeg stdout, without a whole-track PCM file.
- Glow remains default; Run-WGPU.cmd selects WGPU.
- On a new machine, use Setup-Codecs.ps1 or Setup-Codecs.cmd to check and optionally install FFmpeg/FFprobe. Already installed codecs are reused. No third-party binary is bundled.
- SQLite persistence and read-only imports are unchanged.
- The normal muted benchmark remains 3 minutes 20 seconds. Optional stress test adds a separate 100-switch and 20-seek run with generated WAV and compressed Opus files.
- See docs/ALPHA-1.4.md for test results, limitations and instructions.

# Alpha 1.3 update

Glow is now the default memory-first renderer; Run-WGPU.cmd selects WGPU.
WebM/Matroska (including files named .mp3) use local FFmpeg on PATH, with
a bounded temporary WAV. Ordinary Rodio-supported formats remain in-process.
FFmpeg is not redistributed with this source/executable; see docs/ALPHA-1.3.md.
Library metadata is stored in LOCALAPPDATA/RelayNativeAlpha/library.sqlite,
independent of the legacy application. Import remains read-only.
The muted benchmark now includes ten alternating track switches.
See docs/ALPHA-1.3.md for verified and unverified results.

# Relay Music 6.0 native Rust — alpha.1.2 source prototype

**Alpha 1.2:** stage-specific errors, reusable native audio stream, embedded tag and artwork reader, selectable halo and renderer, automated muted benchmark. See docs/ALPHA-1.2.md for measured Alpha 1.1 findings and testing instructions.

**Alpha 1.1:** native file/folder selectors, drag-and-drop, incremental read-only imports and exportable Windows diagnostics. See docs/ALPHA-1.1.md for the new workflow, verification status and test instructions.

**Status:** authored, not Rust-compiled or run. The current Windows environment has no Rust/Cargo and cannot resolve GitHub. This is not a stable release or replacement for 5.21.2. Keep using 5.21.2 for ordinary listening.

## Run only after toolchain setup

1. Install the official stable Rust toolchain from https://rustup.rs/ (MSVC host), and ensure the Visual Studio Desktop development with C++ workload and Windows SDK are installed.
2. Open a new PowerShell in this folder, run `rustc --version`, `cargo --version`, and `./Build-Windows.ps1 -Release`. Network access to crates.io is required for the desktop build. Core is dependency-free and can be tested separately with `cargo test --manifest-path core/Cargo.toml --offline`.
3. Run the reported executable; it will not install itself, register a startup task, or write into the 5.x profile. Start with a **copy** of a small music directory. Paste the directory path and click Open. Volume defaults to 20% in-app; set system volume low separately. No device reconnect guarantee yet.

## Native prototype scope (implementation only; no runtime validation)

- eframe/egui native GPU (wgpu) UI, glass-inspired dark palette, virtualized result list and now-playing panel.
- Background recursive local file indexing, cached title/artist search keys; search result queue, skip, playback, pause, stop, seek if decoder supports it, and application volume.
- Rodio/CPAL-backed native output; audio-level meter computed from samples pulled by the output pipeline. Halo is a simplified RMS preview, not the legacy frequency-specific Liquid Halo. Output latency and true waveform synchronization not measured.
- Optional bounded local sidecar album images, not embedded tag art; no network requests.
- No user data writes or auto-migration. The prototype has no settings persistence, login, updates, download, synchronization, DSP, statistics, lyrics, AI, Studio or Android integration yet.

## Read-only migration experiment

1. Quit 5.21.2 and make a separate consistent copy of its SQLite DB; do not open a live database with the immutable exporter. If journals exist, resolve them using a proper SQLite backup from a trusted environment.
2. Pass the copied DB and the original (or backed-up) audio root explicitly. Example: `python tools/export_legacy.py --snapshot D:/backup/library.sqlite --audio-root D:/backup-audio --output D:/alpha-manifest.json --verify`. Output must be outside those input directories. Custom storage paths recorded by 5.x may still point at the original drive; the reader never changes those paths.
3. Review missing and hash mismatch entries. Open the manifest in the native prototype by pasting its path. It reads references; nothing is copied, moved, or removed. The complete original track metadata is retained in the manifest but only ID/title/artist/path are used by alpha.1.

Browser IndexedDB, localStorage, OPFS, Android preferences and the remaining metadata fields are not yet imported. Do not uninstall 5.x, remove old storage, or treat this manifest as a backup.

## Development isolation

The recovered 5.21.2 source archive is unchanged. This folder is the separate native-v6 working source, not a verified remote Git branch: the ZIP contains no Git history and GitHub DNS was blocked. When connected to the authentic repository, create a branch named native-v6 from the correct verified 5.21.2 commit before importing this folder; do not force-push or replace the release tag.

See docs/PHASE-0.md for verified audit, choices and benchmarks.
