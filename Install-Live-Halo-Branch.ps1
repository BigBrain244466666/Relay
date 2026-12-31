param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list live-halo-v6).Count -ne 0) { throw 'live-halo-v6 already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/renderer-v6) -ne '18024cbe2284ec3a0ef52dacafd184d0cf63ac59') { throw 'Unexpected Alpha 2.4 commit; refusing to overwrite.' }
G switch -c live-halo-v6 refs/heads/renderer-v6
$files=@('desktop/main.go','desktop/assets/app.js','desktop/assets/desktop.py','desktop/assets/windows_identity.py','desktop/assets/halo_live.py','desktop/assets/test_halo_live.py','.github/workflows/ci-live-halo-v6.yml','Install-Live-Halo-Branch.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'live-v6') -Destination $repo -Recurse
G add -- desktop/main.go desktop/assets/app.js desktop/assets/desktop.py desktop/assets/windows_identity.py desktop/assets/halo_live.py desktop/assets/test_halo_live.py .github/workflows/ci-live-halo-v6.yml Install-Live-Halo-Branch.ps1 live-v6
G commit -m 'Relay 6.0.0-alpha.2.5 live native Halo experiment'
if ($Push) { G push -u origin live-halo-v6 }
Write-Host 'Created live-halo-v6. Original renderer-v6 and other branches unchanged.'
