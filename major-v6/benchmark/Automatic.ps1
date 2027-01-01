[CmdletBinding()]
param([switch]$Quick,[switch]$NativeComparison,[switch]$NoGpu,[string]$OutputDir,[switch]$SelfTest)
$ErrorActionPreference='Stop'
if([string]::IsNullOrWhiteSpace($OutputDir)){$OutputDir=Join-Path $PSScriptRoot 'reports'}
. "$PSScriptRoot/Core.ps1"
. "$PSScriptRoot/Telemetry.ps1"
if($SelfTest){Write-Output $OutputDir;return}
Add-Type -Path "$PSScriptRoot/Native.cs"
Add-Type -Path "$PSScriptRoot/SocketIpc.cs"
$exe=Join-Path (Split-Path $PSScriptRoot -Parent) 'RelayAuto631.exe'
if(!(Test-Path -LiteralPath $exe)){throw 'Extract the complete CI artifact; RelayAuto631.exe must be next to benchmark folder.'}
if(!(Test-Path -LiteralPath (Join-Path (Split-Path $exe) 'relay-halo-live.exe'))){throw 'Missing Alpha 3.1 native Halo helper; use the complete CI artifact.'}
if($NativeComparison -and !(Test-Path -LiteralPath (Join-Path (Split-Path $exe) 'relay-rust-audio.exe'))){throw 'Missing native audio helper; use the complete CI artifact.'}
# Do not attempt to stop unrelated Relay processes.
$c=New-Object Net.Sockets.TcpClient
try{$a=$c.BeginConnect('localhost',8765,$null,$null);if($a.AsyncWaitHandle.WaitOne(500)){try{$c.EndConnect($a)}catch{};if($c.Connected){throw 'Quit all other Relay applications from the system tray before running automatic benchmark.'}}}finally{$c.Dispose()}
$run=Join-Path $env:LOCALAPPDATA ('RelayMajorAlpha31Benchmark\runs\'+[Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $run -Force|Out-Null
New-Item -ItemType Directory -Path $OutputDir -Force|Out-Null
$path=Join-Path (Resolve-Path $OutputDir).Path ('relay-auto-'+(Get-Date -Format yyyyMMdd-HHmmss)+'-'+[Guid]::NewGuid().ToString('N').Substring(0,6)+'.json')
$gpuJob=$null;$gpuSeen=@{};$gpuDir=Join-Path $run 'gpu';$gpuTarget=Join-Path $run 'gpu-target.json';$script:lastState=$null;$script:id=[long]0;$script:ipcPort=0;$secretBytes=New-Object byte[] 32;$rng=[Security.Cryptography.RandomNumberGenerator]::Create();try{$rng.GetBytes($secretBytes)}finally{$rng.Dispose()};$ipcSecret=([BitConverter]::ToString($secretBytes)).Replace("-","").ToLowerInvariant();$launcher=$null;$known=@{};$rootKeys=@();$cpus=[Environment]::ProcessorCount
$seconds=if($Quick){12}else{60};$warm=if($Quick){3}else{6}
$phases=@('halo_browser','halo_rust_quiet','halo_trim','halo_fft','halo_fft_fast','halo_native_lights','halo_integrated','halo_browser_repeat')
if($NativeComparison){$phases=@('halo_browser','halo_native_audio','halo_browser_repeat')}
$report=[ordered]@{schema='relay-tree-benchmark-1';tool_version='1.4.2-alpha31';label='Relay Alpha 3.1 automated';recorded_utc=[DateTime]::UtcNow.ToString('o');logical_processors=$cpus;quick=[bool]$Quick;native_comparison=[bool]$NativeComparison;native_preflight=$null;gpu_requested=(!$NoGpu);measurement_seconds=$seconds;warmup_seconds=$warm;interval_seconds=1;status='in_progress';error=$null;fixture=$null;roots=@();phases=@();notes='Synthetic local signal, isolated profile, fixed 10s seek; CPU machine-normalized, private commit not physical RAM. GPU sampled asynchronously; per-instance values not additive, only identity-verified process counters, no synchronous CPU sampling delay. Stage submission is not displayed FPS. Parity probe occurs after performance measurement. Partial observations flagged.'}
function Invoke-Relay([string]$Action,[string]$Phase='', [int]$Timeout=10){
 $script:id++;$requestId=$script:id
 $req=@{id=$requestId;action=$Action;phase=$Phase;token=$ipcSecret}|ConvertTo-Json -Compress
 $timer=[Diagnostics.Stopwatch]::StartNew();$why='endpoint not ready'
 while($timer.Elapsed.TotalSeconds -lt $Timeout){
  if($launcher.HasExited){throw 'Relay launcher exited unexpectedly'}
  $remaining=[int]([Math]::Max(1,$Timeout*1000-$timer.ElapsedMilliseconds))
  try{
   if(!$script:ipcPort){
    $endpoint=Read-SharedJson (Join-Path $run 'socket-endpoint.json')
    if((Get-RequiredProperty $endpoint 'protocol' 'endpoint') -ne 1 -or (Get-RequiredNumber $endpoint 'port' 'endpoint') -lt 1 -or (Get-RequiredNumber $endpoint 'port' 'endpoint') -gt 65535){throw 'Invalid socket discovery'}
    $script:ipcPort=[int]$endpoint.port
   }
   # Same serialized request and ID on every retry. Never replay a mutation with a new ID.
   $res=[RelayBench.SocketIpc]::Exchange($script:ipcPort,$req,[Math]::Min(2500,$remaining))|ConvertFrom-Json
   if((Get-RequiredNumber $res 'id' 'response') -ne $requestId){throw 'Mismatched response ID'}
  }catch{$why=$_.Exception.Message;Start-Sleep -Milliseconds 100;continue}
  $payload=Get-RequiredProperty $res 'result' 'response'
  if(!(Get-RequiredBool $payload 'ok' $Action)){$detail=Get-OptionalProperty $payload 'error';if(!$detail){$detail='Relay returned failure without error details'};throw [string]$detail}
  return $payload
 }
 throw "Relay socket $Action timed out after $Timeout seconds: $why"
}
function Wait-Valid([int]$Timeout=25,[switch]$AfterSeek){
 $timer=[Diagnostics.Stopwatch]::StartNew();$stable=0
 do{$st=Invoke-Relay status;$script:lastState=$st;$problem=Get-OptionalProperty $st 'problem';if($problem){throw [string]$problem};if(!(Get-RequiredBool $st 'transition' 'status') -and (Get-RequiredBool $st 'valid' 'status') -and (!$AfterSeek -or ((Get-RequiredNumber $st 'time' 'status') -ge 9.9 -and (Get-RequiredNumber $st 'time' 'status') -lt 11.8))){$stable++;if($stable -ge 2){return $st}}else{$stable=0};Start-Sleep -Milliseconds 150}while($timer.Elapsed.TotalSeconds -lt $Timeout)
 throw 'Playback / requested renderer did not become stably ready'
}
function Invoke-NativePreflight {
 $null=Invoke-Relay native_preflight
 $clock=[Diagnostics.Stopwatch]::StartNew()
 do {
  $probe=Invoke-Relay native_preflight_status
  if((Get-RequiredProperty $probe 'state' 'preflight') -in @('passed','failed')){return $probe}
  Start-Sleep -Milliseconds 200
 }while($clock.Elapsed.TotalSeconds -lt 35)
 return @{state='failed';error='Native preflight timed out'}
}
function Start-Phase([string]$Phase){
 if($Phase -eq 'halo_native_audio'){
  if((Get-OptionalProperty $report.native_preflight 'state') -ne 'passed'){$report.native_preflight=Invoke-NativePreflight}
  if((Get-OptionalProperty $report.native_preflight 'state') -ne 'passed'){throw ('Native integration preflight: '+(Get-OptionalProperty $report.native_preflight 'error'))}
 }

 $null=Invoke-Relay prepare $Phase;$null=Wait-Valid 50;Start-Sleep -Seconds $warm
 for($i=0;$i -lt 3;$i++){
  try{$null=Wait-Valid 8;$seek=Invoke-Relay seek;if(!(Get-RequiredBool $seek 'accepted' 'seek')){$script:lastState=Get-OptionalProperty $seek 'status';throw 'Seek readiness changed'};$null=Wait-Valid 4 -AfterSeek;return (Invoke-Relay measure)}catch{if($i -eq 2){throw};Start-Sleep -Milliseconds 350}
 }
}
function Start-GpuWorker{
 if($NoGpu){return}
 try{
  New-Item -ItemType Directory -Path $gpuDir -Force|Out-Null
  $worker=Join-Path $PSScriptRoot 'GpuWorker.ps1';$parent=@([RelayBench.Native]::Snapshot()|Where-Object Pid -eq $PID)[0]
  $parentKey=Get-Key $parent
  $args=@('-NoProfile','-NonInteractive','-ExecutionPolicy','Bypass','-File',('"'+$worker+'"'),'-TargetPath',('"'+$gpuTarget+'"'),'-OutputPath',('"'+$gpuDir+'"'),'-ParentKey',('"'+$parentKey+'"'))
  $script:gpuJob=Start-Process -FilePath powershell.exe -ArgumentList $args -PassThru -WindowStyle Hidden
 }catch{$script:gpuJob=$null;$report['gpu_error']=$_.Exception.Message;Write-Warning 'GPU worker unavailable; CPU/RAM sampling continues'}
}
function Collect-Gpu([string]$Phase,[string]$Token){
 if(!$gpuJob){return}
 foreach($f in @(Get-ChildItem -LiteralPath $gpuDir -Filter '*.json' -File -ErrorAction SilentlyContinue)){
  if($gpuSeen.ContainsKey($f.Name)){continue}
  try{$g=Read-SharedJson $f.FullName;$gpuSeen[$f.Name]=$true;if((Get-OptionalProperty $g 'token') -eq $Token -and (Get-OptionalProperty $g 'phase') -eq $Phase -and (Get-OptionalProperty $g 'status') -in @('ok','unavailable')){$g}}catch{}
 }
}
function Write-TextSummary {
 $lines=@('Relay Alpha 3.1 automated benchmark',('Status: '+$report.status),'Only complete samples used for primary mean values. Failed phase means are partial, not comparison results. GPU unavailable is flagged.','')
 if($report.native_preflight){$lines+=('Native integration preflight: '+$report.native_preflight.state+' '+(Get-OptionalProperty $report.native_preflight 'error'))}
 foreach($p in $report.phases){
  $mem=if($null -ne $p.complete_private_mib){'{0:F1} MiB' -f $p.complete_private_mib.mean}else{'n/a'}
  $cpu=if($null -ne $p.complete_cpu_pct){'{0:F2}%' -f $p.complete_cpu_pct.mean}else{'n/a'}
  $lines+=('{0}: {1}; CPU {2}; private {3}; coverage {4}/{5} CPU/RAM (min {6} each); GPU {7}; {8}' -f $p.id,$p.status,$cpu,$mem,$p.coverage.cpu_samples,$p.coverage.memory_samples,$p.coverage.required_each,$p.gpu_status,$p.error)
 }
 $lines|Set-Content -LiteralPath ([IO.Path]::ChangeExtension($path,'.txt')) -Encoding UTF8
}
try{
 $prior=$env:RELAY_AUTO_DIR;$priorSecret=$env:RELAY_AUTO_SOCKET_TOKEN
 try{$env:RELAY_AUTO_DIR=$run;$env:RELAY_AUTO_SOCKET_TOKEN=$ipcSecret;$launcher=Start-Process -FilePath $exe -WorkingDirectory (Split-Path $exe) -PassThru -WindowStyle Normal}finally{$env:RELAY_AUTO_DIR=$prior;$env:RELAY_AUTO_SOCKET_TOKEN=$priorSecret}
 # Capture launcher identity before startup; identity guards cleanup and PID reuse.
 $rows=[RelayBench.Native]::Snapshot();$row=@($rows|Where-Object Pid -eq $launcher.Id)
 if($row.Count -ne 1 -or $null -eq $row[0].Created){throw 'Unable to verify launcher identity'}
 $key=Get-Key $row[0];$known[$key]=$true;$rootKeys=@($key);$report.roots=@(@{pid=$launcher.Id;identity=$key;name=$row[0].Name})
 Write-Host 'Preparing isolated Relay benchmark (first setup may take several minutes)...'
 $ready=[Diagnostics.Stopwatch]::StartNew();$ping=$null
 while($ready.Elapsed.TotalSeconds -lt 420){try{$ping=Invoke-Relay ping '' 4;if((Get-OptionalProperty $ping 'version') -eq '6.0.0-alpha.3.1'){break}}catch{if($launcher.HasExited){throw};$null=Resolve-Tree ([RelayBench.Native]::Snapshot()) $known};Start-Sleep -Seconds 1}
 if((Get-OptionalProperty $ping 'version') -ne '6.0.0-alpha.3.1'){throw 'Benchmark UI did not become ready'}
 Start-GpuWorker
 $report.fixture=Get-Content (Join-Path $run 'fixture.json') -Raw|ConvertFrom-Json
 if($NativeComparison){try{$report.native_preflight=Invoke-NativePreflight}catch{$report.native_preflight=@{state='failed';error=$_.Exception.Message}};Write-Host ('Native integration preflight: '+$report.native_preflight.state)}
 Save-Json $report $path
 foreach($pass in 1..2){
 foreach($phase in @(Get-PendingPhases $phases $report.phases)){
  $previousPhase=@($report.phases|Where-Object id -eq $phase)
  if($previousPhase.Count -and $previousPhase[0].status -eq 'completed'){continue}
  if($pass -eq 2){Write-Host "Retrying failed phase $phase (fresh samples)..."}
  Write-Host "Running $phase..."
  $token=[Guid]::NewGuid().ToString('N');$gpuRecords=[Collections.Generic.List[object]]::new();$samples=[Collections.Generic.List[object]]::new();$states=[Collections.Generic.List[object]]::new()
  $result=[ordered]@{id=$phase;status='failed';error=$null;planned_seconds=$seconds;samples=@();states=@();summary=$null;complete_private_mib=$null;complete_cpu_pct=$null;renderer=$null;parity=@();frame_ms=$null;transport_ack_ms=$null;attempts=@();recovery_pass=$pass;previous_attempt=if($previousPhase.Count){$previousPhase[0]}else{$null};failure_state=$null;coverage=$null;gpu_samples=@();gpu_status=if($NoGpu){'disabled'}else{'unavailable'}}
  try{
   $begin=$null;$script:lastState=$null
   for($attempt=1;$attempt -le 2;$attempt++){
    try{$begin=Start-Phase $phase;$result.attempts+=@{attempt=$attempt;status='ready'};break}catch{$result.attempts+=@{attempt=$attempt;status='failed';error=$_.Exception.Message;state=$script:lastState};try{$null=Invoke-Relay finish}catch{};if($attempt -eq 2){throw};Start-Sleep -Seconds 1}
   }
   $initial=Get-RequiredProperty $begin 'status' 'measure'; $initialChecked=Assert-PhaseState $initial $phase; $priorChecked=$initialChecked;$helperIdentity=$null
   $clock=[Diagnostics.Stopwatch]::StartNew();$previous=@{};$last=0.0
   while($true){
    $start=$clock.Elapsed.TotalSeconds;$tree=Resolve-Tree ([RelayBench.Native]::Snapshot()) $known;$end=$clock.Elapsed.TotalSeconds;$at=($start+$end)/2
    $new=New-Sample $tree $previous $at $last $cpus $rootKeys (($end-$start)*1000)
    if($gpuJob){Publish-GpuTarget @{phase=$phase;token=$token;utc=[DateTime]::UtcNow.ToString('o');processes=@($new.Sample.processes|Select-Object pid,identity,creation_filetime)} $gpuTarget;foreach($g in @(Collect-Gpu $phase $token)){$gpuRecords.Add($g)}}
    $samples.Add($new.Sample);$previous=$new.Previous;$last=$at
    $state=Invoke-Relay status;$states.Add($state);$script:lastState=$state
    $checked=Assert-PhaseState $state $phase
    Assert-PhaseProgress $checked $initialChecked $priorChecked ($samples.Count -gt 1)
    if(!$new.Sample.roots_alive){throw 'Launcher identity no longer alive'}
    if($checked.mode -ne 'browser'){
     $helper=@($new.Sample.processes|Where-Object {$_.pid -eq $checked.pid -and $_.name -ieq $(if($checked.mode -eq 'native-audio'){'relay-rust-audio.exe'}else{'relay-halo-live.exe'})})
     if($helper.Count -ne 1){throw 'Native helper missing or replaced during measurement'}
     if($null -eq $helperIdentity){$helperIdentity=$helper[0].identity}elseif($helperIdentity -ne $helper[0].identity){throw 'Native helper PID identity changed'}
    }
    $priorChecked=$checked
    if($at -ge $seconds){break}
    $remaining=1000*([Math]::Floor($clock.Elapsed.TotalSeconds)+1-$clock.Elapsed.TotalSeconds);Start-Sleep -Milliseconds ([Math]::Max(20,[int]$remaining))
   }
   if($gpuJob){Publish-GpuTarget @{phase='';token='';utc=[DateTime]::UtcNow.ToString('o');processes=@()} $gpuTarget;foreach($g in @(Collect-Gpu $phase $token)){$gpuRecords.Add($g)};$result.gpu_samples=@($gpuRecords.ToArray());if(@($result.gpu_samples|Where-Object {(Get-OptionalProperty $_ 'status') -eq 'ok' -and @(Get-OptionalProperty $_ 'counters' | Where-Object {$null -ne $_}).Count -gt 0}).Count){$result.gpu_status='observed'}}
   $finish=Invoke-Relay end;$result.renderer=Get-RequiredProperty $finish 'measurement' 'end'
   $endChecked=Assert-PhaseState (Get-RequiredProperty $result.renderer 'status' 'end measurement') $phase
   Assert-PhaseProgress $endChecked $initialChecked $priorChecked $false
   if($endChecked.renderer_fft){$null=Invoke-Relay parity;Start-Sleep -Seconds 3}
   $final=Invoke-Relay finish;$result.parity=@(Get-OptionalProperty $final 'parity')
   $finalChecked=Assert-PhaseState (Get-RequiredProperty $final 'final' 'finish') $phase
   Assert-PhaseProgress $finalChecked $initialChecked $endChecked $false
   $result.coverage=Get-Coverage @($samples.ToArray()) $seconds
   if(!$result.coverage.ok){throw 'Insufficient complete CPU/memory samples or measurement span'}
   if($endChecked.renderer_fft -and !@($result.parity|Where-Object {$null -ne $_}).Count){throw 'FFT parity probe produced no observations'}
   $frames=Get-RequiredProperty $result.renderer 'frame_interval_ms' 'measurement'; Assert-FrameSeries $frames
   $result.status='completed'
  }catch{$result.error=$_.Exception.Message;$result.failure_state=$script:lastState;if($gpuJob){Publish-GpuTarget @{phase='';token='';utc=[DateTime]::UtcNow.ToString('o');processes=@()} $gpuTarget};Write-Warning "$phase : $($result.error)";try{$null=Invoke-Relay finish}catch{}}
  $result.gpu_samples=@($gpuRecords.ToArray());if(@($result.gpu_samples|Where-Object {(Get-OptionalProperty $_ 'status') -eq 'ok' -and @(Get-OptionalProperty $_ 'counters' | Where-Object {$null -ne $_}).Count -gt 0}).Count){$result.gpu_status='observed'};$result.samples=@($samples.ToArray());if(!$result.coverage){$result.coverage=Get-Coverage $result.samples $seconds};$result.states=@($states.ToArray())
  if($samples.Count){$result.summary=Summarize-Phase $result.samples;$result.complete_private_mib=Get-Stats @($result.samples|Where-Object memory_complete|%{$_.private_bytes/1MB});$result.complete_cpu_pct=Get-Stats @($result.samples|Where-Object cpu_complete|%{$_.cpu_machine_pct})}
  if($result.renderer){try{$result.frame_ms=Get-Stats @(Get-OptionalProperty $result.renderer 'frame_interval_ms');$transport=Get-OptionalProperty $result.renderer 'transport';if($transport){$result.transport_ack_ms=Get-Stats @(Get-OptionalProperty $transport 'ack_latency_ms')}}catch{$result.status='failed';$result.error='Invalid measurement statistics: '+$_.Exception.Message}}
   $report.phases=@(Update-PhaseResults $report.phases ([pscustomobject]$result));Save-Json $report $path;Write-TextSummary
  if($launcher.HasExited){throw 'Relay exited during benchmark'}
 }
 }
 $report.status=if(@($report.phases|Where-Object status -ne completed).Count){'partial'}else{'completed'}
}catch{$report.status='interrupted';$report.error=$_.Exception.Message;Write-Warning $report.error}
finally{
 if($gpuJob){try{if(!$gpuJob.HasExited){$gpuJob.Kill();$null=$gpuJob.WaitForExit(3000)}}catch{};$gpuJob.Dispose()}
 if($launcher -and !$launcher.HasExited){
  try{$null=Invoke-Relay quit '' 5}catch{}
  $null=$launcher.WaitForExit(8000)
 }
 if($launcher){
   # Stop only known, identity-verified descendants of the benchmark launcher.
   $tree=Resolve-Tree ([RelayBench.Native]::Snapshot()) $known
   foreach($r in ($tree.Rows|Sort-Object Created -Descending)){try{$fresh=@([RelayBench.Native]::Snapshot()|Where-Object Pid -eq $r.Pid);if($fresh.Count -eq 1 -and (Get-Key $fresh[0]) -eq (Get-Key $r)){Stop-Process -Id $r.Pid -ErrorAction Stop}}catch{}}
 }
 Save-Json $report $path;Write-TextSummary
 Write-Host "Finished: $path" -ForegroundColor Green
}
if($report.status -ne 'completed'){exit 1}
