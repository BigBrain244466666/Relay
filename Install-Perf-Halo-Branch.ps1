param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list perf-halo-v6).Count -ne 0) { throw 'perf-halo-v6 already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/socket-halo-v6) -ne '010f1a1672dbc17f9c80db95f8bd3212e8f64f19') { throw 'Unexpected Alpha 2.7.4 commit; refusing to overwrite.' }
G switch -c perf-halo-v6 refs/heads/socket-halo-v6
$files=@('desktop/main.go','desktop/assets/app.js','desktop/assets/windows_identity.py','desktop/assets/test_auto_benchmark.py','.github/workflows/ci-perf-halo-v6.yml','Install-Perf-Halo-Branch.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'perf-v6') -Destination $repo -Recurse
G add -- desktop/main.go desktop/assets/app.js desktop/assets/windows_identity.py desktop/assets/test_auto_benchmark.py .github/workflows/ci-perf-halo-v6.yml Install-Perf-Halo-Branch.ps1 perf-v6
G commit -m 'Relay 6.0.0-alpha.2.8 browser math optimization'
if ($Push) { G push -u origin perf-halo-v6 }
Write-Host 'Created perf-halo-v6. Original socket-halo-v6 and other branches unchanged.'
