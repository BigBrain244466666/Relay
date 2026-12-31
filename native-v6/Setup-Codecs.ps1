param([switch]$CheckOnly, [switch]$Launch)
$ErrorActionPreference = 'Stop'
function Get-CodecTool([string]$Name) {
    $adjacent = Join-Path $PSScriptRoot "codecs\$Name.exe"
    if (Test-Path -LiteralPath $adjacent -PathType Leaf) { return $adjacent }
    $tool = Get-Command "$Name.exe" -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($tool) { return $tool.Source }
    return $null
}
function Test-Codecs {
    $ffmpeg = Get-CodecTool 'ffmpeg'
    $ffprobe = Get-CodecTool 'ffprobe'
    if (!$ffmpeg -or !$ffprobe) { return $false }
    & $ffmpeg -version | Select-Object -First 1 | Out-Host
    if ($LASTEXITCODE -ne 0) { return $false }
    & $ffprobe -version | Select-Object -First 1 | Out-Host
    return ($LASTEXITCODE -eq 0)
}
if (!(Test-Codecs)) {
    if ($CheckOnly) { throw 'FFmpeg and FFprobe are required for WebM/Opus playback.' }
    Write-Host 'Relay needs FFmpeg and FFprobe for WebM/Opus. Ordinary native codecs do not require them.'
    $answer = Read-Host 'Install Gyan.FFmpeg with Windows Package Manager? [y/N]'
    if ($answer -notmatch '^[Yy]$') { Write-Host 'Skipped installation.'; exit 0 }
    if (!(Get-Command winget.exe -ErrorAction SilentlyContinue)) { throw 'WinGet unavailable. Install FFmpeg from https://ffmpeg.org/download.html and add bin to PATH.' }
    & winget.exe install --id Gyan.FFmpeg --exact --source winget
    if ($LASTEXITCODE -ne 0) { throw "WinGet installation failed ($LASTEXITCODE)." }
    $machine = [Environment]::GetEnvironmentVariable('Path','Machine')
    $user = [Environment]::GetEnvironmentVariable('Path','User')
    $env:Path = "$env:Path;$machine;$user"
    if (!(Test-Codecs)) { throw 'Installed codecs not visible yet. Open a new terminal or sign out and in, then rerun Setup-Codecs.' }
}
Write-Host 'FFmpeg and FFprobe are ready.'
if ($Launch) {
    $relay = Join-Path $PSScriptRoot 'relay-native.exe'
    if (!(Test-Path -LiteralPath $relay -PathType Leaf)) { throw 'relay-native.exe is not beside this setup script.' }
    Start-Process -FilePath $relay
}
