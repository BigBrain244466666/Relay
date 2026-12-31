use std::f64::consts::TAU;
pub const N:usize=2048;
pub const REQUEST:usize=12+N*4;
pub const RESPONSE:usize=12+N*2;
// Web Audio analyser model: Blackman window, normalized DFT, magnitude smoothing,
// then decibels. Reuses fixed buffers; no PCM is stored or written to disk.
pub struct Analyzer { re:[f64;N],im:[f64;N],window:[f64;N],previous:[f64;N/2] }
impl Analyzer {
 pub fn new()->Self{Self{re:[0.;N],im:[0.;N],window:std::array::from_fn(|i|{let a=TAU*i as f64/N as f64;0.42-0.5*a.cos()+0.08*(2.*a).cos()}),previous:[0.;N/2]}}
 pub fn analyze(&mut self,input:&[f32;N],reset:bool)->[f32;N/2]{
  if reset{self.previous.fill(0.)}
  for i in 0..N{let j=i.reverse_bits()>>(usize::BITS-N.trailing_zeros());self.re[j]=input[i] as f64*self.window[i];self.im[j]=0.;}
  let mut len=2;
  while len<=N{let a=-TAU/len as f64;let (wi,wr)=a.sin_cos();for start in (0..N).step_by(len){let(mut r,mut m)=(1.,0.);for j in 0..len/2{let u=start+j;let v=u+len/2;let (vr,vi)=(self.re[v]*r-self.im[v]*m,self.re[v]*m+self.im[v]*r);let(ur,ui)=(self.re[u],self.im[u]);self.re[u]=ur+vr;self.im[u]=ui+vi;self.re[v]=ur-vr;self.im[v]=ui-vi;(r,m)=(r*wr-m*wi,r*wi+m*wr);}}len*=2;}
  std::array::from_fn(|i|{let mag=self.re[i].hypot(self.im[i])/N as f64;let smooth=0.06*self.previous[i]+0.94*mag;self.previous[i]=smooth;(20.*smooth.max(1e-8).log10()).clamp(-160.,30.) as f32})
 }
 pub fn packet(&mut self,b:&[u8])->Option<Vec<u8>>{
  if b.len()!=REQUEST||b[..4]!=[0;4]{return None}
  let id=u32::from_le_bytes(b[4..8].try_into().ok()?);let flags=u32::from_le_bytes(b[8..12].try_into().ok()?);if id==0||flags>1{return None}
  let mut pcm=[0.;N];for(i,x)in pcm.iter_mut().enumerate(){*x=f32::from_le_bytes(b[12+i*4..16+i*4].try_into().ok()?);if !x.is_finite()||x.abs()>16.{return None}}
  let start=std::time::Instant::now();let db=self.analyze(&pcm,flags==1);let us=start.elapsed().as_micros().min(u32::MAX as u128) as u32;
  let mut reply=Vec::with_capacity(RESPONSE);reply.extend_from_slice(&0_u32.to_le_bytes());reply.extend_from_slice(&id.to_le_bytes());reply.extend_from_slice(&us.to_le_bytes());for x in db{reply.extend_from_slice(&x.to_le_bytes())}Some(reply)
 }
}
#[cfg(test)]mod tests{
 use super::*;
 #[test]fn parity_against_independent_dft(){
  let mut a=Analyzer::new();
  for case in 0..5{
   let pcm=std::array::from_fn(|i|match case{0=>0.,1=>0.5,2=>(TAU*37.*i as f64/N as f64).sin() as f32,3=>if i==1024{1.}else{0.},_=>(TAU*31.3*i as f64/N as f64).sin() as f32*0.7});
   let out=a.analyze(&pcm,true);
   for k in [0,1,2,29,30,31,32,35,36,37,38,39,200,1023]{
    let(mut r,mut m)=(0.,0.);for(i,x)in pcm.iter().enumerate(){let w=0.42-0.5*(TAU*i as f64/N as f64).cos()+0.08*(2.*TAU*i as f64/N as f64).cos();let angle=-TAU*k as f64*i as f64/N as f64;r+=*x as f64*w*angle.cos();m+=*x as f64*w*angle.sin();}
    let expected=(20.*(0.94*r.hypot(m)/N as f64).max(1e-8).log10()).clamp(-160.,30.);assert!((out[k] as f64-expected).abs()<0.002,"{case}/{k}: {} vs {expected}",out[k]);
   }
  }
 }
 #[test]fn smoothing_and_packet_validation(){let mut a=Analyzer::new();let tone=std::array::from_fn(|i|(TAU*64.*i as f64/N as f64).sin() as f32);let first=a.analyze(&tone,true);let second=a.analyze(&[0.;N],false);assert!((second[64]-first[64]-20.*0.06_f32.log10()).abs()<0.001);let zero=a.analyze(&[0.;N],true);assert_eq!(zero[64],-160.);let mut b=vec![0;REQUEST];b[4]=1;assert_eq!(a.packet(&b).unwrap().len(),RESPONSE);b[12..16].copy_from_slice(&f32::NAN.to_le_bytes());assert!(a.packet(&b).is_none());assert!(a.packet(&b[..20]).is_none());}
}
