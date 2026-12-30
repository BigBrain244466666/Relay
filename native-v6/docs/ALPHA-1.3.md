# Relay 6.0.0-alpha.1.3 — engineering and test report

## Provenance and safety
The selected Relay.zip (3,822,651 bytes) was authorized but its transfer failed with a DNS error on the Windows workspace; /mnt/data/Relay.zip was not mounted here. Development instead used the actual corrected local Git repository at native-v6 commit c0ecf2e732dfa15f885c58a54dbe605b88c1d44d, with clean status before and after. The existing metadata module contains the corrected no-upscale implementation and 4 artwork tests. Only an isolated copy was changed. This ZIP is a native-v6 overlay, not a whole-repository replacement; keep legacy 5.21.2 and the user's repository/data intact.

## Alpha 1.2 measurements (both uploaded reports)
Source: benchmark-1798670982023-12940.json (WGPU, 10 tracks); benchmark-1798671251586-24340.json (Glow, 9 tracks). One run each, not a controlled population.
| Metric | WGPU | Glow |
|---|---:|---:|
| Mean idle private commit MiB | 291.78 | 130.63 |
| Mean playback private commit MiB | 291.80 | 130.36 |
| Mean halo private commit MiB | 291.42 | 132.24 |
| Mean paused private commit MiB | 289.64 | 131.11 |
| Mean idle machine CPU % | 0.494 | 0.200 |
| Mean playback machine CPU % | 0.297 | 0.841 |
| Mean halo machine CPU % | 2.393 | 4.559 |
| Mean paused machine CPU % | 0.128 | 0.524 |
| First UI update ms | 791 | 336 |
| Generated PCM engine open ms | 760.15 | 362.23 |
| Output initialization/sink ms | 745.97 | 361.45 |
| Decoder ms | 14.18 | 0.77 |
| First PCM pull ms | 771.31 | 375.18 |

Glow lowered measured idle private commit by about 55.2%, but WGPU had lower active-playback/halo CPU on these runs. The WGPU report logged stage=decoder, filename format=mp3, container_hint=ebml_webm_or_mkv, adts: reserved sample rate. The content was not necessarily an MP3; this one failure cannot establish the cause of all six Alpha 1.1 failures. First PCM pull is not audible latency; UI timing is not GPU present timing; hardware underruns were not exposed.

## Changes implemented in source, awaiting Windows Rust build
- Audio signature routing for EBML/WebM/Matroska and Ogg Opus, independent of .mp3 extension. Native Rodio decoding remains for other formats. New file picker/scanner extensions webm/mkv/mka/mp4. FFmpeg fallback uses an absolute executable from PATH, no shell, local file protocol whitelist, first audio stream, temporary 48 kHz stereo PCM, 90-second timeout, 512 MiB output limit and explicit failure stages. No input writes. FFmpeg is a separate installed dependency, not redistributed; this is not a pure-Rust Opus decoder or streaming transcode. Users without FFmpeg get a visible error for these containers. CI installs FFmpeg only if missing for regression testing; it does not deliver FFmpeg in the unsigned app artifact.
- Dedicated audio thread owns Rodio output stream and sink. Device init and file decoding no longer block UI updates. Open result, seek failure, position and level are passed to UI; queue/selection commit only on successful playback open. Rapid track switches reuse the output stream if possible; explicit Stop releases it, empty-queue idle releases after 30 seconds. The current track stays alive during replacement decoding. No startup prewarm; cold time may be unchanged. An in-flight open is serialized; transport cannot cancel it before completion/timeout.
- Glow default, WGPU available via Run-WGPU.cmd, both existing renderer features preserved. Idle audio worker blocks, active state polled; actual Alpha 1.3 memory and CPU unmeasured.
- SQLite (rusqlite bundled 0.32.1) persists metadata and canonical UTF-8 paths, append-only with unique path, stable insertion order, transactional save. Location: %LOCALAPPDATA%/RelayNativeAlpha/library.sqlite. Source audio and 5.21.2 storage are untouched. Missing files remain listed, opening them reports file errors. Database failures are visible and preserve in-memory import; startup load and saves still run on UI thread (potential large-library latency). No automatic migration from legacy DB except existing read-only manifest.
- Existing metadata/cover/artwork scaling, folder/file/drop import, search, diagnostics and renderer modes retained.
- Muted benchmark: 30s idle + 60s playback + 60s halo + 30s paused, then ten alternating switches over roughly 20s plus open time. Records successful switch count, sink reuse count, per-switch open/output/first PCM-pull timings and UI update timing. Runtime validation still needed; expected reuse count 10/10 is a target, not a measurement. Hardware underruns remain null.
- Core and desktop version 6.0.0-alpha.1.3, Windows CI still on native-v6. CI runs core/desktop tests, generated WebM regression, release build and uploads EXE/renderer launchers. No executable built here.

## Actual local checks
- PASS: Python legacy migration tests (2).
- PASS: Python FFmpeg decoder contract (1 test, 2 subcases WebM and Ogg Opus deliberately named .mp3). Local FFmpeg 9.1-full_build; output validated as 48 kHz stereo 16-bit PCM and original SHA-256 unchanged.
- PASS: separate FFmpeg WebM test using Windows extended-length input path (12,000 frames at 48 kHz).
- PASS: both Cargo manifests parsed via Python tomllib; versions correct.
- PASS: clean original repository and unchanged commit verified.
- NOT RUN: cargo test/core benchmark, desktop unit tests (including SQLite, artwork and Rust FFmpeg integration), cargo build, real audio device/reuse, app UI/import tests, renderer memory and new timed benchmark. No cargo/rustc/rustup installed/discoverable; no GitHub workflow triggered from this session. New Rust dependencies and compilation have not been verified. Do not call the source a tested release.

## Next test procedure
1. On native-v6, extract this overlay at repository root, preserving all unrelated files. Review git diff, commit and push. Run Actions > Relay native alpha (Windows) > Run workflow > native-v6. Verify core and desktop tests/build succeed.
2. Download relay-native-windows-alpha-1.3-test artifact; extract it before launching. Run relay-native.exe (Glow default), then separately Run-WGPU.cmd. FFmpeg must be on PATH for Opus/WebM playback (this user's Windows environment currently has it).
3. Import 10–20 owned local files and the previously failing mislabeled track; check title/artwork, search, play/pause/seek/volume, switch tracks, Bluetooth if available, close and reopen to confirm persistence. Test invalid file and missing file errors. Do not delete legacy data.
4. While not playing, run the muted benchmark once per renderer. Wait until the automatic report is saved, then send both JSONs. Compare private commit/CPU, warm switch timings and benchmark_switch_reused_count. If CI fails, send the relevant first compiler error.
