//! Native translation of selected Relay 5.21.2 CSS and SVG components.
//! See docs/ALPHA-2.1.md for exact selectors and approximations.
use eframe::egui::{self,Color32,Stroke,Vec2,Rect,Pos2,RichText};
pub const ACCENT:Color32=Color32::from_rgb(156,239,206);
pub const NAV_BREAKPOINT:f32=850.0;
pub const ROW_HEIGHT:f32=94.0;
pub const NAV_WIDTH:f32=200.0;
pub const COVER:f32=52.0;
pub const BG:Color32=Color32::from_rgb(16,19,25);
pub const DARK_PANEL:Color32=Color32::from_rgb(28,35,46);
pub const TEXT:Color32=Color32::from_rgb(237,241,247);
pub const MUTED:Color32=Color32::from_rgb(170,184,200);
pub fn mix(a:Color32,b:Color32,t:f32)->Color32{let f=|x:u8,y:u8|(x as f32*(1.0-t)+y as f32*t).round() as u8;Color32::from_rgb(f(a.r(),b.r()),f(a.g(),b.g()),f(a.b(),b.b()))}
pub fn style(ctx:&egui::Context,light:bool,accent:Color32){
    let mut s=(*ctx.style()).clone();
    let mut v=if light{egui::Visuals::light()}else{egui::Visuals::dark()};
    let bg=if light{Color32::from_rgb(248,251,255)}else{BG};
    let panel=if light{Color32::from_rgb(247,251,255)}else{DARK_PANEL};
    let text=if light{Color32::from_rgb(19,40,55)}else{TEXT};
    let line=if light{Color32::from_rgb(205,219,232)}else{Color32::from_rgb(48,58,70)};
    v.panel_fill=bg;v.window_fill=panel;v.override_text_color=Some(text);
    v.faint_bg_color=mix(bg,accent,0.065);
    v.extreme_bg_color=mix(panel,bg,0.55);
    v.selection.bg_fill=mix(panel,accent,0.19);v.selection.stroke=Stroke::new(1.0_f32,accent);
    for w in [&mut v.widgets.inactive,&mut v.widgets.hovered,&mut v.widgets.active,&mut v.widgets.open]{
        w.corner_radius=egui::CornerRadius::same(12);w.fg_stroke=Stroke::new(1.0_f32,text);w.bg_stroke=Stroke::new(1.0_f32,line);
    }
    v.widgets.inactive.bg_fill=mix(panel,accent,0.04);v.widgets.inactive.weak_bg_fill=v.widgets.inactive.bg_fill;
    v.widgets.hovered.bg_fill=mix(panel,accent,0.12);v.widgets.hovered.weak_bg_fill=v.widgets.hovered.bg_fill;
    v.widgets.active.bg_fill=mix(panel,accent,0.19);v.widgets.active.weak_bg_fill=v.widgets.active.bg_fill;
    s.visuals=v;s.spacing.item_spacing=Vec2::new(8.0,7.0);s.spacing.button_padding=Vec2::new(12.0,8.0);
    s.spacing.interact_size=Vec2::new(38.0,36.0);s.spacing.slider_width=100.0;
    ctx.set_style(s);
}
pub fn glass(ui:&egui::Ui,light:bool,accent:Color32,radius:u8){
    let r=ui.max_rect();let p=ui.painter();
    let base=if light{Color32::from_rgb(249,253,255)}else{Color32::from_rgb(19,28,40)};
    p.rect_filled(r,radius,mix(base,accent,0.07));
    // Native mesh approximates the static CSS glass-face sheen, not backdrop blur.
    let mut m=egui::Mesh::default();
    let a=mix(base,accent,0.15);let b=mix(base,Color32::WHITE,if light{0.5}else{0.085});
    let inner=r.shrink((radius as f32*0.28).min(r.width().min(r.height())*0.1));
    m.colored_vertex(inner.left_top(),a);m.colored_vertex(inner.right_top(),b);m.colored_vertex(inner.right_bottom(),base);m.colored_vertex(inner.left_bottom(),mix(base,accent,0.035));
    m.add_triangle(0,1,2);m.add_triangle(0,2,3);p.add(egui::Shape::mesh(m));
    p.rect_stroke(r.shrink(0.5),radius,Stroke::new(1.0_f32,mix(base,accent,0.28)),egui::StrokeKind::Inside);
}
/// Original icon.svg viewBox 0 0 128 128: circle 64,64,r52 and five vertical strokes.
pub fn brand(ui:&mut egui::Ui,accent:Color32){
    let (r,_)=ui.allocate_exact_size(Vec2::splat(36.0),egui::Sense::hover());let p=ui.painter();
    let at=|x:f32,y:f32|r.min+Vec2::new(x,y)*(36.0/128.0);
    p.circle_stroke(at(64.0,64.0),52.0*36.0/128.0,Stroke::new(11.0_f32*36.0/128.0,accent));
    for (x,y,y2) in [(37.,56.,72.),(51.,41.,87.),(65.,32.,96.),(79.,46.,82.),(93.,56.,72.)]{p.line_segment([at(x,y),at(x,y2)],Stroke::new(8.0_f32*36.0/128.0,accent));}
    ui.label(RichText::new("Relay").size(23.0).strong());ui.label(RichText::new("Music").size(23.0).weak());
}
pub fn nav(ui:&mut egui::Ui,label:&str,active:bool,accent:Color32)->bool{
    let (r,response)=ui.allocate_exact_size(Vec2::new(ui.available_width().max(44.0),44.0),egui::Sense::click());
    let p=ui.painter();if active||response.hovered(){p.rect_filled(r,12,mix(ui.visuals().panel_fill,accent,if active{0.19}else{0.08}));}
    if active{p.rect_filled(Rect::from_min_max(r.min+Vec2::new(0.0,5.0),Pos2::new(r.min.x+3.0,r.max.y-5.0)),2,accent);}
    let ink=if active{accent}else{ui.visuals().text_color()};
    nav_icon(p,r.left_center()+Vec2::new(20.0,0.0),label,ink);
    p.text(r.left_center()+Vec2::new(38.0,0.0),egui::Align2::LEFT_CENTER,label,egui::FontId::proportional(14.0),ink);response.clicked()
}
// Coordinates from the inline SVGs in the 5.21.2 nav; curves sampled natively.
fn nav_icon(p:&egui::Painter,c:Pos2,label:&str,ink:Color32){
    let at=|x:f32,y:f32|c+Vec2::new(x-12.0,y-12.0)*(19.0/24.0);
    let stroke=Stroke::new(1.5_f32,ink);
    let line=|a:(f32,f32),b:(f32,f32)|{p.line_segment([at(a.0,a.1),at(b.0,b.1)],stroke);};
    match label{
        "Local music"=>{line((9.,17.),(9.,5.));line((9.,5.),(21.,3.));line((21.,3.),(21.,15.));p.circle_stroke(at(5.5,17.),3.5*19.0/24.0,stroke);p.circle_stroke(at(17.5,15.),3.5*19.0/24.0,stroke);},
        "Up next"=>{line((3.,5.),(21.,5.));line((3.,11.),(14.,11.));line((3.,17.),(11.,17.));line((16.,15.),(16.,21.));line((16.,21.),(21.,18.));line((21.,18.),(16.,15.));},
        "Settings"=>{line((3.,7.),(7.,7.));line((12.,7.),(21.,7.));line((3.,17.),(12.,17.));line((17.,17.),(21.,17.));p.circle_stroke(at(9.5,7.),2.5*19.0/24.0,stroke);p.circle_stroke(at(14.5,17.),2.5*19.0/24.0,stroke);},
        "Favourites"=>{let pts=[(20.8,8.6),(20.,11.),(17.,14.5),(12.,18.5),(7.,14.5),(4.,11.),(3.2,8.6),(4.,5.7),(6.5,4.1),(9.6,4.8),(12.,7.3),(14.4,4.8),(17.5,4.1),(20.,5.7),(20.8,8.6)];for pair in pts.windows(2){line(pair[0],pair[1]);}},
        _=>{}
    }
}
pub fn art(p:&egui::Painter,tex:&egui::TextureHandle,r:Rect){
    let size=tex.size_vec2();let aspect=size.x/size.y.max(1.0);
    let (w,h)=if aspect>=1.0{(1.0/aspect,1.0)}else{(1.0,aspect)};
    let uv=Rect::from_center_size(egui::pos2(0.5,0.5),Vec2::new(w,h));
    p.image(tex.id(),r,uv,Color32::WHITE);
}
pub fn disc(p:&egui::Painter,r:Rect,accent:Color32){
    p.rect_filled(r,11,mix(Color32::from_rgb(35,39,54),accent,0.35));
    let c=r.center();let radius=r.width().min(r.height())*0.43;
    p.circle_filled(c,radius,Color32::from_rgb(25,27,43));
    for k in [0.42,0.60,0.75,0.91]{p.circle_stroke(c,radius*k,Stroke::new(1.0_f32,Color32::from_rgb(49,50,69)));}
    p.circle_filled(c,radius*0.12,Color32::from_rgb(225,225,232));
}
pub fn transport(ui:&mut egui::Ui,kind:&str,accent:Color32,active:bool,label:&str)->bool{
    let primary=matches!(kind,"play"|"pause");let size=if primary{48.0}else{36.0};
    let (r,res)=ui.allocate_exact_size(Vec2::splat(size),egui::Sense::click());
    let p=ui.painter();let c=r.center();let ink=if primary{Color32::from_rgb(19,40,55)}else if active{accent}else{ui.visuals().text_color()};
    if primary{p.circle_filled(c,size/2.0,accent);}else if res.hovered()||active{p.rect_filled(r,12,mix(ui.visuals().panel_fill,accent,0.14));}
    let at=|x:f32,y:f32|c+Vec2::new(x,y);
    let line=|a,b|{p.line_segment([a,b],Stroke::new(2.0_f32,ink));};
    let triangle=|flip:bool|{let sign=if flip{-1.0}else{1.0};p.add(egui::Shape::convex_polygon(vec![at(-5.0*sign,-8.0),at(8.0*sign,0.0),at(-5.0*sign,8.0)],ink,Stroke::NONE));};
    match kind{
        "play"=>triangle(false),"pause"=>{for x in [-5.0,2.0]{p.rect_filled(Rect::from_min_size(at(x,-8.0),Vec2::new(4.0,16.0)),1,ink);}},
        "prev"=>{triangle(true);line(at(-10.0,-8.0),at(-10.0,8.0));},"next"=>{triangle(false);line(at(10.0,-8.0),at(10.0,8.0));},
        "stop"=>{p.rect_filled(Rect::from_center_size(c,Vec2::splat(15.0)),2,ink);},
        "Shuffle"=>{let pairs=[((-8.,-5.),(-5.,-5.)),((-5.,-5.),(-1.,-2.)),((2.,2.),(5.,5.)),((5.,5.),(9.,5.)),((6.,2.),(9.,5.)),((9.,5.),(6.,8.)),((-8.,5.),(-5.,5.)),((-5.,5.),(5.,-5.)),((5.,-5.),(9.,-5.)),((6.,-8.),(9.,-5.)),((9.,-5.),(6.,-2.))];for (a,b) in pairs{line(at(a.0,a.1),at(b.0,b.1));}},
        _=>{p.text(c,egui::Align2::CENTER_CENTER,kind,egui::FontId::proportional(12.0),ink);}
    };
    let clicked=res.clicked();res.on_hover_text(label);clicked
}
#[cfg(test)]mod tests{use super::*;#[test]fn css_tokens_match(){assert_eq!(NAV_BREAKPOINT,850.0);assert_eq!(ROW_HEIGHT,94.0);assert_eq!(ACCENT.to_array(),[156,239,206,255]);}}
