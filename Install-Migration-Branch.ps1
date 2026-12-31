param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit/stash existing work first.' }
if (@(G branch --list migration-v6).Count -ne 0) { throw 'migration-v6 already exists; refusing to replace it.' }
if ((G rev-parse 'v5.21.2^{commit}') -ne 'bbc40ae2e925bf6b9bb699d35b4362538d8ec8b4') { throw 'Unexpected legacy tag; refusing to install.' }
G merge-base --is-ancestor 15a0a3e745f89f736536b85ab7527a0f3a4c7651 refs/heads/native-v6
G switch -c migration-v6 v5.21.2
$files=@('desktop/main.go','desktop/assets/desktop.py','desktop/assets/track_level.py','desktop/assets/windows_identity.py','desktop/assets/test_migration_audio.py','.github/workflows/ci-migration-v6.yml','.gitattributes','Install-Migration-Branch.ps1')
$hashes=Get-Content -Raw (Join-Path $PSScriptRoot 'migration-v6/frontend-hashes.json') | ConvertFrom-Json
$files+=@($hashes.PSObject.Properties.Name)
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'migration-v6') -Destination $repo -Recurse
G add -- desktop migration-v6 .github/workflows/ci-migration-v6.yml .gitattributes Install-Migration-Branch.ps1
G commit -m 'Relay 6.0.0-alpha.2.3 full application migration'
if ($Push) { G push -u origin migration-v6 }
Write-Host 'Created migration-v6 from the exact legacy tag. Existing branches are unchanged.'
