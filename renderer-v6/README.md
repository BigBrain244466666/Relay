# Relay 6.0.0-alpha.2.4 - Renderer experiment

Baseline: exact local Git commit 87c9ab1ca76a7c31aaf94c95bb6682c243d6e57f (migration-v6, clean).
This is a separate experiment, not a replacement for Relay 5.21.2 or Alpha 2.3.
The existing frontend CSS, HTML, assets, audio engine, API, Rust gain-analysis helper and behaviors are retained. The UI/backend contract continues to identify as 5.21.2 for compatibility.

## Install source and build

Extract the source ZIP to a fresh folder, not over your existing repository. Close Relay, then in PowerShell from the extracted folder:
    
    powershell -ExecutionPolicy Bypass -File .\Install-Renderer-Branch.ps1 -Repository "$HOME\Documents\GitHub\Relay" -Push

The installer refuses a dirty tree, a preexisting renderer-v6 branch, or a migration-v6 commit different from the verified baseline. It creates a new branch and commits only the experimental additions and three intentional modifications. The original branches remain intact. GitHub Actions workflow: Relay Renderer alpha 2.4 (Windows). The main artifact is relay-renderer-windows-alpha-2.4-test. The native GPU preview is a different job/artifact (relay-native-halo-preview-alpha-2.4), so experimental compilation cannot prevent the main player's artifact.

Extract the main artifact and run RelayRenderer624.exe next to relay-rust-audio.exe. The first run uses the original host's prerequisite checks. Storage is under %LOCALAPPDATA%\RelayRendererAlpha, with a distinct WebView profile and Windows app ID. The existing music is not copied automatically. Import copies or use local originals read-only for comparison. Do not run simultaneously with other Relay builds: localhost port 8765 is shared. No installer or updater replaces the old application.

## Profiling sequence

1. Run the standalone Relay Performance Benchmark against Alpha 2.4, same song, display size, quality settings and conditions as your 2.3 report. Keep the new diagnostics CLOSED for this baseline. Repeat each run at least three times.
2. In the player press Ctrl+Shift+F9 (existing render diagnostics). Click Start allocation profile. Use the existing Hybrid / Software / Browser default, No halo, No background lights and Static CSS effects buttons in separate runs, each 30-60s. Stop/export profile each time. Use the original external process benchmark simultaneously if desired; profile overhead may alter timings.
3. The exported JSON includes once-per-second V8 JS heap (null if unavailable), FFT arrays, retained Halo typed arrays, reverb impulse PCM, canvas RGBA byte estimates, palette cache size, and bounded frame observations [elapsed ms, frame interval ms, stage submission ms, elapsed JS ms through stage, canvas pixels]. JS timing excludes GPU execution and some subsequent per-frame work. Browser JS heap is not process private commit, and canvas estimates exclude driver textures, copies and image decode. Capture and timings are opt-in, up to 180 memory samples, 12000 timing samples, and 100 native replay frames. Excess timing samples are counted.
4. To distinguish WebView2 roles, use ordinary Windows PowerShell and point at the launcher PID from Task Manager Details:
    
    powershell -ExecutionPolicy Bypass -File .\Measure-WebViewRoles.ps1 -RootPid 12345 -Seconds 60

Replace 12345 with the launcher PID. JSON includes observed process CPU deltas, private commit, working set, and role. It does not save command lines or media identifiers. Root and child creation timestamps guard against PID reuse; short-lived or reparented children can be missed. Requires access to Windows CIM process inventory.
5. Toggle contour experiment in the diagnostic panel, then start a fresh profile. This alternative filter provides same numerical output in tests, but did not show faster median time in the direct Node microbenchmark. It is OFF by default; closing the panel restores it. No performance gain is promised.
6. Open Now Playing with the original Liquid Halo, play a local song, Ctrl+Shift+F9, click Capture native replay. Wait at least 12 seconds, click Stop / export profile. Save the JSON. The recording contains only shape contours/colors and timing, no PCM, filenames or titles. Do not switch renderer isolation while capturing.
7. Extract independent native preview artifact. Drag the exported capture JSON onto relay-halo-preview.exe or run:
    
    .\relay-halo-preview.exe "C:\path\to\relay-alpha24-render-....json"

