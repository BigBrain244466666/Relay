# Verification report

## Actually verified in this environment

Windows PowerShell, Node JavaScript parse, Python 3.12, FFmpeg/FFprobe.
No cargo, rustc or rustup in PATH or standard .cargo/bin location.
Git source checked clean at 15a0a3e745f89f736536b85ab7527a0f3a4c7651; no
changes made to the original repository or its branches.

- Legacy source ZIP CRC: PASS; Alpha 2.1 source ZIP CRC: PASS.
- All 10 selected legacy frontend reference files match the original ZIP bytes.
- Original runtime style.css and four icons match reference bytes.
- Node --check frontend/hybrid.js: PASS.
- Python test_hybrid_contract, test_export_legacy, test_alpha20_session,
  test_alpha14_streaming: 9/9 PASS, 45.772 s (final rerun).
- Python test_alpha21_duration: 1/1 PASS, 2.229 s. Six generated PCM/codec
  formats tested for duration and offset decode on FFmpeg, not native playback.
- Repeated FFmpeg open/read/kill 100 iterations: median 88.67 ms, max 133.17 ms.
- 20 seek/read/kill: median 92.39 ms, max 149.27 ms.
- 7200.008-second WebM fixture: 3,285,151 compressed bytes,
  1,382,401,536 theoretical full PCM bytes. Four first-read/seek/cancel
  observations 85.25, 114.52, 106.66, 120.66 ms.
- These are subprocess contract tests with generated silence, not device
  latency or full app benchmarks. No protected music was generated.
- Strict UTF-8 read, static original-asset and DOM/IPC command checks pass.
- Existing native Rust core/audio/streaming/SQLite tests copied to Hybrid.
  The native UI-specific source-token test is not applicable to WebView2;
  original assets are separately verified. The native duration regression
  is retained as a Rust test plus its FFmpeg Python companion.

## Not verified

Cargo resolve/build/test; new Tauri configuration and Rust IPC compile;
Windows artifact creation; actual WebView2 startup and visual comparison;
live audio, seeking, cancellation, prefetch, SQLite migration, drag/drop,
artwork, light/dark, playlist controls, process-tree enumeration or CPU
math at runtime. No executable is supplied; the workflow is included so
the compile can be attempted independently of the stable native branch.
No full legacy JS parity or speed improvement is claimed. No native
branch was created on the user's repository by this task; the included
installer performs that action when the user runs it.
