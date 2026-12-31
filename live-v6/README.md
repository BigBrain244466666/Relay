# Relay 6.0.0-alpha.2.5 | Live native Halo experiment

Baseline: clean, exact working renderer-v6 Git commit 18024cbe2284ec3a0ef52dacafd184d0cf63ac59. Original renderer-v6, native-v6, migration-v6 and main are not modified. This ZIP is a source archive, not an executable.

## Build and launch

Extract to a new directory, not over the repo. From the extracted root:

    powershell -ExecutionPolicy Bypass -File .\Install-Live-Halo-Branch.ps1 -Repository "$HOME\Documents\GitHub\Relay" -Push

The installer refuses a dirty repo, wrong base commit, or existing live-halo-v6 branch. It creates the isolated branch and pushes it. GitHub Actions: Relay Live Halo alpha 2.5 (Windows). Download both artifacts:
- relay-live-halo-windows-alpha-2.5-test (main player, audio analysis helper, benchmark)
- relay-native-live-halo-alpha-2.5 (Rust GPU helper)

Extract both into the same folder; the three EXEs RelayLiveHalo625.exe, relay-rust-audio.exe, relay-halo-live.exe must be siblings. Run RelayLiveHalo625.exe, not the helper. The helper job is independent, so main app can still build/run if the experiment fails. Close other Relay versions; same loopback port 8765. Separate storage: %LOCALAPPDATA%\RelayLiveHaloAlpha, separate WebView profile and app identity. No legacy data copied/removed automatically. No changes to existing audio playback, features, library contracts, or updater protection.

## Live test

1. Play a local track, open Liquid Halo (not Classic or reduced motion), press Ctrl+Shift+F9.
2. Click Toggle live native Halo. A separate window opens. Wait for "Native Halo live ... browser Halo off." Main player artwork/background/controls remain active. Original Halo canvas is intentionally hidden and reduced to 1x1 only when a valid draw ACK is received.
3. Close diagnostics via Close / restore without changing mode; native mode continues. Keep both windows visible. Native HWND composition inside WebView2 is NOT implemented: safe DPI/z-order/transparency/input forwarding require actual Windows integration validation. Separate surface is a functional experiment, not visual parity. Shader uses original contour, angle interpolation, core width, pulse, base color and palette equations with continuous analytic glow rather than 12 mesh bands. Particles/CSS artwork overlays/full compositor effects are not implemented in separate window. Glow/OpenGL is used for shader; old 2.4 WGPU/Glow replay source preserved.
4. Close native window, pause, switch style, hide player, or Toggle live native Halo again. Original renderer should return; audio remains unaffected. A 1.5-second ACK timeout / 10-second startup deadline provide fallback; EOF or stale input also closes helper. Native mode is session-only, not enabled at startup.
5. Reopen Ctrl+Shift+F9 and click Export live transport report. Records submitted frames, last acknowledged sequence (not count), bridge-busy skips, overwritten Python queue slots, and observed ACK latency. ACK follows GL draw submission, NOT proven displayed frame or audio-to-photon latency.

## Combined A/B profiling

Run benchmark\Run-Halo-AB.cmd while only Alpha 2.5 runs. Choose the launcher PID, not Rust child. Existing Toolhelp benchmark includes all descendants including relay-halo-live.exe. It guides browser Halo / native Halo / browser repeat, 60 seconds each. Play same song section; keep background apps, window sizes, visual settings and power state fixed. Native window and main must remain visible. Repeat three times, reverse order manually if possible. Wait for steady status before sampling. No improvement claim until both CPU and usage of all processes compared. Use normal Run-Benchmark.cmd for original 5 phases. Existing standalone report format retained; original benchmark corrected local PS5.1 default used.

Process roles and optional WDDM GPU memory:
    powershell -ExecutionPolicy Bypass -File .\Measure-CombinedRoles.ps1 -RootPid 12345 -Seconds 60 -GpuCounters

Replace 12345 with launcher PID. Best-effort Windows GPU Process Memory Dedicated/Shared Usage counters; null means unavailable, not 0. Localized counter names/drivers may not expose them. Rows contain process IDs, per-adapter instance, private commit and CPU. Do not add GPU counter bytes to private commit or assume exclusive VRAM; shared/reported allocations can overlap and adapters may duplicate. Capture per-role samples separately from benchmark if overhead matters. No command lines exported.

Existing Start allocation profile button captures browser JS heap, canvas estimates and FFT/reverb. New fields record media buffered-range duration, Web Audio sample rate and theoretical stereo float32 PCM equivalent. The audio.buffered API measures available media time and is NOT decoded PCM allocation. Cannot measure internal Web Audio decoder/Chromium native memory directly. For controlled decoded-audio investigation compare same local short track and long track, normalization/reverb off/on, normal library vs Halo, browser vs native, and paused/stop after long playback; record process role GPU and memory. No changes to media playback or audio graph made.

## Alpha 2.4 evidence reviewed

Actual benchmark uploaded by Victor: idle 522.61 MiB/0.75% CPU, playback 613.09 MiB/4.66%, Halo 912.75 MiB/11.81%, paused 674.70 MiB/0.64%, switching 858.45 MiB/13.23%. Switching CPU coverage only 12/21 samples and playback 55/61. Halo WebView2 mean 816.4 MiB and 10.78% CPU. Separate profile: 1126 frame observations; 18 memory samples, 100 contours; median frame interval 16.6 ms, stage submission 0.3 ms, JS elapsed through stage 1.3 ms. Maximum JS heap used 7.18 MiB, max FFT 640 KiB, Halo arrays 4 KiB, impulse 191.25 KiB, canvas RGBA estimate 2.29 MiB. Different measurement phases; no direct decomposition of private memory. Video visually inspected: 2.4 replay has banded blue glow and moving contour. This motivated analytic shader rather than mesh stacking. WebGL already efficiently submits frames; moving it into another process may cost MORE. No Alpha 2.5 performance measurement yet.

## Transport and tests

- 192 radius/width pairs plus RGB/bass/pulse/high = 390 finite bounded f32 values plus sequence u32 (1564-byte little-endian packet). JS uses max ~30 updates/sec, at most one async bridge request outstanding. Python queue holds one waiting packet; Rust reader replaces a single latest slot; both drop obsolete work rather than queue indefinitely. Fixed-size reads avoid unbounded decoder memory. No raw audio or media paths sent, no network port. Helper path set by launcher to sibling only. ACK monotonic and bound to session, invalid frames rejected. App shutdown kills helper; EOF terminates native renderer. CSS/background effects and audio/FFT calculation remain in WebView2; only redundant Halo canvas drawing is skipped.
- All 44 original Node test scripts passed locally, original Alpha 2.4 profile mock and 800 contour comparisons passed.
- New Node tests verify browser until first ACK, one outstanding request, offload canvas release, fallback on stall/pause.
- 16 Python tests passed (12 existing + four wire, validation, bounded queue, actual child pipe and cleanup).
- Existing combined benchmark self-test: 12 checks passed on Windows including live process counters/child attribution. PowerShell syntax checked. CIM/GPU collection unverified in restricted shell. 
- Go and Cargo/Rustc unavailable in local environment. Rust tests, target shader compilation, binary build, real pywebview IPC, native visual fidelity, real fallback, GPU counter availability and Alpha 2.5 CPU/memory pending CI/user testing. Rust dependencies pinned to eframe/egui_glow 0.31.1, no generated new Cargo.lock because no Cargo locally. Linux/macOS native Halo not tested; Windows branch experiment only.
