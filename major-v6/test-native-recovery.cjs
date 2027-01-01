const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const src=fs.readFileSync(__dirname+'/../desktop/assets/app.js','utf8');
const hook=src.slice(src.indexOf('// Alpha 2.9: explicitly'),src.indexOf('/* Alpha 2.7.1: isolated'));
const wait=()=>new Promise(setImmediate);
(async()=>{
 const audio={paused:false,pause(){this.paused=true},addEventListener(){}};
 const window={addEventListener(){}};let mode='missing',calls=[],alive=false;
 const ctx=vm.createContext({window,audio,localAudio:audio,directAudio:{addEventListener(){}},document:{addEventListener(){}},location:{search:'?autoBenchmark=1'},URLSearchParams,performance:{now:()=>1000},setTimeout:()=>1,clearTimeout(){},$:()=>({hidden:true})});
 vm.runInContext(hook,ctx);
 window.relay30Preflight();await wait();assert.equal(window.relay30PreflightStatus().state,'failed');assert(!window.relay29NativeActive);assert(!audio.paused);
 await assert.rejects(window.relay30AutoStart(),/bridge method missing/);await window.relay30AutoStop();assert(!window.relay29NativeActive);
 window.pywebview={api:{native_output:async(action)=>{
  calls.push(action);
  if(action==='available')return {ok:true,available:mode!=='missing',reason:'missing executable'};
  if(action==='start'){if(mode==='fail')return {ok:false,error:'injected launch failure',session_alive:false};alive=true;return {ok:true,paused:true,playing:false,duration:85,helper_pid:77}}
  if(action==='stop'){alive=false;return {ok:true}}
  if(action==='resume'&&mode==='resumeFail')return {ok:false,error:'injected resume failure',session_alive:true};
  return {ok:true}
 }}};
 await assert.rejects(window.relay30AutoStart(),/missing executable/);assert(!window.relay29NativeActive);assert(!calls.includes('start'));
 mode='fail';await assert.rejects(window.relay30AutoStart(),/injected launch/);assert(!window.relay29NativeActive);await window.relay30AutoStop();
 mode='resumeFail';await assert.rejects(window.relay30AutoStart(),/injected resume/);assert(!alive&&!window.relay29NativeActive);
 mode='ok';window.relay30Preflight();await wait();assert.equal(window.relay30PreflightStatus().state,'passed');assert(!alive&&!window.relay29NativeActive);
 await window.relay30AutoStart();assert(alive&&window.relay29NativeActive);await window.relay30AutoStop();assert(!alive&&!window.relay29NativeActive);
 console.log('Actual native controller: missing bridge, missing helper, failed launch, failed resume, preflight and recovery passed');
})().catch(e=>{console.error(e);process.exitCode=1});
