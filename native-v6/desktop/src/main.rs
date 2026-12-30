#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]
mod audio;
use eframe::egui::{self, Color32, RichText, Vec2, Stroke};
use relay_core::{Library,Queue,Track};
use serde::Deserialize;
use std::{path::{Path,PathBuf}, sync::mpsc, time::Duration};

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
        lib.tracks.push(Track::new(row.id,row.path,row.title,row.artist));
    }
    Ok(lib)
}
struct App {
    lib: Library, results:Vec<usize>, q:Queue, query:String, input:String,
    pending:Option<mpsc::Receiver<Result<Library,String>>>, status:String,
    player:audio::Player, selected:Option<usize>, artwork:Option<egui::TextureHandle>,
}
impl App {
    fn new(cc:&eframe::CreationContext<'_>)->Self {
        let mut v=egui::Visuals::dark();
        v.panel_fill=Color32::from_rgb(14,19,34);
        v.window_fill=Color32::from_rgb(22,29,47);
        v.selection.bg_fill=Color32::from_rgb(72,66,135);
        cc.egui_ctx.set_visuals(v);
        Self{lib:Library::default(),results:vec![],q:Queue::default(),query:String::new(),input:String::new(),pending:None,status:"Choose a music folder or exported Relay manifest".into(),player:audio::Player::new(),selected:None,artwork:None}
    }
    fn load(&mut self,ctx:&egui::Context) {
        let path=PathBuf::from(self.input.trim().trim_matches('"'));
        if self.input.trim().is_empty(){return}
        let (tx,rx)=mpsc::channel(); let ctx=ctx.clone();
        self.pending=Some(rx); self.status="Indexing…".into();
        std::thread::spawn(move|| {
            let result=if path.is_file(){read_manifest(&path)}else{Library::scan(&path).map_err(|e|e.to_string())};
            let _=tx.send(result);ctx.request_repaint();
        });
    }
    fn play(&mut self,index:usize,ctx:&egui::Context) {
        let Some(t)=self.lib.tracks.get(index) else{return};
        match self.player.open(&t.path) {
            Ok(())=>{
                self.selected=Some(index);self.status=format!("Playing {}",t.title);
                self.artwork=cover(ctx,&t.path);
            },
            Err(e)=>{self.status=e;self.selected=None;self.artwork=None;}
        }
    }
}
fn cover(ctx:&egui::Context,path:&Path)->Option<egui::TextureHandle>{
    let dir=path.parent()?;
    for p in [path.with_extension("jpg"),path.with_extension("png"),dir.join("cover.jpg"),dir.join("folder.jpg"),dir.join("cover.png")] {
        if std::fs::metadata(&p).map(|m|m.len()>8*1024*1024).unwrap_or(true){continue}
        let Ok(reader)=image::ImageReader::open(&p) else{continue};
        let mut reader=reader;
        let mut limits=image::Limits::default();limits.max_image_width=Some(4096);limits.max_image_height=Some(4096);limits.max_alloc=Some(80*1024*1024);reader.limits(limits);
        let Ok(img)=reader.decode() else{continue};
        let img=img.thumbnail(512,512).to_rgba8();
        let size=[img.width() as usize,img.height() as usize];
        return Some(ctx.load_texture("current-cover",egui::ColorImage::from_rgba_unmultiplied(size,img.as_raw()),egui::TextureOptions::LINEAR))
    }
    None
}
impl eframe::App for App {
    fn update(&mut self,ctx:&egui::Context,_:&mut eframe::Frame) {
        if let Some(rx)=&self.pending {
            match rx.try_recv() {
                Ok(Ok(lib))=>{self.player.stop();self.selected=None;self.artwork=None;self.q=Queue::default();self.lib=lib;self.results=self.lib.search(&self.query);self.status=format!("{} tracks • {} warnings",self.lib.tracks.len(),self.lib.warnings.len());self.pending=None;}
                Ok(Err(e))=>{self.status=e;self.pending=None;}
                Err(mpsc::TryRecvError::Disconnected)=>{self.status="Index worker stopped".into();self.pending=None;}
                Err(mpsc::TryRecvError::Empty)=>{}
            }
        }
        if self.player.finished() {
            self.player.stop();
            if let Some(i)=self.q.advance(){self.play(i,ctx)}else{self.status="Queue complete".into();}
        }
        egui::TopBottomPanel::top("header").show(ctx,|ui|{
            ui.add_space(8.0);ui.heading(RichText::new("Relay Music").size(26.0));ui.label("Native Rust • Alpha 1");
            ui.horizontal(|ui|{
                ui.add(egui::TextEdit::singleline(&mut self.input).hint_text("Music folder or migration manifest.json").desired_width(420.0));
                if ui.add_enabled(self.pending.is_none(),egui::Button::new("Open")).clicked(){self.load(ctx);}
            });ui.small(&self.status);ui.add_space(6.0);
        });
        egui::TopBottomPanel::bottom("transport").show(ctx,|ui|{
            ui.add_space(6.0);
            ui.horizontal(|ui|{
                if ui.button("Previous").clicked(){if let Some(i)=self.q.previous(){self.play(i,ctx)}}
                if ui.button(if self.player.playing(){"Pause"}else{"Play"}).clicked(){
                    if !self.player.toggle(){if let Some(i)=self.selected.or_else(||self.results.first().copied()){self.q.replace(self.results.clone(),i);self.play(i,ctx)}}
                }
                if ui.button("Next").clicked(){if let Some(i)=self.q.advance(){self.play(i,ctx)}}
                if ui.button("Stop").clicked(){self.player.stop();}
                let mut vol=self.player.volume;
                if ui.add(egui::Slider::new(&mut vol,0.0..=1.0).text("Volume")).changed(){self.player.set_volume(vol);}
            });
            let pos=self.player.position();let duration=self.player.duration;
            if duration>0.0 {
                let mut value=pos.min(duration);
                let response=ui.add(egui::Slider::new(&mut value,0.0..=duration).text("Seconds"));
                if response.drag_stopped() || (response.changed()&&!response.dragged()){if let Err(e)=self.player.seek(value){self.status=e;}}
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
            let level=if self.player.playing(){self.player.level()}else{0.0};
            for i in (1..7).rev(){let a=20+i*4; p.circle_stroke(center,radius+level*size*0.14,Stroke::new(i as f32*3.0,Color32::from_rgba_unmultiplied(138,120,255,a)));}
            p.circle_stroke(center,radius+level*size*0.14,Stroke::new(3.0,Color32::from_rgb(204,192,255)));
            ui.label("Audio-level halo • timing not calibrated");
            if let Some(t)=self.selected.and_then(|i|self.lib.tracks.get(i)){ui.heading(&t.title);ui.label(&t.artist);}
        });
        egui::CentralPanel::default().show(ctx,|ui|{
            ui.heading("Library");
            if ui.add(egui::TextEdit::singleline(&mut self.query).hint_text("Search tracks").desired_width(f32::INFINITY)).changed(){self.results=self.lib.search(&self.query);}
            ui.small(format!("{} results",self.results.len()));
            let mut choose=None;
            egui::ScrollArea::vertical().show_rows(ui,36.0,self.results.len(),|ui,range|{
                for row in range {let i=self.results[row];let t=&self.lib.tracks[i];let label=if t.artist.is_empty(){t.title.clone()}else{format!("{}  •  {}",t.title,t.artist)};if ui.selectable_label(self.selected==Some(i),label).clicked(){choose=Some(i);}}
            });
            if let Some(i)=choose{self.q.replace(self.results.clone(),i);self.play(i,ctx);}
        });
        if self.player.playing(){ctx.request_repaint_after(Duration::from_millis(16));}
    }
}
fn main()->eframe::Result<()>{
    let options=eframe::NativeOptions{renderer:eframe::Renderer::Wgpu,viewport:egui::ViewportBuilder::default().with_inner_size([1100.0,720.0]).with_min_inner_size([760.0,480.0]),..Default::default()};
    eframe::run_native("Relay Music — Native Alpha",options,Box::new(|cc|Ok(Box::new(App::new(cc)))))
}
