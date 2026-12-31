# Relay 6.0.0-alpha.2.0 — native collection UI and diagnostics

## Provenance and isolation
Actual local native-v6 checkout verified clean at acc2f19935a7d08425e72656e84a14ea8f0ec2f0; both manifests identified 6.0.0-alpha.1.4 before editing. Copied the native subtree and native Windows workflow into a separate workspace. The original checkout was still clean after editing. Inspected the recovered exact 5.21.2 source (desktop index.html, style.css and app.js) for the library, playlists, favorites, queue, themes, transport and settings patterns. No 5.x files, music, or profiles included or modified.

## New code
- Responsive native egui UI with independently collapsible sidebars and compact navigation, searchable virtualized list, current art, audio-reactive halo, transport, volume, seek and repeat/shuffle.
- Glass-inspired tint, not actual Windows acrylic blur; dark and light visuals and an artwork-derived accent. Both Glow and WGPU kept. At narrow widths the right panel collapses; the transport retains a thumbnail. Expand the window for halo testing.
- Favorites, playlist creation/deletion and track addition/removal, editable ordered queue, selected track and settings persisted in a new singleton native_session table in the existing native SQLite database. No track row rewrite/removal or legacy profile access. Restored selection does not autoplay. Queue and playlist identity uses stored file paths; missing tracks are omitted from active views. Current item cannot be removed from queue; shuffle applies when constructing a new queue. Playlist rename and drag reorder are not implemented.
- Existing single/multi-file, folder, drop and read-only manifest import, embedded/sidecar artwork, bounded streaming, seeking, cancellation, prefetch, reusable output and codec setup retained. Native play engine remains on its worker thread. No new audio codec dependencies.
- Bounded report event window increased to 16,384, resets at benchmark start; explicit events_dropped counter, separately bounded JSONL session log. Older export events intentionally cleared when starting a new benchmark; disk log is independent.
- Decoder process registry tracks FFmpeg, FFprobe, fixture generator. Samples separate working set, private commit and normalized CPU on Windows. CPU requires matching PID sets and comparable successive samples. Short-lived processes between samples can be missed, and hardware underruns are unavailable; software starvation is not equivalent to device underruns.
- Stream open timings split duration probe from first PCM buffer startup. Prefetched preparation timings describe earlier work, not user-visible playback delay.

## Alpha 1.4 baseline observations
The preceding supplied reports showed 100/100 switches and 20/20 seeks on each renderer, zero reported software starvation, and 99/100 output reuses on each. Prefetch hits were 99 Glow and 92 WGPU. Reported first PCM pull on standard run: Glow 317.1 ms and WGPU 966.5 ms vs Alpha 1.3 114.8 and 322.5 ms. WGPU reported decode 275.84 ms, output 648.87 ms and engine open 957.54 ms. Cold output setup contributed substantially; these are observations, not proof that renderer or streaming caused the difference. First PCM pull is not physical audible output latency. No speculative prewarming change was made. New timing fields are intended to isolate the cause. No Alpha 2.0 runtime performance measured.

## Actual verification (Windows host, FFmpeg 9.1)
- PASS: Python read-only legacy migration tests (2) and device-free streaming contracts (3); 42.124 seconds total.
- PASS: repeated 100 process start/read/kill median/max 74.48/223.46 ms; 20 seek/read/kill 59.59/112.77 ms. Generated 7200.008 s WebM: 3,285,151 compressed bytes; theoretical full PCM 1,382,401,536 bytes. Observed device-free long stream start/seek/cancel measurements 46.44, 56.22, 50.29, 53.59 ms. These exercise FFmpeg pipe contracts, not Rust output.
- PASS: new Python migration test exercising SQL extracted directly from persistence.rs on a synthetic Alpha 1.4 schema. Existing track rows unchanged, migration idempotent, JSON session/queue order persisted across reopen, SQLite integrity check ok.
- New Rust tests: queue cursor edits; session default/path restore/shuffle; SQLite session round trip; event retention and dropped count; resource registry lifecycle. Authored but not run here. Rust/Cargo unavailable locally, so neither Rust compilation nor desktop launch is verified. No executable packaged. Existing Windows CI builds tests/release on native-v6 and uploads relay-native-windows-alpha-2.0-test.
- Packaging validates both Cargo versions, strict UTF-8 text, archive CRC and member byte equivalence. No target, .git, user database, media, executable or dependency binaries included.

## Windows verification instructions
1. Back up the native library database while Relay is closed if desired. Extract the overlay at the repo root on native-v6, not main. Verify git status; commit and push.
2. Open Actions > Relay native alpha (Windows). Verify all Python and Rust tests, then download the Windows alpha 2.0 artifact. Run Setup-Codecs only if FFmpeg/FFprobe are missing; existing installations reused.
3. Run Run-Glow.cmd. Play a short track and a long WebM/Opus track, resize window, collapse panels, search, toggle favorites, create a playlist, add/remove tracks, reorder the queue, seek, pause and resume.
4. Toggle light/adaptive colors and volume; exit normally, restart and confirm tracks, favorites, playlist membership/order, queue, current selection and preferences survived. No autoplay expected.
5. Stop playback, open Settings, run standard and stress benchmarks on each renderer (window at least 980 logical pixels wide). Send the four auto-generated reports and optional exported diagnostics. Check completed events and events_dropped (expected 0 at normal test sizes), child memory/CPU and probe/PCM stage timings. Review report backend errors before sharing.
6. If CI fails, share the first Rust compiler error and file/line. Treat this source as an alpha, not a replacement for legacy 5.21.2.
