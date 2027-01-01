$ErrorActionPreference='Stop'
. "$PSScriptRoot/Core.ps1"
. "$PSScriptRoot/Telemetry.ps1"
$fixtures=Get-Content "$PSScriptRoot/Telemetry-Fixtures.json" -Raw|ConvertFrom-Json
$pass=0
function Check([bool]$Condition,[string]$Name){if(!$Condition){throw "FAIL: $Name"};Write-Host "PASS: $Name";$script:pass++}
function Clone($v){$v|ConvertTo-Json -Depth 8|ConvertFrom-Json}
function Reject([scriptblock]$Test,[string]$Name){$caught=$false;try{& $Test|Out-Null}catch{$caught=$true;if($_.FullyQualifiedErrorId -like '*PropertyNotFound*'){throw}};Check $caught $Name}
foreach($phase in @('halo_browser','halo_native_audio','halo_browser_repeat')){
 $raw=$fixtures.PSObject.Properties[$phase].Value
 $initial=Assert-PhaseState $raw $phase
 $next=Clone $raw;$next.time+=1;if($phase -eq 'halo_native_audio'){$next.ack+=10}
 $current=Assert-PhaseState $next $phase
 Assert-PhaseProgress $current $initial $initial $true
 Check $true "Actual recorded $phase telemetry accepted and advancing replay"
 Reject {Assert-PhaseProgress $initial $initial $initial $true} "Stopped playback rejected: $phase"
 foreach($field in @('time','valid','width','playing','fft_active')){
  $bad=Clone $raw;$bad.PSObject.Properties.Remove($field)
  Reject {Assert-PhaseState $bad $phase} "$phase missing $field"
 }
 foreach($value in @($null,'10',-1,[double]::NaN,[double]::PositiveInfinity)){
  $bad=Clone $raw;$bad.time=$value
  Reject {Assert-PhaseState $bad $phase} "$phase invalid time"
 }
 $bad=Clone $raw;$bad.valid='true';Reject {Assert-PhaseState $bad $phase} "$phase string Boolean rejected"
 $bad=Clone $raw;$bad.width+=1;$changed=Assert-PhaseState $bad $phase
 Reject {Assert-PhaseProgress $changed $initial $initial $false} "$phase changed viewport rejected"
}
$raw=$fixtures.halo_native_audio
Check ($null -eq (Get-OptionalProperty $raw 'fft_total_replies')) 'Native audio has no renderer FFT counter'
Check ($null -eq (Get-OptionalProperty @{state='passed'} 'error')) 'Success preflight has no error'
$bad=Clone $raw;$bad.native_pcm_fft=$false;Reject {Assert-PhaseState $bad 'halo_native_audio'} 'Native PCM FFT required'
$bad=Clone $raw;$bad.PSObject.Properties.Remove('native_pcm_fft');Reject {Assert-PhaseState $bad 'halo_native_audio'} 'Missing native PCM FFT rejected'
$bad=Clone $raw;$bad.pid=$null;Reject {Assert-PhaseState $bad 'halo_native_audio'} 'Missing native PID rejected'
$initial=Assert-PhaseState $raw 'halo_native_audio';$bad=Clone $raw;$bad.pid+=1;$current=Assert-PhaseState $bad 'halo_native_audio'
Reject {Assert-PhaseProgress $current $initial $initial $false} 'Changed helper PID rejected'
$bad=Clone $raw;$bad.time+=1;$current=Assert-PhaseState $bad 'halo_native_audio'
Reject {Assert-PhaseProgress $current $initial $initial $true} 'Stale PCM sequence rejected'
foreach($phase in @('halo_rust_quiet','halo_trim','halo_fft','halo_fft_fast','halo_native_lights','halo_integrated')){
 $s=Clone $fixtures.halo_browser;$s.phase=$phase;$s.mode=if($phase -eq 'halo_integrated'){'socket-integrated'}else{'socket-spectrum'}
 $s.ack=1;$s.pid=5;$s.fft_active=$phase -in @('halo_fft','halo_fft_fast','halo_native_lights','halo_integrated');$s.fft_handshake=$s.fft_active;$s.fft_total_replies=20
 $a=Assert-PhaseState $s $phase;Check $true "$phase renderer contract"
 if($s.fft_active){
  $s.time+=1;$s.ack+=1;$b=Assert-PhaseState $s $phase;Reject {Assert-PhaseProgress $b $a $a $true} 'Renderer FFT stalled rejected'
  $s.PSObject.Properties.Remove('fft_total_replies');Reject {Assert-PhaseState $s $phase} 'Renderer FFT missing counter rejected'
 }
}
Assert-FrameSeries @(1,16,17);Check $true 'Frame series accepted'
Reject {Assert-FrameSeries @()} 'Empty frame series rejected'
Reject {Assert-FrameSeries @('16')} 'String frame timing rejected'
Reject {Assert-FrameSeries @(0,0)} 'Zero-only frame timing rejected'
Write-Host "$pass telemetry checks passed"
