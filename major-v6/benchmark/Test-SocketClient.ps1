param([int]$Port,[string]$Token)
$ErrorActionPreference='Stop'
. "$PSScriptRoot/Telemetry.ps1"
Set-StrictMode -Version 2.0
Add-Type -Path "$PSScriptRoot/SocketIpc.cs"
$source=Get-Content "$PSScriptRoot/Automatic.ps1" -Raw
$tokens=$null;$errors=$null;$ast=[System.Management.Automation.Language.Parser]::ParseInput($source,[ref]$tokens,[ref]$errors)
if($errors){throw ($errors|Out-String)}
$block=$ast.Find({param($a) $a -is [System.Management.Automation.Language.FunctionDefinitionAst] -and $a.Name -eq 'Invoke-Relay'},$true)
. ([scriptblock]::Create($block.Extent.Text))
$script:id=[long]0;$script:ipcPort=$Port;$ipcSecret=$Token;$launcher=[pscustomobject]@{HasExited=$false}
for($i=1;$i -le 1000;$i++){ $r=Invoke-Relay status;if($r.count -ne $i){throw "Lost/duplicate response $i"} }
$r=Invoke-Relay seek slow 8
if($r.count -ne 1001){throw 'Delayed command replayed incorrectly'}
Write-Host 'Actual PowerShell 5.1 runner/C# TCP client: 1000 requests plus delayed response/retry passed'
