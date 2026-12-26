const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const code=src.slice(src.indexOf('async function choose(t)'),src.indexOf('async function downloadOnly(t)'));
(async()=>{
 const calls=[];let playing;const t={id:'yt-abcdefghijk',youtubeId:'abcdefghijk'};
 const ctx=vm.createContext({prefs:{auto:true},current:null,liveId:null,loadedId:null,playToken:0,audio:{paused:true,readyState:0,hasAttribute(){return false},addEventListener(name,f){assert.equal(name,'playing');playing=f}},getCached(){return null},cancelRouteResume(){},closeVideo(){},networkAllowsDownload(){return true},confirmRelay(){return true},toast(){},saveTrack(t,manual,authorized){calls.push('save');assert.equal(authorized,true);return Promise.resolve()}});
 ctx.playOnline=async(t,repeat)=>{calls.push('stream');assert.equal(repeat,true);ctx.playToken++;ctx.current=t;ctx.liveId=ctx.loadedId=t.id};
 vm.runInContext(code,ctx);await ctx.choose(t);assert.deepEqual(calls,['stream']);playing();assert.deepEqual(calls,['stream','save']);
 calls.length=0;ctx.current=null;await ctx.choose(t);ctx.playToken++;playing();assert.deepEqual(calls,['stream']);
 calls.length=0;ctx.prefs.auto=false;ctx.current=null;ctx.playOnline=async()=>{calls.push('stream')};await ctx.choose(t);assert.deepEqual(calls,['stream']);
 console.log('Auto-cache starts after actual playback, not before; stale and manual routes passed');
})().catch(e=>{console.error(e);process.exitCode=1});

assert.match(src,/function bindAudioWarm/);assert.ok(src.includes("sessionStorage.getItem('relay-online-consent')"));assert.ok(!src.includes("window.addEventListener('load',()=>{if(prefs.recommendations&&navigator.onLine)fetchRecommendations()})"));
