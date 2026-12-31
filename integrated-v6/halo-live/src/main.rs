mod contour;
mod direct;
mod fft;
use eframe::{egui, glow};
use glow::HasContext;
use std::{io::{self, Read, Write}, sync::{Arc, Mutex, Condvar, atomic::{AtomicBool, Ordering}}, time::{Duration, Instant}};

const VALUES: usize = 390;
const BYTES: usize = 4 + VALUES * 4;
const STARTUP: Duration = Duration::from_secs(10);
const STALE: Duration = Duration::from_secs(3);
#[derive(Clone)]
struct Contour { seq: u32, data: [f32; VALUES] }
fn decode(b: &[u8; BYTES]) -> Option<Contour> {
    let seq = u32::from_le_bytes(b[..4].try_into().ok()?);
    if seq == 0 { return None; }
    let mut data = [0.0; VALUES];
    for (i, v) in data.iter_mut().enumerate() {
        *v = f32::from_le_bytes(b[4+4*i..8+4*i].try_into().ok()?);
        if !v.is_finite() || *v < 0.0 || *v > if i < 384 {2.0} else if i < 387 {255.0} else {2.0} { return None; }
    }
    Some(Contour{seq,data})
}
type DrawAck=Arc<(Mutex<(u32,u32)>,Condvar)>;
type Mailbox = Arc<Mutex<Option<Contour>>>;
fn read_frames(mut reader: impl Read, slot: Mailbox, closed: Arc<AtomicBool>, repaint: impl Fn()) {
    let mut bytes=[0u8; BYTES]; let mut last=0;
    while reader.read_exact(&mut bytes).is_ok() {
        if let Some(f)=decode(&bytes) {
            if f.seq > last {last=f.seq; *slot.lock().unwrap_or_else(|e|e.into_inner())=Some(f); repaint();}
        }
    }
    closed.store(true,Ordering::Release); repaint();
}
const VERT: &str = r#"
out vec2 uv;
void main(){
    vec2 p=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));
    uv=p; gl_Position=vec4(p*2.-1.,0.,1.);
}"#;
const FRAG: &str = include_str!("halo.frag");
struct Gpu { program: glow::Program, vao: glow::VertexArray, contour: Option<glow::UniformLocation>, size: Option<glow::UniformLocation>, rgb: Option<glow::UniformLocation>, levels: Option<glow::UniformLocation>, lights:Option<glow::UniformLocation> }
unsafe fn compile(gl:&glow::Context, kind:u32, code:&str)->Result<glow::Shader,String>{
    let s=gl.create_shader(kind)?;
    gl.shader_source(s,code);gl.compile_shader(s);
    if !gl.get_shader_compile_status(s){let e=gl.get_shader_info_log(s);gl.delete_shader(s);return Err(e)}
    Ok(s)
}
impl Gpu {
    unsafe fn new(gl:&glow::Context)->Result<Self,String>{
        let version=gl.get_parameter_string(glow::SHADING_LANGUAGE_VERSION);
        let prefix=if version.contains("ES"){"#version 300 es\nprecision highp float;\n"}else{"#version 330 core\n"};
        let vs=compile(gl,glow::VERTEX_SHADER,&format!("{prefix}{VERT}"))?;
        let fs=match compile(gl,glow::FRAGMENT_SHADER,&format!("{prefix}{FRAG}")){Ok(v)=>v,Err(e)=>{gl.delete_shader(vs);return Err(e)}};
        let program=match gl.create_program(){Ok(p)=>p,Err(e)=>{gl.delete_shader(vs);gl.delete_shader(fs);return Err(e)}};
        gl.attach_shader(program,vs);gl.attach_shader(program,fs);gl.link_program(program);gl.delete_shader(vs);gl.delete_shader(fs);
        if !gl.get_program_link_status(program){let e=gl.get_program_info_log(program);gl.delete_program(program);return Err(e)}
        let vao=match gl.create_vertex_array(){Ok(v)=>v,Err(e)=>{gl.delete_program(program);return Err(e)}};
        Ok(Self{program,vao,contour:gl.get_uniform_location(program,"uContour[0]"),size:gl.get_uniform_location(program,"uSize"),rgb:gl.get_uniform_location(program,"uRGB"),levels:gl.get_uniform_location(program,"uLevels"),lights:gl.get_uniform_location(program,"uLights")})
    }
    unsafe fn draw(&self,gl:&glow::Context,f:&Contour,size:[f32;2],lights:bool)->bool{
        for _ in 0..4 {if gl.get_error()==glow::NO_ERROR {break}}
        gl.disable(glow::BLEND);gl.disable(glow::DEPTH_TEST);gl.disable(glow::CULL_FACE);
        gl.use_program(Some(self.program));gl.bind_vertex_array(Some(self.vao));
        gl.uniform_2_f32_slice(self.contour.as_ref(),&f.data[..384]);
        gl.uniform_2_f32(self.size.as_ref(),size[0],size[1]);
        gl.uniform_3_f32_slice(self.rgb.as_ref(),&f.data[384..387]);
        gl.uniform_3_f32_slice(self.levels.as_ref(),&f.data[387..390]);
        gl.uniform_1_f32(self.lights.as_ref(),if lights{1.}else{0.});
        gl.draw_arrays(glow::TRIANGLES,0,3);
        gl.bind_vertex_array(None);gl.use_program(None);
        gl.get_error()==glow::NO_ERROR
    }
    unsafe fn destroy(&self,gl:&glow::Context){gl.delete_vertex_array(self.vao);gl.delete_program(self.program)}
}
struct Live { gpu: Arc<Gpu>, slot: Mailbox, closed: Arc<AtomicBool>, last: Option<Arc<Contour>>, received: Instant, start: Instant, ack: DrawAck, socket: bool, lights:bool }
impl eframe::App for Live {
    fn update(&mut self,ctx:&egui::Context,_:&mut eframe::Frame){
        if let Some(f)=self.slot.lock().unwrap_or_else(|e|e.into_inner()).take(){self.last=Some(Arc::new(f));self.received=Instant::now();}
        if self.closed.load(Ordering::Acquire) || (self.last.is_none()&&self.start.elapsed()>STARTUP) || (self.last.is_some()&&self.received.elapsed()>STALE){
            ctx.send_viewport_cmd(egui::ViewportCommand::Close);return;
        }
        egui::CentralPanel::default().show(ctx,|ui|{
            ui.label("Relay 2.7 | Live native Halo (experimental)");
            if let Some(f)=self.last.clone(){
                let (rect,_)=ui.allocate_exact_size(ui.available_size(),egui::Sense::hover());
                let size=[(rect.width()*ctx.pixels_per_point()).max(1.0),(rect.height()*ctx.pixels_per_point()).max(1.0)];
                let gpu=self.gpu.clone();let ack=self.ack.clone();let socket=self.socket;let lights=self.lights;
                ui.painter().add(egui::PaintCallback{rect,callback:Arc::new(egui_glow::CallbackFn::new(move |_info,painter|{
                    let draw_start=Instant::now();let ok=unsafe{gpu.draw(painter.gl(),&f,size,lights)};let submit_us=draw_start.elapsed().as_micros().min(u32::MAX as u128) as u32;
                    if ok {
                        let mut last=ack.0.lock().unwrap_or_else(|e|e.into_inner());
                        if f.seq>last.0 { *last=(f.seq,submit_us); ack.1.notify_all(); if !socket {let mut out=io::stdout().lock(); let _=writeln!(out,"FRAME {}",f.seq);let _=out.flush();} }
                    }
                }))});
            } else {ui.label("Waiting for live contours...");}
        });
        ctx.request_repaint_after(Duration::from_millis(500));
    }
    fn on_exit(&mut self,gl:Option<&glow::Context>){if let Some(gl)=gl{unsafe{self.gpu.destroy(gl)}}}
}
fn main()->Result<(),Box<dyn std::error::Error>>{
    let mode=std::env::args().nth(1).unwrap_or_default();
    let lights=std::env::args().any(|a|a=="--lights");
    let listener=if mode=="--direct"||mode=="--integrated"{
        let token=std::env::var("RELAY_HALO_SOCKET_TOKEN")?;
        if token.len()<32{return Err("Missing socket token".into())}
        let listener=std::net::TcpListener::bind(("127.0.0.1",0))?;
        println!("PORT {}",listener.local_addr()?.port());io::stdout().flush()?;
        Some((listener,token))
    }else if mode=="--live"{None}else{return Err("Launch from Relay diagnostics".into())};
    if mode=="--integrated"{
        let (listener,token)=listener.ok_or("No listener")?;
        direct::serve(listener,token,Arc::new(Mutex::new(None)),Arc::new(AtomicBool::new(false)),Arc::new((Mutex::new((0,0)),Condvar::new())),||{},true);
        return Ok(());
    }
    let options=eframe::NativeOptions{renderer:eframe::Renderer::Glow,viewport:egui::ViewportBuilder::default().with_inner_size([720.0,720.0]),..Default::default()};
    eframe::run_native("Relay Live Halo",options,Box::new(move |cc|{
        let gl=cc.gl.as_ref().ok_or_else(||io::Error::other("OpenGL context unavailable"))?;
        let gpu=unsafe{Gpu::new(gl)}.map_err(io::Error::other)?;
        let slot:Mailbox=Arc::new(Mutex::new(None));let closed=Arc::new(AtomicBool::new(false));
        let s=slot.clone();let c=closed.clone();let ctx=cc.egui_ctx.clone();
        let ack=Arc::new((Mutex::new((0_u32,0_u32)),Condvar::new()));let socket=listener.is_some();
        if let Some((listener,token))=listener{let a=ack.clone();std::thread::spawn(move||direct::serve(listener,token,s,c,a,||ctx.request_repaint(),false));}
        else{std::thread::spawn(move||read_frames(io::stdin().lock(),s,c,||ctx.request_repaint()));}
        Ok(Box::new(Live{gpu:Arc::new(gpu),slot,closed,last:None,received:Instant::now(),start:Instant::now(),ack,socket,lights}))
    }))?;
    Ok(())
}
#[cfg(test)] mod tests{
    use super::*;
    fn packet(seq:u32)->[u8;BYTES]{let mut b=[0;BYTES];b[..4].copy_from_slice(&seq.to_le_bytes());b}
    #[test] fn rejects_bad_frames(){assert!(decode(&packet(0)).is_none());let mut b=packet(1);b[4..8].copy_from_slice(&f32::NAN.to_le_bytes());assert!(decode(&b).is_none());}
    #[test] fn latest_only_and_eof(){let mut input=Vec::new();for s in [1,3,2,4]{input.extend(packet(s))}let slot=Arc::new(Mutex::new(None));let closed=Arc::new(AtomicBool::new(false));read_frames(&input[..],slot.clone(),closed.clone(),||{});assert_eq!(slot.lock().unwrap().as_ref().unwrap().seq,4);assert!(closed.load(Ordering::Acquire));}
}
