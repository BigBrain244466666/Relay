//! Native output prototype. No system endpoint-volume writes.
use rodio::{Decoder, OutputStream, Sink, Source};
use std::{fs::File,io::BufReader,path::Path,sync::{Arc,atomic::{AtomicU32,Ordering}},time::Duration};

struct Meter<S>{inner:S, shared:Arc<AtomicU32>, sum:f32, count:u32, peak:f32}
impl<S:Source<Item=f32>> Iterator for Meter<S>{
    type Item=f32;
    fn next(&mut self)->Option<f32>{
        let s=self.inner.next()?;
        self.sum+=s*s;self.count+=1;
        // Publish roughly every 10 ms without locks, buffers or per-sample allocation.
        if self.count >= (self.inner.sample_rate()/100 * u32::from(self.inner.channels())).max(1){
            let rms=(self.sum/self.count as f32).sqrt().min(1.0);
            self.peak=(self.peak*0.82).max(rms);
            self.shared.store(self.peak.to_bits(),Ordering::Relaxed);
            self.sum=0.0;self.count=0;
        }
        Some(s)
    }
}
impl<S:Source<Item=f32>> Source for Meter<S>{
    fn current_frame_len(&self)->Option<usize>{self.inner.current_frame_len()}
    fn channels(&self)->u16{self.inner.channels()}
    fn sample_rate(&self)->u32{self.inner.sample_rate()}
    fn total_duration(&self)->Option<Duration>{self.inner.total_duration()}
    fn try_seek(&mut self,pos:Duration)->Result<(),rodio::source::SeekError>{self.inner.try_seek(pos)?;self.sum=0.0;self.count=0;self.peak=0.0;Ok(())}
}
pub struct Player {
    sink:Option<Sink>, stream:Option<OutputStream>, meter:Arc<AtomicU32>,
    pub volume:f32, pub duration:f32,
}
impl Player {
    pub fn new()->Self{Self{sink:None,stream:None,meter:Arc::new(AtomicU32::new(0)),volume:0.20,duration:0.0}}
    pub fn open(&mut self,path:&Path)->Result<(),String>{
        self.stop();
        let file=File::open(path).map_err(|e|format!("Cannot open audio: {e}"))?;
        let decoder=Decoder::new(BufReader::new(file)).map_err(|e|format!("Cannot decode audio: {e}"))?;
        let duration=decoder.total_duration().map(|d|d.as_secs_f32()).unwrap_or(0.0);
        let (stream,handle)=OutputStream::try_default().map_err(|e|format!("Audio output unavailable: {e}"))?;
        let sink=Sink::try_new(&handle).map_err(|e|e.to_string())?;
        sink.set_volume(self.volume.clamp(0.0,1.0));
        let shared=Arc::new(AtomicU32::new(0));
        sink.append(Meter{inner:decoder.convert_samples::<f32>(),shared:shared.clone(),sum:0.0,count:0,peak:0.0});
        self.meter=shared;self.duration=duration;self.sink=Some(sink);self.stream=Some(stream);
        Ok(())
    }
    pub fn stop(&mut self){if let Some(s)=self.sink.take(){s.stop();}self.stream=None;self.duration=0.0;self.meter.store(0,Ordering::Relaxed);}
    pub fn toggle(&self)->bool{if let Some(s)=&self.sink{if s.is_paused(){s.play()}else{s.pause()}true}else{false}}
    pub fn playing(&self)->bool{self.sink.as_ref().map(|s|!s.is_paused()&&!s.empty()).unwrap_or(false)}
    pub fn paused(&self)->bool{self.sink.as_ref().map(|s|s.is_paused()&&!s.empty()).unwrap_or(false)}
    pub fn finished(&self)->bool{self.sink.as_ref().map(Sink::empty).unwrap_or(false)}
    pub fn set_volume(&mut self,value:f32){self.volume=value.clamp(0.0,1.0);if let Some(s)=&self.sink{s.set_volume(self.volume)}}
    pub fn position(&self)->f32{self.sink.as_ref().map(|s|s.get_pos().as_secs_f32()).unwrap_or(0.0)}
    pub fn seek(&self,seconds:f32)->Result<(),String>{self.sink.as_ref().ok_or("Nothing playing")?.try_seek(Duration::from_secs_f32(seconds.max(0.0))).map_err(|e|e.to_string())}
    pub fn level(&self)->f32{f32::from_bits(self.meter.load(Ordering::Relaxed)).clamp(0.0,1.0)}
}
