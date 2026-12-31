param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list reliable-halo-v6).Count -ne 0) { throw 'reliable-halo-v6 already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/automatic-halo-v6) -ne '965f576d5900706d99b26c54e9e5887c13573048') { throw 'Unexpected Alpha 2.7.1 commit; refusing to overwrite.' }
G switch -c reliable-halo-v6 refs/heads/automatic-halo-v6
$files=@('desktop/main.go','desktop/assets/app.js','desktop/assets/windows_identity.py','automatic-v6/test-auto.cjs','integrated-v6/test-integrated.cjs','.github/workflows/ci-reliable-halo-v6.yml','Install-Reliable-Halo-Branch.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'reliable-v6') -Destination $repo -Recurse
G add -- desktop/main.go desktop/assets/app.js desktop/assets/windows_identity.py automatic-v6/test-auto.cjs integrated-v6/test-integrated.cjs .github/workflows/ci-reliable-halo-v6.yml Install-Reliable-Halo-Branch.ps1 reliable-v6
G commit -m 'Relay 6.0.0-alpha.2.7.2 benchmark reliability'
if ($Push) { G push -u origin reliable-halo-v6 }
Write-Host 'Created reliable-halo-v6. Original automatic-halo-v6 and other branches unchanged.'
