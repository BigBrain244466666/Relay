//! Native output prototype. No system endpoint-volume writes.
use crate::dsp::{Controls,Tap,DspSource,Params};
use crate::streaming::{self, Cancel, StreamSource, Stats};
use rodio::{Decoder, OutputStream, OutputStreamHandle, Sink, Source};
use std::{fs::File,io::{BufReader,BufRead},path::{Path,PathBuf},sync::{Arc,atomic::{AtomicU32,AtomicU64,Ordering}},time::{Duration,Instant}};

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
pub struct OpenError { pub stage: &'static str, pub detail: String }
impl std::fmt::Display for OpenError {
    fn fmt(&self,f:&mut std::fmt::Formatter<'_>)->std::fmt::Result { write!(f,"{}: {}",self.stage,self.detail) }
}
fn error(stage: &'static str, detail: impl Into<String>) -> OpenError { OpenError { stage, detail:detail.into() } }
#[derive(Debug)]
pub struct OpenStats {
    pub decode_ms:f64, pub output_ms:f64, pub reused:bool, pub detected:&'static str,
    pub prefetched:bool, pub streamed:bool, pub probe_ms:f64, pub pcm_start_ms:f64,
}
enum AudioSource { Native(Decoder<BufReader<File>>), Stream(StreamSource) }
struct Prepared {
    source:AudioSource, duration:Option<Duration>, detected:&'static str, offset:f32, probe_ms:f64, pcm_start_ms:f64,
}
fn prepare(path:&Path, offset:f32, known:Option<Duration>, request:&Cancel) -> Result<Prepared, OpenError> {
    prepare_backend(path,offset,known,request,false)
}
fn prepare_backend(path:&Path, offset:f32, known:Option<Duration>, request:&Cancel, force_stream:bool) -> Result<Prepared, OpenError> {
    prepare_tempo(path,offset,known,request,force_stream,1.0)
}
fn prepare_tempo(path:&Path, offset:f32, known:Option<Duration>, request:&Cancel, force_stream:bool, tempo:f32)->Result<Prepared,OpenError>{
    if streaming::cancelled(request) { return Err(error("cancelled","Open superseded")); }
    let file=File::open(path).map_err(|e|error("file_open",e.to_string()))?;
    let mut reader=BufReader::new(file);
    let hint=reader.fill_buf().map(container_hint).map_err(|e|error("file_read",e.to_string()))?;
    // Always route EBML and Ogg Opus by actual content; use the native decoder for
    // everything it can handle, with FFmpeg streaming as the compatibility fallback.
    let native_error = if tempo==1.0 && !force_stream && offset==0.0 && !matches!(hint,"ebml_webm_or_mkv"|"ogg_opus") {
        let decoded = safe_decode(reader);
        match decoded {
            Ok(decoder)=> {
                let probe_start=Instant::now();
                let duration=known.or_else(||streaming::probe(path,request))
                    .or_else(||crate::metadata::duration(path))
                    .or_else(||decoder.total_duration().filter(|d|!d.is_zero()));
                if streaming::cancelled(request){return Err(error("cancelled","Open superseded"));}
                return Ok(Prepared{source:AudioSource::Native(decoder),duration,detected:hint,offset:0.0,probe_ms:probe_start.elapsed().as_secs_f64()*1000.0,pcm_start_ms:0.0});
            }
            Err(e)=>Some(e.to_string()),
        }
    } else { None };
    let probe_start=Instant::now();let duration=known.or_else(||streaming::probe(path,request));
    let probe_ms=probe_start.elapsed().as_secs_f64()*1000.0;let pcm_start=Instant::now();
    let src=StreamSource::start_tempo(path,offset,duration,request,tempo)
        .map_err(|e|error("stream_decoder",format!("container={hint}; {}{e}",native_error.map(|n|format!("native={n}; ")).unwrap_or_default())))?;
    Ok(Prepared{source:AudioSource::Stream(src),duration,detected:hint,offset,probe_ms,pcm_start_ms:pcm_start.elapsed().as_secs_f64()*1000.0})
}
struct Prefetch {
    path:PathBuf, token:Cancel, rx:std::sync::mpsc::Receiver<Result<Prepared,OpenError>>,
}
impl Drop for Prefetch { fn drop(&mut self) { streaming::cancel(&self.token); } }
struct Engine {
    sink:Option<Sink>, output:Option<(OutputStream,OutputStreamHandle)>,
    meter:Arc<AtomicU32>, first_pull:Arc<AtomicU64>, volume:f32, speed:f32, duration:f32,
    source_path:Option<PathBuf>, known_duration:Option<Duration>,
    stream:Option<Arc<Stats>>, offset:f32, starvation_total:u64,
    prefetch:Option<Prefetch>, retired:Vec<Arc<Stats>>, controls:Arc<Controls>, tap:Option<Arc<Tap>>,
}
impl Engine {
    fn new()->Self { Self {
        sink:None,output:None,meter:Arc::new(AtomicU32::new(0)),first_pull:Arc::new(AtomicU64::new(0)),
        volume:0.20,speed:1.0,duration:0.0,source_path:None,known_duration:None,stream:None,offset:0.0,
        starvation_total:0,prefetch:None,retired:vec![],controls:Arc::new(Controls::new()),tap:None,
    }}
    fn prefetch(&mut self,path:PathBuf) {
        if self.prefetch.as_ref().map(|p|p.path==path).unwrap_or(false) { return; }
        self.prefetch=None;
        let token=streaming::cancel_token(); let worker_token=token.clone();
        let (tx,rx)=std::sync::mpsc::channel(); let p=path.clone();let tempo=self.speed;
        std::thread::spawn(move|| { let _=tx.send(prepare_tempo(&p,0.0,None,&worker_token,false,tempo)); });
        self.prefetch=Some(Prefetch{path,token,rx});
    }
    fn open(&mut self,path:&Path,request:&Cancel)->Result<OpenStats,OpenError> {
        let started=Instant::now();
        let cached=self.prefetch.take().and_then(|p| {
            if p.path.as_path()==path { p.rx.try_recv().ok().and_then(Result::ok) } else { None }
        });
        let prefetched=cached.is_some();
        let prepared=match cached { Some(p)=>p, None=>prepare_tempo(path,0.0,None,request,false,self.speed)? };
        self.install(path,prepared,started,prefetched,false,request)
    }
    fn install(&mut self,path:&Path,prepared:Prepared,started:Instant,prefetched:bool,paused:bool,request:&Cancel)->Result<OpenStats,OpenError> {
        if streaming::cancelled(request) { return Err(error("cancelled","Open superseded")); }
        let decode_ms=started.elapsed().as_secs_f64()*1000.0;
        let output_start=Instant::now();
        let cached=self.output.as_ref().and_then(|(_,h)|Sink::try_new(h).ok());
        let reused=cached.is_some();
        let (sink,replacement)=match cached {
            Some(s)=>(s,None),
            None=>{
                let (stream,handle)=OutputStream::try_default().map_err(|e|error("output_stream",e.to_string()))?;
                let sink=Sink::try_new(&handle).map_err(|e|error("output_sink",e.to_string()))?;
                (sink,Some((stream,handle)))
            }
        };
        if streaming::cancelled(request) { return Err(error("cancelled","Open superseded")); }
        sink.pause(); sink.set_volume(self.volume.clamp(0.0,1.0));sink.set_speed(1.0);
        let shared=Arc::new(AtomicU32::new(0)); let first_pull=Arc::new(AtomicU64::new(0));
        let Prepared{source,duration,detected,offset,probe_ms,pcm_start_ms}=prepared;
        let tap=Arc::new(Tap::new(match &source {AudioSource::Native(d)=>d.sample_rate(),AudioSource::Stream(d)=>d.sample_rate()}));
        let stream_stats=match source {
            AudioSource::Native(decoder)=>{
                sink.append(Meter{inner:DspSource::new(decoder.convert_samples::<f32>(),self.controls.clone(),tap.clone()),shared:shared.clone(),first_pull:first_pull.clone(),started,seen:false,sum:0.0,count:0,peak:0.0});
                None
            }
            AudioSource::Stream(src)=>{
                let stats=src.stats.clone();
                sink.append(Meter{inner:DspSource::new(src,self.controls.clone(),tap.clone()),shared:shared.clone(),first_pull:first_pull.clone(),started,seen:false,sum:0.0,count:0,peak:0.0});
                Some(stats)
            }
        };
        // Do not stop the previous track until the replacement is ready.
        self.clear_track();
        if replacement.is_some(){self.output=replacement;}
        let streamed=stream_stats.is_some();
        self.tap=Some(tap);self.stream=stream_stats; self.source_path=Some(path.to_owned()); self.known_duration=duration;
        self.offset=offset; self.duration=duration.map(|d|d.as_secs_f32()).unwrap_or(0.0);
        if !paused { sink.play(); }
        self.meter=shared; self.first_pull=first_pull; self.sink=Some(sink);
        Ok(OpenStats{decode_ms,output_ms:output_start.elapsed().as_secs_f64()*1000.0,reused,detected,prefetched,streamed,probe_ms,pcm_start_ms})
    }
    fn clear_track(&mut self) {
        self.retired.retain(|s|!s.finished.load(Ordering::Acquire));
        if let Some(stats)=self.stream.take(){
            stats.stop();
            self.starvation_total=self.starvation_total.saturating_add(stats.starvation_frames.load(Ordering::Relaxed));
            self.retired.push(stats);
        }
        if let Some(s)=self.sink.take(){s.stop();}
        self.tap=None;self.source_path=None;self.known_duration=None;self.offset=0.0;self.duration=0.0;
        self.meter.store(0,Ordering::Relaxed);self.first_pull.store(0,Ordering::Relaxed);
    }
    fn stop(&mut self){self.prefetch=None;self.clear_track();self.output=None;}
    fn remove_fixture(&mut self,p:PathBuf){
        let until=Instant::now()+Duration::from_secs(2);
        loop {
            match std::fs::remove_file(&p){
                Ok(())=>break,
                Err(e) if e.kind()==std::io::ErrorKind::NotFound=>break,
                Err(_) if Instant::now()<until=>std::thread::sleep(Duration::from_millis(20)),
                Err(_)=>break,
            }
        }
        self.retired.retain(|s|!s.finished.load(Ordering::Acquire));
    }
    fn starvation(&self)->u64{self.starvation_total.saturating_add(self.stream.as_ref().map(|s|s.starvation_frames.load(Ordering::Relaxed)).unwrap_or(0))}
    fn take_stream_error(&mut self)->Option<String>{
        self.stream.as_ref().and_then(|s|s.error.lock().ok().and_then(|mut e|e.take()))
    }
    fn take_first_pull_ms(&self)->Option<f64>{let x=self.first_pull.swap(0,Ordering::Relaxed);if x==0{None}else{Some((x-1) as f64/1000.0)}}
    fn pause(&self){if let Some(s)=&self.sink{s.pause()}}
    fn toggle(&self){if let Some(s)=&self.sink{if s.is_paused(){s.play()}else{s.pause()}}}
    fn playing(&self)->bool{self.sink.as_ref().map(|s|!s.is_paused()&&!s.empty()).unwrap_or(false)}
    fn paused(&self)->bool{self.sink.as_ref().map(|s|s.is_paused()&&!s.empty()).unwrap_or(false)}
    fn finished(&self)->bool{self.sink.as_ref().map(Sink::empty).unwrap_or(false)}
    fn set_volume(&mut self,value:f32){self.volume=value.clamp(0.0,1.0);if let Some(s)=&self.sink{s.set_volume(self.volume)}}
    fn position(&self)->f32{
        if let Some(s)=&self.stream {self.offset+s.consumed_samples.load(Ordering::Relaxed) as f32*self.speed/(streaming::RATE as f32*streaming::CHANNELS as f32)}
        else{self.sink.as_ref().map(|s|s.get_pos().as_secs_f32()).unwrap_or(0.0)}
    }
    fn seek(&mut self,seconds:f32,request:&Cancel)->Result<f64,String>{
        let started=Instant::now();
        if !seconds.is_finite(){return Err("Invalid seek position".into())}
        let pos=if self.duration>0.0{seconds.clamp(0.0,(self.duration-0.05).max(0.0))}else{seconds.max(0.0)};
        if streaming::cancelled(request){return Err("Cancelled".into())}
        // Native seek is preferred; unsupported containers reopen through bounded streaming.
        let native_seek=if self.stream.is_none(){Some(self.sink.as_ref().ok_or("Nothing playing")?.try_seek(Duration::from_secs_f32(pos)))}else{None};
        if !matches!(native_seek,Some(Ok(()))){
            let path=self.source_path.clone().ok_or("Nothing playing")?;
            let paused=self.paused();
            let prepared=prepare_tempo(&path,pos,self.known_duration,request,true,self.speed).map_err(|e|e.to_string())?;
            self.install(&path,prepared,started,false,paused,request).map_err(|e|e.to_string())?;
        }
        Ok(started.elapsed().as_secs_f64()*1000.0)
    }
    fn change_speed(&mut self,tempo:f32,request:&Cancel)->Result<f64,String>{
        if !tempo.is_finite()||!(0.5..=2.0).contains(&tempo){return Err("Invalid tempo".into())}
        if tempo==self.speed{return Ok(0.0)}
        let started=Instant::now();let path=self.source_path.clone().ok_or("Nothing playing")?;
        let pos=self.position();let paused=self.paused();
        self.pause();
        let p=prepare_tempo(&path,pos,self.known_duration,request,true,tempo).map_err(|e|e.to_string())?;
        self.install(&path,p,started,false,paused,request).map_err(|e|e.to_string())?;
        self.speed=tempo;self.prefetch=None;Ok(started.elapsed().as_secs_f64()*1000.0)
    }
    fn level(&self)->f32{f32::from_bits(self.meter.load(Ordering::Relaxed)).clamp(0.0,1.0)}
}
impl Drop for Engine {fn drop(&mut self){self.stop();}}

#[derive(Clone,Default)]
struct Snapshot { tap:Option<Arc<Tap>>, generation:u64, playing:bool, paused:bool, finished:bool, position:f32, duration:f32, level:f32, starvation:u64, tempo:f32 }
enum Command {
    Open(u64,PathBuf,Cancel), OpenPaused(u64,PathBuf,f32,Cancel), Prefetch(PathBuf), Clear(u64), Stop(u64), Pause, Resume, Toggle, Volume(f32), Dsp(Params), Speed(u64,f32,Cancel),
    Seek(u64,f32,Cancel), Remove(PathBuf), Shutdown
}
enum Response { Open(u64,Result<OpenStats,OpenError>), Seek(u64,Result<f64,String>), StreamError(u64,String) }
pub struct Player {
    tx:std::sync::mpsc::Sender<Command>, rx:std::sync::mpsc::Receiver<Response>,
    shared:Arc<std::sync::Mutex<Snapshot>>, cached:Snapshot,
    pull:Arc<AtomicU64>, opening:bool, result:Option<Result<OpenStats,OpenError>>,
    generation:u64, request:Cancel, seeking:bool, seek_result:Option<Result<f64,String>>,worker:Option<std::thread::JoinHandle<()>>,
    pub volume:f32, pub duration:f32, pub seek_error:Option<String>, pub stream_error:Option<String>,
}
impl Player {
    pub fn new(ctx:egui::Context)->Self{
        let (tx,commands)=std::sync::mpsc::channel();
        let (responses,rx)=std::sync::mpsc::channel();
        let shared=Arc::new(std::sync::Mutex::new(Snapshot::default()));
        let worker_shared=shared.clone();
        let pull=Arc::new(AtomicU64::new(0));let worker_pull=pull.clone();
        let worker=std::thread::spawn(move||{
            let mut engine=Engine::new();let mut generation=0;
            loop {
                let cmd=if engine.sink.is_some(){match commands.recv_timeout(Duration::from_millis(if engine.playing(){50}else{250})){
                    Ok(c)=>Some(c),Err(std::sync::mpsc::RecvTimeoutError::Timeout)=>None,Err(_)=>break
                }}else if engine.output.is_some(){match commands.recv_timeout(Duration::from_secs(30)){
                    Ok(c)=>Some(c),Err(std::sync::mpsc::RecvTimeoutError::Timeout)=>{engine.stop();None},Err(_)=>break
                }}else{match commands.recv(){Ok(c)=>Some(c),Err(_)=>break}};
                let mut response=None; let notify=cmd.is_some();
                match cmd {
                    Some(Command::Open(id,path,token))=>{if !streaming::cancelled(&token){
                        worker_pull.store(0,Ordering::Relaxed);let result=engine.open(&path,&token);generation=id;
                        response=Some(Response::Open(id,result));
                    }},
                    Some(Command::OpenPaused(id,path,offset,token))=>{if !streaming::cancelled(&token){
                        let started=Instant::now();
                        let cached=if offset==0.0{engine.prefetch.take().and_then(|p|if p.path==path{p.rx.try_recv().ok().and_then(Result::ok)}else{None})}else{None};
                        let prefetched=cached.is_some();
                        let result=match cached{Some(p)=>Ok(p),None=>prepare_tempo(&path,offset,None,&token,false,engine.speed)}.and_then(|p|engine.install(&path,p,started,prefetched,true,&token));
                        generation=id;response=Some(Response::Open(id,result));
                    }},
                    Some(Command::Prefetch(path))=>engine.prefetch(path),
                    Some(Command::Clear(id))=>{engine.clear_track();generation=id;},
                    Some(Command::Stop(id))=>{engine.stop();generation=id;},
                    Some(Command::Pause)=>engine.pause(),
                    Some(Command::Resume)=>{if let Some(s)=&engine.sink{s.play()}},
                    Some(Command::Toggle)=>engine.toggle(),
                    Some(Command::Volume(v))=>engine.set_volume(v),
                    Some(Command::Dsp(p))=>engine.controls.set(p),
                    Some(Command::Speed(id,v,token))=>{if !streaming::cancelled(&token){let result=engine.change_speed(v,&token);generation=id;response=Some(Response::Seek(id,result));}},
                    Some(Command::Seek(id,v,token))=>{if !streaming::cancelled(&token){let result=engine.seek(v,&token);generation=id;response=Some(Response::Seek(id,result));}},
                    Some(Command::Remove(p))=>engine.remove_fixture(p),
                    Some(Command::Shutdown)=>break,
                    None=>{}
                }
                if let Some(ms)=engine.take_first_pull_ms(){worker_pull.store((ms*1000.0) as u64+1,Ordering::Relaxed);}
                if let Some(e)=engine.take_stream_error(){let _=responses.send(Response::StreamError(generation,e));ctx.request_repaint();}
                let snap=Snapshot{tap:engine.tap.clone(),generation,playing:engine.playing(),paused:engine.paused(),finished:engine.finished(),position:engine.position(),duration:engine.duration,level:engine.level(),starvation:engine.starvation(),tempo:engine.speed};
                let finished=snap.finished;
                if let Ok(mut state)=worker_shared.lock(){*state=snap;}
                if let Some(r)=response{if responses.send(r).is_err(){break}}
                if notify||finished||worker_pull.load(Ordering::Relaxed)!=0{ctx.request_repaint();}
            }
            engine.stop();
            let deadline=Instant::now()+Duration::from_secs(1);
            while engine.retired.iter().any(|s|!s.finished.load(Ordering::Acquire))&&Instant::now()<deadline{
                std::thread::sleep(Duration::from_millis(10));
            }
        });
        Self{tx,rx,shared,cached:Snapshot::default(),pull,opening:false,result:None,generation:0,request:streaming::cancel_token(),seeking:false,seek_result:None,worker:Some(worker),volume:0.20,duration:0.0,seek_error:None,stream_error:None}
    }
    fn next_request(&mut self)->u64 {
        streaming::cancel(&self.request);self.request=streaming::cancel_token();
        self.generation=self.generation.wrapping_add(1);self.opening=false;self.seeking=false;
        self.result=None;self.seek_result=None;self.generation
    }
    pub fn refresh(&mut self){
        loop{match self.rx.try_recv(){
            Ok(Response::Open(id,result)) if id==self.generation=>{self.opening=false;self.result=Some(result)},
            Ok(Response::Seek(id,result)) if id==self.generation=>{self.seeking=false;if let Err(e)=&result{self.seek_error=Some(e.clone())}self.seek_result=Some(result)},
            Ok(Response::StreamError(id,e)) if id==self.generation=>self.stream_error=Some(e),
            Ok(_)=>{},
            Err(std::sync::mpsc::TryRecvError::Empty)=>break,
            Err(std::sync::mpsc::TryRecvError::Disconnected)=>{
                if self.opening{self.opening=false;self.result=Some(Err(error("audio_worker","Audio worker disconnected")));}
                if self.seeking{self.seeking=false;self.seek_result=Some(Err("Audio worker disconnected".into()));}break
            },
        }}
        if let Ok(s)=self.shared.lock(){if s.generation==self.generation {self.cached=s.clone();self.duration=s.duration;} else {self.cached.starvation=s.starvation;}}
    }
    pub fn request_open(&mut self,path:&Path)->Result<(),String>{
        let id=self.next_request();self.pull.store(0,Ordering::Relaxed);
        self.tx.send(Command::Open(id,path.to_owned(),self.request.clone())).map_err(|e|e.to_string())?;
        self.opening=true;Ok(())
    }
    pub fn request_paused(&mut self,path:&Path,offset:f32)->Result<(),String>{
        if !offset.is_finite()||offset<0.0{return Err("Invalid offset".into())}
        let id=self.next_request();
        self.tx.send(Command::OpenPaused(id,path.to_owned(),offset,self.request.clone())).map_err(|e|e.to_string())?;
        self.opening=true;Ok(())
    }
    pub fn prefetch(&self,path:&Path){let _=self.tx.send(Command::Prefetch(path.to_owned()));}
    pub fn opening(&self)->bool{self.opening}
    pub fn seeking(&self)->bool{self.seeking}
    pub fn take_open_result(&mut self)->Option<Result<OpenStats,OpenError>>{self.result.take()}
    pub fn take_seek_result(&mut self)->Option<Result<f64,String>>{self.seek_result.take()}
    pub fn clear_track(&mut self){let id=self.next_request();let _=self.tx.send(Command::Clear(id));self.cached.playing=false;self.cached.paused=false;self.cached.finished=false;self.cached.position=0.0;self.cached.tap=None;self.duration=0.0;}
    pub fn stop(&mut self){let id=self.next_request();let _=self.tx.send(Command::Stop(id));self.cached.playing=false;self.cached.paused=false;self.cached.finished=false;self.cached.position=0.0;self.cached.tap=None;self.duration=0.0;}
    pub fn remove_after_stop(&self,p:PathBuf){let _=self.tx.send(Command::Remove(p));}
    pub fn pause(&self){let _=self.tx.send(Command::Pause);}
    pub fn configure(&self,p:Params){let _=self.tx.send(Command::Dsp(p));}
    pub fn speed(&mut self,v:f32)->Result<(),String>{let id=self.next_request();self.tx.send(Command::Speed(id,v,self.request.clone())).map_err(|e|e.to_string())?;self.seeking=true;Ok(())}
    pub fn tap(&self)->Option<Arc<Tap>>{self.cached.tap.clone()}
    pub fn resume(&self){let _=self.tx.send(Command::Resume);}
    pub fn toggle(&self)->bool{if self.playing()||self.paused(){self.tx.send(Command::Toggle).is_ok()}else{false}}
    pub fn playing(&self)->bool{self.cached.playing}
    pub fn paused(&self)->bool{self.cached.paused}
    pub fn finished(&self)->bool{!self.opening&&!self.seeking&&self.cached.finished}
    pub fn position(&self)->f32{self.cached.position}
    pub fn tempo(&self)->f32{self.cached.tempo.max(0.5)}
    pub fn generation(&self)->u64{self.cached.generation}
    pub fn level(&self)->f32{self.cached.level}
    pub fn starvation_frames(&self)->u64{self.cached.starvation}
    pub fn set_volume(&mut self,v:f32){self.volume=v.clamp(0.0,1.0);let _=self.tx.send(Command::Volume(self.volume));}
    pub fn seek(&mut self,v:f32)->Result<(),String>{
        if self.opening{return Err("Wait for the track to open".into())}
        let id=self.next_request();self.tx.send(Command::Seek(id,v,self.request.clone())).map_err(|e|e.to_string())?;
        self.seeking=true;Ok(())
    }
    pub fn take_first_pull_ms(&self)->Option<f64>{let x=self.pull.swap(0,Ordering::Relaxed);(x!=0).then(||(x-1) as f64/1000.0)}
}
impl Drop for Player {
    fn drop(&mut self){
        streaming::cancel(&self.request);let _=self.tx.send(Command::Shutdown);
        if let Some(worker)=self.worker.take(){
            let until=Instant::now()+Duration::from_millis(1400);
            while !worker.is_finished()&&Instant::now()<until{std::thread::sleep(Duration::from_millis(10));}
            if worker.is_finished(){let _=worker.join();}
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]fn container_signatures(){
        assert_eq!(container_hint(b"RIFF0000WAVE"),"wave");assert_eq!(container_hint(b"0000ftyp"),"mp4");
        assert_eq!(container_hint(&[0x1a,0x45,0xdf,0xa3]),"ebml_webm_or_mkv");
        assert_eq!(container_hint(&[0xff,0xf1]),"aac_adts");assert_eq!(container_hint(b""),"unknown");
        assert_eq!(container_hint(b"OggS....OpusHead"),"ogg_opus");
    }
    #[test]fn missing_file_has_explicit_stage(){
        let dir=tempfile::tempdir().unwrap();
        assert_eq!(prepare(&dir.path().join("missing.mp3"),0.0,None,&streaming::cancel_token()).err().unwrap().stage,"file_open");
    }
    #[test]fn cancelled_open_has_explicit_stage(){
        let t=streaming::cancel_token();streaming::cancel(&t);
        assert_eq!(prepare(Path::new("missing.mp3"),0.0,None,&t).err().unwrap().stage,"cancelled");
    }
    #[test]fn native_duration_and_forced_stream_seek_fixture(){
        let Some(ffmpeg)=streaming::tool("ffmpeg") else{assert!(std::env::var_os("RELAY_REQUIRE_FFMPEG").is_none());return};
        let dir=tempfile::tempdir().unwrap();let token=streaming::cancel_token();
        for (ext,codec) in [("mp3","libmp3lame"),("m4a","aac"),("flac","flac"),("ogg","libvorbis"),("wav","pcm_s16le")]{
            let path=dir.path().join(format!("duration.{ext}"));
            let result=std::process::Command::new(&ffmpeg).args(["-nostdin","-hide_banner","-loglevel","error","-f","lavfi","-i","anullsrc=r=48000:cl=mono","-t","3","-c:a",codec]).arg(&path).output().unwrap();
            assert!(result.status.success(),"{ext}: {}",String::from_utf8_lossy(&result.stderr));
            let original=std::fs::read(&path).unwrap();
            let prepared=prepare(&path,0.0,None,&token).unwrap();let duration=prepared.duration.expect("duration");assert!((duration.as_secs_f64()-3.0).abs()<0.4,"{ext}: {duration:?}");drop(prepared);
            let seek=prepare_backend(&path,1.5,Some(duration),&token,true).unwrap();assert_eq!(seek.offset,1.5);
            let AudioSource::Stream(mut src)=seek.source else{panic!("expected stream")};assert!(src.next().is_some());drop(src);
            assert_eq!(std::fs::read(&path).unwrap(),original);
        }
    }
    #[test]fn mislabeled_webm_opus_streams_and_seeks(){
        let Some(ffmpeg)=streaming::tool("ffmpeg") else {
            assert!(std::env::var_os("RELAY_REQUIRE_FFMPEG").is_none(),"FFmpeg required");return;
        };
        let dir=tempfile::tempdir().unwrap();let p=dir.path().join("fixture.mp3");
        let out=std::process::Command::new(ffmpeg).args(["-nostdin","-hide_banner","-loglevel","error","-f","lavfi","-i","anullsrc=r=48000:cl=mono","-t","7200","-c:a","libopus","-f","webm"]).arg(&p).output().unwrap();
        assert!(out.status.success(),"{}",String::from_utf8_lossy(&out.stderr));
        let original=std::fs::read(&p).unwrap();
        let t=streaming::cancel_token();
        let prepared=prepare(&p,0.0,None,&t).unwrap();assert_eq!(prepared.detected,"ebml_webm_or_mkv");
        let duration=prepared.duration;assert!(duration.unwrap().as_secs_f64()>7199.0);
        let AudioSource::Stream(mut src)=prepared.source else{panic!("expected stream")};
        assert_eq!(src.sample_rate(),48000);assert!(src.next().is_some());
        let stats=src.stats.clone();drop(src);
        let deadline=Instant::now()+Duration::from_secs(3);
        while !stats.finished.load(Ordering::Acquire)&&Instant::now()<deadline{std::thread::sleep(Duration::from_millis(10));}
        assert!(stats.finished.load(Ordering::Acquire),"FFmpeg process failed to stop");
        let seek=prepare(&p,7100.0,duration,&t).unwrap();assert_eq!(seek.offset,7100.0);
        let AudioSource::Stream(mut src)=seek.source else{panic!("expected stream")};
        assert!(src.next().is_some());let stats=src.stats.clone();drop(src);
        let deadline=Instant::now()+Duration::from_secs(3);
        while !stats.finished.load(Ordering::Acquire)&&Instant::now()<deadline{std::thread::sleep(Duration::from_millis(10));}
        assert!(stats.finished.load(Ordering::Acquire));
        assert_eq!(std::fs::read(&p).unwrap(),original);
    }
    #[test]fn newer_requests_cancel_old_generation_without_audio_device(){
        let mut player=Player::new(egui::Context::default());
        player.request_open(Path::new("missing-first.mp3")).unwrap();
        let previous=player.request.clone();
        player.request_open(Path::new("missing-second.mp3")).unwrap();
        assert!(streaming::cancelled(&previous));
        let deadline=Instant::now()+Duration::from_secs(2);
        let result=loop{
            player.refresh();
            if let Some(r)=player.take_open_result(){break r}
            assert!(Instant::now()<deadline,"latest response timed out");
            std::thread::sleep(Duration::from_millis(10));
        };
        assert_eq!(result.err().unwrap().stage,"file_open");
        player.stop();assert!(!player.opening());
    }

}

