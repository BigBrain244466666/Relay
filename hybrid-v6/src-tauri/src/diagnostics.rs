//! Local-only diagnostics. Backend error text can contain device information; review before sharing.
use serde::Serialize;
use std::{collections::VecDeque,fs::{self,File,OpenOptions},io::Write,path::{Path,PathBuf},time::{Instant,SystemTime,UNIX_EPOCH}};
const MAX_EVENTS:usize=16384;
const MAX_SAMPLES:usize=3600;
#[derive(Serialize)]
struct Event { elapsed_ms:u64, kind:&'static str, value:Option<f64>, detail:Option<String> }
#[derive(Serialize)]
struct Sample { elapsed_ms:u64, state:&'static str, working_set_bytes:Option<u64>, private_commit_bytes:Option<u64>, cpu_total_machine_percent:Option<f64>, decoder_children:usize, decoder_sampled:usize, decoder_working_bytes:Option<u64>, decoder_private_bytes:Option<u64>, decoder_cpu_machine_percent:Option<f64> }
#[derive(Serialize)]
struct FrameSample { state:&'static str, interval_ms:Option<f64>, update_cpu_wall_ms:f64 }
pub struct Diagnostics {
    start:Instant, last:Instant, prev:Option<(u64,Instant,&'static str)>, events:VecDeque<Event>,
    samples:VecDeque<Sample>, log:Option<File>, pub log_error:Option<String>, logical_cpus:usize,
    pub track_count:usize, pub first_frame_ms:Option<u64>,
    renderer:&'static str, dropped_events:u64, log_events:usize, child_prev:std::collections::HashMap<u32,(u64,Instant)>, frames:VecDeque<FrameSample>,last_frame:Option<(Instant,&'static str)>,
}
impl Diagnostics {
    pub fn new(start:Instant,renderer:&'static str)->Self{
        let log=open_log();
        let (log,log_error)=match log{Ok(f)=>(Some(f),None),Err(e)=>(None,Some(e.to_string()))};
        let mut d=Self{start,last:Instant::now(),prev:None,events:VecDeque::new(),samples:VecDeque::new(),log,log_error,logical_cpus:std::thread::available_parallelism().map(|n|n.get()).unwrap_or(1),track_count:0,first_frame_ms:None,renderer,dropped_events:0,log_events:0,child_prev:Default::default(),frames:VecDeque::new(),last_frame:None};
        d.event("app_started",None);d
    }
    fn elapsed(&self)->u64{self.start.elapsed().as_millis().min(u64::MAX as u128) as u64}
    pub fn first_frame(&mut self){if self.first_frame_ms.is_none(){let ms=self.elapsed();self.first_frame_ms=Some(ms);self.event("first_ui_update_ms",Some(ms as f64));}}
    pub fn event(&mut self,kind:&'static str,value:Option<f64>){
        self.record(kind,value,None);
    }
    pub fn detail(&mut self,kind:&'static str,detail:&str){self.record(kind,None,Some(detail.chars().take(512).collect()));}
    pub fn reset_benchmark_samples(&mut self){
        self.samples.retain(|s|!s.state.starts_with("benchmark_"));
        self.frames.retain(|s|!s.state.starts_with("benchmark_"));
        self.prev=None;self.last_frame=None;self.events.clear();self.dropped_events=0;self.child_prev.clear();
    }
    fn record(&mut self,kind:&'static str,value:Option<f64>,detail:Option<String>){
        let e=Event{elapsed_ms:self.elapsed(),kind,value,detail};
        // Independent bounded disk log and rolling export. A new benchmark starts a fresh export window.
        if self.log_events<65536{
            if let Some(f)=&mut self.log{
                if let Err(err)=serde_json::to_writer(&mut *f,&e).map_err(std::io::Error::other).and_then(|_|f.write_all(b"\n")){
                    self.log_error=Some(err.to_string());self.log=None;
                }else{self.log_events+=1;}
            }
        }
        if self.events.len()==MAX_EVENTS{self.events.pop_front();self.dropped_events+=1;}
        self.events.push_back(e);
    }
    pub fn sample(&mut self,state:&'static str){
        let now=Instant::now();
        let interval=if state=="idle"||state=="paused"{5.0}else{1.0};
        if now.duration_since(self.last).as_secs_f64()<interval{return}
        self.last=now;
        let (working,private,ticks)=process_stats();
        let mut cpu=None;
        if let Some(t)=ticks {
            if let Some((previous,at,old_state))=self.prev {
                if old_state==state {cpu=t.checked_sub(previous).map(|delta|delta as f64/10_000_000.0/now.duration_since(at).as_secs_f64()/self.logical_cpus as f64*100.0);}
            }
            self.prev=Some((t,now,state));
        }else{self.prev=None;}
        let (child_count,children)=crate::resources::snapshot();
        let complete=child_count==children.len();
        let mem=complete.then(||children.iter().map(|p|p.working).sum::<u64>());
        let child_private=complete.then(||children.iter().map(|p|p.private).sum::<u64>());
        let mut delta=0.0;let mut comparable=complete;
        let mut current=std::collections::HashMap::new();
        for p in &children{
            if let Some((old,at))=self.child_prev.get(&p.pid){if let Some(d)=p.ticks.checked_sub(*old){delta+=d as f64/10_000_000.0/now.duration_since(*at).as_secs_f64()/self.logical_cpus as f64*100.0;}else{comparable=false;}}
            else{comparable=false;}
            current.insert(p.pid,(p.ticks,now));
        }
        if self.child_prev.keys().any(|p|!current.contains_key(p)){comparable=false;}
        self.child_prev=current;
        if self.samples.len()==MAX_SAMPLES{self.samples.pop_front();}
        self.samples.push_back(Sample{elapsed_ms:self.elapsed(),state,working_set_bytes:working,private_commit_bytes:private,cpu_total_machine_percent:cpu,decoder_children:child_count,decoder_sampled:children.len(),decoder_working_bytes:mem,decoder_private_bytes:child_private,decoder_cpu_machine_percent:comparable.then_some(delta)});
    }
    pub fn frame(&mut self,start:Instant,state:&'static str){
        let active=matches!(state,"playback_with_halo"|"playback_no_halo"|"benchmark_halo"|"benchmark_playback"|"benchmark_switch"|"benchmark_seek");
        if !active{self.last_frame=None;return}
        let interval_ms=self.last_frame.filter(|(_,s)|*s==state).map(|(p,_)|start.duration_since(p).as_secs_f64()*1000.0);
        self.last_frame=Some((start,state));
        if self.frames.len()==10000{self.frames.pop_front();}
        self.frames.push_back(FrameSample{state,interval_ms,update_cpu_wall_ms:start.elapsed().as_secs_f64()*1000.0});
    }
    pub fn bridge_events(&self)->serde_json::Value{
        serde_json::json!({"events":self.events,"dropped_events":self.dropped_events,"log_error":self.log_error})
    }
    pub fn automatic_report(&self)->Result<PathBuf,String>{
        let base=std::env::var_os("LOCALAPPDATA").map(PathBuf::from).unwrap_or_else(std::env::temp_dir);
        let dir=base.join("RelayHybridAlpha").join("reports");fs::create_dir_all(&dir).map_err(|e|e.to_string())?;
        let stamp=SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_millis();
        let path=dir.join(format!("benchmark-{stamp}-{}.json",std::process::id()));self.export(&path)?;Ok(path)
    }
    pub fn display(&self)->String{
        self.samples.back().map(|s|format!("Working set: {} MiB | CPU: {} | {} samples",
            s.working_set_bytes.map(|b|format!("{:.1}",b as f64/1048576.0)).unwrap_or_else(||"n/a".into()),
            s.cpu_total_machine_percent.map(|x|format!("{x:.1}%")).unwrap_or_else(||"n/a".into()),self.samples.len())).unwrap_or_else(||"Collecting diagnostics…".into())
    }
    pub fn export(&self,path:&Path)->Result<(),String>{
        let mut summaries=serde_json::Map::new();
        for state in ["idle","importing","playback_with_halo","playback_no_halo","paused","benchmark_idle","benchmark_playback","benchmark_halo","benchmark_paused","benchmark_switch","benchmark_seek","opening"] {
            let rows:Vec<_>=self.samples.iter().filter(|s|s.state==state).collect();
            summaries.insert(state.to_owned(),serde_json::json!({"sample_count":rows.len(),
                "working_set_mib":summary(rows.iter().filter_map(|s|s.working_set_bytes.map(|b|b as f64/1048576.0)).collect()),
                "private_commit_mib":summary(rows.iter().filter_map(|s|s.private_commit_bytes.map(|b|b as f64/1048576.0)).collect()),
                "cpu_machine_percent":summary(rows.iter().filter_map(|s|s.cpu_total_machine_percent).collect()),
                "decoder_private_mib":summary(rows.iter().filter_map(|s|s.decoder_private_bytes.map(|b|b as f64/1048576.0)).collect()),
                "decoder_working_mib":summary(rows.iter().filter_map(|s|s.decoder_working_bytes.map(|b|b as f64/1048576.0)).collect()),
                "decoder_cpu_machine_percent":summary(rows.iter().filter_map(|s|s.decoder_cpu_machine_percent).collect()),
                "ui_update_interval_ms":summary(self.frames.iter().filter(|s|s.state==state).filter_map(|s|s.interval_ms).collect()),
                "ui_update_work_wall_ms":summary(self.frames.iter().filter(|s|s.state==state).map(|s|s.update_cpu_wall_ms).collect())}));
        }
        let doc=serde_json::json!({"schema":"relay-native-diagnostics-5","version":env!("CARGO_PKG_VERSION"),"renderer":self.renderer,"platform":std::env::consts::OS,"logical_cpus":self.logical_cpus,"first_ui_update_ms":self.first_frame_ms,"track_count":self.track_count,"audio_underrun_count":null,"notes":"Process working set and private commit, CPU normalized by available logical CPUs; first UI update is not first visible frame; idle/paused sampled at 5 s, active/benchmark at 1 s; rolling last 3600 samples and 10000 active UI update timings; CPU omitted across observed state changes. UI timing is not GPU present timing; first PCM pull is not audible latency; Rodio does not expose hardware underrun counts. stream_starvation_frames counts software-inserted silence frames only for the FFmpeg PCM source; not device underruns. Decoder subprocess memory/CPU are separate sampled fields; short-lived processes between samples are missed, CPU null on PID changes or incomplete snapshots. Events reset at benchmark start; export retains up to 16384 events and reports drops. Backend error text may contain device information; review before sharing.","summary_by_state":summaries,"events_dropped":self.dropped_events,"events":self.events,"samples":self.samples,"ui_frames":self.frames});
        let mut file=OpenOptions::new().write(true).create_new(true).open(path).map_err(|e|format!("Could not create report (choose a new filename): {e}"))?;
        serde_json::to_writer_pretty(&mut file,&doc).map_err(|e|e.to_string())?;
        file.flush().map_err(|e|e.to_string())
    }
}
fn summary(mut xs:Vec<f64>)->serde_json::Value{
    if xs.is_empty(){return serde_json::Value::Null}
    xs.sort_by(f64::total_cmp);let n=xs.len();let p95=((n as f64*0.95).ceil() as usize).saturating_sub(1);
    serde_json::json!({"count":n,"mean":xs.iter().sum::<f64>()/n as f64,"p95":xs[p95],"peak":xs[n-1]})
}
fn open_log()->std::io::Result<File>{
    let base=std::env::var_os("LOCALAPPDATA").map(PathBuf::from).unwrap_or_else(std::env::temp_dir);
    let dir=base.join("RelayHybridAlpha").join("logs");fs::create_dir_all(&dir)?;
    let stamp=SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_millis();
    OpenOptions::new().write(true).create_new(true).open(dir.join(format!("session-{stamp}-{}.jsonl",std::process::id())))
}
#[cfg(windows)]
fn process_stats()->(Option<u64>,Option<u64>,Option<u64>){
    use std::ffi::c_void;
    #[repr(C)] struct FileTime {low:u32,high:u32}
    #[repr(C)] struct Counters {cb:u32,page_fault:u32,peak_working:usize,working:usize,peak_paged:usize,paged:usize,peak_nonpaged:usize,nonpaged:usize,pagefile:usize,peak_pagefile:usize,private:usize}
    #[link(name="kernel32")] extern "system" {
        fn GetCurrentProcess()->*mut c_void;
        fn GetProcessTimes(h:*mut c_void,creation:*mut FileTime,exit:*mut FileTime,kernel:*mut FileTime,user:*mut FileTime)->i32;
    }
    #[link(name="psapi")] extern "system" {
        fn GetProcessMemoryInfo(h:*mut c_void,counters:*mut Counters,size:u32)->i32;
    }
    unsafe {
        let h=GetCurrentProcess();let mut m:Counters=std::mem::zeroed();m.cb=std::mem::size_of::<Counters>() as u32;
        let cb=m.cb;let ok=GetProcessMemoryInfo(h,&mut m,cb)!=0;
        let mut c:FileTime=std::mem::zeroed();let mut e:FileTime=std::mem::zeroed();let mut k:FileTime=std::mem::zeroed();let mut u:FileTime=std::mem::zeroed();
        let timed=GetProcessTimes(h,&mut c,&mut e,&mut k,&mut u)!=0;
        let ticks=|t:FileTime|((t.high as u64)<<32)|t.low as u64;
        (ok.then_some(m.working as u64),ok.then_some(m.private as u64),timed.then(||ticks(k)+ticks(u)))
    }
}
#[cfg(not(windows))]
fn process_stats()->(Option<u64>,Option<u64>,Option<u64>){(None,None,None)}
#[cfg(test)]
mod tests{
    use super::*;
    #[test]fn summary_empty_and_percentile(){
        assert!(summary(vec![]).is_null());
        let value=summary((1..=20).map(|n|n as f64).collect());
        assert_eq!(value["mean"].as_f64(),Some(10.5));
        assert_eq!(value["p95"].as_f64(),Some(19.0));
        assert_eq!(value["peak"].as_f64(),Some(20.0));
    }
    #[test]fn event_window_retains_stress_and_reports_overflow(){let mut d=Diagnostics::new(Instant::now(),"test");d.log=None;d.reset_benchmark_samples();for _ in 0..1000{d.event("benchmark_switch",Some(1.0));}assert_eq!(d.events.len(),1000);assert_eq!(d.dropped_events,0);for _ in 0..MAX_EVENTS{d.event("extra",None);}assert_eq!(d.events.len(),MAX_EVENTS);assert_eq!(d.dropped_events,1000);d.reset_benchmark_samples();assert!(d.events.is_empty());assert_eq!(d.dropped_events,0);}
    #[cfg(windows)]
    #[test]fn process_stats_available(){let (working,private,ticks)=process_stats();assert!(working.unwrap_or(0)>0);assert!(private.unwrap_or(0)>0);assert!(ticks.is_some());}
}
