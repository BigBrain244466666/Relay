param([switch]$Release)
$ErrorActionPreference='Stop'
if (!(Get-Command cargo -ErrorAction SilentlyContinue)) { throw 'Install Rust stable with rustup and the MSVC C++ build tools first.' }
$env:RELAY_REQUIRE_FFMPEG='1'
& "$PSScriptRoot/Setup-Codecs.ps1" -CheckOnly
node --check "$PSScriptRoot/frontend/hybrid.js"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Push-Location "$PSScriptRoot/tools"
try {
    python -u -m unittest -v test_hybrid_contract test_export_legacy test_alpha20_session test_alpha14_streaming test_alpha21_duration
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally { Pop-Location }
cargo +stable test --manifest-path "$PSScriptRoot/core/Cargo.toml"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
cargo +stable test --manifest-path "$PSScriptRoot/src-tauri/Cargo.toml"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
if ($Release) {
    cargo +stable build --release --manifest-path "$PSScriptRoot/src-tauri/Cargo.toml"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    Write-Host "Executable: $PSScriptRoot/src-tauri/target/release/relay-hybrid.exe"
}
