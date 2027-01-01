$ErrorActionPreference='Stop'
. "$PSScriptRoot/Core.ps1"
. "$PSScriptRoot/Telemetry.ps1"
function Check([bool]$ok,[string]$name){if(!$ok){throw "FAIL: $name"};Write-Host "PASS: $name"}
$default=& "$PSScriptRoot/Automatic.ps1" -SelfTest
Check ($default -eq (Join-Path $PSScriptRoot 'reports')) 'PS5.1 default output path after parameter binding'
$explicit=& "$PSScriptRoot/Automatic.ps1" -SelfTest -OutputDir 'custom'
Check ($explicit -eq 'custom') 'Explicit directory retained'
$ids=@{123='123:456'}
foreach($kind in @('Utilization Percentage','Dedicated Usage','Shared Usage')){
 $counter=[pscustomobject]@{InstanceName='pid_123_luid_0x1_eng_0';Path="\counter\$kind";Status=0;CookedValue=5}
 $v=Convert-GpuCounter $counter $ids;Check ($v.pid -eq 123 -and $v.identity -eq '123:456') "GPU owner retained: $kind"
}
$counter.InstanceName='pid_124_luid_0x1_eng_0';Check ($null -eq (Convert-GpuCounter $counter $ids)) 'Untracked GPU PID excluded'
$counter.InstanceName='pid_123_luid_0x1_eng_0';$counter.Status=1;Check ($null -eq (Convert-GpuCounter $counter $ids)) 'GPU bad status excluded'
$good=@(0..12|ForEach-Object{[pscustomobject]@{elapsed_seconds=$_;memory_complete=$true;cpu_complete=($_ -gt 0)}})
Check ((Get-Coverage $good 12).ok) 'Complete 12-second phase accepted'
Check (!(Get-Coverage @($good[0],$good[7],$good[12]) 12).ok) 'Sparse historical pattern rejected'
Check (!(Get-Coverage $good[0..8] 12).ok) 'Short phase rejected'
Check (!(Get-Coverage @() 12).ok) 'Empty phase rejected'
$warm=0;$script:lastState=$null;$script:seekCount=0;$script:prepareCount=0
# Exercise real Start-Phase function body with injected transient IPC failure.
$source=Get-Content "$PSScriptRoot/Automatic.ps1" -Raw
$tokens=$null;$errors=$null;$ast=[System.Management.Automation.Language.Parser]::ParseInput($source,[ref]$tokens,[ref]$errors)
$block=$ast.Find({param($a) $a -is [System.Management.Automation.Language.FunctionDefinitionAst] -and $a.Name -eq 'Start-Phase'},$true)
. ([scriptblock]::Create($block.Extent.Text))
function Wait-Valid([int]$Timeout,[switch]$AfterSeek){[pscustomobject]@{valid=$true;time=10}}
function Invoke-Relay([string]$Action,[string]$Phase){switch($Action){'prepare'{$script:prepareCount++};'seek'{$script:seekCount++;[pscustomobject]@{accepted=($script:seekCount -gt 1);status=@{valid=$false}}};'measure'{[pscustomobject]@{status=@{valid=$true}}}}}
$ready=Start-Phase 'halo_browser'
Check ($ready.status.valid -and $script:seekCount -eq 2 -and $script:prepareCount -eq 1) 'Transient seek rejection recovered without reloading track'
function Invoke-Relay([string]$Action,[string]$Phase){if($Action -eq 'seek'){[pscustomobject]@{accepted=$false;status=@{valid=$false}}}}
$threw=$false;try{$null=Start-Phase 'halo_browser'}catch{$threw=$true}
Check $threw 'Permanent seek rejection fails after bounded retries'
$old=@([pscustomobject]@{id='a';status='completed'},[pscustomobject]@{id='b';status='failed'},[pscustomobject]@{id='c';status='completed'})
$pending=@(Get-PendingPhases @('a','b','c') $old)
Check ($pending.Count -eq 1 -and $pending[0] -eq 'b') 'Only failed phase is retried'
$new=[pscustomobject]@{id='b';status='completed';previous_attempt=$old[1]}
$merged=@(Update-PhaseResults $old $new)
Check ($merged.Count -eq 3 -and $merged[0] -eq $old[0] -and $merged[2] -eq $old[2] -and $merged[1].previous_attempt.status -eq 'failed') 'Successful phases preserved; failed attempt retained'
Check (@(Get-PendingPhases @('a','b','c') $merged).Count -eq 0) 'No completed phase repeated'

