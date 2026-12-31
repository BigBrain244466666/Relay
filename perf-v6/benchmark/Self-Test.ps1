$ErrorActionPreference='Stop'
. "$PSScriptRoot/Core.ps1"
$pass=0
function Check([bool]$Condition,[string]$Name){if(!$Condition){throw "FAIL: $Name"};Write-Host "PASS: $Name";$script:pass++}
function Row($Id,$Parent,$Created,$Cpu=0,$Memory=1048576,$Name='proc.exe'){
    [pscustomobject]@{Pid=$Id;Parent=$Parent;Created=$Created;Cpu=$Cpu;PrivateBytes=$Memory;WorkingBytes=$Memory;Name=$Name}
}
$known=@{'10:100'=$true}
$root=Row 10 1 100
$child=Row 11 10 110
$grand=Row 12 11 120
$other=Row 13 2 111
$older=Row 14 10 90
$unknown=Row 15 10 $null
$t=Resolve-Tree @($root,$child,$grand,$other,$older,$unknown) $known
Check ($t.Rows.Count -eq 3) 'tree and grandchild; unrelated and predating processes excluded'
Check ($t.UnverifiedChildren -eq 1) 'unreadable child counted separately'
$t2=Resolve-Tree @((Row 10 1 200),$child,$grand,(Row 16 10 210)) $known
Check ($t2.Rows.Count -eq 2 -and ($t2.Rows.Pid -notcontains 10) -and ($t2.Rows.Pid -notcontains 16)) 'PID reuse rejected; known orphan descendants retained'
$t=Resolve-Tree @($root,$child) $known
$a=New-Sample $t @{} 0 0 4 @('10:100') 1
Check ($null -eq $a.Sample.cpu_machine_pct -and $a.Sample.private_bytes -eq 2MB) 'initial sample lacks CPU delta; memory aggregates'
$t=Resolve-Tree @((Row 10 1 100 10000000),(Row 11 10 110 5000000)) $known
$b=New-Sample $t $a.Previous 1 0 4 @('10:100') 1
Check ([Math]::Abs($b.Sample.cpu_machine_pct-37.5) -lt 1e-8 -and $b.Sample.cpu_complete) 'CPU normalized: 1.5 core-seconds / 1 second / 4 cores'
$t=Resolve-Tree @((Row 10 1 100 15000000 $null),(Row 17 10 140 5000000)) $known
$c=New-Sample $t $b.Previous 2 1 4 @('10:100') 1
Check (!$c.Sample.cpu_complete -and !$c.Sample.memory_complete -and $c.Sample.exited_since_prior -eq 1 -and $c.Sample.cpu_measured_count -eq 1) 'new/exited processes and inaccessible memory flagged'
Check ($c.Sample.private_bytes -eq 1MB -and $c.Sample.cpu_machine_pct -eq 12.5) 'partial totals only include observed counters'
$s=Get-Stats @(1,2,3,4,100)
Check ($s.median -eq 3 -and $s.p95 -eq 100 -and $s.peak -eq 100 -and $s.mean -eq 22 -and $s.change -eq 99) 'percentiles, mean, peaks, growth'
Check ($null -eq (Get-Stats @())) 'empty stats return null'
$summary=Summarize-Phase @($a.Sample,$b.Sample,$c.Sample)
Check ($summary.sample_count -eq 3 -and $summary.memory_complete_samples -eq 2 -and $summary.cpu_complete_samples -eq 1 -and $summary.by_identity.Count -eq 3) 'phase summary / per-identity grouping'
# Live Toolhelp capture of this test process and an intentionally launched short-lived child.
Add-Type -Path "$PSScriptRoot/Native.cs"
$proc=Start-Process -FilePath powershell.exe -ArgumentList '-NoProfile','-NonInteractive','-Command','Start-Sleep -Seconds 6' -WindowStyle Hidden -PassThru
Start-Sleep -Milliseconds 500
$rows=[RelayBench.Native]::Snapshot()
$me=@($rows|Where-Object Pid -eq $PID)
Check ($me.Count -eq 1 -and $null -ne $me[0].PrivateBytes -and $null -ne $me[0].Cpu) 'live Windows private commit and CPU counters'
$liveKnown=@{};$liveKnown[(Get-Key $me[0])]=$true
$live=Resolve-Tree $rows $liveKnown
Check ($live.Rows.Pid -contains $proc.Id) 'live Windows child attribution'
Write-Host "All $pass checks passed."
