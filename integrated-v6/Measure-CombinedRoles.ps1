param(
    [Parameter(Mandatory=$true)][int]$RootPid,
    [ValidateRange(5,1800)][int]$Seconds=60,
    [string]$OutputFile, [switch]$GpuCounters
)
$ErrorActionPreference='Stop'
if (!$OutputFile) {$OutputFile=Join-Path $PWD ('relay-webview-roles-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'.json')}
$root=Get-Process -Id $RootPid
$rootStart=$root.StartTime.ToUniversalTime().Ticks
$clock=[Diagnostics.Stopwatch]::StartNew()
$samples=New-Object 'System.Collections.Generic.List[object]'
$previous=@{}
$logical=[Environment]::ProcessorCount
while ($clock.Elapsed.TotalSeconds -lt $Seconds) {
    $now=$clock.Elapsed.TotalSeconds
    try {if ((Get-Process -Id $RootPid -ErrorAction Stop).StartTime.ToUniversalTime().Ticks -ne $rootStart) {break}} catch {break}
    try {$rows=@(Get-CimInstance Win32_Process -ErrorAction Stop)} catch {throw "Cannot access Windows process inventory (CIM). Run in an ordinary Windows PowerShell session: $($_.Exception.Message)"}
    $byPid=@{}
    foreach($row in $rows){$byPid[[int]$row.ProcessId]=$row}
    $members=@{$RootPid=$true}
    # Only accept a parent that existed before the child, protecting against stale/reused parent PIDs.
    do {
        $changed=$false
        foreach($row in $rows){
            $id=[int]$row.ProcessId;$parent=[int]$row.ParentProcessId
            if(!$members.ContainsKey($id) -and $members.ContainsKey($parent) -and $byPid.ContainsKey($parent) -and $row.CreationDate -ge $byPid[$parent].CreationDate){
                $members[$id]=$true;$changed=$true
            }
        }
    } while($changed)
    $next=@{};$records=New-Object 'System.Collections.Generic.List[object]'
    foreach($id in $members.Keys){
        if(!$byPid.ContainsKey($id)){continue}
        $row=$byPid[$id]
        try {
            $proc=Get-Process -Id $id -ErrorAction Stop
            $created=$proc.StartTime.ToUniversalTime()
            if([Math]::Abs(($created-$row.CreationDate.ToUniversalTime()).TotalSeconds) -gt 2){continue}
            $key="$id/$($created.Ticks)";$cpu=$null
            if($previous.ContainsKey($key)){
                $old=$previous[$key];$dt=$now-$old.time;$delta=$proc.CPU-$old.cpu
                if($dt -gt 0 -and $delta -ge 0){$cpu=100*$delta/$dt/$logical}
            }
            $next[$key]=@{time=$now;cpu=$proc.CPU}
            $role='other'
            if($row.Name -ieq 'relay-halo-live.exe'){$role='native-halo'}
            if($row.Name -ieq 'msedgewebview2.exe'){
                $role='browser-or-unspecified'
                if($row.CommandLine -match '(?:^|\s)--type=([a-zA-Z0-9_-]+)'){
                    $role=switch($Matches[1]){'renderer'{'renderer'} 'gpu-process'{'gpu-process'} 'utility'{'utility'} default{'other-webview'}}
                }
            }
            $records.Add([pscustomobject]@{pid=$id;creation_ticks=$created.Ticks;name=$row.Name;role=$role;private_mib=$proc.PrivateMemorySize64/1MB;working_mib=$proc.WorkingSet64/1MB;cpu_machine_pct=$cpu})
        }catch{continue}
    }
    $gpu=$null
    if($GpuCounters){
        try{
            $pidSet=@{};foreach($rec in $records){$pidSet[[int]$rec.pid]=$true}
            $counter=Get-Counter -Counter '\GPU Process Memory(*)\Dedicated Usage','\GPU Process Memory(*)\Shared Usage','\GPU Engine(*)\Utilization Percentage' -ErrorAction Stop
            $gpu=@(foreach($v in $counter.CounterSamples){
                if($v.InstanceName -match '^pid_(\d+)_' -and $pidSet.ContainsKey([int]$Matches[1]) -and $v.Status -eq 0){
                    [pscustomobject]@{pid=[int]$Matches[1];instance=$v.InstanceName;kind=if($v.Path -match 'utilization percentage$'){'engine_pct'}elseif($v.Path -match 'dedicated usage$'){'dedicated_bytes'}else{'shared_bytes'};value=$v.CookedValue}
                }
            })
        }catch{$gpu=$null}
    }
    $samples.Add([pscustomobject]@{elapsed_s=$now;processes=@($records.ToArray());gpu_counters=$gpu})
    $previous=$next
    Start-Sleep -Milliseconds 1000
}
$report=[ordered]@{schema='relay-webview-gpu-roles-3';gpu_requested=[bool]$GpuCounters;root_pid=$RootPid;logical_processors=$logical;seconds=$clock.Elapsed.TotalSeconds;notes='Observed current descendants; short-lived or reparented processes may be missed. Private memory is process private commit, not GPU VRAM or JS heap. Shared working set may double count. Command lines are inspected only to classify roles and never emitted. Optional WDDM GPU counters are best-effort per adapter/process, not guaranteed available or a measure of exclusive physical VRAM. Do not sum blindly across adapters.';samples=@($samples.ToArray())}
$report | ConvertTo-Json -Depth 7 | Set-Content -LiteralPath $OutputFile -Encoding UTF8
Write-Host "Report: $OutputFile"
