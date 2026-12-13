const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const source=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const snippet=source.slice(source.indexOf('// Official YouTube player:'),source.indexOf('// Keep one streaming attempt'));
const elements={};let toasts=[],revoked=[],stops=0;
function node(){return {open:false,children:[],attributes:{},events:{},replaceChildren(){this.children=[]},append(x){this.children.push(x)},showModal(){this.open=true},close(){this.open=false;this.events.close?.()},setAttribute(k,v){this.attributes[k]=v},addEventListener(k,v){this.events[k]=v}}}
function el(){return {paused:false,src:'audio',pause(){this.paused=true},removeAttribute(k){delete this[k]},load(){this.loaded=true}}}
const context={ $:id=>elements[id]??=node(),document:{createElement:()=>node()},navigator:{onLine:true},localAudio:el(),directAudio:el(),job:{manual:true},cancelAutoDownloads(){if(!context.job?.manual)stops++},resetSeek(){},cancelRouteResume(){},savePosition(){},playToken:1,onlineAttempt:{},loadedId:'old',pendingResume:20,liveId:'old',objectUrl:'blob:old',URL:{revokeObjectURL:x=>revoked.push(x)},updatePlayer(){},toast:x=>toasts.push(x)};
const c=vm.createContext(context);vm.runInContext(snippet,c);
const run=s=>vm.runInContext(s,c);
assert.equal(run('validVideoId("abcDEF_12-3")'),true);
for(const bad of ['bad','https://youtube.com','abcDEF_12-3?x=1',null])assert.equal(run(`validVideoId(${JSON.stringify(bad)})`),false);
assert.throws(()=>run('videoEmbedUrl("../../oops")'));
run('openVideo({youtubeId:"abcDEF_12-3",title:"First video"})');
assert.equal(elements.videoDialog.open,true);assert.equal(elements.videoFrameHost.children.length,1);let frame=elements.videoFrameHost.children[0];assert.equal(frame.src,'https://www.youtube.com/embed/abcDEF_12-3?autoplay=1&playsinline=1&controls=1');assert.equal(frame.referrerPolicy,'strict-origin-when-cross-origin');assert.ok(frame.attributes.allow.includes('autoplay'));assert.equal(context.playToken,2);assert.equal(context.onlineAttempt,null);assert.equal(context.localAudio.paused,true);assert.equal(context.directAudio.paused,true);assert.equal(context.localAudio.src,undefined);assert.deepEqual(revoked,['blob:old']);assert.equal(stops,0);
run('openVideo({youtubeId:"01234567890",title:"Second video"})');assert.equal(elements.videoFrameHost.children.length,1);assert.ok(elements.videoFrameHost.children[0].src.includes('01234567890'));
let prevented=false;elements.videoDialog.events.cancel({preventDefault(){prevented=true}});assert.equal(prevented,true);assert.equal(elements.videoDialog.open,false);assert.equal(elements.videoFrameHost.children.length,0);
context.navigator.onLine=false;run('openVideo({youtubeId:"abcDEF_12-3"})');assert.equal(elements.videoDialog.open,false);assert.match(toasts.at(-1),/internet/);
context.navigator.onLine=true;run('openVideo({youtubeId:"bad"})');assert.equal(elements.videoDialog.open,false);assert.match(toasts.at(-1),/valid/);
console.log('Embedded video lifecycle, URL validation, audio isolation, offline handling and manual download protection passed.');