fn safe_decode(reader:BufReader<File>)->Result<Decoder<BufReader<File>>,String>{
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(||Decoder::new(reader)))
        .map_err(|_|"Native decoder panicked during initialization".to_string())
        .and_then(|r|r.map_err(|e|e.to_string()))
}

// Decode only a bounded prefix, never invoke a subprocess for untrusted HTTP media.
pub fn prefix_gain(path:&Path)->Result<f64,String>{
    let mut reader=BufReader::new(File::open(path).map_err(|e|e.to_string())?);
    let hint=container_hint(reader.fill_buf().map_err(|e|e.to_string())?);
    if matches!(hint,"ebml_webm_or_mkv"|"ogg_opus"|"unknown"){return Err("Use legacy decoder".into())}
    let decoder=safe_decode(reader)?;
    let mono:rodio::source::UniformSourceIterator<_,i16>=rodio::source::UniformSourceIterator::new(decoder,1,8000);
    let samples:Vec<i16>=mono.take(240000).collect();
    if samples.len()<4000{return Err("Too few samples".into())}
    Ok(pcm_gain(&samples))
}
fn pcm_gain(samples:&[i16])->f64{
    let(mut energy,mut peak,mut active)=(0.0_f64,0.0_f64,0u32);
    for block in samples.chunks(2000){
        let mut sum=0.0;
        for &x in block{let v=x as f64/32768.0;peak=peak.max(v.abs());sum+=v*v;}
        let e=sum/block.len() as f64;if e>0.0001{energy+=e;active+=1;}
    }
    if active==0||peak==0.0{1.0}else{(0.14/(energy/active as f64).sqrt()).min(0.94/peak).clamp(0.25,2.0)}
}
#[cfg(test)]mod gain_tests{
    use super::*;
    #[test]fn original_gain_contract(){assert!((pcm_gain(&vec![2294;8000])-2.0).abs()<0.01);assert!((pcm_gain(&vec![9175;8000])-0.5).abs()<0.01);assert_eq!(pcm_gain(&vec![0;8000]),1.0);}
}


