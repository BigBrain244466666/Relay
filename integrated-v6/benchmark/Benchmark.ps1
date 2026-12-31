[CmdletBinding()]
param([int[]]$RootPid,[string]$Label,[string]$OutputDir=(Join-Path (Get-Location).Path 'reports'),[ValidateRange(1,60)][int]$IntervalSeconds=1,[ValidateRange(0,3600)][int]$UnattendedSeconds=0,[switch]$HaloAB,[switch]$PipelineAB,[switch]$IntegratedAB,[switch]$GpuCounters)
$ErrorActionPreference='Stop'
. "$PSScriptRoot/Core.ps1"
Add-Type -Path "$PSScriptRoot/Native.cs"
$cpus=[Environment]::ProcessorCount
$known=@{};$roots=@()
$initial=[RelayBench.Native]::Snapshot()
if(!$RootPid){
    Write-Host "RELAY PERFORMANCE BENCHMARK 1.0" -ForegroundColor Cyan
    Write-Host 'Open only the Relay version you want to test, then leave it running.'
    [void](Read-Host 'Press Enter when Relay is open')
    $initial=[RelayBench.Native]::Snapshot()
    $candidates=@($initial | Where-Object {$_.Name -match 'relay' -and $null -ne $_.Created} | Sort-Object Pid)
    if(!$candidates.Count){Write-Host 'No Relay-named processes detected. Use Task Manager > Details to find its launcher PID.'}
    else{
        Write-Host 'Possible roots (choose the top Relay launcher, not each WebView subprocess):'
        $candidates|Select-Object Pid,Parent,Name|Format-Table | Out-Host
    }
    $answer=Read-Host 'Enter launcher PID (multiple verified roots separated by commas if necessary)'
    $RootPid=@($answer -split '[, ]+' | Where-Object {$_} | ForEach-Object {[int]$_})
}
foreach($id in ($RootPid|Select-Object -Unique)){
    $r=@($initial|Where-Object Pid -eq $id)
    if($r.Count -ne 1 -or $null -eq $r[0].Created){throw "PID $id unavailable or not queryable; reopen Relay and retry."}
    $key=Get-Key $r[0];$known[$key]=$true
    $roots+=[pscustomobject]@{pid=$id;name=$r[0].Name;identity=$key}
}
if(!$roots.Count){throw 'No roots selected.'}
$rootKeys=@($roots|ForEach-Object {$_.identity})
if(!$Label){$Label=Read-Host 'Relay version / label (e.g. 5.21.2 or alpha.2.3)'}
if(!$Label){$Label='Relay'}
New-Item -ItemType Directory -Path $OutputDir -Force|Out-Null
$path=Join-Path (Resolve-Path $OutputDir).Path ('relay-benchmark-{0}-{1}.json' -f (Get-Date -Format 'yyyyMMdd-HHmmss'),([Guid]::NewGuid().ToString('N').Substring(0,8)))
$report=[ordered]@{schema='relay-tree-benchmark-1';tool_version='1.2.0-alpha27';gpu_requested=[bool]$GpuCounters;label=$Label;recorded_utc=[DateTime]::UtcNow.ToString('o');logical_processors=$cpus;os=[Environment]::OSVersion.VersionString;power_shell=$PSVersionTable.PSVersion.ToString();interval_seconds=$IntervalSeconds;roots=$roots;status='in_progress';notes='Observed descendants plus explicit roots; CPU percent of all logical processors, lower bound when coverage incomplete. Working-set sum can double count shared pages. Memory is sampled, not lifetime peak. New/short-lived/exited processes can be missed. No paths, media names or command lines collected. Optional GPU counters add sampling overhead; per-engine utilization and per-adapter memory are not additive. Null means unavailable.';phases=@()}
if($UnattendedSeconds -gt 0){$phases=@(@{id='unattended';seconds=$UnattendedSeconds;instruction='Unattended sampling'})}
elseif($IntegratedAB){$phases=@(
 @{id='halo_browser';seconds=60;instruction='Original browser Halo; quiet OFF; all new toggles OFF. Replay identical 60s segment.'},
 @{id='halo_rust_quiet';seconds=60;instruction='Rust spectrum separate window; quiet ON; FFT/lights/60Hz/trim OFF. Alpha 2.6-like baseline.'},
 @{id='halo_trim';seconds=60;instruction='Same mode and segment; trim stale FFT history ON; other toggles unchanged.'},
 @{id='halo_fft';seconds=60;instruction='Stop helper, trim OFF, enable native FFT, restart Rust spectrum; quiet ON, lights and 60Hz OFF.'},
 @{id='halo_fft_fast';seconds=60;instruction='Stop helper, toggle 60Hz ON, restart Rust spectrum; FFT ON, lights OFF, quiet ON.'},
 @{id='halo_native_lights';seconds=60;instruction='Stop helper, 60Hz OFF, lights ON; restart Rust spectrum, FFT ON, quiet ON.'},
 @{id='halo_integrated';seconds=60;instruction='Stop helper, lights OFF, choose Integrated Rust contour (original surface); FFT ON, quiet OFF, 60Hz OFF. Original artwork should be visible, no second window.'},
 @{id='halo_browser_repeat';seconds=60;instruction='Stop native session; quiet and all experimental toggles OFF; repeat original browser baseline.'}
)}
elseif($PipelineAB){$phases=@(
 @{id='halo_browser';seconds=60;instruction='Original browser Halo, quiet OFF. Replay same 60-second song section, keep dimensions and quality fixed.'},
 @{id='halo_pipe';seconds=60;instruction='Ctrl+Shift+F9: Toggle live native Halo (pipe); wait for ACK, close diagnostics. Keep both windows visible.'},
 @{id='halo_binary_contour';seconds=60;instruction='Stop pipe first; Native binary contour. Quiet OFF. Wait for live ACK; replay same section.'},
 @{id='halo_rust_contour';seconds=60;instruction='Stop prior mode; Native binary spectrum / Rust contour. Quiet OFF. Same section and dimensions.'},
 @{id='halo_rust_quiet';seconds=60;instruction='Same Rust contour mode; enable quiet browser effects. Same section and dimensions.'},
 @{id='halo_browser_repeat';seconds=60;instruction='Stop native, quiet OFF, replay original browser mode, same dimensions and section.'}
)}
elseif($HaloAB){$phases=@(
    @{id='halo_browser';seconds=60;instruction='Play a local song in Liquid Halo with native mode OFF. Keep both window size and visual quality fixed.'},
    @{id='halo_native';seconds=60;instruction='In Relay Ctrl+Shift+F9, Toggle live native Halo (pipe), wait for live status, close the diagnostics panel without changing mode, keep both windows visible. Use same song and sizes as baseline.'},
    @{id='halo_browser_repeat';seconds=60;instruction='Toggle native Halo OFF, close diagnostics, replay the same song section, same window size.'}
)}
else{$phases=@(
    @{id='idle';seconds=30;instruction='Stop playback; close visualizer; keep Relay visible and idle.'},
    @{id='playback';seconds=60;instruction='Play the same local song used in your other test. Normal library view, not visualizer.'},
    @{id='halo';seconds=60;instruction='Open Liquid Halo while the same song plays. Use matching visualizer settings.'},
    @{id='paused';seconds=30;instruction='Pause playback. Return to the normal library view.'},
    @{id='switching';seconds=20;instruction='Return to library. Start playback. During measurement switch tracks about every 2 seconds.'}
)}
Save-Json $report $path
try {
    foreach($phase in $phases){
        Write-Host ""
        Write-Host ("{0} - {1} seconds" -f $phase.id,$phase.seconds) -ForegroundColor Cyan
        Write-Host $phase.instruction
        if($UnattendedSeconds -eq 0){
            $answer=Read-Host 'Press Enter when ready, S to skip'
            if($answer -eq 's'){$report.phases+= [pscustomobject]@{id=$phase.id;planned_seconds=$phase.seconds;status='skipped';samples=@();summary=$null};Save-Json $report $path;continue}
        }
        if($UnattendedSeconds -eq 0){Write-Host "Sampling begins in 3 seconds. Switch focus back to Relay now.";Start-Sleep -Seconds 3}
        $clock=[Diagnostics.Stopwatch]::StartNew();$previous=@{};$last=-1.0
        $samples=[Collections.Generic.List[object]]::new()
        $phaseStatus='completed'
        # First observation provides a CPU baseline. Subsequent observations use actual elapsed time.
        while($true){
            $start=$clock.Elapsed.TotalSeconds
            $tree=Resolve-Tree ([RelayBench.Native]::Snapshot()) $known
            $end=$clock.Elapsed.TotalSeconds
            $at=($start+$end)/2.0
            if($samples.Count -eq 0){$last=$at}
            $new=New-Sample $tree $previous $at $last $cpus $rootKeys (($end-$start)*1000)
            if($GpuCounters){
                $gpu=$null
                try{
                    $ids=@{};foreach($rec in $new.Sample.processes){$ids[[int]$rec.pid]=$true}
                    $raw=Get-Counter -Counter '\GPU Engine(*)\Utilization Percentage','\GPU Process Memory(*)\Dedicated Usage','\GPU Process Memory(*)\Shared Usage' -ErrorAction Stop
                    $gpu=@(foreach($v in $raw.CounterSamples){
                        if($v.InstanceName -match '^pid_(\d+)_' -and $ids.ContainsKey([int]$Matches[1]) -and $v.Status -eq 0){
                            $kind=if($v.Path -match 'utilization percentage$'){'engine_pct'}elseif($v.Path -match 'dedicated usage$'){'dedicated_bytes'}else{'shared_bytes'}
                            [pscustomobject]@{pid=[int]$Matches[1];instance=$v.InstanceName;kind=$kind;value=$v.CookedValue}
                        }
                    })
                }catch{$gpu=$null}
                $new.Sample | Add-Member -NotePropertyName gpu_counters -NotePropertyValue $gpu
            }
            $samples.Add($new.Sample);$previous=$new.Previous;$last=$at
            Write-Progress -Activity "Relay: $($phase.id)" -Status ("{0:N0}/{1}s - {2} processes" -f $end,$phase.seconds,$new.Sample.process_count) -PercentComplete ([Math]::Min(100,[int](100*$end/$phase.seconds)))
            if($new.Sample.process_count -eq 0){$phaseStatus='tree_lost';break}
            if($end -ge $phase.seconds){break}
            $target=[Math]::Min($phase.seconds,([Math]::Floor($end/$IntervalSeconds)+1)*$IntervalSeconds)
            $sleep=[Math]::Max(1,[int](1000*($target-$clock.Elapsed.TotalSeconds)))
            Start-Sleep -Milliseconds $sleep
        }
        Write-Progress -Activity "Relay: $($phase.id)" -Completed
        $summary=Summarize-Phase $samples.ToArray()
        $report.phases+= [pscustomobject]@{id=$phase.id;planned_seconds=$phase.seconds;actual_seconds=$clock.Elapsed.TotalSeconds;status=$phaseStatus;summary=$summary;samples=$samples.ToArray()}
        Save-Json $report $path
        if($null -ne $summary.private_mib){Write-Host ('Private memory: mean {0:N1} MiB, peak {1:N1} MiB' -f $summary.private_mib.mean,$summary.private_mib.peak)}
        if($null -ne $summary.cpu_machine_pct){Write-Host ('CPU (machine): mean {0:N2}%, peak {1:N2}%' -f $summary.cpu_machine_pct.mean,$summary.cpu_machine_pct.peak)}
        Write-Host "Coverage: memory $($summary.memory_complete_samples)/$($summary.sample_count), CPU $($summary.cpu_complete_samples)/$($summary.sample_count) (first sample has no CPU delta)"
        Write-Host "Saved: $path"
        if($phaseStatus -eq 'tree_lost'){throw 'All tracked processes vanished; partial report saved. Do not compare against a complete run.'}
    }
    $report.status=if(@($report.phases|Where-Object status -ne 'completed').Count){'partial'}else{'completed'}
} catch {
    $report.status='interrupted';$report.error=$_.Exception.Message
    throw
} finally {
    Save-Json $report $path
}
Write-Host "Finished! Upload this JSON report: $path" -ForegroundColor Green

