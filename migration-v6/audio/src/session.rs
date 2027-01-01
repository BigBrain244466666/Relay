use crate::audio::Player;
use serde_json::{json,Value};
use std::{io::{BufRead,Read,Write},sync::mpsc,time::{Duration,Instant},path::PathBuf};
fn reply(v:Value)->Result<(),String>{
    let mut out=std::io::stdout().lock();
    writeln!(out,"{}",v).and_then(|_|out.flush()).map_err(|e|e.to_string())
}
fn status(p:&mut Player)->Value{
    p.refresh();
    json!({"ok":true,"position":p.position(),"duration":p.duration,"playing":p.playing(),"paused":p.paused(),"finished":p.finished(),"starvation":p.starvation_frames(),"level":p.level(),"error":p.stream_error.take()})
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
    let path=PathBuf::from(std::env::args_os().nth(2).ok_or("Missing local path")?);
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
    p.set_volume(0.15);
    p.request_paused(&path,offset)?;
    if let Err(e)=wait_operation(&mut p,false){reply(json!({"ok":false,"error":e}))?;return Ok(())}
    reply(status(&mut p))?;
    loop {
        let line=match rx.recv_timeout(Duration::from_secs(8)){Ok(s)=>s,Err(_)=>break};
        let request:Value=match serde_json::from_str(&line){Ok(v)=>v,Err(_)=>{reply(json!({"ok":false,"error":"Invalid JSON"}))?;continue}};
        let cmd=request["action"].as_str().unwrap_or("");
        let result=match cmd{
            "status"=>Ok(()),
            "pause"=>{p.pause();Ok(())},
            "resume"=>{p.resume();Ok(())},
            "seek"=>request["value"].as_f64().filter(|v|v.is_finite()&&*v>=0.0&&*v<=1e9).ok_or("Invalid seek".to_owned()).and_then(|v|p.seek(v as f32)).and_then(|_|wait_operation(&mut p,true)),
            "volume"=>request["value"].as_f64().filter(|v|v.is_finite()&&*v>=0.0&&*v<=0.2).ok_or("Volume outside experimental limit".to_owned()).map(|v|p.set_volume(v as f32)),
            "stop"=>{p.stop();reply(json!({"ok":true}))?;break},
            _=>Err("Unknown command".to_owned())
        };
        if let Err(e)=result{reply(json!({"ok":false,"error":e}))?;break}
        reply(status(&mut p))?;
    }
    p.stop();Ok(())
}
