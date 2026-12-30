# Phase 0 / alpha.1 engineering log — 2026-12-30

## Exact baseline

Archive: RelayMusic-5.21.2-GitHub-Source.zip; 987,948 bytes; SHA-256 404894F03FCF35C8E64EEC2479C4675228B314B2DCD5144AED2B6CF98FFBE7C3. README identifies 5.21.2; 370 entries previously tested and extracted. Full 6.0 handoff retained beside the legacy archive in the workspace. No changes to original source or installed application.

## Legacy audit and parity inventory

| Area | Existing implementation | Native plan |
|---|---|---|
| Desktop host | desktop/main.go, platform_windows.go; WebView2 window and Python server | Replace webview and server with native Rust window, no local HTTP for ordinary playback |
| Library | assets/disk_library.py, local_music.py, app.js; JSON metadata within SQLite, content-addressed files, browser fallback | Read-only exporter first; v6 DB with transactions and original IDs, metadata and integrity verification |
| Playback / queue / effects | assets/app.js, track_level.py, audio_route.py, audio_activity.py; Android RelayPlayerBase, PlaybackService, AudioInterruption, AudioDynamics, SongSound | Dedicated decoded PCM pipeline and bounded control channel, crossfade, rate/pitch, limiter, reverb, EQ, stereo/8D, explicit safe endpoint policy |
| UI | assets/style.css, app.js and Android MainActivity, RelayButton, RelayDialog | Preserve distinct Relay Glass; native virtualized lists, accessibility and reduced motion/transparency; search-only scroll behavior |
| Graphics | desktop app.js WebGL2/canvas, Android RelaySpectrum, PcmAnalysis, SpectrumSignal, VisualPacing, HeavyBeatMotion | Liquid Halo, Classic Lines, Speaker, Mirror EQ and Orbit; timestamped PCM analysis, persistent GPU geometry, low-power fallback |
| Artwork | desktop app.js, Android CoverArt | Thumbnail-first, reject stale async results, bounded decoded texture cache |
| Discovery / downloads | providers.py, streaming.py, server.py; Android MusicDiscovery, SearchMemo, DownloadFormat, MediaRetry, YouTubeEmbed | Authorized local/user-provided media; separate licensed-source interfaces, offline-first search/preferences; retries and cancellation |
| Lyrics / transcription | caption_cache.py, local_captions.py, speech_setup.py; Android OfflineCaptions, PhoneSpeech, CaptionText | Timestamped lyrics, verified local transcription, optional models and editable drafts |
| Stems / studio | stems.py, effect_export.py; Android StemEngine, StemActivity, StudioDialog | Optional native inference/export workers, alignment, 8/4 tracks and project compatibility |
| Sync / sharing | nearby.py, offline_sync.py, pc_transfer.py, transfers.py, internet_connect.py, connect/server.py; Android SharedMusic, SyncService, NearbyBluetooth, InternetTunnel, OfflineExchange | Resumable verified transfers, Wi-Fi/USB, optional relay host. Authentication and identity retained. |
| Stats / recommendations | app.js; Android ListeningStats, ListeningClock, ReplayRules, ListeningDashboard | Import history and clocks, deterministic aggregation; retain original state |
| Updates / build | desktop/updater.go, release_update.py, release-ui.js, .github/workflows; Android ReleaseUpdates, InstallJournal, UpdateIdentity | Preserve package/signing identity, verified installers, no self-update until rollback tested |
| Apple / web | macos and ios scripts, desktop assets shared UI | Native macOS and iOS feasibility spikes; web/WASM distinct target |

## Migration and preservation

Desktop default root ~/Music/Relay (or RELAY_MUSIC_DIR), Songs directory, library.sqlite; tables tracks(id,filename,sha,size,mime,metadata,used), locations(filename,folder), destination(slot,folder). Filenames are SHA-256 ID + SHA-256 content with extension; original content versions may remain. Do **not** infer metadata by names or read every physical file as a current track. Use canonical IDs and location rows. Desktop host profile %LOCALAPPDATA%/RelayMusic/native/desktop-profile; preferences, playlist ordering and other state also in browser storage. docs/LIBRARY-ENGINE.md and docs/WINDOWS-APP.md document copy-first migration. Android Library.java stores track JSON in SharedPreferences, AtomicFile relay-library-index.json backup, hashed .audio and device media with SAF copies. Full import must map per-field modification clocks, groups, position, favorite, lyrics and statistics, not only audio.

