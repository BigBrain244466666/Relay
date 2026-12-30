//! Muted, generated non-musical PCM test signal; never modifies user tracks.
use crate::{audio::Player,diagnostics::Diagnostics};
use std::{fs::OpenOptions,io::{BufWriter,Write},path::{Path,PathBuf},time::{Duration,Instant,SystemTime,UNIX_EPOCH}};
const SECONDS:[u64;5]=[30,60,60,30,20];
const STATES:[&str;5]=["benchmark_idle","benchmark_playback","benchmark_halo","benchmark_paused","benchmark_switch"];
pub struct Benchmark{path:PathBuf,other:PathBuf,phase:usize,started:Instant,old_volume:f32,waiting:Option<Instant>,switches:u32,reused:u32,next_switch:Instant}
impl Benchmark{
    pub fn new(player:&mut Player,diag:&mut Diagnostics)->Result<Self,String>{
        let path=std::env::temp_dir().join(format!("relay-bench-{}-{}.wav",std::process::id(),SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_nanos()));
        let other=path.with_extension("alt.wav");
        write_fixture(&path,150).map_err(|e|e.to_string())?;
        if let Err(e)=write_fixture(&other,10){let _=std::fs::remove_file(&path);return Err(e.to_string())}
        let old_volume=player.volume;player.stop();player.set_volume(0.0);
        diag.reset_benchmark_samples();diag.event("benchmark_started",None);diag.detail("benchmark_phase","benchmark_idle");
        let now=Instant::now();
        Ok(Self{path,other,phase:0,started:now,old_volume,waiting:None,switches:0,reused:0,next_switch:now})
    }
    pub fn state(&self)->&'static str{STATES[self.phase]}
    pub fn halo(&self)->bool{self.phase==2}
    pub fn progress(&self)->String{if self.phase==4{format!("Track switches: {} / 10 (muted)",self.switches)}else{format!("{} - {} / {} s (muted test)",self.state(),self.started.elapsed().as_secs().min(SECONDS[self.phase]),SECONDS[self.phase])}}
    pub fn tick(&mut self,player:&mut Player,diag:&mut Diagnostics)->Result<bool,String>{
        if let Some(start)=self.waiting{
            let Some(result)=player.take_open_result() else{return Ok(false)};
            self.waiting=None;
            let stats=result.map_err(|e|e.to_string())?;
            let elapsed=start.elapsed().as_secs_f64()*1000.0;
            if self.phase==4{
                self.switches+=1;if stats.reused{self.reused+=1;}
                diag.event("benchmark_switch_open_ms",Some(elapsed));
                diag.event("benchmark_switch_output_reused",Some(if stats.reused{1.0}else{0.0}));
                diag.event("benchmark_switch_output_ms",Some(stats.output_ms));
                self.next_switch=Instant::now()+Duration::from_secs(2);
            }else{
                diag.event("benchmark_engine_open_ms",Some(elapsed));diag.event("benchmark_decode_ms",Some(stats.decode_ms));diag.event("benchmark_output_ms",Some(stats.output_ms));
                self.started=Instant::now();
            }
        }
        if self.phase==4{
            if Instant::now()<self.next_switch{return Ok(false)}
            if self.switches==10{
                diag.event("benchmark_switch_count",Some(self.switches as f64));diag.event("benchmark_switch_reused_count",Some(self.reused as f64));return Ok(true)
            }
            let path=if self.switches%2==0{&self.other}else{&self.path};
            player.request_open(path)?;self.waiting=Some(Instant::now());return Ok(false)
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
        player.stop();player.remove_after_stop(self.path.clone());player.remove_after_stop(self.other.clone());player.set_volume(self.old_volume);
        diag.event(if completed{"benchmark_completed"}else{"benchmark_cancelled_or_failed"},None);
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
