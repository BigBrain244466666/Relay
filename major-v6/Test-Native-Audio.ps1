param([string]$OutputDir)
$ErrorActionPreference='Stop'
if([string]::IsNullOrWhiteSpace($OutputDir)){$OutputDir=Join-Path $PSScriptRoot 'benchmark/reports'}
$exe=Join-Path $PSScriptRoot 'relay-rust-audio.exe'
if(!(Test-Path $exe)){throw 'Keep both executables in the extracted artifact.'}
New-Item -ItemType Directory -Force $OutputDir|Out-Null
$fixture=Join-Path ([IO.Path]::GetTempPath()) ('relay29-'+[Guid]::NewGuid().ToString('N')+'.wav')
$report=[ordered]@{schema='relay-native-output-smoke-1';version='alpha.3.0.1';status='failed';checks=@();error=$null}
$p=$null
function Read-Reply {
 $task=$p.StandardOutput.ReadLineAsync()
 if(!$task.Wait(20000)){throw 'Native helper timed out'}
 if(!$task.Result){throw 'Native helper disconnected'}
 $r=$task.Result|ConvertFrom-Json
 if(!$r.ok -or $r.error){throw ("Native helper: "+$r.error)}
 return $r
}
function Send-Command($action,$value=$null){
 $p.StandardInput.WriteLine((@{action=$action;value=$value}|ConvertTo-Json -Compress));$p.StandardInput.Flush()
 Read-Reply
}
try {
 # Quiet generated diagnostic tone, 8 seconds; no user tracks.
 $rate=24000;$samples=$rate*8;$bytes=$samples*2
 $w=New-Object IO.BinaryWriter([IO.File]::Create($fixture))
 try{
  $w.Write([Text.Encoding]::ASCII.GetBytes('RIFF'));$w.Write([int](36+$bytes));$w.Write([Text.Encoding]::ASCII.GetBytes('WAVEfmt '));$w.Write([int]16);$w.Write([int16]1);$w.Write([int16]1);$w.Write([int]$rate);$w.Write([int]($rate*2));$w.Write([int16]2);$w.Write([int16]16);$w.Write([Text.Encoding]::ASCII.GetBytes('data'));$w.Write([int]$bytes)
  for($i=0;$i -lt $samples;$i++){$w.Write([int16](650*[Math]::Sin(2*[Math]::PI*440*$i/$rate)))}
 }finally{$w.Dispose()}
 $si=New-Object Diagnostics.ProcessStartInfo
 $si.FileName=$exe;$si.Arguments='session "'+$fixture+'" 0';$si.UseShellExecute=$false;$si.RedirectStandardInput=$true;$si.RedirectStandardOutput=$true;$si.CreateNoWindow=$true
 $p=[Diagnostics.Process]::Start($si)
 $r=Read-Reply
 if(!$r.paused -or [Math]::Abs($r.duration-8) -gt .5){throw 'Invalid paused open or duration'}
 $report.checks+=@{name='paused open and duration';state=$r}
 $null=Send-Command volume .05
 $null=Send-Command dsp @{gain=1;bass=1;treble=1;width=1;reverb=0}
 $null=Send-Command resume
 Start-Sleep -Milliseconds 600
 $r=Send-Command status
 if(!$r.playing -or $r.position -le .05){throw 'Playback position did not advance'}
 $report.checks+=@{name='playback advancing';state=$r}
 $r=Send-Command spectrum
 if(!$r.spectrum -or $r.spectrum.db10.Count -ne 1024){throw 'Native spectrum unavailable'}
 $peak=0;for($i=1;$i -lt 1024;$i++){if($r.spectrum.db10[$i] -gt $r.spectrum.db10[$peak]){$peak=$i}}
 $hz=$peak*$r.spectrum.sample_rate/2048
 if([Math]::Abs($hz-440) -gt 20){throw "Unexpected FFT peak: $hz"}
 $report.checks+=@{name='native PCM spectrum 440Hz';peak_hz=$hz;sample_rate=$r.spectrum.sample_rate}

 $null=Send-Command pause;Start-Sleep -Milliseconds 300
 $a=Send-Command status;Start-Sleep -Milliseconds 300;$b=Send-Command status
 if(!$b.paused -or [Math]::Abs($b.position-$a.position) -gt .2){throw 'Pause failed'}
 $report.checks+=@{name='pause';state=$b}
 $null=Send-Command seek 4;Start-Sleep -Milliseconds 250
 $r=Send-Command status
 if([Math]::Abs($r.position-4) -gt .6){throw 'Seek did not reach target'}
 $report.checks+=@{name='seek';state=$r}
 $null=Send-Command prefetch $fixture
 $r=Send-Command open @{path=$fixture;position=0}
 if(!$r.paused -or [Math]::Abs($r.duration-8) -gt .5){throw 'Persistent paused reopen failed'}
 $report.checks+=@{name='persistent same-process switch';pid=$p.Id;state=$r}
 $null=Send-Command stop
 if(!$p.WaitForExit(5000)){throw 'Helper did not exit'}
 $report.status='completed'
}catch{$report.error=$_.Exception.Message;Write-Warning $report.error}
finally{
 if($p -and !$p.HasExited){$p.StandardInput.Close();if(!$p.WaitForExit(4000)){$p.Kill();$p.WaitForExit()}}
 if($p){$p.Dispose()}
 Remove-Item -LiteralPath $fixture -ErrorAction SilentlyContinue
 $path=Join-Path $OutputDir ('relay-native-smoke-'+(Get-Date -Format yyyyMMdd-HHmmss)+'.json')
 $report|ConvertTo-Json -Depth 8|Set-Content -Encoding UTF8 $path
 Write-Host "Native output smoke report: $path ($($report.status))"
}
if($report.status -ne 'completed'){exit 1}
