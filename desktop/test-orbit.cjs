const {readFileSync}=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const src=readFileSync(__dirname+'/assets/app.js','utf8');
const offsets=[],lengths=[],bands=new Float32Array(48),noop=()=>{};
const g={beginPath:noop,stroke:noop,moveTo(x,y){offsets.push(Math.hypot(x,y))},lineTo(x,y){lengths.push(Math.hypot(x,y)-offsets.at(-1))}};
const ctx=vm.createContext({g,bandLengths:bands,raveGlow:noop,raveCircle:noop,raveColor:noop,raveClamp:x=>Math.max(0,Math.min(1,x))});
vm.runInContext(src.slice(src.indexOf('const orbitUnit='),src.indexOf('function drawBands(')),ctx);
function frame(hit){offsets.length=lengths.length=0;vm.runInContext('drawOrbit(g,0,0,500,[210,140,30],'+hit+',1)',ctx)}
frame(0);
assert.equal(lengths.length,96);
assert.ok(lengths.every(n=>Math.abs(n-6.5)<.001));
bands[4]=.93;frame(.9);
assert.ok(lengths[4]>lengths[3]*4);
assert.ok(lengths.every((n,i)=>Math.abs(n-lengths[(i+48)%96])<.001));
assert.ok(offsets.every((r,i)=>Number.isFinite(r)&&r+lengths[i]<250));
console.log('Orbit rest, peak response, symmetry and radius passed');
