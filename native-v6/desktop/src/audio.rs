//! Native output prototype. No system endpoint-volume writes.
use rodio::{Decoder, OutputStream, OutputStreamHandle, Sink, Source};
use std::{fs::File,io::{BufReader,BufRead},path::Path,sync::{Arc,atomic::{AtomicU32,AtomicU64,Ordering}},time::{Duration,Instant}};

fn container_hint(b:&[u8])->&'static str{
    if b.starts_with(b"ID3"){"id3"}
    else if b.starts_with(b"fLaC"){"flac"}
    else if b.starts_with(b"OggS"){"ogg"}
    else if b.starts_with(b"RIFF")&&b.get(8..12)==Some(&b"WAVE"[..]){"wave"}
    else if b.get(4..8)==Some(&b"ftyp"[..]){"mp4"}
    else if b.starts_with(&[0x1a,0x45,0xdf,0xa3]){"ebml_webm_or_mkv"}
    else if b.len()>=2&&b[0]==0xff&&b[1]&0xf6==0xf0{"aac_adts"}
    else if b.len()>=2&&b[0]==0xff&&b[1]&0xe0==0xe0{"mpeg_frame"}
    else{"unknown"}
}

struct Meter<S>{inner:S, shared:Arc<AtomicU32>, first_pull:Arc<AtomicU64>, started:Instant, seen:bool, sum:f32, count:u32, peak:f32}
impl<S:Source<Item=f32>> Iterator for Meter<S>{
    type Item=f32;
    fn next(&mut self)->Option<f32>{
        let s=self.inner.next()?;
        if !self.seen {self.seen=true;self.first_pull.store(self.started.elapsed().as_micros().min((u64::MAX-1) as u128) as u64+1,Ordering::Relaxed);}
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
#[derive(Debug)]
pub struct OpenError {pub stage:&'static str,pub detail:String}
impl std::fmt::Display for OpenError{fn fmt(&self,f:&mut std::fmt::Formatter<'_>)->std::fmt::Result{write!(f,"{}: {}",self.stage,self.detail)}}
#[derive(Debug)]
pub struct OpenStats {pub decode_ms:f64,pub output_ms:f64,pub reused:bool}
pub struct Player {
    sink:Option<Sink>, output:Option<(OutputStream,OutputStreamHandle)>, meter:Arc<AtomicU32>,first_pull:Arc<AtomicU64>,
    pub volume:f32, pub duration:f32,
}
impl Player {
    pub fn new()->Self{Self{sink:None,output:None,meter:Arc::new(AtomicU32::new(0)),first_pull:Arc::new(AtomicU64::new(0)),volume:0.20,duration:0.0}}
    pub fn open(&mut self,path:&Path)->Result<OpenStats,OpenError>{
        let started=Instant::now();
        // Keep the current sink alive until the new source AND output sink are ready.
        let file=File::open(path).map_err(|e|OpenError{stage:"file_open",detail:e.to_string()})?;
        let mut reader=BufReader::new(file);
        let hint=reader.fill_buf().map(container_hint).map_err(|e|OpenError{stage:"file_read",detail:e.to_string()})?;
        let decoder=Decoder::new(reader).map_err(|e|OpenError{stage:"decoder",detail:format!("container_hint={hint}: {e}")})?;
        let duration=decoder.total_duration().map(|d|d.as_secs_f32()).unwrap_or(0.0);
        let decode_ms=started.elapsed().as_secs_f64()*1000.0;
        let output_start=Instant::now();
        let cached=self.output.as_ref().and_then(|(_,h)|Sink::try_new(h).ok());
        let reused=cached.is_some();
        let (sink,replacement)=match cached{
            Some(s)=>(s,None),
            None=>{
                let (stream,handle)=OutputStream::try_default().map_err(|e|OpenError{stage:"output_stream",detail:e.to_string()})?;
                let sink=Sink::try_new(&handle).map_err(|e|OpenError{stage:"output_sink",detail:e.to_string()})?;
                (sink,Some((stream,handle)))
            }
        };
        sink.pause();
        sink.set_volume(self.volume.clamp(0.0,1.0));
        let shared=Arc::new(AtomicU32::new(0));
        let first_pull=Arc::new(AtomicU64::new(0));
        sink.append(Meter{inner:decoder.convert_samples::<f32>(),shared:shared.clone(),first_pull:first_pull.clone(),started,seen:false,sum:0.0,count:0,peak:0.0});
        self.clear_track();
        if replacement.is_some(){self.output=replacement;}
        sink.play();
        self.meter=shared;self.first_pull=first_pull;self.duration=duration;self.sink=Some(sink);
        Ok(OpenStats{decode_ms,output_ms:output_start.elapsed().as_secs_f64()*1000.0,reused})
    }
    pub fn clear_track(&mut self){if let Some(s)=self.sink.take(){s.stop();}self.duration=0.0;self.meter.store(0,Ordering::Relaxed);self.first_pull.store(0,Ordering::Relaxed);}
    pub fn stop(&mut self){self.clear_track();self.output=None;}
    pub fn take_first_pull_ms(&self)->Option<f64>{let x=self.first_pull.swap(0,Ordering::Relaxed);if x==0{None}else{Some((x-1) as f64/1000.0)}}
    pub fn pause(&self){if let Some(s)=&self.sink{s.pause()}}
    pub fn toggle(&self)->bool{if let Some(s)=&self.sink{if s.is_paused(){s.play()}else{s.pause()}true}else{false}}
    pub fn playing(&self)->bool{self.sink.as_ref().map(|s|!s.is_paused()&&!s.empty()).unwrap_or(false)}
    pub fn paused(&self)->bool{self.sink.as_ref().map(|s|s.is_paused()&&!s.empty()).unwrap_or(false)}
    pub fn finished(&self)->bool{self.sink.as_ref().map(Sink::empty).unwrap_or(false)}
    pub fn set_volume(&mut self,value:f32){self.volume=value.clamp(0.0,1.0);if let Some(s)=&self.sink{s.set_volume(self.volume)}}
    pub fn position(&self)->f32{self.sink.as_ref().map(|s|s.get_pos().as_secs_f32()).unwrap_or(0.0)}
    pub fn seek(&self,seconds:f32)->Result<(),String>{self.sink.as_ref().ok_or("Nothing playing")?.try_seek(Duration::from_secs_f32(seconds.max(0.0))).map_err(|e|e.to_string())}
    pub fn level(&self)->f32{f32::from_bits(self.meter.load(Ordering::Relaxed)).clamp(0.0,1.0)}
}
#[cfg(test)]
mod tests{
    use super::*;
    #[test]fn container_signatures(){
        assert_eq!(container_hint(b"RIFF0000WAVE"),"wave");
        assert_eq!(container_hint(b"0000ftyp"),"mp4");
        assert_eq!(container_hint(&[0x1a,0x45,0xdf,0xa3]),"ebml_webm_or_mkv");
        assert_eq!(container_hint(&[0xff,0xf1]),"aac_adts");
        assert_eq!(container_hint(b""),"unknown");
    }
}
