Set-StrictMode -Version 2.0
function Get-Key($Row) {
    if ($null -eq $Row.Created) { return $null }
    return ('{0}:{1}' -f $Row.Pid,$Row.Created)
}
function Resolve-Tree {
    param([object[]]$Rows,[hashtable]$Known)
    $byPid=@{}; $selected=@{}; $uncertain=@{}
    foreach($r in $Rows) {
        $byPid[[int]$r.Pid]=$r
        $key=Get-Key $r
        if($null -ne $key -and $Known.ContainsKey($key)) {$selected[[int]$r.Pid]=$r}
    }
    # Follow live, age-validated edges; previously observed descendants stay tracked
    # when their launcher exits. Never adopt a reused PID by PID alone.
    do {
        $before=$selected.Count
        foreach($r in $Rows) {
            if($selected.ContainsKey([int]$r.Pid) -or !$selected.ContainsKey([int]$r.Parent)){continue}
            $parent=$selected[[int]$r.Parent]
            if($null -eq $r.Created){$uncertain[[int]$r.Pid]=$true;continue}
            if([long]$r.Created -lt [long]$parent.Created){continue}
            $key=Get-Key $r
            $selected[[int]$r.Pid]=$r
            $Known[$key]=$true
        }
    } while($before -ne $selected.Count)
    [pscustomobject]@{Rows=@($selected.Values | Sort-Object Pid);UnverifiedChildren=$uncertain.Count}
}
function New-Sample {
    param($Tree,[hashtable]$Previous,[double]$At,[double]$PriorAt,[int]$Cpus,[string[]]$RootKeys,[double]$CaptureMs)
    $next=@{}; $proc=@();$cpuCount=0;$memCount=0;$cpuSum=0.0;$private=0.0;$working=0.0
    $dt=$At-$PriorAt
    foreach($r in $Tree.Rows) {
        $key=Get-Key $r; $pct=$null
        $next[$key]=$r
        if($dt -gt 0 -and $Previous.ContainsKey($key) -and $null -ne $r.Cpu -and $null -ne $Previous[$key].Cpu) {
            $delta=[long]$r.Cpu-[long]$Previous[$key].Cpu
            if($delta -ge 0){$pct=100.0*$delta/10000000.0/$dt/$Cpus;$cpuSum+=$pct;$cpuCount++}
        }
        if($null -ne $r.PrivateBytes -and $null -ne $r.WorkingBytes) {
            $private+=[double]$r.PrivateBytes;$working+=[double]$r.WorkingBytes;$memCount++
        }
        $proc+= [pscustomobject]@{identity=$key;pid=$r.Pid;parent_pid=$r.Parent;name=$r.Name;creation_filetime=[string]$r.Created;private_bytes=$r.PrivateBytes;working_bytes=$r.WorkingBytes;cpu_total_100ns=$r.Cpu;cpu_machine_pct=$pct}
    }
    $exited=0;foreach($k in $Previous.Keys){if(!$next.ContainsKey($k)){$exited++}}
    $rootCount=0;foreach($k in $RootKeys){if($next.ContainsKey($k)){$rootCount++}}
    $n=$next.Count
    $sample=[pscustomobject]@{
        elapsed_seconds=[Math]::Round($At,4);interval_seconds=if($dt -gt 0){$dt}else{$null}
        capture_ms=$CaptureMs;process_count=$n;roots_alive=$rootCount;unverified_children=$Tree.UnverifiedChildren
        exited_since_prior=$exited;memory_measured_count=$memCount;cpu_measured_count=$cpuCount
        memory_complete=($n -gt 0 -and $memCount -eq $n -and $Tree.UnverifiedChildren -eq 0)
        cpu_complete=($n -gt 0 -and $cpuCount -eq $n -and $exited -eq 0 -and $Tree.UnverifiedChildren -eq 0)
        private_bytes=if($memCount -gt 0){$private}else{$null}
        working_bytes=if($memCount -gt 0){$working}else{$null}
        cpu_machine_pct=if($cpuCount -gt 0){$cpuSum}else{$null}
        processes=$proc
    }
    [pscustomobject]@{Sample=$sample;Previous=$next}
}
function Get-Stats {
    param([object[]]$Values)
    $v=@($Values | Where-Object {$null -ne $_} | ForEach-Object {[double]$_})
    if($v.Count -eq 0){return $null}
    $s=@($v | Sort-Object);$n=$s.Count
    $mid=[int][Math]::Floor($n/2)
    $med=if($n%2 -eq 0){($s[$mid-1]+$s[$mid])/2}else{$s[$mid]}
    [pscustomobject]@{count=$n;mean=($v|Measure-Object -Average).Average;median=$med;p95=$s[[Math]::Max(0,[int][Math]::Ceiling(.95*$n)-1)];peak=$s[$n-1];min=$s[0];first=$v[0];last=$v[$n-1];change=$v[$n-1]-$v[0]}
}
function Get-Breakdown {
    param([object[]]$Samples,[string]$Field)
    $series=@{}
    foreach($s in $Samples){
        $groups=@{}
        foreach($p in $s.processes){
            $k=[string]$p.$Field
            if(!$groups.ContainsKey($k)){$groups[$k]=@()}
            $groups[$k]+= $p
        }
        foreach($k in $groups.Keys) {
            $g=$groups[$k];if(!$series.ContainsKey($k)){$series[$k]=[Collections.Generic.List[object]]::new()}
            $mem=@($g|Where-Object {$null -ne $_.private_bytes -and $null -ne $_.working_bytes})
            $cpu=@($g|Where-Object {$null -ne $_.cpu_machine_pct})
            $item=[pscustomobject]@{
                name=$g[0].name;identity=if($Field -eq 'identity'){$k}else{$null}
                members=$g.Count
                private_mib=if($mem.Count){($mem|Measure-Object private_bytes -Sum).Sum/1MB}else{$null}
                working_mib=if($mem.Count){($mem|Measure-Object working_bytes -Sum).Sum/1MB}else{$null}
                cpu_pct=if($cpu.Count){($cpu|Measure-Object cpu_machine_pct -Sum).Sum}else{$null}
            };$series[$k].Add($item)
        }
    }
    foreach($k in ($series.Keys|Sort-Object)){
        $g=$series[$k]
        [pscustomobject]@{key=$k;name=$g[0].name;observed_samples=$g.Count;max_concurrent=($g|Measure-Object members -Maximum).Maximum;private_mib=Get-Stats @($g|ForEach-Object {$_.private_mib});working_mib=Get-Stats @($g|ForEach-Object {$_.working_mib});cpu_machine_pct=Get-Stats @($g|ForEach-Object {$_.cpu_pct})}
    }
}
function Summarize-Phase {
    param([object[]]$Samples)
    [pscustomobject]@{
        sample_count=$Samples.Count;memory_complete_samples=@($Samples|Where-Object memory_complete).Count;cpu_complete_samples=@($Samples|Where-Object cpu_complete).Count
        private_mib=Get-Stats @($Samples|ForEach-Object {if($null -ne $_.private_bytes){$_.private_bytes/1MB}})
        working_mib=Get-Stats @($Samples|ForEach-Object {if($null -ne $_.working_bytes){$_.working_bytes/1MB}})
        cpu_machine_pct=Get-Stats @($Samples|ForEach-Object {$_.cpu_machine_pct})
        capture_ms=Get-Stats @($Samples|ForEach-Object {$_.capture_ms})
        process_count=Get-Stats @($Samples|ForEach-Object {$_.process_count})
        by_name=@(Get-Breakdown $Samples 'name')
        by_identity=@(Get-Breakdown $Samples 'identity')
    }
}
function Save-Json {
    param($Value,[string]$Path)
    $tmp=$Path+'.'+[Guid]::NewGuid().ToString('N')+'.tmp'
    $backup=$tmp+'.bak'
    try {
        [IO.File]::WriteAllText($tmp,($Value|ConvertTo-Json -Depth 24),[Text.UTF8Encoding]::new($false))
        for($attempt=0; $attempt -lt 8; $attempt++) {
            try {
                if([IO.File]::Exists($Path)){[IO.File]::Replace($tmp,$Path,$backup)}else{[IO.File]::Move($tmp,$Path)}
                return
            } catch {
                $cause=$_.Exception.GetBaseException()
                if(!($cause -is [IO.IOException]) -or $attempt -eq 7){throw}
                Start-Sleep -Milliseconds (20*($attempt+1))
            }
        }
    } finally {
        foreach($leftover in @($tmp,$backup)){if([IO.File]::Exists($leftover)){try{[IO.File]::Delete($leftover)}catch{}}}
    }
}


