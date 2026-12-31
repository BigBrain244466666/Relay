#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]
mod audio;
mod streaming;
mod metadata;
mod resources;
mod persistence;
mod session;
mod diagnostics;
use std::{sync::Mutex, path::PathBuf, time::{Duration,Instant}};
use relay_core::{Library,Queue};
use serde_json::{json,Value};
use tauri::{Emitter,Manager,State};
type Shared=Mutex<Backend>;
struct Backend {
    lib:Library, store:persistence::Store, session:session::Session, queue:Queue,
    player:audio::Player, pending:Option<Queue>, status:String, error:bool,
    diagnostics:diagnostics::Diagnostics, tree:resources::TreeHistory,
}
impl Backend {
    fn new()->Result<Self,String>{
        let store=persistence::Store::open()?;
        let lib=store.load()?; let session=store.load_session()?;let queue=session.restore_queue(&lib);
        let mut player=audio::Player::new(egui::Context::default());player.set_volume(session.volume);
        Ok(Self{lib,store,session,queue,player,pending:None,status:"Ready - local library".into(),error:false,
            diagnostics:diagnostics::Diagnostics::new(Instant::now(),"webview2"),tree:resources::TreeHistory::new()})
    }
    fn persist(&mut self)->Result<(),String>{
        self.session.remember_queue(&self.queue,&self.lib);self.store.save_session(&self.session)
    }
    fn fail(&mut self,e:String){self.diagnostics.detail("error",&e);self.status=e;self.error=true;}
    fn start(&mut self,q:Queue)->Result<(),String>{
        let i=q.current().ok_or("No track selected")?;
        let t=self.lib.tracks.get(i).ok_or("Invalid track")?;
        self.player.request_open(&t.path)?;self.pending=Some(q);
        self.status=format!("Opening {}...",t.title);self.error=false;
        self.diagnostics.event("open_requested",None);Ok(())
    }
    fn prefetch(&self){if let Some(t)=self.queue.upcoming().first().and_then(|i|self.lib.tracks.get(*i)){self.player.prefetch(&t.path)}}
    fn advance(&mut self,automatic:bool)->Result<(),String>{
        let mut q=self.queue.clone();
        let target=if automatic&&self.session.repeat==1{q.current()}else{q.advance().or_else(||if self.session.repeat==2{let a=q.items().to_vec();let i=*a.first()?;q.replace(a,i)}else{None})};
        if target.is_some(){self.start(q)}else{self.player.clear_track();self.status="End of queue".into();Ok(())}
    }
    fn tick(&mut self){
        self.player.refresh();
        if let Some(r)=self.player.take_open_result(){match r{
            Ok(s)=>{if let Some(q)=self.pending.take(){self.queue=q;}
                self.status="Playing".into();self.error=false;
                self.diagnostics.event("decode_ms",Some(s.decode_ms));self.diagnostics.event("device_open_ms",Some(s.output_ms));
                self.diagnostics.detail("open_backend",&format!("{} reuse={} prefetch={} streamed={}",s.detected,s.reused,s.prefetched,s.streamed));
                if let Err(e)=self.persist(){self.fail(e)}self.prefetch();},
            Err(e)=>{self.pending=None;self.fail(e.to_string());}
        }}
        if let Some(r)=self.player.take_seek_result(){match r{Ok(ms)=>self.diagnostics.event("seek_ms",Some(ms)),Err(e)=>self.fail(e)}}
        if let Some(e)=self.player.stream_error.take(){self.fail(e)}
        if let Some(ms)=self.player.take_first_pull_ms(){self.diagnostics.event("first_audio_pull_ms",Some(ms))}
        if self.pending.is_none()&&self.player.finished(){if let Err(e)=self.advance(true){self.fail(e)}}
        let label=if self.player.playing(){"playing"}else if self.player.opening(){"opening"}else{"idle"};
        self.diagnostics.track_count=self.lib.tracks.len();self.diagnostics.sample(label);
        self.tree.sample(label,self.player.starvation_frames());
    }
    fn library(&self)->Value{
        let index:std::collections::HashMap<_,_>=self.lib.tracks.iter().enumerate().map(|(i,t)|(&t.path,i)).collect();
        json!({"tracks":self.lib.tracks.iter().enumerate().map(|(i,t)|json!({"id":i,"title":t.title,"artist":t.artist,"album":t.album,"favorite":self.session.favorites.contains(&t.path)})).collect::<Vec<_>>(),
        "playlists":self.session.playlists.iter().map(|p|json!({"name":p.name,"tracks":p.tracks.iter().filter_map(|path|index.get(path).copied()).collect::<Vec<_>>() })).collect::<Vec<_>>()})
    }
    fn snapshot(&self)->Value{
        json!({"current":self.queue.current(),"queue":self.queue.items(),"playing":self.player.playing(),"paused":self.player.paused(),
        "opening":self.player.opening(),"seeking":self.player.seeking(),"position":self.player.position(),"duration":self.player.duration,
        "level":self.player.level(),"volume":self.session.volume,"shuffle":self.session.shuffle,"repeat":self.session.repeat,
        "light":self.session.light,"status":self.status,"error":self.error,"starvation":self.player.starvation_frames()})
    }
}
fn lock(s:&Shared)->Result<std::sync::MutexGuard<'_,Backend>,String>{s.lock().map_err(|_|"Backend lock unavailable".into())}
#[tauri::command]fn library(state:State<'_,Shared>)->Result<Value,String>{Ok(lock(&state)?.library())}
#[tauri::command]fn snapshot(state:State<'_,Shared>)->Result<Value,String>{Ok(lock(&state)?.snapshot())}
#[tauri::command]fn action(state:State<'_,Shared>,verb:String,index:Option<usize>,value:Option<f32>,name:Option<String>,playlist:Option<usize>,indices:Option<Vec<usize>>)->Result<Value,String>{
    let mut b=lock(&state)?;
    let track=||index.ok_or("Track required".to_string());
    match verb.as_str(){
        "play"=>{let i=track()?;if i>=b.lib.tracks.len(){return Err("Invalid track".into())}
            let mut items=indices.unwrap_or_else(||(0..b.lib.tracks.len()).collect());items.retain(|i|*i<b.lib.tracks.len());
            let mut seen=std::collections::HashSet::new();items.retain(|i|seen.insert(*i));if !items.contains(&i){items.insert(0,i)}
            if b.session.shuffle{items=session::shuffled(items,i)}let mut q=Queue::default();q.replace(items,i);b.start(q)?;}
        "toggle"=>{if !b.player.toggle()&&!b.player.opening(){let q=b.queue.clone();b.start(q)?}}
        "stop"=>{b.pending=None;b.player.clear_track();b.status="Stopped".into();}
        "next"=>b.advance(false)?,
        "prev"=>{let mut q=b.queue.clone();if q.previous().is_some(){b.start(q)?}}
        "seek"=>{let v=value.filter(|x|x.is_finite()).ok_or("Invalid position")?;let d=b.player.duration;if d<=0.0{return Err("Duration unavailable".into())}b.player.seek(v.clamp(0.0,d))?;}
        "volume"=>{let v=value.filter(|x|x.is_finite()).ok_or("Invalid volume")?.clamp(0.0,1.0);b.session.volume=v;b.player.set_volume(v);b.persist()?;}
        "favorite"=>{let p=b.lib.tracks.get(track()?).ok_or("Invalid track")?.path.clone();if !b.session.favorites.remove(&p){b.session.favorites.insert(p);}b.persist()?;}
        "queue_add"|"queue_remove"|"queue_up"|"queue_down"=>{let i=track()?;if i>=b.lib.tracks.len(){return Err("Invalid track".into())}match verb.as_str(){"queue_add"=>b.queue.append(i),"queue_remove"=>b.queue.remove(i),"queue_up"=>b.queue.move_item(i,-1),_=>b.queue.move_item(i,1)}b.persist()?;b.prefetch();}
        "playlist_new"=>{b.session.new_playlist(&name.unwrap_or_default())?;b.persist()?;}
        "playlist_add"|"playlist_remove"=>{let p=b.lib.tracks.get(track()?).ok_or("Invalid track")?.path.clone();let pl=b.session.playlists.get_mut(playlist.ok_or("Playlist required")?).ok_or("Invalid playlist")?;if verb=="playlist_add"{if !pl.tracks.contains(&p){pl.tracks.push(p)}}else{pl.tracks.retain(|x|x!=&p)}b.persist()?;}
        "light"=>{b.session.light=value==Some(1.0);b.persist()?;}
        "shuffle"=>{b.session.shuffle=!b.session.shuffle;b.persist()?;}
        "repeat"=>{b.session.repeat=(b.session.repeat+1)%3;b.persist()?;}
        _=>return Err("Unsupported command".into())
    }
    Ok(b.snapshot())
}
async fn add_paths(app:tauri::AppHandle,paths:Vec<PathBuf>)->Result<Value,String>{
    if paths.is_empty(){return Ok(json!({"added":0,"cancelled":true}))}
    let incoming=tauri::async_runtime::spawn_blocking(move||{let mut l=Library::from_paths(&paths);for t in &mut l.tracks{metadata::enrich(t)}l}).await.map_err(|e|e.to_string())?;
    let state=app.state::<Shared>();let mut b=lock(&state)?;
    b.store.save(&incoming.tracks)?;let warnings=incoming.warnings.clone();let added=b.lib.merge(incoming);
    b.status=format!("Imported {added} tracks");b.error=false;b.diagnostics.event("import_tracks",Some(added as f64));
    Ok(json!({"added":added,"warnings":warnings}))
}
#[tauri::command]async fn pick_import(app:tauri::AppHandle,folder:bool)->Result<Value,String>{
    let dialog=rfd::AsyncFileDialog::new();
    let paths=if folder{dialog.pick_folder().await.map(|x|vec![x.path().to_owned()]).unwrap_or_default()}else{
        dialog.add_filter("Audio",&["mp3","wav","flac","ogg","m4a","aac","opus","audio","webm","mkv","mka","mp4"]).pick_files().await.unwrap_or_default().iter().map(|x|x.path().to_owned()).collect()};
    add_paths(app,paths).await
}
#[tauri::command]async fn artwork(app:tauri::AppHandle,index:usize)->Result<Option<String>,String>{
    let path={let state=app.state::<Shared>();let b=lock(&state)?;b.lib.tracks.get(index).ok_or("Invalid track")?.path.clone()};
    tauri::async_runtime::spawn_blocking(move||{
        use base64::Engine;
        let img=metadata::cover(&path)?;let bytes=img.pixels.iter().flat_map(|p|p.to_srgba_unmultiplied()).collect();
        let rgba=image::RgbaImage::from_raw(img.size[0] as u32,img.size[1] as u32,bytes)?;
        let mut buffer=std::io::Cursor::new(Vec::new());image::DynamicImage::ImageRgba8(rgba).write_to(&mut buffer,image::ImageFormat::Png).ok()?;
        Some(format!("data:image/png;base64,{}",base64::engine::general_purpose::STANDARD.encode(buffer.into_inner())))
    }).await.map_err(|e|e.to_string())
}
#[tauri::command]async fn export_diagnostics(app:tauri::AppHandle)->Result<String,String>{
    let Some(file)=rfd::AsyncFileDialog::new().set_file_name("relay-hybrid-process-tree.json").save_file().await else{return Ok("Cancelled".into())};
    let report={let state=app.state::<Shared>();let b=lock(&state)?;let mut report=b.tree.report();report["audio_events"]=b.diagnostics.bridge_events();report};
    let bytes=serde_json::to_vec_pretty(&report).map_err(|e|e.to_string())?;
    std::fs::write(file.path(),bytes).map_err(|e|e.to_string())?;
    Ok("Diagnostics saved".into())
}
#[tauri::command]fn import_native(state:State<'_,Shared>)->Result<Value,String>{
    let mut b=lock(&state)?;if !b.lib.tracks.is_empty()||!b.session.playlists.is_empty()||!b.session.favorites.is_empty(){return Err("Native import requires an empty Hybrid library".into())}
    let (lib,s)=persistence::Store::read_native()?;b.store.import_snapshot(&lib,&s)?;
    b.lib=lib;b.session=s;b.queue=b.session.restore_queue(&b.lib);let v=b.session.volume;b.player.set_volume(v);
    Ok(b.library())
}
fn main(){
    tauri::Builder::default().setup(|app|{
        app.manage(Mutex::new(Backend::new().map_err(std::io::Error::other)?));
        let handle=app.handle().clone();
        std::thread::spawn(move||loop{
            if handle.get_webview_window("main").is_none(){break}
            let (data,delay)={let s=handle.state::<Shared>();let Ok(mut b)=lock(&s)else{break};b.tick();(b.snapshot(),if b.player.playing()||b.player.opening()||b.player.seeking(){100}else{500})};
            let _=handle.emit("relay-state",data);std::thread::sleep(Duration::from_millis(delay));
        });Ok(())
    }).on_window_event(|window,event|{
        if let tauri::WindowEvent::DragDrop(tauri::DragDropEvent::Drop{paths,..})=event{
            let app=window.app_handle().clone();let paths=paths.clone();
            tauri::async_runtime::spawn(async move{let result=add_paths(app.clone(),paths).await;let _=app.emit("relay-import",result);});
        }
    }).invoke_handler(tauri::generate_handler![library,snapshot,action,pick_import,artwork,export_diagnostics,import_native])
    .run(tauri::generate_context!()).expect("Relay Hybrid failed to launch");
}
