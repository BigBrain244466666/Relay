# Relay Performance Benchmark 1.0

Standalone Windows tool. No Relay source changes, downloads, admin rights, Python,
Go, Rust or additional runtime installation. Uses built-in Windows PowerShell 5.1
and Win32 process APIs. The CMD launcher applies execution policy Bypass only to
the child PowerShell process, not system-wide.

## Run a fair comparison

1. Extract the whole ZIP. Quit other Relay instances completely (including tray).
2. Open Relay 5.21.2 and wait until it has finished starting. Have several local
   songs ready, including one longer than two minutes. Keep the window visible.
3. Double-click Run-Benchmark.cmd. Select the PID of the top-level Relay launcher
   from the displayed list. For example, Relay Music.exe or RelayMigration623.exe.
   If it is missing, use Task Manager > Details to find the correct PID.
   Do not select unrelated Python, Edge, or FFmpeg processes. Multiple explicit
   PIDs can be entered if you have independently verified detached Relay roots.
4. Label the run 5.21.2. Follow each instruction; press Enter when ready. You
   have 3 seconds to switch focus back to Relay. Press S to skip a phase.
5. After each phase, return to the benchmark window for the next instruction.
   The switching phase requires manual switching roughly every two seconds.

Phase          Duration    Instructions
Idle           30 s        Stop playback, normal library view, leave visible.
Playback       60 s        Same local song, normal library view.
Liquid Halo    60 s        Same song, same visualizer quality/settings.
Paused         30 s        Pause, normal library view.
Switching      20 s        Play and switch local tracks every 2 seconds.

Total measured time: 200 seconds (3 min 20 sec), plus setup and transition time.
If the music ends early, repeat the test with a longer song. Use the same song
files, switching order, volume, window size, refresh rate, renderer settings,
power mode, plugged-in state, and background workload on both versions.
Avoid network downloads, first-run setup and other heavy tasks during testing.

6. The reports folder beneath the extracted benchmark contains JSON. A report
   is saved after every completed/skipped phase; an interrupted phase may be
   missing. Exit 5.21.2 and repeat the same steps with Alpha 2.3, labeled alpha.2.3.
7. Upload both original JSON reports to ChatGPT. Optionally double-click
   Compare-Reports.cmd and drag the baseline then candidate JSON into the
   prompt. It prints phase-by-phase deltas and saves comparison JSON.

## What is measured

- Actual process tree (selected launcher and observed descendants), by PID plus
  Windows process creation time. A known child remains tracked after its
  parent exits. Unrelated same-name apps are not automatically included.
- Private commit (Win32 PrivateUsage) in bytes, working set in bytes, cumulative
  CPU in 100-ns units, real monotonic interval and CPU percentage normalized
  by the computer's reported logical processor count. 100% means all cores.
- Per-phase mean, median, p95 (nearest rank), peak, minimum, first/last and
  change, per executable name and individual process identity. Statistics are
  sample-based, not lifetime peaks. Group statistics are conditional on the
  process name being observed, not zero-filled when absent.
- Coverage counts and per-sample flags. Partial memory/CPU sums are observed
  lower bounds, not complete totals. CPU only calculated across consecutive
  sampled identities; new/terminated processes may be undercounted. The first
  sample has no CPU delta. Short-lived processes may escape the 1s scan.
- No paths, media names or process command lines recorded; user-supplied label
  and process names/PIDs are recorded.
- CPU statistics are arithmetic means of sampled intervals. Exact intervals
  and capture duration are recorded. Summed working set can count shared
  pages twice. Detached/shared WebView processes not linked to the selected
  roots are missed unless explicitly selected; do not guess root PIDs.
- No startup-readiness, actual audible latency, GPU usage, hardware underruns,
  or frame-rate measurement. The tool does not launch or modify Relay.

## Optional advanced commands

From the extracted directory:
    powershell -NoProfile -ExecutionPolicy Bypass -File .\Benchmark.ps1 -RootPid 12345 -Label "5.21.2"
    powershell -NoProfile -ExecutionPolicy Bypass -File .\Self-Test.ps1

Unattended smoke test (one phase, not comparable with guided phases):
    powershell -NoProfile -ExecutionPolicy Bypass -File .\Benchmark.ps1 -RootPid 12345 -Label "Smoke" -UnattendedSeconds 5

If your organization blocks PowerShell/Add-Type through policy, this tool will
not bypass those restrictions. On normal Windows, no admin access is needed.
A process may deny query access; coverage flags show the incomplete sample.

## Validation

Windows PowerShell 5.1: 12 synthetic/live self-test checks passed, including
real self and child process counter access; a 3-second live unattended report
completed with 4 memory observations and 3 CPU delta observations. Comparison
against the same report produced zero deltas. The benchmark was not run against
either actual Relay application; its guided music/visualizer phases remain
to be validated by the user. The available Windows sandbox limits visibility
of host-wide processes, so detached process attribution is not fully tested.
