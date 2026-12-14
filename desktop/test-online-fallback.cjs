const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const text=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const snippet=text.slice(text.indexOf('let onlineAttempt=null;'),text.indexOf('function loadAudio('));
async function test(code,stale=false){let plays=0,attempts=[],messages=[],release;const el={src:'',getAttribute(){return this.src},pause(){},load(){},play(){plays++;return Promise.resolve()}};
 const ctx=vm.createContext({audio:el,localAudio:el,levelGeneration:0,powerHold:false,current:{id:'x'},liveId:'x',playToken:1,prefs:{rate:1},resumeVisualAudio(){},cancelRouteResume(){},toast(m){messages.push(m)},$:()=>({}),AbortController,setTimeout,clearTimeout,fetch:()=>new Promise(r=>{release=()=>r({ok:true,json:async()=>code?{code,error:'source blocked'}:{}})}),playOnline(){}});
 vm.runInContext(snippet+';onlineAttempt={id:"x",token:1,base:"/api/stream?x=1",status:"/api/stream-status?x=1"};startOnlineAttempt(onlineAttempt,"webm")',ctx);
 const p=vm.runInContext('handleOnlineFailure(onlineAttempt)',ctx);await vm.runInContext('handleOnlineFailure(onlineAttempt)',ctx);if(stale)ctx.playToken=2;release();await p;
 assert.equal(el.src.includes('format=mp3'),!code&&!stale);assert.equal(plays,!code&&!stale?2:1);
 if(!code&&!stale){const p2=vm.runInContext('handleOnlineFailure(onlineAttempt)',ctx);release();await p2;assert.equal(plays,2);assert.match(messages.at(-1),/MP3 mode/)}
}
(async()=>{await test(null);await test('access_denied');await test('rate_limited');await test(null,true);console.log('4 browser-controller fallback tests passed')})().catch(e=>{console.error(e);process.exitCode=1});
