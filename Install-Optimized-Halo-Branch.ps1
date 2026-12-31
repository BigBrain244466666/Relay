param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list optimized-halo-v6).Count -ne 0) { throw 'optimized-halo-v6 already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/live-halo-v6) -ne '29f4585384876918d64853f393c9578a23ba6bcd') { throw 'Unexpected Alpha 2.5 commit; refusing to overwrite.' }
G switch -c optimized-halo-v6 refs/heads/live-halo-v6
$files=@('desktop/main.go','desktop/assets/app.js','desktop/assets/windows_identity.py','desktop/assets/halo_live.py','desktop/assets/test_halo_direct.py','.github/workflows/ci-optimize-halo-v6.yml','Install-Optimized-Halo-Branch.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'optimized-v6') -Destination $repo -Recurse
G add -- desktop/main.go desktop/assets/app.js desktop/assets/windows_identity.py desktop/assets/halo_live.py desktop/assets/test_halo_direct.py .github/workflows/ci-optimize-halo-v6.yml Install-Optimized-Halo-Branch.ps1 optimized-v6
G commit -m 'Relay 6.0.0-alpha.2.6 optimized Halo experiment'
if ($Push) { G push -u origin optimized-halo-v6 }
Write-Host 'Created optimized-halo-v6. Original live-halo-v6 and other branches unchanged.'