WGPU is default; add --glow to try the OpenGL backend. The preview uses the original 192 radius/width values and 12-layer width/opacity equations, rendered as GPU-backed triangle meshes. Replay uses 10 Hz capture and loops. It is intentionally NOT the full original GLSL shader: no artwork/CSS, particle model, gradient fidelity or live compositing yet. It is not a substitute for the main renderer. No native audio playback or audio-engine changes, and no new SQLite migration. This proves a data contract for later GPU composition but does not establish an integrated or faster renderer.

## Profiling findings from actual previous reports

Private commit means (MiB), CPU as a percentage of all logical processors. These are separate single runs on the same eight-logical-processor machine, not controlled repetitions.

| Phase | 5.21.2 commit | 2.3 commit | 5.21.2 WebView2 | 2.3 WebView2 | 5.21.2 CPU | 2.3 CPU |
|---|---:|---:|---:|---:|---:|---:|
| Idle | 420.84 | 519.94 | 307.24 | 424.79 | 0.77 | 0.75 |
| Playback | 525.25 | 586.18 | 406.89 | 491.13 | 4.31 | 4.33 |
| Halo | 926.73 | 961.66 | 808.03 | 864.84 | 12.10 | 12.03 |
| Paused | 612.42 | 700.89 | 494.33 | 605.82 | 1.00 | 0.50 |
| Switching | 728.31 | 798.79 | 612.06 | 703.11 | 9.91 | 10.13 |

Alpha 2.3 Halo peak was 1194.39 MiB vs legacy 1123.52 MiB; 2.3 switching had incomplete coverage (20/21 memory, 19/21 CPU). WebView2 accounted for 90% of average Halo commit and 10.99 of 12.03 CPU percentage points. It cannot identify JS vs GPU/compositor allocations, or demonstrate a leak. The source already uses WebGL2 with a persistent contour texture, bounded canvas backing stores, context disposal, spectral ring reuse, closed/hidden surface release, and a Windows minimize memory target. The FFT history upper bound is 128 * 1024 * (4+1) bytes = 640 KiB of typed-array contents, not hundreds of MiB. Impulse PCM at 48 kHz is about 191 KiB. Normalization reads a bounded 8 MiB sample. CSS compositing, image decode, GPU/renderer resources and browser caches remain candidates for runtime investigation. No change to WebView memory policy, quality limits, or audio graph was made without measurements.

## Tests and limitations

- Exact 397-file Alpha 2.3 baseline exported from local Git. 394 files byte-identical in the archive, three intentional modifications. CI checks baseline file hashes with Git checkout newline normalization where required.
- All 44 original JS regression scripts passed. 12 original Python adapter/library tests passed with isolated test storage, including FFmpeg decoder, gain, range access and disk persistence.
- 800 generated comparisons of original vs experimental filter returned exact Float32 equality. Direct V8 microbench, 10,000 calls per batch, five runs: original median 266.80 ms, experimental median 272.33 ms. No speedup; not representative of WebView2 or GPU.
- Profile mock checks passed (FFT and canvas byte estimates, capture size, stop/cleanup). This is not real WebView2 memory measurement.
- Local Windows CIM access was denied in the restricted execution environment; sampler parsing is checked, real role collection remains unverified. CI includes Windows PowerShell 5.1 smoke test.
- Go, Cargo, and Rustc were not available in the local shell. No Windows executable or native GPU rendering could be compiled/tested locally; the independent CI jobs are the next verification gate. Original player and preview runtime, visual parity, and Alpha 2.4 memory/CPU improvements are unverified.
