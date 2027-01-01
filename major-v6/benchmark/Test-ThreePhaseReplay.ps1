$ErrorActionPreference='Stop'
# Exercise the actual phase loop, replacing only the process/IPC/time boundaries.
$source=Get-Content "$PSScriptRoot/Automatic.ps1" -Raw
$temp=Join-Path $PSScriptRoot ('Replay-'+[Guid]::NewGuid().ToString('N')+'.ps1')
$out=Join-Path ([IO.Path]::GetTempPath()) ('relay-replay-'+[Guid]::NewGuid().ToString('N'))
$a=$source.IndexOf('Add-Type -Path "$PSScriptRoot/Native.cs"')
$b=$source.IndexOf('$run=Join-Path',$a)
$source=$source.Substring(0,$a)+$source.Substring($b)
$a=$source.IndexOf('function Invoke-Relay(');$b=$source.IndexOf('function Wait-Valid',$a)
$mock=@'
$script:fixtureStates=Get-Content "$PSScriptRoot/Telemetry-Fixtures.json" -Raw|ConvertFrom-Json
$script:mockPhase='halo_browser';$script:mockTime=0;$script:mockAck=100
function Invoke-Relay([string]$Action,[string]$Phase='', [int]$Timeout=10){
 switch($Action){
  'ping'{return @{ok=$true;version='6.0.0-alpha.3.1'}}
  'native_preflight'{return @{ok=$true}}
  'native_preflight_status'{return @{ok=$true;state='passed'}}
  'prepare'{$script:mockPhase=$Phase;$script:mockTime=0;return @{ok=$true}}
  'seek'{$script:mockTime=9.99;return @{ok=$true;accepted=$true}}
  'quit'{return @{ok=$true}}
 }
 $s=$script:fixtureStates.PSObject.Properties[$script:mockPhase].Value|ConvertTo-Json -Depth 8|ConvertFrom-Json
 $script:mockTime+=if($Action -eq 'status' -and $script:mockTime -ge 10.4){1}else{.1}
 $script:mockAck+=10;$s.time=$script:mockTime
 if($s.mode -eq 'native-audio'){$s.ack=$script:mockAck}
 switch($Action){
  'status'{return $s}
  'measure'{return @{ok=$true;status=$s}}
  'end'{return @{ok=$true;measurement=@{status=$s;frame_interval_ms=@(16,17);transport=$null}}}
  'finish'{return @{ok=$true;parity=@();final=$s}}
  default{throw "Unexpected replay action $Action"}
 }
}
'@
$source=$source.Substring(0,$a)+$mock+[Environment]::NewLine+$source.Substring($b)
$a=$source.IndexOf(' $prior=$env:RELAY_AUTO_DIR;');$b=$source.IndexOf(' if($NativeComparison){try{$report.native_preflight',$a)
$startup=@'
 $launcher=[pscustomobject]@{Id=123;HasExited=$false}
 $key='123:100';$known[$key]=$true;$rootKeys=@($key)
 $report.roots=@(@{pid=123;identity=$key;name='RelayAuto631.exe'})
 $report.fixture=@{fixture='replay-only';duration=85;rate=24000}
'@
$source=$source.Substring(0,$a)+$startup+[Environment]::NewLine+$source.Substring($b)
$source=$source.Replace('Start-Sleep -Milliseconds 150','').Replace('Start-Sleep -Seconds $warm','')
$old='$start=$clock.Elapsed.TotalSeconds;$tree=Resolve-Tree ([RelayBench.Native]::Snapshot()) $known;$end=$clock.Elapsed.TotalSeconds;$at=($start+$end)/2'
if(!$source.Contains($old)){throw 'Replay sample seam missing'}
$sample=@'
$at=[double]$samples.Count;$start=$at;$end=$at
    $rows=@([pscustomobject]@{Pid=123;Parent=1;Name='RelayAuto631.exe';Created=100;Cpu=[long]($at*100000);PrivateBytes=1048576;WorkingBytes=1048576})
    if($phase -eq 'halo_native_audio'){
     $nativeId=$script:fixtureStates.halo_native_audio.pid
     $rows+= [pscustomobject]@{Pid=$nativeId;Parent=123;Name='relay-rust-audio.exe';Created=101;Cpu=[long]($at*100000);PrivateBytes=1048576;WorkingBytes=1048576}
    }
    $tree=Resolve-Tree $rows $known
'@
$source=$source.Replace($old,$sample).Replace('Start-Sleep -Milliseconds ([Math]::Max(20,[int]$remaining))','')
$a=$source.IndexOf(' if($gpuJob){try{if(!$gpuJob.HasExited)');$b=$source.IndexOf(' Save-Json $report $path;Write-TextSummary',$a)
$source=$source.Substring(0,$a)+$source.Substring($b)
try{
 Set-Content -LiteralPath $temp -Value $source -Encoding UTF8
 & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $temp -NativeComparison -Quick -NoGpu -OutputDir $out
 if($LASTEXITCODE -ne 0){throw "Replay failed; inspect $out"}
 $r=Get-Content (Get-ChildItem $out -Filter '*.json'|Select-Object -First 1).FullName -Raw|ConvertFrom-Json
 if($r.status -ne 'completed' -or @($r.phases).Count -ne 3 -or @($r.phases|Where-Object status -ne completed).Count){throw "Replay phases failed: $out"}
 Write-Host "Replay passed: three complete phases, reports in $out"
}finally{if(Test-Path -LiteralPath $temp){Remove-Item -LiteralPath $temp}}
