const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const src=fs.readFileSync(__dirname+'/../desktop/assets/app.js','utf8');
const code=src.slice(src.indexOf('// Alpha 2.9: explicitly'),src.indexOf('/* Alpha 2.7.1: isolated'));
(async()=>{
 let fail=false, calls=[],btn,dialog,plays=0,guardChecks=0;
 const local={paused:false,currentTime:2,src:'http://localhost:8765/api/local-audio?id=t',pause(){this.paused=true},addEventListener(){}};
 const panel={append(b){btn=b},close(){}};
 const win={pywebview:{api:{native_output:async(action,value)=>{
   calls.push(action);if(action==='available')return {ok:true,available:true};
   if(action==='start'){assert(local.paused);assert(win.relay29NativeActive);guardChecks++;if(fail)return {ok:false,error:'injected'};}
   return {ok:true,position:2,duration:100,playing:action==='resume'};
 }}},addEventListener(){}};
 const document={body:{append(){}},getElementById:id=>btn?.id===id?btn:null,addEventListener(){},createElement(tag){
  if(tag==='button')return {};
  const nodes=new Map(),events={};dialog={open:false,querySelector(k){if(!nodes.has(k))nodes.set(k,{});return nodes.get(k)},addEventListener(k,f){events[k]=f},showModal(){this.open=true},close(){this.open=false;events.close?.()},remove(){}};return dialog;
 }};
 const ctx={window:win,document,URL,URLSearchParams,performance:{now:()=>1000},location:{href:'http://localhost:8765/',origin:'http://localhost:8765'},current:{id:'t'},audio:local,localAudio:local,directAudio:{addEventListener(){}},loadedId:'t',liveId:null,powerHold:false,$:id=>id==='visualMoreDialog'?panel:{hidden:true},confirm:()=>true,toast(){},levelGeneration:0,visualFrame:0,cancelAnimationFrame(){},releaseVisualSurfaces(){},fmt:String,setTimeout:()=>1,clearTimeout(){},playAudio(){assert(!win.relay29NativeActive);assert.equal(calls.at(-1),'stop');plays++;local.paused=false}};
 vm.createContext(ctx);vm.runInContext(code,ctx);await new Promise(setImmediate);
 assert(btn);await btn.onclick();assert(win.relay29NativeActive);await dialog.querySelector('[data-return]').onclick();assert(!win.relay29NativeActive);assert.equal(plays,1);
 fail=true;await btn.onclick();assert(!win.relay29NativeActive);assert.equal(plays,2);assert.equal(guardChecks,2);
 console.log('Native UI: pauses before start, returns only after confirmed stop, failed start falls back');
})().catch(e=>{console.error(e);process.exitCode=1});
