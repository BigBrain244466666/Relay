const vm=require("node:vm"),assert=require("node:assert/strict"),src=require("node:fs").readFileSync(__dirname+"/assets/app.js","utf8");
const g={beginPath(){},moveTo(){},lineTo(){},stroke(){}};
const ctx=vm.createContext({g,visualMotionFreq:new Float32Array(1024),freq:new Uint8Array(1024).fill(255),raveClamp:n=>Math.min(1,Math.max(0,n)),currentStyle:()=>"mirror",haloIntensity:()=>1.35,raveMotionDisabled:()=>false,raveBass:0,raveHigh:0,raveCachedGradient:()=>"",raveColor:()=>"",lastSpectrumFrame:-1,bandLengths:new Float32Array(48)});
const line=prefix=>src.split("\n").find(t=>t.startsWith(prefix));
vm.runInContext([line('function sectionLevel('),line('function sectionSpectrum('),line('const displayRanges='),src.slice(src.indexOf('function drawBands('),src.indexOf('function drawRaveStage('))].join("\n"),ctx);
function frame(i){ctx.t=i/60;vm.runInContext('drawBands(g,0,0,400,[1,2,3],freq,true,t)',ctx)}
for(let i=0;i<280;i++){
 for(let k=0;k<1024;k++)ctx.visualMotionFreq[k]=-21+6*Math.sin(k*.14+i*.09);
 frame(i)
}
const range=Math.max(...ctx.bandLengths)-Math.min(...ctx.bandLengths);
assert.ok(range>.25 && Math.max(...ctx.bandLengths)<1);
ctx.visualMotionFreq.fill(-Infinity);for(let i=280;i<340;i++)frame(i);
assert.ok(Math.max(...ctx.bandLengths)<.001);
console.log("Loud-section Mirror response and decay passed",range);
