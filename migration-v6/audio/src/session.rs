use crate::audio::Player;
use crate::{dsp::{Params,Tap},fft::Analyzer};
use std::sync::Arc;
use serde_json::{json,Value};
use std::{io::{BufRead,Read,Write},sync::mpsc,time::{Duration,Instant},path::PathBuf};
fn reply(v:Value)->Result<(),String>{
    let mut out=std::io::stdout().lock();
    writeln!(out,"{}",v).and_then(|_|out.flush()).map_err(|e|e.to_string())
}
struct Spectrum { analyzer:Analyzer, tap:Option<Arc<Tap>>, epoch:u64, seq:u64, cached:Option<Value> }
impl Spectrum {
 fn new()->Self{Self{analyzer:Analyzer::new(),tap:None,epoch:0,seq:0,cached:None}}
 fn read(&mut self,p:&Player)->Option<Value>{
    let tap=p.tap()?;let (epoch,seq,pcm)=tap.snapshot()?;
    let reset=self.tap.as_ref().map_or(true,|t|!Arc::ptr_eq(t,&tap))||self.epoch!=epoch;
    if reset||seq!=self.seq{
      let start=Instant::now();let db=self.analyzer.analyze(&pcm,reset);
      self.cached=Some(json!({"seq":seq,"epoch":epoch,"clock_generation":p.generation(),"sample_rate":tap.rate,"position":p.position(),"window_center_estimate":(p.position()-1024.0*p.tempo()/tap.rate.max(1) as f32).max(0.0),"compute_us":start.elapsed().as_micros().min(u64::MAX as u128) as u64,"db10":db.iter().map(|v|(v*10.).round() as i16).collect::<Vec<_>>()}));
      self.tap=Some(tap);self.epoch=epoch;self.seq=seq;
    }
    self.cached.clone()
 }
}
fn parameters(v:&Value)->Result<Params,String>{
 let read=|key:&str,max:f64|v[key].as_f64().filter(|n|n.is_finite()&&*n>=0.&&*n<=max).map(|n|n as f32).ok_or_else(||format!("Invalid DSP {key}"));
 Ok(Params{gain:read("gain",2.)?,bass:read("bass",2.)?,treble:read("treble",2.)?,width:read("width",2.)?,reverb:read("reverb",1.)?})
}
fn status(p:&mut Player)->Value{
    p.refresh();
    json!({"ok":true,"position":p.position(),"clock_generation":p.generation(),"tempo":p.tempo(),"duration":p.duration,"playing":p.playing(),"paused":p.paused(),"finished":p.finished(),"starvation":p.starvation_frames(),"level":p.level(),"error":p.stream_error.take()})
}
fn wait_operation(p:&mut Player,seek:bool)->Result<(),String>{
    let until=Instant::now()+Duration::from_secs(15);
    while Instant::now()<until {
        p.refresh();
        if seek {if let Some(result)=p.take_seek_result(){return result.map(|_|())}}
        else if let Some(result)=p.take_open_result(){return result.map(|_|()).map_err(|e|e.to_string())}
        std::thread::sleep(Duration::from_millis(15));
    }
    Err("Native audio operation timed out".into())
}
pub fn run()->Result<(),String>{
    let mut path=PathBuf::from(std::env::args_os().nth(2).ok_or("Missing local path")?);
    let offset=std::env::args().nth(3).ok_or("Missing position")?.parse::<f32>().map_err(|_|"Invalid position")?;
    let (tx,rx)=mpsc::sync_channel(1);
    // EOF (parent gone), oversized line or idle heartbeat expiry ends the session.
    std::thread::spawn(move||{
        let stdin=std::io::stdin();let mut input=stdin.lock();
        loop {let mut line=String::new();match input.by_ref().take(4097).read_line(&mut line){
            Ok(n) if n>0&&n<=4096&&line.ends_with('\n')=>{if tx.send(line).is_err(){break}},
            _=>break
        }}
    });
    let mut p=Player::new(egui::Context::default());
    let mut spectrum=Spectrum::new();
    p.set_volume(0.15);
    p.request_paused(&path,offset)?;
    if let Err(e)=wait_operation(&mut p,false){reply(json!({"ok":false,"error":e}))?;return Ok(())}
    reply(status(&mut p))?;
    loop {
        let line=match rx.recv_timeout(Duration::from_secs(8)){Ok(s)=>s,Err(_)=>break};
        let request:Value=match serde_json::from_str(&line){Ok(v)=>v,Err(_)=>{reply(json!({"ok":false,"error":"Invalid JSON"}))?;continue}};
        let cmd=request["action"].as_str().unwrap_or("");
        let result=match cmd{
            "status"|"spectrum"=>Ok(()),
            "dsp"=>parameters(&request["value"]).map(|v|p.configure(v)),
            "speed"=>request["value"].as_f64().filter(|v|v.is_finite()&&*v>=0.5&&*v<=2.).ok_or("Invalid speed".to_owned()).and_then(|v|p.speed(v as f32)).and_then(|_|wait_operation(&mut p,true)),
            "metadata"=>{reply(json!({"ok":true,"metadata":crate::metadata_cache::lookup(&path)}))?;continue},
            "open"=>{let next=request["value"]["path"].as_str().map(PathBuf::from).ok_or("Missing path".to_owned());let pos=request["value"]["position"].as_f64().filter(|v|v.is_finite()&&*v>=0.&&*v<=1e9).ok_or("Invalid position".to_owned());next.and_then(|next|pos.and_then(|v|{p.pause();p.request_paused(&next,v as f32)?;wait_operation(&mut p,false)?;path=next;Ok(())}))},
            "prefetch"=>request["value"].as_str().map(|v|p.prefetch(&PathBuf::from(v))).ok_or("Invalid prefetch path".to_owned()),
            "pause"=>{p.pause();Ok(())},
            "resume"=>{p.resume();Ok(())},
            "seek"=>request["value"].as_f64().filter(|v|v.is_finite()&&*v>=0.0&&*v<=1e9).ok_or("Invalid seek".to_owned()).and_then(|v|p.seek(v as f32)).and_then(|_|wait_operation(&mut p,true)),
            "volume"=>request["value"].as_f64().filter(|v|v.is_finite()&&*v>=0.0&&*v<=0.2).ok_or("Volume outside experimental limit".to_owned()).map(|v|p.set_volume(v as f32)),
            "stop"=>{p.stop();reply(json!({"ok":true}))?;break},
            _=>Err("Unknown command".to_owned())
        };
        if let Err(e)=result{reply(json!({"ok":false,"error":e}))?;break}
        let mut state=status(&mut p);
        if cmd=="spectrum" {state["spectrum"]=serde_json::to_value(spectrum.read(&p)).map_err(|e|e.to_string())?;}
        reply(state)?;
    }
    p.stop();Ok(())
}
