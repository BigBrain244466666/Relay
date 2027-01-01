param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list major-v6-3.1).Count -ne 0) { throw 'major-v6-3.1 exists; refusing to replace it.' }
if ((G rev-parse refs/heads/major-v6-hotfix) -ne 'abb4801bc8a08ba324e47708ea1d1fc6221b38c1') { throw 'Unexpected Alpha 3.0.1 base.' }
$files=@(
  '.github/workflows/ci-alpha31.yml',
  'Install-Alpha31.ps1',
  'desktop/assets/app.js',
  'desktop/assets/disk_library.py',
  'desktop/assets/native_output.py',
  'desktop/assets/test_alpha31.py',
  'desktop/main.go',
  'major-v6/README-ALPHA31.md',
  'major-v6/Run-Experimental-Library.cmd',
  'major-v6/audit-3.0.1-final.json',
  'major-v6/baseline.json',
  'major-v6/benchmark/Automatic.ps1',
  'major-v6/benchmark/Telemetry-Fixtures.json',
  'major-v6/benchmark/Telemetry.ps1',
  'major-v6/benchmark/Test-Reliability.ps1',
  'major-v6/benchmark/Test-SocketClient.ps1',
  'major-v6/benchmark/Test-Telemetry.ps1',
  'major-v6/benchmark/Test-ThreePhaseReplay.ps1',
  'major-v6/test-bridge-package.py',
  'major-v6/test-library-helper.py',
  'major-v6/test-tempo.py',
  'migration-v6/audio/src/audio.rs',
  'migration-v6/audio/src/library.rs',
  'migration-v6/audio/src/main.rs',
  'migration-v6/audio/src/session.rs',
  'migration-v6/audio/src/streaming.rs'
)
foreach ($f in $files) { if (!(Test-Path -LiteralPath (Join-Path $PSScriptRoot $f) -PathType Leaf)) { throw "Missing source: $f" } }
G switch -c major-v6-3.1 refs/heads/major-v6-hotfix
foreach ($f in $files) {
 $target=Join-Path $repo $f
 New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
 Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
G add -- @files
G commit -m 'Relay Alpha 3.1 experimental tempo and library migration'
if ($Push) { G push -u origin major-v6-3.1 }
Write-Host 'Created major-v6-3.1. Original branches and data unchanged.'
