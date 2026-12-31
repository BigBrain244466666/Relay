param([Parameter(Mandatory=$true)][int]$RootPid,[int]$Seconds=60,[string]$Output='relay-migration-tree.json')
$ErrorActionPreference='Stop'
$rows=@()
$watch=[Diagnostics.Stopwatch]::StartNew()
$prev=@{}
for ($i=0;$i -lt $Seconds;$i++) {
    $all=Get-CimInstance Win32_Process
    $ids=[Collections.Generic.HashSet[int]]::new()
    [void]$ids.Add($RootPid)
    do {
        $before=$ids.Count
        foreach ($p in $all) { if ($ids.Contains([int]$p.ParentProcessId)) {[void]$ids.Add([int]$p.ProcessId)} }
    } while ($ids.Count -ne $before)
    $procs=@(foreach ($p in $all) {
        if ($ids.Contains([int]$p.ProcessId)) {
            [pscustomobject]@{pid=$p.ProcessId;parent=$p.ParentProcessId;name=$p.Name;working=[uint64]$p.WorkingSetSize;private=[uint64]$p.PrivatePageCount;cpu100ns=([uint64]$p.KernelModeTime+[uint64]$p.UserModeTime);created=$p.CreationDate}
        }
    })
    $rows+= [pscustomobject]@{elapsed_ms=$watch.ElapsedMilliseconds;processes=$procs;working_sum=($procs|Measure-Object working -Sum).Sum;private_sum=($procs|Measure-Object private -Sum).Sum}
    Start-Sleep -Seconds 1
}
[pscustomobject]@{root=$RootPid;scope='observed descendants only; shared pages may be counted twice; short-lived processes may be missed';samples=$rows}|ConvertTo-Json -Depth 7|Set-Content -Encoding utf8 $Output
