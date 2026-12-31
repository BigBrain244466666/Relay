 //! Muted, generated non-musical test signals. No user audio is altered.
use crate::{audio::Player,diagnostics::Diagnostics,streaming};
use std::{fs::OpenOptions,io::{BufWriter,Write},path::{Path,PathBuf},time::{Duration,Instant,SystemTime,UNIX_EPOCH},sync::mpsc};
const SECONDS:[u64;6]=[30,60,60,30,20,0];
const STATES:[&str;6]=["benchmark_idle","benchmark_playback","benchmark_halo","benchmark_paused","benchmark_switch","benchmark_seek"];
pub struct Benchmark{
    path:PathBuf,other:PathBuf,phase:usize,started:Instant,old_volume:f32,waiting:Option<Instant>,
    switches:u32,reused:u32,prefetch_hits:u32,next_switch:Instant,stress:bool,seeks:u32,
    seek_waiting:Option<(Instant,f32)>,seek_opened:bool,
    preparing:Option<mpsc::Receiver<Result<(),String>>>,prepare_cancel:streaming::Cancel,
    starting_starvation:u64,
}
impl Benchmark{
    pub fn new(player:&mut Player,diag:&mut Diagnostics,stress:bool)->Result<Self,String>{
        let path=std::env::temp_dir().join(format!("relay-bench-{}-{}.wav",std::process::id(),SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_nanos()));
        let other=path.with_extension(if stress{"alt.webm"}else{"alt.wav"});
        let token=streaming::cancel_token();
        write_fixture(&path,150).map_err(|e|e.to_string())?;
        let preparing=if stress{
            let p=other.clone();let cancel=token.clone();let (tx,rx)=mpsc::channel();
            std::thread::spawn(move||{
                let result=write_opus_fixture(&p,&cancel);
                if result.is_err()||streaming::cancelled(&cancel){let _=std::fs::remove_file(&p);}
                if tx.send(result).is_err(){let _=std::fs::remove_file(&p);}
            });
            Some(rx)
        }else{
            if let Err(e)=write_fixture(&other,10){let _=std::fs::remove_file(&path);return Err(e.to_string())}
            None
        };
        let old_volume=player.volume;player.stop();player.set_volume(0.0);
        diag.reset_benchmark_samples();diag.event("benchmark_started",None);
        diag.detail("benchmark_mode",if stress{"stress_mixed_wav_webm"}else{"standard"});
        diag.detail("benchmark_phase",if stress{"benchmark_switch"}else{"benchmark_idle"});
        let now=Instant::now();
        Ok(Self{path,other,phase:if stress{4}else{0},started:now,old_volume,waiting:None,switches:0,reused:0,prefetch_hits:0,next_switch:now,stress,seeks:0,seek_waiting:None,seek_opened:false,preparing,prepare_cancel:token,starting_starvation:player.starvation_frames()})
    }
    pub fn state(&self)->&'static str{STATES[self.phase]}
    pub fn halo(&self)->bool{self.phase==2}
    fn switch_target(&self)->u32{if self.stress{100}else{10}}
    pub fn progress(&self)->String{
        if self.preparing.is_some(){return "Generating muted Opus fixture...".into()}
        if self.phase==4{format!("Track switches: {} / {} (muted)",self.switches,self.switch_target())}
        else if self.phase==5{format!("Streaming seeks: {} / 20 (muted)",self.seeks)}
        else{format!("{} - {} / {} s (muted test)",self.state(),self.started.elapsed().as_secs().min(SECONDS[self.phase]),SECONDS[self.phase])}
    }
    pub fn tick(&mut self,player:&mut Player,diag:&mut Diagnostics)->Result<bool,String>{
        if let Some(rx)=&self.preparing{
            match rx.try_recv(){
                Ok(result)=>{result?;self.preparing=None;self.next_switch=Instant::now();diag.detail("benchmark_phase","benchmark_switch");},
                Err(mpsc::TryRecvError::Empty)=>return Ok(false),
                Err(mpsc::TryRecvError::Disconnected)=>return Err("Fixture generation worker stopped".into())
            }
        }
        if let Some(start)=self.waiting{
            let Some(result)=player.take_open_result() else{return Ok(false)};
            self.waiting=None;
            let stats=result.map_err(|e|e.to_string())?;
            let elapsed=start.elapsed().as_secs_f64()*1000.0;
            if self.phase==4{
                self.switches+=1;if stats.reused{self.reused+=1;}if stats.prefetched{self.prefetch_hits+=1;}
                diag.event("benchmark_switch_open_ms",Some(elapsed));
                diag.event("benchmark_switch_output_reused",Some(if stats.reused{1.0}else{0.0}));
                diag.event("benchmark_switch_prefetch_hit",Some(if stats.prefetched{1.0}else{0.0}));
                diag.event("benchmark_switch_streamed",Some(if stats.streamed{1.0}else{0.0}));
                diag.event("benchmark_switch_output_ms",Some(stats.output_ms));if stats.streamed{diag.event("benchmark_switch_probe_ms",Some(stats.probe_ms));diag.event("benchmark_switch_pcm_start_ms",Some(stats.pcm_start_ms));}
                self.next_switch=Instant::now()+Duration::from_millis(if self.stress{250}else{2000});
                if self.stress&&self.switches<self.switch_target(){
                    let path=if self.switches%2==0{&self.other}else{&self.path};player.prefetch(path);
                }
            }else if self.phase==5 {
                self.seek_opened=true;self.next_switch=Instant::now()+Duration::from_millis(200);
                if !stats.streamed{return Err("Stress seek fixture did not use streaming decoder".into())}
            }else{
                diag.event("benchmark_engine_open_ms",Some(elapsed));diag.event("benchmark_decode_ms",Some(stats.decode_ms));if stats.streamed{diag.event("benchmark_probe_ms",Some(stats.probe_ms));diag.event("benchmark_pcm_start_ms",Some(stats.pcm_start_ms));}diag.event("benchmark_output_ms",Some(stats.output_ms));
                self.started=Instant::now();
            }
        }
        if self.phase==4{
            if Instant::now()<self.next_switch{return Ok(false)}
            if self.switches==self.switch_target(){
                diag.event("benchmark_switch_count",Some(self.switches as f64));
                diag.event("benchmark_switch_reused_count",Some(self.reused as f64));
                diag.event("benchmark_prefetch_hit_count",Some(self.prefetch_hits as f64));
                if !self.stress{return Ok(true)}
                self.phase=5;diag.detail("benchmark_phase","benchmark_seek");
                player.request_open(&self.other)?;self.waiting=Some(Instant::now());return Ok(false)
            }
            let path=if self.switches%2==0{&self.other}else{&self.path};
            player.request_open(path)?;self.waiting=Some(Instant::now());return Ok(false)
        }
        if self.phase==5{
            if !self.seek_opened{return Ok(false)}
            if let Some((start,target))=self.seek_waiting{
                let Some(result)=player.take_seek_result() else{return Ok(false)};
                let ms=result?;
                self.seek_waiting=None;self.seeks+=1;
                diag.event("benchmark_seek_engine_ms",Some(ms));
                diag.event("benchmark_seek_wall_ms",Some(start.elapsed().as_secs_f64()*1000.0));
                diag.event("benchmark_seek_target_seconds",Some(target as f64));
                let difference=(player.position()-target).abs();
                diag.event("benchmark_seek_position_error_seconds",Some(difference as f64));
                if difference>1.5{return Err(format!("Seek position mismatch: wanted {target}, got {}",player.position()))}
                self.next_switch=Instant::now()+Duration::from_millis(250);
            }
            if Instant::now()<self.next_switch{return Ok(false)}
            if self.seeks==20{diag.event("benchmark_seek_count",Some(self.seeks as f64));return Ok(true)}
            let target=1.0+((self.seeks*37)%110) as f32;
            player.seek(target)?;self.seek_waiting=Some((Instant::now(),target));return Ok(false)
        }
        if (self.phase==1||self.phase==2)&&!player.playing(){return Err("Benchmark audio stopped unexpectedly (not an underrun measurement).".into())}
        if self.started.elapsed()<Duration::from_secs(SECONDS[self.phase]){return Ok(false)}
        diag.event("benchmark_phase_elapsed_ms",Some(self.started.elapsed().as_secs_f64()*1000.0));
        self.phase+=1;self.started=Instant::now();diag.detail("benchmark_phase",self.state());
        if self.phase==1{player.request_open(&self.path)?;self.waiting=Some(Instant::now());}
        else if self.phase==3{player.pause();}
        else if self.phase==4{self.next_switch=Instant::now();}
        Ok(false)
    }
    pub fn finish(self,player:&mut Player,diag:&mut Diagnostics,completed:bool){
        streaming::cancel(&self.prepare_cancel);
        diag.event("benchmark_stream_starvation_frames",Some(player.starvation_frames().saturating_sub(self.starting_starvation) as f64));
        player.stop();player.remove_after_stop(self.path.clone());player.remove_after_stop(self.other.clone());player.set_volume(self.old_volume);
        diag.event(if completed{"benchmark_completed"}else{"benchmark_cancelled_or_failed"},None);
    }
}
impl Drop for Benchmark{
    fn drop(&mut self){
        streaming::cancel(&self.prepare_cancel);
        let _=std::fs::remove_file(&self.path);let _=std::fs::remove_file(&self.other);
    }
}
fn write_opus_fixture(path:&Path,token:&streaming::Cancel)->Result<(),String>{
    let exe=streaming::tool("ffmpeg").ok_or("FFmpeg missing; run Setup-Codecs.ps1")?;
    let mut cmd=std::process::Command::new(exe);
    cmd.args(["-nostdin","-hide_banner","-loglevel","error","-f","lavfi","-i","anullsrc=r=48000:cl=mono","-t","120","-c:a","libopus","-f","webm","-n"]).arg(path);
    #[cfg(windows)]{use std::os::windows::process::CommandExt;cmd.creation_flags(0x08000000);}
    let mut child=cmd.stdout(std::process::Stdio::null()).stderr(std::process::Stdio::null()).spawn().map_err(|e|e.to_string())?;
    let _registration=crate::resources::Guard::new(child.id(),"fixture_ffmpeg");
    let deadline=Instant::now()+Duration::from_secs(60);
    loop {
        if streaming::cancelled(token)||Instant::now()>=deadline{let _=child.kill();let _=child.wait();return Err("Fixture generation cancelled or timed out".into())}
        match child.try_wait(){
            Ok(Some(s)) if s.success()=>return Ok(()),
            Ok(Some(s))=>return Err(format!("Fixture generation failed: {s}")),
            Ok(None)=>std::thread::sleep(Duration::from_millis(20)),
            Err(e)=>{let _=child.kill();let _=child.wait();return Err(e.to_string())}
        }
    }
}

