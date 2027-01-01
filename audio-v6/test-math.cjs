const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),{performance}=require('node:perf_hooks');
const src=fs.readFileSync(__dirname+'/../desktop/assets/app.js','utf8');
const ctx=vm.createContext({prefs:{},window:{matchMedia:()=>({matches:false})},console});
vm.runInContext(src.slice(src.indexOf('// Relay Rave:'),src.indexOf('function visualTick(){')),ctx);
const counts=vm.runInContext(`
let seed28=728;function random28(){seed28=(Math.imul(seed28,1664525)+1013904223)>>>0;return seed28/4294967296}
let n28=0,b28=0;
for(const n of [0,1,3,4,32,85,128,512,1024,2048]){
 for(let k=0;k<80;k++){
  const f=Float32Array.from({length:n},()=>random28()*255),bass=random28(),live=k%9!==0;
  heavyMotion.pulse=random28();heavyMotion.section=random28();heavyMotion.phase=random28();prefs.visualIntensity=.5+random28()*1.5;
  relay28Enabled=false;const a=haloPoints(f,0,0,100,live,bass).map(x=>x.slice());
  relay28Enabled=true;const b=haloPoints(f,0,0,100,live,bass);
  for(let i=0;i<192;i++)for(let j=0;j<4;j++)if(!Object.is(a[i][j],b[i][j]))throw Error('geometry mismatch '+n+'/'+k+'/'+i+'/'+j);
  n28++;
 }
}
function baselineStep28(source,dest,ranges,sr,fft,dt){
 for(let i=0;i<dest.length;i++){const f=Math.min(source.length-1,i*48000/sr*fft/2048),k=Math.floor(f),v0=Math.max(0,Math.min(255,(source[k]+85)*255/73)),v1=Math.max(0,Math.min(255,(source[Math.min(k+1,source.length-1)]+85)*255/73)),v=255*sectionSpectrum(ranges[i],(v0+(v1-v0)*(f-k))/255,dt);dest[i]+=(v-dest[i])*(1-Math.exp(-dt*(v>dest[i]?55:15)));}
}
for(const n of [128,512,1024,2048])for(const sr of [22050,44100,48000,96000]){
 const a=new Float32Array(512),b=new Float32Array(512),ra=Array.from({length:512},()=>({})),rb=Array.from({length:512},()=>({}));
 for(let t=0;t<80;t++){
  const f=Float32Array.from({length:n},()=>-110+random28()*105),dt=t===0?0:random28()*.07;
  baselineStep28(f,a,ra,sr,n*2,dt);relay28SpectrumStep(f,b,rb,sr,n*2,dt);
  for(let i=0;i<512;i++)if(!Object.is(a[i],b[i])||!Object.is(ra[i].lo,rb[i].lo)||!Object.is(ra[i].hi,rb[i].hi))throw Error('spectrum mismatch '+n+'/'+sr+'/'+t+'/'+i);
  b28++;
 }
}
[n28,b28]
`,ctx);
assert.equal(counts[0],800);assert.equal(counts[1],1280);
console.log('Exact parity:',counts[0],'192-point contours,',counts[1],'stateful 512-bin spectrum steps');
// Direct V8 microbenchmark (no VM property lookup in hot loops).
const start=src.indexOf('function haloIntensity'),end=src.indexOf('function haloPath',start);
const width=src.slice(src.indexOf('function haloWidthFactor'),src.indexOf('// Fill a variable-width annulus'));
const levels=src.slice(src.indexOf('function sectionLevel'),src.indexOf('function sectionSpectrum'))+src.slice(src.indexOf('function sectionSpectrum'),src.indexOf('\n',src.indexOf('function sectionSpectrum')));
const make=new Function('function raveClamp(x){return Math.max(0,Math.min(1,x))} const prefs={visualIntensity:1.35},heavyMotion={pulse:.5,phase:.3,section:.4};'+levels+'\n'+src.slice(start,end)+width+';return {points:haloPoints,opt:relay28SpectrumStep, toggle:v=>relay28Enabled=v,sectionSpectrum};');
const api=make(),input=Array.from({length:128},(_,k)=>Float32Array.from({length:512},(_,i)=>127+127*Math.sin(i*k+1)));
function geom(enabled){api.toggle(enabled);const t=performance.now();for(let i=0;i<5000;i++)api.points(input[i%128],0,0,512,true,.5);return performance.now()-t}
geom(false);geom(true);const results=[];for(let i=0;i<5;i++){if(i%2){const b=geom(true);results.push([geom(false),b])}else results.push([geom(false),geom(true)])}
console.log('Geometry kernel only, 5000 calls/batch, legacy/optimized ms:',JSON.stringify(results));
const baselineCode=src.slice(src.indexOf('function sectionLevel'),src.indexOf('function sectionSpectrum'))+src.slice(src.indexOf('function sectionSpectrum'),src.indexOf('\n',src.indexOf('function sectionSpectrum')));
const baseline=new Function('function raveClamp(x){return Math.max(0,Math.min(1,x))}'+baselineCode+`
return function(source,dest,ranges,sr,fft,dt){
for(let i=0;i<dest.length;i++){const f=Math.min(source.length-1,i*48000/sr*fft/2048),k=Math.floor(f),v0=Math.max(0,Math.min(255,(source[k]+85)*255/73)),v1=Math.max(0,Math.min(255,(source[Math.min(k+1,source.length-1)]+85)*255/73)),v=255*sectionSpectrum(ranges[i],(v0+(v1-v0)*(f-k))/255,dt);dest[i]+=(v-dest[i])*(1-Math.exp(-dt*(v>dest[i]?55:15)));}
}`)();
const db=Array.from({length:128},(_,k)=>Float32Array.from({length:1024},(_,i)=>-60+45*Math.sin(i*k+1)));
function spect(f){const dest=new Float32Array(512),rs=Array.from({length:512},()=>({}));const t=performance.now();for(let i=0;i<5000;i++)f(db[i%128],dest,rs,48000,2048,1/60);return performance.now()-t}
spect(baseline);spect(api.opt);const st=[];for(let i=0;i<5;i++){if(i%2){const b=spect(api.opt);st.push([spect(baseline),b])}else st.push([spect(baseline),spect(api.opt)])}
console.log('Spectrum kernel only, 5000 calls/batch, legacy/optimized ms:',JSON.stringify(st));
