param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list audio-halo-v6).Count -ne 0) { throw 'audio-halo-v6 already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/perf-halo-v6) -ne '2982de116f82a79346a7ab2290a73bc1ce0bf3cf') { throw 'Unexpected Alpha 2.8 commit; refusing to overwrite.' }
G switch -c audio-halo-v6 refs/heads/perf-halo-v6
$files=@('desktop/assets/desktop.py','desktop/assets/native_output.py','desktop/assets/test_native_output.py','migration-v6/audio/src/audio.rs','migration-v6/audio/src/main.rs','migration-v6/audio/src/session.rs','desktop/main.go','desktop/assets/app.js','desktop/assets/windows_identity.py','desktop/assets/test_auto_benchmark.py','.github/workflows/ci-audio-halo-v6.yml','Install-Audio-Halo-Branch.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'audio-v6') -Destination $repo -Recurse
G add -- desktop/assets/desktop.py desktop/assets/native_output.py desktop/assets/test_native_output.py migration-v6/audio/src/audio.rs migration-v6/audio/src/main.rs migration-v6/audio/src/session.rs desktop/main.go desktop/assets/app.js desktop/assets/windows_identity.py desktop/assets/test_auto_benchmark.py .github/workflows/ci-audio-halo-v6.yml Install-Audio-Halo-Branch.ps1 audio-v6
G commit -m 'Relay 6.0.0-alpha.2.9 native audio experiment'
if ($Push) { G push -u origin audio-halo-v6 }
Write-Host 'Created audio-halo-v6. Original perf-halo-v6 and other branches unchanged.'
