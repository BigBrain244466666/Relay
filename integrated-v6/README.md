# Relay 6.0.0-alpha.2.7 | Integrated analysis and native Halo experiments

Exact clean Alpha 2.6 baseline: optimized-halo-v6 commit 2a2c64633f020cf6b2775dc4dfd723fc51e15862. The original 2.6 native helper source, renderer, workflow, assets, Go/Python APIs, playback, library and previous branches remain present. New branch integrated-halo-v6; separate %LOCALAPPDATA%\RelayIntegratedHaloAlpha music and WebView2 profile. No installed app, existing repo or user data modified. Original frontend release metadata stays 5.21.2 to preserve the existing UI/updater behavior; experiment identified by its executable and diagnostics.

## Installation

Extract into a NEW directory. From the extracted root:
    powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Install-Integrated-Halo-Branch.ps1 -Repository "$HOME\Documents\GitHub\Relay" -Push

Installer refuses dirty repo, existing integrated-halo-v6, or incorrect exact base SHA. It creates the isolated branch, copies only deliberate changes, commits, optionally pushes. CI workflow Relay Integrated Halo alpha 2.7 (Windows). Download BOTH artifacts:
- relay-integrated-windows-alpha-2.7-test
- relay-native-integrated-halo-alpha-2.7

Extract into ONE folder, retaining RelayIntegrated627.exe, relay-rust-audio.exe and relay-halo-live.exe as siblings. Run the main EXE. Close all other Relay versions first (shared localhost:8765). Import copies of test songs into separate profile. To use Alpha 2.6 unchanged, run the previously built Alpha 2.6 package; do not combine helper versions when testing new modes. Main and native helper CI jobs independent. No EXE in this source archive.

## Independent verification of supplied report

Local downloaded copy relay-benchmark-20261231-023302-5e2906a6.json size 5,369,852 bytes matches Library attachment metadata; SHA256 d79b64c28624a27831e9bb77ad8dcb0b56fee5772ebce1a02909117ec924039d. Recomputed from raw completed memory and CPU observations (not partial totals or precomputed headlines). 61 sampled records in each phase.

|Mode|Mean private MiB|Mean machine CPU %|Peak private MiB|Complete memory/CPU|
|---|---:|---:|---:|---:|
|Browser|947.74|14.10|1134.58|61/56|
|Pipe|937.47|20.11|1218.11|60/59|
|Direct contour|999.83|16.50|1246.66|61/60|
|Rust contour|1075.53|17.38|1318.99|61/60|
|Rust quiet|741.19|11.64|997.82|61/60|
|Browser repeat|1090.47|14.10|1163.47|61/60|

Native present in all 61 samples in each native phase; absent in browser phases. Quiet relative to surrounding browser-phase means: approximately 27.3% less private commit and 17.5% less machine CPU. Cross-run and sequential phase effects cannot be excluded; GPU disabled. User reported no noticeable missing effects or stutter. Do not claim exact visual equivalence or new performance gains. The original benchmark summary included partial samples; small differences from previously reported headline values arise from filtering incomplete records here.

## New independently testable options (Ctrl+Shift+F9)

- **Integrated Rust contour (original surface):** headless Rust helper returns 192 radius/width pairs from normalized spectra, drawn by the original in-window Canvas2D or WebGL renderer, preserving cover/artwork, layout, overlays, controls, themes and browser compositing. No native window or native GL context in this mode. Valid response is used for up to 120ms; fallback uses original JS contour and filter when stale, invalid, or helper stops. Important: this is integrated Rust *analysis*, not a true embedded native GPU surface. Browser still draws Halo in this mode, so it may use MORE WebView2 resources than the separate quiet mode.
- **Native FFT (next session):** in Rust spectrum or integrated mode, opt-in 2048-sample mono time-domain snapshot from existing analyser; 8204-byte bounded authenticated loopback packet. Rust radix-2 FFT with Blackman window, normalization, smoothing .06, finite floor -160 dB. Returns 1024 decibel bins, request ID and compute time. Browser time-aligns returned spectrum and retains existing section normalization, dynamic motion and audio output graph. One FFT request plus one contour/render frame outstanding max. Browser spectrum used at startup, stale response, unsupported FFT configuration or timeout. Seek/reset invalidates stale results. No PCM written to disk, sent outside loopback, or stored beyond bounded buffers. Snapshot delivery and WebAudio analyser algorithm can differ in practice (sample cadence/smoothing/clock), so parity is not claimed.
- **FFT parity probe (next session):** optional shadow Web Audio spectrum at time of PCM capture; per-frame RMSE and max dB difference over bins above -100 dB, measurement overhead, not sample-identical proof; leave OFF for performance runs. Use only with native FFT ON.
- **Native lights (next session):** separate window only, opt-in analytical three-region lighting plus deterministic sparse particles in the existing fragment shader; no additional render target or texture. Not a pixel-exact reconstruction of the original full-window ambient lights: only covers native surface. Leave OFF to reproduce 2.6's accepted quiet visuals. In integrated mode original browser effects available.
- **60 Hz target (next session):** raises direct send cap from ~31Hz to ~62Hz, constrained by browser frame scheduling, ACK and driver. Not a verified 60 FPS. Disable for baseline. Pipe still uses its original cadence.
- **Trim stale FFT history:** opt-in, frees timed spectrum slots older than .85s during acknowledged quiet sessions, preserving 500ms user sync-offset allowance plus .35s margin. Bounded 128-slot history retained otherwise; likely small JS heap reduction, not Chromium decoder/VRAM release.
- **Quiet browser effects:** previous 2.6 toggle remains; separate GPU native mode continues to hide/release original Halo only after draw ACK, and quiet drops ambient canvas/CSS effects. Integrated mode never hides its original canvas; quiet optional still disables ambient effect, not the original Halo. Pause, hide, incompatible style, stale ACK, invalid packet or close reverts to browser.
- Native separate renderer optimizes ACK wait from 2ms polling to condition-variable notification following GL submission; idle watchdog repaint interval 500ms. Original shader retained when extra lights off. No claims of GPU execution reduction until measured.

