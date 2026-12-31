# Relay 6.0.0 Alpha 2.8 - browser performance experiment

Exact baseline: clean socket-halo-v6 commit 010f1a1672dbc17f9c80db95f8bd3212e8f64f19. The original UI, CSS, artwork, playback pipeline, all native renderer modes, FFTs, and authenticated benchmark socket server are retained. New normal storage: RelayPerfHaloAlpha; isolated benchmark storage: RelayPerfHaloAlphaBenchmark/runs/<GUID>. No previous data is migrated, altered or deleted.

## Install and test

Extract the source ZIP to a fresh folder. Open PowerShell in that folder:

    powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Install-Perf-Halo-Branch.ps1 -Repository "$HOME\Documents\GitHub\Relay" -Push

The installer checks the exact socket-halo-v6 commit and clean checkout, creates perf-halo-v6, and refuses to overwrite an existing branch. The workflow is **Relay Performance alpha 2.8 (Windows)**. After both jobs succeed, download and extract **relay-alpha-2.8-complete-windows**. Quit other Relay instances from the system tray.

Double-click **Run-Automatic-Benchmark.cmd** (full 60-second phases) and upload its JSON + TXT from benchmark/reports. Run-Quick-Benchmark.cmd (12 seconds per phase) is optional. The same eight phases, warmup, fixture, playback segment, GPU sampling, minimum coverage, recovery and authenticated idempotent socket command protocol are retained. Do not compare quick against full.

Open RelayAuto628.exe for normal use. The math optimization is on by default. To revert math only (advanced: WebView console), set localStorage.setItem('relay-alpha28-math','legacy') and reload. Remove that key and reload to reenable. This opt-out does not change native renderer choices. The fresh automated benchmark profile uses the new math by default.

## What the independently audited Alpha 2.7.4 reports show

Both quick and full completed eight phases. Full phase measurements: 60 complete CPU and 61 complete memory samples per phase. Same synthetic fixture SHA256. CPU is machine normalized; private commit is not physical RAM. Compare the browser start and repeat: full 6.588% and 6.251%, 476.261 and 458.441 MiB; quick 6.598% and 5.684%, 517.921 and 476.822 MiB. Run-to-run variation is material.

| Full phase | Mean CPU % | Mean private MiB |
|---|---:|---:|
| Browser | 6.588 | 476.261 |
| Rust quiet | 7.086 | 541.347 |
| Trim | 7.228 | 542.121 |
| Native FFT | 8.156 | 531.275 |
| FFT fast | 8.150 | 527.364 |
| Native lights | 7.820 | 534.192 |
| Integrated | 8.400 | 475.530 |
| Browser repeat | 6.251 | 458.441 |

Across the two full browser phases WebView2 used about 373 MiB (80% of total private commit) and 5.58% CPU (87% of total). Quiet native reduces WebView CPU but creates a ~119 MiB native GPU helper and roughly 3% CPU workload. Integrated is a headless contour helper, not a native child-window compositor: it still renders in WebView. Full native FFT compute was ~0.15 ms; IPC and browser rendering remain additional costs. Full browser frame interval p95 ~17 ms.

GPU: 26-28 successful asynchronous samples per full phase. WebView busiest attributed engine per sample averaged 25.67% browser first, 23.18% repeat, 0.34% Rust quiet. Native helper busiest engine averaged 12.71% quiet. WebView largest attributed shared GPU allocation averaged 179.83 MiB browser first, 151.75 MiB repeat and 102.82 MiB quiet; Rust helper ~84.77 MiB quiet. These are per-role maxima, not additive device utilization or memory totals. Dedicated usage reported zero (integrated GPU counters); not proof of zero GPU resource use. This explains why lower browser GPU utilization is not automatically lower whole-tree CPU/private commit.

The original quick/full reports were independently parsed locally. See audit-2.7.4.json for aggregate numbers, report SHA256 and roles, no raw PID or personal path information. Run analyze_report.py against new reports with Python if desired.

## Changes in 2.8

- Share pitch sample, angle and wave travel between the two original contour formulas per point. Retain original standalone formulas and same 192 mirrored points.
- Cache bounded frequency index/interpolation maps for each active sample-rate/FFT/bin configuration; invalidate on configuration change and visual surface release. Compute four identical smoothing coefficients once per frame rather than for every bin. Keep original per-bin state and Float32 rounding.
- No change to shader, color, visual timing target, visual settings, audio processing, library, rendering mode switching, IPC server or native helper code. Existing unused/hidden visualizer surface disposal remains active. The large WebView2 GPU/private commit cannot be eliminated via these small math changes; no claimed memory reduction.
- Benchmark controls, authenticated loopback protocol, retries and phase recovery kept byte-identical except release identity, executable/storage name, version check and report label in the new runner.
- The legacy Python/Go audio functionality remains: rewriting playback or WebView/native child-window embedding is not justified by this measured bottleneck and is not implemented here. Prior Rust audio/FFT/contour helpers remain intact.

## Verification and limits

- 44 original JS regression scripts, renderer/direct/live/integrated/automatic tests and 40 deterministic reference contours passed.
- New tests: 800 contours x 192 points x 4 values exact parity, 1,280 multi-frame spectrum steps x 512 bins and both range-state values exact parity. Includes a direct V8 math-kernel timing experiment (not application CPU/GPU or displayed frame rate). No timing threshold, since host scheduling varies.
- 20 Python tests passed including 1,000 real TCP exchanges, 1,000 PowerShell 5.1/C# exchanges and failure injection. All 12 process-tree and 16 reliability checks passed. Actual 2.7.4 prebuilt native helper handshake, FFT tone peaks and contour acknowledgments passed; helper source unchanged.
- Source UTF-8, historical assets and archive checks; installer PowerShell parse checked. Go and Cargo unavailable locally; new CI build, installer execution in Victor's repository, new executable runtime, visual equivalence at real window sizes, and any whole-process performance delta are unverified.
- Keep 2.7.4 as fallback. If 2.8 is worse despite exact numerical parity, keep stable release and compare before migrating other components.
Measured direct Node/V8 kernel medians (5 batches of 5000 calls): contour 252.82 ms legacy vs 222.04 ms optimized, about 12% reduction (one batch slower, scheduling noise). Spectrum 202.71 ms vs 108.16 ms, about 47% reduction. Combined median difference is about 0.025 ms per invocation of both kernels; not evidence of a material end-to-end saving. Exact raw batch timings in math-test-results.txt. 
