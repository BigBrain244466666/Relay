//! Native output prototype. No system endpoint-volume writes.
use rodio::{Decoder, OutputStream, OutputStreamHandle, Sink, Source};
use std::{fs::File,io::{BufReader,BufRead},path::Path,sync::{Arc,atomic::{AtomicU32,AtomicU64,Ordering}},time::{Duration,Instant}};

fn container_hint(b:&[u8])->&'static str{
    if b.starts_with(b"ID3"){"id3"}
    else if b.starts_with(b"fLaC"){"flac"}
    else if b.starts_with(b"OggS")&&b.windows(8).any(|x|x==b"OpusHead"){"ogg_opus"}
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
pub struct OpenStats {pub decode_ms:f64,pub output_ms:f64,pub reused:bool,pub detected:&'static str}
struct Engine {
    sink:Option<Sink>, output:Option<(OutputStream,OutputStreamHandle)>, meter:Arc<AtomicU32>,first_pull:Arc<AtomicU64>,
    pub volume:f32, pub duration:f32,
    decoded_temp:Option<tempfile::TempDir>,
}
impl Engine {
    pub fn new()->Self{Self{sink:None,output:None,meter:Arc::new(AtomicU32::new(0)),first_pull:Arc::new(AtomicU64::new(0)),volume:0.20,duration:0.0,decoded_temp:None}}
    pub fn open(&mut self,path:&Path)->Result<OpenStats,OpenError>{
        let started=Instant::now();
        // Keep the current sink alive until the new source AND output sink are ready.
        let (decoder, decoded_temp, detected)=decode_path(path)?;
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
        self.decoded_temp=decoded_temp;
        if replacement.is_some(){self.output=replacement;}
        sink.play();
        self.meter=shared;self.first_pull=first_pull;self.duration=duration;self.sink=Some(sink);
        Ok(OpenStats{decode_ms,output_ms:output_start.elapsed().as_secs_f64()*1000.0,reused,detected})
    }
    pub fn clear_track(&mut self){if let Some(s)=self.sink.take(){s.stop();}self.decoded_temp=None;self.duration=0.0;self.meter.store(0,Ordering::Relaxed);self.first_pull.store(0,Ordering::Relaxed);}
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
// The filename is never used as a codec hint. Route EBML before Rodio can
// misidentify its bytes as an ADTS stream. FFmpeg is an optional local executable.
fn decode_path(path:&Path)->Result<(Decoder<BufReader<File>>,Option<tempfile::TempDir>, &'static str),OpenError>{
    let file=File::open(path).map_err(|e|OpenError{stage:"file_open",detail:e.to_string()})?;
    let mut reader=BufReader::new(file);
    let hint=reader.fill_buf().map(container_hint).map_err(|e|OpenError{stage:"file_read",detail:e.to_string()})?;
    if !matches!(hint,"ebml_webm_or_mkv"|"ogg_opus") {
        match Decoder::new(reader){
            Ok(decoder)=>return Ok((decoder,None,hint)),
            Err(e)=>return Err(OpenError{stage:"decoder",detail:format!("container_hint={hint}: {e}")}),
        }
    }
    let dir=tempfile::tempdir().map_err(|e|OpenError{stage:"webm_temp",detail:e.to_string()})?;
    let output=dir.path().join("decoded.wav");
    let program=std::env::var_os("PATH").and_then(|paths|std::env::split_paths(&paths).filter(|p|p.is_absolute()).map(|p|p.join(if cfg!(windows){"ffmpeg.exe"}else{"ffmpeg"})).find(|p|p.is_file()))
        .ok_or_else(||OpenError{stage:"webm_decoder",detail:format!("{hint} detected; FFmpeg was not found on PATH")})?;
    let mut cmd=std::process::Command::new(program);
    // No shell, no network protocols, no writes to input. Cap output at 512 MiB.
    cmd.args(["-nostdin","-hide_banner","-loglevel","error","-protocol_whitelist","file,pipe","-i"])
        .arg(path).args(["-map","0:a:0","-vn","-ac","2","-ar","48000","-c:a","pcm_s16le","-fs","536870912","-f","wav","-n"]).arg(&output);
    #[cfg(windows)] {use std::os::windows::process::CommandExt;cmd.creation_flags(0x08000000);}
    let log=dir.path().join("ffmpeg.log");
    let stderr=File::create(&log).map_err(|e|OpenError{stage:"webm_temp",detail:e.to_string()})?;
    cmd.stdout(std::process::Stdio::null()).stderr(stderr);
    let mut child=cmd.spawn().map_err(|e|OpenError{stage:"webm_decoder",detail:format!("{hint} detected; FFmpeg must be available on PATH: {e}")})?;
    let deadline=Instant::now()+Duration::from_secs(90);
    let status=loop{
        match child.try_wait(){
            Ok(Some(status))=>break status,
            Ok(None) if Instant::now()<deadline=>std::thread::sleep(Duration::from_millis(20)),
            Ok(None)=>{let _=child.kill();let _=child.wait();return Err(OpenError{stage:"webm_decoder",detail:"FFmpeg exceeded 90-second decoding timeout".into()})},
            Err(e)=>{let _=child.kill();let _=child.wait();return Err(OpenError{stage:"webm_decoder",detail:e.to_string()})},
        }
    };
    if !status.success(){
        use std::io::Read;
        let mut bytes=Vec::new();
        if let Ok(f)=File::open(&log){let _=f.take(4096).read_to_end(&mut bytes);}
        return Err(OpenError{stage:"webm_decoder",detail:format!("FFmpeg {status}: {}",String::from_utf8_lossy(&bytes).chars().take(400).collect::<String>())})
    }
    let file=File::open(&output).map_err(|e|OpenError{stage:"webm_pcm",detail:e.to_string()})?;
    if file.metadata().map(|m|m.len()>=536000000).unwrap_or(true){return Err(OpenError{stage:"webm_pcm",detail:"Decoded audio exceeds the alpha 512 MiB limit".into()})}
    let decoder=Decoder::new(BufReader::new(file)).map_err(|e|OpenError{stage:"webm_pcm",detail:e.to_string()})?;
    Ok((decoder,Some(dir),hint))
}

#[derive(Clone,Default)]
struct Snapshot { playing:bool, paused:bool, finished:bool, position:f32, duration:f32, level:f32 }
enum Command { Open(std::path::PathBuf), Clear, Stop, Pause, Toggle, Volume(f32), Seek(f32), Remove(std::path::PathBuf) }
enum Response { Open(Result<OpenStats,OpenError>), SeekError(String) }
pub struct Player {
    tx:std::sync::mpsc::Sender<Command>, rx:std::sync::mpsc::Receiver<Response>,
    shared:Arc<std::sync::Mutex<Snapshot>>, cached:Snapshot,
    pull:Arc<AtomicU64>, opening:bool, result:Option<Result<OpenStats,OpenError>>,
    pub volume:f32, pub duration:f32, pub seek_error:Option<String>,
}
impl Player {
    pub fn new(ctx:eframe::egui::Context)->Self{
        let (tx,commands)=std::sync::mpsc::channel();
        let (responses,rx)=std::sync::mpsc::channel();
        let shared=Arc::new(std::sync::Mutex::new(Snapshot::default()));
        let worker_shared=shared.clone();
        let pull=Arc::new(AtomicU64::new(0));let worker_pull=pull.clone();
        std::thread::spawn(move||{
            // CPAL OutputStream never crosses a thread boundary.
            let mut engine=Engine::new();
            loop {
                let cmd=if engine.sink.is_some(){match commands.recv_timeout(Duration::from_millis(if engine.playing(){50}else{250})){
                    Ok(c)=>Some(c),Err(std::sync::mpsc::RecvTimeoutError::Timeout)=>None,Err(_)=>break
                }}else if engine.output.is_some(){match commands.recv_timeout(Duration::from_secs(30)){
                    Ok(c)=>Some(c),Err(std::sync::mpsc::RecvTimeoutError::Timeout)=>{engine.stop();None},Err(_)=>break
                }}else{match commands.recv(){Ok(c)=>Some(c),Err(_)=>break}};
                let mut response=None; let notify=cmd.is_some();
                match cmd {
                    Some(Command::Open(path))=>{worker_pull.store(0,Ordering::Relaxed);response=Some(Response::Open(engine.open(&path)))},
                    Some(Command::Clear)=>engine.clear_track(),
                    Some(Command::Stop)=>engine.stop(),
                    Some(Command::Pause)=>engine.pause(),
                    Some(Command::Toggle)=>{engine.toggle();},
                    Some(Command::Volume(v))=>engine.set_volume(v),
                    Some(Command::Seek(v))=>if let Err(e)=engine.seek(v){response=Some(Response::SeekError(e))},
                    Some(Command::Remove(p))=>{let _=std::fs::remove_file(p);},
                    None=>{}
                }
                if let Some(ms)=engine.take_first_pull_ms(){worker_pull.store((ms*1000.0) as u64+1,Ordering::Relaxed);}
                let snap=Snapshot{playing:engine.playing(),paused:engine.paused(),finished:engine.finished(),position:engine.position(),duration:engine.duration,level:engine.level()};
                let finished=snap.finished;
                if let Ok(mut state)=worker_shared.lock(){*state=snap;}
                if let Some(r)=response{if responses.send(r).is_err(){break}}
                if notify||finished||worker_pull.load(Ordering::Relaxed)!=0{ctx.request_repaint();}
            }
        });
        Self{tx,rx,shared,cached:Snapshot::default(),pull,opening:false,result:None,volume:0.20,duration:0.0,seek_error:None}
    }
    pub fn refresh(&mut self){
        loop{match self.rx.try_recv(){
            Ok(Response::Open(result))=>{self.opening=false;self.result=Some(result)},
            Ok(Response::SeekError(e))=>self.seek_error=Some(e),
            Err(std::sync::mpsc::TryRecvError::Empty)=>break,
            Err(std::sync::mpsc::TryRecvError::Disconnected)=>{if self.opening{self.opening=false;self.result=Some(Err(OpenError{stage:"audio_worker",detail:"Audio worker disconnected".into()}));}break},
        }}
        if let Ok(s)=self.shared.lock(){self.cached=s.clone();self.duration=s.duration;}
    }
    pub fn request_open(&mut self,path:&Path)->Result<(),String>{
        if self.opening{return Err("Audio open already pending".into())}
        self.result=None;self.pull.store(0,Ordering::Relaxed);
        self.tx.send(Command::Open(path.to_owned())).map_err(|e|e.to_string())?;
        self.opening=true;Ok(())
    }
    pub fn opening(&self)->bool{self.opening}
    pub fn take_open_result(&mut self)->Option<Result<OpenStats,OpenError>>{self.result.take()}
    pub fn clear_track(&mut self){let _=self.tx.send(Command::Clear);self.cached=Snapshot::default();self.duration=0.0;}
    pub fn stop(&mut self){let _=self.tx.send(Command::Stop);self.cached=Snapshot::default();self.duration=0.0;}
    pub fn remove_after_stop(&self,p:std::path::PathBuf){let _=self.tx.send(Command::Remove(p));}
    pub fn pause(&self){let _=self.tx.send(Command::Pause);}
    pub fn toggle(&self)->bool{if self.playing()||self.paused(){self.tx.send(Command::Toggle).is_ok()}else{false}}
    pub fn playing(&self)->bool{self.cached.playing}
    pub fn paused(&self)->bool{self.cached.paused}
    pub fn finished(&self)->bool{self.cached.finished}
    pub fn position(&self)->f32{self.cached.position}
    pub fn level(&self)->f32{self.cached.level}
    pub fn set_volume(&mut self,v:f32){self.volume=v.clamp(0.0,1.0);let _=self.tx.send(Command::Volume(self.volume));}
    pub fn seek(&self,v:f32)->Result<(),String>{self.tx.send(Command::Seek(v)).map_err(|e|e.to_string())}
    pub fn take_first_pull_ms(&self)->Option<f64>{let x=self.pull.swap(0,Ordering::Relaxed);(x!=0).then(||(x-1) as f64/1000.0)}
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
        assert_eq!(container_hint(b"OggS....OpusHead"),"ogg_opus");
    }
    #[test]fn missing_file_has_explicit_stage(){
        let dir=tempfile::tempdir().unwrap();
        let err=decode_path(&dir.path().join("missing.mp3")).err().unwrap();
        assert_eq!(err.stage,"file_open");
    }
    #[test]fn mislabeled_webm_opus_decodes(){
        let dir=tempfile::tempdir().unwrap();
        let p=dir.path().join("fixture.mp3");
        let mut cmd=std::process::Command::new("ffmpeg");
        cmd.args(["-nostdin","-hide_banner","-loglevel","error","-f","lavfi","-i","anullsrc=r=48000:cl=mono","-t","0.25","-c:a","libopus","-f","webm"]).arg(&p);
        match cmd.output(){
            Ok(out)=>assert!(out.status.success(),"fixture generation failed: {}",String::from_utf8_lossy(&out.stderr)),
            Err(e) if e.kind()==std::io::ErrorKind::NotFound && std::env::var_os("RELAY_REQUIRE_FFMPEG").is_none()=>{eprintln!("SKIP: local FFmpeg unavailable");return},
            Err(e)=>panic!("FFmpeg required: {e}")
        }
        let (mut src,temp,hint)=decode_path(&p).unwrap();
        assert_eq!(hint,"ebml_webm_or_mkv");assert!(temp.is_some());assert_eq!(src.sample_rate(),48000);
        assert!(src.next().is_some());drop(src);drop(temp);
        assert!(std::fs::read(&p).unwrap().starts_with(&[0x1a,0x45,0xdf,0xa3]));
    }

}
