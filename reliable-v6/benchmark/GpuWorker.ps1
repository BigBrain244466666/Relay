param([Parameter(Mandatory=$true)][string]$TargetPath,[Parameter(Mandatory=$true)][string]$OutputPath,[Parameter(Mandatory=$true)][string]$ParentKey)
$ErrorActionPreference='Stop'
. "$PSScriptRoot/Core.ps1"
Add-Type -Path "$PSScriptRoot/Native.cs"
while($true){
 $parentId=[int]($ParentKey.Split(':')[0]);$parent=@([RelayBench.Native]::Snapshot()|Where-Object Pid -eq $parentId)
 if($parent.Count -ne 1 -or (Get-Key $parent[0]) -ne $ParentKey){break}
 try{$target=Get-Content -LiteralPath $TargetPath -Raw|ConvertFrom-Json}catch{Start-Sleep -Milliseconds 300;continue}
 if(!$target.token){Start-Sleep -Milliseconds 300;continue}
 $start=[DateTime]::UtcNow;$ids=@{};$pre=@{};$post=@{};$counters=@();$err=$null
 try{
  foreach($p in [RelayBench.Native]::Snapshot()){if($null -ne $p.Created){$pre[[int]$p.Pid]=Get-Key $p}}
  $raw=Get-Counter -Counter '\GPU Engine(*)\Utilization Percentage','\GPU Process Memory(*)\Dedicated Usage','\GPU Process Memory(*)\Shared Usage' -ErrorAction Stop
  foreach($p in [RelayBench.Native]::Snapshot()){if($null -ne $p.Created){$post[[int]$p.Pid]=Get-Key $p}}
  foreach($p in $target.processes){$id=[int]$p.pid;if($pre.ContainsKey($id) -and $post.ContainsKey($id) -and $p.identity -eq $pre[$id] -and $p.identity -eq $post[$id]){$ids[$id]=$p.identity}}
  $current=Get-Content -LiteralPath $TargetPath -Raw|ConvertFrom-Json
  if($current.token -ne $target.token){continue}
  $counters=@(foreach($v in $raw.CounterSamples){Convert-GpuCounter $v $ids})
 }catch{$err=$_.Exception.Message}
 $record=[pscustomobject]@{phase=$target.phase;token=$target.token;target_utc=$target.utc;start_utc=$start.ToString('o');end_utc=[DateTime]::UtcNow.ToString('o');status=if($err){'unavailable'}else{'ok'};error=$err;counters=$counters}
 Save-Json $record (Join-Path $OutputPath ([Guid]::NewGuid().ToString('N')+'.json'))
 Start-Sleep -Milliseconds 250
}
