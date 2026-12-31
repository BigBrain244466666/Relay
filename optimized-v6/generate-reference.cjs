const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const src=fs.readFileSync(__dirname+'/../desktop/assets/app.js','utf8');
const ctx=vm.createContext({prefs:{},window:{matchMedia:()=>({matches:false})},console});
vm.runInContext(src.slice(src.indexOf('// Relay Rave:'),src.indexOf('function visualTick(){')),ctx);
const cases=vm.runInContext(`
let seed26=42;function rng26(){seed26=(Math.imul(seed26,1664525)+1013904223)>>>0;return seed26/4294967296}
Array.from({length:40},(_,k)=>{
 const f=Float32Array.from({length:512},(_,i)=>k===0?0:k===1?255:k<8?(i===([2,8,85,430,511,120][k-2])?255:0):rng26()*255);
 const p=Float32Array.from([20,50,200,rng26(),rng26(),rng26(),.5+1.5*rng26(),rng26(),rng26()]);
 prefs.visualIntensity=p[6];heavyMotion.pulse=p[4];heavyMotion.phase=p[7];heavyMotion.section=p[8];
 const out=haloDominant(f,new Float32Array(512)),points=haloPoints(out,0,0,1,true,p[3]);
 return [...f,...p,...points.flatMap(v=>[v[2],v[3]])];
})
`,ctx);
const b=Buffer.alloc(cases.length*905*4);let pos=0;
for(const c of cases){assert.equal(c.length,905);for(const x of c){assert(Number.isFinite(x));b.writeFloatLE(x,pos);pos+=4}}
const target=__dirname+'/reference.bin';
if(process.argv.includes('--check'))assert(b.equals(fs.readFileSync(target)),'Reference mismatch');else fs.writeFileSync(target,b);
console.log(cases.length,'deterministic legacy JS contour reference cases,',b.length,'bytes');
