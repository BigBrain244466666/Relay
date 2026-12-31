# Relay 6.0.0-alpha.2.1 - source-driven native presentation and timelines

## Provenance
The actual Windows checkout of BigBrain244466666/Relay was clean on native-v6 at e9d74384b7341a8c717e8ac0658bbe4cab27f43d (6.0.0 Alpha 2.0). Copied the native-v6 subtree and its CI workflow to a separate workspace. Both Cargo versions confirmed 6.0.0-alpha.2.0 before upgrading to 6.0.0-alpha.2.1. Original legacy archive/source confirmed release.json version 5.21.2. No writes to original repo, profile, or user songs.

## Original source migration
The recovered desktop/assets/index.html, style.css, app.js and icon.svg were inspected directly. The CSS contains many successive overrides; the latest 5.20/5.21.2 rules were prioritized, not the initial green mobile theme. desktop/assets/source-reference.json records source SHA256 hashes and extracted values; original brand icon and seven inline button SVGs are retained as reference assets. Native code uses no webview, browser or JS engine.

| Legacy source | Native translation |
| --- | --- |
| 5.11 :root background #101319, panel #1c232e, text #edf1f7, muted #aab8c8; 5.6.2 accent-rgb 156,239,206 | legacy_ui.rs palette and egui visual styles |
| 5.20 light overrides (text #132837, panel #f7fbff) | light palette, tint and selection |
| Desktop glass-face, pane rgba(19,28,40,.94), sheen, ice edge | native colored mesh and rounded surface, no actual backdrop blur |
| 5.21.2 minimum-width 850px, nav radius 22px, 44px tabs, 94px row intrinsic reference | responsive navigation, rounded tabs, virtual rows; native spacing differs |
| 5.20 brandmark 36px using icon.svg | five exact vertical lines and ring painted natively |
| tabLocal, queueOpen, tabFavorites, settingsOpen SVG | native vector geometry (curves approximated) |
| .track, .cover, .track-info, .track-actions; fallback disc CSS | 52px thumbnails, title/artist/album, play/favorite/menu; generated disc fallback; 96-entry 64px bounded thumbnail cache, worker only requests visible rows |
| .player, .player-top, .now, .transport, .progress | cover + artist/title, round play, previous/next/stop, shuffle/repeat, +/-30 sec, timeline, volume, queue |
| nowArt / visualDialog / visualClose | click cover to open dedicated Now Playing view; Back to library; current RMS halo remains (not Liquid Halo frequency algorithm) |
| setTab / updatePlayer | native view switching and player state; existing Rust transport/session logic retained |

The source is an incremental port of the local player interface, not complete visual/functional parity. Not ported: online Discover/downloads, sync, profile/history/stats, DSP, speed/pitch controls, lyrics, Studio, original full frequency visualizer, window chrome, precise CSS animations and browser effects. The optional Alpha 2.0 right preview and native import controls remain; hide preview to compare the legacy two-column layout. Fonts currently egui defaults rather than original Segoe UI Variable. Artwork is center-cropped but native cover corners and full visualizer differ. No screenshots of a compiled Alpha 2.1 were possible because Rust/Cargo are not installed; no pixel-level visual comparison claimed. Compare after CI using identical 1280x800 window dimensions, dark and light, same local tracks, then 850/849px breakpoint and Now Playing. Source token tests are not visual evidence.

## Duration and seeking
Root cause: native Rodio decoder path previously returned immediately with Decoder::total_duration(), which may be None; streaming path queried FFprobe. Now native duration uses a known duration, nonzero native decoder duration, read-only Lofty container properties, then bounded FFprobe as fallback. No full PCM conversion and no blocking of UI thread. Unavailable metadata remains honestly unavailable if tool missing or unsupported. Seek attempts native sink seek first, then reopens via bounded FFmpeg streaming if unsupported, preserving paused state and output stream reuse, including seek to zero. Duration/seek fallback requires existing optional codecs; this was not hardware-tested. On-the-fly probing is not cached in SQLite in this iteration. Probe timings now recorded on native openings as well. Existing SQLite schema untouched.

## Alpha 2.0 baseline (all four uploads, read through Library)
Values are mean MiB and CPU normalized across eight logical processors unless specified. Private commit and working set are different; working set trimming makes it misleading to infer lower overall memory simply from WGPU resident size.

| Metric | Glow standard | WGPU standard | Glow stress | WGPU stress |
| --- | ---: | ---: | ---: | ---: |
| First UI update ms | 222 | 534 | 222 | 534 |
| Initial engine open ms | 355.84 | 111.90 | n/a | n/a |
| Initial output setup ms | 351.19 | 107.40 | n/a | n/a |
| First PCM pull ms | 370.016 | 116.742 | n/a | n/a |
| Completed switches | 10 | 10 | 100 | 100 |
| Reused output | 10 | 10 | 99 | 99 |
| Prefetch hits | 0 | 0 | 94 | 94 |
| Completed seeks | n/a | n/a | 20 | 20 |
| Software starvation frames | 0 | 0 | 0 | 0 |
| Dropped events | 0 | 0 | 0 | 0 |
| Idle private commit | 120.99 | 277.35 | n/a | n/a |
| Halo private commit | 123.29 | 277.79 | n/a | n/a |
| Halo CPU % | 5.54 | 2.74 | n/a | n/a |
| Halo UI work p95 ms | .436 | .459 | n/a | n/a |
| Switch private commit | 122.90 | 278.07 | 124.19 | 278.50 |
| Switch child private commit | 0 | 0 | 17.69 | 17.88 |
| Seek child private commit | n/a | n/a | 22.37 | 20.10 |
| Switch CPU % | 2.51 | 1.29 | 4.00 | 2.26 |

Reports: benchmark-1798686561704-22440.json (Glow standard), benchmark-1798686731584-22440.json (Glow stress), benchmark-1798686961209-27508.json (WGPU standard), benchmark-1798687046295-27508.json (WGPU stress).
220 switches and 40 seeks completed; all runs completed, zero exported dropped events. Glow remains memory-first; WGPU private commit ~2.3x Glow but lower sampled halo CPU in these runs. Cold audio setup varied between renderers; causality not established. Standard switch open means 4.75/2.99 ms (Glow/WGPU), PCM pull means 7.12/5.33 ms. Child measurements are sampled and omit short-lived processes. Hardware underruns not exposed. No 2.1 performance measurements yet.

## Verified tests (Windows FFmpeg 9.1, Python 3.12)
- 6 existing Python tests passed in 36.256s: legacy migration, SQLite session schema, FFmpeg compatibility, two-hour WebM/Opus streaming, 100 repeated decoder starts / 20 seeks. 100 start/read/kill median/max 63.87/185.99 ms; 20 seek/read/kill 63.13/121.4 ms. Two-hour generated fixture 7200.008 s and 3,285,151 compressed bytes. These are device-free contracts.
- 2 new Python tests passed in 2.314s: source token/asset integrity and generated silence in MP3, M4A, FLAC, Ogg Vorbis, WAV and WebM/Opus, duration within 0.4 seconds of 3s and PCM extraction after seeking to 0/1.5s; original bytes unchanged.
- Rust regression added: generated five native format fixtures, prepare duration and forced decoder seek. Existing Rust tests retained. Not executed locally; Cargo/Rust not available.
- Package verifies strict UTF-8, manifests, CRC and exact member bytes; native workflow invokes new Python regression as well as Rust tests/release and uploads alpha-2.1 artifact.
- No executable or visual comparison was verified. No claim of complete 5.21.2 feature parity.

## Recommended run
On native-v6, extract overlay at repo root, commit/push, run Relay native alpha (Windows). Download relay-native-windows-alpha-2.1-test after successful CI. Launch Glow. Test ordinary MP3/M4A/FLAC/WAV plus mislabeled Opus files, timeline duration and seek to 0/middle/end while paused and playing. Compare with original 5.21.2 local view at same window dimensions, same theme/track; screenshot both. Run standard and stress benchmarks in Glow and WGPU after leaving visual page, and export diagnostics if duration fails. Existing FFmpeg installation reused. Preserve Alpha 2.0 fallback and legacy release until CI and runtime are confirmed.
