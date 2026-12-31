param([switch]$Release)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
if (-not (Get-Command cargo -ErrorAction SilentlyContinue)) {
    throw 'Cargo not found. Install the official Rust stable MSVC toolchain (rustup.rs), and the Visual Studio C++ desktop workload, then reopen PowerShell.'
}
cargo test --manifest-path core/Cargo.toml
if ($LASTEXITCODE -ne 0) { throw 'Core tests failed' }
cargo run --manifest-path core/Cargo.toml --release --example benchmark
if ($LASTEXITCODE -ne 0) { throw 'Benchmark failed' }
$buildArgs=@('build','--manifest-path','desktop/Cargo.toml')
cargo test --manifest-path desktop/Cargo.toml
if ($LASTEXITCODE -ne 0) { throw 'Desktop tests failed' }
if ($Release) { $buildArgs += '--release' }
& cargo @buildArgs
if ($LASTEXITCODE -ne 0) { throw 'Desktop compilation failed' }
$profile=if($Release){'release'}else{'debug'}
$exe=Join-Path $PSScriptRoot "desktop\target\$profile\relay-native.exe"
if (-not (Test-Path -LiteralPath $exe)) {throw 'Expected executable missing'}
foreach ($name in @('Run-Glow.cmd','Run-WGPU.cmd','Setup-Codecs.ps1','Setup-Codecs.cmd')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $name) -Destination (Split-Path -Parent $exe)
}
Get-FileHash -LiteralPath $exe -Algorithm SHA256
Write-Output "Executable: $exe"
