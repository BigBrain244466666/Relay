# Relay Alpha 3.0.1 — integration hotfix

Exact source base: major-v6 commit 55592064efe19f000561c45ec33e952d9eca71f5, independently checked against the local Git archive. All Rust audio, DSP, FFT, metadata, GPU renderer, legacy UI assets and legacy branches are preserved. The hotfix uses the existing isolated Alpha 3.0 profile (not Relay 5 user data).

## Install
Extract this ZIP into a fresh directory and run from PowerShell:
    powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Install-Major-Hotfix.ps1 -Repository "$HOME\Documents\GitHub\Relay" -Push
CI: Relay Major Native alpha 3.0.1 (Windows), branch major-v6-hotfix, artifact relay-alpha-3.0.1-complete-windows. Extract the complete artifact separately. Quit other Relay instances. Run Run-Native-Comparison.cmd. It performs paused-open integration preflight using the actual WebView bridge/socket before three benchmark phases. Send the resulting JSON/TXT; optionally run Test-Native-Audio.cmd for standalone smoke. Native playback remains experimental, original browser mode default.

## Root cause and report audit
See audit-3.0.json for hashes and parsed actual benchmark/smoke reports. Standalone smoke completed six checks: open/duration, advancing playback, FFT peak 445.3125Hz for generated 440Hz signal, pause, seek to 4s, same-process switch. Starvation zero. The comparison completed only browser (6.43% CPU, 475.8 MiB private commit); native and browser repeat failed "Native helper unavailable". No comparison or performance improvement is established.

The Alpha 3.0 JavaScript looked up window.pywebview.api.native_output; actual Bridge class had no native_output method. The local downloaded Go launcher embeds the unchanged old desktop.py (verified by matching full CRLF asset bytes). Helper executable was present next to launcher and standalone smoke passed. The native start set relay29NativeActive before invoking the missing bridge. Cleanup also called that absent method, so the flag remained set and browser repeat failed. This is a confirmed source-level integration defect, not evidence of a broken Rust decoder.

## Fixes
- Expose the actual Bridge.native_output delegating to validated, catalog-only native_output.bridge_command. Missing environment, absolute helper path, helper file existence and host PID reported; startup and command errors carry bounded stderr/exit information and confirmed session ownership. Stop works even if discovery fails. No arbitrary file path or shell command accepted.
- Start checks availability before claiming audio; failed starts and failed resumes clean up. Epoch guards prevent a cancelled start or polling result from reviving native state. Browser mode cannot be marked valid while native owns output. If cleanup cannot be confirmed, playback remains blocked rather than risking two concurrent audio streams.
- Preflight verifies actual WebView bridge, helper discovery, paused catalogued benchmark fixture open, duration, helper PID and confirmed stop through authenticated existing socket. Report records preflight outcome, reasons and helper/environment diagnostics. Browser phases remain independently runnable after confirmed cleanup. Native phase can retry preflight. Existing socket framing, authentication and retries unchanged.
- Windows CI checks the real compiled helper and full embedded corrected asset bytes in the Go launcher, not just filenames. New workflow/artifact and installer isolate source experiments. User's original major-v6 branch unchanged.
- Rust code unchanged byte-for-byte from successful 3.0 build. Native DSP, native FFT, SQLite metadata cache, streaming/prefetch, and original renderers remain experimental as previously documented. Native pitch correction, crossfade and full library migration remain incomplete.

## Verification
- 28 Python tests passed, including actual Bridge class exposure, missing executable, invalid requests, injected errors, disconnect and same-PID 1000 mock opens/500 mock seeks. Actual authenticated TCP 1000 exchanges and actual Windows PowerShell 5.1 client 1000 exchanges passed with retries/fault injection.
- Ran actual compiled Alpha 3.0 helper invoked through the corrected exact Bridge class via isolated SQLite catalogue: real paused open, duration, status/same PID, stop; missing catalogue, missing executable, invalid ID, real helper missing-file and recovery passed. Silent fixture, no personal music read. This test executes the source Bridge class without launching WebView2.
- All 44 legacy JS suites, renderer/live/direct/integrated and numerical parity tests passed. 28 PowerShell 5.1 checks passed; installer, benchmark and smoke scripts parsed.
- JS controller tests passed for missing bridge, missing helper, failed launch, failed resume, preflight and successful stop; automatic browser-repeat after injected native failure passed. Legacy UI fallback tests passed.
- Go/Rust toolchains not locally installed. New launcher is not compiled locally; byte-level embedded asset check and actual WebView2 end-to-end comparison await CI/user test. No new measured CPU/RAM, audio latency or visual fidelity claims.
