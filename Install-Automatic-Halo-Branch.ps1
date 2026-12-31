param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list automatic-halo-v6).Count -ne 0) { throw 'automatic-halo-v6 already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/integrated-halo-v6) -ne '24fde7607dba742d0950010ffac06d7a86a4f5ee') { throw 'Unexpected Alpha 2.7 commit; refusing to overwrite.' }
G switch -c automatic-halo-v6 refs/heads/integrated-halo-v6
$files=@('desktop/main.go','desktop/assets/app.js','desktop/assets/windows_identity.py','desktop/assets/desktop.py','desktop/assets/auto_benchmark.py','desktop/assets/test_auto_benchmark.py','.github/workflows/ci-automatic-halo-v6.yml','Install-Automatic-Halo-Branch.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'automatic-v6') -Destination $repo -Recurse
G add -- desktop/main.go desktop/assets/app.js desktop/assets/windows_identity.py desktop/assets/desktop.py desktop/assets/auto_benchmark.py desktop/assets/test_auto_benchmark.py .github/workflows/ci-automatic-halo-v6.yml Install-Automatic-Halo-Branch.ps1 automatic-v6
G commit -m 'Relay 6.0.0-alpha.2.7.1 automatic benchmark'
if ($Push) { G push -u origin automatic-halo-v6 }
Write-Host 'Created automatic-halo-v6. Original integrated-halo-v6 and other branches unchanged.'
