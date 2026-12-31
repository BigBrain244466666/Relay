#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]
mod audio;
mod streaming;
mod diagnostics;
mod metadata;
mod benchmark;
mod persistence;
mod session;
mod resources;
mod legacy_ui;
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
#[derive(Clone,Copy,PartialEq,Eq)]
enum View { Library, Favorites, Playlist(usize), Queue, Settings, NowPlaying }
struct App {
    lib: Library, results:Vec<usize>, q:Queue, query:String, input:String,
    pending:Option<mpsc::Receiver<(Library,f64)>>, status:String, error:bool, import_warnings:Vec<String>,
    player:audio::Player, pending_play:Option<(usize,Queue,Instant)>, db:Option<persistence::Store>, selected:Option<usize>, artwork:Option<egui::TextureHandle>,
    diag:diagnostics::Diagnostics,
    artwork_tx:mpsc::Sender<(u64,PathBuf)>,artwork_rx:mpsc::Receiver<(u64,Option<egui::ColorImage>)>,artwork_generation:u64,
    halo:bool,bench:Option<benchmark::Benchmark>,seek_drag:Option<f32>,last_starvation:u64,
    thumb_tx:mpsc::SyncSender<(usize,PathBuf)>,thumb_rx:mpsc::Receiver<(usize,Option<egui::ColorImage>)>,thumb_pending:std::collections::HashSet<usize>,thumbs:std::collections::HashMap<usize,Option<egui::TextureHandle>>,thumb_order:std::collections::VecDeque<usize>,
    session:session::Session, view:View, new_playlist:String, accent:Color32, dirty:Option<Instant>,session_writable:bool,
}
impl App {
    fn new(cc:&eframe::CreationContext<'_>,start:Instant,renderer:&'static str)->Self {
        let (artwork_tx,requests)=mpsc::channel::<(u64,PathBuf)>();let (responses,artwork_rx)=mpsc::channel();
        let ctx=cc.egui_ctx.clone();
        std::thread::spawn(move||{while let Ok(mut req)=requests.recv(){while let Ok(new)=requests.try_recv(){req=new;}let result=metadata::cover(&req.1);if responses.send((req.0,result)).is_err(){break}ctx.request_repaint();}});
        let (thumb_tx,thumb_requests)=mpsc::sync_channel::<(usize,PathBuf)>(16);
        let (thumb_responses,thumb_rx)=mpsc::channel();let thumb_ctx=cc.egui_ctx.clone();
        std::thread::spawn(move||{while let Ok((i,path))=thumb_requests.recv(){
            let result=metadata::cover(&path).map(|img|{
                let mut bytes=Vec::with_capacity(64*64*4);
                let side=img.size[0].min(img.size[1]);let ox=(img.size[0]-side)/2;let oy=(img.size[1]-side)/2;
                for y in 0..64{for x in 0..64{let px=img.pixels[(oy+y*side/64)*img.size[0]+ox+x*side/64];bytes.extend_from_slice(&px.to_array());}}
                egui::ColorImage::from_rgba_unmultiplied([64,64],&bytes)
            });
            if thumb_responses.send((i,result)).is_err(){break;}thumb_ctx.request_repaint();
        }});
        let mut diag=diagnostics::Diagnostics::new(start,renderer);
        let (db,lib,status,error)=match persistence::Store::open(){
            Ok(db)=>match db.load(){Ok(lib)=>(Some(db),lib,"Library restored. Add files or folders.".into(),false),Err(e)=>(None,Library::default(),format!("Library restore failed: {e}"),true)},
            Err(e)=>(None,Library::default(),format!("Library persistence unavailable: {e}"),true)
        };
        diag.track_count=lib.tracks.len();if error{diag.detail("library_database_error",&status);}
        let (session,session_writable)=match db.as_ref().map(|d|d.load_session()){
            Some(Ok(s))=>(s,true),Some(Err(e))=>{diag.detail("session_restore_error",&e);(Default::default(),false)},None=>(Default::default(),false)
        };
        let q=session.restore_queue(&lib);let selected=q.current();
        let mut player=audio::Player::new(cc.egui_ctx.clone());player.set_volume(session.volume);
        let results=lib.search("");let halo=session.halo;
        let mut app=Self{lib,results,q,query:String::new(),input:String::new(),pending:None,status,error,import_warnings:vec![],player,pending_play:None,db,selected,artwork:None,diag,artwork_tx,artwork_rx,artwork_generation:0,halo,bench:None,seek_drag:None,last_starvation:0,thumb_tx,thumb_rx,thumb_pending:Default::default(),thumbs:Default::default(),thumb_order:Default::default(),session,view:View::Library,new_playlist:String::new(),accent:legacy_ui::ACCENT,dirty:None,session_writable};
        if !session_writable{app.status.push_str(" | Session settings unavailable; changes are temporary.");}
        if let Some(i)=selected{let _=app.artwork_tx.send((0,app.lib.tracks[i].path.clone()));}
        app.apply_theme(&cc.egui_ctx);app
    }
    fn apply_theme(&self,ctx:&egui::Context){
        legacy_ui::style(ctx,self.session.light,if self.session.adaptive{self.accent}else{legacy_ui::ACCENT});
    }
    fn mark(&mut self){self.dirty=Some(Instant::now());}
    fn save_session(&mut self){
        self.dirty=None;if !self.session_writable{return}
        self.session.remember_queue(&self.q,&self.lib);self.session.halo=self.halo;
        if let Some(db)=&mut self.db{if let Err(e)=db.save_session(&self.session){self.status=format!("Settings not saved: {e}");self.error=true;self.diag.detail("session_save_error",&e);}}
    }
    fn refresh_results(&mut self){
        let all=self.lib.search(&self.query);let allowed:std::collections::HashSet<_>=if matches!(self.view,View::Playlist(_)|View::Queue){all.iter().copied().collect()}else{Default::default()};
        self.results=match self.view{
            View::Library=>all,
            View::Favorites=>all.into_iter().filter(|&i|self.session.favorites.contains(&self.lib.tracks[i].path)).collect(),
            View::Playlist(p)=>{let map:std::collections::HashMap<_,_>=self.lib.tracks.iter().enumerate().map(|(i,t)|(&t.path,i)).collect();
                self.session.playlists.get(p).map(|p|p.tracks.iter().filter_map(|path|map.get(path).copied()).filter(|i|allowed.contains(i)).collect()).unwrap_or_default()},
            View::Queue=>self.q.items().iter().copied().filter(|i|allowed.contains(i)).collect(),View::Settings|View::NowPlaying=>vec![],
        };
    }
    fn go(&mut self,view:View){self.view=view;self.query.clear();self.refresh_results();}
    fn toggle_favorite(&mut self,i:usize){
        let path=self.lib.tracks[i].path.clone();if !self.session.favorites.remove(&path){self.session.favorites.insert(path);}
        self.mark();self.refresh_results();
    }
    fn prefetch_next(&self){
        let next=if self.session.repeat==1{self.q.current()}else{self.q.upcoming().first().copied().or_else(||if self.session.repeat==2{self.q.items().first().copied()}else{None})};
        if let Some(i)=next{if let Some(t)=self.lib.tracks.get(i){self.player.prefetch(&t.path);}}
    }
    fn next_track(&mut self,automatic:bool){
        let mut q=self.q.clone();
        let next=if automatic&&self.session.repeat==1{q.current()}else{
            q.advance().or_else(||if self.session.repeat==2{let items=q.items().to_vec();items.first().copied().and_then(|i|q.replace(items,i))}else{None})
        };
        if let Some(i)=next{self.play(i,q);}else if automatic{self.status="Queue complete".into();}
    }
    fn choose(&mut self,i:usize){
        let mut items=if self.view==View::Queue{self.q.items().to_vec()}else{self.results.clone()};
        if !items.contains(&i){items.insert(0,i);}
        if self.session.shuffle&&self.view!=View::Queue{items=session::shuffled(items,i);}
        let mut q=Queue::default();q.replace(items,i);self.play(i,q);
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
                if stats.probe_ms>0.0{self.diag.event("decoder_probe_ms",Some(stats.probe_ms));self.diag.event("decoder_pcm_start_ms",Some(stats.pcm_start_ms));}
                self.diag.event("audio_streamed",Some(if stats.streamed{1.0}else{0.0}));
                self.diag.event("audio_prefetch_hit",Some(if stats.prefetched{1.0}else{0.0}));
                self.prefetch_next();self.dirty=Some(Instant::now());
                self.artwork=None;self.artwork_generation=self.artwork_generation.wrapping_add(1);
                let _=self.artwork_tx.send((self.artwork_generation,t.path.clone()));if self.view==View::Queue{self.refresh_results();}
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
        while let Ok((generation,result))=self.artwork_rx.try_recv(){if generation==self.artwork_generation{
            self.accent=result.as_ref().map(cover_accent).unwrap_or(legacy_ui::ACCENT);
            self.artwork=result.map(|img|ctx.load_texture("current-cover",img,egui::TextureOptions::LINEAR));self.apply_theme(ctx);
        }}
        while let Ok((i,img))=self.thumb_rx.try_recv(){
            self.thumb_pending.remove(&i);
            self.thumbs.insert(i,img.map(|img|ctx.load_texture(format!("thumb-{i}"),img,egui::TextureOptions::LINEAR)));
            self.thumb_order.push_back(i);
            while self.thumb_order.len()>96{if let Some(old)=self.thumb_order.pop_front(){self.thumbs.remove(&old);}}
        }
        if self.dirty.map(|t|t.elapsed()>Duration::from_millis(400)).unwrap_or(false){self.save_session();}
        if let Some(ms)=self.player.take_first_pull_ms(){self.diag.event("first_pcm_pull_ms",Some(ms));if self.bench.as_ref().map(|b|b.state()=="benchmark_switch").unwrap_or(false){self.diag.event("benchmark_switch_first_pcm_pull_ms",Some(ms));}}
        if let Some(b)=&mut self.bench{
            match b.tick(&mut self.player,&mut self.diag){Ok(true)=>self.end_benchmark(true),Ok(false)=>{},Err(e)=>{self.diag.detail("benchmark_failure",&e);self.end_benchmark(false);self.error=true;self.status=format!("{e} — {}",self.status);}}
        }
        if let Some(rx)=&self.pending {
            match rx.try_recv() {
                Ok((mut lib,ms))=>{
                    let found=lib.tracks.len();self.import_warnings=std::mem::take(&mut lib.warnings);
                    let added=self.lib.merge(lib);self.refresh_results();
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
            self.next_track(true);
        }
        self.render(ctx);
        self.diag.first_frame();
        let state=if let Some(b)=&self.bench{b.state()}else if self.player.opening()||self.player.seeking(){"opening"}else if self.pending.is_some(){"importing"}else if self.player.playing(){if self.halo{"playback_with_halo"}else{"playback_no_halo"}}else if self.player.paused(){"paused"}else{"idle"};
        self.diag.sample(state);self.diag.frame(frame_start,state);
        ctx.request_repaint_after(match state{"playback_with_halo"|"benchmark_halo"=>Duration::from_millis(16),"playback_no_halo"|"benchmark_playback"=>Duration::from_millis(250),"benchmark_switch"|"benchmark_seek"|"opening"=>Duration::from_millis(50),"benchmark_idle"|"benchmark_paused"|"importing"=>Duration::from_secs(1),_=>Duration::from_secs(5)});
    }
}
fn cover_accent(img:&egui::ColorImage)->Color32{
    let mut sum=[0u64;3];let mut n=0u64;
    for p in img.pixels.iter().step_by(23){let hi=p.r().max(p.g()).max(p.b());let lo=p.r().min(p.g()).min(p.b());
        if p.a()>128&&hi>55&&hi-lo>25{sum[0]+=p.r() as u64;sum[1]+=p.g() as u64;sum[2]+=p.b() as u64;n+=1;}}
    if n==0{return legacy_ui::ACCENT}
    Color32::from_rgb((sum[0]/n) as u8,(sum[1]/n) as u8,(sum[2]/n) as u8)
}
fn clock(sec:f32)->String{let s=sec.max(0.0) as u64; if s>=3600{format!("{}:{:02}:{:02}",s/3600,(s/60)%60,s%60)}else{format!("{}:{:02}",s/60,s%60)}}
impl App{
    fn render(&mut self,ctx:&egui::Context){
        let width=ctx.screen_rect().width();
        let accent=if self.session.adaptive{self.accent}else{legacy_ui::ACCENT};
        egui::TopBottomPanel::top("header").frame(egui::Frame::new().inner_margin(egui::Margin::same(12)).fill(ctx.style().visuals.panel_fill)).show(ctx,|ui|{
            legacy_ui::glass(ui,self.session.light,accent,18);ui.add_space(7.0);
            ui.horizontal_wrapped(|ui|{
                if ui.button(if self.session.left{"Hide menu"}else{"Menu"}).clicked(){self.session.left=!self.session.left;self.mark();}
                legacy_ui::brand(ui,accent);
                if ui.button("Local music").clicked(){self.go(View::Library);}
                if ui.button("Settings").clicked(){self.go(View::Settings);}
                if ui.button(if self.session.right{"Hide preview"}else{"Show preview"}).clicked(){self.session.right=!self.session.right;self.mark();}
                let enabled=self.pending.is_none()&&self.bench.is_none();
                if ui.add_enabled(enabled,egui::Button::new("+ Files")).clicked(){self.pick_files(ctx);}
                if ui.add_enabled(enabled,egui::Button::new("+ Folder")).clicked(){self.pick_folder(ctx);}
            });
            if self.error{ui.colored_label(Color32::from_rgb(230,110,85),&self.status);}else{ui.label(RichText::new(&self.status).small().weak());}
            if self.pending.is_some(){ui.spinner();}
            if let Some(b)=&self.bench{ui.label(b.progress());if ui.button("Cancel benchmark").clicked(){self.end_benchmark(false);}}
            ui.add_space(5.0);
        });
        // Bottom before side panels so the transport always spans the window.
        egui::TopBottomPanel::bottom("transport").frame(egui::Frame::new().inner_margin(egui::Margin::same(12)).fill(ctx.style().visuals.panel_fill)).show(ctx,|ui|{
            legacy_ui::glass(ui,self.session.light,accent,22);
            if self.bench.is_some(){ui.label("Muted benchmark running. Transport locked.");return}
            ui.add_space(6.0);
            ui.horizontal_wrapped(|ui|{
                let label=self.selected.and_then(|i|self.lib.tracks.get(i)).map(|t|t.title.clone()).unwrap_or_else(||"Nothing playing".into());
                let (cover_rect,cover_res)=ui.allocate_exact_size(Vec2::splat(52.0),egui::Sense::click());
                if let Some(art)=&self.artwork{legacy_ui::art(ui.painter(),art,cover_rect);}else{legacy_ui::disc(ui.painter(),cover_rect,accent);}
                if cover_res.clicked(){self.go(View::NowPlaying);}
                ui.vertical(|ui|{
                    ui.add_sized([if width>1000.0{172.0}else{120.0},22.0],egui::Label::new(RichText::new(label).size(14.0).strong()).truncate());
                    let artist=self.selected.and_then(|i|self.lib.tracks.get(i)).map(|t|t.artist.as_str()).unwrap_or("Choose a song to start");
                    ui.add_sized([if width>1000.0{172.0}else{120.0},18.0],egui::Label::new(RichText::new(artist).size(12.0).weak()).truncate());
                });
                if legacy_ui::transport(ui,"Shuffle",accent,self.session.shuffle,"Shuffle up next"){self.session.shuffle=!self.session.shuffle;self.mark();}
                if legacy_ui::transport(ui,"prev",accent,false,"Previous track"){let mut q=self.q.clone();if let Some(i)=q.previous(){self.play(i,q);}}
                if legacy_ui::transport(ui,if self.player.playing(){"pause"}else{"play"},accent,false,"Play or pause"){
                    if !self.player.toggle(){if let Some(i)=self.q.current(){self.play(i,self.q.clone());}else if let Some(i)=self.results.first().copied().or_else(||(!self.lib.tracks.is_empty()).then_some(0)){self.choose(i);}}
                }
                if legacy_ui::transport(ui,"next",accent,false,"Next track"){self.next_track(false);}
                if legacy_ui::transport(ui,"stop",accent,false,"Stop playing"){self.player.stop();self.pending_play=None;self.seek_drag=None;self.status="Stopped".into();self.diag.event("playback_stopped",None);}
                if legacy_ui::transport(ui,match self.session.repeat{1=>"Repeat 1",2=>"Repeat all",_=>"Repeat"},accent,self.session.repeat!=0,"Repeat mode"){self.session.repeat=(self.session.repeat+1)%3;self.mark();self.prefetch_next();}
                if ui.button("-30s").clicked(){let p=(self.player.position()-30.0).max(0.0);if let Err(e)=self.player.seek(p){self.status=e;self.error=true;}}
                if ui.button("+30s").clicked(){let p=self.player.position()+30.0;if let Err(e)=self.player.seek(p){self.status=e;self.error=true;}}
                if ui.button("Up next").clicked(){self.go(View::Queue);}
                let mut vol=self.player.volume;
                if ui.add(egui::Slider::new(&mut vol,0.0..=1.0).text("Volume").fixed_decimals(2)).changed(){self.player.set_volume(vol);self.session.volume=vol;self.mark();}
            });
            let pos=self.player.position();let duration=self.player.duration;
            ui.horizontal(|ui|{
                ui.label(clock(pos));
                if duration>0.0{
                    let mut value=self.seek_drag.unwrap_or(pos.min(duration)).clamp(0.0,duration);
                    let response=ui.add_sized([ (ui.available_width()-70.0).max(80.0),22.0],egui::Slider::new(&mut value,0.0..=duration).show_value(false));
                    if response.dragged(){self.seek_drag=Some(value);}
                    if response.drag_stopped()||(response.changed()&&!response.dragged()){
                        self.seek_drag=None;if let Err(e)=self.player.seek(value){self.status=e;self.error=true;}
                    }
                    ui.label(clock(duration));
                }else{ui.label("Duration unavailable");}
            });
            ui.add_space(6.0);
        });
        if self.view!=View::NowPlaying&&self.session.left&&width>=legacy_ui::NAV_BREAKPOINT{
            egui::SidePanel::left("nav").frame(egui::Frame::new().inner_margin(egui::Margin::same(12)).fill(ctx.style().visuals.panel_fill)).default_width(legacy_ui::NAV_WIDTH).width_range(150.0..=240.0).resizable(true).show(ctx,|ui|{
                legacy_ui::glass(ui,self.session.light,accent,22);ui.add_space(12.0);ui.label(RichText::new("LIBRARY").size(10.0).weak().strong());ui.add_space(5.0);
                for (v,label) in [(View::Library,"Local music"),(View::Queue,"Up next"),(View::Favorites,"Favourites"),(View::Settings,"Settings")]{
                    if legacy_ui::nav(ui,label,self.view==v,accent){self.go(v);}
                }
                ui.separator();ui.label(RichText::new("Playlists").strong());
                egui::ScrollArea::vertical().max_height(260.0).show(ui,|ui|{
                    let mut choose=None;
                    for (i,p) in self.session.playlists.iter().enumerate(){if ui.selectable_label(self.view==View::Playlist(i),format!("{}  ({})",p.name,p.tracks.len())).clicked(){choose=Some(i);}}
                    if let Some(i)=choose{self.go(View::Playlist(i));}
                });
                ui.add(egui::TextEdit::singleline(&mut self.new_playlist).hint_text("Playlist name").desired_width(145.0));
                if ui.button("+ New playlist").clicked(){match self.session.new_playlist(&self.new_playlist){Ok(i)=>{self.new_playlist.clear();self.mark();self.go(View::Playlist(i));},Err(e)=>{self.status=e;self.error=true;}}}
                ui.separator();ui.small(format!("{} local tracks",self.lib.tracks.len()));
                ui.small("Native alpha 2.1");
            });
        }
        if self.view!=View::NowPlaying&&((self.session.right&&width>=980.0)||(self.bench.is_some()&&width>=legacy_ui::NAV_BREAKPOINT)){
            egui::SidePanel::right("now").frame(egui::Frame::new().inner_margin(egui::Margin::same(12)).fill(ctx.style().visuals.panel_fill)).default_width(280.0).width_range(200.0..=340.0).resizable(true).show(ctx,|ui|{
                legacy_ui::glass(ui,self.session.light,accent,22);ui.add_space(12.0);ui.heading("Now playing");
                let size=ui.available_width().min(300.0).max(100.0);
                let (rect,_)=ui.allocate_exact_size(Vec2::splat(size),egui::Sense::hover());let p=ui.painter_at(rect);
                let center=rect.center();let radius=size*0.35;let accent=if self.session.adaptive{self.accent}else{legacy_ui::ACCENT};
                p.rect_filled(rect,12_u8,ui.visuals().faint_bg_color);
                if let Some(cover)=&self.artwork{let r=egui::Rect::from_center_size(center,Vec2::splat(radius*1.75));legacy_ui::art(&p,cover,r);}
                else{p.circle_filled(center,radius*0.57,accent.gamma_multiply(0.65));p.circle_stroke(center,radius*0.85,Stroke::new(1.0_f32,accent));}
                if self.bench.as_ref().map(|b|b.halo()).unwrap_or(self.halo){
                    let level=if self.player.playing(){self.player.level()}else{0.0};
                    for i in (1..=5).rev(){p.circle_stroke(center,radius+level*size*0.10,Stroke::new(i as f32*2.5,accent.gamma_multiply(0.12)));}
                    p.circle_stroke(center,radius+level*size*0.10,Stroke::new(2.0_f32,accent));
                }
                if self.bench.is_some(){ui.label("Generated test signal (muted)");}
                else if let Some(i)=self.selected{
                    if let Some(t)=self.lib.tracks.get(i){ui.heading(&t.title);ui.label(&t.artist);ui.small(&t.album);}
                    if ui.button(if self.session.favorites.contains(&self.lib.tracks[i].path){"Remove favorite"}else{"Add favorite"}).clicked(){self.toggle_favorite(i);}
                }
                ui.separator();ui.heading("Up next");
                egui::ScrollArea::vertical().max_height(160.0).show(ui,|ui|{
                    for &i in self.q.upcoming().iter().take(6){if let Some(t)=self.lib.tracks.get(i){ui.add(egui::Label::new(&t.title).truncate());}}
                });
                if ui.button("Open queue").clicked(){self.go(View::Queue);}
            });
        }
        egui::CentralPanel::default().frame(egui::Frame::new().inner_margin(egui::Margin::same(16)).fill(ctx.style().visuals.panel_fill)).show(ctx,|ui|{
            legacy_ui::glass(ui,self.session.light,accent,0);ui.add_space(12.0);
            if self.view==View::NowPlaying{self.now_playing_view(ui,accent);return}
            if width<legacy_ui::NAV_BREAKPOINT||!self.session.left{ui.horizontal_wrapped(|ui|{
                for (v,label) in [(View::Library,"Library"),(View::Favorites,"Favorites"),(View::Queue,"Queue"),(View::Settings,"Settings")]{if ui.selectable_label(self.view==v,label).clicked(){self.go(v);}}
                egui::ComboBox::from_id_salt("compact_playlists").selected_text("Playlists").show_ui(ui,|ui|{let mut pick=None;for (i,p) in self.session.playlists.iter().enumerate(){if ui.selectable_label(self.view==View::Playlist(i),&p.name).clicked(){pick=Some(i);}}if let Some(i)=pick{self.go(View::Playlist(i));}});
            });}
            if self.view==View::Settings {self.settings_ui(ui,ctx);return}
            let title=match self.view{View::Library=>"Local music".into(),View::Favorites=>"Favourites".into(),View::Queue=>"Up next".into(),View::Playlist(i)=>self.session.playlists.get(i).map(|p|p.name.clone()).unwrap_or_else(||"Playlist".into()),View::Settings|View::NowPlaying=>String::new()};
            ui.heading(RichText::new(title).size(22.0).strong());
            ui.horizontal_wrapped(|ui|{
                ui.label(format!("{} tracks",self.results.len()));
                if let Some(i)=self.results.first().copied(){if ui.add_enabled(self.bench.is_none(),egui::Button::new("Play all")).clicked(){self.choose(i);}}
                if let View::Playlist(i)=self.view{if ui.button("Delete playlist").clicked(){self.session.playlists.remove(i);self.mark();self.go(View::Library);}}
            });
            if ui.add(egui::TextEdit::singleline(&mut self.query).hint_text("Search music").desired_width(f32::INFINITY)).changed(){let start=Instant::now();self.refresh_results();self.diag.event("search_ms",Some(start.elapsed().as_secs_f64()*1000.0));}
            ui.separator();
            if self.results.is_empty(){ui.add_space(20.0);ui.label("No matching tracks. Add files or a folder to get started.");}
            let mut action=None;
            egui::ScrollArea::vertical().show_rows(ui,legacy_ui::ROW_HEIGHT,self.results.len(),|ui,range|{
                for row in range{let i=self.results[row];let t=&self.lib.tracks[i];let favorite=self.session.favorites.contains(&t.path);
                    ui.allocate_ui_with_layout(Vec2::new(ui.available_width(),legacy_ui::ROW_HEIGHT),egui::Layout::left_to_right(egui::Align::Center),|ui|{
                        let row_rect=ui.max_rect().shrink(2.0);
                        if self.selected==Some(i){ui.painter().rect_filled(row_rect,16,legacy_ui::mix(ui.visuals().panel_fill,accent,0.12));}
                        let (r,cover)=ui.allocate_exact_size(Vec2::splat(legacy_ui::COVER),egui::Sense::click());
                        if !self.thumbs.contains_key(&i)&&!self.thumb_pending.contains(&i)&&self.bench.is_none(){
                            if self.thumb_tx.try_send((i,t.path.clone())).is_ok(){self.thumb_pending.insert(i);}
                        }
                        let texture=if self.selected==Some(i){self.artwork.as_ref().or_else(||self.thumbs.get(&i).and_then(Option::as_ref))}else{self.thumbs.get(&i).and_then(Option::as_ref)};
                        if let Some(art)=texture{legacy_ui::art(ui.painter(),art,r);}else{legacy_ui::disc(ui.painter(),r,accent);}
                        if cover.clicked(){action=Some((i,0,0));}
                        let avail=(ui.available_width()-178.0).max(60.0);
                        ui.allocate_ui_with_layout(Vec2::new(avail,52.0),egui::Layout::top_down(egui::Align::Min),|ui|{
                            if ui.add(egui::Label::new(RichText::new(&t.title).size(14.0).strong()).truncate().sense(egui::Sense::click())).clicked(){action=Some((i,0,0));}
                            ui.add(egui::Label::new(RichText::new(&t.artist).size(12.0).weak()).truncate());
                            if !t.album.is_empty(){ui.add(egui::Label::new(RichText::new(&t.album).size(11.0).weak()).truncate());}
                        });
                        if legacy_ui::transport(ui,"play",accent,false,"Play track"){action=Some((i,0,0));}
                        if ui.button(if favorite{"Saved"}else{"Favourite"}).clicked(){action=Some((i,1,0));}
                        ui.menu_button("More",|ui|{
                            if ui.button("Add to queue").clicked(){action=Some((i,2,0));ui.close_menu();}
                            for (n,p) in self.session.playlists.iter().enumerate(){if ui.button(format!("Add to {}",p.name)).clicked(){action=Some((i,3,n));ui.close_menu();}}
                            if matches!(self.view,View::Playlist(_)){if ui.button("Remove from playlist").clicked(){action=Some((i,4,0));ui.close_menu();}}
                            if self.view==View::Queue{
                                for (label,kind) in [("Move up",5),("Move down",6),("Remove from queue",7)]{if ui.button(label).clicked(){action=Some((i,kind,0));ui.close_menu();}}
                            }
                        });
                    });
                }
            });
            if let Some((i,kind,n))=action{if self.bench.is_none(){
                match kind{0=>self.choose(i),1=>self.toggle_favorite(i),2=>{self.q.append(i);self.mark();self.refresh_results();self.prefetch_next();},
                    3=>{let p=&mut self.session.playlists[n];let path=self.lib.tracks[i].path.clone();if !p.tracks.contains(&path){p.tracks.push(path);}self.mark();self.refresh_results();},
                    4=>{if let View::Playlist(p)=self.view{let path=&self.lib.tracks[i].path;self.session.playlists[p].tracks.retain(|x|x!=path);self.mark();self.refresh_results();}},
                    5|6=>{self.q.move_item(i,if kind==5{-1}else{1});self.mark();self.refresh_results();self.prefetch_next();},
                    7=>{self.q.remove(i);self.mark();self.refresh_results();self.prefetch_next();},_=>{}
                }
            }}
        });
    }
    fn now_playing_view(&mut self,ui:&mut egui::Ui,accent:Color32){
        ui.horizontal(|ui|{ui.heading("Now playing");if ui.button("Back to library").clicked(){self.go(View::Library);}});
        let size=ui.available_width().min((ui.available_height()-95.0).max(140.0)).min(520.0);
        ui.vertical_centered(|ui|{
            let (r,_)=ui.allocate_exact_size(Vec2::splat(size),egui::Sense::hover());let p=ui.painter_at(r);let c=r.center();
            let radius=size*0.30;let level=if self.player.playing(){self.player.level()}else{0.0};
            if self.bench.as_ref().map(|b|b.halo()).unwrap_or(self.halo){for i in (1..=5).rev(){p.circle_stroke(c,radius+size*0.09*level,Stroke::new(i as f32*3.0,accent.gamma_multiply(0.12)));}p.circle_stroke(c,radius+size*0.09*level,Stroke::new(2.0_f32,accent));}
            let cover=egui::Rect::from_center_size(c,Vec2::splat(radius*1.45));
            if let Some(art)=&self.artwork{legacy_ui::art(&p,art,cover);}else{legacy_ui::disc(&p,cover,accent);}
            if let Some(t)=self.selected.and_then(|i|self.lib.tracks.get(i)){ui.heading(&t.title);ui.label(&t.artist);}else{ui.heading("Nothing playing");}
        });
    }
    fn settings_ui(&mut self,ui:&mut egui::Ui,ctx:&egui::Context){
        ui.heading("Settings");egui::ScrollArea::vertical().show(ui,|ui|{
            ui.heading("Appearance");
            let changed=ui.checkbox(&mut self.session.light,"Light mode").changed()|ui.checkbox(&mut self.session.adaptive,"Adaptive album color").changed()|ui.checkbox(&mut self.halo,"Audio-level halo").changed();
            if changed{self.apply_theme(ctx);self.mark();}
            ui.separator();ui.heading("Collection");
            ui.horizontal_wrapped(|ui|{ui.add(egui::TextEdit::singleline(&mut self.new_playlist).desired_width(180.0));if ui.button("Create playlist").clicked(){match self.session.new_playlist(&self.new_playlist){Ok(i)=>{self.new_playlist.clear();self.mark();self.go(View::Playlist(i));},Err(e)=>{self.status=e;self.error=true;}}}});
            let ready=self.pending.is_none()&&self.bench.is_none();
            ui.horizontal_wrapped(|ui|{let response=ui.add(egui::TextEdit::singleline(&mut self.input).hint_text("File, folder, or legacy manifest path").desired_width(280.0));let enter=response.lost_focus()&&ui.input(|i|i.key_pressed(egui::Key::Enter));if ui.add_enabled(ready,egui::Button::new("Open path")).clicked()||(enter&&ready){let path=self.input.trim().trim_matches('"').to_owned();if !path.is_empty(){self.load(ctx,vec![PathBuf::from(path)]);}}});
            if !self.import_warnings.is_empty(){ui.collapsing("Import warnings",|ui|{for w in &self.import_warnings{ui.small(w);}});}
            ui.separator();ui.heading("Diagnostics");
            ui.label(self.diag.display());
            if let Some(e)=&self.diag.log_error{ui.small(format!("Log unavailable: {e}"));}
            if ui.button("Export diagnostics").clicked(){if let Some(path)=rfd::FileDialog::new().set_file_name("relay-alpha-2.1-diagnostics.json").save_file(){match self.diag.export(&path){Ok(())=>{self.status="Report saved".into();self.error=false;},Err(e)=>{self.status=e;self.error=true;}}}}
            if let Some(b)=&self.bench{ui.label(b.progress());}
            else{
                let ready=self.pending.is_none()&&!self.player.opening()&&!self.player.seeking()&&!self.player.playing()&&!self.player.paused();
                for (label,stress) in [("Run standard muted benchmark",false),("Stress: 100 switches + 20 seeks",true)]{
                    if ui.add_enabled(ready,egui::Button::new(label)).clicked(){self.artwork=None;self.artwork_generation=self.artwork_generation.wrapping_add(1);match benchmark::Benchmark::new(&mut self.player,&mut self.diag,stress){Ok(b)=>self.bench=Some(b),Err(e)=>{self.status=e;self.error=true;}}}
                }
            }
            ui.small("Glow is the default. Run-WGPU.cmd selects WGPU on the next launch.");
        });
    }
}
impl Drop for App{fn drop(&mut self){if self.dirty.is_some(){self.save_session();}}}

fn main()->eframe::Result<()>{
    let start=Instant::now();
    let glow=!std::env::args_os().any(|a|a=="--renderer=wgpu");let renderer_name=if glow{"glow"}else{"wgpu"};
    let options=eframe::NativeOptions{renderer:if glow{eframe::Renderer::Glow}else{eframe::Renderer::Wgpu},viewport:egui::ViewportBuilder::default().with_drag_and_drop(true).with_inner_size([1260.0,780.0]).with_min_inner_size([680.0,440.0]),..Default::default()};
    eframe::run_native("Relay Music — Native Alpha 2.1",options,Box::new(move |cc|Ok(Box::new(App::new(cc,start,renderer_name)))))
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

