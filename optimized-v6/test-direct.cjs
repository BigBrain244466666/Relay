const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const src=fs.readFileSync(__dirname+'/../desktop/assets/app.js','utf8');
let t=100,calls=[],sock;const audio={paused:false,ended:false},status={isConnected:true},canvas={width:720,height:720,style:{}};
class WS{constructor(url){assert(url.startsWith('ws://127.0.0.1:54321/'));sock=this;this.bufferedAmount=0;this.packets=[]}send(b){this.packets.push(b)}close(){this.onclose?.()}}
const ctx=vm.createContext({performance:{now:()=>t},document:{hidden:false},audio,localAudio:audio,readingLyrics:()=>false,raveReduced:()=>false,relayRenderIsolation:'all',$:id=>id==='visualCanvas'?canvas:{hidden:false},raveHybridStates:new WeakMap(),raveCanvasContexts:new WeakMap(),raveGradientCache:new WeakMap(),raveHybridDispose:()=>{},haloPoints:()=>Array.from({length:192},()=>[0,0,.265,.48]),haloDisplayFreq:new Float32Array(512).fill(100),haloIntensity:()=>1.35,visualColor:[20,50,200],raveBass:.6,raveHigh:.1,heavyMotion:{pulse:.2,phase:.3,section:.4},raveClamp:x=>x,WebSocket:WS,ArrayBuffer,DataView,window:{pywebview:{api:{halo_live:(...a)=>{calls.push(a);return Promise.resolve({ok:true,pid:123,port:54321,token:'a'.repeat(43)})}}}},setInterval:()=>1,clearInterval:()=>{},startVisual:()=>{},status});
vm.runInContext(src.slice(src.indexOf('let relay25Session=null'),src.indexOf('function relayShowRenderDiagnostics(){')),ctx);
const run=s=>vm.runInContext(s,ctx);
(async()=>{
for(const [mode,length] of [['socket-contour',1564],['socket-spectrum',2088]]){
 await run('relay25Start(status,'+JSON.stringify(mode)+')');sock.onopen();
 assert.equal(run('relay25ShouldSkip(false)'),false);
 run('relay25Send([],true)');assert.equal(sock.packets[0].byteLength,length);
 assert.equal(new DataView(sock.packets[0]).getUint32(0,true),1);
 t+=35;run('relay25Send([],true)');assert.equal(sock.packets.length,1);
 const ack=new ArrayBuffer(12);new DataView(ack).setUint32(0,1,true);sock.onmessage({data:ack});
 assert.equal(run('relay25ShouldSkip(false)'),true);
 t+=35;run('relay25Send([],true)');assert.equal(sock.packets.length,2);
 sock.onclose();assert.equal(run('relay25Session'),null);assert.equal(canvas.style.visibility,'');
}
assert.equal(calls.filter(c=>c[0]==='frame').length,0);assert.equal(calls.filter(c=>c[0]==='start-direct').length,2);
console.log('Direct binary modes: packet sizes, single in-flight, ACK-gated hiding, fallback and zero Python frame calls passed');
})().catch(e=>{console.error(e);process.exitCode=1});
