# Relay 6.0.0 Alpha 3.0 — major native backend experiment

**Source candidate; not a compiled or hardware-validated release.** Exact base: audio-halo-v6 commit 0e41e579b139702e7de691a3495aa2ad5b8f2fce. Separate major-v6 branch; RelayMajorAlpha and RelayMajorAlphaBenchmark storage. No existing user storage migration or deletion.

## Install and test
Extract the source ZIP to a fresh folder. From PowerShell in that folder:
    powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Install-Major-Branch.ps1 -Repository "$HOME\Documents\GitHub\Relay" -Push
The installer refuses a dirty tree, existing major-v6 branch or unexpected base commit. CI workflow: Relay Major Native alpha 3.0 (Windows). Wait for a successful build, download relay-alpha-3.0-complete-windows, extract separately. Exit previous Relay before launching RelayAuto630.exe.
1. Test-Native-Audio.cmd: quiet generated WAV, real device, verifies open, duration, pause/resume, seek, spectrum, DSP commands and reuse. JSON in benchmark/reports.
2. Run-Native-Comparison.cmd: automated browser/native-audio/browser repeat on identical synthetic fixture and seek, separate profile. Native FFT status and process identity are recorded; native FFT freshness is required. No personal tracks used. 
3. Optional Run-Automatic-Benchmark.cmd retains the original eight renderer phases. Native audio is not enabled in that suite.
4. Normal UI: saved/indexed track > Now Playing > Track options > Try native audio (experimental). Browser audio pauses first. Use native experimental controls, or Return to normal playback. Legacy browser path remains default. Do not use experimental native mode for feature-critical playback.

## Alpha 2.9 measured evidence
Independently parsed full JSON (SHA256 43ff396e2d743bc8e5cd23548ae1d2d826695e173bbd4566311ae202997277c6). See audit-2.9.json. All eight phases completed with 58–60 CPU, 60–61 memory and 24–28 GPU observations. Same synthetic fixture across phases.

| Phase | CPU % | Private commit MiB |
| --- | ---: | ---: |
| Browser | 7.399 | 474.650 |
| Native quiet | 6.538 | 540.568 |
| Trim | 6.756 | 540.829 |
| FFT | 8.303 | 551.616 |
| FFT fast | 7.808 | 545.108 |
| Native lights | 7.750 | 544.172 |
| Integrated | 8.069 | 494.401 |
| Browser repeat | 5.848 | 452.248 |

Browser average 6.624% / 463.449 MiB vs Alpha 2.8 6.278% / 473.29 MiB. Variation between browser repetitions is material. These reports measure renderer modes, not native audio. Alpha 2.9 hardware smoke passed for an 8-second generated file: advancing playback, pause, seek to 4s, zero reported starvation and no reported errors. No Alpha 3.0 performance values are claimed.

## Migration inventory

- Existing Rust streaming decoder, bounded FFmpeg PCM producer, cancellation, corrected duration detection, seek and output-device reuse retained. Session adds persistent paused open, prefetch, next local track and settings commands. Native helper is catalog-only, bounded pipe responses, heartbeat timeout, explicit stop before browser fallback. Original authenticated benchmark socket protocol retained.
- Native DSP: simple two-band EQ (bass/treble shelving approximation), gain, stereo mid-side width, bounded feedback echo/reverb and hard sample limiter. Rodio speed changes pitch; not pitch-preserving time stretch. This is not a numerical recreation of all legacy DSP. Native crossfade, pitch correction, limiter lookahead/true peak, full EQ and full queue/stats/lyrics parity are NOT implemented; use original browser path for these.
- Bounded post-DSP mono PCM atomic ring (8192 samples), 2048-sample window, reusable FFT and cached spectrum. Position and estimated window midpoint tied to native player position. Original Halo visualTick receives the native spectrum, no duplicate browser audio in native playback. Source-domain FFT timestamp is an estimate, not hardware playback time; speed changes, device latency and actual visible sync are unverified. This experimental path uses the original browser Halo rendering, not simultaneous native GPU Halo.
- Rust SQLite metadata cache (2048 rows), file-size/mtime invalidation, title/artist/album/duration query. Separate native metadata DB in isolated profile; authoritative library, playlists, favorites, artwork and legacy API remain on existing backend. Full SQLite library migration is NOT implemented. Existing frontend and feature paths remain; no full visual parity test.
- Native comparison runner records a separate native playback phase; existing eight-phase behavior remains available. CI includes Go, Rust core/audio/GPU helper, regression checks and release artifact packaging. Existing legacy branch unchanged.

## Verification on development host

- All 44 legacy JS suites, renderer/live/direct/integrated tests, numerical contour reference and UI/native fallback mock, automatic benchmark mock (including new phase) passed.
- Python suites: 25 baseline/current tests passed, plus a new passing persistent subprocess test with 1000 mock opens and 500 mock seeks on one PID; controls, failure, invalid-input, disconnect and process cleanup passed. 1000 Python TCP and 1000 PowerShell/C# exchange tests plus failure injection passed. These are IPC tests, not actual track switches.
- PowerShell: 28 process-tree/reliability tests and installer/smoke/benchmark parser checks passed. Changed text validated UTF-8. 
- Actual FFmpeg device-free tests: 3 passed (100 start/read/cancel, 20 seek/read/cancel, compatibility across formats, 7200.008s generated WebM bounded reads and cancellation). No full two-hour wall-clock playback or new Rust binary was tested.
- Added Rust tests for 1000 WAV decoder opens/500 seeks, DSP neutrality/width/clipping/reverb/reset, bounded tap, FFT independent DFT parity and cache bounds/invalidation. These tests are **not run locally**: cargo/rustc and Go unavailable. CI must compile and test them. Not hardware track switching or device loss testing.
- Not verified: newly compiled Rust/Go executable, actual DSP audio quality/parity, device loss and recovery, native playback/render sync and visual fidelity, long-running native memory growth, full 1000 real track switches/500 real seeks, native crossfade/pitch correction, and new comparative performance. No unmeasured improvement claimed. Report the first CI failure verbatim if one occurs.
