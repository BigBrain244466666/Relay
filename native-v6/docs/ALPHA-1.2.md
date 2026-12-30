# Alpha 1.2 — reliability, artwork, automated benchmarking

## Measured baseline

Source: user's clean native-v6 checkout at acd2cab (6.0.0-alpha.1.1). Local uploaded-report copy relay-alpha-1.1-diagnostics.json (34,243 bytes). Last sample 199,440 ms, 145 actual process samples. First UI update 658 ms. 10 tracks indexed, with 4 import operations (1, 0, 9, 0 added) and one import warning. Six playback open errors at elapsed 36.964, 38.356, 39.799, 60.059, 121.827, 152.043 seconds. Two successful engine opens 399.6304 and 361.5816 ms. No stage, filename, codec, device, or error messages were captured by Alpha 1.1, therefore exact cause cannot be determined.

| Mode | samples | mean working set MiB | mean private commit MiB | mean machine CPU % |
|---|---:|---:|---:|---:|
| Idle | 58 | 176.34 | 294.06 | 1.54 |
| Playback with halo | 78 | 174.27 | 295.70 | 2.61 |
| Paused | 5 | 172.87 | 295.74 | 1.79 |

Not a controlled legacy comparison or proof of audible playback. Private commit notably increases only 1.63 MiB between idle and playback; renderer/runtime overhead is a hypothesis, not a proven attribution.

## Changes

- Validate file opening and decoder construction before disturbing existing playback. Reuse a working output stream for consecutive tracks, create a new stream if cached sink construction fails, separate file_open/decoder/output_stream/output_sink error detail (format extension and backend message, no deliberately included song path). Restores old queue on failed manual transition. Explicit Stop releases output and cover texture. Device disconnect after sink creation may still require Stop/retry; error recovery at callback level is not exposed by Rodio.
- Record decode and sink/output initialization durations separately, whether cached output was reused, first source PCM pull (not speaker latency). Cannot measure CPAL callback underrun through Rodio, so export null rather than zero; unexpectedly stopped benchmark playback is a distinct failure, not an underrun count.
- Read tags on import worker via Lofty content probing, no writes. Manifest title/artist preserved, local title/artist/album searchable. Embedded PNG/JPEG artwork preferred, sidecar fallback; one background cover worker, latest-generation result only, 512 px texture, 8 MiB compressed and 4096 px decoded dimensions. Skip tag parsing above 256 MiB; tag library may allocate internally before compressed-image cap. Unsupported or malformed tags leave filename fallback, not an import failure. Import timing now includes tag parsing.
- Idle/paused repaint and sampling every 5 s rather than 1 s. Playback without halo ~250 ms updates rather than ~16 ms. WGPU remains default; OpenGL/Glow is a separately selectable renderer for A/B measurements. Eframe features include both, but only chosen renderer initialized. No claim of decreased memory before measured A/B.
- Three-minute muted benchmark, automatically generated 48 kHz mono PCM sine signal, no user music or internet. 30 s idle, 60 s playback without halo, 60 s playback with halo, 30 s paused; audio output volume 0; restores in-app volume after completion/cancellation, removes owned temporary fixture. Transport locked and no library import while benchmark active. Keep window visible: phase advancement driven by UI updates, elapsed durations reported. Automatically saves JSON to %LOCALAPPDATA%/RelayNativeAlpha/reports. Latest benchmark samples replace older benchmark samples; session event history retained. Report includes separate per-mode metrics and rolling UI update intervals/work wall time, not actual presentation timing or GPU duration.

## Test instructions

1. Update native-v6 and root .github/workflows/ci-native-v6.yml using this ZIP, commit and push. CI builds/tests with stable Rust and uploads relay-native-windows-alpha-1.2-test. Existing legacy workflow stays intact.
2. Launch exe normally. Import same 10 songs, check embedded titles/artists/covers, retry tracks that failed before and switch among valid/invalid files. Export diagnostics after testing. For a playback failure send the stage/detail; review any backend device text before sharing.
3. Stop playback, click Run 3 min muted benchmark, leave visible until complete. Send automatically saved benchmark report. Restart application, optionally double-click Run-Glow.cmd (or run exe with `--renderer=glow`), then repeat the identical benchmark. Compare private commit, working set and CPU separately and report renderer, update interval and sample counts. Do not infer audio quality or physical output latency from these counters.

## Verification boundary

Alpha 1.1 actual user report examined. Six original legacy disk-library tests passed (0.850 s), two Python migration tests passed (0.074 s). Exact original ZIP hash remains 404894F03FCF35C8E64EEC2479C4675228B314B2DCD5144AED2B6CF98FFBE7C3. Rust/Cargo unavailable in local execution environment, so no new Rust executable, tests, memory reductions, hardware audio or renderer behavior verified locally; CI tests include PCM fixture decode and artwork decoding, container signatures, existing library/manifest regression tests, Windows counters, summary math. Legacy archive and actual checkout remain untouched.
