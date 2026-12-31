param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list renderer-v6).Count -ne 0) { throw 'renderer-v6 already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/migration-v6) -ne '87c9ab1ca76a7c31aaf94c95bb6682c243d6e57f') { throw 'Unexpected Alpha 2.3 commit; refusing to overwrite.' }
G switch -c renderer-v6 refs/heads/migration-v6
$files=@('desktop/main.go','desktop/assets/app.js','desktop/assets/windows_identity.py','.github/workflows/ci-renderer-v6.yml','Install-Renderer-Branch.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'renderer-v6') -Destination $repo -Recurse
G add -- desktop/main.go desktop/assets/app.js desktop/assets/windows_identity.py .github/workflows/ci-renderer-v6.yml Install-Renderer-Branch.ps1 renderer-v6
G commit -m 'Relay 6.0.0-alpha.2.4 isolated GPU renderer experiment'
if ($Push) { G push -u origin renderer-v6 }
Write-Host 'Created renderer-v6. Original migration and native branches unchanged.'
