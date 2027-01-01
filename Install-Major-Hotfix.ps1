param([Parameter(Mandatory=$true)][string]$Repository,[switch]$Push)
$ErrorActionPreference='Stop'
$repo=(Resolve-Path -LiteralPath $Repository).Path
function G { & git -C $repo @args; if ($LASTEXITCODE -ne 0) { throw "Git failed: $args" } }
if (@(G status --porcelain).Count -ne 0) { throw 'Commit or stash existing work first.' }
if (@(G branch --list major-v6-hotfix).Count -ne 0) { throw 'major-v6-hotfix already exists; refusing to replace it.' }
if ((G rev-parse refs/heads/major-v6) -ne '55592064efe19f000561c45ec33e952d9eca71f5') { throw 'Unexpected Alpha 3.0 base; refusing to overwrite.' }
G switch -c major-v6-hotfix refs/heads/major-v6
$files=@('desktop/assets/app.js','desktop/assets/desktop.py','desktop/assets/native_output.py','desktop/assets/auto_benchmark.py','desktop/assets/test_native_output.py','desktop/assets/test_auto_benchmark.py','desktop/main.go','.github/workflows/ci-major-v6-hotfix.yml','Install-Major-Hotfix.ps1')
foreach ($f in $files) {
    $target=Join-Path $repo $f
    New-Item -ItemType Directory -Force (Split-Path -Parent $target) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $f) -Destination $target
}
Copy-Item -Path (Join-Path $PSScriptRoot 'major-v6/*') -Destination (Join-Path $repo 'major-v6') -Recurse -Force
G add -- @files major-v6
G commit -m 'Relay Alpha 3.0.1 native bridge and benchmark recovery'
if ($Push) { G push -u origin major-v6-hotfix }
Write-Host 'Created major-v6-hotfix. Original branches and data unchanged.'
