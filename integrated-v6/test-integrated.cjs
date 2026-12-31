const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const src=fs.readFileSync(__dirname+'/../desktop/assets/app.js','utf8');
let t=100,sock,calls=[];const audio={paused:false,ended:false},status={isConnected:true},canvas={width:720,height:720,style:{}};
class WS{constructor(){sock=this;this.bufferedAmount=0;this.packets=[]}send(b){this.packets.push(b);this.bufferedAmount=b.byteLength}close(){this.onclose?.()}}
const ctx=vm.createContext({performance:{now:()=>t},document:{hidden:false},audio,localAudio:audio,readingLyrics:()=>false,raveReduced:()=>false,relayRenderIsolation:'all',$:id=>id==='visualCanvas'?canvas:{hidden:false},raveHybridStates:new WeakMap(),raveCanvasContexts:new WeakMap(),raveGradientCache:new WeakMap(),raveHybridDispose:()=>{},haloPoints:()=>Array.from({length:192},()=>[0,0,.265,.48]),haloDisplayFreq:new Float32Array(512).fill(100),haloIntensity:()=>1.35,visualColor:[20,50,200],raveBass:.6,raveHigh:.1,heavyMotion:{pulse:.2,phase:.3,section:.4},raveClamp:x=>x,WebSocket:WS,ArrayBuffer,DataView,window:{pywebview:{api:{halo_live:(...a)=>{calls.push(a);return Promise.resolve({ok:true,pid:123,port:54321,token:'a'.repeat(43)})}}}},setInterval:()=>1,clearInterval:()=>{},startVisual:()=>{},status,ac:{currentTime:1,sampleRate:48000},analyser:{fftSize:2048,smoothingTimeConstant:.06,getFloatTimeDomainData:a=>a.fill(.25),getFloatFrequencyData:a=>a.fill(-60)}});
vm.runInContext(src.slice(src.indexOf('let relay25Session=null'),src.indexOf('function relayShowRenderDiagnostics(){')),ctx);
const run=s=>vm.runInContext(s,ctx);
function replyFFT(id){const b=new ArrayBuffer(4108),v=new DataView(b);v.setUint32(4,id,true);v.setUint32(8,73,true);for(let i=0;i<1024;i++)v.setFloat32(12+4*i,-60,true);sock.bufferedAmount=0;sock.onmessage({data:b})}
(async()=>{
 run('relay27FFT=true;relay27CompareFFT=true');await run('relay25Start(status,"socket-integrated")');sock.onopen();assert.equal(calls[0][0],'start-integrated');
 assert.equal(run('relay27FftSample(ac,analyser,100)'),null);
 const q=sock.packets[0],v=new DataView(q);assert.equal(q.byteLength,8204);assert.equal(v.getUint32(4,true),1);assert.equal(v.getUint32(8,true),1);assert.equal(v.getFloat32(12,true),.25);
 run('relay27FftSample(ac,analyser,101)');run('relay25Send([],true)');assert.equal(sock.packets.length,1);assert(run('relay25Session!==null'));
 t=110;replyFFT(1);assert.equal(run('relay27FftSample(ac,analyser,110).db[0]'),-60);assert.equal(run('relay25Session.fftComparison[0].rmse_db'),0);
 run('relay25Send([],true)');assert.equal(sock.packets.at(-1).byteLength,2088);
 const b=new ArrayBuffer(1548),a=new DataView(b);a.setUint32(0,1,true);for(let i=0;i<384;i++)a.setFloat32(12+i*4,.3,true);sock.bufferedAmount=0;sock.onmessage({data:b});
 assert.equal(run('relay27IntegratedReady()'),true);assert.equal(run('relay25ShouldSkip(false)'),false);assert.equal(canvas.width,720);
 assert.equal(run('relay25Session.integratedPoints.length'),384);
 t=145;run('relay27FftSample(ac,analyser,145)');assert.equal(new DataView(sock.packets.at(-1)).getUint32(4,true),2);
 run('relay27FftReset()');replyFFT(2);assert.equal(run('relay25Session.fftFrame'),null);assert.equal(run('relay27IntegratedReady()'),false);
 t=180;run('relay25Send([],true)');const a2=new DataView(b);a2.setUint32(0,2,true);sock.bufferedAmount=0;sock.onmessage({data:b});t=215;run('relay27FftSample(ac,analyser,215)');assert.equal(new DataView(sock.packets.at(-1)).getUint32(8,true),1);t=1800;assert.equal(run('relay27FftSample(ac,analyser,1800)'),null);assert.equal(run('relay25Session.fft'),false);assert.match(run('relay25Session.fftFailure'),/timed out/);
 sock.onclose();assert.equal(run('relay25Session'),null);assert.equal(calls.filter(c=>c[0]==='frame').length,0);
 console.log('Integrated mock: FFT wire, bounded request, parity metrics, epoch reset, timeout fallback, original canvas and zero Python frames passed');
})().catch(e=>{console.error(e);process.exitCode=1});