## Native surface feasibility
The DOM canvas is a transparent composited layer behind artwork and above background; an opaque child HWND would obscure album art (and potentially other WebView controls), create focus, clipping, DPI and z-order risks. A native DirectComposition shared texture/WebView2 composition bridge requires a native host change, device and lifecycle interoperability, and actual Windows desktop validation. Not implemented; no speculative HWND reparenting. The headless integrated CPU analysis route keeps the complete original UI rather than falsely claiming embedded native GPU. Actual audio decoding, playback, effects and adaptive beat/section tracking still use existing browser/legacy paths; only the optional frequency transformation moves to Rust. No native audio engine transplant. Chromium internal decoded-audio/GPU allocation controls unavailable from browser JS; previous allocation diagnostics preserved. No forced GC.

## Testing and benchmarks

1. Play same local track, open Liquid Halo, Ctrl+Shift+F9. Browser default remains original. Toggle quiet ON, choose Native binary spectrum / Rust contour (all new flags OFF). Test 2.6-like behavior and fallback. To stop any mode, click a native button again or pause/close. New FFT/lights/60Hz flags apply next session only. Quiet/trim apply immediately. Export transport report before stopping each mode.
2. Toggle native FFT ON and restart native spectrum. Keep quiet ON; compare sync, beat shape and responsiveness. Enable FFT parity probe for a separate short diagnostic, not resource benchmarking. Verify pause, seeks, track switch; old path should resume if helper stops. Export report.
3. Stop session, try Integrated Rust contour (original surface) with quiet OFF. Should show full original Relay visual including artwork, no separate window. Native FFT optional. Native lights ignored in integrated mode. Compare visually; stop and check original fallback.
4. Run benchmark\Run-Integrated-AB.cmd. Choose launcher root PID. Eight 60-second phases guide browser, original Rust quiet, trim, FFT, fast, native lights, integrated and repeat browser. Reset specified toggles and use identical section, volume, window sizes, power state and background load. For separate native mode keep both windows visible; integrated only has original window. Repeat runs and optionally reverse order manually. Use benchmark\Run-Integrated-GPU.cmd for GPU counters (same phases; optional GPU collection overhead). Benchmark includes entire observed process tree, private commit, WS, CPU and per-process breakdown; WDDM GPU engine %/memory counters best-effort, null means unavailable, not zero. No cross-engine utilization summation. Export transport reports per phase separately; 12000-sample caps. ACK interval/round trip, FFT compute, FFT shadow comparison, browser frame interval, browser stage submission and GL CPU submission. Integrated reply is contour completion, not GPU draw, and GL-submit field zero in that mode. Stage timings include transport send overhead; GL submit NOT GPU execution or display/audio-to-photon latency. Browser stage and native frame timing distinguishable.
5. Report failures/fallback, visuals, integrated UI, seek sync and measured performance before promoting defaults.

## Validation status
- 44 existing JS regression scripts passed, renderer mock and 800 exact legacy filter comparisons passed; 40 JS reference cases verified.
- Alpha 2.5 and 2.6 transport mocks passed; new integrated mock passed wire bounds, zero Python frames, FFT reply/parity metrics, epoch reset, stale timeout, original canvas visibility and fallback.
- 17 existing Python tests passed; 12 Windows PowerShell benchmark checks passed including real child attribution and private commit/CPU. Optimized benchmark PowerShell parser passed. Installer syntax checked, end-to-end install not executed on real repo.
- New Rust DFT comparison covers silence, DC, exact-bin sine, impulse, off-bin sine across 14 bins x 5 signals; smoothing and malformed packet tests; actual authenticated headless WebSocket loopback FFT and contour test added to CI. Rust contour reference comparisons retained. **Cargo, Rustc, Go unavailable locally; actual Rust/Go compilation, Rust numerical/socket tests, shader execution, native FFT/browser parity, integrated live visuals, GPU utilization and performance remain unverified pending CI and PC tests.** No generated Cargo.lock locally. No performance improvement has been measured for Alpha 2.7. No claim of 600 MiB or 8% achieved.
