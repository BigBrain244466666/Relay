use eframe::egui::{self, Color32, Mesh, Pos2, Shape, Vec2};
use serde::Deserialize;
use std::{io::Read, path::Path, time::{Duration, Instant}};

const POINTS: usize = 192;
const MAX_FILE: u64 = 16 * 1024 * 1024;

#[derive(Deserialize)]
struct Capture { schema: String, frames: Vec<Frame> }
#[derive(Deserialize)]
struct Frame { ms: f64, rgb: [f32; 3], bass: f32, pulse: f32, points: Vec<[f32; 2]> }

fn validate(c: &Capture) -> Result<(), String> {
    if c.schema != "relay-render-profile-2.4" || c.frames.is_empty() || c.frames.len() > 100 {
        return Err("Expected Alpha 2.4 capture with 1-100 live contours".into());
    }
    let mut last = -1.0;
    for f in &c.frames {
        if !f.ms.is_finite() || f.ms < 0.0 || f.ms < last || f.ms > 86_400_000.0 ||
            f.points.len() != POINTS || f.rgb.iter().any(|x| !x.is_finite() || !(0.0..=255.0).contains(x)) ||
            !f.bass.is_finite() || !f.pulse.is_finite() ||
            f.points.iter().flatten().any(|x| !x.is_finite() || !(0.0..=2.0).contains(x)) {
            return Err("Invalid contour frame".into());
        }
        last = f.ms;
    }
    Ok(())
}
fn load(path: &Path) -> Result<Capture, String> {
    let mut bytes = Vec::new();
    std::fs::File::open(path).map_err(|e| e.to_string())?.take(MAX_FILE+1)
        .read_to_end(&mut bytes).map_err(|e| e.to_string())?;
    if bytes.len() as u64 > MAX_FILE { return Err("Capture exceeds 16 MiB".into()); }
    let c: Capture = serde_json::from_slice(&bytes).map_err(|e| e.to_string())?;
    validate(&c)?; Ok(c)
}
fn ribbon(frame: &Frame, center: Pos2, size: f32, width: f32, color: Color32) -> Mesh {
    let mut mesh = Mesh::default();
    for (i, [r, factor]) in frame.points.iter().copied().enumerate() {
        let a = i as f32 * std::f32::consts::TAU / POINTS as f32 - std::f32::consts::FRAC_PI_2;
        let dir = Vec2::new(a.cos(), a.sin());
        for sign in [-1.0_f32, 1.0] {
            mesh.colored_vertex(center + dir * (r + sign * width * factor * 0.5).max(0.08) * size, color);
        }
    }
    for i in 0..POINTS as u32 {
        let a = i*2; let b = ((i+1) % POINTS as u32)*2;
        mesh.add_triangle(a,a+1,b+1); mesh.add_triangle(a,b+1,b);
    }
    mesh
}
struct Preview { capture: Capture, start: Instant, paused: bool, index: usize }
impl eframe::App for Preview {
    fn update(&mut self, ctx: &egui::Context, _: &mut eframe::Frame) {
        egui::CentralPanel::default().show(ctx, |ui| {
            ui.label("Relay 2.4 | Native GPU contour replay (not the full Halo)");
            ui.horizontal(|ui| {
                if ui.button(if self.paused {"Resume"} else {"Pause"}).clicked() {
                    self.paused = !self.paused;
                    if !self.paused { self.start = Instant::now(); }
                }
                if ui.button("Restart").clicked() { self.start = Instant::now(); self.index=0; }
                ui.label(format!("{} / {}",self.index+1,self.capture.frames.len()));
            });
            let frames=&self.capture.frames;
            if !self.paused {
                let first=frames[0].ms;
                let span=(frames.last().unwrap().ms-first+100.0).max(100.0);
                let t=self.start.elapsed().as_secs_f64()*1000.0%span+first;
                self.index=frames.partition_point(|f|f.ms<=t).saturating_sub(1);
                ctx.request_repaint_after(Duration::from_millis(16));
            }
            let f=&frames[self.index];
            let (rect, _) = ui.allocate_exact_size(ui.available_size(),egui::Sense::hover());
            let painter=ui.painter_at(rect);
            let center=rect.center();
            // The original renderer uses half the smaller canvas dimension as logical size.
            let size=rect.width().min(rect.height())*0.5;
            let bass=f.bass.clamp(0.0,1.0); let pulse=f.pulse.clamp(0.0,1.0);
            let [r,g,b]=f.rgb.map(|v|v as u8);
            let core=0.0068*(1.8+0.55*bass);
            let outer=0.235+0.045*bass;
            for i in 0..12 {
                let t=(i as f32+0.5)/12.0;
                let width=(outer+(core-outer)*t)*(1.0+0.25*pulse);
                let peak=0.31+0.13*bass;
                let a=peak*(i as f32/12.0).powf(3.4);
                let b_alpha=peak*((i+1) as f32/12.0).powf(3.4);
                let alpha=((b_alpha-a)/(1.0-a)*(1.0+0.6*pulse)*255.0).clamp(0.0,255.0) as u8;
                painter.add(Shape::mesh(ribbon(f,center,size,width,Color32::from_rgba_unmultiplied(r,g,b,alpha))));
            }
            painter.add(Shape::mesh(ribbon(f,center,size,core*(1.0+0.30*pulse),Color32::from_rgba_unmultiplied(r,g,b,230))));
        });
    }
}
fn main() -> Result<(), Box<dyn std::error::Error>> {
    let mut args=std::env::args_os().skip(1);
    let path=args.next().ok_or("Drag an Alpha 2.4 capture JSON onto this executable, or supply its path.")?;
    let capture=load(Path::new(&path))?;
    let renderer=if args.any(|x|x=="--glow"){eframe::Renderer::Glow}else{eframe::Renderer::Wgpu};
    let options=eframe::NativeOptions{renderer, viewport:egui::ViewportBuilder::default().with_inner_size([680.0,680.0]), ..Default::default()};
    eframe::run_native("Relay native Halo experiment",options,Box::new(move |_|Ok(Box::new(Preview{capture,start:Instant::now(),paused:false,index:0}))))?;
    Ok(())
}
#[cfg(test)]
mod tests {
    use super::*;
    fn frame()->Frame {Frame{ms:0.0,rgb:[100.0,150.0,200.0],bass:0.5,pulse:0.0,points:vec![[0.265,0.48];POINTS]}}
    #[test] fn bounded_contours_and_indices() {
        let mut c=Capture{schema:"relay-render-profile-2.4".into(),frames:vec![frame()]};
        assert!(validate(&c).is_ok());
        let m=ribbon(&c.frames[0],Pos2::ZERO,200.0,0.1,Color32::WHITE);
        assert_eq!(m.vertices.len(),384); assert_eq!(m.indices.len(),1152);
        assert!(m.indices.iter().all(|i|(*i as usize)<m.vertices.len()));
        c.frames[0].points.pop(); assert!(validate(&c).is_err());
    }
    #[test] fn rejects_bad_values_and_order(){
        let mut c=Capture{schema:"relay-render-profile-2.4".into(),frames:vec![frame(),frame()]};
        c.frames[0].ms=10.0;assert!(validate(&c).is_err());
        c.frames[1].ms=20.0;c.frames[1].points[0][0]=f32::NAN;assert!(validate(&c).is_err());
    }
}
