param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list integrated-halo-v6).Count -ne 0) { throw 'integrated-halo-v6 already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/optimized-halo-v6) -ne '2a2c64633f020cf6b2775dc4dfd723fc51e15862') { throw 'Unexpected Alpha 2.6 commit; refusing to overwrite.' }
G switch -c integrated-halo-v6 refs/heads/optimized-halo-v6
$files=@('desktop/main.go','desktop/assets/app.js','desktop/assets/windows_identity.py','desktop/assets/halo_live.py','.github/workflows/ci-integrated-halo-v6.yml','Install-Integrated-Halo-Branch.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'integrated-v6') -Destination $repo -Recurse
G add -- desktop/main.go desktop/assets/app.js desktop/assets/windows_identity.py desktop/assets/halo_live.py .github/workflows/ci-integrated-halo-v6.yml Install-Integrated-Halo-Branch.ps1 integrated-v6
G commit -m 'Relay 6.0.0-alpha.2.7 integrated Halo experiment'
if ($Push) { G push -u origin integrated-halo-v6 }
Write-Host 'Created integrated-halo-v6. Original optimized-halo-v6 and other branches unchanged.'
