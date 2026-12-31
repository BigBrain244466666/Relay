[CmdletBinding()]
param([switch]$Quick,[switch]$NoGpu,[string]$OutputDir=(Join-Path $PSScriptRoot 'reports'))
$ErrorActionPreference='Stop'
. "$PSScriptRoot/Core.ps1"
Add-Type -Path "$PSScriptRoot/Native.cs"
$exe=Join-Path (Split-Path $PSScriptRoot -Parent) 'RelayAuto6271.exe'
if(!(Test-Path -LiteralPath $exe)){throw 'Extract both CI artifacts into one folder; RelayAuto6271.exe must be next to benchmark folder.'}
if(!(Test-Path -LiteralPath (Join-Path (Split-Path $exe) 'relay-halo-live.exe'))){throw 'Missing Alpha 2.7.1 native helper; extract native artifact beside main executable.'}
# Do not attempt to stop unrelated Relay processes.
$c=New-Object Net.Sockets.TcpClient
try{$a=$c.BeginConnect('localhost',8765,$null,$null);if($a.AsyncWaitHandle.WaitOne(500)){try{$c.EndConnect($a)}catch{};if($c.Connected){throw 'Quit all other Relay applications from the system tray before running automatic benchmark.'}}}finally{$c.Dispose()}
$run=Join-Path $env:LOCALAPPDATA ('RelayAutoHaloAlphaBenchmark\runs\'+[Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $run -Force|Out-Null
New-Item -ItemType Directory -Path $OutputDir -Force|Out-Null
$path=Join-Path (Resolve-Path $OutputDir).Path ('relay-auto-'+(Get-Date -Format yyyyMMdd-HHmmss)+'-'+[Guid]::NewGuid().ToString('N').Substring(0,6)+'.json')
$script:id=0;$launcher=$null;$known=@{};$rootKeys=@();$cpus=[Environment]::ProcessorCount
$seconds=if($Quick){12}else{60};$warm=if($Quick){3}else{6}
$phases=@('halo_browser','halo_rust_quiet','halo_trim','halo_fft','halo_fft_fast','halo_native_lights','halo_integrated','halo_browser_repeat')
$report=[ordered]@{schema='relay-tree-benchmark-1';tool_version='1.3.0-alpha271';label='Relay Alpha 2.7.1 automated';recorded_utc=[DateTime]::UtcNow.ToString('o');logical_processors=$cpus;quick=[bool]$Quick;gpu_requested=(!$NoGpu);measurement_seconds=$seconds;warmup_seconds=$warm;interval_seconds=1;status='in_progress';fixture=$null;roots=@();phases=@();notes='Synthetic local signal, isolated profile, fixed 10s seek; CPU machine-normalized, private commit not physical RAM. GPU counter values per instance, not additive. Stage submission is not displayed FPS. Parity probe occurs after performance measurement. Partial observations flagged.'}
function Invoke-Relay([string]$Action,[string]$Phase='', [int]$Timeout=10){
 $script:id++;$req=@{id=$script:id;action=$Action;phase=$Phase}
 Save-Json $req (Join-Path $run 'request.json')
 $timer=[Diagnostics.Stopwatch]::StartNew()
 while($timer.Elapsed.TotalSeconds -lt $Timeout){
  if($launcher.HasExited){throw 'Relay launcher exited unexpectedly'}
  $f=Join-Path $run 'response.json'
  if(Test-Path -LiteralPath $f){try{$res=Get-Content -LiteralPath $f -Raw|ConvertFrom-Json}catch{$res=$null}
   if($null -ne $res -and $res.id -eq $script:id){if(!$res.result.ok){throw [string]$res.result.error};return $res.result}}
  Start-Sleep -Milliseconds 100
 }
 throw "Relay did not respond to $Action within $Timeout seconds"
}
function Wait-Valid([int]$Timeout=25,[switch]$AfterSeek){
 $timer=[Diagnostics.Stopwatch]::StartNew()
 do{$st=Invoke-Relay status;if($st.problem){throw $st.problem};if(!$st.transition -and $st.valid -and (!$AfterSeek -or ($st.time -ge 10 -and $st.time -lt 11.8))){return $st};Start-Sleep -Milliseconds 150}while($timer.Elapsed.TotalSeconds -lt $Timeout)
 throw 'Playback / requested renderer did not become ready'
}
function Read-Gpu($sample){
 if($NoGpu){return $null}
 try{
  $ids=@{};foreach($p in $sample.processes){$ids[[int]$p.pid]=$true}
  $raw=Get-Counter -Counter '\GPU Engine(*)\Utilization Percentage','\GPU Process Memory(*)\Dedicated Usage','\GPU Process Memory(*)\Shared Usage' -ErrorAction Stop
  return @(foreach($v in $raw.CounterSamples){if($v.InstanceName -match '^pid_(\d+)_' -and $ids.ContainsKey([int]$Matches[1]) -and $v.Status -eq 0){
   $kind=if($v.Path -match 'utilization percentage$'){'engine_pct'}elseif($v.Path -match 'dedicated usage$'){'dedicated_bytes'}else{'shared_bytes'}
   [pscustomobject]@{pid=[int]$Matches[1];instance=$v.InstanceName;kind=$kind;value=$v.CookedValue}
  }})
 }catch{return $null}
}
function Write-TextSummary {
 $lines=@('Relay Alpha 2.7.1 automated benchmark',('Status: '+$report.status),'Only complete samples used for primary mean values. GPU unavailable = null.','')
 foreach($p in $report.phases){
  $mem=if($null -ne $p.complete_private_mib){'{0:F1} MiB' -f $p.complete_private_mib.mean}else{'n/a'}
  $cpu=if($null -ne $p.complete_cpu_pct){'{0:F2}%' -f $p.complete_cpu_pct.mean}else{'n/a'}
  $lines+=('{0}: {1}; CPU {2}; private {3}; {4}' -f $p.id,$p.status,$cpu,$mem,$p.error)
 }
 $lines|Set-Content -LiteralPath ([IO.Path]::ChangeExtension($path,'.txt')) -Encoding UTF8
}
try{
 $prior=$env:RELAY_AUTO_DIR
 try{$env:RELAY_AUTO_DIR=$run;$launcher=Start-Process -FilePath $exe -WorkingDirectory (Split-Path $exe) -PassThru -WindowStyle Normal}finally{$env:RELAY_AUTO_DIR=$prior}
 # Capture launcher identity before startup; identity guards cleanup and PID reuse.
 $rows=[RelayBench.Native]::Snapshot();$row=@($rows|Where-Object Pid -eq $launcher.Id)
 if($row.Count -ne 1 -or $null -eq $row[0].Created){throw 'Unable to verify launcher identity'}
 $key=Get-Key $row[0];$known[$key]=$true;$rootKeys=@($key);$report.roots=@(@{pid=$launcher.Id;identity=$key;name=$row[0].Name})
 Write-Host 'Preparing isolated Relay benchmark (first setup may take several minutes)...'
 $ready=[Diagnostics.Stopwatch]::StartNew();$ping=$null
 while($ready.Elapsed.TotalSeconds -lt 420){try{$ping=Invoke-Relay ping '' 4;if($ping.version -eq '6.0.0-alpha.2.7.1'){break}}catch{if($launcher.HasExited){throw};$null=Resolve-Tree ([RelayBench.Native]::Snapshot()) $known};Start-Sleep -Seconds 1}
 if(!$ping -or $ping.version -ne '6.0.0-alpha.2.7.1'){throw 'Benchmark UI did not become ready'}
 $report.fixture=Get-Content (Join-Path $run 'fixture.json') -Raw|ConvertFrom-Json
 Save-Json $report $path
 foreach($phase in $phases){
  Write-Host "Running $phase..."
  $samples=[Collections.Generic.List[object]]::new();$states=[Collections.Generic.List[object]]::new()
  $result=[ordered]@{id=$phase;status='failed';error=$null;planned_seconds=$seconds;samples=@();states=@();summary=$null;complete_private_mib=$null;complete_cpu_pct=$null;renderer=$null;parity=@();frame_ms=$null;transport_ack_ms=$null}
  try{
   $null=Invoke-Relay prepare $phase;$null=Wait-Valid;Start-Sleep -Seconds $warm
   $null=Invoke-Relay seek;$null=Wait-Valid 5 -AfterSeek
   $begin=Invoke-Relay measure;$initial=$begin.status;$lastTime=$initial.time;$lastAck=$initial.ack
   $clock=[Diagnostics.Stopwatch]::StartNew();$previous=@{};$last=0.0
   while($true){
    $start=$clock.Elapsed.TotalSeconds;$tree=Resolve-Tree ([RelayBench.Native]::Snapshot()) $known;$end=$clock.Elapsed.TotalSeconds;$at=($start+$end)/2
    $new=New-Sample $tree $previous $at $last $cpus $rootKeys (($end-$start)*1000)
    $new.Sample|Add-Member -NotePropertyName gpu_counters -NotePropertyValue (Read-Gpu $new.Sample)
    $samples.Add($new.Sample);$previous=$new.Previous;$last=$at
    $state=Invoke-Relay status;$states.Add($state)
    if(!$state.valid -or $state.problem -or $state.phase -ne $phase -or $state.width -ne $initial.width -or $state.height -ne $initial.height -or $state.dpr -ne $initial.dpr){throw 'Playback, mode, visibility or viewport changed during measurement'}
    if($samples.Count -gt 1 -and ($state.time -le $lastTime -or ($state.mode -ne 'browser' -and $state.ack -le $lastAck))){throw 'Playback or native frame acknowledgements stopped advancing'}
    if($state.mode -ne 'browser' -and !@($new.Sample.processes|Where-Object {$_.pid -eq $state.pid -and $_.name -ieq 'relay-halo-live.exe'}).Count){throw 'Native helper missing from measured tree'}
    $lastTime=$state.time;$lastAck=$state.ack
    if($clock.Elapsed.TotalSeconds -ge $seconds){break}
    $remaining=1000*([Math]::Floor($clock.Elapsed.TotalSeconds)+1-$clock.Elapsed.TotalSeconds);Start-Sleep -Milliseconds ([Math]::Max(20,[int]$remaining))
   }
   $finish=Invoke-Relay end;$result.renderer=$finish.measurement
   if($finish.measurement.status.fft_active){$null=Invoke-Relay parity;Start-Sleep -Seconds 3}
   $final=Invoke-Relay finish;$result.parity=@($final.parity)
   if(!$final.final.valid){throw 'Renderer failed at end or parity probe'}
   $result.status='completed'
  }catch{$result.error=$_.Exception.Message;Write-Warning "$phase : $($result.error)";try{$null=Invoke-Relay finish}catch{}}
  $result.samples=@($samples.ToArray());$result.states=@($states.ToArray())
  if($samples.Count){$result.summary=Summarize-Phase $result.samples;$result.complete_private_mib=Get-Stats @($result.samples|Where-Object memory_complete|%{$_.private_bytes/1MB});$result.complete_cpu_pct=Get-Stats @($result.samples|Where-Object cpu_complete|%{$_.cpu_machine_pct})}
  if($result.renderer){$result.frame_ms=Get-Stats @($result.renderer.frame_interval_ms);if($result.renderer.transport){$result.transport_ack_ms=Get-Stats @($result.renderer.transport.ack_latency_ms)}}
  $report.phases+= [pscustomobject]$result;Save-Json $report $path;Write-TextSummary
  if($launcher.HasExited){throw 'Relay exited during benchmark'}
 }
 $report.status=if(@($report.phases|Where-Object status -ne completed).Count){'partial'}else{'completed'}
}catch{$report.status='interrupted';$report.error=$_.Exception.Message;Write-Warning $report.error}
finally{
 if($launcher -and !$launcher.HasExited){
  try{$null=Invoke-Relay quit '' 5}catch{}
  if(!$launcher.WaitForExit(8000)){
   # Stop only known, identity-verified descendants of the benchmark launcher.
   $tree=Resolve-Tree ([RelayBench.Native]::Snapshot()) $known
   foreach($r in ($tree.Rows|Sort-Object Created -Descending)){try{$fresh=@([RelayBench.Native]::Snapshot()|Where-Object Pid -eq $r.Pid);if($fresh.Count -eq 1 -and (Get-Key $fresh[0]) -eq (Get-Key $r)){Stop-Process -Id $r.Pid -ErrorAction Stop}}catch{}}
  }
 }
 Save-Json $report $path;Write-TextSummary
 Write-Host "Finished: $path" -ForegroundColor Green
}
if($report.status -ne 'completed'){exit 1}
