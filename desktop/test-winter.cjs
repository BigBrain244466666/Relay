const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const ctx=vm.createContext({prefs:{},window:{},navigator:{onLine:true,connection:{}},document:{hidden:false},standaloneWeb:false,sessionStorage:{getItem:()=>false},validVideoId:id=>id.length===11,localAudio:{canPlayType:()=>true},cached:[],requests:[]});
vm.runInContext(src.slice(src.indexOf('function forgottenTracks('),src.indexOf('function renderRecommendations('))+
 src.slice(src.indexOf('let cacheSource='),src.indexOf('\n}',src.indexOf('function getCached('))+2)+
 src.slice(src.indexOf('let warmBusy='),src.indexOf('function bindAudioWarm(')),ctx);
const run=s=>vm.runInContext(s,ctx);
run("var day=86400000,now=day*45,t={id:'a',youtubeId:'abcde123456'},h={a:{track:t,favorite:true,played:now-15*day},b:{track:{id:'b'},favorite:true,played:now-day},c:{track:{id:'c'},played:now-17*day}},stats={tracks:{'track:c':{plays:4}}}");
assert.equal(run("forgottenTracks(stats,h,[],now).map(x=>x.t.id).join(',')"),"c,a");
run("var fetch=(url,o)=>{requests.push(url);return Promise.resolve({ok:true})};prepareOnline(t);sessionStorage.getItem=()=>true;navigator.connection.saveData=true;prepareOnline(t)");
assert.equal(ctx.requests.length,0);
run("navigator.connection.saveData=false;cached.push(t);prepareOnline(t);cached=[];prefs.quickStart=false;prepareOnline(t)");
assert.equal(ctx.requests.length,0);
run("prefs.quickStart=true;prepareOnline(t);prepareOnline(t)");
assert.deepEqual(ctx.requests,['/api/stream-warm']);
run("cached=[t]");assert.equal(run("getCached('a')"),ctx.t);
run("cached=[{id:'b'}]");assert.equal(run("getCached('a')"),undefined);
console.log("Forgotten tracks, consent, Data Saver, disabled quick start, single-flight and cache invalidation passed");
