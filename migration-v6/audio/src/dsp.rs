use std::sync::{Arc,atomic::{AtomicU32,AtomicU64,Ordering}};
use rodio::Source;
use std::time::Duration;
const RING:usize=8192;
pub const FFT:usize=2048;
#[derive(Debug)]
pub struct Tap{samples:[AtomicU32;RING],seq:AtomicU64,epoch:AtomicU64,pub rate:u32}
impl Tap{
 pub fn new(rate:u32)->Self{Self{samples:std::array::from_fn(|_|AtomicU32::new(0)),seq:AtomicU64::new(0),epoch:AtomicU64::new(0),rate}}
 fn push(&self,v:f32){let n=self.seq.load(Ordering::Relaxed);self.samples[n as usize%RING].store(v.to_bits(),Ordering::Relaxed);self.seq.store(n+1,Ordering::Release)}
 fn reset(&self){self.epoch.fetch_add(1,Ordering::AcqRel);self.seq.store(0,Ordering::Release);self.epoch.fetch_add(1,Ordering::Release);}
 pub fn snapshot(&self)->Option<(u64,u64,[f32;FFT])>{
  let e=self.epoch.load(Ordering::Acquire);if e%2!=0{return None}
  let n=self.seq.load(Ordering::Acquire);if n<FFT as u64{return None}
  let a=std::array::from_fn(|i|f32::from_bits(self.samples[(n as usize-FFT+i)%RING].load(Ordering::Relaxed)));
  let after=self.seq.load(Ordering::Acquire);
  if self.epoch.load(Ordering::Acquire)!=e||after<n||after-n>(RING-FFT) as u64{return None}
  Some((e,n,a))
 }
}
#[derive(Clone,Copy,Debug)]
pub struct Params{pub gain:f32,pub bass:f32,pub treble:f32,pub width:f32,pub reverb:f32}
impl Default for Params{fn default()->Self{Self{gain:1.,bass:1.,treble:1.,width:1.,reverb:0.}}}
pub struct Controls{seq:AtomicU64,values:[AtomicU32;5]}
impl Controls{
 pub fn new()->Self{Self{seq:AtomicU64::new(0),values:std::array::from_fn(|i|AtomicU32::new((if i==4{0_f32}else{1_f32}).to_bits()))}}
 pub fn set(&self,p:Params){self.seq.fetch_add(1,Ordering::AcqRel);for (a,v) in self.values.iter().zip([p.gain,p.bass,p.treble,p.width,p.reverb]){a.store(v.to_bits(),Ordering::Relaxed)}self.seq.fetch_add(1,Ordering::Release);}
 fn read(&self,previous:Params)->Params{let a=self.seq.load(Ordering::Acquire);if a%2!=0{return previous}let v:[f32;5]=std::array::from_fn(|i|f32::from_bits(self.values[i].load(Ordering::Relaxed)));if self.seq.load(Ordering::Acquire)!=a{return previous}Params{gain:v[0],bass:v[1],treble:v[2],width:v[3],reverb:v[4]}}
}
pub struct Processor{low:[f32;8],high:[f32;8],delay:Vec<f32>,cursor:usize,channels:usize,low_a:f32,high_a:f32}
impl Processor{
 pub fn new(rate:u32,channels:usize)->Self{
  let n=channels.clamp(1,8);let rate=rate.clamp(8000,192000) as f32;
  Self{low:[0.;8],high:[0.;8],delay:vec![0.;((rate*0.047) as usize).max(1)*n],cursor:0,channels:n,low_a:1.-(-std::f32::consts::TAU*180./rate).exp(),high_a:1.-(-std::f32::consts::TAU*3500./rate).exp()}
 }
 fn reset(&mut self){self.low.fill(0.);self.high.fill(0.);self.delay.fill(0.);self.cursor=0;}
 pub fn frame(&mut self,frame:&mut [f32],p:Params){
  for (c,x) in frame.iter_mut().enumerate(){
   let v=if x.is_finite(){*x}else{0.};
   self.low[c]+=(v-self.low[c])*self.low_a;self.high[c]+=(v-self.high[c])*self.high_a;
   let eq=v+(p.bass-1.)*self.low[c]+(p.treble-1.)*(v-self.high[c]);
   let at=self.cursor+c;let echo=self.delay[at];self.delay[at]=(eq+echo*0.35).clamp(-2.,2.);
   *x=(eq+echo*p.reverb*0.35)*p.gain;
  }
  self.cursor=(self.cursor+self.channels)%self.delay.len();
  if frame.len()==2{let mid=(frame[0]+frame[1])*0.5;let side=(frame[0]-frame[1])*0.5*p.width;frame[0]=mid+side;frame[1]=mid-side}
  // Sample peak ceiling, not a lookahead/true-peak compressor.
  for v in frame {*v=v.clamp(-0.98,0.98)}
 }
}
pub struct DspSource<S>{inner:S,proc:Processor,controls:Arc<Controls>,tap:Arc<Tap>,params:Params,frame:[f32;8],at:usize,len:usize,counter:u32}
impl<S:Source<Item=f32>> DspSource<S>{
 pub fn new(inner:S,controls:Arc<Controls>,tap:Arc<Tap>)->Self{let proc=Processor::new(inner.sample_rate(),inner.channels() as usize);Self{inner,proc,controls,tap,params:Params::default(),frame:[0.;8],at:0,len:0,counter:0}}
}
impl<S:Source<Item=f32>> Iterator for DspSource<S>{
 type Item=f32;
 fn next(&mut self)->Option<f32>{
  if self.at>=self.len{
   let channels=self.inner.channels() as usize;
   if channels==0||channels>8||channels!=self.proc.channels||self.inner.sample_rate()!=self.tap.rate{return self.inner.next().map(|v|if v.is_finite(){v.clamp(-0.98,0.98)}else{0.})}
   self.at=0;self.len=0;
   for i in 0..channels{if let Some(v)=self.inner.next(){self.frame[i]=v;self.len+=1}else{break}}
   if self.len==0{return None}
   if self.counter%64==0{self.params=self.controls.read(self.params)}self.counter=self.counter.wrapping_add(1);
   self.proc.frame(&mut self.frame[..self.len],self.params);
   self.tap.push(self.frame[..self.len].iter().sum::<f32>()/self.len as f32);
  }
  let v=self.frame[self.at];self.at+=1;Some(v)
 }
}
impl<S:Source<Item=f32>> Source for DspSource<S>{
 fn current_frame_len(&self)->Option<usize>{self.inner.current_frame_len().map(|n|n.saturating_add(self.len-self.at))}
 fn channels(&self)->u16{self.inner.channels()}
 fn sample_rate(&self)->u32{self.inner.sample_rate()}
 fn total_duration(&self)->Option<Duration>{self.inner.total_duration()}
 fn try_seek(&mut self,pos:Duration)->Result<(),rodio::source::SeekError>{self.inner.try_seek(pos)?;self.at=0;self.len=0;self.proc.reset();self.tap.reset();Ok(())}
}
#[cfg(test)]mod tests{
 use super::*;
 #[test]fn neutral_width_gain_and_ceiling(){let mut p=Processor::new(48000,2);let mut f=[0.25,-0.5];p.frame(&mut f,Params::default());assert!((f[0]-0.25).abs()<1e-6&&(f[1]+0.5).abs()<1e-6);let mut f=[0.5,-0.5];p.frame(&mut f,Params{width:0.,..Params::default()});assert_eq!(f,[0.,0.]);let mut f=[1.,-1.];p.frame(&mut f,Params{gain:2.,..Params::default()});assert_eq!(f,[0.98,-0.98]);}
 #[test]fn echo_and_reset(){let mut p=Processor::new(48000,1);let mut f=[0.5];let cfg=Params{reverb:1.,..Params::default()};p.frame(&mut f,cfg);let mut tail=0.;for _ in 0..3000{let mut f=[0.];p.frame(&mut f,cfg);tail+=f[0].abs()}assert!(tail>0.1);p.reset();let mut f=[0.];p.frame(&mut f,cfg);assert_eq!(f,[0.]);}
 #[test]fn ring_wrap_and_reset(){let t=Tap::new(48000);for i in 0..20000{t.push(i as f32)}let (_,n,a)=t.snapshot().unwrap();assert_eq!(n,20000);assert_eq!(a[0],17952.);assert_eq!(a[2047],19999.);t.reset();assert!(t.snapshot().is_none());}
}
