# Relay 6.0.0-alpha.2.6 | Optimized Halo experiment

Exact baseline: clean live-halo-v6 at 29f4585384876918d64853f393c9578a23ba6bcd. The full original checkout is included. No changes to the actual repository, installed applications or existing user data. New branch optimized-halo-v6; separate %LOCALAPPDATA%\RelayOptimizedHaloAlpha profile and music directory. The original 5.21.2 release metadata and UI remain intact by design; the experiment build is identified by its executable and diagnostics. No automatic user library migration.

## Install
Extract this ZIP to a new directory. In PowerShell opened in the extracted root:

    powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Install-Optimized-Halo-Branch.ps1 -Repository "$HOME\Documents\GitHub\Relay" -Push

It refuses an already-existing branch, dirty repo, or unexpected 2.5 base commit. It creates a separate branch, commits and optionally pushes. GitHub Actions: Relay Optimized Halo alpha 2.6 (Windows).
Download BOTH artifacts:
- relay-optimized-windows-alpha-2.6-test
- relay-native-optimized-halo-alpha-2.6

Extract into ONE folder: RelayOptimized626.exe, relay-rust-audio.exe and relay-halo-live.exe must be siblings. Run RelayOptimized626.exe. Close all other Relay versions first (same localhost:8765). Main build and native helper build are separate jobs. This package contains source, not precompiled executables.

## Independently recomputed A/B/A evidence
Source: relay-benchmark-20261231-015907-abde2bda.json. Raw completed samples, not headline summary. 61 memory samples and 60 CPU deltas complete per phase; Rust helper present for all 61 native observations. CPU is machine-normalized; memory is private commit, not physical RAM.

|Phase|Mean private MiB|Mean CPU %|Peak private MiB|
|---|---:|---:|---:|
|Browser|1058.82|12.73|1192.79|
|Native|1053.79|17.94|1321.82|
|Browser repeat|1037.36|11.63|1234.03|

Native compared to the mean of surrounding browser phases: +0.54% private memory, +47.3% relative CPU (+5.76 percentage points). WebView2 private memory: 953.94 / 828.05 / 932.78 MiB; Python CPU: 1.16 / 3.47 / 0.96%; Rust native helper 119.88 MiB and 3.24% CPU in native phase. These observations motivate isolation of transport; correlation does not prove the extra cost was entirely Python or GPU. No GPU counter measurements in the supplied report.

## Changes and design rationale
- Original Alpha 2.5 pipe and browser fallback remain. Native separate surface uses the same original shader. Browser Halo is disposed, hidden and reduced to 1x1 only after first acknowledged native draw; this was already present in 2.5. CSS/ambient canvas, FFT, normalization and contour still ran in 2.5.
- Direct contour mode: authenticated ephemeral loopback WebSocket from WebView2 to Rust, no Python per-frame serialization or queue. 1564-byte little-endian contour packets. Direct spectrum mode: 2088-byte packets containing 512 Float32 bins and nine parameters; Rust performs the original dominant filter and radius/width contour math; JS skips the redundant filter after first ACK. One outstanding frame, no queued backlog, bounded WebSocket read/write sizes; a one-slot Rust mailbox feeds the renderer. Python only starts/stops process and hands over randomly generated token and port. Listener 127.0.0.1 only, strict localhost:8765 origin and token, one connection; invalid or stalled data returns to browser fallback. No raw music, file names or paths transmitted.
- True cross-process OS shared-memory mapping is NOT implemented. Normal WebView JS cannot map arbitrary Win32 mappings; CoreWebView2SharedBuffer through a native host would require changing and validating the Python/pywebview host bridge. Direct binary route is the incremental alternative, not zero-copy. No exposure of local music files. Socket runtime and local security behavior have not been independently tested on an actual WebView2 session.
- Quiet browser effects is a separate opt-in toggle: disables ambient canvas and CSS beat transforms while native acknowledged; shrinks ambient canvas backing, clears cached gradients, resets pulse CSS. This deliberately changes ambient visual effects; OFF preserves original effects. Browser fallback restores them. The separate native surface is still not integrated into the main window; HWND/WebView2 composition, transparency, input, DPI, clipping and z-order require Windows integration validation, so no speculative embedding.
- Audio media element, Web Audio FFT and dynamic normalization remain in browser. Native audio helper is unchanged. Browser decoded-audio allocation cannot be inferred from buffered range: studio PCM and reverb are separate. Existing Alpha 2.4 allocation profile remains available (contour capture is skipped during acknowledged Rust spectrum mode). No browser audio graph or playback behavior changed. Existing artwork, metadata, playlists, settings and APIs preserved. GPU shader and renderer GPU resources are unchanged; no claimed reduction in native GPU allocation. Idle repaint period 250ms instead of 100ms, direct draw-trigger repaint remains.
- Transport report: mode, final quiet setting, ACK interval and round trip, Rust decode/contour CPU time and GL CPU submission microseconds for direct modes, busy skips, queue drops, last sequence and PID. Bounded arrays (12000 frames). ACK follows GL submission, not GPU completion or actual display. No audio-to-photon claim. GPU counters best-effort, no cross-engine sum. Combined benchmark optional GPU sampling may introduce extra overhead; run pure CPU/memory and GPU runs separately.

