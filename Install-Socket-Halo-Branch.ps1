param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list socket-halo-v6).Count -ne 0) { throw 'socket-halo-v6 already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/reliable-halo-v6) -ne '64747fb802faa6e65651658a4d193014b000317d') { throw 'Unexpected Alpha 2.7.2 commit; refusing to overwrite.' }
G switch -c socket-halo-v6 refs/heads/reliable-halo-v6
$files=@('desktop/main.go','desktop/assets/app.js','desktop/assets/windows_identity.py','desktop/assets/auto_benchmark.py','desktop/assets/test_auto_benchmark.py','.github/workflows/ci-socket-halo-v6.yml','Install-Socket-Halo-Branch.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'socket-v6') -Destination $repo -Recurse
G add -- desktop/main.go desktop/assets/app.js desktop/assets/windows_identity.py desktop/assets/auto_benchmark.py desktop/assets/test_auto_benchmark.py .github/workflows/ci-socket-halo-v6.yml Install-Socket-Halo-Branch.ps1 socket-v6
G commit -m 'Relay 6.0.0-alpha.2.7.4 socket benchmark'
if ($Push) { G push -u origin socket-halo-v6 }
Write-Host 'Created socket-halo-v6. Original reliable-halo-v6 and other branches unchanged.'