The exporter implements inspection of a consistent offline SQLite snapshot, optional full SHA-256 verification and missing/corrupt reporting. It preserves original JSON in output. The Rust prototype consumes title, artist, path and ID without moving music. Full migration requires consistent exports of browser/Android store and fixture round-trip tests before enabling write operations.

## Framework decision (provisional)

| Candidate | Fit | License / concern |
|---|---|---|
| eframe / egui | Native GPU precedent, custom drawing, virtualized rows, quick desktop spike | MIT OR Apache-2.0; official framework lists Windows, macOS, Linux, Android, WASM. iOS is not assumed; integration and accessibility need testing. |
| Slint | Declarative, attractive responsive UI; desktop and mobile advertised | GPLv3 or royalty-free desktop/mobile/web with attribution requirements, or commercial terms; review release terms and custom rendering integration before adoption. |
| Iced | Message-driven UI, wgpu and software backend | MIT per upstream repository; advertised desktop and web; mobile not selected without test. |
| Direct wgpu | Maximum control for specialized visuals | MIT OR Apache-2.0; custom UI/accessibility/input complexity; keep for visualizer shader layer, not entire initial UI. |

Sources: https://github.com/emilk/egui ; https://github.com/emilk/egui/blob/main/crates/eframe/README.md ; https://slint.dev/faqs ; https://slint.dev/pricing ; https://www.slint.dev/legal/royalty-free/ ; https://github.com/iced-rs/iced ; https://github.com/gfx-rs/wgpu ; https://github.com/RustAudio/rodio . Verify exact selected dependency licenses and transitive notices with Cargo metadata after dependency resolution; no blanket release approval. Rodio/eframe pinned to prototype API versions specifically, not claimed latest. Final framework selection depends on profiling, mobile build and accessibility.

## Real test results on this environment

- Windows sandbox: Python 3.12.10, Git available, Visual Studio directory present; actual MSVC C++ SDK not confirmed.
- Rust/Cargo absent, GitHub DNS failed, cannot pull official repository or dependencies. No Rust compilation, unit tests, audio playback, visualizer or memory/CPU benchmark executed.
- Six original DiskLibraryTest cases passed (copy/restart, interrupted copy, metadata/remove, missing file, path safety, removable storage), 0.867 s.
- Two new Python exporter tests passed, 0.047 s; first run exposed Windows SQLite handle cleanup, fixed by explicit closing. Includes fixture checksum mismatch, absent file, unchanged database/audio bytes and refusal of WAL.
- Synthetic in-memory SQLite metadata select+JSON decode (30 iterations per size, no disk, no UI, no playback). This establishes a repeatable isolated Python baseline; not a full legacy app benchmark and not comparable to the Rust search benchmark directly.

| Rows | Median ms | p95 ms |
|---:|---:|---:|
| 100 | 0.251 | 0.304 |
| 250 | 0.556 | 0.901 |
| 1,000 | 2.397 | 3.033 |
| 5,000 | 11.459 | 20.239 |
| 10,000 | 23.983 | 38.448 |

Benchmark harness: tools/benchmark_legacy.py and core/examples/benchmark.rs (Rust harness **not run**). CPU/RAM/frame/startup targets remain unmeasured. Next: run core and desktop compilation on actual MSVC Rust toolchain, lock dependencies, generate known non-musical sine-wave fixture, profile 5.21.2 and native with matched real library snapshot, track p95 UI and frame timing, audio underruns, latency, RAM (private committed vs working set), and CPU definitions. Test endpoint recovery at low system volume; no unsafe volume jumps acceptable. No 6.0 release until feature parity, backup and rollback are established.
