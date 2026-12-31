const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const src=fs.readFileSync(__dirname+'/../desktop/assets/app.js','utf8');
let time=100, calls=[],nextAck=0,pending=null,timer=null;
const canvas={width:720,height:720,style:{},dataset:{},cloneNode(){return this},replaceWith(){}};
const audio={paused:false,ended:false};
let status={isConnected:true,textContent:''};
const ctx=vm.createContext({
 performance:{now:()=>time},document:{hidden:false},audio,localAudio:audio,readingLyrics:()=>false,raveReduced:()=>false,relayRenderIsolation:'all',
 $:id=>id==='visualCanvas'?canvas:{hidden:false},raveHybridStates:new WeakMap(),raveCanvasContexts:new WeakMap(),raveGradientCache:new WeakMap(),raveHybridDispose:()=>{},
 haloPoints:()=>Array.from({length:192},()=>[0,0,.265,.48]),visualColor:[20,50,200],raveBass:.6,raveHigh:.1,heavyMotion:{pulse:.2},raveClamp:x=>x,
 window:{pywebview:{api:{halo_live:(...args)=>{calls.push(args);if(args[0]==='start')return Promise.resolve({ok:true,pid:123});if(args[0]==='stop')return Promise.resolve({ok:true});return new Promise(resolve=>{pending=()=>resolve({ok:true,ack:nextAck,dropped:0})})}}}},
 setInterval:f=>{timer=f;return 1},clearInterval:()=>{timer=null},startVisual:()=>{},status
});
vm.runInContext(src.slice(src.indexOf('let relay25Session=null'),src.indexOf('function relayShowRenderDiagnostics(){')),ctx);
const run=s=>vm.runInContext(s,ctx);
const settle=()=>new Promise(resolve=>setImmediate(resolve));
(async()=>{
 await run('relay25Start(status)');
 assert.equal(run('relay25ShouldSkip(false)'),false,'keep browser until ACK');
 run('relay25Send([],true)');await settle();assert.equal(calls.at(-1)[3].length,390);
 time+=35;run('relay25Send([],true)');assert.equal(calls.filter(c=>c[0]==='frame').length,1);
 nextAck=1;pending();await settle();
 assert.equal(run('relay25ShouldSkip(false)'),true);assert.equal(canvas.width,1);assert.equal(canvas.style.visibility,'hidden');
 time+=1600;assert.equal(run('relay25ShouldSkip(false)'),false);await settle();
 assert.equal(canvas.style.visibility,'');assert.equal(run('relay25Session'),null);assert.equal(timer,null);
 assert(calls.some(c=>c[0]==='stop'));
 await run('relay25Start(status)');audio.paused=true;timer();await settle();assert.equal(run('relay25Session'),null);
 assert(src.includes('if(!nativeOff){if(hybrid')&&src.includes("nativeOff?1:visualBackingDimension"));
 console.log('Live bridge mock: first ACK, bounded in-flight, release, stall and pause fallback passed');
})().catch(e=>{console.error(e);process.exitCode=1});