#[cfg(test)]
mod alpha30_stress {
 use super::*;
 #[test]
 fn thousand_decoder_switches_and_five_hundred_seeks(){
   let tmp=tempfile::tempdir().unwrap();
   let paths:Vec<_>=(0..2).map(|i|tmp.path().join(format!("fixture-{i}.wav"))).collect();
   for path in &paths {
     let rate=8000u32;let samples=rate*2;let bytes=samples*2;
     use std::io::Write;
     let mut out=std::fs::File::create(path).unwrap();
     out.write_all(b"RIFF").unwrap();out.write_all(&(36+bytes).to_le_bytes()).unwrap();out.write_all(b"WAVEfmt ").unwrap();
     out.write_all(&16u32.to_le_bytes()).unwrap();out.write_all(&1u16.to_le_bytes()).unwrap();out.write_all(&1u16.to_le_bytes()).unwrap();out.write_all(&rate.to_le_bytes()).unwrap();out.write_all(&(rate*2).to_le_bytes()).unwrap();out.write_all(&2u16.to_le_bytes()).unwrap();out.write_all(&16u16.to_le_bytes()).unwrap();out.write_all(b"data").unwrap();out.write_all(&bytes.to_le_bytes()).unwrap();
     out.write_all(&vec![0;bytes as usize]).unwrap();
   }
   let mut seeks=0;
   for i in 0..1000{
      let request=streaming::cancel_token();let prepared=prepare(&paths[i%2],0.,Some(Duration::from_secs(2)),&request).unwrap();
      match prepared.source{
        AudioSource::Native(mut decoder)=>{if i%2==0{decoder.try_seek(Duration::from_millis(500)).unwrap();seeks+=1;}assert!(decoder.next().is_some());},
        _=>panic!("WAV fixture should use a native decoder")
      }
   }
   assert_eq!(seeks,500);
 }
}
