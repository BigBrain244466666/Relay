[CmdletBinding()]
param([string]$Baseline,[string]$Candidate,[string]$OutputDir=(Join-Path $PSScriptRoot 'reports'))
$ErrorActionPreference='Stop'
. "$PSScriptRoot/Core.ps1"
if(!$Baseline){$Baseline=Read-Host 'Baseline JSON path (drag report into window)'}
if(!$Candidate){$Candidate=Read-Host 'Candidate JSON path (drag report into window)'}
function Load-Report([string]$Path){
    $p=$Path.Trim().Trim('"').Trim("'")
    $r=Get-Content -LiteralPath $p -Raw|ConvertFrom-Json
    if($r.schema -ne 'relay-tree-benchmark-1'){throw "Unsupported report: $p"}
    return $r
}
$a=Load-Report $Baseline;$b=Load-Report $Candidate
$warnings=[Collections.Generic.List[string]]::new()
if($a.status -ne 'completed' -or $b.status -ne 'completed'){$warnings.Add('At least one run is incomplete.')}
if($a.logical_processors -ne $b.logical_processors){$warnings.Add('Different logical processor counts; CPU comparison is not directly equivalent.')}
if($a.interval_seconds -ne $b.interval_seconds){$warnings.Add('Sampling intervals differ.')}
function Get-Delta($A,$B){
    if($null -eq $A -or $null -eq $B){return [pscustomobject]@{baseline=$A;candidate=$B;delta=$null;change_pct=$null}}
    [pscustomobject]@{baseline=$A;candidate=$B;delta=([double]$B-[double]$A);change_pct=if([double]$A -ne 0){100.0*([double]$B-[double]$A)/[double]$A}else{$null}}
}
function Stat($Obj,[string]$Name){if($null -eq $Obj){return $null};return $Obj.$Name}
$results=@()
foreach($phase in $a.phases){
    $other=@($b.phases|Where-Object id -eq $phase.id)
    if($other.Count -ne 1 -or $phase.status -ne 'completed' -or $other[0].status -ne 'completed'){$warnings.Add("Phase $($phase.id) missing, skipped or incomplete; not compared.");continue}
    $q=$other[0];$x=$phase.summary;$y=$q.summary
    if($phase.planned_seconds -ne $q.planned_seconds){$warnings.Add("Phase $($phase.id) planned duration differs.")}
    if($x.memory_complete_samples -lt $x.sample_count -or $y.memory_complete_samples -lt $y.sample_count){$warnings.Add("Phase $($phase.id): memory totals include incomplete observations.")}
    if($x.cpu_complete_samples -lt ($x.sample_count-1) -or $y.cpu_complete_samples -lt ($y.sample_count-1)){$warnings.Add("Phase $($phase.id): CPU totals may undercount process churn or denied counters.")}
    $metrics=[ordered]@{}
    foreach($metric in @('private_mib','working_mib','cpu_machine_pct')){
        foreach($stat in @('mean','median','p95','peak','change')){
            $metrics["${metric}_$stat"]=Get-Delta (Stat $x.$metric $stat) (Stat $y.$metric $stat)
        }
    }
    $groups=@()
    $names=@(@($x.by_name|ForEach-Object {$_.name})+@($y.by_name|ForEach-Object {$_.name})|Sort-Object -Unique)
    foreach($name in $names){
        $left=@($x.by_name|Where-Object name -eq $name);$right=@($y.by_name|Where-Object name -eq $name)
        $am=$null;$bm=$null;$ac=$null;$bc=$null
        if($left.Count){$am=Stat $left[0].private_mib 'mean';$ac=Stat $left[0].cpu_machine_pct 'mean'}
        if($right.Count){$bm=Stat $right[0].private_mib 'mean';$bc=Stat $right[0].cpu_machine_pct 'mean'}
        $groups+=[pscustomobject]@{name=$name;private_mib_mean=Get-Delta $am $bm;cpu_pct_mean=Get-Delta $ac $bc}
    }
    $results+=[pscustomobject]@{phase=$phase.id;baseline_samples=$x.sample_count;candidate_samples=$y.sample_count;metrics=$metrics;by_name_observed_only=$groups}
}
if(!$results.Count){$warnings.Add('No matching completed phases.')}
$comparison=[ordered]@{schema='relay-tree-comparison-1';baseline=$a.label;candidate=$b.label;warnings=$warnings.ToArray();phases=$results}
Write-Host ""
Write-Host ("{0} -> {1}" -f $a.label,$b.label) -ForegroundColor Cyan
$lines=@(foreach($r in $results){
    foreach($metric in @('private_mib_mean','private_mib_peak','working_mib_mean','cpu_machine_pct_mean','cpu_machine_pct_p95')){
        $v=$r.metrics[$metric]
        [pscustomobject]@{Phase=$r.phase;Metric=$metric;Baseline=if($null -ne $v.baseline){'{0:N2}' -f $v.baseline}else{'N/A'};Candidate=if($null -ne $v.candidate){'{0:N2}' -f $v.candidate}else{'N/A'};Delta=if($null -ne $v.delta){'{0:+0.00;-0.00;0.00}' -f $v.delta}else{'N/A'};Change=if($null -ne $v.change_pct){'{0:+0.0;-0.0;0.0}%' -f $v.change_pct}else{'N/A'}}
    }
})
$lines|Format-Table -AutoSize|Out-Host
foreach($w in $warnings){Write-Warning $w}
New-Item -ItemType Directory -Path $OutputDir -Force|Out-Null
$path=Join-Path (Resolve-Path $OutputDir).Path ('relay-comparison-{0}-{1}.json' -f (Get-Date -Format 'yyyyMMdd-HHmmss'),([Guid]::NewGuid().ToString('N').Substring(0,8)))
Save-Json $comparison $path
Write-Host "Comparison saved: $path" -ForegroundColor Green

