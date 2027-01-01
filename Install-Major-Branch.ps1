param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list major-v6).Count -ne 0) { throw 'major-v6 already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/audio-halo-v6) -ne '0e41e579b139702e7de691a3495aa2ad5b8f2fce') { throw 'Unexpected Alpha 2.9 commit; refusing to overwrite.' }
G switch -c major-v6 refs/heads/audio-halo-v6
$files=@('migration-v6/audio/Cargo.toml','migration-v6/audio/src/metadata_cache.rs','desktop/assets/auto_benchmark.py','migration-v6/audio/src/dsp.rs','migration-v6/audio/src/fft.rs','desktop/assets/desktop.py','desktop/assets/native_output.py','desktop/assets/test_native_output.py','migration-v6/audio/src/audio.rs','migration-v6/audio/src/main.rs','migration-v6/audio/src/session.rs','desktop/main.go','desktop/assets/app.js','desktop/assets/windows_identity.py','desktop/assets/test_auto_benchmark.py','.github/workflows/ci-major-v6.yml','Install-Major-Branch.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'major-v6') -Destination $repo -Recurse
G add -- migration-v6/audio/Cargo.toml migration-v6/audio/src/metadata_cache.rs desktop/assets/auto_benchmark.py migration-v6/audio/src/dsp.rs migration-v6/audio/src/fft.rs desktop/assets/desktop.py desktop/assets/native_output.py desktop/assets/test_native_output.py migration-v6/audio/src/audio.rs migration-v6/audio/src/main.rs migration-v6/audio/src/session.rs desktop/main.go desktop/assets/app.js desktop/assets/windows_identity.py desktop/assets/test_auto_benchmark.py .github/workflows/ci-major-v6.yml Install-Major-Branch.ps1 major-v6
G commit -m 'Relay 6.0.0-alpha.3.0 native backend experiment'
if ($Push) { G push -u origin major-v6 }
Write-Host 'Created major-v6. Original audio-halo-v6 and other branches unchanged.'