function Get-Coverage([object[]]$Samples,[int]$Seconds){
 $m=@($Samples|Where-Object memory_complete).Count;$c=@($Samples|Where-Object cpu_complete).Count
 $span=if($Samples.Count -gt 1){$Samples[-1].elapsed_seconds-$Samples[0].elapsed_seconds}else{0}
 $needed=[int][Math]::Ceiling(.75*$Seconds)
 [pscustomobject]@{ok=($m -ge $needed -and $c -ge $needed -and $span -ge ($Seconds-2));memory_samples=$m;cpu_samples=$c;required_each=$needed;span_seconds=$span}
}
function Convert-GpuCounter($Counter,[hashtable]$Identities){
 $match=[regex]::Match([string]$Counter.InstanceName,'^pid_(\d+)_','IgnoreCase')
 if(!$match.Success -or $Counter.Status -ne 0){return}
 $owner=[int]$match.Groups[1].Value
 if($owner -le 0 -or !$Identities.ContainsKey($owner)){return}
 $kind=switch -Regex ([string]$Counter.Path){'utilization percentage$'{'engine_pct';break};'dedicated usage$'{'dedicated_bytes';break};'shared usage$'{'shared_bytes';break};default{$null}}
 if(!$kind -or [double]::IsNaN($Counter.CookedValue) -or [double]::IsInfinity($Counter.CookedValue) -or $Counter.CookedValue -lt 0){return}
 [pscustomobject]@{pid=$owner;identity=$Identities[$owner];instance=$Counter.InstanceName;kind=$kind;value=$Counter.CookedValue}
}

function Read-SharedJson([string]$Path){
    $stream=[IO.File]::Open($Path,[IO.FileMode]::Open,[IO.FileAccess]::Read,([IO.FileShare]::ReadWrite -bor [IO.FileShare]::Delete))
    try {
        $reader=[IO.StreamReader]::new($stream)
        try { $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
    } finally { $stream.Dispose() }
}
function Publish-GpuTarget($Value,[string]$Path){
    try { Save-Json $Value $Path } catch { Write-Warning ('GPU target update skipped: '+$_.Exception.Message) }
}
function Get-PendingPhases([string[]]$Phases,[object[]]$Results){
 foreach($phase in $Phases){
  if(!@($Results|Where-Object {$_.id -eq $phase -and $_.status -eq 'completed'}).Count){$phase}
 }
}
function Update-PhaseResults([object[]]$Results,$Result){
 $found=$false
 foreach($old in $Results){
  if($old.id -eq $Result.id){$Result;$found=$true}else{$old}
 }
 if(!$found){$Result}
}
