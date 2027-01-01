# Relay Alpha 2.9: opt-in native audio experiment

Exact base: perf-halo-v6 commit 2982de116f82a79346a7ab2290a73bc1ce0bf3cf. This is a source candidate, not a verified new binary. Separate audio-halo-v6 branch and RelayNativeAudioAlpha / RelayNativeAudioAlphaBenchmark storage. No prior library/profile migration or deletion.

## Install

Extract ZIP into a fresh folder, then open PowerShell there:

    powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Install-Audio-Halo-Branch.ps1 -Repository "$HOME\Documents\GitHub\Relay" -Push

Wait for **Relay Native Audio alpha 2.9 (Windows)**, download **relay-alpha-2.9-complete-windows**. Extract into a fresh folder, quit older Relay from tray. Run RelayAuto629.exe for normal mode. Tests:
1. Double-click Test-Native-Audio.cmd: generated quiet 8-second local WAV, paused open, duration, advancing playback, pause, seek and stop. Exports JSON under benchmark/reports. Requires real output device and the newly compiled helper. No user files are read. Run when willing to hear a quiet test tone.
2. Run-Automatic-Benchmark.cmd: identical original eight renderer phases / fixed fixture, no native playback experiment enabled, preserves comparability. JSON+TXT under benchmark/reports. This benchmark measures standard WebAudio mode, not experimental native output.
3. Optional manual native integration: play a saved or indexed local track, open Now Playing > Track options > Try native audio (experimental). Read warning, accept, try play/pause/seek, then Return to normal playback. Try WebM/Opus with FFmpeg/FFprobe installed; normal playback fallback if native cannot open. Native output does not yet drive timed lyrics, playback stats, queue advancement or live Halo.

## Audit: independently parsed actual Alpha 2.8 full JSON and TXT

See audit-2.8.json (source report SHA256 d47e35a317fde032f00495e5eeabe12a03ba3382f5ca19d31a1f6ccd113bcf6d). Eight completed phases, 58-60 CPU, 60-61 memory samples, identical synthetic fixture to 2.7.4. 22-24 valid GPU observations per phase; frame p95 16.9-17 ms. Browser mean CPU 6.278%, private commit 473.29 MiB vs 2.7.4 6.42% / 467.35 MiB. WebView2 mean 377.89 MiB (~80%), CPU 5.42% (~86%). Browser quiet native helper remains higher overall private commit, integrated mode higher CPU. No convincing global improvement beyond variation from 2.8.

| Phase | CPU % | Private MiB |
| --- | ---: | ---: |
| Browser | 6.206 | 467.229 |
| Rust quiet | 6.627 | 540.068 |
| Trim | 6.992 | 544.045 |
| FFT | 8.205 | 550.035 |
| FFT fast | 7.612 | 546.075 |
| Native lights | 6.974 | 544.196 |
| Integrated | 8.720 | 490.877 |
| Browser repeat | 6.350 | 479.350 |

## Incremental native output

- Recovered actual Alpha 1.4 source locally and checked it against the more recent corrected native engine in migration-v6/audio (already present in 2.8, copied from corrected Alpha 2.1). Retain corrected duration/decoder handling, bounded FFmpeg PCM queue, seek, output stream reuse, cancellation, existing prefetch API; do not revert to older 1.4 source. streaming.rs unchanged from 2.8. New paused open and explicit resume commands, plus local stdin/stdout session wrapper. No full decoded PCM file or buffer; producer bounds inherited. Existing track-level Rust analysis unchanged.
- Native session starts paused at the position of a local indexed/saved track (nonzero offset may require FFmpeg); browser audio paused and existing crossfade/studio stopped. Explicit play/pause/seek/volume. Parent reads bounded JSON replies, closes pipes on error/exit, helper expires after 8s without commands. No remote URL/path or arbitrary command accepted from UI; only exact validated catalogue ID. Helper launched by desktop bridge only, not HTTP APIs. Explicit stop before browser resume, fallback to browser on failure. Volume constrained to 0.2 (linear sink gain, not a guarantee of safe SPL), native mode is an experiment; route and power change stop hooks, no claim of device protection parity.
- Native mode releases unused visual canvas, FFT history and native renderer session while browser is paused. Normal mode retains 2.8 optimizations and hidden-surface lifecycle. No reimplementation of full EQ, limiter, normalization, reverb, rate/pitch, crossfade, fades, audio routes, auto queue, timed lyrics, listening stats or Halo sync on native output. Normal WebAudio remains default and full feature path. Native experimental mode is not included in eight-phase measurements. No claimed RAM reduction or playback latency.
- Audio backend services and existing Python/Go remain otherwise intact. Native FFT/renderer modes and original auto socket server/client remain intact. Fresh compilation necessary.

## Local verification
- 25 Python tests (5 new subprocess tests: controls, invalid action/values, disconnect, replacement cleanup, injected failure recovery; mock executable, not audio engine); actual 1000 Python TCP and 1000 PowerShell/C# IPC exchanges plus fault injection.
- Original 44 JS scripts: one static power-wake assertion initially failed because the new play guard came before power protection; moved guard after power check and verified power/headphone tests. Renderer, live, direct, integrated, automatic, deterministic reference, math parity (800 contours/1280 spectrum steps) and new native UI mock (pause before start, return after stop, start-failure fallback).
- 28 PowerShell process-tree/reliability tests; source syntax and installer/native smoke PowerShell parse verified. CI runs existing Rust audio format/duration/seek/long WebM tests, new device-free native session missing-file error test, renderer tests, Go build and complete packaging. No Go/Cargo toolchain available locally. Actual new executable, audio hardware output, native seek/long playback/audio synchronization, DSP parity, resource usage, UI appearance and full benchmark execution are unverified. Run both test launchers after CI, report failures.
