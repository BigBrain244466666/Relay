param([Parameter(Mandatory=$true)][string]$Executable)
$ErrorActionPreference = 'Stop'
$exe = (Resolve-Path $Executable).Path
$metadata = (Get-Item $exe).VersionInfo
if ($metadata.FileDescription -ne 'Relay Music' -or $metadata.ProductName -ne 'Relay Music') { throw 'Invalid Relay executable metadata' }
$version = (Get-Content "$PSScriptRoot/assets/release.json" | ConvertFrom-Json).version
if ($metadata.ProductVersion -ne $version) { throw 'Invalid executable version' }
$env:RELAY_TEST_EXE = $exe
$env:RELAY_TEST_LINK_DIR = Join-Path $env:TEMP ('relay-shell-test-' + [guid]::NewGuid())
try {
    python -c "import sys,os;sys.path.insert(0,r'$PSScriptRoot/assets');from windows_identity import register_start_shortcut;register_start_shortcut(os.environ['RELAY_TEST_EXE'],os.environ['RELAY_TEST_LINK_DIR'])"
    if ($LASTEXITCODE -ne 0) { throw 'Shell registration failed' }
    $link = Join-Path $env:RELAY_TEST_LINK_DIR 'Relay Music.lnk'
    $shell = New-Object -ComObject WScript.Shell
    $shortcut = $shell.CreateShortcut($link)
    if ($shortcut.TargetPath -ne $exe) { throw 'Incorrect shortcut target' }
    $explorer = New-Object -ComObject Shell.Application
    $item = $explorer.NameSpace($env:RELAY_TEST_LINK_DIR).ParseName('Relay Music.lnk')
    if ($item.ExtendedProperty('System.AppUserModel.ID') -ne 'RelayMusic.Desktop.Player') { throw 'Incorrect application identity' }
    Write-Host 'Windows executable metadata and ShellLink application identity verified.'
} finally {
    if (Test-Path $env:RELAY_TEST_LINK_DIR) { Remove-Item -LiteralPath $env:RELAY_TEST_LINK_DIR -Recurse -Force }
}
