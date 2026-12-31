const assert=require('node:assert/strict'),fs=require('fs'),vm=require('vm');
const {performance}=require('node:perf_hooks');
const src=fs.readFileSync(__dirname+'/../desktop/assets/app.js','utf8');
const ctx=vm.createContext({prefs:{},window:{matchMedia:()=>({matches:false})},console});
vm.runInContext(src.slice(src.indexOf('// Relay Rave:'),src.indexOf('function visualTick(){')),ctx);
const result=vm.runInContext(`
let seed24=42;function random24(){seed24=(Math.imul(seed24,1664525)+1013904223)>>>0;return seed24/4294967296}
let cases24=0;for(const n of [0,1,84,85,86,128,512,1024]){
 for(let k=0;k<100;k++){const a=Float32Array.from({length:n},()=>random24()*255),b=new Float32Array(n),c=new Float32Array(n);
 haloDominant(a,b);relay24DominantFast(a,c);if(!b.every((x,i)=>Object.is(x,c[i])))throw Error('contour mismatch '+n);cases24++;}
}
cases24
`,ctx);
assert.equal(result,800);
// Direct V8 microbench (not a VM global lookup benchmark).
const begin=src.indexOf('function relay24DominantFast('),end=src.indexOf('function haloRadius(',begin);
const [original,fast]=new Function('function raveClamp(x){return Math.max(0,Math.min(1,x))}'+src.slice(begin,end)+';return [haloDominant,relay24DominantFast]')();
const corpus=Array.from({length:128},(_,k)=>Float32Array.from({length:512},(_,i)=>127+127*Math.sin(i*k+1))),out=new Float32Array(512);
function batch(f){const t=performance.now();for(let i=0;i<10000;i++)f(corpus[i%128],out);return performance.now()-t}
batch(original);batch(fast);
const times=[];for(let i=0;i<5;i++){if(i%2){const f=batch(fast);times.push([batch(original),f])}else times.push([batch(original),batch(fast)])}
console.log('800 exact Float32 comparisons passed; 10000 calls per batch, original/experimental ms:',JSON.stringify(times));
const pctx=vm.createContext({
 performance:{now:()=>1000,memory:{usedJSHeapSize:42,totalJSHeapSize:84}},
 document:{hidden:false},audio:{paused:false},visualClockFrames:[{db:new Float32Array(1024),bytes:new Uint8Array(1024)}],
 haloDisplayFreq:new Float32Array(512),haloFiltered:new Float32Array(512),paletteCache:new Map(),
 room:{buffer:{length:48000,numberOfChannels:2}},raveStageBackend:'hybrid-webgl2',relay24FastContour:false,
 raveBass:.4,raveHigh:.3,heavyMotion:{pulse:.2},raveClamp:x=>Math.min(1,Math.max(0,x)),
 relayRenderIsolation:'all',visualColor:[1,2,3],haloPointBuffer:Array.from({length:192},()=>[0,0,.265,.48]),
 $:()=>({width:800,height:600}),setInterval:()=>7,clearInterval:id=>{assert.equal(id,7);pctx.cleared=true}
});
vm.runInContext(src.slice(src.indexOf('let relay24Probe=null;'),src.indexOf('function relayShowRenderDiagnostics(){')),pctx);
vm.runInContext('relay24Start(true);relay24Record(990,.016,1,800,600,true,false)',pctx);
assert.equal(vm.runInContext('relay24Probe.samples[0].fft_bytes',pctx),5120);
assert.equal(vm.runInContext('relay24Probe.samples[0].canvas_rgba_estimate_bytes',pctx),3840000);
assert.equal(vm.runInContext('relay24Probe.frames[0].points.length',pctx),192);
assert.equal(vm.runInContext('relay24Probe.frame_metrics.length',pctx),1);
vm.runInContext('relay24Stop()',pctx);assert(pctx.cleared);assert.equal(vm.runInContext('relay24Probe',pctx),null);
assert(src.includes("a.frames.length>=100")&&src.includes("a.frame_metrics.length<12000")&&src.includes("session.samples.length>=180"));
assert(src.includes("relay24Stop();relay24FastContour=false;finish()"));
console.log('Profile guard and cleanup contract passed');