## Testing on your PC
1. Import a test copy of music into this separate profile. Play local audio and open Liquid Halo; no reduced motion. Open Ctrl+Shift+F9. Default browser should work as before.
2. Toggle live native Halo (pipe). Wait for valid live status. Close diagnostics; keep windows visible. Compare against your 2.5. Stop by clicking any native button once while active, or close native helper.
3. Native binary contour. Wait for ACK. Then stop and select Native binary spectrum / Rust contour. Keep quiet OFF initially. Compare motion and color to original. Test pause, minimize, close helper, switch style, seek and rapidly switch songs. Browser must restore if native fails. To isolate quiet effects, enable them only for separate phase. The original UI controls remain in the main player.
4. Start benchmark\Run-Pipeline-AB.cmd and choose main launcher PID. Six guided 60-second phases: browser, pipe, binary JS contour, binary Rust contour, Rust contour quiet, browser repeat. Replay exactly the same 60s section, same dimensions/quality/volume, background tasks and power setting. Export live transport report for every native phase BEFORE stopping. Use Run-Pipeline-GPU.cmd for optional per-process engine utilization and GPU memory. Counters may be unavailable (null). Run again with reversed order manually if possible.
5. Upload JSON reports and note visual parity/fallback. Report mode that failed and whether browser recovered. Compare reports with Compare-Reports.cmd (same phase IDs only). No performance improvement claimed until measured.

## Verification
- 44 legacy JS regression scripts, Alpha 2.4 renderer mock/800 exact Float32 filter comparisons, Alpha 2.5 live mock and Alpha 2.6 direct mock all passed locally.
- 17 Python unittest cases passed (includes actual child pipe, startup handshake via simulated helper, no Python writer in direct mode, original library and audio adapter tests).
- 12 Windows PowerShell process-tree self-checks passed (includes actual private commit and child attribution); parser checked optimized scripts. Optional GPU counters and real interactive benchmark not validated locally.
- 40 deterministic JavaScript reference cases, 192 radius/width pairs each; fixture generation and consistency checked. Rust parity test compares 15,360 output elements at absolute tolerance 1e-5. Rust test and compilation NOT run locally (Cargo/Rust/Go unavailable); CI builds actual helper and original app, but not executed here. Socket authentication unit tests also await CI. New Rust dependency tungstenite pinned to 0.24.0; Cargo.lock not generated locally. Real WebView2 socket connection, visuals, shader execution, GPU diagnostics, defallback and full performance unverified. No performance claim or executable provided.
