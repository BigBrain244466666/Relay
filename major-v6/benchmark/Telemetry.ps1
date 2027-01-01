# Strict protocol-boundary validation. Required data never receives a synthetic zero.
function Get-OptionalProperty($Object,[string]$Name){
 if($null -eq $Object){return $null}
 if($Object -is [System.Collections.IDictionary]){return $Object[$Name]}
 $property=$Object.PSObject.Properties[$Name]
 if($null -ne $property){return $property.Value}
 return $null
}
function Get-RequiredProperty($Object,[string]$Name,[string]$Context){
 if($null -eq $Object){throw "Invalid telemetry ($Context): object missing"}
 if($Object -is [System.Collections.IDictionary]){
  if(!$Object.Contains($Name)){throw "Invalid telemetry ($Context): $Name missing"}
  $value=$Object[$Name]
 }else{
  $property=$Object.PSObject.Properties[$Name]
  if($null -eq $property){throw "Invalid telemetry ($Context): $Name missing"}
  $value=$property.Value
 }
 if($null -eq $value){throw "Invalid telemetry ($Context): $Name is null"}
 return ,$value
}
function Get-RequiredBool($Object,[string]$Name,[string]$Context){
 $value=Get-RequiredProperty $Object $Name $Context
 if(!($value -is [bool])){throw "Invalid telemetry ($Context): $Name must be Boolean"}
 return $value
}
function Get-RequiredNumber($Object,[string]$Name,[string]$Context){
 $value=Get-RequiredProperty $Object $Name $Context
 if(!($value -is [int] -or $value -is [long] -or $value -is [double] -or $value -is [decimal] -or $value -is [float] -or $value -is [uint32] -or $value -is [uint64])){throw "Invalid telemetry ($Context): $Name must be numeric"}
 $n=[double]$value
 if([double]::IsNaN($n) -or [double]::IsInfinity($n) -or $n -lt 0){throw "Invalid telemetry ($Context): $Name must be finite and nonnegative"}
 return $n
}
function Assert-PhaseState($State,[string]$Phase){
 $expected=switch($Phase){
  'halo_browser'{'browser'}
  'halo_browser_repeat'{'browser'}
  'halo_native_audio'{'native-audio'}
  'halo_integrated'{'socket-integrated'}
  {$_ -in @('halo_rust_quiet','halo_trim','halo_fft','halo_fft_fast','halo_native_lights')}{'socket-spectrum'}
  default{throw "Unknown phase $Phase"}
 }
 $context="status $Phase"
 $mode=Get-RequiredProperty $State 'mode' $context
 if($mode -ne $expected -or (Get-RequiredProperty $State 'phase' $context) -ne $Phase){throw "Playback mode or phase changed ($Phase): $mode"}
 $problem=Get-OptionalProperty $State 'problem'
 if($problem){throw "Playback problem ($Phase): $problem"}
 if(!(Get-RequiredBool $State 'valid' $context) -or !(Get-RequiredBool $State 'playing' $context) -or (Get-RequiredBool $State 'transition' $context)){throw "Playback not valid ($Phase)"}
 $time=Get-RequiredNumber $State 'time' $context
 $width=Get-RequiredNumber $State 'width' $context
 $height=Get-RequiredNumber $State 'height' $context
 $dpr=Get-RequiredNumber $State 'dpr' $context
 if($width -le 0 -or $height -le 0 -or $dpr -le 0){throw "Invalid viewport ($Phase)"}
 $ack=$null;$pidValue=$null;$fftReplies=$null
 $rendererFft=$Phase -in @('halo_fft','halo_fft_fast','halo_native_lights','halo_integrated')
 if((Get-RequiredBool $State 'fft_active' $context) -ne $rendererFft){throw "Renderer FFT mode mismatch ($Phase)"}
 if($mode -ne 'browser'){
  $ack=Get-RequiredNumber $State 'ack' $context
  $pidValue=Get-RequiredNumber $State 'pid' $context
  if($ack -le 0 -or $pidValue -le 0 -or $pidValue -ne [Math]::Floor($pidValue)){throw "Native helper acknowledgement or PID invalid ($Phase)"}
 }
 if($rendererFft){
  $fftReplies=Get-RequiredNumber $State 'fft_total_replies' $context
  if($fftReplies -le 0 -or !(Get-RequiredBool $State 'fft_handshake' $context)){throw "Renderer FFT not ready ($Phase)"}
 }elseif($mode -eq 'native-audio'){
  if(!(Get-RequiredBool $State 'native_pcm_fft' $context)){throw 'Native PCM FFT not ready'}
  $null=Get-RequiredNumber $State 'starvation' $context
 }
 [pscustomobject]@{mode=$mode;time=$time;width=$width;height=$height;dpr=$dpr;ack=$ack;pid=$pidValue;renderer_fft=$rendererFft;fft_replies=$fftReplies}
}
function Assert-PhaseProgress($Current,$Initial,$Prior,[bool]$RequireAdvance){
 if($Current.mode -ne $Initial.mode -or $Current.width -ne $Initial.width -or $Current.height -ne $Initial.height -or $Current.dpr -ne $Initial.dpr -or $Current.pid -ne $Initial.pid){throw 'Playback mode, helper PID or viewport changed during measurement'}
 if($RequireAdvance -and ($Current.time -le $Prior.time -or ($Current.mode -ne 'browser' -and $Current.ack -le $Prior.ack))){throw 'Playback or native acknowledgements stopped advancing'}
 if($RequireAdvance -and $Current.renderer_fft -and $Current.fft_replies -le $Prior.fft_replies){throw 'Native renderer FFT replies stopped advancing'}
}
function Assert-FrameSeries($Frames){
 if($null -eq $Frames -or @($Frames).Count -eq 0){throw 'No browser frame timing observations'}
 $positive=$false
 foreach($frame in $Frames){
  $n=Get-RequiredNumber @{value=$frame} 'value' 'frame interval'
  if($n -gt 0){$positive=$true}
 }
 if(!$positive){throw 'No positive frame timing observations'}
}
