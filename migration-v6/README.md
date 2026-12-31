# Relay 6.0.0-alpha.2.3 Migration — source candidate

The complete original 5.21.2 tag is present, with **four original files changed**:
desktop/main.go, desktop/assets/desktop.py, desktop/assets/track_level.py,
desktop/assets/windows_identity.py. All thirteen shipped HTML, CSS, JS, icon,
manifest and release JSON frontend files are byte-for-byte original. Android,
iOS, macOS, Connect, docs, legacy tests, assets and licensing remain included.
The version shown inside the original UI and HTTP health contract is deliberately
5.21.2; package/branch/helper version is 6.0.0-alpha.2.3.

Actual baseline: v5.21.2 commit bbc40ae2e925bf6b9bb699d35b4362538d8ec8b4
(tag object 0bd7099f514bf31f3d72d72af372c35ca1534321).
Native code: refs/heads/native-v6 commit 15a0a3e745f89f736536b85ab7527a0f3a4c7651.
Not the stale Alpha 1.2 archive. The corrected Rust audio, metadata, streaming,
process resource modules and core are copied, not rebuilt from descriptions.

## Install (Windows)
Extract the source ZIP to a separate directory. From that directory run:

    powershell -ExecutionPolicy Bypass -File .\Install-Migration-Branch.ps1 -Repository "C:\Users\Victor\Documents\GitHub\Relay" -Push

Requires clean Git checkout, original tag, corrected native commit and no
existing migration-v6 branch. Creates a branch FROM v5.21.2 (not Alpha 2.2),
copies migration changes, commits and pushes if -Push. Neither native-v6,
hybrid-v6 nor main is modified. The Windows CI workflow builds both the
legacy Go host and Rust helper, and packages them together only after tests.
Download artifact relay-migration-windows-alpha-2.3-test after CI success.
Keep both EXEs together. Launch RelayMigration623.exe (not the helper).
Quit any running legacy Relay first: both use localhost:8765.
The legacy Build-Windows.cmd is retained as source, but use the new workflow
to build this migration version (it stages both executables).

## Runtime and data safeguards
Portable launcher intentionally bypasses installed executable replacement.
It sets private app data to %LOCALAPPDATA%\RelayMigrationAlpha\native
and music storage to %LOCALAPPDATA%\RelayMigrationAlpha\music. WebView2 profile
is under that root. Standard Relay shortcut registration and self-update/
rollback operations are blocked in migration builds to prevent replacing the
legacy installation. This means existing library/profile/settings are NOT
automatically copied. Import test files or scan explicitly, and do not
configure an original library's writable folder as the alpha download folder.
Existing files are not modified by installation of this source package.
Legacy Python, pywebview, Go and media dependency setup remains in use.
The original UI and its Python APIs remain in place.

## First Rust integration
POST /api/track-level is unchanged, including auth/origin/size checks and
{gain:number} response. Its legacy Python analyzer delegates to a sibling
relay-rust-audio.exe when present. The helper shares the corrected panic-safe
Rodio decoder constructor, reads at most 8 MiB, resamples to mono 8 kHz, takes
at most 30 seconds and replicates the original gain formula. Unsupported
containers (including EBML/Opus) and malformed data, timeouts and invalid
results fall back to the existing FFmpeg analyzer. No FFmpeg subprocess
is launched by the Rust analyzer for HTTP-supplied data.
RELAY_RUST_ANALYSIS=0 before launch disables the Rust path for A/B comparisons.
This is a first incremental decode/analysis migration, not a native audio
output migration. The corrected Rust output/stream/reuse/seek engine is
included and exposed as a direct local preview command, limited to 30 seconds:

    .\relay-rust-audio.exe preview "C:\path\to\test.wav"

It is NOT wired to the main UI's transport. Main app uses the existing
Web Audio route deliberately to preserve FFT, EQ, fades, per-song effects,
speed/pitch, mini-player, media-session and lyrics logic. No dual playback.

## Inventory
- Original frontend: all runtime assets exact; original JS API and DOM intact.
- Playback, visualizers, effects, recommendations, downloads, captions,
  metadata, artwork, playlists, favorites, settings, Bluetooth/USB/network
  pairing, sharing, device sync, native shell: original implementation
  retained, not all runtime tested.
- Rust: core and audio source copied; first adapter is gain analysis; standalone
  local preview is available in source only until compilation and runtime test.
- SQLite: original disk library stays in Python; no destructive schema migration;
  Alpha2.1 native DB is not read by this branch.
- Media tooling: FFmpeg/FFprobe, yt-dlp and runtime dependencies unchanged;
  helper uses Rodio/Symphonia/CPAL, Lofty, image, egui (no eframe), tempfile.
  Existing legacy notices and AGPL license are retained; exact transitive
  Rust dependency/license/supply-chain review pending first Cargo resolution.
- Whole-tree diagnostics: Measure-Tree.ps1 accepts launcher PID and duration,
  samples observed descendants with memory and cumulative CPU counters.
  Shared pages may be double counted and detached/short-lived processes missed.
  Not runtime-validated; hardware underruns and actual audio latency unmeasured.

## Verified locally
- Complete tag archive: 378 original tracked files, all preserved;
  four modified, remaining 374 byte-identical.
- 13 original frontend asset hashes checked.
- node --check app.js passed; all 44 original desktop CJS regression scripts passed.
- Python: 12/13 targeted tests passed, one original test blocked by Windows
  symlink privilege (WinError 1314). Three new mocked adapter tests passed,
  legacy FFmpeg gain tests and existing SQLite/disk route tests passed.
- No local Go, Cargo or Rust compiler available. Rust/Go build and actual
  native helper smoke test await Windows CI. Source only, not an exe.
- No visual comparison or actual WebView2 launch performed. No improvement
  in memory, CPU, frame rate, latency or other runtime metric is claimed.