fn write_fixture(path:&Path,seconds:u32)->std::io::Result<()>{
    let mut f=BufWriter::new(OpenOptions::new().create_new(true).write(true).open(path)?);
    let rate=48_000u32;let data=rate*seconds*2;
    f.write_all(b"RIFF")?;f.write_all(&(36+data).to_le_bytes())?;f.write_all(b"WAVEfmt ")?;f.write_all(&16u32.to_le_bytes())?;
    f.write_all(&1u16.to_le_bytes())?;f.write_all(&1u16.to_le_bytes())?;f.write_all(&rate.to_le_bytes())?;f.write_all(&(rate*2).to_le_bytes())?;f.write_all(&2u16.to_le_bytes())?;f.write_all(&16u16.to_le_bytes())?;
    f.write_all(b"data")?;f.write_all(&data.to_le_bytes())?;
    let mut block=Vec::with_capacity((rate*2) as usize);
    for i in 0..rate{let sample=((i as f64*440.0*std::f64::consts::TAU/rate as f64).sin()*2048.0) as i16;block.extend_from_slice(&sample.to_le_bytes());}
    for _ in 0..seconds{f.write_all(&block)?;}f.flush()
}
#[cfg(test)]
mod tests{
    use super::*;
    use rodio::{Decoder,Source};
    #[test]fn creates_decodable_pcm(){
        let p=std::env::temp_dir().join(format!("relay-bench-test-{}-{}.wav",std::process::id(),SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_nanos()));
        write_fixture(&p,1).unwrap();
        let mut src=Decoder::new(std::io::BufReader::new(std::fs::File::open(&p).unwrap())).unwrap();
        assert_eq!(src.sample_rate(),48000);assert_eq!(src.channels(),1);assert!(src.next().is_some());drop(src);std::fs::remove_file(p).unwrap();
    }
}
