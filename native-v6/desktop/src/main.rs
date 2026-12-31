#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]
mod audio;
mod streaming;
mod diagnostics;
mod metadata;
mod benchmark;
mod persistence;
use eframe::egui::{self, Color32, RichText, Vec2, Stroke};
use relay_core::{Library,Queue,Track};
use serde::Deserialize;
use std::{path::{Path,PathBuf}, sync::mpsc, time::{Duration,Instant}};

#[derive(Deserialize)]
struct Manifest { schema: String, tracks: Vec<Imported> }
#[derive(Deserialize)]
struct Imported { id:String, path:PathBuf, title:String, artist:String }
fn read_manifest(path:&Path)->Result<Library,String> {
    let file=std::fs::File::open(path).map_err(|e|e.to_string())?;
    if file.metadata().map_err(|e|e.to_string())?.len()>64*1024*1024 {return Err("Manifest exceeds 64 MiB".into())}
    let m:Manifest=serde_json::from_reader(file).map_err(|e|e.to_string())?;
    if m.schema!="relay-v5-readonly-1" {return Err("Unsupported manifest schema".into())}
    let mut lib=Library::default();
    for row in m.tracks {
        if !row.path.is_absolute() || !row.path.is_file() {lib.warnings.push(format!("Missing {}",row.id));continue}
        match row.path.canonicalize(){Ok(path)=>lib.tracks.push(Track::new(row.id,path,row.title,row.artist)),Err(e)=>lib.warnings.push(format!("Unavailable {}: {e}",row.id))}
    }
    Ok(lib)
}
fn import_paths(paths:&[PathBuf])->Library{
    let mut lib=Library::default();
    let mut audio=Vec::new();
    for path in paths{
        if path.extension().and_then(|s|s.to_str()).map(|s|s.eq_ignore_ascii_case("json")).unwrap_or(false)&&path.is_file(){
            match read_manifest(path){Ok(m)=>{lib.merge(m);},Err(e)=>lib.warnings.push(format!("Manifest {}: {e}",path.display()))}
        }else{audio.push(path.clone());}
    }
    lib.merge(Library::from_paths(&audio));
    for t in &mut lib.tracks{metadata::enrich(t);}
    lib
}
struct App {
    lib: Library, results:Vec<usize>, q:Queue, query:String, input:String,
    pending:Option<mpsc::Receiver<(Library,f64)>>, status:String, error:bool, import_warnings:Vec<String>,
    player:audio::Player, pending_play:Option<(usize,Queue,Instant)>, db:Option<persistence::Store>, selected:Option<usize>, artwork:Option<egui::TextureHandle>,
    diag:diagnostics::Diagnostics,
    artwork_tx:mpsc::Sender<(u64,PathBuf)>,artwork_rx:mpsc::Receiver<(u64,Option<egui::ColorImage>)>,artwork_generation:u64,
    halo:bool,bench:Option<benchmark::Benchmark>,seek_drag:Option<f32>,last_starvation:u64,
}
impl App {
    fn new(cc:&eframe::CreationContext<'_>,start:Instant,renderer:&'static str)->Self {
        let mut v=egui::Visuals::dark();
        v.panel_fill=Color32::from_rgb(14,19,34);
        v.window_fill=Color32::from_rgb(22,29,47);
        v.selection.bg_fill=Color32::from_rgb(72,66,135);
        cc.egui_ctx.set_visuals(v);
        let (artwork_tx,requests)=mpsc::channel::<(u64,PathBuf)>();let (responses,artwork_rx)=mpsc::channel();
        let ctx=cc.egui_ctx.clone();
        std::thread::spawn(move||{while let Ok(mut req)=requests.recv(){while let Ok(new)=requests.try_recv(){req=new;}let result=metadata::cover(&req.1);if responses.send((req.0,result)).is_err(){break}ctx.request_repaint();}});
        let mut diag=diagnostics::Diagnostics::new(start,renderer);
        let (db,lib,status,error)=match persistence::Store::open(){
            Ok(db)=>match db.load(){Ok(lib)=>(Some(db),lib,"Library restored. Add files or folders.".into(),false),Err(e)=>(None,Library::default(),format!("Library restore failed: {e}"),true)},
            Err(e)=>(None,Library::default(),format!("Library persistence unavailable: {e}"),true)
        };
        diag.track_count=lib.tracks.len();if error{diag.detail("library_database_error",&status);}
        let results=lib.search("");
        Self{lib,results,q:Queue::default(),query:String::new(),input:String::new(),pending:None,status,error,import_warnings:vec![],player:audio::Player::new(cc.egui_ctx.clone()),pending_play:None,db,selected:None,artwork:None,diag,artwork_tx,artwork_rx,artwork_generation:0,halo:true,bench:None,seek_drag:None,last_starvation:0}
    }
    fn load(&mut self,ctx:&egui::Context,paths:Vec<PathBuf>) {
        if self.bench.is_some(){self.status="Wait for the benchmark to finish or cancel it to import.".into();return}
        if self.pending.is_some(){self.status="An import is already running; try again when it finishes.".into();self.error=true;return}
        if paths.is_empty(){self.status="No files selected.".into();self.error=false;self.diag.event("selection_cancelled",None);return}
        self.diag.event("import_started",Some(paths.len() as f64));
        let (tx,rx)=mpsc::channel(); let ctx=ctx.clone();
        self.pending=Some(rx); self.status="Indexing files…".into();self.error=false;self.import_warnings.clear();
        std::thread::spawn(move|| {
            let start=Instant::now();let result=import_paths(&paths);
            let _=tx.send((result,start.elapsed().as_secs_f64()*1000.0));ctx.request_repaint();
        });
    }
    fn pick_folder(&mut self,ctx:&egui::Context){
        let paths=rfd::FileDialog::new().set_title("Choose a music folder").pick_folder().into_iter().collect();
        self.load(ctx,paths);
    }
    fn pick_files(&mut self,ctx:&egui::Context){
        let paths=rfd::FileDialog::new().set_title("Choose audio files").add_filter("Audio and Relay manifests",&["mp3","wav","flac","ogg","m4a","aac","opus","audio","webm","mkv","mka","mp4","json"]).pick_files().unwrap_or_default();
        self.load(ctx,paths);
    }
    fn play(&mut self,index:usize,queue:Queue)->bool {
        if self.bench.is_some(){return false}
        let Some(t)=self.lib.tracks.get(index) else{return false};
        match self.player.request_open(&t.path){
            Ok(())=>{self.seek_drag=None;self.status=format!("Opening {}...",t.title);self.error=false;self.pending_play=Some((index,queue,Instant::now()));true},
            Err(e)=>{self.status=e;self.error=true;false}
        }
    }
    fn poll_play(&mut self){
        let Some((index,queue,started))=self.pending_play.take() else{return};
        let Some(result)=self.player.take_open_result() else{self.pending_play=Some((index,queue,started));return};
        let t=&self.lib.tracks[index];
        match result {
            Ok(stats)=>{
                self.q=queue;self.selected=Some(index);self.status=format!("Playing {}",t.title);self.error=false;
                self.diag.event("playback_engine_open_ms",Some(started.elapsed().as_secs_f64()*1000.0));
                self.diag.event("decode_open_ms",Some(stats.decode_ms));self.diag.event("output_sink_ms",Some(stats.output_ms));self.diag.event("output_reused",Some(if stats.reused{1.0}else{0.0}));
                self.diag.detail("audio_container",stats.detected);
                self.diag.event("audio_streamed",Some(if stats.streamed{1.0}else{0.0}));
                self.diag.event("audio_prefetch_hit",Some(if stats.prefetched{1.0}else{0.0}));
                let mut next=self.q.clone();
                if let Some(i)=next.advance(){if let Some(track)=self.lib.tracks.get(i){self.player.prefetch(&track.path);}}
                self.artwork=None;self.artwork_generation=self.artwork_generation.wrapping_add(1);
                let _=self.artwork_tx.send((self.artwork_generation,t.path.clone()));
            },
            Err(e)=>{self.status=format!("Cannot play {}: {e}",t.title);self.error=true;self.diag.detail("playback_open_error",&format!("stage={} detail={}",e.stage,e.detail));}
        }
    }
    fn end_benchmark(&mut self,completed:bool){
        if let Some(b)=self.bench.take(){b.finish(&mut self.player,&mut self.diag,completed);}
        self.status=if completed{"Benchmark complete.".into()}else{"Benchmark cancelled or failed.".into()};
        match self.diag.automatic_report(){Ok(path)=>{self.status=format!("{} Report: {}",self.status,path.display());},Err(e)=>{self.status=format!("{} Report save failed: {e}",self.status);self.error=true;}}
    }
}
impl eframe::App for App {
    fn update(&mut self,ctx:&egui::Context,_:&mut eframe::Frame) {
        let frame_start=Instant::now();
        self.player.refresh();self.poll_play();
        let starvation=self.player.starvation_frames();
        if starvation>self.last_starvation{
            self.diag.event("stream_starvation_frames",Some((starvation-self.last_starvation) as f64));
            self.last_starvation=starvation;
        }
        if let Some(e)=self.player.stream_error.take(){self.diag.detail("stream_decoder_error",&e);self.status=e;self.error=true;if self.bench.is_some(){self.end_benchmark(false);}else{self.player.stop();self.pending_play=None;}}
        if self.bench.is_none(){if let Some(Ok(ms))=self.player.take_seek_result(){self.diag.event("seek_complete_ms",Some(ms));}}
        if let Some(e)=self.player.seek_error.take(){self.diag.detail("seek_error",&e);self.status=e;self.error=true;}
        while let Ok((generation,result))=self.artwork_rx.try_recv(){if generation==self.artwork_generation{self.artwork=result.map(|img|ctx.load_texture("current-cover",img,egui::TextureOptions::LINEAR));}}
        if let Some(ms)=self.player.take_first_pull_ms(){self.diag.event("first_pcm_pull_ms",Some(ms));if self.bench.as_ref().map(|b|b.state()=="benchmark_switch").unwrap_or(false){self.diag.event("benchmark_switch_first_pcm_pull_ms",Some(ms));}}
        if let Some(b)=&mut self.bench{
            match b.tick(&mut self.player,&mut self.diag){Ok(true)=>self.end_benchmark(true),Ok(false)=>{},Err(e)=>{self.diag.detail("benchmark_failure",&e);self.end_benchmark(false);self.error=true;self.status=format!("{e} — {}",self.status);}}
        }
        if let Some(rx)=&self.pending {
            match rx.try_recv() {
                Ok((mut lib,ms))=>{
                    let found=lib.tracks.len();self.import_warnings=std::mem::take(&mut lib.warnings);
                    let added=self.lib.merge(lib);self.results=self.lib.search(&self.query);
                    self.status=format!("Added {added} tracks; {} duplicates; {} total; {} warnings ({ms:.0} ms)",found-added,self.lib.tracks.len(),self.import_warnings.len());
                    self.error=!self.import_warnings.is_empty()||found==0;
                    if found==0&&self.import_warnings.is_empty(){self.status="No supported audio found.".into();}
                    if let Some(db)=&mut self.db{
                        if let Err(e)=db.save(&self.lib.tracks){self.error=true;self.status=format!("{}; database save failed: {e}",self.status);self.diag.detail("library_database_error",&e);}
                    }else{self.error=true;self.status.push_str("; library is session-only (database unavailable)");}
                    self.diag.track_count=self.lib.tracks.len();self.diag.event("import_index_ms",Some(ms));self.diag.event("import_added_tracks",Some(added as f64));self.diag.event("import_warning_count",Some(self.import_warnings.len() as f64));self.pending=None;
                }
                Err(mpsc::TryRecvError::Disconnected)=>{self.status="Index worker stopped unexpectedly".into();self.error=true;self.diag.event("import_worker_disconnected",None);self.pending=None;}
                Err(mpsc::TryRecvError::Empty)=>{}
            }
        }
        let dropped=ctx.input(|i|i.raw.dropped_files.clone());
        if !dropped.is_empty(){
            let paths=dropped.into_iter().filter_map(|f|f.path).collect();
            self.load(ctx,paths);
        }
        if self.bench.is_none()&&!self.player.opening()&&self.player.finished() {
            self.player.clear_track();
            let mut q=self.q.clone();if let Some(i)=q.advance(){if !self.play(i,q){self.player.stop();}}else{self.status="Queue complete".into();}
        }
        egui::TopBottomPanel::top("header").show(ctx,|ui|{
            ui.add_space(8.0);ui.heading(RichText::new("Relay Music").size(26.0));ui.label("Native Rust • Alpha 1.4");
            ui.horizontal(|ui|{
                let ready=self.pending.is_none()&&self.bench.is_none();
                if ui.add_enabled(ready,egui::Button::new("Add folder")).clicked(){self.pick_folder(ctx);}
                if ui.add_enabled(ready,egui::Button::new("Add files")).clicked(){self.pick_files(ctx);}
                if ui.add_enabled(self.bench.is_none(),egui::Button::new("Export diagnostics")).clicked(){
                    if let Some(path)=rfd::FileDialog::new().set_title("Save local diagnostic report").add_filter("JSON",&["json"]).set_file_name("relay-alpha-1.4-diagnostics.json").save_file(){
                        match self.diag.export(&path){Ok(())=>{self.status="Diagnostic report saved.".into();self.error=false;},Err(e)=>{self.status=e;self.error=true;}}
                    }
                }
            });
            ui.horizontal(|ui|{
                if self.bench.is_some(){if ui.button("Cancel benchmark").clicked(){self.end_benchmark(false);}}
                else if ui.add_enabled(self.pending.is_none()&&!self.player.opening()&&!self.player.seeking()&&!self.player.playing()&&!self.player.paused(),egui::Button::new("Run 3 min 20 s muted benchmark")).clicked(){
                    self.artwork=None;self.artwork_generation=self.artwork_generation.wrapping_add(1);
                    match benchmark::Benchmark::new(&mut self.player,&mut self.diag,false){Ok(b)=>{self.bench=Some(b);self.error=false;},Err(e)=>{self.status=e;self.error=true;}}
                }
                if self.bench.is_none()&&ui.add_enabled(self.pending.is_none()&&!self.player.opening()&&!self.player.seeking()&&!self.player.playing()&&!self.player.paused(),egui::Button::new("Stress: 100 switches + 20 seeks")).clicked(){
                    self.artwork=None;self.artwork_generation=self.artwork_generation.wrapping_add(1);
                    match benchmark::Benchmark::new(&mut self.player,&mut self.diag,true){Ok(b)=>{self.bench=Some(b);self.error=false;},Err(e)=>{self.status=e;self.error=true;}}
                }
                if let Some(b)=&self.bench{ui.label(b.progress());}else{ui.checkbox(&mut self.halo,"Show halo");}
            });
            ui.horizontal(|ui|{
                let response=ui.add(egui::TextEdit::singleline(&mut self.input).hint_text("Or paste a folder, audio file, or manifest path").desired_width((ui.available_width()-110.0).max(100.0)));
                let enter=response.lost_focus()&&ui.input(|i|i.key_pressed(egui::Key::Enter));
                if ui.add_enabled(self.pending.is_none()&&self.bench.is_none(),egui::Button::new("Open path")).clicked() || (enter&&self.pending.is_none()&&self.bench.is_none()){
                    let path=self.input.trim().trim_matches('"').to_string();
                    if path.is_empty(){self.pick_folder(ctx);}else{self.load(ctx,vec![PathBuf::from(path)]);}
                }
            });
            if self.error{ui.colored_label(Color32::from_rgb(255,170,130),&self.status);}else{ui.label(&self.status);}
            if self.pending.is_some(){ui.spinner();}
            if !self.import_warnings.is_empty(){ui.collapsing("Import details",|ui|{egui::ScrollArea::vertical().max_height(125.0).show(ui,|ui|{for w in &self.import_warnings{ui.small(w);}});});}
            ui.small(self.diag.display());
            if let Some(e)=&self.diag.log_error{ui.small(format!("Automatic event logging unavailable: {e}"));}
            ui.add_space(6.0);
        });
        egui::TopBottomPanel::bottom("transport").show(ctx,|ui|{
            if self.bench.is_some(){ui.label("Benchmark active — transport and volume locked; output muted.");return}
            ui.add_space(6.0);
            ui.horizontal(|ui|{
                if ui.button("Previous").clicked(){let mut q=self.q.clone();if let Some(i)=q.previous(){self.play(i,q);}}
                if ui.button(if self.player.playing(){"Pause"}else{"Play"}).clicked(){
                    if !self.player.toggle(){if let Some(i)=self.selected.or_else(||self.results.first().copied()){let mut q=Queue::default();q.replace(self.results.clone(),i);self.play(i,q);}}
                }
                if ui.button("Next").clicked(){let mut q=self.q.clone();if let Some(i)=q.advance(){self.play(i,q);}}
                if ui.button("Stop").clicked(){self.player.stop();self.pending_play=None;self.seek_drag=None;self.status="Stopped".into();self.artwork=None;self.artwork_generation=self.artwork_generation.wrapping_add(1);self.diag.event("playback_stopped",None);}
                let mut vol=self.player.volume;
                if ui.add(egui::Slider::new(&mut vol,0.0..=1.0).text("Volume")).changed(){self.player.set_volume(vol);}
            });
            let pos=self.player.position();let duration=self.player.duration;
            if duration>0.0 {
                let mut value=self.seek_drag.unwrap_or(pos.min(duration)).clamp(0.0,duration);
                let response=ui.add(egui::Slider::new(&mut value,0.0..=duration).text("Seconds"));
                if response.dragged(){self.seek_drag=Some(value);}
                if response.drag_stopped() || (response.changed()&&!response.dragged()){
                    self.seek_drag=None;
                    if let Err(e)=self.player.seek(value){self.diag.detail("seek_error",&e);self.status=e;self.error=true;}
                }
            } else {ui.label(format!("{pos:.0} s"));}
            ui.add_space(6.0);
        });
        egui::SidePanel::right("now").default_width(300.0).resizable(true).show(ctx,|ui|{
            ui.heading("Now playing");
            let size=ui.available_width().min(320.0).max(100.0);
            let (rect,_)=ui.allocate_exact_size(Vec2::splat(size),egui::Sense::hover());
            let p=ui.painter_at(rect);
            let center=rect.center();let radius=size*0.29;
            if let Some(cover)=&self.artwork{
                let r=egui::Rect::from_center_size(center,Vec2::splat(radius*1.38));
                p.image(cover.id(),r,egui::Rect::from_min_max(egui::pos2(0.0,0.0),egui::pos2(1.0,1.0)),Color32::WHITE);
            }
            let show_halo=self.bench.as_ref().map(|b|b.halo()).unwrap_or(self.halo);
            if show_halo {
                let level=if self.player.playing(){self.player.level()}else{0.0};
                for i in (1..7).rev(){let a=20+i*4; p.circle_stroke(center,radius+level*size*0.14,Stroke::new(i as f32*3.0,Color32::from_rgba_unmultiplied(138,120,255,a)));}
                p.circle_stroke(center,radius+level*size*0.14,Stroke::new(3.0_f32,Color32::from_rgb(204,192,255)));
                ui.label("Audio-level halo • timing not calibrated");
            }
            if self.bench.is_some(){ui.label("Generated test signal (muted)");}else if let Some(t)=self.selected.and_then(|i|self.lib.tracks.get(i)){ui.heading(&t.title);ui.label(&t.artist);ui.label(&t.album);}
        });
        egui::CentralPanel::default().show(ctx,|ui|{
            ui.heading("Library");
            if ui.add(egui::TextEdit::singleline(&mut self.query).hint_text("Search tracks").desired_width(f32::INFINITY)).changed(){let start=Instant::now();self.results=self.lib.search(&self.query);self.diag.event("search_ms",Some(start.elapsed().as_secs_f64()*1000.0));}
            ui.small(format!("{} results",self.results.len()));
            let mut choose=None;
            egui::ScrollArea::vertical().show_rows(ui,36.0,self.results.len(),|ui,range|{
                for row in range {let i=self.results[row];let t=&self.lib.tracks[i];let label=if t.artist.is_empty(){t.title.clone()}else{format!("{}  •  {}",t.title,t.artist)};if ui.selectable_label(self.selected==Some(i),label).clicked(){choose=Some(i);}}
            });
            if let Some(i)=choose{let mut q=Queue::default();q.replace(self.results.clone(),i);self.play(i,q);}
        });
        self.diag.first_frame();
        let state=if let Some(b)=&self.bench{b.state()}else if self.player.opening()||self.player.seeking(){"opening"}else if self.pending.is_some(){"importing"}else if self.player.playing(){if self.halo{"playback_with_halo"}else{"playback_no_halo"}}else if self.player.paused(){"paused"}else{"idle"};
        self.diag.sample(state);self.diag.frame(frame_start,state);
        ctx.request_repaint_after(match state{"playback_with_halo"|"benchmark_halo"=>Duration::from_millis(16),"playback_no_halo"|"benchmark_playback"=>Duration::from_millis(250),"benchmark_switch"|"benchmark_seek"|"opening"=>Duration::from_millis(50),"benchmark_idle"|"benchmark_paused"|"importing"=>Duration::from_secs(1),_=>Duration::from_secs(5)});
    }
}
fn main()->eframe::Result<()>{
    let start=Instant::now();
    let glow=!std::env::args_os().any(|a|a=="--renderer=wgpu");let renderer_name=if glow{"glow"}else{"wgpu"};
    let options=eframe::NativeOptions{renderer:if glow{eframe::Renderer::Glow}else{eframe::Renderer::Wgpu},viewport:egui::ViewportBuilder::default().with_drag_and_drop(true).with_inner_size([1100.0,720.0]).with_min_inner_size([760.0,480.0]),..Default::default()};
    eframe::run_native("Relay Music — Native Alpha 1.4",options,Box::new(move |cc|Ok(Box::new(App::new(cc,start,renderer_name)))))
}
#[cfg(test)]
mod import_tests {
    use super::*;
    #[test]
    fn file_and_manifest_are_distinct_inputs() {
        let dir=std::env::temp_dir().join(format!("relay-alpha-import-{}-{}",std::process::id(),std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap().as_nanos()));
        std::fs::create_dir(&dir).unwrap();
        let audio=dir.join("fixture.wav");
        std::fs::write(&audio,b"fixture only").unwrap();
        let manifest=dir.join("manifest.json");
        std::fs::write(&manifest,serde_json::to_vec(&serde_json::json!({"schema":"relay-v5-readonly-1","tracks":[{"id":"original-id","title":"Original","artist":"Creator","path":audio}]})).unwrap()).unwrap();
        let lib=import_paths(&[manifest,audio.clone(),dir.join("bad.mp3")]);
        assert_eq!(lib.tracks.len(),1);
        assert_eq!(lib.tracks[0].id,"original-id");
        assert_eq!(lib.warnings.len(),1);
        assert_eq!(std::fs::read(audio).unwrap(),b"fixture only");
        std::fs::remove_dir_all(dir).unwrap();
    }
}

