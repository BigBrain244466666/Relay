use super::{Contour,VALUES};
const N:usize=512;
fn clamp(v:f64)->f64{v.clamp(0.0,1.0)}
fn pitch(u:f64)->f64{
 if u<=0.36{2.0*4.0_f64.powf(u/0.36)}else if u<=0.72{8.0*(85.0_f64/8.0).powf((u-0.36)/0.36)}else{85.0*(430.0_f64/85.0).powf((u-0.72)/0.28)}
}
fn sample(f:&[f32;N],u:f64)->f64{
 let p=pitch(u);let span=0.30_f64.max(p*(0.055-0.030*u));let mut sum=0.0;let mut weight=0.0;
 for j in -2_i32..=2 {let x=(p+j as f64*span*0.5).clamp(1.0,511.0);let k=x.floor() as usize;let v=(f[k] as f64*(1.0-x+k as f64)+f[(k+1).min(511)] as f64*(x-k as f64))/255.0;let w=(3-j.abs()) as f64;sum+=v*w;weight+=w;}
 sum/weight
}
fn travel(u:f64,p:f64,h:f64)->f64{let p=clamp(p);clamp(h)*(-((u-(0.82-0.82*p))/0.17).powi(2)).exp()*(1.0-0.35*p)}
fn filtered(src:&[f32;N])->[f32;N]{
 let mut out=*src;let peak=src[85..431].iter().copied().fold(0.0_f32,f32::max) as f64;let gate=16.0_f64.max(peak*0.43);
 for i in 85..N{let span=(i as f64*0.026).round().max(3.0) as i32;let mut sum=0.0;let mut weight=0.0;for j in -span..=span{let k=(i as i32+j).clamp(85,511) as usize;let w=(span+1-j.abs()) as f64;sum+=src[k] as f64*w;weight+=w;}let v=(sum/weight).max(src[i] as f64*0.82);let keep=clamp((v-gate)/20.0_f64.max(peak*0.25));out[i]=(v*(0.12+0.88*keep)) as f32;}
 out
}
pub fn contour(seq:u32,src:&[f32;N],p:[f32;9])->Contour{
 // RGB, bass, pulse, high, intensity, phase, section; only final values round to f32.
 let f=filtered(src);let b=clamp(p[3] as f64);let h=clamp(p[4] as f64);let intensity=(p[6] as f64).clamp(0.0,2.0);let phase=p[7] as f64;let section=p[8] as f64;
 let mut peak=0.0_f64;let mut mean=0.0;for &x in &f[85..431]{let v=x as f64/255.0;peak=peak.max(v);mean+=v}
 let q=clamp((0.72*peak+0.28*mean/346.0-0.16)/0.68);
 let mut data=[0.0_f32;VALUES];
 for i in 0..=96{
  let a=i as f64*std::f64::consts::TAU/192.0-std::f64::consts::FRAC_PI_2;let u=(-a.sin()).clamp(-1.0,1.0).acos()/std::f64::consts::PI;
  let v=sample(&f,u);let top=(-(u/0.32).powi(2)).exp();
  let detail=(0.295-0.095*u)*((0.08+0.92*(u*u/0.1225+((v-0.38)*1.45).max(0.0)).min(1.0))*v.powf(1.0+0.38*u*q)-0.22*u);
  let body=b.powf(1.15)*(0.014+0.105*top*(0.35+0.65*v));let impact=h*(0.024+0.075*top)+0.092*travel(u,phase,h);
  let surge=clamp((section-0.30)/0.65)*clamp((b-0.25)/0.65).powf(0.75)*(0.55+0.45*h)*(0.012+0.043*top);
  let outer=0.265+0.28*(intensity*(detail+body)/0.42).tanh()+0.15*(intensity*(impact+surge)/0.18).tanh();
  let strength=(clamp((section-0.15)/0.43)*clamp((b-0.20)/0.40)).max(0.99*clamp((b-0.72)/0.18)).max(clamp((h-0.18)/0.55)*clamp((b-0.16)/0.42));
  let fold=strength*(1.0-(u/0.44).powi(2)).max(0.0).powi(2)*(intensity/1.35).min(1.0);
  let tucked=0.245+0.10*(u/0.44).min(1.0).powi(2);
  let r=(outer+(tucked-outer)*fold).max(0.17) as f32;
  let w=(0.26+0.48*v+0.68*(-(u/0.38).powi(2)).exp()*b+0.28*travel(u,phase,h)) as f32;
  let j=(192-i)%192;data[2*i]=r;data[2*i+1]=w;data[2*j]=r;data[2*j+1]=w;
 }
 data[384..390].copy_from_slice(&p[..6]);Contour{seq,data}
}
// Frame: sequence + 512 f32 spectrum bins + 9 f32 parameters.
pub fn decode_spectrum(bytes:&[u8])->Option<Contour>{
 if bytes.len()!=4+521*4{return None}
 let seq=u32::from_le_bytes(bytes[..4].try_into().ok()?);if seq==0{return None}
 let mut f=[0.0;N];let mut p=[0.0;9];
 for i in 0..521{let v=f32::from_le_bytes(bytes[4+4*i..8+4*i].try_into().ok()?);if !v.is_finite()||v<0.0||v>if i<515{255.0}else{2.0}{return None} if i<N{f[i]=v}else{p[i-N]=v}}
 Some(contour(seq,&f,p))
}
#[cfg(test)] mod tests {
 use super::*;
 #[test]fn js_reference_cases(){
  let bytes=include_bytes!("../../reference.bin");let record=(521+384)*4;assert_eq!(bytes.len()%record,0);
  for (i,case) in bytes.chunks_exact(record).enumerate(){let mut packet=Vec::with_capacity(2088);packet.extend_from_slice(&1_u32.to_le_bytes());packet.extend_from_slice(&case[..521*4]);let actual=decode_spectrum(&packet).unwrap();
   for (k,x) in actual.data[..384].iter().enumerate(){let expected=f32::from_le_bytes(case[(521+k)*4..(522+k)*4].try_into().unwrap());assert!((*x-expected).abs()<0.00001,"case {i} point {k}: {x} != {expected}");}
  }
 }
}
