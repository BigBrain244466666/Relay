let importedOrders=Object.create(null);try{Object.assign(importedOrders,JSON.parse(localStorage.getItem('relay-import-orders')||'{}')||{})}catch{}
'use strict';
const $=id=>document.getElementById(id), localAudio=$('audio'), directAudio=$('directAudio'); let audio=localAudio;
const standaloneWeb=document.body.dataset.standalone==='true';
const defaults={colorTheme:"dark",showLyrics:true,visualIntensity:1.35,pointerLighting:true,lessTransparency:false,reduceMotion:false,parallelDownloads:4,pauseOtherMedia:true,protectHeadphoneVolume:true,recommendations:false,normalize:true,reverb:0,repeatOne:false,autoShare:false,auto:false,tracks:0,mb:500,volume:.85,resume:true,wifi:false,rate:1,speedMode:"auto",quality:96,mode:"auto",provider:"local"};let prefs={...defaults};try{prefs={...defaults,...JSON.parse(localStorage.getItem('relay-prefs')||'{}')}}catch{};
prefs.tracks=0;prefs.provider="local";
let library={};try{const old=JSON.parse(localStorage.getItem('relay-library-v2')||'{}');if(old&&typeof old==='object'&&!Array.isArray(old))library=old}catch{};
let loadedId=null,lastSaved=0,pendingResume=null;
let syncClocks={};try{syncClocks=JSON.parse(localStorage.getItem('relay-sync-clocks')||'{}')||{}}catch{};let syncDirty=true,syncBusy=false,deviceInfo=null;
const saveClocks=()=>{try{localStorage.setItem('relay-sync-clocks',JSON.stringify(syncClocks))}catch{}};
const saveLibrary=()=>{try{localStorage.setItem('relay-library-v2',JSON.stringify(library))}catch(e){console.warn(e)}};
function remember(t,patch={}){const old=library[t.id]||{};library[t.id]={...old,track:{...t},...patch};const ids=Object.keys(library).sort((a,b)=>(library[b].played||0)-(library[a].played||0));for(const id of ids.slice(500))if(!library[id].favorite){delete library[id];delete syncClocks[id]};saveLibrary();if(t.youtubeId){const c=syncClocks[t.id]||(syncClocks[t.id]={});for(const f of ['favorite','played','position'])if(Object.hasOwn(patch,f)&&(!Object.hasOwn(old,f)||old[f]!==patch[f])){c[f]=Math.max(Date.now(),(c[f]||0)+1);syncDirty=true}saveClocks()}}
function savePosition(force=false){if(pendingResume!==null||!current||loadedId!==current.id||!Number.isFinite(audio.duration)||audio.duration<=0)return;const now=Date.now();if(!force&&now-lastSaved<5000)return;lastSaved=now;remember({...current,duration:audio.duration},{position:audio.ended?0:audio.currentTime,played:library[current.id]?.played||now})}
function favorite(t){remember(t,{favorite:!library[t.id]?.favorite,favoriteClock:Date.now()});render();updatePlayer()}
let localTracks=[], scanBusy=false,localLimit=250;
function listForTab(){if(tab==='offline'||tab==='local')return organizedTracks();if(tab==='history'||tab==='favorites')return Object.values(library).filter(x=>x&&(tab==='favorites'?x.favorite:x.played)).sort((a,b)=>(b.played||0)-(a.played||0)).map(x=>displayTrack(x.track)).filter(Boolean);return results.map(t=>displayTrack(t)).filter(Boolean)}
let transportFade=1,fadeSerial=0,fadeTimer=null,pausePending=false;
function cancelTransportFade(value=1){fadeSerial++;if(fadeTimer!==null)clearInterval(fadeTimer);fadeTimer=null;pausePending=false;transportFade=value;}
function rampTransportFade(target,ms,done){const serial=++fadeSerial,from=transportFade,started=performance.now(),el=audio,src=el.getAttribute('src');if(fadeTimer!==null)clearInterval(fadeTimer);fadeTimer=setInterval(()=>{if(serial!==fadeSerial||audio!==el||src!==el.getAttribute('src')){if(serial===fadeSerial){cancelTransportFade();applyVolume()}return}const t=Math.min(1,(performance.now()-started)/ms);transportFade=from+(target-from)*t*t*(3-2*t);applyVolume(false);if(t>=1){clearInterval(fadeTimer);fadeTimer=null;done?.()}},15)}
function softPause(){globalThis.window?.relayCrossfadeStop?.(true);if(audio.paused||pausePending)return;const el=audio;pausePending=true;rampTransportFade(0,140,()=>{pausePending=false;el.pause()})}
function toggleAudio(){if(pausePending){cancelTransportFade(transportFade);rampTransportFade(1,180);return}if(audio.paused)userPlayAudio();else softPause()}
for(const el of [localAudio,directAudio]){el.addEventListener('pause',()=>{if(el===audio){cancelTransportFade();applyVolume()}});el.addEventListener('emptied',()=>{if(el===audio){cancelTransportFade();applyVolume()}})}
let seekGain,seekEpoch=0;const scrubbing=new Set(),seekMuted=new Map();
function resetSeek(){seekEpoch++;if(seekGain&&visualContext){seekGain.gain.cancelScheduledValues(visualContext.currentTime);seekGain.gain.value=1}for(const [el,muted] of seekMuted)el.muted=muted;seekMuted.clear()}
function commitSeek(value){globalThis.window?.relayCrossfadeStop?.();if(!canSeek())return;if(liveId===current?.id){const target=Math.max(0,Math.min(audio.duration-.05,value));let available=false;for(let i=0;i<audio.seekable.length;i++)if(target>=audio.seekable.start(i)-.05&&target<=audio.seekable.end(i)+.05)available=true;if(!available){toast("That part of the stream is not seekable yet. Save offline if the source does not support seeking.");return}value=target;}const el=audio,epoch=++seekEpoch, target=Math.max(0,Math.min(el.duration,value));const graph=el===localAudio&&seekGain&&visualContext?.state==='running';if(!seekMuted.has(el))seekMuted.set(el,el.muted);const oldMuted=seekMuted.get(el);if(graph){seekGain.gain.cancelScheduledValues(visualContext.currentTime);seekGain.gain.setTargetAtTime(0,visualContext.currentTime,.007)}else el.muted=true;setTimeout(()=>{if(epoch!==seekEpoch||audio!==el)return;let done=false;const restore=()=>{if(done)return;done=true;el.removeEventListener('seeked',restore);if(epoch!==seekEpoch)return;if(graph){seekGain.gain.setTargetAtTime(1,visualContext.currentTime,.018)}else el.muted=oldMuted;seekMuted.delete(el)};el.addEventListener('seeked',restore,{once:true});try{el.currentTime=target}catch{restore()}setTimeout(restore,1800)},28)}
function attachScrub(id,timeId){const b=$(id);b.addEventListener('pointerdown',()=>scrubbing.add(b));b.addEventListener('input',()=>{scrubbing.add(b);$(timeId).textContent=fmt(trackDuration()*Number(b.value)/Number(b.max))});b.addEventListener('change',()=>{scrubbing.delete(b);commitSeek(trackDuration()*Number(b.value)/Number(b.max))});b.addEventListener('pointercancel',()=>scrubbing.delete(b));b.addEventListener('blur',()=>scrubbing.delete(b))}
function seekBy(n){if(canSeek())commitSeek(audio.currentTime+n)}
function permitted(t){return !!t.youtubeId||!!t.url&&(t.direct===true||licensed.has(t.license))}
function networkAllowsDownload(){if(!prefs.wifi)return true;const c=navigator.connection;if(!c||!c.type)return true;return c.type!=='cellular'}
const MB=1000000;const licensed=new Set(['cc0','pdm','by','by-sa','by-nc','by-nc-sa','by-nd','by-nc-nd']);
// BEGIN HEADPHONE POLICY (also exercised by the standalone regression test)
function routeTransition(state,connected,wantsPlayback,trackToken){
 if(typeof connected!=='boolean')return 'none';
 if(state.connected===null){state.connected=connected;return 'none'}
 if(state.connected===connected)return 'none';
 state.connected=connected;
 if(!connected){state.pending=wantsPlayback?trackToken:null;return wantsPlayback?'pause':'none'}
 const resume=state.pending!==null&&state.pending===trackToken;state.pending=null;return resume?'resume':'none';
}
// END HEADPHONE POLICY
const headphoneRoute={connected:null,pending:null};
let powerEpoch=0,powerHold=false;
function holdForPower(epoch){
 if(!prefs.protectHeadphoneVolume||epoch<=powerEpoch)return;
 powerEpoch=epoch;powerHold=true;globalThis.window?.relay29StopNative?.();globalThis.window?.relayCrossfadeStop?.();globalThis.window?.relayStudioStop?.();cancelRouteResume();applyVolume();
 localAudio.pause();directAudio.pause();
 toast('Sleep/wake detected · check headphone volume before resuming');
}
window.relayPowerEvent=holdForPower;
async function userPlayAudio(){
 if(prefs.protectHeadphoneVolume&&window.pywebview?.api?.audio_route_status&&/Windows/i.test(navigator.userAgent||'')){
  const token=routeToken(),epoch=powerEpoch;
  try{const state=await window.pywebview.api.audio_route_status(true,epoch);
   holdForPower(state.epoch);
   if(state.blocked||epoch!==powerEpoch||token!==routeToken()||(powerHold&&state.connected===null)){
    toast('Playback held · check headphone volume and reconnect if needed');return;
   }
  }catch{if(powerHold){toast('Could not verify headphone volume · playback held');return;}}
 }
 powerHold=false;applyVolume();playAudio();
}
function cancelRouteResume(){headphoneRoute.pending=null;otherMedia.pending=null;otherMedia.override=otherMedia.active;setMediaDuck(1);mediaEpoch++}
// BEGIN MEDIA INTERRUPTION POLICY
function mediaTransition(state,audible,wantsPlayback,token,now){
 if(audible===null||audible===undefined){if(state.active&&!state.pending&&now-state.lastSound>=1500){state.active=false;state.override=false;state.mediaSince=null;return 'unduck'}return 'none'}
 const media=audible===true||audible==='unknown'||audible==='media',notification=audible==='notification';
 if(media||notification){
  state.active=true;state.lastSound=now;
  if(media){if(state.mediaSince==null||now-(state.lastMedia??now)>750)state.mediaSince=now;state.lastMedia=now;}else state.mediaSince=null;
  if(state.override||state.pending||!wantsPlayback||!token)return 'none';
  if(media&&(audible==='media'||now-state.mediaSince>=2000)){state.pending=token;return 'pause'}
  return 'duck';
 }
 state.mediaSince=null;state.lastMedia=null;
 if(state.active&&now-state.lastSound<(state.pending?4000:650))return 'none';
 const wasActive=state.active;state.active=false;state.override=false;const resume=state.pending!==null&&state.pending===token;state.pending=null;return resume?'resume':wasActive?'unduck':'none';
}
// END MEDIA INTERRUPTION POLICY
const otherMedia={active:false,lastSound:0,pending:null,override:false,mediaSince:null,lastMedia:null};
let mediaBusy=false,mediaEpoch=0,duckFactor=1,duckTarget=1,duckTimer=null;
function setMediaDuck(target){
 if(target===duckTarget)return;duckTarget=target;if(duckTimer!==null)clearInterval(duckTimer);
 duckTimer=setInterval(()=>{duckFactor+=(duckTarget-duckFactor)*.36;if(Math.abs(duckFactor-duckTarget)<.012){duckFactor=duckTarget;clearInterval(duckTimer);duckTimer=null}applyVolume()},35);
}
async function checkOtherMedia(){
 if(mediaBusy||!window.pywebview?.api?.other_audio||!/Windows/i.test(navigator.userAgent||''))return;
 if(!prefs.pauseOtherMedia){otherMedia.pending=null;otherMedia.active=false;otherMedia.override=false;otherMedia.mediaSince=null;setMediaDuck(1);return}
 const token=routeToken();if(!token||$('videoDialog').open||(!otherMedia.active&&!otherMedia.pending&&audio.paused&&!headphoneRoute.pending)){setMediaDuck(1);return;}
 mediaBusy=true;const epoch=mediaEpoch;try{
  const audible=await window.pywebview.api.other_audio();if(epoch!==mediaEpoch||token!==routeToken()||!prefs.pauseOtherMedia)return;
  const action=mediaTransition(otherMedia,audible,!audio.paused&&!audio.ended||headphoneRoute.pending===token,token,Date.now());
  if(action==='duck')setMediaDuck(.55);
  if(action==='pause'){if(!audio.paused){softPause();toast('Other media playing · paused')}}
  if(action==='unduck'||action==='resume')setMediaDuck(1);
  if(action==='resume'&&pausePending&&!powerHold&&!headphoneRoute.pending){cancelTransportFade(transportFade);rampTransportFade(1,180)}
  if(action==='resume'&&!powerHold&&!headphoneRoute.pending&&audio.paused&&!audio.ended&&audio.hasAttribute('src')&&!$('videoDialog').open)playAudio();
 }catch{}finally{mediaBusy=false}
}
function routeToken(){return current?.id?String(playToken)+':'+current.id:null}
async function readLocalHeadphones(){
 try{if(window.pywebview?.api?.audio_route_status&&/Windows/i.test(navigator.userAgent||'')){
  const state=await window.pywebview.api.audio_route_status(prefs.protectHeadphoneVolume!==false);
  holdForPower(state.epoch);return state.connected;
 }}catch{if(prefs.protectHeadphoneVolume!==false)return null}
 try{if(window.pywebview?.api?.audio_route){const v=await window.pywebview.api.audio_route(prefs.protectHeadphoneVolume!==false);if(typeof v==='boolean')return v;if(/Windows/i.test(navigator.userAgent||'')&&prefs.protectHeadphoneVolume!==false)return null}}catch{}
 try{const media=navigator.mediaDevices;if(!media?.enumerateDevices)return null;
  const outputs=(await media.enumerateDevices()).filter(d=>d.kind==='audiooutput'&&d.label);
  if(!outputs.length)return null;
  const def=outputs.find(d=>d.deviceId==='default');
  const names=def?[def.label]:outputs.map(d=>d.label);
  return names.some(name=>/headphones?|headsets?|earbuds?|earphones?|airpods|\bbuds\b|kopfhörer|casque|écouteurs/i.test(name));
 }catch{return null}
}
let routeBusy=false;
async function checkLocalHeadphones(){if(routeBusy)return;routeBusy=true;try{
 const connected=await readLocalHeadphones();if(globalThis.window?.relay29NativeActive&&headphoneRoute.connected!==null&&connected!==null&&connected!==headphoneRoute.connected)globalThis.window?.relay29StopNative?.();const token=routeToken();
 const action=routeTransition(headphoneRoute,connected,!!token&&(!audio.paused&&!audio.ended||otherMedia.pending===token)&&!$('videoDialog').open,token);
 if(action==='pause'){audio.pause();toast('Audio output changed · paused for safe reconnect');globalThis.window?.relayCrossfadeStop?.()}
 if(action==='resume'&&!powerHold&&!otherMedia.pending&&token&&audio.paused&&!audio.ended&&audio.hasAttribute('src')&&!$('videoDialog').open){applyVolume();playAudio()}
 }finally{routeBusy=false}}
let resultViewPage=1, selectingSongs=false;const selectedSongs=new Map(), PAGE_SIZE=20;
let lastSource='youtube';let db, cached=[], results=[], queue=[], current=null, objectUrl=null, tab='search', searchPage=1, pageCount=0, searchTerm='', searchController, playToken=0, toastTimer, installPrompt, writeTail=Promise.resolve();
// BEGIN SONG SOUND POLICY
const soundKeys=['rate','speedMode','reverb','volume','normalize'];
function soundSettings(raw={}){const clamp=(v,def,min,max)=>typeof v==='number'&&Number.isFinite(v)?Math.max(min,Math.min(max,v)):def;return {rate:clamp(raw.rate,1,.5,2),speedMode:['auto','smooth','original'].includes(raw.speedMode)?raw.speedMode:'auto',reverb:clamp(raw.reverb,0,0,1),volume:clamp(raw.volume,.85,0,2),normalize:typeof raw.normalize==='boolean'?raw.normalize:true}}
function neutralSongSound(){return {rate:1,speedMode:'auto',reverb:0,volume:1,normalize:false}}
function nextSound(global,presets,id){return soundSettings(Object.hasOwn(presets,id)?presets[id]:global)}
// END SONG SOUND POLICY
let songSounds=Object.create(null);try{const raw=JSON.parse(localStorage.getItem('relay-song-sounds-v1')||'{}');if(raw&&typeof raw==='object'&&!Array.isArray(raw))for(const [id,v] of Object.entries(raw))if(v&&typeof v==='object')songSounds[id]=soundSettings(v)}catch{}
let globalSound=soundSettings(prefs),soundAtEntry={...globalSound},applyingSound=false;
const persist=()=>{try{if(!applyingSound&&!(current&&Object.hasOwn(songSounds,current.id)))globalSound=soundSettings(prefs);localStorage.setItem('relay-prefs',JSON.stringify({...prefs,...globalSound}))}catch{}};
function persistSongSounds(){try{localStorage.setItem('relay-song-sounds-v1',JSON.stringify(songSounds));return true}catch(e){toast('Could not save sound settings: '+e.message);return false}}
function updateSoundButtons(){const saved=!!current&&Object.hasOwn(songSounds,current.id);for(const id of ['saveSongSound','resetSongSound','exportAdjusted']){const el=$(id);if(el)el.disabled=!current||(id==='exportAdjusted'&&(standaloneWeb||!getCached(current.id)||exportingSound))}const el=$('saveSongSound');if(el){el.textContent=saved?'Update song settings':'Save song settings';el.title=saved?'Sound settings saved for this song':'Remember these settings for this song'}}
function applySongSound(settings){applyingSound=true;try{Object.assign(prefs,soundSettings(settings));for(const id of ['speedMode','visualSpeedMode'])$(id).value=prefs.speedMode;$('normalizeAudio').checked=prefs.normalize;setRate(prefs.rate);setReverb(prefs.reverb);applyVolume();applyTrackLevel()}finally{applyingSound=false}persist();updateSoundButtons()}
function rememberSongSound(){if(!current)return;const id=current.id,old=songSounds[id],prior={...globalSound};if(!old)globalSound={...soundAtEntry};songSounds[id]=soundSettings(prefs);if(!persistSongSounds()){if(old)songSounds[id]=old;else delete songSounds[id];globalSound=prior;return}persist();updateSoundButtons();toast('Sound settings saved for this song')}
function clearSongSound(){if(!current)return;const id=current.id,old=songSounds[id],prior={...globalSound};if(!old)globalSound={...soundAtEntry};songSounds[id]=neutralSongSound();if(!persistSongSounds()){if(old)songSounds[id]=old;else delete songSounds[id];globalSound=prior;return}applySongSound(songSounds[id]);toast('Original sound restored · 1× · no reverb')}
let exportingSound=false;
async function exportAdjustedSong(){const t=current,entry=t&&getCached(t.id);if(!entry||standaloneWeb||exportingSound)return;const opts=soundSettings(prefs);exportingSound=true;updateSoundButtons();toast('Rendering adjusted MP3…');try{const blob=await entryBlob(entry);const r=await fetch('/api/export-adjusted',{method:'POST',headers:{'Content-Type':'application/octet-stream','X-Relay-Library':'1','X-Relay-Effects':JSON.stringify(opts)},body:blob});if(!r.ok){const j=await r.json();throw Error(j.error||'Export failed')}const adjusted=await r.blob();const url=URL.createObjectURL(adjusted),a=document.createElement('a');a.href=url;a.download=exportName(entry).replace(/\.[^.]+$/,'')+' - adjusted.mp3';document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),60000);toast('Adjusted MP3 exported. Original kept.')}catch(e){toast('Adjusted export failed: '+e.message)}finally{exportingSound=false;updateSoundButtons()}}

let relayDialogTail=Promise.resolve();
function relayDialog(message,{title='Relay',accept='Continue',danger=false,input=false}={}){const run=()=>new Promise(resolve=>{const dialog=$('relayPrompt'),body=$('relayPromptText'),field=$('relayPromptInput'),yes=$('relayPromptAccept'),no=$('relayPromptCancel');$('relayPromptTitle').textContent=title;body.textContent=message;field.hidden=!input;field.value='';yes.textContent=accept;yes.className=danger?'danger':'primary';let settled=false;const finish=value=>{if(settled)return;settled=true;dialog.removeEventListener('cancel',cancel);dialog.removeEventListener('close',closed);yes.onclick=no.onclick=null;field.onkeydown=null;if(dialog.open)dialog.close();resolve(value)};const cancel=e=>{e.preventDefault();finish(input?null:false)},closed=()=>finish(input?null:false);yes.onclick=()=>finish(input?field.value:true);no.onclick=()=>finish(input?null:false);field.onkeydown=e=>{if(e.key==='Enter'){e.preventDefault();yes.click()}};dialog.addEventListener('cancel',cancel);dialog.addEventListener('close',closed);dialog.showModal();(input?field:no).focus();});const next=relayDialogTail.then(run,run);relayDialogTail=next.catch(()=>{});return next;}
function confirmRelay(message){const danger=/^Remove |^Unpair /.test(message);return relayDialog(message,{accept:danger?'Remove':'Continue',danger});}
function toast(s){$('toast').textContent=s;$('toast').classList.add('visible');clearTimeout(toastTimer);toastTimer=setTimeout(()=>$('toast').classList.remove('visible'),4200)}
function status(s){$('notice').textContent=s}function fmt(s){if(!Number.isFinite(s)||s<0)return '0:00';const h=Math.floor(s/3600),m=Math.floor(s%3600/60),sec=String(Math.floor(s%60)).padStart(2,'0');return h?`${h}:${String(m).padStart(2,'0')}:${sec}`:`${m}:${sec}`}function mb(n){return `${(n/MB).toFixed(n===0?0:1)} MB`}
function openDB(){return new Promise((resolve,reject)=>{const r=indexedDB.open('relay-music',1);r.onupgradeneeded=()=>r.result.createObjectStore('tracks',{keyPath:'id'});r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error)})}
function readAll(){return new Promise((res,rej)=>{let r=db.transaction('tracks').objectStore('tracks').getAll();r.onsuccess=()=>res(r.result);r.onerror=()=>rej(r.error)})}
function serialize(fn){const p=writeTail.then(fn);writeTail=p.catch(()=>{});return p}
function updateStore({put,remove=[],clear=false,prune=false,keepId}={}){return serialize(async()=>{if(nativeStore)return updateNative({put,remove,clear});if(!db)throw Error('Local storage is unavailable');const tx=db.transaction('tracks','readwrite'),st=tx.objectStore('tracks');const req=st.getAll();let next=[];return new Promise((resolve,reject)=>{req.onsuccess=()=>{let old=req.result;next=clear?[]:old.filter(x=>!remove.includes(x.id)&&x.id!==put?.id);if(put)next.push(put);if(put&&next.reduce((n,x)=>n+x.size,0)>prefs.mb*MB&&next.reduce((n,x)=>n+x.size,0)>old.reduce((n,x)=>n+x.size,0)){reject(Error("Storage limit reached; existing tracks kept"));tx.abort();return;}const ids=new Set(next.map(x=>x.id));for(const x of old)if(!ids.has(x.id))st.delete(x.id);if(put&&ids.has(put.id))st.put(put)};tx.oncomplete=()=>{cached=next;refresh();if(prefs.autoShare&&put)scheduleShare();resolve(next)};tx.onerror=tx.onabort=()=>reject(tx.error||Error('Cache write failed'))})})}
let nativeStore=false, webFiles=null, diskRoot='', migrationFailures=0;
const nativeUrl=id=>'/api/saved-audio?id='+encodeURIComponent(id);
async function entryBlob(entry){if(entry.blob)return entry.blob;if(entry.native){const r=await fetch(nativeUrl(entry.id));if(!r.ok)throw Error('Saved audio unavailable on disk');const b=await r.blob();if(b.size!==entry.size)throw Error('Saved audio length changed');return b}throw Error('Saved audio unavailable')}
async function diskCall(path,body,headers={}){const r=await fetch(path,{method:'POST',headers:{'X-Relay-Library':'1',...headers},body});const j=await r.json();if(!r.ok)throw Error(j.error||'Disk library write failed');return j}
async function writeNative(entry){if(webFiles)return webFiles.put(entry);const meta=new TextEncoder().encode(JSON.stringify({id:entry.id,track:{...entry.track,id:entry.id},mime:entry.blob?.type||entry.mime||'',used:entry.used||Date.now()}));const body=new Blob(entry.blob?[meta,entry.blob]:[meta]);const j=await diskCall('/api/saved-write',body,{'Content-Type':'application/octet-stream','X-Relay-Metadata-Bytes':String(meta.length)});if(!j.entry?.native||j.entry.id!==entry.id||j.entry.size!==entry.size)throw Error('Disk library did not verify the save');return j.entry}
async function deleteLegacy(ids){if(!db||!ids.length)return;await new Promise((resolve,reject)=>{const tx=db.transaction('tracks','readwrite'),st=tx.objectStore('tracks');for(const id of ids)st.delete(id);tx.oncomplete=resolve;tx.onerror=tx.onabort=()=>reject(tx.error||Error('Legacy index write failed'))})}
async function updateNative({put,remove=[],clear=false}){const ids=clear?cached.map(e=>e.id):remove;const oldSize=cached.reduce((n,e)=>n+e.size,0);let next=cached.filter(e=>!ids.includes(e.id)&&e.id!==put?.id);if(put){const size=next.reduce((n,e)=>n+e.size,0)+put.size;if(size>prefs.mb*MB&&size>oldSize)throw Error('Storage limit reached; existing tracks kept');const written=await writeNative(put);next.push(written)}if(ids.length){await deleteLegacy(ids);if(webFiles)await webFiles.remove(ids);else await diskCall('/api/saved-remove',JSON.stringify({ids}),{'Content-Type':'application/json'})}cached=next;refresh();if(prefs.autoShare&&put)scheduleShare();return next}
// Origin-private file storage. Keep old IndexedDB blobs during migration; a failed copy never removes them.
class WebFileLibrary{
 constructor(root){this.root=root}
 static async open(){const origin=await navigator.storage.getDirectory();const root=await origin.getDirectoryHandle('relay-music-files-v1',{create:true});const probe='probe-'+crypto.randomUUID();const h=await root.getFileHandle(probe,{create:true});try{const w=await h.createWritable();await w.write(new Uint8Array([1]));await w.close()}finally{await root.removeEntry(probe).catch(()=>{})}return new WebFileLibrary(root)}
 async key(id){const digest=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(id));return Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,'0')).join('')}
 async read(name){const handle=await this.root.getFileHandle(name);return handle.getFile()}
 async write(name,data){const handle=await this.root.getFileHandle(name,{create:true});const w=await handle.createWritable();try{await w.write(data);await w.close()}catch(e){await w.abort().catch(()=>{});throw e}}
 async same(a,b){if(a.size!==b.size)return false;for(let pos=0;pos<a.size;pos+=1048576){const x=new Uint8Array(await a.slice(pos,pos+1048576).arrayBuffer()),y=new Uint8Array(await b.slice(pos,pos+1048576).arrayBuffer());for(let i=0;i<x.length;i++)if(x[i]!==y[i])return false}return true}
 async fromMeta(m){if(!m||typeof m.id!=='string'||m.track?.id!==m.id||!(/^[a-f0-9]{64}-[a-f0-9-]{36}\.audio$/).test(m.file)||!m.file.startsWith(await this.key(m.id)))throw Error('Invalid file index');const f=await this.read(m.file);if(f.size!==m.size||!f.size)throw Error('Audio file missing or incomplete');return {...m,blob:f.slice(0,f.size,m.mime||f.type),opfs:true}}
 async list(){const tracks=[],missing=[];for await(const [name,h] of this.root.entries()){if(!/^[a-f0-9]{64}\.json$/.test(name)||h.kind!=='file')continue;try{const m=JSON.parse(await (await h.getFile()).text());if(name!==(await this.key(m.id))+'.json')throw Error('Invalid file index');tracks.push(await this.fromMeta(m))}catch(e){missing.push(name)}}return {storage:'relay-opfs-1',root:'Private browser files (OPFS)',tracks,missing}}
 async put(entry){const key=await this.key(entry.id),index=key+'.json';let file=entry.file,source=entry.blob;const mime=entry.mime||source?.type||'';if(!entry.opfs){if(!source?.size||source.size!==entry.size)throw Error('Invalid saved audio');file=key+'-'+crypto.randomUUID()+'.audio';await this.write(file,source);if(!await this.same(source,await this.read(file))){await this.root.removeEntry(file).catch(()=>{});throw Error('File verification failed')}}const meta={id:entry.id,track:{...entry.track,id:entry.id},size:entry.size,mime,used:entry.used||Date.now(),file};const verified=await this.fromMeta(meta);await this.write(index,JSON.stringify(meta));return verified}
 async remove(ids){for(const id of ids){const index=(await this.key(id))+'.json';let m;try{m=JSON.parse(await (await this.read(index)).text())}catch(e){if(e.name==='NotFoundError')continue;throw e}await this.fromMeta(m);await this.root.removeEntry(index);await this.root.removeEntry(m.file).catch(console.warn)}}
}
async function initNativeLibrary(){try{let j;if(standaloneWeb){if(!navigator.storage?.getDirectory)return;webFiles=await WebFileLibrary.open();j=await webFiles.list()}else{const r=await fetch('/api/saved-library',{cache:'no-store'});if(!r.ok)return;j=await r.json()}if(!['relay-disk-1','relay-opfs-1'].includes(j.storage)||!Array.isArray(j.tracks))return;nativeStore=true;diskRoot=j.root;const legacy=[...cached],known=new Set(j.tracks.map(e=>e.id));cached=[...j.tracks,...legacy.filter(e=>!known.has(e.id))];if($('diskLibraryStatus'))$('diskLibraryStatus').textContent='File library: '+diskRoot+(j.missing?.length?' · '+j.missing.length+' missing disk files':'');if(legacy.some(e=>!known.has(e.id)))serialize(async()=>{for(const e of legacy){if(known.has(e.id)||!e.blob)continue;try{const written=await writeNative(e);cached=cached.map(x=>x.id===e.id?written:x)}catch(err){migrationFailures++;console.warn('Legacy audio kept:',err)}}refresh();if($('diskLibraryStatus'))$('diskLibraryStatus').textContent='File library: '+diskRoot+(migrationFailures?' · '+migrationFailures+' copies failed; original audio kept':' · legacy copies retained')}).catch(console.warn)}catch(e){if(!nativeStore)webFiles=null;console.warn('File library unavailable:',e)}}
async function requestPersistentLibrary(){try{if(!navigator.storage?.persist){toast('Persistent storage is not available. Export your music as a backup.');return}const granted=await navigator.storage.persist();toast(granted?'Persistent storage granted. Keep an external backup.':'Browser declined persistent storage. Export a backup.')}catch(e){toast('Storage permission unavailable: '+e.message)}}
let cacheSource=null,cacheCount=-1;const byId=new Map();
function getCached(id){
 if(cacheSource!==cached||cacheCount!==cached.length){
  byId.clear();for(const entry of cached)if(entry?.id&&!byId.has(entry.id))byId.set(entry.id,entry);
  cacheSource=cached;cacheCount=cached.length;
 }
 return byId.get(id)
}
// Recover display metadata without changing or deleting the stored audio.
function displayTrack(t,id=''){if(!t||typeof t!=='object')t={};const key=String(id||t.id||'');if(!key)return null;const out={...t,id:key,title:typeof t.title==='string'&&t.title.trim()?t.title:'Untitled track',artist:typeof t.artist==='string'?t.artist:'Unknown artist',art:typeof t.art==='string'?t.art:'',source:typeof t.source==='string'?t.source:'',license:typeof t.license==='string'?t.license:'',playlists:Array.isArray(t.playlists)?t.playlists:[]};return out}
function displayEntry(e){if(!e?.id)return null;return displayTrack({...library[e.id]?.track,...(e.track||e)},e.id)}
function savedMatches(q){const terms=q.toLowerCase().trim().split(/\s+/).filter(Boolean);return cached.map(displayEntry).filter(Boolean).filter(t=>terms.every(word=>[t.title,t.artist,t.album].join(' ').toLowerCase().includes(word)))}
function safeUrl(u){try{const x=new URL(u);return x.protocol==='https:'?x.href:''}catch{return ''}}
function normalize(x){return {id:String(x.id),title:x.title||'Untitled',artist:x.creator||'Unknown artist',url:safeUrl(x.url),art:safeUrl(x.thumbnail),license:String(x.license||'').toLowerCase(),licenseUrl:safeUrl(x.license_url),source:safeUrl(x.foreign_landing_url),provider:x.provider||x.source||'Openverse',duration:Number(x.duration||0)/1000,size:Number(x.filesize||0),local:false}}
function cover(el,t){
 // Stable color for missing artwork, without image requests or extra canvases.
 const key=t?.title||t?.id||'';let hue=0;
 for(let i=0;i<Math.min(key.length,60);i++)hue=(hue*31+key.charCodeAt(i))%360;
 el.style.setProperty('--cover-hue',String(hue));el.replaceChildren();el.textContent='♫';if(t?.art&&(navigator.onLine||t.art.startsWith('data:'))){let img=new Image();img.alt='';img.loading=el.id==='nowArt'?'eager':'lazy';img.onerror=()=>img.remove();img.onload=()=>{if(img.parentNode===el)el.replaceChildren(img)};el.append(img);img.src=t.art}}
// Prime a single intentional selection, never the entire search or library.
let warmBusy=false,warmLast=0,warmId='',warmUntil=0;
function prepareOnline(t){
 let consent;try{consent=sessionStorage.getItem('relay-online-consent')}catch{return}
 const link=navigator.connection;
 if(standaloneWeb||document.hidden||!navigator.onLine||link?.saveData||link?.type==='cellular'||!consent||warmBusy||prefs.quickStart===false||!validVideoId(t?.youtubeId)||getCached(t.id))return;
 const id=t.youtubeId,now=Date.now();
 if(now-warmLast<5000||(id===warmId&&now<warmUntil))return;
 const format=localAudio.canPlayType('audio/webm; codecs=opus')?'webm':localAudio.canPlayType('audio/mp4; codecs=mp4a.40.2')?'m4a':'';
 if(!format)return;
 warmBusy=true;warmLast=now;
 fetch('/api/stream-warm',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({id,format,authorized:true})})
 .then(res=>{if(res.ok){warmId=id;warmUntil=Date.now()+120000}}).catch(()=>{}).finally(()=>warmBusy=false);
}
function queueSearchWarm(first,controller){
 try{
    if(!sessionStorage.getItem('relay-online-consent')||prefs.quickStart===false)return;
    const requestToken=playToken;
    setTimeout(()=>{if(tab==='search'&&searchController===controller&&playToken===requestToken&&!controller.signal.aborted)prepareOnline(first)},350)
 }catch{} // Disabled session storage must not interfere with search.
}
function bindAudioWarm(b,t){
 if(!t.youtubeId||standaloneWeb||!b.addEventListener)return;
 let timer;
 const cancel=()=>clearTimeout(timer);
 const dwell=()=>{cancel();timer=setTimeout(()=>{if(b.isConnected)prepareOnline(t)},270)};
 b.addEventListener('pointerenter',dwell);b.addEventListener('pointerleave',cancel);
 b.addEventListener('focus',dwell);b.addEventListener('blur',cancel);
 b.addEventListener('pointerdown',()=>{cancel();prepareOnline(t)});
}
function button(label,txt,fn){const b=document.createElement('button');b.type='button';b.title=label;b.setAttribute('aria-label',label);b.textContent=txt;b.onclick=fn;return b}
function libraryDuration(entries){let secs=0,unknown=0;for(const e of entries){const d=Number(e?.track?.duration??e?.duration);if(Number.isFinite(d)&&d>0)secs+=d;else unknown++;}const minutes=Math.floor(secs/60);return `${minutes.toLocaleString()} min saved`+(minutes>=60?` · ${Math.floor(minutes/60)}h ${minutes%60}m`:'')+(unknown?` · ${unknown} unknown duration`:'');}
function refresh(){let bytes=cached.reduce((a,b)=>a+(Number(b?.size)||b?.blob?.size||0),0);$('storageUsed').textContent=mb(bytes);$('storageMax').textContent=` / ${prefs.mb} MB`;$('cacheCount').textContent=`${cached.length} tracks`;const stats=libraryDuration(cached);if($('libraryDuration'))$('libraryDuration').textContent=stats;$('offlineBadge').textContent=cached.length;$('meterFill').style.width=`${Math.min(100,bytes/(prefs.mb*MB)*100)}%`;render();updatePlayer()}
function audioLabel(m){if(!m)return 'Unknown';return [String(m.codec||'unknown').toUpperCase(),m.kbps>0?`${m.estimated?'~':''}${Math.round(m.kbps)} kbps`:null,m.sampleRate?`${(m.sampleRate/1000).toFixed(1)} kHz`:null,m.channels?`${m.channels} ch`:null,m.size?`${m.estimated?'~':''}${mb(m.size)}`:null].filter(Boolean).join(' · ')}
function supportedAudio(){return [['audio/webm','audio/webm; codecs=opus'],['audio/ogg','audio/ogg; codecs=opus'],['audio/mp4','audio/mp4; codecs=mp4a.40.2'],['audio/mpeg','audio/mpeg']].filter(x=>audio.canPlayType(x[1])).map(x=>x[0])}
function emptyDescription(){const parent=$('empty');let p=parent.querySelector('p');if(!p){p=document.createElement('p');parent.append(p)}return p}
function visibleSearchPage(items,page){return items.slice((page-1)*PAGE_SIZE,page*PAGE_SIZE)}
function syncSelectionBar(){const searching=tab==='search'&&results.length>0,offline=tab==='offline'&&listForTab().length>0,active=searching||offline;const total=Math.max(1,Math.ceil(results.length/PAGE_SIZE));resultViewPage=Math.min(total,Math.max(1,resultViewPage));$('searchPaging').hidden=!searching||total<2;$('resultPageLabel').textContent=`Page ${resultViewPage} of ${total}`;$('resultPrev').disabled=resultViewPage<=1;$('resultNext').disabled=resultViewPage>=total;$('selectSongs').hidden=!active;$('selectSongs').textContent=selectingSongs?'Done':'Select songs';$('selectionBar').hidden=!active||!selectingSongs;$('selectedCount').textContent=`${selectedSongs.size} selected`;$('downloadSelected').disabled=!selectedSongs.size;$('downloadSelected').hidden=offline;$('deleteSelected').hidden=!offline;$('deleteSelected').disabled=!selectedSongs.size;$('groupSelected').hidden=!offline;$('groupSelected').disabled=!selectedSongs.size;const transfer=$('transferSelected');if(transfer){transfer.hidden=!offline||standaloneWeb;transfer.disabled=!selectedSongs.size;}const pcShare=$('pcShareSelected');if(pcShare){pcShare.hidden=!offline||standaloneWeb;pcShare.disabled=!selectedSongs.size;}$('selectPage').hidden=offline;$('selectAllResults').textContent=offline?'Select visible songs':'Select all results';}
function canSelectSong(t){return !getCached(t.id)&&!jobFor(t.id)&&permitted(t)}
function selectSong(t,checked){if(checked&&(tab==='offline'?!!getCached(t.id)&&!jobFor(t.id):canSelectSong(t)))selectedSongs.set(t.id,t);else selectedSongs.delete(t.id);syncSelectionBar()}
async function downloadSelection(){const tracks=[...selectedSongs.values()].filter(canSelectSong);if(!tracks.length)return;if(tracks.length>downloadQueue.maxPending-jobs.size){toast(`Queue has space for ${downloadQueue.maxPending-jobs.size} more tracks. Select fewer.`);return}if(tracks.some(t=>t.youtubeId)&&!await confirmRelay(`Save ${tracks.length} selected tracks? Continue only for audio you are authorized to download.`))return;selectedSongs.clear();selectingSongs=false;render();const done=await Promise.allSettled(tracks.map(t=>saveTrack(t,true,true)));toast(`${done.filter(x=>x.status==='fulfilled').length} of ${tracks.length} tracks saved`);}
let playlistCards=[],activePlaylist=null,playlistEpoch=0,playlistRequest=null;
// BEGIN DRAG AUTOSCROLL
let dragSelection=null,dragFrame=0;
const dragRows=new WeakMap();
function dragVelocity(y,top,bottom){const edge=Math.min(90,Math.max(0,(bottom-top)/3));if(!edge)return 0;const n=y<top+edge?-(top+edge-y)/edge:y>bottom-edge?(y-bottom+edge)/edge:0;return Math.sign(n)*Math.min(25,Math.abs(n)*25);}
function stopDragSelection(){dragSelection=null;if(dragFrame)cancelAnimationFrame(dragFrame);dragFrame=0;}
function dragHit(y=dragSelection?.y){if(!dragSelection)return;const el=document.elementFromPoint?.(dragSelection.x,y);const row=el?.closest('.selectable-track');if(row)dragRows.get(row)?.();}
function dragScrollTick(){dragFrame=0;if(!dragSelection)return;const main=document.querySelector('main'),header=document.querySelector('header'),player=document.querySelector('.player');const rect=main?.getBoundingClientRect();const top=Math.max(0,header?.getBoundingClientRect().bottom||0);const bottom=Math.min(window.innerHeight,player?.getBoundingClientRect().top||window.innerHeight);if(rect&&dragSelection.x>=rect.left&&dragSelection.x<=rect.right&&bottom>top){const v=dragVelocity(dragSelection.y,top,bottom);if(v){window.scrollBy(0,v);dragHit(Math.max(top+2,Math.min(bottom-2,dragSelection.y)));}}dragFrame=requestAnimationFrame(dragScrollTick);}
function bindDragSelection(row,check,t){
  const apply=()=>{if(!dragSelection||check.disabled)return;selectSong(t,dragSelection.checked);check.checked=selectedSongs.has(t.id);};dragRows.set(row,apply);
  row.onpointerdown=e=>{if(e.pointerType==='touch'||e.button!==0||e.target.closest('button,a,input,select,label'))return;stopDragSelection();dragSelection={checked:!selectedSongs.has(t.id),x:e.clientX,y:e.clientY};e.preventDefault();apply();dragFrame=requestAnimationFrame(dragScrollTick);};
  row.onpointerenter=e=>{if(!dragSelection)return;if(!(e.buttons&1)){stopDragSelection();return}apply()};
}
window.addEventListener('pointermove',e=>{if(!dragSelection)return;if(!(e.buttons&1)){stopDragSelection();return}dragSelection.x=e.clientX;dragSelection.y=e.clientY;dragHit()});
window.addEventListener('pointerup',stopDragSelection);window.addEventListener('pointercancel',stopDragSelection);window.addEventListener('blur',stopDragSelection);
// END DRAG AUTOSCROLL
function resetPlaylistView(){playlistEpoch++;playlistRequest?.abort();playlistRequest=null;playlistCards=[];activePlaylist=null;const el=$('playlistResults');if(el){el.replaceChildren();el.hidden=true}if($('playlistToolbar'))$('playlistToolbar').hidden=true;}
function playlistId(raw){try{const u=new URL(raw.trim());if(!['www.youtube.com','youtube.com','m.youtube.com','music.youtube.com','youtu.be'].includes(u.hostname)||u.protocol!=='https:')return '';const id=u.searchParams.get('list')||'';return /^[A-Za-z0-9_-]{10,100}$/.test(id)?id:''}catch{return ''}}
function playlistTrack(x){return {id:'yt-'+x.id,youtubeId:x.id,title:x.title,artist:x.artist,channelId:x.channelId||'',art:safeUrl(x.art),source:'https://www.youtube.com/watch?v='+x.id,provider:'YouTube',duration:x.duration||0,published:x.published||'',musicCategory:x.musicCategory||'',musicTrack:!!x.musicTrack,size:0,local:false}}
async function playlistFetch(path){playlistRequest?.abort();const c=new AbortController();playlistRequest=c;const r=await fetch(path,{signal:c.signal,cache:'no-store'}),j=await r.json();if(!r.ok)throw Error(j.error||'Playlist unavailable');return j;}
async function searchPlaylists(query=$('query').value){const q=query.trim();if(!q){toast('Enter a playlist search');return}$('query').value=q;searchController?.abort();recommendationController?.abort();resetPlaylistView();const epoch=playlistEpoch;results=[];searchTerm=q;resultViewPage=1;searchPage=pageCount=1;selectedSongs.clear();selectingSongs=false;setTab('search');status('Searching playlists…');try{const j=await playlistFetch('/api/playlist-search?q='+encodeURIComponent(q));if(epoch!==playlistEpoch)return;playlistCards=Array.isArray(j.results)?j.results:[];const el=$('playlistResults');el.replaceChildren();for(const p of playlistCards){const row=document.createElement('article');row.className='track playlist-card';const art=document.createElement('div');art.className='cover';cover(art,{...p,art:safeUrl(p.art)});const info=document.createElement('div');info.className='track-info';const name=document.createElement('strong');name.textContent=p.title;const subtitle=document.createElement('small');subtitle.textContent=(p.artist||'YouTube')+' · Playlist';info.append(name,subtitle);row.append(art,info,button('Open playlist '+p.title,'Open',()=>openPlaylist(p.id)));el.append(row)}status(playlistCards.length+' playlists');render()}catch(e){if(epoch===playlistEpoch&&e.name!=='AbortError'){status(e.message);render()}}}
async function openPlaylist(id){if(!/^[A-Za-z0-9_-]{10,100}$/.test(id)){toast('Paste a valid public YouTube playlist URL');return}searchController?.abort();resetPlaylistView();const epoch=playlistEpoch;results=[];searchTerm='Playlist';searchPage=pageCount=1;selectedSongs.clear();selectingSongs=false;resultViewPage=1;setTab('search');status('Loading playlist…');try{const j=await playlistFetch('/api/playlist-tracks?id='+encodeURIComponent(id));if(epoch!==playlistEpoch)return;results=(j.results||[]).filter(x=>validVideoId(x.id)).map(playlistTrack);activePlaylist={name:String(j.title||'YouTube playlist').slice(0,80),tracks:results.slice(),truncated:!!j.truncated};searchTerm=activePlaylist.name;status(`${results.length} available tracks`+(j.truncated?` · Limited to first ${j.limit}`:''));render()}catch(e){if(epoch===playlistEpoch&&e.name!=='AbortError'){status(e.message);render()}}}
async function savePlaylist(){const p=activePlaylist;if(!p)return;const tracks=p.tracks.filter(t=>!getCached(t.id)&&!jobFor(t.id));if(tracks.length>downloadQueue.maxPending-jobs.size){toast('Queue is full; wait for downloads to finish');return}if(!await confirmRelay(`Save ${p.tracks.length} available tracks to “${p.name}”? Only continue for audio you are authorized to download.`))return;await Promise.allSettled(tracks.map(t=>saveTrack(t,true,true)));let added=0;const order=[];for(const t of p.tracks){const entry=getCached(t.id);if(!entry)continue;try{await attachImported({name:p.name,rows:[]},{},t);order.push(t.id);added++}catch(e){console.warn('Playlist membership:',e)}}importedOrders[p.name]=order;localStorage.setItem('relay-import-orders',JSON.stringify(importedOrders));render();toast(`${added} of ${p.tracks.length} tracks in ${p.name}`)}
const visibleTracks=new Map();let highlightedId='';
function paintTransport(){
 const id=current?.id,changed=highlightedId!==id;
 if(changed&&tab==='history'&&!selectingSongs&&!document.hidden&&$('visualDialog').hidden){render();return}
 function draw(key,active){
   const item=visibleTracks.get(key);if(!item)return;
   const {row,playButton,info,resume}=item;
   row.classList.toggle('active',active);
   const playing=active&&!audio.paused;playButton.dataset.state=playing?'pause':'play';playButton.textContent=playing?'Ⅱ':'▶';
   if(changed||playing&&resume||!playing&&!resume){
     if(resume)resume.remove();item.resume=null;
     if(active&&!playing&&prefs.resume&&library[key]?.position>1){item.resume=document.createElement('small');item.resume.textContent='Resume at '+fmt(library[key].position);info.append(item.resume)}
   }
 }
 if(changed)draw(highlightedId,false);
 draw(id,true);highlightedId=id
}
function render(){visibleTracks.clear();highlightedId=current?.id;try{renderRecommendations()}catch(e){console.warn('Recommendations:',e);$('recommendations').hidden=true}let list;try{list=listForTab();if(['history','favorites'].includes(tab)&&libraryFilters[tab])list=list.filter(t=>(t.title+' '+t.artist).toLowerCase().includes(libraryFilters[tab].toLowerCase()))}catch(e){console.warn('Library filters:',e);list=(tab==='offline'?cached.map(displayEntry):tab==='local'?localTracks:results).filter(Boolean)}const box=$('results');box.replaceChildren();if($('playlistResults'))$('playlistResults').hidden=tab!=='search'||!playlistCards.length;if($('playlistToolbar'))$('playlistToolbar').hidden=tab!=='search'||!activePlaylist;$('listTitle').textContent=tab==='local'?'Local music':tab==='offline'?'Offline library':tab==='history'?'Listening history':tab==='favorites'?'Favorites':searchTerm?`Results for “${searchTerm}”`:'Discover music';$('more').hidden=tab==='local'?list.length<=localLimit:tab!=='search'||searchPage>=pageCount||!results.length;$('empty').hidden=list.length>0||(tab==='search'&&playlistCards.length>0);$('empty').querySelector('h3').textContent=tab==='local'?'No matching local songs':tab==='offline'?'No cached songs yet':tab==='history'?'No listening history yet':tab==='favorites'?'No favorites yet':searchTerm?'No matching tracks':'Find your next track';emptyDescription().textContent=tab==='local'?'Scan your computer or change your library search.':tab==='offline'?'Play a song or import audio to save it here.':tab==='history'?'Your mixes and positions will appear here.':tab==='favorites'?'Tap the heart next to a mix to remember it.':searchTerm?'Try a different artist, title, or genre.':'Try an artist, genre, or song name above.';syncSelectionBar();for(const t of (tab==='local'?list.slice(0,localLimit):tab==='search'?visibleSearchPage(list,resultViewPage):list)){try{const row=document.createElement('article');row.className='track'+(current?.id===t.id?' active':'')+(jobFor(t.id)?' downloading':'');const art=document.createElement('div');art.className='cover';cover(art,t);const info=document.createElement('div');info.className='track-info';const name=document.createElement('strong');name.textContent=t.title;const artist=document.createElement('small');artist.textContent=[t.artist,t.album,t.date,t.folder,t.local?'Local file':t.provider].filter(Boolean).join(' · ');info.append(name,artist);const known=getCached(t.id)?.track?.audioInfo||t.audioInfo||library[t.id]?.track?.audioInfo;if(known?.output){const q=document.createElement('small');q.textContent=audioLabel(known.output);info.append(q)}let resume=null;const saved=library[t.id]?.position;if(saved>1&&audio.paused&&prefs.resume&&t.id===current?.id){resume=document.createElement('small');resume.textContent='Resume at '+fmt(saved);info.append(resume)}if(t.local&&!t.disk&&!getCached(t.id)){const msg=document.createElement('small');msg.textContent='Re-import original file to play';info.append(msg)}if(t.source){const link=document.createElement('a');link.href=t.source;link.target='_blank';link.rel='noopener';link.textContent=t.license?`${t.license.toUpperCase()} · Source ↗`:t.youtubeId?'Watch on YouTube ↗':'Audio source ↗';info.append(link)}const time=document.createElement('span');time.className='track-time';time.textContent=t.duration?fmt(t.duration):'—';const actions=document.createElement('div');actions.className='track-actions';const playButton=button(`Play ${t.title}`,current?.id===t.id&&!audio.paused?'Ⅱ':'▶',()=>{if(current?.id!==t.id||!queue.length)queue=list.slice();choose(t)});playButton.classList.add('track-play');playButton.dataset.state=current?.id===t.id&&!audio.paused?'pause':'play';bindAudioWarm(playButton,t);actions.append(playButton);const isCached=!!getCached(t.id);if(t.youtubeId&&!standaloneWeb){const onlineButton=button('Listen without saving',isCached?'Stream':'Online',()=>{queue=list.slice();playOnline(t)});bindAudioWarm(onlineButton,t);actions.append(onlineButton)};if(validVideoId(t.youtubeId))actions.append(button('Watch inside Relay','Video',()=>openVideo(t)));if(tab==='offline'){actions.append(button('Add to playlist or folder','Add to…',()=>chooseGroup(t)));actions.append(button('Edit details','Edit',()=>editTrack(t)))}const b=button(isCached?`Remove ${t.title} from offline storage`:`Cache ${t.title}`,isCached?'✓':t.youtubeId?'Audio ↓':'↓',()=>isCached?removeTrack(t.id):downloadOnly(t));if(isCached)b.classList.add('cached');if(jobFor(t.id)){b.textContent=jobFor(t.id).active?'Saving…':'Queued';b.disabled=true;}else if(!isCached&&!permitted(t))b.disabled=true;if(!t.disk){actions.append(b);}if(isCached){actions.append(button('Export saved audio as a file','Export',()=>exportOne(t.id)))}if(isCached&&deviceInfo?.host){actions.append(button('Share this cached audio with paired devices','Share',()=>shareCached(t.id)))}const heart=button('Toggle favorite',library[t.id]?.favorite?'♥':'♡',()=>favorite(t));heart.classList.toggle('cached',!!library[t.id]?.favorite);actions.append(heart);if(typeof showNext==='function'){const qb=button('Play next · '+t.title,'+ Next',()=>enqueueNext(t));qb.className='queueAdd';actions.append(qb)};if((tab==='search'||tab==='offline')&&selectingSongs){const check=document.createElement('input');check.type='checkbox';check.className='song-select';check.setAttribute('aria-label','Select '+t.title);check.checked=selectedSongs.has(t.id);check.disabled=tab==='offline'?(!getCached(t.id)||!!jobFor(t.id)):!canSelectSong(t);check.onchange=()=>selectSong(t,check.checked);row.append(check);row.classList.add('selectable-track');bindDragSelection(row,check,t)}if(typeof actions.querySelectorAll==='function'){
 const extras=[...actions.querySelectorAll('button')].filter(el=>el!==playButton&&el!==heart&&!el.classList.contains('queueAdd'));
 if(extras.length>1){
 for(const el of extras)el.classList.add('trackExtra');
 const toggle=button('More track actions','•••',()=>{const open=actions.classList.toggle('expanded');toggle.setAttribute('aria-expanded',String(open));toggle.textContent=open?'Less':'•••'});
 toggle.setAttribute('aria-expanded','false');actions.append(toggle)
 }}
 row.append(art,info,time,actions);visibleTracks.set(t.id,{row,playButton,info,resume});box.append(row)}catch(e){console.warn('Track row:',e);const row=document.createElement('article');row.className='track';row.textContent=t.title||'Saved audio';row.append(button('Play '+t.title,'▶',()=>choose(t)));box.append(row)}}const d=$('libraryDiagnostics');if(d)d.textContent='Relay 5.21.2 · '+cached.length+' stored · '+box.children.length+' visible ('+tab+')';}
let sceneSwitchTimer=0;function setTab(v,immediate=false){clearTimeout(sceneSwitchTimer);document.body.classList.remove('relay-library-out');if(!immediate&&document.body.classList.contains('now-playing')&&!prefs.reduceMotion&&!matchMedia('(prefers-reduced-motion: reduce)').matches){clearTimeout(sceneSwitchTimer);document.body.classList.add('relay-scene-out');sceneSwitchTimer=setTimeout(()=>{document.body.classList.remove('relay-scene-out');setTab(v,true)},160);return}const wasVisual=document.body.classList.contains('now-playing');stopDragSelection();if(typeof syncScope==='function')syncScope(v);if(v!==tab){if(!prefs.reduceMotion&&!matchMedia('(prefers-reduced-motion: reduce)').matches)$('listSection').animate?.([{opacity:.65,transform:'translateY(5px)'},{opacity:1,transform:'none'}],{duration:170,easing:'ease-out'});selectingSongs=false;selectedSongs.clear()}tab=v;if($('visualMoreDialog').open)$('visualMoreDialog').close();document.body.classList.remove('now-playing');$('visualDialog').hidden=true;if(readingLyrics())setReader(false);if(wasVisual){document.body.classList.remove('relay-return');void document.body.offsetWidth;document.body.classList.add('relay-return')}$('tabPlaying').classList.remove('selected');$('tabPlaying').setAttribute('aria-pressed','false');cancelAnimationFrame(visualFrame);visualFrame=0;releaseVisualSurfaces();for(const [id,value] of [['tabSearch','search'],['tabOffline','offline'],['tabLocal','local'],['tabHistory','history'],['tabFavorites','favorites']]){const el=$(id);el.classList.toggle('selected',v===value);el.setAttribute('aria-pressed',v===value)}$('organizePanel').hidden=v!=='offline';$('librarySearchPanel').hidden=!['offline','local'].includes(v);$('scanLocal').hidden=v!=='local';$('libraryQuery').placeholder=v==='local'?'Search local music':'Search offline music';$('libraryQuery').value=libraryFilters[v]||'';status(v==='local'?'Original files on this computer — no copies made.':v==='offline'?'':v==='history'||v==='favorites'?'Saved links and playback positions, not audio files.':results.length?`${results.length} results loaded`:'Search YouTube, import audio, or add an authorized direct audio link.');render()}
const quickSearchCache=new Map();
async function search(q,more=false){q=q.trim();if(!q)return;if(!more&&typeof localScope==='function'&&localScope($('searchSource').value)){$('searchSource').value=standaloneWeb?'openverse':'youtube'}if(!more&&$('searchSource').value==='youtube-playlists')return searchPlaylists(q);searchController?.abort();const controller=new AbortController();searchController=controller;const page=more?searchPage+1:1;const source=more?lastSource:$('searchSource').value;lastSource=source;if(!more){resetPlaylistView();resultViewPage=1;selectedSongs.clear();selectingSongs=false;recommendationController?.abort();results=[];searchTerm=q;searchPage=1;pageCount=0;setTab('search')}$('query').value=q;$('youtube').href='https://www.youtube.com/results?search_query='+encodeURIComponent(q);status(source==='youtube'?'Searching YouTube…':'Searching the open music catalog…');$('more').disabled=true;try{if(source==='youtube'){if(location.protocol==='file:')throw Error('Open the Relay desktop application, not index.html directly');const limit=page===1?20:Math.min(300,page*60),key=q.toLowerCase(),hit=page===1&&quickSearchCache.get(key);
let j;if(hit&&Date.now()-hit.time<120000)j=hit.data;
else{const r=await fetch('/api/search?limit='+limit+'&q='+encodeURIComponent(q),{signal:controller.signal,cache:'no-store'});
try{j=await r.json()}catch{throw Error('Search unavailable. Restart Relay and try again.')}
if(!r.ok)throw Error(j.error||'YouTube search failed');
if(page===1&&j.results?.length){quickSearchCache.set(key,{time:Date.now(),data:j});if(quickSearchCache.size>12)quickSearchCache.delete(quickSearchCache.keys().next().value)}}
if(controller!==searchController)return;const before=results.length;const found=(Array.isArray(j.results)?j.results:[]).filter(x=>x&&validVideoId(x.id)).map(x=>({id:'yt-'+x.id,youtubeId:x.id,title:x.title,artist:x.artist,channelId:x.channelId||'',art:safeUrl(x.art),source:'https://www.youtube.com/watch?v='+x.id,provider:'YouTube',duration:x.duration||0,published:x.published||'',musicCategory:x.musicCategory||'',musicTrack:!!x.musicTrack,size:0,local:false}));results=[...new Map([...(more?results:[]),...found].map(t=>[t.id,t])).values()];searchPage=page;pageCount=page<5&&found.length>=limit&&(!more||results.length>before)?page+1:page;if(more&&results.length>before)resultViewPage=Math.floor(before/PAGE_SIZE)+1;if(!results.length){results=savedMatches(q);status(results.length?'No online results · '+results.length+' saved matches':'No online results. Try another query.');render();return}if(!more&&found[0]?.youtubeId)queueSearchWarm(found[0],controller);try{rememberResults(q,results)}catch(e){console.warn('Search history:',e)}status(more&&results.length===before?'No more unique YouTube results.':`${results.length} YouTube videos (${j.provider||"search"}) · Online or save offline`);render();return}const url=new URL('https://api.openverse.org/v1/audio/');url.search=new URLSearchParams({q,category:'music',page_size:'20',page:String(page)});const r=await fetch(url,{signal:controller.signal});if(!r.ok)throw Error(r.status===429?'Search rate limit reached. Try again later.':`Search service returned ${r.status}`);const j=await r.json();if(controller!==searchController)return;const found=(j.results||[]).map(normalize).filter(t=>t.url&&licensed.has(t.license));results=[...new Map([...results,...found].map(x=>[x.id,x])).values()];if(more)resultViewPage=Math.max(1,Math.ceil(results.length/PAGE_SIZE));searchPage=page;pageCount=j.page_count||1;rememberResults(q,found);status(`${results.length} results loaded`);render()}catch(e){if(e.name!=='AbortError'&&controller===searchController){status(`Search unavailable: ${e.message}`);if(more){render();return}results=savedMatches(q);render();if(results.length){status(`Online search unavailable · ${results.length} saved matches`);return} $('empty').querySelector('h3').textContent='Search failed';emptyDescription().textContent='Check the message above or open Settings → Diagnostics. You can retry or open YouTube using the link.'}}finally{if(controller===searchController)$('more').disabled=false}}
function updatePlayer(){updateSoundButtons();$('visualVideo').hidden=!validVideoId(current?.youtubeId);const isCached=current&&getCached(current.id);$('play').disabled=!current;$('play').dataset.state=audio.paused?'play':'pause';$('play').setAttribute('aria-label',audio.paused?'Play':'Pause');$('play').setAttribute('aria-label',audio.paused?'Play':'Pause');$('saveNow').disabled=!current||!!current?.disk||!!jobFor(current?.id)||(!isCached&&!permitted(current));$('visualSave').disabled=$('saveNow').disabled;$('visualSave').textContent=isCached?'Remove download':'Save offline';$('saveNow').textContent=isCached?'Remove':'↓ Save';$('saveNow').title=isCached?'Remove download':'Save offline';$('nowState').textContent=jobFor(current?.id)?'Saving for offline…':isCached?'Available offline':current?.disk?'Local file · no copy':current?(liveId===current.id?'Online · not saved':current.youtubeId?'Not cached · Online or Save':'Streaming / not saved'):'';$('favoriteNow').disabled=!current;$('favoriteNow').textContent=current&&library[current.id]?.favorite?'♥':'♡';$('prev').disabled=!current||queue.findIndex(x=>x.id===current.id)<=0;$('next').disabled=!current||queue.findIndex(x=>x.id===current.id)>=queue.length-1}

// BEGIN DOWNLOAD QUEUE POLICY
class DownloadQueue {
  constructor(limit=2,maxPending=64){this.limit=limit;this.maxPending=maxPending;this.tasks=new Map();this.pending=[];this.running=0;}
  add(task,run){if(this.tasks.has(task.id))return this.tasks.get(task.id).promise;if(this.tasks.size>=this.maxPending)throw Error('Download queue is full');task.run=run;task.promise=new Promise((resolve,reject)=>{task.resolve=resolve;task.reject=reject});this.tasks.set(task.id,task);this.pending.push(task);return task.promise;}
  pump(){while(this.running<this.limit&&this.pending.length){const t=this.pending.shift();if(this.tasks.get(t.id)!==t)continue;this.running++;t.active=true;Promise.resolve().then(()=>t.run()).then(t.resolve,t.reject).finally(()=>{this.running--;if(this.tasks.get(t.id)===t)this.tasks.delete(t.id);this.pump();this.changed?.();});}}
  cancel(t){if(!t||this.tasks.get(t.id)!==t||t.display?.stage==='saving')return;if(t.active){t.controller.abort();return;}this.tasks.delete(t.id);this.pending=this.pending.filter(x=>x!==t);t.controller.abort();t.reject(new DOMException('Cancelled','AbortError'));this.changed?.();}
}
// END DOWNLOAD QUEUE POLICY
const downloadQueue=new DownloadQueue(Math.max(1,Math.min(4,Number(prefs.parallelDownloads)||4)),256), jobs=downloadQueue.tasks, finishedDownloads=new Map();let focusedDownload=null;
function jobFor(id){return jobs.get(id)}
function cancelAutoDownloads(){for(const t of jobs.values())if(!t.manual)cancelDownload(t)}
function cancelDownload(t){if(!t||t.display.stage==='saving')return;const queued=!t.active;downloadQueue.cancel(t);if(queued)drawDownload(t,{stage:'cancelled',percent:null,detail:''});render();updatePlayer()}
function refreshDownloadQueue(){const list=$('downloadQueue');if(!list)return;list.replaceChildren();const all=[...jobs.values(),...finishedDownloads.values()].filter((t,i,a)=>a.findIndex(x=>x.id===t.id)===i);for(const t of all){const d=t.display,row=document.createElement('div');row.className='download-queue-row';const label=button('Show download details for '+t.track.title,t.track.title,()=>{focusedDownload=t;drawDownload(t)});label.className='download-queue-name';const detail=document.createElement('small');detail.textContent=(stages[d.stage]||d.stage)+(Number.isFinite(d.percent)?' · '+Math.floor(d.percent)+'%':'')+(d.speed>0?' · '+(d.speed/MB).toFixed(2)+' MB/s':'');row.append(label,detail);const progress=document.createElement('progress');progress.max=100;if(Number.isFinite(d.percent))progress.value=d.percent;else if(['done','failed','cancelled','queued'].includes(d.stage))progress.value=d.stage==='done'?100:0;row.append(progress);if(jobs.has(t.id)&&!['saving','done','failed','cancelled'].includes(d.stage))row.append(button('Cancel '+t.track.title,'Cancel',()=>cancelDownload(t)));list.append(row);}const waiting=[...jobs.values()].filter(t=>!t.active).length;const active=jobs.size-waiting;$('downloadBadge').textContent=active+' active'+(waiting?' · '+waiting+' queued':'')+(!jobs.size?' · '+finishedDownloads.size+' finished':'');$('dismissDownload').hidden=jobs.size>0;}
function rememberDownload(t){finishedDownloads.delete(t.id);finishedDownloads.set(t.id,t);while(finishedDownloads.size>12)finishedDownloads.delete(finishedDownloads.keys().next().value)}
let downloadHideTimer=null;
function scheduleDownloadHide(){clearTimeout(downloadHideTimer);downloadHideTimer=null;if(jobs.size||!finishedDownloads.size||[...finishedDownloads.values()].some(t=>t.display.stage==='failed'))return;downloadHideTimer=setTimeout(()=>{if(!jobs.size){finishedDownloads.clear();focusedDownload=null;$('downloadsPanel').hidden=true;refreshDownloadQueue()}},3000)}
downloadQueue.changed=()=>{refreshDownloadQueue();render();updatePlayer();scheduleDownloadHide()};

const stages={queued:"Queued",retrying:'Retrying temporary network failure…',preparing:'Checking video…',connecting:'Connecting to audio source…',downloading:'Downloading source audio',validating:'Validating audio…',preparing_conversion:'Preparing local audio…',converting:'Converting to MP3…',transferring:'Receiving audio on this device',saving:'Saving to offline library…',done:'Ready to play offline',failed:'Download failed',cancelled:'Download cancelled'};
function jobId(){return Array.from(crypto.getRandomValues(new Uint8Array(16)),x=>x.toString(16).padStart(2,'0')).join('')}
function drawDownload(task,fields={}){
  clearTimeout(downloadHideTimer);Object.assign(task.display,fields);const d=task.display,stage=d.stage;if(['done','failed','cancelled'].includes(stage)){
   rememberDownload(task);
   if(typeof sessionTransfers!=='undefined'){sessionTransfers.delete(task.id);sessionTransfers.set(task.id,{track:{title:task.track?.title},display:{...d},started:task.started});if(sessionTransfers.size>32)sessionTransfers.delete(sessionTransfers.keys().next().value)}
  }
  if(typeof paintTransfers==='function'&&$('transferLog')?.open)paintTransfers();$('downloadsPanel').hidden=false;refreshDownloadQueue();if(!focusedDownload)focusedDownload=task;scheduleDownloadHide();if(focusedDownload!==task)return;cover($('downloadArt'),task.track);$('downloadTitle').textContent=task.track.title;$('downloadArtist').textContent=task.track.artist||'';
  const finished=['done','failed','cancelled'].includes(stage),pct=Number.isFinite(d.percent)?Math.max(0,Math.min(100,d.percent)):null;
  $('downloadsPanel').hidden=false;$('downloadsPanel').dataset.state=stage;
  $('downloadStage').textContent=stages[stage]||stage;$('downloadPercent').textContent=pct===null?'—':`${Math.floor(pct)}%`;
  $('downloadBytes').textContent=Number.isFinite(d.downloaded)?`${mb(d.downloaded)}${d.total?` / ${mb(d.total)}`:''}`:'—';
  $('downloadSpeed').textContent=stage==='converting'&&d.encodeSpeed>0?`${d.encodeSpeed.toFixed(1)}× real time`:d.speed>0?(d.speed>=MB?`${(d.speed/MB).toFixed(2)} MB/s`:`${(d.speed/1000).toFixed(0)} KB/s`):'—';
  $('downloadETA').textContent=stage==='done'?'0:00':Number.isFinite(d.eta)?`~${fmt(Math.ceil(d.eta))}`:'—';$('downloadElapsed').textContent=fmt((Date.now()-task.started)/1000);
  $('downloadQuality').textContent=[d.sourceAudio?'Source: '+audioLabel(d.sourceAudio):task.provider==='cobalt'?'Source quality unavailable from Cobalt.':'Source quality: checking…',d.outputAudio?'Saved: '+audioLabel(d.outputAudio):d.outputEstimate?'Target (estimate): '+audioLabel({...d.outputEstimate,estimated:true}):'',d.conversionSkipped?'Original audio · no re-encoding':''].filter(Boolean).join('\n');
  $('downloadDetail').textContent=d.detail||({retrying:'Temporary network failure · attempt '+(d.attempt||2)+' of 4',preparing:'Checking video duration and storage requirements.',connecting:'Waiting for the source to respond.',downloading:'Time left estimates this download stage only.',validating:'Checking that the provider returned playable audio.',preparing_conversion:'Checking the downloaded source before encoding.',converting:Number.isFinite(d.encodedSeconds)&&d.mediaSeconds?`Encoded ${fmt(d.encodedSeconds)} of ${fmt(d.mediaSeconds)}. ETA is for conversion only.`:'Encoding audio; waiting for the first progress report.',transferring:'Moving the finished audio into your browser.',saving:'Saving audio without removing existing tracks.',done:'Saved locally.',cancelled:'Stopped on this device. The server may still finish its current conversion.'}[stage]||'');
  for(const fill of [$('downloadMeterFill'),$('downloadFill')]){fill.classList.toggle('converting',pct===null&&!finished);fill.style.width=`${pct??0}%`}
  if(pct===null)$('downloadMeter').removeAttribute('aria-valuenow');else $('downloadMeter').setAttribute('aria-valuenow',String(Math.floor(pct)));
  $('failureActions').hidden=stage!=='failed';$('fallbackVideo').hidden=!task.track?.youtubeId;if(task.track?.youtubeId)$('fallbackVideo').href='https://www.youtube.com/watch?v='+task.track.youtubeId;$('retryDownload').hidden=stage!=='failed'||['access_denied','rate_limited','authentication'].includes(d.code);$('retryDownload').onclick=()=>downloadOnly(task.track);$('downloadProgress').hidden=finished; $('downloadAuthHelp').hidden=!(stage==='failed'&&/sign.in|browser session|cookie/i.test(d.detail||''));
}
$('dismissDownload').onclick=()=>{if(!jobs.size){clearTimeout(downloadHideTimer);finishedDownloads.clear();focusedDownload=null;$('downloadsPanel').hidden=true;refreshDownloadQueue()}};
async function saveTrack(t,manual=false,batchAuthorized=false){
  if(getCached(t.id))return getCached(t.id);const existing=jobFor(t.id);if(existing){if(manual)existing.manual=true;return existing.promise;}if(!permitted(t))throw Error('This track cannot be cached');if(!networkAllowsDownload())throw Error('Wi-Fi-only downloads enabled');if(!db&&!nativeStore)throw Error('Local storage is unavailable');if(t.size>prefs.mb*MB)throw Error('Track exceeds the storage limit; raise the limit in Settings');if(t.youtubeId&&!batchAuthorized&&!await confirmRelay('Download audio from this video? Confirm only if you are authorized to download it.'))throw new DOMException('Cancelled','AbortError');
  const controller=new AbortController(),task={id:t.id,track:t,manual,controller,serverId:jobId(),provider:t.youtubeId?prefs.provider:'direct',started:Date.now(),display:{stage:t.youtubeId?'preparing':'connecting',percent:null,downloaded:null,total:null,speed:null,eta:null},phase:'server',polling:false,misses:0};task.display.stage='queued';task.settings={quality:prefs.quality,limit:prefs.mb,mode:prefs.mode};finishedDownloads.delete(t.id);const pending=downloadQueue.add(task,()=>performDownload(task));focusedDownload=task;downloadQueue.pump();drawDownload(task);queueMicrotask(()=>{render();updatePlayer()});return pending;
}
async function performDownload(task){
 const t=task.track,controller=task.controller;if(controller.signal.aborted)throw new DOMException('Cancelled','AbortError');
 drawDownload(task,{stage:t.youtubeId?'preparing':'connecting'});
  task.ticker=setInterval(async()=>{
    if(jobFor(task.id)!==task)return;drawDownload(task);
    if(!t.youtubeId||task.phase!=='server'||task.polling)return;task.polling=true;
    try{const r=await fetch(`/api/progress?job=${task.serverId}`,{cache:'no-store',signal:controller.signal});if(!r.ok)throw Error('Progress unavailable');const d=await r.json();if(jobFor(task.id)!==task||task.phase!=='server')return;task.misses=0;if(['preparing','connecting','downloading','preparing_conversion','converting','validating','transferring','retrying'].includes(d.stage))drawDownload(task,{...d,detail:''});}
    catch(e){if(jobFor(task.id)===task&&task.phase==='server'&&++task.misses>=4)drawDownload(task,{detail:'Waiting for server progress updates…'});}
    finally{task.polling=false;}
  },750);
  try{
    const r=t.youtubeId?await fetch('/api/mp3',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({id:t.youtubeId,quality:task.settings.quality,limit:Math.min(500,task.settings.limit),authorized:true,job:task.serverId,provider:task.provider,mode:task.settings.mode,supported:supportedAudio()}),signal:controller.signal}):await fetch(t.url,{signal:controller.signal,mode:'cors'});
    if(!r.ok){let msg=`Audio source returned ${r.status}`,code=null;if(t.youtubeId){try{const data=await r.json();msg=data.error||msg;code=data.code}catch{}}const error=Error(msg);error.code=code;throw error}
    let audioInfo=null;try{audioInfo=JSON.parse(r.headers.get('X-Relay-Audio')||'null')}catch{};if(audioInfo){t.audioInfo=audioInfo;drawDownload(task,{sourceAudio:audioInfo.source,outputAudio:audioInfo.output,conversionSkipped:audioInfo.skipped});}
    task.phase='transfer';const length=Number(r.headers.get('content-length')||0);if(length>prefs.mb*MB)throw Error('Track exceeds the storage limit');const type=(r.headers.get('content-type')||'').split(';')[0];if(type&&!(type.startsWith('audio/')||['application/octet-stream','application/ogg','binary/octet-stream','video/ogg','video/mp4'].includes(type)))throw Error('Source did not return an audio file');
    let chunks=[],size=0;const transferStart=performance.now();let lastUpdate=0;drawDownload(task,{stage:t.youtubeId?'transferring':'downloading',downloaded:0,total:length||null,percent:length?0:null,speed:null,eta:null,detail:''});
    const reader=r.body?.getReader();if(reader){try{while(true){const {done,value}=await reader.read();if(done)break;size+=value.byteLength;if(size>prefs.mb*MB){controller.abort();throw Error('Track exceeds the storage limit')}chunks.push(value);const now=performance.now();if(now-lastUpdate>=150){lastUpdate=now;const secs=(now-transferStart)/1000,speed=secs>.25?size/secs:null;drawDownload(task,{downloaded:size,percent:length?Math.min(100,100*size/length):null,speed,eta:length&&speed?Math.max(0,(length-size)/speed):null})}}}finally{reader.releaseLock()}}else{const b=await r.blob();size=b.size;chunks=[b]}
    if(!size||size>prefs.mb*MB)throw Error('Invalid audio size');if(controller.signal.aborted||jobFor(task.id)!==task)throw new DOMException('Cancelled','AbortError');if(length&&size!==length&& !r.headers.get('content-encoding'))throw Error('Incomplete audio transfer');
    drawDownload(task,{stage:'saving',downloaded:size,total:size,percent:null,speed:null,eta:null,detail:''});const blob=new Blob(chunks,{type:type.startsWith('audio/')?type:''});const entry={id:t.id,track:t,blob,size,used:Date.now()};await updateStore({put:entry});if(audioInfo)remember(t);if(!getCached(t.id))throw Error('Track did not fit the storage limit');if(jobFor(task.id)===task)drawDownload(task,{stage:'done',percent:100,downloaded:size,total:size,speed:null,eta:0,detail:''});return getCached(t.id);
  }catch(e){
    if(t.youtubeId && e.name==='TypeError' && !controller.signal.aborted){
      // Fetch hides transport errors. Recover the backend's actual job status if possible.
      let d=null;const check=new AbortController();const timer=setTimeout(()=>check.abort(),3500);
      try{const r=await fetch(`/api/progress?job=${task.serverId}`,{cache:'no-store',signal:check.signal});if(r.ok)d=await r.json()}catch{}finally{clearTimeout(timer)}
      const original=e.message; e=Error(d?.error|| (d?`Download connection interrupted (last server stage: ${d.stage}). Check the Relay terminal; the previous mix is unchanged.`:`Cannot contact the download server (${original}). Check that the Relay terminal is still open.`));e.code=d?.code||'transport';
    }
    if(jobFor(task.id)===task)drawDownload(task,{stage:e.name==='AbortError'?'cancelled':'failed',percent:null,speed:null,eta:null,detail:e.name==='AbortError'?'':e.message,code:e.code});throw e}
  finally{clearInterval(task.ticker)}
}
// Official YouTube player: isolated iframe, no extraction or download.
function validVideoId(id){return typeof id==='string'&&/^[A-Za-z0-9_-]{11}$/.test(id)}
function videoEmbedUrl(id){if(!validVideoId(id))throw new Error('Invalid YouTube video ID');return 'https://www.youtube.com/embed/'+id+'?autoplay=1&playsinline=1&controls=1';}
function closeVideo(){const dialog=$('videoDialog');$('videoFrameHost').replaceChildren();if(dialog.open)dialog.close();}
function openVideo(t){globalThis.window?.relayCrossfadeStop?.();cancelRouteResume();
 if(!validVideoId(t?.youtubeId)){toast('This track has no valid YouTube video.');return;}
 if(!navigator.onLine){toast('Connect to the internet to watch this video.');return;}
 closeVideo();resetSeek();savePosition(true);++playToken;onlineAttempt=null;
 cancelAutoDownloads();
 // Invalidate pending stream requests and unload both audio elements, preventing overlapping sound.
 loadedId=null;pendingResume=null;liveId=null;
 for(const el of [localAudio,directAudio]){el.pause();el.removeAttribute('src');el.load();}
 if(objectUrl){URL.revokeObjectURL(objectUrl);objectUrl=null;}
 $('videoTitle').textContent=t.title||'YouTube video';
 const dialog=$('videoDialog');dialog.showModal();
 const frame=document.createElement('iframe');frame.title='YouTube video player';
 frame.referrerPolicy='strict-origin-when-cross-origin';
 frame.setAttribute('allow','autoplay; encrypted-media; fullscreen; picture-in-picture');
 frame.setAttribute('allowfullscreen','');
 // Keep the remote frame separate from the Relay document and native bridge.
 frame.setAttribute('sandbox','allow-scripts allow-same-origin allow-presentation');
 frame.src=videoEmbedUrl(t.youtubeId);$('videoFrameHost').append(frame);
 updatePlayer();
}
$('videoClose').onclick=closeVideo;
$('videoDialog').addEventListener('close',()=>{if(!$('videoDialog').open)$('videoFrameHost').replaceChildren();});
$('videoDialog').addEventListener('cancel',e=>{e.preventDefault();closeVideo();});
$('visualVideo').onclick=()=>{if(current)openVideo(current);};

// Keep one streaming attempt per playback token; never retry an old track or loop on failure.
let onlineAttempt=null;
function activeOnline(a){return a&&a===onlineAttempt&&a.token===playToken&&current?.id===a.id&&liveId===a.id&&audio===localAudio&&audio.getAttribute('src')===a.url}
function startOnlineAttempt(a,mode){a.mode=mode;a.handling=false;a.url=a.base+(mode==='mp3'?'&format=mp3':'&seekable='+mode);audio.pause();audio.src=a.url;audio.preload='auto';audio.load();playAudio()}
async function handleOnlineFailure(a){
 if(!activeOnline(a)||a.handling)return; a.handling=true;
 let detail=null;
 try{const ctrl=new AbortController(),timer=setTimeout(()=>ctrl.abort(),2000);try{const r=await fetch(a.status+'&mode='+a.mode,{cache:'no-store',signal:ctrl.signal});if(r.ok)detail=await r.json()}finally{clearTimeout(timer)}}catch{}
 if(!activeOnline(a))return;
 if(['access_denied','rate_limited','authentication'].includes(detail?.code)){a.failed=true;toast(detail.error);$('nowState').textContent='Source access failed';return}
 if(a.mode!=='mp3'){toast('Native audio failed. Switching to compatible MP3…');$('nowState').textContent='Switching to compatible audio…';startOnlineAttempt(a,'mp3');return}
 a.failed=true;toast(detail?.error||'Online audio failed even in MP3 mode. Check Settings > Diagnostics or retry.');$('nowState').textContent='Online playback failed';
}
function playAudio(){if(powerHold&&prefs.protectHeadphoneVolume){toast('Playback held · press Play after checking headphone volume');return}if(globalThis.window?.relay29NativeActive)return;globalThis.window?.relayStudioStop?.();levelGeneration++;cancelRouteResume();if($('videoDialog').open)return;if(activeOnline(onlineAttempt)&&onlineAttempt.failed){playOnline(current,true);return}const el=audio,src=el.getAttribute('src'),token=playToken;try{el.preservesPitch=preservePitch(prefs.rate,prefs.speedMode);el.playbackRate=prefs.rate}catch{};if(el===localAudio)resumeVisualAudio();const starting=el.paused;if(starting){cancelTransportFade(0);applyVolume()}el.play().then(()=>{if(starting&&el===audio&&src===el.getAttribute('src')&&token===playToken&&!el.paused&&!pausePending&&!powerHold)rampTransportFade(1,180)}).catch(e=>{if(el!==audio||src!==el.getAttribute('src')||token!==playToken)return;if(e.name==='NotAllowedError')toast('Tap play to start audio.');else if(e.name!=='AbortError'){if(activeOnline(onlineAttempt))handleOnlineFailure(onlineAttempt);else toast('This audio could not be played by your browser.')}})}
function loadAudio(t,entry,autoplay=true,restore=false){resetSeek();liveId=null;if(entry?.track?.audioInfo){t.audioInfo=entry.track.audioInfo;$('nowArtist').textContent=t.artist+' · '+audioLabel(t.audioInfo.output);}loadedId=null;audio.pause();audio.removeAttribute('src');audio.load();audio=entry||t.disk?localAudio:directAudio;applyVolume();audio.preservesPitch=preservePitch(prefs.rate,prefs.speedMode);audio.playbackRate=prefs.rate;if(objectUrl){URL.revokeObjectURL(objectUrl);objectUrl=null}audio.removeAttribute('src');if(entry?.native){audio.src=nativeUrl(entry.id)}else if(entry){objectUrl=URL.createObjectURL(entry.blob);audio.src=objectUrl}else if(t.disk)audio.src='/api/local-audio?id='+encodeURIComponent(t.id);else if(t.url)audio.src=t.url;pendingResume=restore&&prefs.resume?(library[t.id]?.position||0):0;loadedId=t.id;audio.load();if(audio.hasAttribute('src')){startLeveledAudio(t,entry,autoplay)}else toast('This local file has been removed. Import it again.')}
let liveId=null;
localAudio.addEventListener('playing',()=>{if(activeOnline(onlineAttempt)&&!onlineAttempt.startedPlayback){onlineAttempt.startedPlayback=true;console.info('Relay online startup: '+(Date.now()-onlineAttempt.requested)+' ms')}if(audio===localAudio){const id=current?.id;setTimeout(()=>{if(current?.id===id&&!audio.paused)ensureInlineLyrics()},600)}});
async function playOnline(t,repeat=false){globalThis.window?.relayCrossfadeStop?.();cancelRouteResume();
 closeVideo();
 if(!t.youtubeId){loadAudio(t,null);return}
 if(!repeat&&!sessionStorage.getItem('relay-online-consent')){if(!await confirmRelay('Play online without saving audio? Continue only for audio you are authorized to retrieve this session.'))return;sessionStorage.setItem('relay-online-consent','1')}
 resetSeek();savePosition(true);const token=++playToken,requested=Date.now();cancelAutoDownloads();audio.pause();audio.removeAttribute('src');audio.load();
 if(objectUrl){URL.revokeObjectURL(objectUrl);objectUrl=null}
 audio=localAudio;resumeVisualAudio();liveId=t.id;setCurrent(t);levelGeneration++;trackLevel=1;applyTrackLevel();remember(t,{played:Date.now()});loadedId=null;pendingResume=null;applyVolume();
 $('nowState').textContent='Connecting to online audio…';
 try{const r=await fetch('/api/stream-ticket',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({id:t.youtubeId,authorized:true})});const j=await r.json();if(!r.ok)throw Error(j.error||'Online playback unavailable');if(token!==playToken)return;loadedId=t.id;const query='?id='+encodeURIComponent(t.youtubeId)+'&ticket='+encodeURIComponent(j.ticket);onlineAttempt={id:t.id,token,requested,base:'/api/stream'+query,status:'/api/stream-status'+query};startOnlineAttempt(onlineAttempt,audio.canPlayType('audio/webm; codecs=opus')?'webm':audio.canPlayType('audio/mp4; codecs=mp4a.40.2')?'m4a':'mp3');updatePlayer()}
 catch(e){if(token===playToken){liveId=null;toast(e.message+' · You can open the original video instead.');updatePlayer()}}
}
function setCurrent(t){if(!t.art&&t.id){const source=getCached(t.id)?.track?.art||library[t.id]?.track?.art;if(typeof source==='string'&&source)t={...t,art:source}}const changed=current?.id!==t.id;if(changed){resetBass();$('elapsed').textContent='0:00';$('visualTime').textContent='0:00';$('seek').value=0;$('visualSeek').value=0}if(current?.id!==t.id){levelGeneration++;trackLevel=1;applyTrackLevel()}current=t;if(changed&&!$('visualDialog').hidden)trackPalette(t);if(changed){soundAtEntry={...globalSound};applySongSound(nextSound(globalSound,songSounds,t.id));}refreshLyrics();if(!$('visualDialog').hidden&&!liveId)ensureInlineLyrics();$('nowTitle').textContent=t.title;$('nowArtist').textContent=t.artist+(t.audioInfo?.output?' · '+audioLabel(t.audioInfo.output):'');cover($('nowArt'),t);if(!$('visualDialog').hidden){refreshVisualArt(t);startVisual()}else{visualArtPending=true;if(changed){
 ++artGeneration;trackPalette(t)
}};if('mediaSession'in navigator){try{navigator.mediaSession.metadata=new MediaMetadata({title:t.title,artist:t.artist})}catch{}}updatePlayer();paintTransport()}
async function choose(t){cancelRouteResume();closeVideo();if(t.youtubeId&&!getCached(t.id)&&!(current?.id===t.id&&audio.hasAttribute('src'))){if(!prefs.auto||!networkAllowsDownload()){await playOnline(t);return}if(!await confirmRelay('Play and save this track? Continue only for audio you are authorized to download.'))return;const online=playOnline(t,true),token=playToken;await online;if(token===playToken&&current?.id===t.id&&liveId===t.id&&loadedId===t.id){const save=()=>{if(token!==playToken||current?.id!==t.id)return;saveTrack(t,false,true).catch(e=>{if(e.name!=='AbortError'&&token===playToken)toast('Offline save failed: '+e.message)})};if(!audio.paused&&audio.readyState>=3)save();else audio.addEventListener('playing',save,{once:true});}return}if(getCached(t.id)||t.disk||prefs.auto||t.youtubeId)resumeVisualAudio();if(current?.id===t.id&&audio.hasAttribute('src')&&!(liveId===t.id&&getCached(t.id))){toggleAudio();return}savePosition(true);loadedId=null;const token=++playToken;cancelAutoDownloads();remember(t,{played:Date.now()});setCurrent(t);const entry=getCached(t.id);if(t.disk){loadAudio(t,null);return}if(entry){loadAudio(t,entry);updateStore({put:{...entry,used:Date.now()}}).catch(()=>{});return}if(!navigator.onLine||t.local){audio.pause();audio.removeAttribute('src');audio.load();toast('This song is not cached. Connect to the internet or import it again.');return}if(prefs.auto&&networkAllowsDownload()&&!t.youtubeId){loadAudio(t,null);const save=()=>{if(token!==playToken||current?.id!==t.id)return;saveTrack(t).catch(e=>{if(e.name!=='AbortError'&&token===playToken)toast('Offline save failed: '+e.message)})};if(!audio.paused&&audio.readyState>=3)save();else audio.addEventListener('playing',save,{once:true});}else if(t.youtubeId){await playOnline(t)}else loadAudio(t,null)}
async function downloadOnly(t){try{await saveTrack(t,true);toast('Track saved for offline playback.')}catch(e){if(e.name!=='AbortError')toast(`Could not cache: ${e.message}. Try importing the file instead.`)}}
async function removeTracks(ids){globalThis.window?.relayCrossfadeStop?.();try{const requested=[...new Set(ids)].filter(id=>getCached(id));if(!requested.length)return false;if(requested.some(id=>jobFor(id)))throw Error('Wait until the selected downloads finish or cancel them first');const title=getCached(requested[0])?.track?.title||'this song';const message=requested.length===1?`Remove “${title}” from offline storage?`:`Remove ${requested.length} selected songs from offline storage?`;if(!await confirmRelay(message+'\nOther devices and original imported files are not deleted.'))return false;if(requested.some(id=>jobFor(id)))throw Error('A selected download is active; try again after it finishes');if(current&&requested.includes(current.id)){savePosition(true);cancelRouteResume();++playToken;audio.pause();audio.removeAttribute('src');audio.load();loadedId=null;liveId=null;pendingResume=null;if(objectUrl){URL.revokeObjectURL(objectUrl);objectUrl=null}}await updateStore({remove:requested});for(const id of requested)selectedSongs.delete(id);render();toast(requested.length===1?'Removed from offline storage.':`Removed ${requested.length} songs from offline storage.`);return true}catch(e){toast(e.message);return false}}
async function removeTrack(id){return removeTracks([id])}
async function deleteSelection(){if(tab!=='offline')return;await removeTracks([...selectedSongs.keys()])}
async function importFile(file,select=true){if(!file)return false;try{if(file.size>prefs.mb*MB)throw Error('File exceeds the storage limit');const tags=await readTags(file);const t={id:'local-'+encodeURIComponent(file.webkitRelativePath||file.name)+'-'+file.size+'-'+file.lastModified,title:file.name.replace(/\.[^.]+$/,''),artist:'Imported audio',url:'',art:'',license:'',source:'',provider:'Local',duration:0,size:file.size,local:true,folder:(file.webkitRelativePath||'').split('/').slice(0,-1).join('/'),date:new Date(file.lastModified).toISOString().slice(0,10),...tags};if(getCached(t.id))return false;if(!select&&cached.reduce((a,b)=>a+b.size,0)+file.size>prefs.mb*MB)throw Error('Storage limit reached; existing tracks kept');await updateStore({put:{id:t.id,track:t,blob:file,size:file.size,used:Date.now()}});if(select){setTab('offline');queue=cached.map(x=>x.track);await choose(t)}return true}catch(e){toast(`Import failed: ${e.message}`);return false}}
async function addDirect(){const url=safeUrl($('directUrl').value.trim());if(!url){toast('Enter a valid HTTPS direct audio URL.');return}if(!$('directAllowed').checked){toast('Confirm you have permission to download this audio.');return}const u=new URL(url);if(/(^|\.)(youtube\.com|youtu\.be|youtube-nocookie\.com|googlevideo\.com)$/.test(u.hostname)){toast('Use a direct authorized audio file, not a YouTube video URL.');return}const t={id:'direct-'+url,title:$('directTitle').value.trim()||decodeURIComponent(u.pathname.split('/').pop()||'Audio').replace(/\.[^.]+$/,''),artist:'Direct audio',provider:'Your link',url,art:'',source:url,license:'',duration:0,size:0,local:false,direct:true};$('directDialog').close();remember(t,{played:Date.now()});setTab('history');queue=listForTab();await choose(t)}
function step(d){const i=queue.findIndex(t=>t.id===current?.id);if(i>=0&&queue[i+d])choose(queue[i+d])}
$('tabHistory').onclick=()=>setTab('history');$('tabFavorites').onclick=()=>setTab('favorites');$('favoriteNow').onclick=()=>current&&favorite(current);$('back30').onclick=()=>seekBy(-30);$('forward30').onclick=()=>seekBy(30);// BEGIN SPEED POLICY
function preservePitch(rate,mode){return mode==='original'||(mode!=='smooth'&&rate>=1)}
// END SPEED POLICY
function setRate(value){prefs.rate=Math.max(.5,Math.min(2,Number(value)||1));for(const id of ['speed','visualSpeed']){$(id).value=prefs.rate;$(id+'Label').textContent=prefs.rate.toFixed(2)+'×'}for(const el of [localAudio,directAudio]){try{el.preservesPitch=preservePitch(prefs.rate,prefs.speedMode);el.defaultPlaybackRate=prefs.rate;el.playbackRate=prefs.rate}catch{};}persist()}for(const id of ['speed','visualSpeed']){const slider=$(id);slider.oninput=()=>{$(id+'Label').textContent=Number(slider.value).toFixed(2)+'×'};slider.onchange=()=>setRate(slider.value)}for(const id of ['speedMode','visualSpeedMode']){$(id).value=['auto','original','smooth'].includes(prefs.speedMode)?prefs.speedMode:'auto';$(id).onchange=()=>{prefs.speedMode=$(id).value;$('speedMode').value=$('visualSpeedMode').value=prefs.speedMode;setRate(prefs.rate)}}setRate(prefs.rate);$('directOpen').onclick=()=>$('directDialog').showModal();$('directClose').onclick=()=>$('directDialog').close();$('directAdd').onclick=()=>addDirect().catch(e=>toast(e.message));
$('playlistSearch').hidden=true;$('playlistLink').hidden=standaloneWeb;$('playlistSearch').onclick=()=>searchPlaylists();$('playlistLink').onclick=async()=>{const raw=await relayDialog('Paste a public YouTube playlist link.',{title:'Open playlist',accept:'Open',input:true});if(raw)openPlaylist(playlistId(raw))};$('downloadPlaylist').onclick=savePlaylist;$('selectAllResults').onclick=()=>{(tab==='offline'?listForTab().filter(t=>getCached(t.id)&&!jobFor(t.id)):results.filter(canSelectSong)).forEach(t=>selectSong(t,true));render()};$('parallelDownloads').value=String(downloadQueue.limit);$('parallelDownloads').onchange=()=>{prefs.parallelDownloads=downloadQueue.limit=Math.max(1,Math.min(4,Number($('parallelDownloads').value)||2));persist();downloadQueue.pump()};
$('resultPrev').onclick=()=>{resultViewPage--;render()};$('resultNext').onclick=()=>{resultViewPage++;render()};$('selectSongs').onclick=()=>{selectingSongs=!selectingSongs;if(!selectingSongs)selectedSongs.clear();render()};$('selectPage').onclick=()=>{visibleSearchPage(results,resultViewPage).filter(canSelectSong).forEach(t=>selectSong(t,true));render()};$('clearSelection').onclick=()=>{selectedSongs.clear();render()};$('downloadSelected').onclick=downloadSelection;$('deleteSelected').onclick=deleteSelection;$('groupSelected').onclick=()=>{if(tab==='offline')openBulkGroup([...selectedSongs.keys()])};
$('searchForm').onsubmit=e=>{e.preventDefault();search($('query').value)};$('chips').onclick=e=>{if(e.target.dataset.query)search(e.target.dataset.query)};$('more').onclick=()=>{if(tab==='local'){localLimit+=250;render()}else search(searchTerm,true)};$('searchSource').onchange=()=>{if($('query').value.trim())search($('query').value)};$('tabSearch').onclick=()=>setTab('search');$('tabOffline').onclick=()=>setTab('offline');$('tabLocal').onclick=()=>{setTab('local');if(!localTracks.length&&!standaloneWeb)refreshLocal()};$('libraryQuery').oninput=e=>{libraryFilters[tab]=e.target.value;localLimit=250;render()};$('scanLocal').onclick=scanLocal; if(standaloneWeb)$('tabLocal').hidden=true;$('importFile').onchange=e=>{importFile(e.target.files[0]);e.target.value=''};$('play').onclick=()=>{cancelRouteResume();if(current){if(!audio.hasAttribute('src')){if(!jobFor(current.id)){const t=current;current=null;choose(t)}}else toggleAudio()}};$('prev').onclick=()=>step(-1);function updateRepeat(){for(const id of ['repeatOne','visualRepeat']){const b=$(id);b.setAttribute('aria-pressed',String(!!prefs.repeatOne));b.classList.toggle('repeat-active',!!prefs.repeatOne);b.title=prefs.repeatOne?'Repeat one on':'Repeat one off';}}function toggleRepeat(){prefs.repeatOne=!prefs.repeatOne;persist();updateRepeat()}$('repeatOne').onclick=toggleRepeat;$('visualRepeat').onclick=toggleRepeat;updateRepeat();$('next').onclick=()=>step(1);$('saveNow').onclick=()=>current&&!current.disk&&(getCached(current.id)?removeTrack(current.id):downloadOnly(current));$('volume').oninput=()=>{prefs.volume=Number($('volume').value);applyVolume();persist()};$('volume').value=prefs.volume;applyVolume();
for(const element of [localAudio,directAudio]){const bind=(name,fn)=>element.addEventListener(name,e=>{if(audio===element)fn(e)});bind('loadedmetadata',()=>{if(loadedId!==current?.id)return;audio.preservesPitch=preservePitch(prefs.rate,prefs.speedMode);audio.playbackRate=prefs.rate;if(pendingResume>0&&pendingResume<audio.duration-1)audio.currentTime=pendingResume;pendingResume=null});bind('timeupdate',()=>savePosition());bind('pause',()=>savePosition(true));bind('seeked',()=>savePosition(true));
for(const event of ['timeupdate','durationchange','loadedmetadata','emptied','progress','canplay'])bind(event,()=>{const d=trackDuration();if(!scrubbing.has($('seek')))$('elapsed').textContent=fmt(audio.currentTime);$('duration').textContent=d?fmt(d):liveId?'LIVE':'0:00';$('seek').disabled=!canSeek();for(const id of ['back30','forward30','visualBack','visualForward'])$(id).disabled=!canSeek();if(!scrubbing.has($('seek')))$('seek').value=d&&Number.isFinite(d)?Math.min(100,100*audio.currentTime/d):0});for(const event of ['play','pause'])bind(event,()=>{updatePlayer();paintTransport()});bind('ended',()=>{savePosition(true);if(prefs.repeatOne&&current){if(liveId===current.id){playOnline(current,true);return}try{audio.currentTime=0;playAudio()}catch{choose(current)}return}step(1)});bind('error',()=>{if(!audio.hasAttribute('src')||!audio.error)return;if(activeOnline(onlineAttempt))handleOnlineFailure(onlineAttempt);else toast('Audio unavailable or unsupported. Try another track.')});
}
window.addEventListener('pagehide',()=>savePosition(true));document.addEventListener('visibilitychange',()=>{if(document.hidden)savePosition(true)});
async function refreshSession(){try{const r=await fetch('/api/health',{cache:'no-store'});if(r.status===401){$('sessionStatus').textContent='Pair this device first.';$('diagnosticStatus').textContent='Pair this device in Devices.';return}if(!r.ok)throw Error('Unavailable');const h=await r.json();$('sessionStatus').textContent=h.browserSession?`Browser session mode enabled: ${h.browserSession}. Sign-in itself has not been verified.`:h.version==='5.21.2'?'Guest mode · optional sign-in not enabled.':'Older server detected. Restart Relay 5.21.2.';$('providerStatus').textContent='Local media engine';prefs.provider='local';$('diagnosticStatus').textContent=[`Server: ${h.version}`,`Search: ${h.search}`,`yt-dlp: ${h.yt_dlp||'not installed'}`,`EJS package: ${h.ejs||'not detected'}`,`Deno: ${h.deno?'found':'not found'}`,`Node: ${h.node?'found (not necessarily enabled)':'not found'}`,`FFmpeg: ${h.ffmpeg?'found':'missing'}`,`FFprobe: ${h.ffprobe?'found':'missing'}`,`FFprobe path: ${h.ffprobePath||'not found'}`,`FFmpeg path: ${h.ffmpegPath||'not found'}`,`Deno path: ${h.denoPath||'not found'}`].join('\n')}catch{$('sessionStatus').textContent='Local server unavailable.';$('diagnosticStatus').textContent='Cannot contact the local Relay server.'}}
async function musicFolder(action='status'){
 const api=window.pywebview?.api,panel=$('musicFolderPanel');
 if(!panel||!api?.music_folder||standaloneWeb)return;
 panel.hidden=false;
 const pick=$('pickMusicFolder'),reset=$('resetMusicFolder'),label=$('musicFolderLabel');
 pick.onclick=()=>musicFolder('pick');reset.onclick=()=>musicFolder('reset');
 pick.disabled=reset.disabled=true;
 try{
  const info=await api.music_folder(action);
  label.textContent=info.error||((info.available?'':'Drive unavailable · ')+info.folder);
  reset.hidden=!!info.default;
 }catch{label.textContent='Could not read the download folder.'}
 finally{pick.disabled=reset.disabled=false}
}
function openSettings(){musicFolder();refreshOutputs();speechControl('status');$('settings').showModal();const d=$('libraryDiagnostics');if(d)d.textContent='Relay 5.21.2 · '+cached.length+' stored · '+$('results').children.length+' visible ('+tab+')';refreshSession()}
$('mediaProvider').value=prefs.provider;$('mediaProvider').onchange=()=>{prefs.provider='local';persist()};$('settingsOpen').onclick=openSettings;$('downloadDiagnostics').onclick=()=>{openSettings();$('advancedSettings').open=true};$('diagnosticRefresh').onclick=refreshSession;$('downloadAuthHelp').onclick=()=>{openSettings();$('advancedSettings').open=true};$('sessionRefresh').onclick=refreshSession;$('settingsClose').onclick=()=>$('settings').close();$('autoCache').checked=prefs.auto;$('resumeSetting').checked=prefs.resume;$('resumeSetting').onchange=()=>{prefs.resume=$('resumeSetting').checked;persist()};$('wifiSetting').checked=prefs.wifi;$('wifiSetting').onchange=()=>{prefs.wifi=$('wifiSetting').checked;persist()};$('audioMode').value=prefs.mode;$('audioMode').onchange=()=>{prefs.mode=$('audioMode').value;persist()};$('mp3Quality').value=prefs.quality;$('mp3Quality').onchange=()=>{prefs.quality=Number($('mp3Quality').value);persist()};$('byteLimit').value=prefs.mb;$('autoCache').onchange=()=>{prefs.auto=$('autoCache').checked;persist()};async function changeLimits(){prefs.mb=Number($('byteLimit').value);persist();refresh();if(cached.reduce((n,t)=>n+t.size,0)>prefs.mb*MB)toast("Existing music kept. Raise the limit to save more.")}$('byteLimit').onchange=changeLimits;$('clearCache').onclick=async()=>{if(!await confirmRelay('Remove all cached audio from this device?'))return;for(const t of jobs.values())cancelDownload(t);await Promise.allSettled([...jobs.values()].map(t=>t.promise));try{await updateStore({clear:true});toast('Offline storage cleared.')}catch(e){toast(e.message)}};
function connection(){const on=navigator.onLine;$('connection').textContent=on?'Online':'Offline';$('connection').classList.toggle('offline',!on);if(!on)setTab('offline')}window.addEventListener('online',connection);window.addEventListener('offline',connection);window.addEventListener('beforeinstallprompt',e=>{e.preventDefault();installPrompt=e;$('install').hidden=false});$('install').onclick=async()=>{if(installPrompt){await installPrompt.prompt();installPrompt=null;$('install').hidden=true}};
if('mediaSession'in navigator)for(const [action,fn] of Object.entries({play:()=>userPlayAudio(),pause:()=>{cancelRouteResume();softPause()},previoustrack:()=>step(-1),nexttrack:()=>step(1),seekbackward:d=>seekBy(-(d.seekOffset||30)),seekforward:d=>seekBy(d.seekOffset||30),seekto:d=>{if(d.seekTime!=null)commitSeek(d.seekTime)}})){try{navigator.mediaSession.setActionHandler(action,fn)}catch{}}
// Export existing audio bytes; never request a network download or re-encode.
function exportName(entry){
  const mime=(entry.blob?.type||entry.mime||'').toLowerCase().split(';')[0], codec=(entry.track.audioInfo?.output?.codec||'').toLowerCase();
  const exts={'audio/mpeg':'mp3','audio/mp3':'mp3','audio/mp4':'m4a','audio/x-m4a':'m4a','audio/aac':'aac','audio/webm':'webm','video/webm':'webm','audio/ogg':'ogg','application/ogg':'ogg','audio/opus':'opus','audio/wav':'wav','audio/x-wav':'wav','audio/flac':'flac','audio/x-flac':'flac'};
  const originalExt=(entry.track.title||'').match(/\.(mp3|m4a|aac|webm|ogg|opus|wav|flac)$/i)?.[1]?.toLowerCase();
  const ext=exts[mime]||({'mp3':'mp3','aac':'m4a','opus':'opus','vorbis':'ogg','flac':'flac'}[codec])||originalExt||'audio';
  const safe=s=>String(s||'Untitled').replace(/[<>:"/\\|?*\x00-\x1f]/g,'_').replace(/[. ]+$/g,'').trim().slice(0,105)||'Untitled';
  const prefix=/^yt-[A-Za-z0-9_-]{11}$/.test(entry.id)?'Relay '+entry.id+' -- ':'Relay -- ';
  let title=safe(entry.track.title); if(originalExt&&title.toLowerCase().endsWith('.'+originalExt))title=title.slice(0,-originalExt.length-1);
  return prefix+title+'.'+ext;
}
async function exportOne(id){const entry=getCached(id);if(!entry)return;let blob;try{blob=await entryBlob(entry)}catch(e){toast(e.message);return}const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download=exportName(entry);document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),60000);toast('Exported audio to your browser downloads. Copy to your phone using USB or Quick Share.');}
// ZIP store-only export; CRC is computed in bounded chunks. The browser may impose its own download limit.
async function exportWebZip(){const items=[...cached];if(!items.length)return;const total=items.reduce((n,e)=>n+e.size,0);if(total>1000000000||items.length>10000)throw Error('For large libraries export in smaller batches or individual tracks (ZIP limit 1 GB).');const parts=[],central=[],names=new Set();let offset=0;const enc=new TextEncoder();const table=Array.from({length:256},(_,i)=>{for(let j=0;j<8;j++)i=(i&1)?0xedb88320^(i>>>1):i>>>1;return i>>>0});const header=(size,sig)=>{const b=new Uint8Array(size),v=new DataView(b.buffer);v.setUint32(0,sig,true);return [b,v]};
 async function add(name,blob){let crc=0xffffffff;for(let p=0;p<blob.size;p+=1048576){const bytes=new Uint8Array(await blob.slice(p,p+1048576).arrayBuffer());for(const b of bytes)crc=(crc>>>8)^table[(crc^b)&255]}crc=(crc^0xffffffff)>>>0;const n=enc.encode(name);const [h,v]=header(30,0x04034b50);v.setUint16(4,20,true);v.setUint16(6,0x800,true);v.setUint32(14,crc,true);v.setUint32(18,blob.size,true);v.setUint32(22,blob.size,true);v.setUint16(26,n.length,true);const [c,d]=header(46,0x02014b50);d.setUint16(4,20,true);d.setUint16(6,20,true);d.setUint16(8,0x800,true);d.setUint32(16,crc,true);d.setUint32(20,blob.size,true);d.setUint32(24,blob.size,true);d.setUint16(28,n.length,true);d.setUint32(42,offset,true);parts.push(h,n,blob);central.push(c,n);offset+=h.length+n.length+blob.size}
 const rows=[];let i=0;for(const e of items){let name=exportName(e),base=name,k=2;while(names.has(name))name=base.replace(/\.([^.]+)$/,' ('+k+++').$1');names.add(name);await add('Songs/'+name,await entryBlob(e));rows.push({...e.track,id:e.id,file:'Songs/'+name,size:e.size});status(`Preparing backup ${++i} / ${items.length}`)}await add('relay-library.json',new Blob([JSON.stringify({format:'relay-export-1',tracks:rows},null,2)],{type:'application/json'}));const length=central.reduce((n,b)=>n+b.length,0),[end,v]=header(22,0x06054b50);v.setUint16(8,rows.length+1,true);v.setUint16(10,rows.length+1,true);v.setUint32(12,length,true);v.setUint32(16,offset,true);const url=URL.createObjectURL(new Blob([...parts,...central,end],{type:'application/zip'})),a=document.createElement('a');a.href=url;a.download='Relay-music-backup.zip';document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),60000);toast('Music and metadata exported. Keep this ZIP in Files or Downloads.')}
$('exportAll').onclick=async()=>{if(!cached.length){toast('No saved audio to export');return}if(!window.showDirectoryPicker){if(standaloneWeb){try{await exportWebZip()}catch(e){toast('Export failed: '+e.message)}}else await exportTransfer('folder');return}try{const folder=await window.showDirectoryPicker({mode:'readwrite'});const entries=[...cached];let count=0;for(const entry of entries){let name=exportName(entry),i=1;while(true){try{await folder.getFileHandle(name);name=exportName(entry).replace(/\.([^.]+)$/,' ('+(i++)+').$1');}catch(e){if(e.name==='NotFoundError')break;throw e;}}const handle=await folder.getFileHandle(name,{create:true});const writer=await handle.createWritable();try{await writer.write(await entryBlob(entry));await writer.close();}catch(e){await writer.abort().catch(()=>{});throw e;}count++;status(`Exporting audio: ${count} / ${entries.length}`);}toast(`Exported ${count} saved tracks. Transfer the folder to your phone.`);}catch(e){if(e.name!=='AbortError')toast('Export failed: '+e.message);}};
function showTransfer(msg,percent){$('transferStatus').textContent=msg;const b=$('transferBar');if(Number.isFinite(percent))b.value=Math.max(0,Math.min(100,percent));else b.removeAttribute('value')}
async function uploadShare(entry){const blob=await entryBlob(entry);const {id,title,artist}=entry.track;const data=new TextEncoder().encode(JSON.stringify({id,title,artist}));const encoded=btoa(String.fromCharCode(...data));return new Promise((resolve,reject)=>{const x=new XMLHttpRequest(),started=performance.now();x.open('POST','/api/audio-share');x.setRequestHeader('Content-Type','application/octet-stream');x.setRequestHeader('X-Relay-Track',encoded);x.upload.onprogress=e=>{const speed=e.loaded/Math.max(.001,(performance.now()-started)/1000);showTransfer(`Preparing ${title} · ${mb(e.loaded)} / ${mb(entry.size)} · ${mb(speed)}/s`,100*e.loaded/entry.size)};x.onerror=()=>reject(Error('Transfer connection failed'));x.onload=()=>{try{const j=JSON.parse(x.responseText);if(x.status<200||x.status>=300)throw Error(j.error||'Share failed');resolve(j.track)}catch(e){reject(e)}};x.send(blob)})}
let sharing=false,shareTimer=0;
function scheduleShare(){clearTimeout(shareTimer);shareTimer=setTimeout(autoShareLibrary,1500)}
async function autoShareLibrary(){if(!prefs.autoShare||sharing||!deviceInfo?.host||!deviceInfo?.enabled||!deviceInfo?.count||!cached.length)return;sharing=true;try{const j=await apiDevice('/api/audio-shares');const shared=new Map((j.tracks||[]).map(t=>[t.id,t]));let sent=0,failed=0;for(const entry of [...cached]){if(!prefs.autoShare)break;const old=shared.get(entry.id);if(old&&old.size===entry.size&&old.expires>Date.now()/1000+3600)continue;try{await uploadShare(entry);sent++}catch(e){failed++;console.warn(e)}}$('remoteStatus').textContent=failed?`Automatic sharing: ${sent} prepared, ${failed} failed. Check share storage.`:'Your saved library is ready for paired devices.'}catch(e){$('remoteStatus').textContent='Automatic sharing unavailable: '+e.message}finally{sharing=false}}
$('autoShare').checked=!!prefs.autoShare;$('autoShare').onchange=async()=>{const enabled=$('autoShare').checked;if(enabled&&!await confirmRelay('Automatically share your saved audio with your paired devices? Enable only for music you have permission to copy. Relay creates temporary server copies, up to 2 GB.')){$('autoShare').checked=false;return}prefs.autoShare=enabled;persist();if(enabled)scheduleShare();else $('remoteStatus').textContent='Automatic sharing is off. Existing copies expire or can be cleared.'};
setInterval(autoShareLibrary,10*60*1000);

async function shareCached(id){const entry=getCached(id);if(!entry||sharing)return;if(!await confirmRelay('Share this cached audio with your paired devices for 24 hours? Only share audio you have permission to copy.'))return;sharing=true;try{toast('Preparing audio share…');await uploadShare(entry);toast('Shared for 24 hours. Open Sync audio on your phone.')}catch(e){toast('Share failed: '+e.message)}finally{sharing=false}}
$('shareAll').onclick=async()=>{if(sharing||!cached.length){toast(sharing?'Already sharing audio':'No saved tracks to share');return}if(!await confirmRelay('Share all cached audio with paired devices for 24 hours? Only share files you have permission to copy. The share folder is limited to 2 GB.'))return;sharing=true;let count=0,failed=0;try{for(const entry of [...cached]){toast(`Preparing audio ${count+failed+1} of ${cached.length}…`);try{await uploadShare(entry);count++}catch(e){failed++;console.warn(e)}}showTransfer(`Shared ${count} tracks · ${failed} failed. On your phone, Wi-Fi → Sync audio now.`,100);toast(`Shared ${count} tracks · ${failed} failed. On your phone, Wi-Fi → Sync audio now.`)}finally{sharing=false}};
let phoneInventory=new Map();
function metadataFor(entry){const t=entry.track,l=library[entry.id]||{};return {id:entry.id,title:t.title,artist:t.artist,album:t.album,date:t.date,folder:t.folder||'',playlists:t.playlists||[],...(typeof l.favorite==='boolean'?{favorite:l.favorite,favoriteClock:syncClocks[entry.id]?.favorite||l.favoriteClock||0}:{})}}
async function digestBlob(blob){const hash=await crypto.subtle.digest('SHA-256',await blob.arrayBuffer());return Array.from(new Uint8Array(hash),x=>x.toString(16).padStart(2,'0')).join('')}
$('loadPhoneInventory').onclick=()=>$('phoneInventoryFile').click();
$('clearPhoneInventory').onclick=()=>{phoneInventory.clear();$('phoneInventoryStatus').textContent='No phone inventory selected.'};
async function usePhoneInventory(d,automatic=false,mergeMetadata=true){if(d.format!=='relay-inventory-1'||!Array.isArray(d.tracks)||d.tracks.length>500)throw Error('Not a Relay inventory');const next=new Map();for(const t of d.tracks){if(!t||typeof t.id!=='string'||!t.id||t.id.length>2048||!Number.isSafeInteger(t.size)||t.size<=0||!(/^[a-f0-9]{64}$/).test(t.sha256)||next.has(t.id))throw Error('Invalid inventory row');next.set(t.id,t)}if(!automatic&&!await confirmRelay(`Use this inventory of ${next.size} tracks? Merge playlist memberships and newer favorites into your existing desktop library?`))return false;if(mergeMetadata)for(const entry of [...cached]){const remote=next.get(entry.id);if(!remote)continue;const t={...entry.track};const valid=Array.isArray(remote.playlists)?remote.playlists.filter(x=>typeof x==='string'&&x.length<=120).slice(0,100):[];t.playlists=[...new Set([...(t.playlists||[]),...valid])];if(!t.folder&&typeof remote.folder==='string')t.folder=remote.folder.slice(0,500);await updateStore({put:{...entry,track:t}});remember(t);const old=syncClocks[entry.id]?.favorite||library[entry.id]?.favoriteClock||0;if(typeof remote.favorite==='boolean'&&Number.isSafeInteger(remote.favoriteClock)&&remote.favoriteClock>old&&remote.favoriteClock<=Date.now()+300000){remember(t,{favorite:remote.favorite,favoriteClock:remote.favoriteClock});(syncClocks[entry.id]||={}).favorite=remote.favoriteClock;saveClocks()}}phoneInventory=next;$('phoneInventoryStatus').textContent=`Phone inventory loaded · ${next.size} tracks. Only missing audio will be sent.`;updateGroups();toast('Phone inventory loaded');return true}
$('phoneInventoryFile').onchange=async e=>{const f=e.target.files[0];e.target.value='';if(!f)return;try{if(f.size>2000000)throw Error('Inventory too large');await usePhoneInventory(JSON.parse(await f.text()))}catch(err){toast('Inventory: '+err.message)}};
async function exportTransfer(mode){if(sharing||!cached.length){toast(sharing?'Another transfer is in progress':'No saved tracks');return}const message=mode==='usb'?'Connect your phone via USB, unlock it and select File transfer. Relay will look for Music / Relay Inbox automatically.':mode==='bluetooth'?'Pair the phone in Windows Bluetooth settings. Relay will open the system send wizard.':'Prepare copies of saved audio.';if(!await confirmRelay(message+'\nOnly transfer audio you have permission to copy.'))return;sharing=true;let keys=[],skipped=0;try{if(mode==='usb'){showTransfer('Looking for connected phone inventory…');let fresh=null;try{fresh=(await apiDevice('/api/usb-inventory',{})).inventory}catch{}if(fresh){phoneInventory.clear();await usePhoneInventory(fresh)}else if(phoneInventory.size&&!await confirmRelay('Could not read the connected phone inventory. Use the manually selected inventory for this phone?'))phoneInventory.clear()}const entries=[...cached];if(entries.length>500)throw Error('Transfer supports up to 500 tracks at once');for(const entry of entries){const old=phoneInventory.get(entry.id);if(mode!=='folder'&&old&&old.size===entry.size&&old.sha256===(entry.sha256||await digestBlob(await entryBlob(entry)))){skipped++;continue}const r=await uploadShare(entry);keys.push(r.key)}const metadata=mode==='folder'?[]:entries.map(metadataFor);const r=await apiDevice('/api/transfer-export',{mode,keys,metadata});showTransfer(`${r.count} audio tracks prepared · ${skipped} already on phone. ${mode==='usb'?'Windows copy requested; keep Relay open on the phone.':mode==='bluetooth'?'Select the prepared ZIP in the Windows wizard; open it with Relay on the phone.':'Folder opened.'}`,100);toast('Bundle ready · complete the operating-system transfer.')}catch(e){showTransfer('Transfer preparation failed: '+e.message,0);toast(e.message)}finally{sharing=false}}
// One remembered nearby target; always read a fresh inventory before sending.
let nearbyPrefs={mode:'usb',address:'',name:'',deviceId:''};try{nearbyPrefs={...nearbyPrefs,...JSON.parse(localStorage.getItem('relay-nearby-v1')||'{}')}}catch{}
function nearbyStatus(){const mode=nearbyPrefs.mode==='bluetooth'?'Bluetooth':'USB';$('nearbyPhoneStatus').textContent=nearbyPrefs.name?`${nearbyPrefs.name} · ${mode} · remembered`:`${mode} · first sync remembers your phone`;$('nearbyMode').value=nearbyPrefs.mode;$('nearbyBluetoothSetup').hidden=nearbyPrefs.mode!=='bluetooth';$('nearbyUsbSetup').hidden=nearbyPrefs.mode!=='usb';}
function saveNearby(){localStorage.setItem('relay-nearby-v1',JSON.stringify(nearbyPrefs));nearbyStatus()}
async function refreshNearbyPhones(){try{const j=await apiDevice('/api/nearby-devices',{});const select=$('nearbyPhone');select.replaceChildren();for(const d of j.bluetooth||[]){const o=document.createElement('option');o.value=d.address;o.textContent=d.name+' · '+d.address;select.append(o)}if(!select.options.length){const o=document.createElement('option');o.textContent='No paired Bluetooth devices';o.value='';select.append(o)}if([...select.options].some(x=>x.value===nearbyPrefs.address))select.value=nearbyPrefs.address}catch(e){toast(e.message)}}
$('nearbyMode').onchange=()=>{const bt=$('nearbyMode').value==='bluetooth';$('nearbyBluetoothSetup').hidden=!bt;$('nearbyUsbSetup').hidden=bt;if(bt)refreshNearbyPhones()};
$('nearbyRefresh').onclick=refreshNearbyPhones;
$('nearbySetup').ontoggle=()=>{if($('nearbySetup').open&&$('nearbyMode').value==='bluetooth')refreshNearbyPhones()};
$('nearbySave').onclick=()=>{const mode=$('nearbyMode').value,address=mode==='bluetooth'?$('nearbyPhone').value:'';if(mode==='bluetooth'&&!address){toast('Pair your phone in Windows Bluetooth settings first');return}nearbyPrefs={mode,address,name:mode==='bluetooth'?$('nearbyPhone').selectedOptions[0].textContent.split(' · ')[0]:'',deviceId:''};saveNearby();$('nearbySetup').open=false;toast('Connection remembered')};
nearbyStatus();
async function syncBluetoothLegacy(selection=null){if(sharing||!cached.length){toast(sharing?'Another transfer is running':'No saved tracks to sync');return}const target={...nearbyPrefs};sharing=true;$('nearbySync').disabled=true;phoneInventory.clear();try{showTransfer('Connecting to your phone…');const fresh=(await apiDevice('/api/nearby-inventory',{mode:target.mode,address:target.address})).inventory;if(!fresh)throw Error('USB phone not ready. Unlock it, select File transfer and set up Music / Relay Inbox in Android Relay.');if(typeof fresh.deviceId!=='string'||!fresh.deviceId)throw Error('Update your Android app to 5.8.2 first.');if(target.deviceId&&target.deviceId!==fresh.deviceId)throw Error('Different phone detected. Use Set up / change phone to explicitly select it.');if(!await usePhoneInventory(fresh,true))throw Error('Invalid phone inventory');if(!target.deviceId){nearbyPrefs={...target,deviceId:fresh.deviceId,name:fresh.name||target.name||'My phone'};saveNearby()}const entries=Array.isArray(selection)?cached.filter(e=>selection.includes(e.id)):[...cached];if(entries.length>500)throw Error('Sync supports up to 500 tracks at once');let keys=[],skipped=0;for(const entry of entries){const old=phoneInventory.get(entry.id);if(old&&old.size===entry.size&&old.sha256===(entry.sha256||await digestBlob(await entryBlob(entry)))){skipped++;continue}showTransfer(`Preparing ${keys.length+1} new tracks · ${skipped} already on phone…`);keys.push((await uploadShare(entry)).key)}showTransfer(`Sending ${keys.length} new tracks and library details via ${target.mode==='usb'?'USB':'Bluetooth'}…`);const r=await apiDevice('/api/nearby-send',{mode:target.mode,address:target.address,target:fresh.usbTarget,keys,metadata:entries.map(metadataFor)});if(r.received===true){showTransfer(`Synced · ${r.count} new tracks · ${skipped} already on phone.`,100);toast('Phone verified the transfer');return}if(!r.requested||!r.bundle)throw Error('USB copy was not started');showTransfer('USB copy requested. Waiting for the phone to verify…');const until=Date.now()+120000;while(Date.now()<until){await new Promise(resolve=>setTimeout(resolve,5000));let receipt;try{receipt=(await apiDevice('/api/nearby-inventory',{mode:'usb'})).inventory}catch{}if(receipt?.deviceId===fresh.deviceId&&receipt.lastReceived===r.bundle){showTransfer(`Synced · ${keys.length} audio files sent · ${skipped} already on phone.`,100);toast('Phone verified the transfer');return}}showTransfer('Windows copy requested; phone has not yet confirmed import. Keep Relay open on your phone.');toast('Waiting for phone confirmation')}catch(e){showTransfer('Sync failed: '+e.message,0);toast(e.message)}finally{sharing=false;phoneInventory.clear();$('nearbySync').disabled=false}}
async function waitUsb(deviceId, predicate, timeout=600000){const until=Date.now()+timeout;while(Date.now()<until){let receipt;try{receipt=(await apiDevice('/api/nearby-inventory',{mode:'usb'})).inventory}catch{}if(receipt?.deviceId===deviceId&&predicate(receipt))return receipt;await new Promise(resolve=>setTimeout(resolve,4000))}throw Error('Phone has not confirmed transfer. Keep both apps open, unlock phone and retry sync.')}
function chooseTransferTracks(send,receive){return new Promise(resolve=>{const dialog=$('transferChoice'),list=$('transferChoiceList');list.replaceChildren();const items=[];for(const [prefix,label,rows] of [['pc','Computer → Phone',send],['phone','Phone → Computer',receive]]){const h=document.createElement('h3');h.textContent=label;list.append(h);if(!rows.length){const p=document.createElement('p');p.textContent='No missing songs';list.append(p);}for(const entry of rows){const l=document.createElement('label'),c=document.createElement('input'),span=document.createElement('span');c.type='checkbox';c.value=prefix+':'+entry.id;span.textContent=entry.track?.title||entry.title||entry.id;l.className='transfer-choice-row';l.append(c,span);list.append(l);items.push(c);}}let done=false;const finish=v=>{if(done)return;done=true;dialog.removeEventListener('cancel',cancel);dialog.removeEventListener('close',closed);if(dialog.open)dialog.close();resolve(v)};const cancel=e=>{e.preventDefault();finish(null)},closed=()=>finish(null);$('transferChoiceAll').onclick=()=>items.forEach(c=>c.checked=true);$('transferChoiceNone').onclick=()=>items.forEach(c=>c.checked=false);$('transferChoiceCancel').onclick=()=>finish(null);$('transferChoiceSend').onclick=()=>finish(new Set(items.filter(c=>c.checked).map(c=>c.value)));dialog.addEventListener('cancel',cancel);dialog.addEventListener('close',closed);dialog.showModal();});}
async function syncNearby(selection=null){if(nearbyPrefs.mode==='bluetooth')return syncBluetoothLegacy(Array.isArray(selection)?selection:null);if(sharing){toast('Another transfer is running');return}sharing=true;$('nearbySync').disabled=true;phoneInventory.clear();try{
  showTransfer('Connecting via USB…');const fresh=(await apiDevice('/api/nearby-inventory',{mode:'usb'})).inventory;if(!fresh?.usbTwoWay||!fresh.deviceId)throw Error('Open Relay 5.10.11+ on your unlocked phone, select USB File transfer, and grant Music folder access once.');
  if(nearbyPrefs.deviceId&&nearbyPrefs.deviceId!==fresh.deviceId)throw Error('Different phone or edition detected. Change the remembered phone first.');
  if(!nativeStore||webFiles)throw Error('Two-way USB requires the desktop file library. Restart Relay.');
  await usePhoneInventory(fresh,true,!selection);if(!nearbyPrefs.deviceId){nearbyPrefs={...nearbyPrefs,deviceId:fresh.deviceId,name:fresh.name||'My phone'};saveNearby()}
  let entries=[...cached];if(entries.length>500||fresh.tracks.length>=500)throw Error('USB sync currently supports libraries below 500 tracks. Existing files kept.');
  const localIds=new Set(entries.map(e=>e.id));if(!selection&&new Set([...localIds,...fresh.tracks.map(t=>t.id)]).size>=500)throw Error('Combined library exceeds current USB sync limit; existing files kept.');let missing=fresh.tracks.filter(t=>!localIds.has(t.id));let send=entries.filter(e=>!phoneInventory.has(e.id));if(Array.isArray(selection)){entries=entries.filter(e=>selection.includes(e.id));send=send.filter(e=>selection.includes(e.id));missing=[];}else if(selection==='choose'){const picked=await chooseTransferTracks(send,missing);if(!picked){showTransfer('Transfer canceled',0);return;}send=send.filter(e=>picked.has('pc:'+e.id));missing=missing.filter(e=>picked.has('phone:'+e.id));entries=send;}if(localIds.size+missing.length>=500||fresh.tracks.length+send.length>=500)throw Error('Selected transfer exceeds the current 499-track library limit.');let received=0;
  if(missing.length){const ids=missing.map(t=>t.id);if(missing.reduce((n,t)=>n+t.size,0)>prefs.mb*MB-cached.reduce((n,e)=>n+e.size,0))throw Error('Increase desktop storage limit before syncing; no songs removed.');
    showTransfer(`Preparing ${ids.length} phone tracks…`);const args={target:fresh.usbTarget,deviceId:fresh.deviceId,ids};const {token}=await apiDevice('/api/usb-return-request',args);await waitUsb(fresh.deviceId,r=>r.lastExport==='Relay-return-'+token+'.zip'&&r.exportBytes>0);
    showTransfer(`Receiving ${ids.length} tracks from phone…`);await serialize(async()=>{const budget=Math.max(0,Math.floor(prefs.mb*MB-cached.reduce((n,e)=>n+e.size,0)));const r=await apiDevice('/api/usb-return-import',{...args,token,budget});const known=new Set(cached.map(e=>e.id));for(const t of r.tracks||[]){if(!known.has(t.id)){cached.push(t);known.add(t.id);remember(t.track);received++}}refresh()});
  }
  if(send.length||entries.length){let keys=[];for(const e of send){showTransfer(`Preparing ${keys.length+1} / ${send.length} desktop tracks…`);keys.push((await uploadShare(e)).key)}const r=await apiDevice('/api/nearby-send',{mode:'usb',target:fresh.usbTarget,deviceId:fresh.deviceId,keys,metadata:entries.map(metadataFor)});if(!r.requested||!r.bundle)throw Error('USB copy not started');showTransfer('Waiting for phone to verify saved tracks…');await waitUsb(fresh.deviceId,x=>x.lastReceived===r.bundle&&send.every(e=>x.tracks.some(t=>t.id===e.id)));}
  showTransfer(`Synced · ${received} added to PC · ${send.length} added to phone.`,100);toast('USB sync complete · existing songs kept');
}catch(e){showTransfer('Sync incomplete: '+e.message,0);toast(e.message)}finally{sharing=false;phoneInventory.clear();$('nearbySync').disabled=false}}
$('nearbySync').onclick=()=>syncNearby();$('nearbyChoose').onclick=()=>{if(nearbyPrefs.mode==='bluetooth'){toast('Select songs in the offline library for Bluetooth transfers.');return;}syncNearby('choose')};$('transferSelected').onclick=()=>{const ids=[...selectedSongs.keys()];if(ids.length)syncNearby(ids)};$('pcShareSelected').onclick=()=>{const ids=[...selectedSongs.keys()];if(ids.length)preparePcShares(ids)};
$('usbTransfer').onclick=()=>exportTransfer('usb');$('btTransfer').onclick=()=>exportTransfer('bluetooth');$('folderTransfer').onclick=()=>exportTransfer('folder');
// Actual network transfer status; no polling while the Devices panel is closed.
let lastNetworkStatus='';
setInterval(async()=>{if(sharing||!$('devicesDialog').open||!deviceInfo?.host)return;try{const t=await apiDevice('/api/transfer-status');if(t.id){const stamp=t.id+':'+t.sent+':'+t.stage;if(stamp===lastNetworkStatus)return;lastNetworkStatus=stamp;showTransfer(`${t.title} · ${mb(t.sent)} / ${mb(t.total)} · ${t.stage==='sent'?'Sent (phone still validates)':t.stage==='interrupted'?'Interrupted':mb(t.speed)+'/s'+(t.eta==null?'':' · '+fmt(t.eta)+' left')}`,100*t.sent/t.total)}}catch{}},1000);
$('clearShares').onclick=async()=>{if(!await confirmRelay('Remove temporary shared copies? Music already saved on devices stays there.'))return;try{await apiDevice('/api/audio-shares/clear',{});toast('Shared copies removed')}catch(e){toast(e.message)}};
// Metadata-only synchronization; device audio is never transferred by the sync API.
function syncRows(){const rows=[];for(const [id,e] of Object.entries(library)){if(!e.track?.youtubeId)continue;const c=syncClocks[id]||(syncClocks[id]={});for(const f of ['favorite','played','position'])if(Object.hasOwn(e,f)&&!c[f])c[f]=Math.max(1,Number(e.played)||1);const {audioInfo,...track}=e.track;rows.push({track,clock:{...c},favorite:e.favorite,played:e.played,position:e.position})}saveClocks();return rows.sort((a,b)=>Math.max(0,...Object.values(b.clock))-Math.max(0,...Object.values(a.clock))).slice(0,500)}
function applySync(rows){let changed=false;for(const row of rows||[]){const id=row.track?.id;if(!id||!row.track?.youtubeId)continue;const local=library[id]||{},c=syncClocks[id]||(syncClocks[id]={});const entry={...local,track:{...row.track,...(local.track?.audioInfo?{audioInfo:local.track.audioInfo}:{})}};let touched=false;for(const f of ['favorite','played','position']){if((row.clock?.[f]||0)>(c[f]||0)||(!Object.hasOwn(local,f)&&row.clock?.[f])){entry[f]=row[f];c[f]=row.clock[f];touched=true}}if(touched){library[id]=entry;changed=true}}if(changed){saveClocks();saveLibrary();render();updatePlayer()}}
async function apiDevice(path,data){const r=await fetch(path,{cache:'no-store',...(data===undefined?{}:{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data)})});let j;try{j=await r.json()}catch{throw Error('Relay server unavailable')};if(!r.ok){const e=Error(j.error||'Device request failed');e.status=r.status;throw e}return j}
function displayDevice(info){deviceInfo=info;render();$('deviceHost').hidden=!info.host;$('deviceGuest').hidden=info.host||info.paired;$('deviceSync').disabled=!info.paired;$('deviceDisable').disabled=!info.enabled;$('deviceRevoke').disabled=!info.count;$('deviceSyncStatus').textContent=info.host?`${info.enabled?'Device access enabled':'Device access off'} · ${info.count} paired device${info.count===1?'':'s'}`:info.paired?'Paired with your Relay computer':'Pair this device to search, download and sync';if(!info.host&&!info.paired&&!$('devicesDialog').open)$('devicesDialog').showModal()}
async function refreshDevices(){try{const j=await apiDevice('/api/devices');displayDevice(j);if(j.host&&j.enabled&&j.count){const c=await apiDevice('/api/connection');const hasVPN=(c.addresses||[]).some(a=>{const x=new URL(a).hostname.split('.').map(Number);return x[0]===100&&x[1]>=64&&x[1]<=127});$('remoteStatus').textContent=((c.addresses||[]).some(a=>a.includes('.relay.invalid:'))?'Relay Connect ready.':hasVPN?'VPN address detected.':'Enable Relay Connect for internet access.')+' '+c.shares+' shared tracks.';if(prefs.autoShare)scheduleShare()}return j}catch{$('deviceSyncStatus').textContent='Cannot reach your Relay computer. Cached music remains on this device.';return null}}
async function syncLibrary(force=false){if(syncBusy||!navigator.onLine||(!force&&(!deviceInfo?.paired||(deviceInfo.host&&!deviceInfo.count))))return;syncBusy=true;const pushing=syncDirty||force;try{const payload=pushing?{rows:syncRows()}:undefined;if(pushing)syncDirty=false;const j=await apiDevice('/api/sync',payload);applySync(j.rows);if(deviceInfo?.paired)$('deviceSyncStatus').textContent=(deviceInfo.host?`${deviceInfo.count} paired · `:'Paired · ')+`Synced ${new Date().toLocaleTimeString([], {hour:'2-digit',minute:'2-digit'})}`;return true}catch(e){if(pushing)syncDirty=true;if(e.status===401){await refreshDevices()}else $('deviceSyncStatus').textContent='Sync unavailable · local library retained';return false}finally{syncBusy=false}}
function showInvite(info){displayDevice(info);const box=$('deviceLinkList');box.replaceChildren();if(!info.links?.length&&!info.internetLink){box.textContent='No private network address found. USB and Bluetooth still work.';}let links=info.autoLink&&info.autoLink.includes("&alt=")?[info.autoLink,...info.links]:info.links||[];let qrs=links.length>(info.links||[]).length?[info.autoQR,...info.qr]:info.qr||[];if(info.internetLink){links=[info.internetLink,...links];qrs=[info.internetQR,...qrs]}for(const [i,url] of links.entries()){const row=document.createElement('div');row.className='qr-pair';const img=new Image();img.alt='Scan to securely connect to '+new URL(url).hostname;img.src='data:image/svg+xml;base64,'+qrs[i];const caption=document.createElement('small');const host=new URL(url).hostname;const oct=host.split(".").map(Number);caption.textContent=url.includes(".relay.invalid:")?"Internet · Relay Connect (Android 5.7+)":url.includes("&alt=")?"Automatic route selection · Android 5.6.1+":(oct[0]===100&&oct[1]>=64&&oct[1]<=127?"Remote VPN · ":"Local network · ")+host;const detail=document.createElement('details');const summary=document.createElement('summary');summary.textContent='Manual connection (fallback)';const input=document.createElement('input');input.value=url;input.readOnly=true;input.onclick=()=>input.select();const copy=button('Copy pairing link','Copy',async()=>{try{await navigator.clipboard.writeText(url);toast('Secure link copied')}catch{input.select()}});detail.append(summary,input,copy);row.append(img,caption,detail);box.append(row)}$('deviceLinks').hidden=false}
$('devicesOpen').onclick=()=>{if(!$('devicesDialog').open)$('devicesDialog').showModal();refreshDevices()};$('devicesClose').onclick=()=>$('devicesDialog').close();$('deviceInvite').onclick=async()=>{try{showInvite(await apiDevice('/api/devices/invite',{}));syncLibrary(true)}catch(e){toast(e.message)}};$('deviceDisable').onclick=async()=>{try{displayDevice(await apiDevice('/api/devices/disable',{}));$('deviceLinks').hidden=true;toast('Device access disabled')}catch(e){toast(e.message)}};$('deviceRevoke').onclick=async()=>{if(!await confirmRelay('Unpair every other device? Their existing local caches remain on those devices.'))return;try{displayDevice(await apiDevice('/api/devices/revoke',{}));$('deviceLinks').hidden=true;toast('All devices unpaired')}catch(e){toast(e.message)}};
$('devicePair').onclick=async()=>{try{await apiDevice('/api/pair',{code:$('deviceCode').value.trim(),name:$('deviceName').value.trim()});$('deviceCode').value='';await refreshDevices();await syncLibrary(true);refreshSession();toast('Device paired successfully');$('devicesDialog').close()}catch(e){toast(e.message)}};$('deviceSync').onclick=async()=>{await refreshDevices();if(await syncLibrary(true))toast('Library synced')};
async function initDevices(){const code=new URLSearchParams(location.hash.slice(1)).get('pair');if(code){$('deviceCode').value=code;history.replaceState(null,'',location.pathname+location.search)}const info=await refreshDevices();if(info?.paired)await syncLibrary(true);else if(info&&!info.host){if(!$('deviceName').value)$('deviceName').value=/Android|iPhone|iPad/i.test(navigator.userAgent)?'Phone or tablet':'Computer'}setInterval(()=>syncLibrary(),12000);window.addEventListener('online',()=>{refreshDevices();syncLibrary(true)});document.addEventListener('visibilitychange',()=>{if(!document.hidden){refreshDevices();syncLibrary(true)}else syncLibrary()})}
// Live spectrum from the same local audio element (no microphone, no synthetic beat).
var visualContext, visualGain, visualLimiter, visualAnalyser, visualFreq, visualMotionFreq, visualFrame=0, visualEnergy=0, visualMean=0, visualBeat=0, visualColor=[156,239,206], artGeneration=0;
function resumeVisualAudio(){if(!visualContext){try{const AC=window.AudioContext||window.webkitAudioContext;if(!AC)return;visualContext=new AC();visualAnalyser=visualContext.createAnalyser();visualAnalyser.fftSize=2048;visualAnalyser.smoothingTimeConstant=.06;const src=visualContext.createMediaElementSource(localAudio);src.connect(visualAnalyser);visualGain=visualContext.createGain();visualLimiter=visualContext.createDynamicsCompressor();visualLimiter.threshold.value=-1;visualLimiter.knee.value=0;visualLimiter.ratio.value=16;visualLimiter.attack.value=.003;visualLimiter.release.value=.15;visualAnalyser.connect(visualGain);setupEffects();visualGain.connect(normalGain);normalGain.connect(roomDry);roomDry.connect(visualLimiter);roomFilter.connect(room);room.connect(roomWet);roomWet.connect(visualLimiter);updateRoomRoute();seekGain=visualContext.createGain();visualLimiter.connect(seekGain);seekGain.connect(visualContext.destination);syncSpatialAudio();applyVolume();visualFreq=new Uint8Array(visualAnalyser.frequencyBinCount)}catch(e){console.warn('Spectrum unavailable',e);return}}if(visualContext.state==='suspended')visualContext.resume().catch(()=>{})}
// Keep list thumbnails lightweight; only the large player requests HD artwork.
function visualArtCandidates(t,online=true){
 const original=typeof t?.art==='string'?t.art:'';
 if(!online)return original?[original]:[];
 const raw=String(t?.youtubeId||((String(t?.id||'').startsWith('yt-'))?t.id.slice(3):''));
 let id=/^[A-Za-z0-9_-]{11}$/.test(raw)?raw:'';
 if(!id&&original){try{const u=new URL(original);if(u.protocol==='https:'&&['i.ytimg.com','img.youtube.com'].includes(u.hostname)){const m=u.pathname.match(/^\/vi(?:_webp)?\/([A-Za-z0-9_-]{11})\//);if(m)id=m[1]}}catch{}}
 if(!id)return original?[original]:[];
 return [...new Set(['maxresdefault','sddefault','hqdefault'].map(n=>'https://i.ytimg.com/vi/'+id+'/'+n+'.jpg').concat(original?[original]:[]))];
}
function loadVisualArtwork(t,gen,display){
 const sources=visualArtCandidates(t,navigator.onLine!==false);let i=0;
 function next(){if(gen!==artGeneration||i>=sources.length)return;const source=sources[i++],img=new Image();img.alt='Track artwork';img.decoding='async';img.onload=()=>{if(gen!==artGeneration)return;const high=/\/(?:maxresdefault|sddefault|hqdefault)\.jpg$/.test(source);if(high&&(img.naturalWidth<320||img.naturalHeight<180)){next();return}display(img,source)};img.onerror=next;img.src=source}
 next();
}
// The player owns colour independently of the visualizer canvas and its disposal.
let paletteEpoch=0;
let paletteCache=new Map();
try{paletteCache=new Map(JSON.parse(localStorage.getItem('relay-art-colours')||'[]').slice(-64).filter(([k,v])=>typeof k==='string'&&Array.isArray(v)&&v.length===3&&v.every(c=>Number.isInteger(c)&&c>=0&&c<=255)))}catch{}
function trackPalette(t){
 const epoch=++paletteEpoch,id=t?.id||'';
 let fallback=0;for(const ch of id)fallback=(fallback*31+ch.charCodeAt(0))>>>0;
 let hash=0;const art=String(t?.art||'');for(const ch of art.slice(0,100)+art.slice(-96))hash=Math.imul(hash^ch.charCodeAt(0),16777619);
 const key=id+'|'+hash;
 function apply(rgb,save){
    if(epoch!==paletteEpoch)return;
    if(typeof blendSong==='function')blendSong(rgb,epoch);else{visualColor=rgb;applyTheme()}
    $('visualBackdrop').style.backgroundImage='radial-gradient(ellipse at 25% 30%,rgba(var(--art-rgb),.55),transparent 70%),radial-gradient(ellipse at 80% 80%,rgba(var(--art-rgb),.25),transparent 75%)';
    if(save){if(paletteCache.size>=64)paletteCache.delete(paletteCache.keys().next().value);paletteCache.set(key,rgb);try{localStorage.setItem('relay-art-colours',JSON.stringify([...paletteCache]))}catch{}}
 }
 if(paletteCache.has(key)){apply(paletteCache.get(key));return}
 apply(id?[0,2.094,4.189].map(x=>Math.round(149+78*Math.cos(fallback%360*Math.PI/180+x))):[156,239,206]);
 const sources=[...new Set([t?.art,...visualArtCandidates(t,navigator.onLine!==false).reverse()].filter(Boolean))];
 let i=0;
 function next(){
    if(epoch!==paletteEpoch||i>=sources.length)return;
    const url=sources[i++];
    if(!navigator.onLine&&/^https?:/.test(url))return next();
    sampleSongPalette(url,epoch,apply,next);
 }
 next()
}
function sampleSongPalette(source,gen,apply,next){const palette=new Image();palette.crossOrigin='anonymous';palette.onload=()=>{if(gen!==paletteEpoch)return;try{const c=document.createElement('canvas');c.width=c.height=24;const g=c.getContext('2d',{willReadFrequently:true});g.drawImage(palette,0,0,24,24);const data=g.getImageData(0,0,24,24).data;let sum=[0,0,0],n=0;for(let i=0;i<data.length;i+=4){const lo=Math.min(data[i],data[i+1],data[i+2]),hi=Math.max(data[i],data[i+1],data[i+2]);const w=(hi-lo)/255;if(hi>45&&lo<225&&w>.12){for(let j=0;j<3;j++)sum[j]+=data[i+j]*w;n+=w}}if(n>1){apply(sum.map(v=>Math.round(v/n)),true);return}}catch{}next()};palette.onerror=next;palette.src=source}
let visualArtPending=true;
let visualArtRequest=null;
function resetArtwork(){
 visualArtRequest?.abort();visualArtRequest=null;
 const el=$('visualCover');
 el?.replaceChildren();if(el)el.textContent='♫';
}
async function embeddedVisualArt(t,gen,show){
 const entry=getCached(t.id);
 if(!entry?.blob&&!entry?.native&&!t.disk)return;
 const request=new AbortController();visualArtRequest=request;
 const deadline=setTimeout(()=>request.abort(),3500);
 try{
  let file=entry?.blob;
  if(!file){
   const path=entry?.native?nativeUrl(t.id):'/api/local-audio?id='+encodeURIComponent(t.id);
   const response=await fetch(path,{headers:{Range:'bytes=0-4194303'},signal:request.signal});
   if(response.status!==206||Number(response.headers.get('content-length'))>4194304){request.abort();return}
   file=await response.blob()
  }
  if(gen!==artGeneration||request.signal.aborted)return;
  const tags=await readTags(file,true);
  if(gen!==artGeneration||!tags.picture||request.signal.aborted)return;
  const url=URL.createObjectURL(tags.picture);
  const img=new Image();img.alt='Track artwork';img.decoding='async';
  img.onload=()=>{URL.revokeObjectURL(url);show(img)};
  img.onerror=()=>URL.revokeObjectURL(url);img.src=url
 }catch{}finally{clearTimeout(deadline);if(visualArtRequest===request)visualArtRequest=null}
}
function refreshVisualArt(t){
 const cover=$('visualCover'),gen=++artGeneration;
 visualArtPending=false;resetArtwork();
 $('visualTitle').textContent=t?.title||'Nothing playing';$('visualArtist').textContent=t?.artist||'';
 if(!t)return;
 let resolution=0;
 function show(img){
  if(gen!==artGeneration||current?.id!==t.id)return;
  const side=Math.min(img.naturalWidth,img.naturalHeight);
  if(!side||side<=resolution)return;
  if(side<180&&/\/(?:maxresdefault|sddefault|hqdefault)\.jpg$/.test(img.src||''))return;
  resolution=side;cover.replaceChildren(img)
 }
 // Resolve a usable cover independently of slower HD thumbnail requests.
 const original=t.art||getCached(t.id)?.track?.art||library[t.id]?.track?.art||'';
 const candidates=visualArtCandidates({...t,art:original},navigator.onLine!==false);
 const fallback=candidates.length>1&&original===candidates[0]
  ?candidates.at(-1):original||candidates.at(-1);
 if(fallback){
  const preview=new Image();preview.alt='Track artwork';preview.decoding='async';
  preview.onload=()=>show(preview);
  preview.onerror=()=>{if(gen===artGeneration&&!resolution)embeddedVisualArt(t,gen,show)};
  preview.src=fallback
 }else embeddedVisualArt(t,gen,show);
 if(candidates.length>1)loadVisualArtwork({...t,art:original},gen,show)
}
let haloDisplayFreq=null;let previousAbsoluteBass=0;let bassLow=null,bassHigh=null,trebleLow=null,trebleHigh=null;function resetBass(){for(const r of displayRanges)r.lo=r.hi=undefined;bandLengths.fill(0);lastSpectrumFrame=-1;haloDisplayFreq=null;haloRanges=null;bassSection=null;previousAbsoluteBass=0;resetVisualClock();bassLow=bassHigh=trebleLow=trebleHigh=null;visualMean=visualEnergy=visualBeat=0;raveBass=raveMid=raveHigh=0;raveWaves=[];raveLastHit=-10;ravePhase=0;resetHeavyMotion(heavyMotion)}function adaptiveBass(b,dt=1/60){const steps=dt*60;if(bassLow===null){bassLow=b;bassHigh=b;return 0}bassLow=b<bassLow?b:bassLow+(b-bassLow)*(1-Math.pow(.997,steps));bassHigh=b>bassHigh?b:bassHigh+(b-bassHigh)*(1-Math.pow(.9993,steps));return Math.max(0,Math.min(1,(b-bassLow)/Math.max(.075,bassHigh-bassLow)))}function adaptiveTreble(b,dt=1/60){const steps=dt*60;if(trebleLow===null){trebleLow=trebleHigh=b;return 0}trebleLow=Math.min(b,trebleLow+(b-trebleLow)*(1-Math.pow(.994,steps)));trebleHigh=Math.max(b,trebleHigh+(b-trebleHigh)*(1-Math.pow(.999,steps)));return Math.max(0,Math.min(1,(b-trebleLow)/Math.max(.05,trebleHigh-trebleLow)))}
// Relay Rave: bounded, locally generated layers. No beat animation without measured audio.
let raveMid=0,raveBass=0,raveHigh=0,ravePhase=0,raveLast=0,raveLastHit=-10,raveWaves=[],raveBackgroundAt=0,ambientPulse=0;
const raveClamp=(v)=>Math.max(0,Math.min(1,Number(v)||0));
// Sustained audio-driven motion with an additional bounded transient impulse.
function resetHeavyMotion(s){Object.assign(s,{mean:0,previous:0,warm:0,age:10,strength:0,side:1,x:0,y:0,angle:0,section:0,phase:0,hold:0,pulse:0,attackPeak:0,pulseAge:10,flux:0,waveStrength:0})}
const heavyMotion={};resetHeavyMotion(heavyMotion);
// Leaky local extrema: forget older sections in seconds, not over a whole track.
let haloRanges=null,bassSection=null;
function sectionLevel(range,v,dt,floor=.11){v=raveClamp(v);if(range.lo===undefined){range.lo=range.hi=v;}else{range.lo=Math.min(v,range.lo+(v-range.lo)*(1-Math.exp(-dt/1.6)));range.hi=Math.max(v,range.hi+(v-range.hi)*(1-Math.exp(-dt/2.4)));}return raveClamp((v-range.lo)/Math.max(floor,range.hi-range.lo));}
function sectionSpectrum(range,v,dt){const rel=sectionLevel(range,v,dt,.12);return v<.035?0:raveClamp(.38*v+.62*rel*Math.min(1,v/.18));}

// Physical FFT amplitude, not adaptive/display-normalized loudness.
function motionPeak(db,sr,fft,low,high){const step=sr/fft;let peak=0;for(let i=Math.max(1,Math.ceil(low/step));i<=Math.min(db.length-1,Math.floor(high/step));i++)peak=Math.max(peak,Math.pow(10,db[i]/20)/.21);return peak}
function bassDrive(raw,relative,other){
 const g=raveClamp((raw-.12)/.22),focus=.58+.42*raveClamp((raw-.21*other)/.15),r=raveClamp((relative-.16)/.84);
 return raveClamp(g*g*(3-2*g)*focus*(.65*r*r+.35*raveClamp(raw)));
}
function heavyMotionStep(s,raw,relative,dt,enabled,other=0){
 if(!enabled){resetHeavyMotion(s);return s}
 dt=Math.max(.001,Math.min(.07,dt));raw=Math.max(0,raw);s.age+=dt;s.pulseAge+=dt;
 if(s.warm===0){s.mean=s.previous=raw}
 const onset=raw-s.previous; s.flux=Math.max(Math.max(0,onset),s.flux*Math.exp(-dt*18)); const dominant=raw>=Math.max(.18,other*.80),strong=dominant&&(raw>=.26||(raw>=.21&&relative>=.86));
 if(strong||raw>=.36)s.hold=.48;else s.hold=Math.max(0,s.hold-dt);
 const target=s.hold>0?raveClamp(Math.max(.55,(raw-.12)/.32)):0;
 s.section+=(target-s.section)*(1-Math.exp(-dt*(target>s.section?15:target>0?4:12)));
 if(s.section<.002)s.section=0;
 // Beat accents follow measured bass attacks, not a free-running oscillator.
 const accent=raw>=.24&&(raw>=.34||relative>=.72)&&raw>=s.mean*1.075&&s.flux>=Math.max(.035,s.mean*.11);
 // Re-arm on a trough or a distinct second step, never on plateau ripple.
 if(raw<s.attackPeak*.82)s.attackPeak=0;
 const fresh=!s.attackPeak||raw>=s.attackPeak*1.24;
 if(s.warm>=.10&&s.pulseAge>=.115&&accent&&fresh&&onset>.006){
  s.attackPeak=raw;
  s.pulseAge=0;s.waveStrength=.65+.35*raveClamp((raw-.24)/.36);s.flux=0;
 }
 if(s.attackPeak)s.attackPeak=Math.max(raw,s.attackPeak);
 // Hold the attack through a slow frame, then get clear of the next kick.
 s.pulse=s.waveStrength*Math.exp(-Math.max(0,s.pulseAge-.045)*19);
 if(s.pulse<.002)s.pulse=0;
 if(strong&&raw>=.68&&s.warm>=.20&&s.age>=.36&&onset>=Math.max(.16,s.mean*.38)){
  s.age=0;s.strength=.55+.45*raveClamp((raw-.21)/.35);s.side=-s.side;
 }
 s.warm+=dt;s.mean+=(raw-s.mean)*(1-Math.exp(-dt*3));s.previous=raw;
 s.phase=Math.min(1,s.pulseAge/.38);
 const e=s.age<.24&&s.section>.08?s.strength*Math.exp(-s.age*16):0;
 s.x=e?s.side*e*2.05:0;
 s.y=e?-e*.85:0;
 s.angle=e?s.side*e*2.5:0;
 return s;
}

function raveColor(rgb,angle=0,alpha=1){const [r,g,b]=rgb.map(v=>v/255),max=Math.max(r,g,b),min=Math.min(r,g,b),delta=max-min;let hue=0;if(delta)hue=max===r?((g-b)/delta)%6:max===g?(b-r)/delta+2:(r-g)/delta+4;return `hsla(${(hue*60+angle+720)%360},${Math.max(55,Math.min(90,delta*95+50))}%,${55+max*15}%,${raveClamp(alpha)})`}
function raveBand(freq,sampleRate,fftSize,low,high){const bin=sampleRate/fftSize,start=Math.max(1,Math.ceil(low/bin)),end=Math.min(freq.length-1,Math.max(start,Math.floor(high/bin)));let sum=0;for(let i=start;i<=end;i++)sum+=freq[i]/255;return sum/Math.max(1,end-start+1)}
function raveMotionDisabled(){return !!prefs.reduceMotion||!!window.matchMedia?.('(prefers-reduced-motion: reduce)').matches}
const spectrumNames={rave:'Liquid Halo',classic:'Classic Lines',speaker:'Speaker',mirror:'Mirror EQ',orbit:'Orbit'};
function currentStyle(){const id=prefs.raveMode==='calm'?'classic':prefs.raveMode;return Object.hasOwn(spectrumNames,id)?id:'rave'}
function raveReduced(){return currentStyle()!=='rave'||raveMotionDisabled()}
function raveCircle(g,x,y,r,color,width=1){g.strokeStyle=color;g.lineWidth=width;g.beginPath();g.arc(x,y,Math.max(0,r),0,Math.PI*2);g.stroke()}
// The animated shape is unchanged. Keep a fixed number of gradient objects per canvas.
const raveGradientCache=new WeakMap();
function raveCachedGradient(g,slot,key,make){let cache=raveGradientCache.get(g);if(!cache){cache=new Map();raveGradientCache.set(g,cache)}let entry=cache.get(slot);if(!entry||entry.key!==key){entry={key,value:make()};cache.set(slot,entry)}return entry.value}
function raveGlow(g,x,y,r,rgb,shift,alpha){const key=[x,y,r,...rgb,shift].join(','),grad=raveCachedGradient(g,'radial:'+shift,key,()=>{const v=g.createRadialGradient(x,y,0,x,y,Math.max(1,r));v.addColorStop(0,raveColor(rgb,shift,1));v.addColorStop(.35,raveColor(rgb,shift,.40));v.addColorStop(1,raveColor(rgb,shift,0));return v});const previous=g.globalAlpha;g.globalAlpha=raveClamp(alpha);g.fillStyle=grad;g.fillRect(x-r,y-r,r*2,r*2);g.globalAlpha=typeof previous==='number'?previous:1}
// Prefer a CPU-backed 2D canvas for complex dynamic paths. Chromium may still composite the finished bitmap on the GPU.
// The browser chooses the actual backend; do not disable GPU acceleration for the rest of the app.
function savedRaveBackend(){try{const v=localStorage.getItem('relay-render-backend');if(['hybrid','software','browser'].includes(v))return v}catch{}return 'hybrid'}
let relayRenderMode=savedRaveBackend(),relayRenderIsolation='all';
const raveCanvasContexts=new WeakMap();
function raveContext(c){let g=raveCanvasContexts.get(c);if(!g){g=c.getContext?.('2d',{willReadFrequently:relayRenderMode!=='browser'});if(g)raveCanvasContexts.set(c,g)}return g}
function resetRaveCanvasContexts(){for(const id of ['visualCanvas','raveLights']){const c=$(id);if(!c)continue;raveHybridDispose(c);const g=raveCanvasContexts.get(c);if(g)raveGradientCache.delete(g);c.width=c.height=1;const next=c.cloneNode(false);delete next.dataset.raveBackend;c.replaceWith(next)}raveHybridUnavailable=false;raveBackgroundAt=-Infinity;startVisual()}

function visualPixelScale(w,h,maxDpi=1.0,budget=520000){return Math.min(maxDpi,Math.sqrt(budget/Math.max(1,w*h)))}
function visualBackingDimension(value){return Math.max(1,value<32?Math.round(value):Math.floor(value/16)*16)}
function drawRaveLights(c,now,active,calm,rgb){if(!c)return;const r=c.getBoundingClientRect(),scale=visualPixelScale(r.width,r.height,.32,160000),w=visualBackingDimension(r.width*scale),h=visualBackingDimension(r.height*scale);if(c.width!==w||c.height!==h){c.width=w;c.height=h}const g=raveContext(c);if(!g)return;g.clearRect(0,0,w,h);if(relayRenderIsolation==='no-lights')return;const dim=Math.max(w,h),bass=active&&!calm?ambientPulse:0,mid=active&&!calm?raveMid:0;g.globalCompositeOperation='screen';raveGlow(g,w*.22,h*.48,dim*.85,rgb,0,.19+bass*.40);raveGlow(g,w*.72,h*.20,dim*.80,rgb,48,.13+bass*.25+mid*.08);raveGlow(g,w*.62,h*.88,dim*.75,rgb,-45,.12+bass*.24);if(active&&!calm){for(let i=0;i<26;i++){const x=w*((i*73%101)+.5)/102,y=h*((i*43%97)+.5)/98;g.fillStyle=raveColor(rgb,(i%5-2)*22,.035+bass*(.05+(i%4)*.023));g.beginPath();g.arc(x,y,Math.max(.65,dim*(.00065+(i%3)*.00048)),0,Math.PI*2);g.fill()}}g.globalCompositeOperation='source-over'}
// Mirrored logarithmic frequency envelope: broad bass lobes, fine treble detail.
function spectrumEnvelope(freq,angle,live){if(!live||!freq?.length)return 0;const mirrored=(1+Math.sin(angle))/2,bin=2+Math.pow(mirrored,2.5)*Math.min(230,Math.max(0,freq.length-3)),i=Math.min(freq.length-1,Math.floor(bin)),j=Math.min(freq.length-1,i+1);return ((freq[i]||0)*(1-(bin%1))+(freq[j]||0)*(bin%1))/255}
// Liquid Halo: a filled spectral ribbon, luminous edge and fast bass attack.
// Four broad sweeps, smoothly warped so each quadrant responds differently.
function haloIntensity(){return Math.max(.5,Math.min(2,Number(prefs.visualIntensity)||1.35))}
// Use actual upper-band energy to narrow peaks, rather than sharpening with loudness.
function haloSharpness(freq){if(!freq||freq.length<86)return 0;let peak=0,mean=0,n=0;for(let k=85;k<Math.min(431,freq.length);k++){const v=(freq[k]||0)/255;peak=Math.max(peak,v);mean+=v;n++}return raveClamp((.72*peak+.28*mean/Math.max(1,n)-.16)/.68)}
// Fixed log-frequency positions: bass near 12 o'clock, treble near 6 o'clock.
function haloPitchBin(u,length){u=raveClamp(u);return u<=.36?2*Math.pow(4,u/.36):u<=.72?8*Math.pow(85/8,(u-.36)/.36):85*Math.pow(Math.min(430,length-1)/85,(u-.72)/.28)}
function haloPitchSample(freq,u){const f=haloPitchBin(u,freq.length),span=Math.max(.30,f*(.055-.030*u));let sum=0,weight=0;for(let j=-2;j<=2;j++){const x=Math.max(1,Math.min(freq.length-1,f+j*span*.5)),k=Math.floor(x),v=((freq[k]||0)*(1-x+k)+(freq[Math.min(k+1,freq.length-1)]||0)*(x-k))/255,w=3-Math.abs(j);sum+=v*w;weight+=w}return sum/weight}
function haloTravel(u,phase,hit){const p=raveClamp(phase);return raveClamp(hit)*Math.exp(-Math.pow((u-(.82-.82*p))/.17,2))*(1-.35*p)}
// Strong bass bends the center of the top arc inward while retaining raised shoulders.
function haloFold(u,b,h,section){const strength=Math.max(raveClamp((section-.15)/.43)*raveClamp((b-.20)/.40),.99*raveClamp((b-.72)/.18),raveClamp((h-.18)/.55)*raveClamp((b-.16)/.42));return strength*Math.pow(Math.max(0,1-Math.pow(u/.44,2)),2)}
// Smooth and gate only the high-frequency region. Keep bass and mids unchanged.
// Alpha 2.4 experimental exact-sum implementation; selected only in diagnostics.
let relay24FastContour=false;
function relay24DominantFast(source,out){
 out.set(source);let peak=0;for(let i=85;i<Math.min(431,source.length);i++)peak=Math.max(peak,source[i]);
 const gate=Math.max(16,peak*.43),last=source.length-1,den=Math.max(20,peak*.25);
 for(let i=85;i<source.length;i++){
  const span=Math.max(3,Math.round(i*.026));let sum=0,weight=0;
  for(let j=-span;j<=span;j++){const k=i+j<85?85:i+j>last?last:i+j,w=span+1-(j<0?-j:j);sum+=source[k]*w;weight+=w}
  const v=Math.max(sum/weight,source[i]*.82),keep=raveClamp((v-gate)/den);out[i]=v*(.12+.88*keep);
 }return out;
}
function haloDominant(source,out){out.set(source);let peak=0;for(let i=85;i<Math.min(431,source.length);i++)peak=Math.max(peak,source[i]);const gate=Math.max(16,peak*.43);for(let i=85;i<source.length;i++){const span=Math.max(3,Math.round(i*.026));let sum=0,weight=0;for(let j=-span;j<=span;j++){const k=Math.max(85,Math.min(source.length-1,i+j)),w=span+1-Math.abs(j);sum+=source[k]*w;weight+=w}const v=Math.max(sum/weight,source[i]*.82),keep=raveClamp((v-gate)/Math.max(20,peak*.25));out[i]=v*(.12+.88*keep)}return out}
let haloFiltered=null;
function haloRadius(freq,a,live,bass,intensity,phase=0,hit=0,section=0,sharpness=haloSharpness(freq),shared){
 if(!live||!freq||freq.length<4)return .265;
 const u=shared?shared.u:Math.acos(Math.max(-1,Math.min(1,-Math.sin(a))))/Math.PI;
 const b=raveClamp(bass),h=raveClamp(hit),I=Math.max(0,Math.min(2,intensity));
 const v=shared?shared.v:haloPitchSample(freq,u),top=Math.exp(-Math.pow(u/.32,2)),q=raveClamp(sharpness);
 const detail=(.295-.095*u)*((.08+.92*Math.min(1,u*u/.1225+Math.max(0,(v-.38)*1.45)))*Math.pow(v,1+.38*u*q)-.22*u);
 const body=Math.pow(b,1.15)*(.014+.105*top*(.35+.65*v)),impact=h*(.024+.075*top)+.092*(shared?shared.travel:haloTravel(u,phase,h));
 const surge=haloCrest(b,h,section)*(.012+.043*top);
 // Keep headroom for pitch contrast at loud levels; inward valleys remain possible.
 const outer=.265+.28*Math.tanh(I*(detail+body)/.42)+.15*Math.tanh(I*(impact+surge)/.18),fold=haloFold(u,b,h,section)*Math.min(1,I/1.35);const tucked=.245+.10*Math.pow(Math.min(1,u/.44),2);return Math.max(.17,outer+(tucked-outer)*fold);
}
function haloCrest(b,h,section){return raveClamp((section-.30)/.65)*Math.pow(raveClamp((b-.25)/.65),.75)*(.55+.45*raveClamp(h))}
// Alpha 2.8: identical numerical output, shared pitch samples and bounded bin mapping.
let relay28Enabled=true;
try { relay28Enabled=localStorage.getItem('relay-alpha28-math')!=='legacy'; } catch {}
const relay28Shared={u:0,v:0,travel:0};
function relay28Pitch(freq,a,phase,hit){
 const u=Math.acos(Math.max(-1,Math.min(1,-Math.sin(a))))/Math.PI;
 relay28Shared.u=u;relay28Shared.v=haloPitchSample(freq,u);relay28Shared.travel=haloTravel(u,phase,hit);
 return relay28Shared;
}
let relay28Bins=null;
function relay28SpectrumStep(source,dest,ranges,sr,fft,dt){
 if(!relay28Bins||relay28Bins.n!==source.length||relay28Bins.sr!==sr||relay28Bins.fft!==fft||relay28Bins.size!==dest.length){
  const k=new Int32Array(dest.length),next=new Int32Array(dest.length),frac=new Float64Array(dest.length);
  for(let i=0;i<dest.length;i++){const f=Math.min(source.length-1,i*48000/sr*fft/2048);k[i]=Math.floor(f);next[i]=Math.min(k[i]+1,source.length-1);frac[i]=f-k[i];}
  relay28Bins={n:source.length,sr,fft,size:dest.length,k,next,frac};
 }
 const {k,next,frac}=relay28Bins,lo=1-Math.exp(-dt/1.6),hi=1-Math.exp(-dt/2.4),rise=1-Math.exp(-dt*55),fall=1-Math.exp(-dt*15);
 for(let i=0;i<dest.length;i++){
  const v0=Math.max(0,Math.min(255,(source[k[i]]+85)*255/73)),v1=Math.max(0,Math.min(255,(source[next[i]]+85)*255/73));
  const raw=(v0+(v1-v0)*frac[i])/255,range=ranges[i],clamped=raveClamp(raw);
  if(range.lo===undefined){range.lo=range.hi=clamped;}else{range.lo=Math.min(clamped,range.lo+(clamped-range.lo)*lo);range.hi=Math.max(clamped,range.hi+(clamped-range.hi)*hi);}
  const rel=raveClamp((clamped-range.lo)/Math.max(.12,range.hi-range.lo)),v=255*(raw<.035?0:raveClamp(.38*raw+.62*rel*Math.min(1,raw/.18)));
  dest[i]+=(v-dest[i])*(v>dest[i]?rise:fall);
 }
}
const haloPointCount=192,haloPointBuffer=Array.from({length:haloPointCount},(_,i)=>{const a=i*Math.PI*2/haloPointCount-Math.PI/2;return [Math.cos(a),Math.sin(a),.265,.48]});
function haloPoints(freq,cx,cy,size,live,bass){if(live&&typeof relay27IntegratedReady==='function'&&relay27IntegratedReady()){const values=relay25Session.integratedPoints;for(let i=0;i<192;i++){haloPointBuffer[i][2]=values[2*i];haloPointBuffer[i][3]=values[2*i+1]}return haloPointBuffer}const points=haloPointBuffer,n=points.length,I=haloIntensity(),hit=live?heavyMotion.pulse:0,q=haloSharpness(freq),phase=heavyMotion.phase;for(let i=0;i<=n/2;i++){const a=i*Math.PI*2/n-Math.PI/2,shared=relay28Enabled&&live&&freq&&freq.length>=4?relay28Pitch(freq,a,phase,hit):null,rr=haloRadius(freq,a,live,bass,I,phase,hit,heavyMotion.section,q,shared),width=haloWidthFactor(freq,a,live,bass,phase,hit,shared);points[i][2]=rr;points[i][3]=width;const j=(n-i)%n;points[j][2]=rr;points[j][3]=width;}return points}
function haloPath(g,points){const p=points[0],last=points[points.length-1];g.moveTo((last[0]+p[0])/2,(last[1]+p[1])/2);for(let i=0;i<points.length;i++){const q=points[i],n=points[(i+1)%points.length];g.quadraticCurveTo(q[0],q[1],(q[0]+n[0])/2,(q[1]+n[1])/2)}g.closePath()}
function haloStrokeScale(bass){return 1.8+.55*raveClamp(bass)}
function haloCoreWidth(bass){return .0068*haloStrokeScale(bass)}
function haloGlowWidth(bass,t){const outer=.235+.045*raveClamp(bass);return outer+(haloCoreWidth(bass)-outer)*t}
function haloGlowOpacity(bass,i,n){const peak=.31+.13*raveClamp(bass),target=t=>peak*Math.pow(t,3.4),a=target(i/n),b=target((i+1)/n);return (b-a)/(1-a)}
function haloWidthFactor(freq,a,live,bass,phase,hit,shared){if(!live||!freq||freq.length<4)return .48;const u=shared?shared.u:Math.acos(Math.max(-1,Math.min(1,-Math.sin(a))))/Math.PI,v=shared?shared.v:haloPitchSample(freq,u),low=Math.exp(-Math.pow(u/.38,2));return .26+.48*v+.68*low*raveClamp(bass)+.28*(shared?shared.travel:haloTravel(u,phase,hit))}
// Fill a variable-width annulus; both boundaries are smooth, mirrored radial contours.
// Reuse the contour and draw each boundary directly: no per-layer point arrays.
function haloRibbon(g,points,cx,cy,size,width){g.beginPath();const n=points.length;for(const sign of [1,-1]){const step=sign,first=sign>0?0:n-1,last=sign>0?n-1:0;let p=points[first],q=points[last],pr=Math.max(.08,p[2]+sign*width*p[3]*.5),qr=Math.max(.08,q[2]+sign*width*q[3]*.5);g.moveTo(cx+size*(p[0]*pr+q[0]*qr)/2,cy+size*(p[1]*pr+q[1]*qr)/2);for(let k=0;k<n;k++){const i=first+step*k,j=(i+step+n)%n;p=points[i];q=points[j];pr=Math.max(.08,p[2]+sign*width*p[3]*.5);qr=Math.max(.08,q[2]+sign*width*q[3]*.5);const px=cx+size*p[0]*pr,py=cy+size*p[1]*pr;g.quadraticCurveTo(px,py,(px+cx+size*q[0]*qr)/2,(py+cy+size*q[1]*qr)/2)}g.closePath()}g.fill('evenodd')}
const spectrumAngles=new Float32Array(192),bandLengths=new Float32Array(48);
const displayRanges=Array.from({length:50},()=>({}));
for(let k=0;k<96;k++){const a=k*Math.PI/48-Math.PI/2;spectrumAngles[k*2]=Math.cos(a);spectrumAngles[k*2+1]=Math.sin(a)}
let lastSpectrumFrame=-1;
// Orbit mirrors each spectral cluster across the artwork. Draw all 96 rays
// in one path. The broad, translucent pass adds bloom without a blur filter.
const orbitUnit=Float32Array.from({length:192},(_,i)=>Math.sin((i>>1)*Math.PI/48-(i%2)*Math.PI/2));
function drawOrbit(g,x,y,size,rgb,hit,strength){
 const start=size*(.247+.017*hit);
 raveGlow(g,x,y,size*.52,rgb,6,.29+.37*hit);
 raveCircle(g,x,y,start-size*.006,raveColor(rgb,0,.78),size*.004);
 g.beginPath();
 for(let i=0;i<96;i++){
    const k=i%48,level=bandLengths[k],near=(bandLengths[(k+47)%48]+bandLengths[(k+1)%48])*.5;
    const peak=raveClamp((level-.42)*1.8+Math.max(0,level-near)*.8);
    const end=start+size*(.013+strength*(.026*level+.106*peak*peak)+hit*(.015+.064*peak));
    const dx=orbitUnit[i*2],dy=orbitUnit[i*2+1];
    g.moveTo(x+dx*start,y+dy*start);g.lineTo(x+dx*end,y+dy*end);
 }
 g.strokeStyle=raveColor(rgb,0,.24);g.lineWidth=.016*size;g.stroke();
 g.strokeStyle=raveColor(rgb,0,1);g.lineWidth=.008*size;g.stroke();
 g.strokeStyle='rgba(255,255,255,.66)';g.lineWidth=.003*size;g.stroke()
}
function drawBands(g,x,y,size,rgb,freq,live,now){
 const style=currentStyle(),strength=raveMotionDisabled()?.42:1;
 const dt=lastSpectrumFrame<0?.017:Math.min(.08,Math.max(.001,now-lastSpectrumFrame));lastSpectrumFrame=now;
 const attack=1-Math.exp(-78*dt),release=1-Math.exp(-13*dt),gain=haloIntensity();
 const beat=typeof visualBeat==='undefined'?0:visualBeat;
 const hit=live&&!raveMotionDisabled()?Math.min(1,(beat*.56+raveBass*.28+raveHigh*.12)*gain):0;
 const db=live&&typeof visualMotionFreq!=='undefined'?visualMotionFreq:null;
 const scale=(typeof visualContext!=='undefined'&&visualContext)?48000/visualContext.sampleRate*(visualAnalyser?.fftSize||2048)/2048:1;
 for(let k=0;k<48;k++){
    let peak=0,sum=0,count=0;
    if(live&&freq){
      const a=Math.max(1,Math.floor((1+k+k*k*292/2304)*scale)),b=Math.max(a+1,Math.floor((2+k+(k+1)**2*292/2304)*scale));
      for(let f=a;f<b&&f<freq.length;f++){
        const value=db?raveClamp((db[f]+85)/73):freq[f]/255;
        peak=Math.max(peak,value);sum+=value;count++
      }
    }
    const level=sectionSpectrum(displayRanges[k],peak*.57+.43*sum/Math.max(1,count),dt);
    const scaled=raveClamp((level-.048)*1.09)*gain*(style==='orbit'?1.28:strength);
    const target=scaled<.8?scaled:.8+.2*(scaled-.8)/(scaled-.6);
    bandLengths[k]=live?bandLengths[k]+(target-bandLengths[k])*(target>bandLengths[k]?attack:release):0;
 }
 g.lineCap='round';g.lineJoin='round';g.shadowBlur=0;
 if(style==='orbit')return drawOrbit(g,x,y,size,rgb,hit,strength);
 if(style==='speaker'){
    const radius=.313+hit*.106;
    const ring=(r,w,color)=>{g.beginPath();g.arc(x,y,size*r,0,Math.PI*2);g.lineWidth=w*size;g.strokeStyle=color;g.stroke()};
    ring(radius,.074,raveColor(rgb,0,.24));ring(radius,.012,raveColor(rgb,0,.98));
    ring(radius+.029+raveHigh*.021,.004,raveColor(rgb,32,.68));ring(.282+raveMid*.032,.012,raveColor(rgb,-25,.82));return
 }
 const grad=raveCachedGradient(g,'winter',[x,y,size,...rgb].join(','),()=>{const v=g.createLinearGradient(x,y-size*.45,x,y+size*.45);v.addColorStop(0,raveColor(rgb,-24,1));v.addColorStop(.48,raveColor(rgb,0,1));v.addColorStop(1,raveColor(rgb,42,.96));return v});
 g.beginPath();
 {
    const rad=size*(.268+hit*.024);
    for(let i=0;i<96;i++){const k=i<48?i:95-i,v=bandLengths[k];
        if(style==='mirror'){const xx=x+(i-47.5)*size*.0094,cy=y+size*.275,h=size*(.009+(.135+.022*hit)*v*(.45+.55*v));g.moveTo(xx,cy-h);g.lineTo(xx,cy+h)}
        else{const dx=spectrumAngles[i*2],dy=spectrumAngles[i*2+1],end=Math.min(size*.476,rad+size*(.014+.145*v+.043*hit));
        g.moveTo(x+dx*rad,y+dy*rad);g.lineTo(x+dx*end,y+dy*end)}
    }
 }
 if(style!=='mirror'){g.strokeStyle=raveColor(rgb,0,.19);g.lineWidth=size*.021;g.stroke()}
 g.strokeStyle=grad;g.lineWidth=Math.max(1,size*(style==='mirror'?.0063:.009));g.stroke()
}
function drawRaveStage(g,w,h,now,live,calm,rgb,freq,logicalSize=Math.min(w,h)){g.clearRect(0,0,w,h);if(relayRenderIsolation==='no-stage')return;const cx=w/2,cy=h/2,size=logicalSize,bass=live&&!calm?raveBass:0,high=live&&!calm?raveHigh:0;g.globalCompositeOperation='screen';raveGlow(g,cx,cy,size*.5,rgb,0,.12+bass*.29);const base=size*.265;if(calm){drawBands(g,cx,cy,size,rgb,freq,live,now)}else{const pts=haloPoints(freq,cx,cy,size,live,bass),grad=raveCachedGradient(g,'core',[cx,cy,size,...rgb].join(','),()=>{const v=g.createLinearGradient(cx-size*.4,cy-size*.4,cx+size*.4,cy+size*.4);v.addColorStop(0,raveColor(rgb,-32,.82));v.addColorStop(.48,raveColor(rgb,0,.9));v.addColorStop(1,raveColor(rgb,44,.82));return v});const layers=12,pulse=live?raveClamp(heavyMotion.pulse):0;g.globalCompositeOperation='source-over';for(let i=0;i<layers;i++){g.fillStyle=raveColor(rgb,12-i*.7,haloGlowOpacity(bass,i,layers)*(1+.60*pulse));haloRibbon(g,pts,cx,cy,size,haloGlowWidth(bass,(i+.5)/layers)*(1+.25*pulse))}g.fillStyle=grad;g.globalAlpha=.72+.22*pulse;haloRibbon(g,pts,cx,cy,size,haloCoreWidth(bass)*(1+.30*pulse));g.globalAlpha=1;g.globalCompositeOperation='screen';if(live&&high>.025){for(let i=0;i<32;i++){const a=i*2.399963,d=size*(.40+(i*37%101)/101*.075);g.fillStyle=raveColor(rgb,(i%3-1)*32,high*(.12+(i%4)*.14));g.beginPath();g.arc(cx+Math.cos(a)*d,cy+Math.sin(a)*d,Math.max(.6,size*(.0014+(i%3)*.0008)),0,Math.PI*2);g.fill()}}}g.globalCompositeOperation='source-over'}
// A persistent WebGL2 texture holds the same 192 radius/width pairs as the Canvas renderer.
// One fragment pass composites the original radial light, 12 graduated ribbons and core.
// Nothing here changes the spectrum, fold, beat, or motion model. Canvas remains a fallback.
const raveHybridStates=new WeakMap(),raveHybridFailed=new WeakSet();
function raveRGBA(rgb,angle=0,alpha=1){const [r,g,b]=rgb.map(v=>v/255),mx=Math.max(r,g,b),mn=Math.min(r,g,b),d=mx-mn;let h=0;if(d)h=mx===r?((g-b)/d)%6:mx===g?(b-r)/d+2:(r-g)/d+4;h=((h*60+angle+720)%360)/360;const s=Math.max(.55,Math.min(.9,d*.95+.5)),l=.55+mx*.15;const f=n=>{const k=(n+h*12)%12;return l-s*Math.min(l,1-l)*Math.max(-1,Math.min(k-3,9-k,1))};return [f(0),f(8),f(4),alpha]}
const raveHybridVS=`#version 300 es
void main(){vec2 p=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));gl_Position=vec4(p*2.-1.,0.,1.);}`;
const raveHybridFS=`#version 300 es
precision highp float;
uniform vec2 uSize;uniform float uLogical,uBass,uPulse;uniform highp sampler2D uContour;
uniform vec4 uBase,uCore[3],uHalo[12];uniform float uWidth[12],uCoreWidth;
out vec4 result;
vec4 over(vec4 dst,vec4 src){return vec4(src.rgb*src.a+dst.rgb*(1.-src.a),src.a+dst.a*(1.-src.a));}
vec2 sampleContour(int i){return texelFetch(uContour,ivec2((i+192)%192,0),0).rg;}
void main(){vec2 xy=vec2(gl_FragCoord.x,uSize.y-gl_FragCoord.y)-uSize*.5;vec2 p=xy/uLogical;float r=length(p);float baseA=1.-smoothstep(0.,1.,r);float rad=r*2.;baseA=rad<.35?mix(1.,.4,rad/.35):.4*clamp((1.-rad)/.65,0.,1.);vec4 c=vec4(uBase.rgb*uBase.a*baseA,uBase.a*baseA);
float ang=atan(p.x,-p.y);float index=mod(ang*30.5577490736+192.,192.);int i=int(floor(index+.5));float t=index-float(i)+.5;vec2 a=sampleContour(i-1),b=sampleContour(i),d=sampleContour(i+1);vec2 v=mix(mix((a+b)*.5,b,t),mix(b,(b+d)*.5,t),t);float aa=max(.65/uLogical,fwidth(r-v.x)*.5);for(int j=0;j<12;j++){float halfw=uWidth[j]*v.y*.5;float inner=max(.08,v.x-halfw),outer=max(.08,v.x+halfw);float coverage=smoothstep(inner-aa,inner+aa,r)*(1.-smoothstep(outer-aa,outer+aa,r));vec4 layer=uHalo[j];layer.a*=coverage;c=over(c,layer);}
float halfw=uCoreWidth*v.y*.5;float inner=max(.08,v.x-halfw),outer=max(.08,v.x+halfw);float coverage=smoothstep(inner-aa,inner+aa,r)*(1.-smoothstep(outer-aa,outer+aa,r));float g=clamp((p.x+p.y+.8)/1.6,0.,1.);vec4 core=g<.48?mix(uCore[0],uCore[1],g/.48):mix(uCore[1],uCore[2],(g-.48)/.52);core.a*=coverage*(.72+.22*uPulse);c=over(c,core);result=c;}`;
const raveParticleVS=`#version 300 es
precision highp float;uniform vec2 uSize;uniform float uLogical;uniform vec4 uParticle[3];uniform float uHigh;out vec4 color;
void main(){int i=gl_VertexID;float a=float(i)*2.399963;float d=uLogical*(.40+float((i*37)%101)/101.*.075);vec2 p=vec2(cos(a)*d,-sin(a)*d);gl_Position=vec4(p*2./uSize,0.,1.);float r=max(.6,uLogical*(.0014+float(i%3)*.0008));gl_PointSize=2.*r+1.;color=uParticle[i%3];color.a=uHigh*(.12+float(i%4)*.14);}`;
const raveParticleFS=`#version 300 es
precision highp float;in vec4 color;out vec4 result;void main(){float d=length(gl_PointCoord-.5);float a=color.a*(1.-smoothstep(.28,.5,d));result=vec4(color.rgb*a,a);}`;
function raveGLProgram(gl,vs,fs){const p=gl.createProgram(),shaders=[];try{for(const [type,src] of [[gl.VERTEX_SHADER,vs],[gl.FRAGMENT_SHADER,fs]]){const s=gl.createShader(type);shaders.push(s);gl.shaderSource(s,src);gl.compileShader(s);if(!gl.getShaderParameter(s,gl.COMPILE_STATUS))throw Error(gl.getShaderInfoLog(s));gl.attachShader(p,s)}gl.linkProgram(p);if(!gl.getProgramParameter(p,gl.LINK_STATUS))throw Error(gl.getProgramInfoLog(p));return p}catch(e){gl.deleteProgram(p);throw e}finally{for(const s of shaders)gl.deleteShader(s)}}
function raveHybridCreate(c){const gl=c.getContext('webgl2',{alpha:true,premultipliedAlpha:true,antialias:false,depth:false,stencil:false,preserveDrawingBuffer:false,powerPreference:'low-power'});if(!gl)throw Error('WebGL2 unavailable');let program,particle,tex,vao;try{program=raveGLProgram(gl,raveHybridVS,raveHybridFS);particle=raveGLProgram(gl,raveParticleVS,raveParticleFS);tex=gl.createTexture();vao=gl.createVertexArray();gl.bindVertexArray(vao);gl.bindTexture(gl.TEXTURE_2D,tex);gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_MIN_FILTER,gl.NEAREST);gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_MAG_FILTER,gl.NEAREST);gl.texStorage2D(gl.TEXTURE_2D,1,gl.RG32F,192,1);const uniforms=(p,names)=>Object.fromEntries(names.map(n=>[n,gl.getUniformLocation(p,n)]));const st={gl,program,particle,tex,vao,loc:uniforms(program,['uSize','uLogical','uBass','uPulse','uContour','uBase','uCore[0]','uHalo[0]','uWidth[0]','uCoreWidth']),ploc:uniforms(particle,['uSize','uLogical','uParticle[0]','uHigh']),points:new Float32Array(384),widths:new Float32Array(12),colors:new Float32Array(48),cores:new Float32Array(12),particles:new Float32Array(12),theme:'',base:null,lost:false};c.addEventListener('webglcontextlost',()=>{if(st.disposed)return;st.lost=true;raveHybridFailed.add(c);startVisual()},{once:true});return st}catch(e){if(tex)gl.deleteTexture(tex);if(vao)gl.deleteVertexArray(vao);if(program)gl.deleteProgram(program);if(particle)gl.deleteProgram(particle);throw e}}
function raveHybridDispose(c){const st=raveHybridStates.get(c);if(!st)return;const g=st.gl;st.disposed=true;try{g.deleteTexture(st.tex);g.deleteVertexArray(st.vao);g.deleteProgram(st.program);g.deleteProgram(st.particle);g.getExtension('WEBGL_lose_context')?.loseContext()}catch{}raveHybridStates.delete(c)}
function raveHybridDraw(st,w,h,live,rgb,freq,size){const gl=st.gl,l=st.loc,bass=live?raveBass:0,high=live?raveHigh:0,pulse=live?raveClamp(heavyMotion.pulse):0;gl.viewport(0,0,w,h);gl.disable(gl.BLEND);gl.clearColor(0,0,0,0);gl.clear(gl.COLOR_BUFFER_BIT);if(relayRenderIsolation==='no-stage')return;const pts=haloPoints(freq,w/2,h/2,size,live,bass);for(let i=0;i<192;i++){st.points[2*i]=pts[i][2];st.points[2*i+1]=pts[i][3]};const key=rgb.join(',');if(st.theme!==key){st.theme=key;st.base=raveRGBA(rgb);for(let i=0;i<12;i++)st.colors.set(raveRGBA(rgb,12-i*.7),i*4);for(let i=0;i<3;i++){st.cores.set(raveRGBA(rgb,[-32,0,44][i],[.82,.9,.82][i]),4*i);st.particles.set(raveRGBA(rgb,(i-1)*32),4*i)}}for(let i=0;i<12;i++){st.widths[i]=haloGlowWidth(bass,(i+.5)/12)*(1+.25*pulse);st.colors[i*4+3]=haloGlowOpacity(bass,i,12)*(1+.60*pulse)}gl.bindVertexArray(st.vao);gl.useProgram(st.program);gl.activeTexture(gl.TEXTURE0);gl.bindTexture(gl.TEXTURE_2D,st.tex);gl.texSubImage2D(gl.TEXTURE_2D,0,0,0,192,1,gl.RG,gl.FLOAT,st.points);gl.uniform1i(l.uContour,0);gl.uniform2f(l.uSize,w,h);gl.uniform1f(l.uLogical,size);gl.uniform1f(l.uPulse,pulse);gl.uniform4f(l.uBase,st.base[0],st.base[1],st.base[2],.12+bass*.29);gl.uniform4fv(l['uCore[0]'],st.cores);gl.uniform4fv(l['uHalo[0]'],st.colors);gl.uniform1fv(l['uWidth[0]'],st.widths);gl.uniform1f(l.uCoreWidth,haloCoreWidth(bass)*(1+.30*pulse));gl.drawArrays(gl.TRIANGLES,0,3);if(live&&high>.025){const p=st.ploc;gl.enable(gl.BLEND);gl.blendFuncSeparate(gl.ONE,gl.ONE_MINUS_SRC_COLOR,gl.ONE,gl.ONE_MINUS_SRC_ALPHA);gl.useProgram(st.particle);gl.uniform2f(p.uSize,w,h);gl.uniform1f(p.uLogical,size);gl.uniform4fv(p['uParticle[0]'],st.particles);gl.uniform1f(p.uHigh,high);gl.drawArrays(gl.POINTS,0,32);gl.disable(gl.BLEND)}}
let raveStageBackend='uninitialized',raveHybridUnavailable=false;
function raveStageCanvas(c,calm){let want=relayRenderMode==='hybrid'&&!calm&&!raveHybridUnavailable?'hybrid':'2d';if(raveHybridFailed.has(c)){raveHybridUnavailable=true;want='2d'}const old=c.dataset.raveBackend;if(old&&old!==want){raveHybridDispose(c);c.width=c.height=1;const next=c.cloneNode(false);delete next.dataset.raveBackend;c.replaceWith(next);c=next}if(want==='hybrid'&&!raveHybridStates.has(c)){try{raveHybridStates.set(c,raveHybridCreate(c))}catch(e){raveHybridUnavailable=true;console.warn('Relay hybrid renderer unavailable; using Canvas',e);c.width=c.height=1;const next=c.cloneNode(false);delete next.dataset.raveBackend;c.replaceWith(next);c=next;want='2d'}}c.dataset.raveBackend=want;raveStageBackend=want==='hybrid'?'hybrid-webgl2':relayRenderMode==='browser'?'browser-2d':'software-2d';return c}

// Analyser data is upstream of output buffering and the limiter. Match it to the audible clock.
let visualClockFrames=[],visualClockHead=0,visualClockCount=0,visualClockLast=-1;
function resetVisualClock(){visualClockHead=visualClockCount=0;visualClockLast=-1;try{if(typeof relay27FftReset==='function')relay27FftReset()}catch{}}
function outputClockTime(ctx,now){try{const t=ctx.getOutputTimestamp?.();if(t&&t.contextTime>0&&t.performanceTime>0&&Math.abs(now-t.performanceTime)<250)return Math.min(ctx.currentTime,t.contextTime+Math.max(0,now-t.performanceTime)/1000)}catch{}return Math.max(0,ctx.currentTime-(Number(ctx.baseLatency)||0)-(Number(ctx.outputLatency)||0))}
function captureAudibleSpectrum(ctx,analyser,now,offset=0){
 const t=ctx.currentTime;if(t<visualClockLast||t-visualClockLast>.4)resetVisualClock();
 if(t>visualClockLast){
 const native=typeof relay27FftSample==='function'?relay27FftSample(ctx,analyser,now):null;
 if(native!==undefined){
 const n=analyser.frequencyBinCount;let f=visualClockFrames[visualClockHead];if(!f||f.db.length!==n)f=visualClockFrames[visualClockHead]={db:new Float32Array(n),bytes:new Uint8Array(n),time:0};
 if(native)f.db.set(native.db);else analyser.getFloatFrequencyData(f.db);
 const lo=analyser.minDecibels,span=analyser.maxDecibels-lo;for(let i=0;i<n;i++)f.bytes[i]=Math.max(0,Math.min(255,Math.floor(255*(f.db[i]-lo)/span)));
 f.time=native?native.time:t-analyser.fftSize/(2*ctx.sampleRate);visualClockHead=(visualClockHead+1)%128;visualClockCount=Math.min(128,visualClockCount+1);visualClockLast=t;
 if(typeof relay27TrimClock==='function')relay27TrimClock();
 }}

 // Align the FFT centre to the next paint. Pick the nearest captured frame.
 const audible=outputClockTime(ctx,now)+.010-offset/1000;
 let best=null,distance=.25;
 for(let i=1;i<=visualClockCount;i++){
  const f=visualClockFrames[(visualClockHead-i+128)%128],delta=audible-f.time;
  if(delta>=-.020&&Math.abs(delta)<distance){best=f;distance=Math.abs(delta)}
  if(delta>=0&&!(typeof relay25Session!=='undefined'&&relay25Session?.fft))break;
 }
 return best&&best.time<=audible+.020?best:null;
}
let visualUiAt=-1;
// Pixel budgets bound canvas/GPU allocations regardless of window size or DPI.
function releaseVisualSurfaces(keepArtwork=false){if(typeof relay25Stop!=='undefined'&&relay25Session)relay25Stop('Visualizer hidden');for(const id of ['visualCanvas','raveLights']){const c=$(id);if(c&&(c.width!==1||c.height!==1||raveHybridStates.has(c))){const hybrid=raveHybridStates.has(c);if(hybrid)raveHybridDispose(c);const g=raveCanvasContexts.get(c);if(g)raveGradientCache.delete(g);c.width=1;c.height=1;if(hybrid){const next=c.cloneNode(false);delete next.dataset.raveBackend;c.replaceWith(next)}}}resetVisualClock();visualClockFrames=[];relay28Bins=null;raveLast=0;resetHeavyMotion(heavyMotion);ambientPulse=0;if(keepArtwork)return;visualArtPending=true;artGeneration++;resetArtwork()}
function raveSetStyle(d,key,value){if(d.style.getPropertyValue?.(key)!==value)d.style.setProperty(key,value)}
let relayRenderDiagnostic=null;
function relayFrameMetric(started,realDt,stageMs,lightMs,w,h){if(!relayRenderDiagnostic)return;const a=relayRenderDiagnostic.current;if(!a)return;a.backend=raveStageBackend;a.frames++;a.drawSum+=performance.now()-started;a.stageSum+=stageMs;a.lightSum+=lightMs;a.max=Math.max(a.max,performance.now()-started);if(realDt>.040)a.late++;a.pixels=Math.max(a.pixels,w*h);}
let visualLastDraw=-1,visualSlowFrames=0,visualFastFrames=0,visualFramePeriod=0;
function updateVisualTransport(){$('visualPlay').dataset.state=audio.paused?'play':'pause';$('visualPlay').setAttribute('aria-label',audio.paused?'Play':'Pause');if(!scrubbing.has($('visualSeek')))$('visualTime').textContent=fmt(audio.currentTime);$('visualDuration').textContent=trackDuration()?fmt(trackDuration()):'LIVE';if(!scrubbing.has($('visualSeek')))$('visualSeek').value=trackDuration()?Math.min(1000,1000*audio.currentTime/trackDuration()):0;$('visualSeek').disabled=!canSeek();}
function visualTick(){visualFrame=0;const nativeMode=!!globalThis.window?.relay29NativeActive,ns=globalThis.window?.relay30State,nativeFrame=nativeMode&&ns?.playing&&ns.spectrum&&performance.now()-ns.received<250?ns.spectrum:null,paused=nativeMode?!ns?.playing:audio.paused;const d=$('visualDialog');if(d.hidden||document.hidden){releaseVisualSurfaces();visualLastDraw=-1;return}const started=performance.now(),now=started/1000;
if(readingLyrics()&&!nativeMode){
 if(paused||now-visualUiAt>.075){visualUiAt=now;if(!nativeMode)updateVisualTransport();renderTimedLyrics();if(!timedLyrics.length)readerStatus()}
 if(!paused)visualFrame=requestAnimationFrame(visualTick);
 return
}
if(!paused&&visualLastDraw>=0&&now-visualLastDraw<Math.max(audio===directAudio?.25:0,visualFramePeriod,prefs.visualFPS?1/prefs.visualFPS:0)-.002){visualFrame=requestAnimationFrame(visualTick);return}visualLastDraw=now;const realDt=raveLast?Math.max(0,now-raveLast):.016,dt=Math.min(.07,realDt);raveLast=now;const calm=raveReduced(),nativeOff=typeof relay25ShouldSkip!=='undefined'&&relay25ShouldSkip(calm),nativeQuiet=(nativeOff||(typeof relay27IntegratedReady==='function'&&relay27IntegratedReady()))&&relay26Quiet,c=nativeOff?$('visualCanvas'):raveStageCanvas($('visualCanvas'),calm),cw=c.clientWidth,ch=c.clientHeight,dpi=visualPixelScale(cw,ch,Math.min(1,devicePixelRatio||1)),w=nativeOff?1:visualBackingDimension(cw*dpi),h=nativeOff?1:visualBackingDimension(ch*dpi);if(c.width!==w||c.height!==h){c.width=w;c.height=h}const hybrid=nativeOff?null:raveHybridStates.get(c),g=nativeOff||hybrid?null:raveContext(c);const candidate=!nativeMode&&audio===localAudio&&visualAnalyser&&visualContext.state==='running'&&!paused&&!audio.ended;const audible=nativeMode?nativeFrame:candidate?captureAudibleSpectrum(visualContext,visualAnalyser,performance.now(),visualOffsetMs):null;const live=!!audible;let bass=0,treble=0,mid=0,rawBass=0,motionBass=0,motionOther=0;if(live){visualFreq=audible.bytes;visualMotionFreq=audible.db;const sr=nativeMode?nativeFrame.sample_rate:visualContext.sampleRate,fft=nativeMode?2048:visualAnalyser.fftSize;rawBass=raveBand(visualFreq,sr,fft,35,170);motionBass=calm?motionPeak(visualMotionFreq,sr,fft,35,170):Math.max(motionPeak(visualMotionFreq,sr,fft,35,125),.40*motionPeak(visualMotionFreq,sr,fft,126,170));motionOther=motionPeak(visualMotionFreq,sr,fft,200,9000);bass=adaptiveBass(rawBass,dt);{if(!bassSection)bassSection={};bass=sectionLevel(bassSection,motionBass,dt,.085);}mid=raveBand(visualFreq,sr,fft,200,1800);treble=adaptiveTreble(raveBand(visualFreq,sr,fft,1800,9000),dt);
if(calm){mid=sectionSpectrum(displayRanges[48],mid,dt);treble=sectionSpectrum(displayRanges[49],raveBand(visualFreq,sr,fft,1800,9000),dt);}const meanDecay=Math.pow(.97,dt*60);visualMean=visualMean*meanDecay+bass*(1-meanDecay);const hit=Math.max(0,(bass-visualEnergy-.009)*1.5,(motionBass-previousAbsoluteBass-.006)*2.5);previousAbsoluteBass=motionBass;visualBeat=Math.max(Math.min(1,hit*4.0)*(calm?1:raveClamp((motionBass-.15)/.16)),visualBeat*Math.pow(.84,dt*60));visualEnergy=bass;}else{visualBeat=visualEnergy=visualMean=0;raveWaves=[]}const lerp=1-Math.exp(-dt*8);const bassTarget=calm?Math.max(bass*.88,Math.min(1,motionBass*1.65)):bassDrive(motionBass,bass,motionOther);raveBass+=(bassTarget-raveBass)*(1-Math.exp(-dt*(calm?(bassTarget>raveBass?55:12):(bassTarget>raveBass?96:19))));raveMid+=(mid-raveMid)*lerp;raveHigh+=(treble-raveHigh)*lerp;if(!live){raveBass=raveMid=raveHigh=0}else if(!calm)ravePhase+=dt*(.28+raveMid*.4+raveBass*.8);raveWaves=raveWaves.filter(v=>now-v<1.45);const motion=heavyMotionStep(heavyMotion,motionBass,bass,dt,!!live&&!calm,motionOther);if(!calm)raveBass=Math.max(raveBass,motion.pulse*.93);const pulse=live&&!raveMotionDisabled()?(calm?Math.min(.88,visualBeat*.55+raveBass*.22+raveHigh*.11):Math.min(1.5,motion.pulse*haloIntensity())):0;if(nativeQuiet)relay26QuietEffects(d);else relay26QuietActive=false;if(!nativeQuiet)raveSetStyle(d,'--pulse',pulse.toFixed(3));if(!nativeQuiet)raveSetStyle(d,'--lyric-beat',(live&&!calm?Math.min(1,motion.pulse):0).toFixed(3));const lightTarget=live&&!calm?Math.min(1,motion.section*.22+motion.pulse*.95):0;ambientPulse=live&&!calm?ambientPulse+(lightTarget-ambientPulse)*(1-Math.exp(-dt*(lightTarget>ambientPulse?65:8))):0;if(!nativeQuiet)raveSetStyle(d,'--cover-pulse',(live&&!calm?Math.min(1,motion.pulse)*haloIntensity():0).toFixed(3));if(!nativeQuiet)raveSetStyle(d,'--heavy-x',(motion.x*haloIntensity()).toFixed(3)+'%');if(!nativeQuiet)raveSetStyle(d,'--heavy-y',(motion.y*haloIntensity()).toFixed(3)+'%');if(!nativeQuiet)raveSetStyle(d,'--heavy-angle',(motion.angle*haloIntensity()).toFixed(3)+'deg');if(live&&!calm){if(!haloDisplayFreq){haloDisplayFreq=new Float32Array(512);haloRanges=Array.from({length:512},()=>({}));}if(relay28Enabled)relay28SpectrumStep(visualMotionFreq,haloDisplayFreq,haloRanges,nativeMode?nativeFrame.sample_rate:visualContext.sampleRate,nativeMode?2048:visualAnalyser.fftSize,dt);else for(let i=0;i<haloDisplayFreq.length;i++){const f=Math.min(visualMotionFreq.length-1,i*48000/(nativeMode?nativeFrame.sample_rate:visualContext.sampleRate)*(nativeMode?2048:visualAnalyser.fftSize)/2048),k=Math.floor(f),v0=Math.max(0,Math.min(255,(visualMotionFreq[k]+85)*255/73)),v1=Math.max(0,Math.min(255,(visualMotionFreq[Math.min(k+1,visualMotionFreq.length-1)]+85)*255/73)),v=255*sectionSpectrum(haloRanges[i],(v0+(v1-v0)*(f-k))/255,dt);haloDisplayFreq[i]+=(v-haloDisplayFreq[i])*(1-Math.exp(-dt*(v>haloDisplayFreq[i]?55:15)));}}else{haloDisplayFreq=null;haloRanges=null;if(!live)bassSection=null;}if(live&&!calm&&haloDisplayFreq&&!(nativeOff&&relay25Session?.mode==="socket-spectrum")&&!(typeof relay27IntegratedReady==='function'&&relay27IntegratedReady())){if(!haloFiltered)haloFiltered=new Float32Array(512);(typeof relay24FastContour!=='undefined'&&relay24FastContour?relay24DominantFast:haloDominant)(haloDisplayFreq,haloFiltered)}const transportMetrics=typeof relay25Session!=='undefined'&&relay25Session;const stageStart=relayRenderDiagnostic||transportMetrics||window.relayAutoFrame?performance.now():0;const drawFreq=(calm?visualFreq:live?haloFiltered:haloDisplayFreq)||visualFreq;if(typeof relay25Send!=='undefined'&&relay25Session&&!calm)relay25Send(drawFreq,live);if(!nativeOff){if(hybrid&&!hybrid.lost)raveHybridDraw(hybrid,w,h,live,visualColor,drawFreq,Math.min(w,h)/2);else if(g)drawRaveStage(g,w,h,now,live,calm,visualColor,drawFreq,Math.min(w,h)/2);}const stageMs=relayRenderDiagnostic||transportMetrics||window.relayAutoFrame?performance.now()-stageStart:0;if(window.relayAutoFrame)window.relayAutoFrame(realDt,stageMs);if(transportMetrics&&transportMetrics.frameMs.length<12000){transportMetrics.frameMs.push(realDt*1000);transportMetrics.browserStageMs.push(stageMs)}if(typeof relay24Probe!=='undefined'&&relay24Probe&&!(nativeOff&&relay25Session?.mode==='socket-spectrum')){try{relay24Record(started,realDt,stageMs,w,h,live,calm)}catch(e){console.warn('Alpha 2.4 probe stopped',e);relay24Stop()}}const lightStart=relayRenderDiagnostic?performance.now():0;if(!nativeQuiet&&(!live||motion.pulseAge===0||now-raveBackgroundAt>.083)){drawRaveLights($('raveLights'),now,live,calm,visualColor);raveBackgroundAt=now;}if(relayRenderDiagnostic){try{relayFrameMetric(started,realDt,stageMs,performance.now()-lightStart,w,h)}catch(error){console.warn("Relay diagnostic sample failed; playback continues",error);relayRenderDiagnostic.current=null;}}if(now-visualUiAt>.10||!live){visualUiAt=now;const statusText=live?'LIVE AUDIO · '+(calm?spectrumNames[currentStyle()==='rave'?'classic':currentStyle()]:'Relay Liquid Halo spectrum'):audio===directAudio&&!paused?'Online direct audio · Spectrum unavailable for external streams':paused?'Paused · visualizer resting':'Waiting for local audio';if($('visualStatus').textContent!==statusText)$('visualStatus').textContent=statusText;if(!nativeMode)updateVisualTransport();}if(!paused){const cost=performance.now()-started;if(cost>13){visualSlowFrames++;visualFastFrames=0}else if(cost<7){visualFastFrames++;visualSlowFrames=Math.max(0,visualSlowFrames-1)}else{visualSlowFrames=Math.max(0,visualSlowFrames-1);visualFastFrames=0}if(visualSlowFrames>=8){visualFramePeriod=1/30;visualSlowFrames=0}else if(visualFastFrames>=45){visualFramePeriod=0;visualFastFrames=0}visualFrame=requestAnimationFrame(visualTick)}}

function updateRaveMode(){if($('visualDialog')?.dataset)$('visualDialog').dataset.style=currentStyle();const b=$('raveMode');if(b)b.value=currentStyle();const mirror=$('settingsStyle');if(mirror)mirror.value=currentStyle();if(!$('visualDialog').hidden)startVisual()}
$('raveMode').onchange=e=>{prefs.raveMode=e.target.value;persist();resetBass();updateRaveMode()};updateRaveMode();
let visualDragging=false;function startVisual(){if($('visualDialog')?.dataset)$('visualDialog').dataset.style=currentStyle();if(!visualFrame)visualFrame=requestAnimationFrame(visualTick)}function openVisual(immediate=false){clearTimeout(sceneSwitchTimer);document.body.classList.remove('relay-scene-out','relay-library-out');if(!document.body.classList.contains('now-playing')&&immediate!==true&&!prefs.reduceMotion&&!matchMedia('(prefers-reduced-motion: reduce)').matches){document.body.classList.add('relay-library-out');sceneSwitchTimer=setTimeout(()=>openVisual(true),160);return}document.body.classList.remove('relay-return');document.body.classList.add('now-playing');$('visualDialog').hidden=false;if(visualArtPending||(current&&!$('visualCover').querySelector('img')))refreshVisualArt(current);$('tabPlaying').classList.add('selected');$('tabPlaying').setAttribute('aria-pressed','true');document.querySelectorAll('nav .tab:not(#tabPlaying)').forEach(b=>{b.classList.remove('selected');b.setAttribute('aria-pressed','false')});if(audio===localAudio&&!audio.paused)resumeVisualAudio();startVisual();ensureInlineLyrics()}$('visualOpen').onclick=openVisual;$('nowArt').onclick=openVisual;$('nowArt').onkeydown=e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();openVisual()}};$('visualClose').onclick=()=>setTab(tab);$('visualMore').onclick=()=>$('visualMoreDialog').showModal();$('visualMoreClose').onclick=()=>$('visualMoreDialog').close();function fitVisualControls(){const compact=window.innerHeight<=650||window.innerWidth<=650;const dest=$(compact?'visualMoreSound':'visualSound');for(const id of ['visualVolumeControl','visualReverbControl']){const el=$(id);if(el&&dest&&el.parentElement!==dest)dest.append(el)}}window.addEventListener('resize',()=>{fitVisualControls();if(!$('visualDialog').hidden&&!document.hidden)startVisual()});fitVisualControls();$('tabPlaying').onclick=openVisual;document.addEventListener('visibilitychange',()=>{if(document.hidden){cancelAnimationFrame(visualFrame);visualFrame=0;releaseVisualSurfaces()}else if(!$('visualDialog').hidden){if(visualArtPending)refreshVisualArt(current);startVisual()}});for(const el of [localAudio,directAudio])for(const evt of ['play','pause','seeking','seeked','loadedmetadata','ended'])el.addEventListener(evt,()=>{resetVisualClock();if(!$('visualDialog').hidden)startVisual()});$('visualPlay').onclick=()=>$('play').click();$('visualPrev').onclick=()=>step(-1);$('visualNext').onclick=()=>step(1);

function applyVolume(updateUI=true){if(updateUI&&$('visualVolume')){$('visualVolume').value=prefs.volume;$('visualVolumeLabel').textContent=Math.round(prefs.volume*100)+'%'}const v=Math.max(0,Math.min(2,Number(prefs.volume)||0));const actual=powerHold&&prefs.protectHeadphoneVolume?0:v*duckFactor*transportFade;const mixActual=globalThis.window?.relayCrossfadeActive?.()?Math.min(.8,actual):actual;localAudio.volume=visualGain?1:Math.min(1,mixActual);directAudio.volume=powerHold&&prefs.protectHeadphoneVolume?0:Math.min(1,v*duckFactor)*transportFade;if(visualGain)visualGain.gain.value=mixActual;if(!updateUI)return;const el=$('volume');if(el){el.value=v;el.title=Math.round(v*100)+'% · above 100% boosts saved audio only';}const label=$('volumeLabel');if(label)label.textContent=Math.round(v*100)+'%';}
let discovery={queries:[],tracks:[],queryCounts:{},recommendations:[]};try{const old=JSON.parse(localStorage.getItem('relay-discovery')||'null');if(old&&typeof old==='object'){discovery.queryCounts=old.queryCounts&&typeof old.queryCounts==='object'?old.queryCounts:{};discovery.recommendations=Array.isArray(old.recommendations)?old.recommendations:[];discovery.queries=Array.isArray(old.queries)?old.queries.filter(x=>typeof x==='string'):[];discovery.tracks=Array.isArray(old.tracks)?old.tracks.filter(x=>x&&typeof x.q==='string'&&x.t&&typeof x.t.id==='string').map(x=>({q:x.q,t:displayTrack(x.t)})):[]}}catch{};
function saveDiscovery(){try{localStorage.setItem('relay-discovery',JSON.stringify(discovery))}catch{}}
function rememberSearch(q){const key=q.trim().toLowerCase();discovery.queryCounts[key]=(Number(discovery.queryCounts[key])||0)+1;discovery.queries=[q,...discovery.queries.filter(x=>x.toLowerCase()!==q.toLowerCase())].slice(0,8);saveDiscovery()}
function rememberResults(q,tracks){tracks=tracks.filter(musicCandidate);if(tracks.length&&!nonMusicQuery(q))rememberSearch(q);discovery.tracks=[...tracks.slice(0,12).map(t=>({q,t})),...discovery.tracks.filter(x=>x.q!==q)].slice(0,60);saveDiscovery()}
function favoriteChannels(stats,limit=4){const groups=new Map();for(const [key,t] of Object.entries(stats?.tracks||{})){const id=key.replace(/^track:/,'').replace(/^yt-/,'');const name=String(t.artist||'').trim();if(!/^[A-Za-z0-9_-]{11}$/.test(id)||!name||/^(youtube|unknown artist|imported audio)$/i.test(name)||!(t.ms>0))continue;const channel=String(t.channelId||'');const k=name.toLowerCase();let row=groups.get(k);if(!row){row={name,id,channel,ms:0,anchor:0};groups.set(k,row)}row.ms+=t.ms;if(t.ms>row.anchor){row.id=id;row.channel=channel;row.anchor=t.ms}}return [...groups.values()].sort((a,b)=>b.ms-a.ms||a.name.localeCompare(b.name)).slice(0,limit)}
function nonMusicQuery(q){return /\b(podcast|interview|tutorial|walkthrough|gameplay|vlog|reaction|commentary|documentary|news|review|trailer|unboxing|behind the scenes|how to|highlights|explained|episode|tier list|prank|game review|analysis|livestream|shorts|challenge|compilation of memes|funny moments)\b/i.test(String(q||''))}
function musicCandidate(t){if(!t)return false;const title=String(t.title||''),artist=String(t.artist||''),category=String(t.musicCategory||'').trim().toLowerCase();if(nonMusicQuery(title))return false;if(category&&category!=='music'&&category!=='10')return false;return !!t.musicTrack||category==='music'||category==='10'||!!t.license||/ - topic$/i.test(artist)||/\b(music|song|songs|lyrics|lyric|remix|remixes|nightcore|phonk|lofi|lo-fi|instrumental|soundtrack|ost|album|beats|beat|playlist|mix|mashup|sped up|slowed|reverb|official audio|live performance|cover|karaoke|dj set|techno|electronic|jazz|hip hop|classical|rap|edm|metal|acoustic|synthwave|drum and bass)\b/i.test(title+' '+artist)}
function musicGroups(groups){return groups.filter(Boolean).map(g=>g.filter(x=>musicCandidate(x.t)))}
function recommendationTrack(x){return {id:'yt-'+x.id,youtubeId:x.id,title:x.title,artist:x.artist,channelId:x.channelId||'',art:safeUrl(x.art),source:'https://www.youtube.com/watch?v='+x.id,provider:'YouTube',duration:x.duration||0,published:x.published||'',musicCategory:x.musicCategory||'',musicTrack:!!x.musicTrack,size:0,local:false}}
let recommendationController=null, freshRecommendations=discovery.recommendations, recommendationStatus='',recommendationRound=0;
function diverseRecommendations(groups,limit=12,blocked=new Set()){
 const output=[],seen=new Set(blocked),counts=new Map(),queues=groups.map(g=>g.slice());
 while(output.length<limit&&queues.some(g=>g.length))for(const group of queues){while(group.length&&output.length<limit){const item=group.shift(),t=item.t;if(!t||!t.id||seen.has(t.id))continue;const artist=String(t.artist||t.channelId||'Unknown').trim().toLowerCase();if((counts.get(artist)||0)>=2)continue;seen.add(t.id);counts.set(artist,(counts.get(artist)||0)+1);output.push(item);break}}
 return output;
}
function recommendationDate(t,now=Date.now()){const v=Date.parse(t.published||'');if(!Number.isFinite(v)||v>now)return 'Date unknown';return (now-v<=7*86400000?'New · ':'')+new Date(v).toISOString().slice(0,10)}
function interestSeeds(stats,downloads,history,queries,counts){const m=new Map();const add=(name,score)=>{name=String(name||'').trim();if(!name||/^(youtube|unknown artist|imported audio)$/i.test(name))return;const k=name.toLowerCase();const old=m.get(k)||{name,score:0};old.score+=score;m.set(k,old)};for(const t of Object.values(stats?.tracks||{}))add(t.artist,30*Math.log1p(t.plays||0)+15*Math.log1p((t.ms||0)/60000));for(const d of downloads)add(d.track?.artist,25);for(const h of Object.values(history))if(h.favorite)add(h.track?.artist,10);for(const q of queries)add(q,20*Math.log1p(counts[q.toLowerCase()]||1));return [...m.values()].sort((a,b)=>b.score-a.score).map(x=>x.name)}
function familiarRecommendations(stats,history,downloads){const saved=new Map(downloads.map(x=>[x.id,x.track]));return Object.entries(stats?.tracks||{}).filter(([,v])=>v.plays>0).sort((a,b)=>b[1].plays-a[1].plays||b[1].ms-a[1].ms).map(([key,v])=>{const id=key.replace(/^track:/,'');const t=history[id]?.track||saved.get(id);return t?{t,q:'Frequently played · '+v.plays+' plays'}:null}).filter(Boolean).slice(0,12)}
async function fetchRecommendations(q=''){
 if(!prefs.recommendations)return;
 recommendationController?.abort();const c=new AbortController();recommendationController=c;recommendationStatus='Finding a mix of music…';renderRecommendations();
 const favorites=favoriteChannels(listenStats).filter(x=>!nonMusicQuery(x.name)), ranked=interestSeeds(listenStats,cached.filter(x=>musicCandidate(x.track)),Object.fromEntries(Object.entries(library).filter(([,x])=>musicCandidate(x.track))),discovery.queries.filter(q=>!nonMusicQuery(q)&&discovery.tracks.some(x=>x.q===q&&musicCandidate(x.t))),discovery.queryCounts),round=recommendationRound++,seedPool=[...new Set([q,...ranked].filter(x=>x&&!nonMusicQuery(x)))];
 const starred=Object.values(library).filter(e=>e?.favorite&&e.track?.artist&&musicCandidate(e.track)&&!nonMusicQuery(e.track.artist)).sort((a,b)=>(b.played||0)-(a.played||0));
 if(starred.length){const artist=starred[round%starred.length].track.artist;if(!seedPool.includes(artist))seedPool.splice(q?1:0,0,artist)}
 const seeds=seedPool.length?Array.from({length:Math.min(4,seedPool.length)},(_,i)=>seedPool[(round+i)%seedPool.length]):['Focus music','Electronic instrumental','Lo-fi study mix'];
 const seen=new Set([...Object.keys(listenStats.tracks||{}).map(k=>k.replace(/^track:/,'')),...cached.map(x=>x.id)]),web=standaloneWeb||$('searchSource').value==='openverse';
 const get=async(url)=>{try{const r=await fetch(url,{signal:c.signal,cache:'no-store'});if(!r.ok)return [];return (await r.json()).results||[]}catch(e){return []}};
 const searchJobs=seeds.map(seed=>async()=>{if(web){const url=new URL('https://api.openverse.org/v1/audio/');url.search=new URLSearchParams({q:seed,category:'music',page_size:'20'});return (await get(url)).map(normalize).filter(t=>t.url&&licensed.has(t.license)).map(t=>({q:'Related to '+seed,t}))}const rows=(await get('/api/search?limit=24&q='+encodeURIComponent(seed+' music'))).filter(x=>validVideoId(x.id));const offset=rows.length?round%rows.length:0;return [...rows.slice(offset),...rows.slice(0,offset)].map(x=>({q:'Related to '+seed,t:recommendationTrack(x)}))});
 const favoriteJobs=web?[]:favorites.slice(0,2).map(channel=>async()=>(await get('/api/channel-latest?video='+encodeURIComponent(channel.id))).filter(x=>validVideoId(x.id)).map(x=>({q:'Latest uploads · '+channel.name,t:recommendationTrack(x)})));
 const jobs=[...searchJobs,...favoriteJobs],groups=Array(jobs.length);let cursor=0;await Promise.all(Array.from({length:2},async()=>{while(cursor<jobs.length&&!c.signal.aborted){const i=cursor++;groups[i]=await jobs[i]();
 if(c===recommendationController&&!c.signal.aborted&&groups.filter(Boolean).length===1){
 const first=diverseRecommendations(musicGroups(groups.filter(Boolean)),20,seen);if(first.length){freshRecommendations=first;renderRecommendations()}}
}}));if(c!==recommendationController||c.signal.aborted)return;
 const next=diverseRecommendations(musicGroups(groups),30,seen);if(next.length){freshRecommendations=next;discovery.recommendations=next;saveDiscovery()}recommendationStatus=next.length?'Based on searches, downloads and listening':'No fresh results · showing saved suggestions';renderRecommendations();if(!web&&next.length)enrichRecommendations(c,next);
}
async function enrichRecommendations(controller,rows){const candidates=rows.filter(({t})=>validVideoId(t.youtubeId)&&(!t.published||!t.duration)).slice(0,6);for(const {t} of candidates){if(controller!==recommendationController||controller.signal.aborted)return;try{const res=await fetch('/api/video-metadata?video='+encodeURIComponent(t.youtubeId),{signal:controller.signal});if(!res.ok)continue;const j=await res.json();if(controller!==recommendationController||controller.signal.aborted)return;if(j.published)t.published=j.published;if(j.duration)t.duration=j.duration;if(j.musicCategory)t.musicCategory=j.musicCategory;if(j.musicTrack)t.musicTrack=true;saveDiscovery();renderRecommendations()}catch{}}}
function forgottenTracks(stats,history,downloads,now=Date.now()){
 const saved=new Map(downloads.map(x=>[x.id,x.track]));
 const items=[];
 for(const id of new Set([...Object.keys(history),...saved.keys()])){
    const entry=history[id],t=saved.get(id)||entry?.track,h=stats.tracks['track:'+id];
    if(!t||!(entry?.favorite||h?.plays>=3))continue;
    const last=Math.max(Number(entry?.played)||0,Date.parse((h?.lastHeard||'')+'T00:00:00')||0);
    if(!last||now-last<14*86400000)continue;
    items.push({t,last,q:'Forgotten favourite · '+Math.floor((now-last)/86400000)+' days ago'})
 }
 return items.sort((a,b)=>a.last-b.last).slice(0,6)
}
function renderRecommendations(){const panel=$('recommendations');panel.hidden=!prefs.recommendations||tab!=='search';if(panel.hidden)return;const listSection=$('listSection');if(searchTerm){if(listSection.nextElementSibling!==panel)listSection.after(panel)}else if(panel.nextElementSibling!==listSection)listSection.before(panel);const chips=$('suggestions'), cards=$('suggestedTracks');chips.replaceChildren();cards.replaceChildren();const ideas=[...new Set([...favoriteChannels(typeof listenStats==='undefined'?{}:listenStats).map(x=>x.name+' music'),...discovery.queries.filter(q=>q!==searchTerm&&!nonMusicQuery(q)&&discovery.tracks.some(x=>x.q===q&&musicCandidate(x.t))),...(searchTerm?[searchTerm+' mix',...results.slice(0,2).map(t=>t.artist+' music')]:['Focus music','Lo-fi study mix','Instrumental jazz'])])].slice(0,6);for(const q of ideas){const b=button('Search '+q,q,()=>search(q));chips.append(b)}const visible=new Set(results.map(t=>t.id)), seen=new Set();const terms=searchTerm.toLowerCase().split(/\s+/).filter(x=>x.length>2);$('recommendStatus').textContent=recommendationStatus||'';const familiar=familiarRecommendations(listenStats,library,cached);const recent=freshRecommendations.filter(x=>recommendationDate(x.t).startsWith('New'));const older=freshRecommendations.filter(x=>!recommendationDate(x.t).startsWith('New'));const forgotten=forgottenTracks(listenStats,library,cached).filter(x=>!visible.has(x.t.id));const ranked=[...forgotten.slice(0,3),...diverseRecommendations(musicGroups([recent,older,familiar,discovery.tracks.slice().sort((a,b)=>terms.filter(x=>(b.q+' '+b.t.title).toLowerCase().includes(x)).length-terms.filter(x=>(a.q+' '+a.t.title).toLowerCase().includes(x)).length)]),12,visible)];const picks=typeof mixPicks==='function'?mixPicks(ranked,forgotten,recent,familiar):ranked;for(const {t,q} of picks){if((typeof eligible520==='function'?!eligible520(t):!musicCandidate(t))||visible.has(t.id)||seen.has(t.id)||seen.size>=12)continue;seen.add(t.id);const item=document.createElement('button');item.className='recommend-card';const art=document.createElement('div');art.className='cover';cover(art,t);const info=document.createElement('div');info.className='recommend-info';const label=document.createElement('span');label.className='recommend-title';label.textContent=t.title;info.append(label);const reason=document.createElement('small');reason.className='recommend-reason';reason.textContent=[t.artist||'Unknown artist',t.duration?fmt(t.duration):'',t.published?recommendationDate(t):''].filter(x=>x&&x!=='Date unknown').join(' · ');const why=document.createElement('small');why.className='recommend-reason';why.textContent=q;info.append(reason,why);item.append(art,info);item.title=t.title+' — '+reason.textContent;bindAudioWarm(item,t);item.onclick=()=>{queue=[t,...picks.map(x=>x.t).filter(x=>x.id!==t.id&&eligible520(x))];choose(t)};const wrap=document.createElement('div');wrap.className='recommend-video-wrap';wrap.append(item);if(validVideoId(t.youtubeId))wrap.append(button('Watch inside Relay','Video',()=>openVideo(t)));cards.append(wrap)}}
window.relayMiniState=()=>({accent:getComputedStyle(document.documentElement).getPropertyValue('--accent').trim(),title:current?.title||'Nothing playing',playing:!audio.paused,repeatOne:!!prefs.repeatOne,volume:Math.round(prefs.volume*100),art:current?.art||"",progress:trackDuration()?Math.max(0,Math.min(1,audio.currentTime/trackDuration())):0,position:fmt(audio.currentTime),duration:trackDuration()?fmt(trackDuration()):'LIVE'});
window.relayMiniCommand=(cmd,value)=>{if(cmd==='toggle')$('play').click();if(cmd==='stop'){cancelRouteResume();closeVideo();audio.pause();if(liveId){audio.removeAttribute('src');audio.load();liveId=null;loadedId=null;updatePlayer()}else if(Number.isFinite(audio.duration))audio.currentTime=0;savePosition(true)}if(cmd==='prev')step(-1);if(cmd==='next')step(1);if(cmd==='repeat')toggleRepeat();if(cmd==='volume'){prefs.volume=Math.max(0,Math.min(2,Number(value)/100));applyVolume();persist()}return window.relayMiniState()};
$('recommendRefresh').onclick=()=>fetchRecommendations(searchTerm);
$('recommendSetting').checked=!!prefs.recommendations; // Use cached recommendations on startup. Refresh on demand.
$('recommendSetting').onchange=()=>{prefs.recommendations=$('recommendSetting').checked;persist();if(!prefs.recommendations){recommendationController?.abort();freshRecommendations=[];}render();if(prefs.recommendations)fetchRecommendations();};
$('miniOpen').onclick=()=>{if(window.pywebview?.api?.show_mini)window.pywebview.api.show_mini();else toast('Mini player is available in Relay Desktop.')};

// 5.5 Studio features
function trackDuration(){return Number.isFinite(audio.duration)&&audio.duration>0?audio.duration:Math.max(0,Number(current?.duration)||0)}
function canSeek(){return Number.isFinite(audio.duration)&&audio.duration>0&&(!liveId||audio.seekable.length>0)}
let normalGain,room,roomWet,roomDry,roomFilter,trackLevel=1;
const measuredLevels=new Map();let levelGeneration=0;
function setupEffects(){normalGain=visualContext.createGain();normalGain.gain.value=prefs.normalize?trackLevel:1;room=visualContext.createConvolver();room.normalize=false;roomWet=visualContext.createGain();roomDry=visualContext.createGain();roomFilter=visualContext.createBiquadFilter();roomFilter.type='lowpass';roomFilter.frequency.value=3400;roomFilter.Q.value=.5;const sr=visualContext.sampleRate,impulse=visualContext.createBuffer(2,Math.ceil(sr*.51),sr);for(let c=0;c<2;c++){const b=impulse.getChannelData(c);for(const [ms,amp] of [[76,.27],[143,.18],[219,.12],[337,.08],[491,.05]]){const i=Math.round(sr*(ms+(c?5:0))/1000);if(i<b.length)b[i]=amp}}room.buffer=impulse;applyRoomMix(true)}
let roomConnected=false;function updateRoomRoute(){if(!normalGain||!roomFilter)return;const enabled=Number(prefs.reverb)>0.001;if(enabled&&!roomConnected){normalGain.connect(roomFilter);roomConnected=true}else if(!enabled&&roomConnected){normalGain.disconnect(roomFilter);roomConnected=false}}
function applyRoomMix(immediate=false){if(!roomWet)return;updateRoomRoute();const wet=Math.max(0,Math.min(1,Number(prefs.reverb)||0)),now=visualContext.currentTime;for(const [node,value] of [[roomWet,.6*wet],[roomDry,1-.36*wet]]){if(immediate)node.gain.value=value;else node.gain.setTargetAtTime(value,now,.045)}}
function applyTrackLevel(){if(normalGain)normalGain.gain.setTargetAtTime(prefs.normalize?trackLevel:1,visualContext.currentTime,.025)}
function pcmLevel(buffer){const block=Math.max(1,Math.round(buffer.sampleRate*.25)),channels=buffer.numberOfChannels,n=Math.min(buffer.length,buffer.sampleRate*30);let peak=0,energy=0,active=0;const data=Array.from({length:channels},(_,i)=>buffer.getChannelData(i));for(let i=0;i<n;i+=block){let sum=0,count=0;for(let j=i;j<Math.min(n,i+block);j++)for(const c of data){const x=c[j];peak=Math.max(peak,Math.abs(x));sum+=x*x;count++}if(count&&sum/count>.0001){energy+=sum/count;active++}}return active&&peak?Math.max(.25,Math.min(2,.14/Math.sqrt(energy/active),.94/peak)):1}
async function measureTrackLevel(t,entry){const blob=entry?.blob,key=t.id+':'+(blob?.size||t.size||0)+':'+(t.date||'');if(measuredLevels.has(key))return measuredLevels.get(key);let gain=1;const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),2400);try{if(!standaloneWeb){let data=blob?.slice(0,8*1024*1024);if(!data&&(t.disk||entry?.native)){const r=await fetch(entry?.native?nativeUrl(entry.id):'/api/local-audio?id='+encodeURIComponent(t.id),{headers:{Range:'bytes=0-8388607'},signal:controller.signal});if(!r.ok||r.status!==206)throw Error('No bounded audio sample');data=await r.blob()}if(!data)return 1;const r=await fetch('/api/track-level',{method:'POST',headers:{'Content-Type':'application/octet-stream'},body:data,signal:controller.signal});if(!r.ok)throw Error('Audio analysis unavailable');gain=Number((await r.json()).gain)||1}else if(blob&&blob.size<=12*1024*1024&&Number(t.duration)>0&&Number(t.duration)<=900){const AC=window.OfflineAudioContext||window.webkitOfflineAudioContext;if(AC){const ctx=new AC(1,1,8000);gain=pcmLevel(await ctx.decodeAudioData(await blob.arrayBuffer()))}}}catch{}finally{clearTimeout(timer)}gain=Math.max(.25,Math.min(2,gain));if(gain!==1){if(measuredLevels.size>=500)measuredLevels.delete(measuredLevels.keys().next().value);measuredLevels.set(key,gain)}return gain}
function startLeveledAudio(t,entry,autoplay){const generation=++levelGeneration,token=playToken,el=audio,source=el.getAttribute('src');trackLevel=1;applyTrackLevel();if(!prefs.normalize||el!==localAudio){if(autoplay)playAudio();return}let settled=false;const finish=gain=>{if(settled)return;settled=true;if(generation!==levelGeneration||token!==playToken||el!==audio||source!==el.getAttribute('src')||current?.id!==t.id)return;if(!el.paused)return;trackLevel=gain;applyTrackLevel();if(autoplay)playAudio()};setTimeout(()=>finish(1),2600);measureTrackLevel(t,entry).then(finish,()=>finish(1))}
function daylightAccent(rgb){
 // Preserve hue, then constrain luminance against the light glass surfaces.
 const lo=Math.min(...rgb),range=Math.max(...rgb)-lo;
 if(range<23)return [0,105,91];
 const color=rgb.map(c=>9+(c-lo)*191/range);
 const linear=v=>v<=10.314?v/3294.6:Math.pow((v+14.025)/269.025,2.4);
 while(.2126*linear(color[0])+.7152*linear(color[1])+.0722*linear(color[2])>.108){
  for(let i=0;i<3;i++)color[i]*=.96;
 }
 return color.map(Math.round);
}
let frameTintKey='';
function syncFrame(rgb,light){
 const bridge=window.pywebview?.api;if(!bridge?.tint_frame)return;
 const key=rgb.join(',')+light;if(frameTintKey===key)return;
 frameTintKey=key;Promise.resolve(bridge.tint_frame(rgb,light)).catch(()=>{frameTintKey=''});
}
window.addEventListener('pywebviewready',()=>applyTheme());
function applyTheme(skipFrame=false){const rgb=visualColor.map(v=>Math.max(45,Math.min(240,v)));const accent=document.documentElement.classList?.contains("relay-light")?daylightAccent(rgb):rgb.map(v=>Math.round(v*.65+90));document.documentElement.style.setProperty('--accent',`rgb(${accent.join(',')})`);document.documentElement.style.setProperty('--song-rgb',rgb.join(','));document.documentElement.style.setProperty('--accent-rgb',accent.join(','));if(skipFrame!==true)syncFrame(rgb,!!document.documentElement.classList?.contains('relay-light'))}
const libraryFilters={offline:'',local:''};
function organizedTracks(){let rows=tab==='local'?localTracks.map(t=>displayTrack(t)).filter(Boolean):cached.map(displayEntry).filter(Boolean);const terms=(libraryFilters[tab]||'').toLocaleLowerCase().trim().split(/\s+/).filter(Boolean);if(terms.length)rows=rows.filter(t=>terms.every(x=>[t.title,t.artist,t.album,t.folder,t.date].join(' ').toLocaleLowerCase().includes(x)));if(tab==='local')return rows.sort((a,b)=>a.title.localeCompare(b.title));const field=$('groupField')?.value||'all',group=$('groupValue')?.value||'';if(field!=='all'&&group)rows=rows.filter(t=>field==='playlists'?(t.playlists||[]).includes(group):String(t[field]||'Unknown')===group);const order=field==='playlists'&&group?importedOrders[group]:null;if(Array.isArray(order)){const byId=new Map(rows.map(t=>[t.id,t]));return [...order.map(id=>byId.get(id)).filter(Boolean),...rows.filter(t=>!order.includes(t.id))]}const sort=$('sortLibrary')?.value||'recent';return rows.sort((a,b)=>sort==='recent'?(getCached(b.id)?.used||0)-(getCached(a.id)?.used||0):String(a[sort]||'').localeCompare(String(b[sort]||'')))}
function updateGroups(){const field=$('groupField').value,sel=$('groupValue');const prior=sel.value;sel.replaceChildren(new Option('All groups',''));if(field!=='all'){const values=new Set([...cached.map(displayEntry).filter(Boolean).flatMap(t=>field==='playlists'?t.playlists:[String(t[field]||'Unknown')]),...(field==='folder'||field==='playlists'?groupNames[field]:[])]);for(const v of [...values].sort())sel.add(new Option(v,v));sel.value=[...values].includes(prior)?prior:''}render()}
$('groupField').onchange=updateGroups;$('groupValue').onchange=$('sortLibrary').onchange=render;
$('tabOffline').addEventListener('click',updateGroups);
let editingTrack=null;function editTrack(t){const entry=getCached(t.id);if(!entry)return;editingTrack=t.id;for(const k of ['title','artist','album','date'])$('edit-'+k).value=entry.track[k]||'';$('trackEditDialog').showModal()}
$('editTrackForm').onsubmit=async e=>{e.preventDefault();const entry=getCached(editingTrack);if(!entry)return;const updated={...entry.track};for(const k of ['title','artist','album','date'])updated[k]=$('edit-'+k).value.trim();try{await updateStore({put:{...entry,track:updated}});remember(updated);if(current?.id===updated.id)setCurrent(updated);$('trackEditDialog').close();updateGroups()}catch(e){toast(e.message)}};
async function readTags(file,pictureOnly=false){const out={};try{const bytes=new Uint8Array(await file.slice(0,Math.min(file.size,(pictureOnly?4:1)*1024*1024)).arrayBuffer());if(String.fromCharCode(...bytes.slice(0,3))!=='ID3')return out;const ver=bytes[3];if(ver!==3&&ver!==4)return out;const view=new DataView(bytes.buffer);const sync=(i)=>((bytes[i]&127)<<21)|((bytes[i+1]&127)<<14)|((bytes[i+2]&127)<<7)|(bytes[i+3]&127);let i=10,end=Math.min(bytes.length,10+sync(6));if(bytes[5]&0xc0)return out;const fields={TIT2:'title',TPE1:'artist',TALB:'album',TYER:'date',TDRC:'date'};while(i+10<=end){const id=String.fromCharCode(...bytes.slice(i,i+4)),n=ver===4?sync(i+4):view.getUint32(i+4);if(!/^[A-Z0-9]{4}$/.test(id)||n<=0||i+10+n>end)break;if(id==='APIC'&&(pictureOnly||n<250000)){const start=i+10,e=bytes[start];let a=start+1;while(a<start+n&&bytes[a]!==0)a++;const mime=new TextDecoder().decode(bytes.slice(start+1,a));let b=a+2;if(e===0||e===3){while(b<start+n&&bytes[b]!==0)b++;b++}else{while(b+1<start+n&&(bytes[b]!==0||bytes[b+1]!==0))b+=2;b+=2}if(/^image\/(jpeg|png|webp)$/.test(mime)&&b<start+n){if(pictureOnly)return {picture:new Blob([bytes.subarray(b,start+n)],{type:mime})};let binary='';for(let k=b;k<start+n;k++)binary+=String.fromCharCode(bytes[k]);out.art='data:'+mime+';base64,'+btoa(binary)}}if(id==='USLT'&&n<100000){const e=bytes[i+10],enc=['windows-1252','utf-16','utf-16be','utf-8'][e];if(enc){let b=i+14;if(e===0||e===3){while(b<i+10+n&&bytes[b]!==0)b++;b++}else{while(b+1<i+10+n&&(bytes[b]!==0||bytes[b+1]!==0))b+=2;b+=2}out.lyrics=new TextDecoder(enc).decode(bytes.slice(b,i+10+n)).replace(/\0/g,'').trim()}}if(fields[id]){const e=bytes[i+10];const enc=['windows-1252','utf-16','utf-16be','utf-8'][e];if(enc)out[fields[id]]=new TextDecoder(enc).decode(bytes.slice(i+11,i+10+n)).replace(/\0/g,'').trim()}i+=10+n}}catch{}return out}
$('scanFolder').onchange=async e=>{const all=[...e.target.files];const lyrics=new Map(all.filter(f=>/\.lrc$/i.test(f.name)).map(f=>[(f.webkitRelativePath||f.name).replace(/\.lrc$/i,''),f]));const files=all.filter(f=>/\.(mp3|m4a|aac|wav|flac|opus|ogg|webm|aiff)$/i.test(f.name));let n=0;for(const file of files){if(await importFile(file,false)){n++;const l=lyrics.get((file.webkitRelativePath||file.name).replace(/\.[^.]+$/,''));if(l&&l.size<200000){const id='local-'+encodeURIComponent(file.webkitRelativePath||file.name)+'-'+file.size+'-'+file.lastModified;lyricBook[id]=await l.text()}}}try{localStorage.setItem('relay-lyrics',JSON.stringify(lyricBook))}catch{}setTab('offline');updateGroups();toast(`Imported ${n} of ${files.length} audio files`);e.target.value=''};
$('normalizeAudio').checked=!!prefs.normalize;$('normalizeAudio').onchange=e=>{prefs.normalize=e.target.checked;applyTrackLevel();persist()};$('reverbAmount').value=prefs.reverb||0;$('reverbLabel').textContent=Math.round((prefs.reverb||0)*100)+'%';function setReverb(value){prefs.reverb=Math.max(0,Math.min(1,Number(value)||0));for(const id of ['reverbAmount','barReverb'])if($(id))$(id).value=prefs.reverb;for(const id of ['reverbLabel','barReverbLabel'])if($(id))$(id).textContent=Math.round(prefs.reverb*100)+'%';applyRoomMix();persist()}$('reverbAmount').oninput=e=>setReverb(e.target.value);if($('barReverb')){$('barReverb').value=prefs.reverb||0;$('barReverbLabel').textContent=Math.round((prefs.reverb||0)*100)+'%';$('barReverb').oninput=e=>setReverb(e.target.value);}$('visualVolume').oninput=e=>{prefs.volume=Number(e.target.value);applyVolume();persist()};$('visualSave').onclick=()=>$('saveNow').click();$('visualFavorite').onclick=()=>$('favoriteNow').click();$('visualBack').onclick=()=>seekBy(-30);$('visualForward').onclick=()=>seekBy(30);
let lyricBook={},lyricSources={};try{lyricBook=JSON.parse(localStorage.getItem('relay-lyrics')||'{}');lyricSources=JSON.parse(localStorage.getItem('relay-lyric-sources')||'{}')}catch{}function hasLyricText(content){return String(content||'').split(/\r?\n/).some(row=>row.replace(/\[[^\]]*\]/g,'').trim().length>0)}
let lyricShiftSec=0;
function lyricShift(id){
 try{return Math.min(10,Math.max(-10,Number(localStorage.getItem('relay-timing:'+id))||0))}catch{return 0}
}
function lyricTimingLabel(){
 const v=lyricShift(current?.id);
 $('lyricTiming').textContent=(v>0?'+':'')+v.toFixed(1)+' s'
}
function adjustLyrics(delta){
 if(!current)return;
 try{const n=delta?Math.min(10,Math.max(-10,lyricShift(current.id)+delta)):0;
   localStorage.setItem('relay-timing:'+current.id,n.toFixed(1))
 }catch{return toast('Could not save lyric timing')}
 lyricShiftSec=lyricShift(current.id);lyricTimingLabel();renderTimedLyrics()
}
function openLyricDraft(t,text,previous,ai){
 if(!t)return;
 const box=$('lyricDraft'),body=$('draftBody'),help=$('draftHelp');
 $('draftTitle').textContent=ai?'Review AI lyrics':'Edit lyrics';$('draftSong').textContent=t.title;
 body.value=text;help.textContent=ai?'Check the wording and timing. Save to replace the current lyrics.':'Use [minutes:seconds] at the start of each line.';
 $('draftSave').onclick=()=>{
  if((lyricBook[t.id]||t.lyrics||'')!==previous){help.textContent='The saved lyrics changed. Copy your edits and reopen the editor.';return}
  if(!hasLyricText(body.value)){help.textContent='Enter lyrics before saving.';return}
  const book={...lyricBook,[t.id]:body.value};
  try{localStorage.setItem('relay-lyrics',JSON.stringify(book))}catch{help.textContent='Not enough local storage. Your saved lyrics are unchanged.';return}
  lyricBook=book;lyricSources[t.id]=ai&&body.value===text?'AI lyrics · reviewed':'Edited lyrics';
  try{localStorage.setItem('relay-lyric-sources',JSON.stringify(lyricSources))}catch{}
  box.close();if(current?.id===t.id){refreshLyrics();$('captionStatus').textContent=lyricSources[t.id];updateCaptionControls()}
 };
 $('draftCancel').onclick=()=>box.close();box.showModal()
}
$('correctLyrics').onclick=()=>{if(current){const text=lyricBook[current.id]||current.lyrics||'';openLyricDraft(current,text,text,false)}};
$('lyricEarlier').onclick=()=>adjustLyrics(-.1);$('lyricLater').onclick=()=>adjustLyrics(.1);$('lyricReset').onclick=()=>adjustLyrics(0);
function refreshLyrics(){lyricShiftSec=lyricShift(current?.id);lyricTimingLabel();const stored=current&&(lyricBook[current.id]||current.lyrics)||'';const content=typeof stored==='string'?stored:'';const available=hasLyricText(content);const el=$('lyricsText');if(el)el.textContent=available?content:'';timedLyrics=[];const panel=$('inlineLyricsPanel');if(panel)panel.hidden=!available||prefs.showLyrics===false;$('lyricsCurrent').textContent='';$('inlineLyric').textContent='';$('inlineLyricNext').textContent='';if($('inlineLyricPrev'))$('inlineLyricPrev').textContent='';if(!available){refreshReader('');return}for(const row of content.split(/\r?\n/)){const matches=[...row.matchAll(/\[(\d+):(\d+(?:\.\d+)?)\]/g)];for(const m of matches)timedLyrics.push({time:Number(m[1])*60+Number(m[2]),text:row.replace(/\[[^\]]+\]/g,'').trim()})}timedLyrics.sort((a,b)=>a.time-b.time);refreshReader(content);if(!timedLyrics.length)$('inlineLyric').textContent=content.split(/\r?\n/).map(row=>row.replace(/^\[[^\]]*\]\s*/g,'').trim()).filter(Boolean).slice(0,3).join('\n');renderTimedLyrics()}
let timedLyrics=[];function setFloatingLyric(el,text,animate=true,key=text){
 if(!el)return;const changed=el.textContent!==text||el._relayLyricKey!==key;if(!changed)return;
 el._relayLyricKey=key;el.getAnimations?.({subtree:true}).forEach(a=>a.cancel());el.textContent=text;
 const reduced=(typeof prefs!=='undefined'&&!!prefs.reduceMotion)||!!window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
 if(!animate||!text||reduced||typeof el.animate!=='function')return;
 // A timed cue is one complete phrase. Keep it sharp from the first frame.
 if(el.id==='inlineLyric'){
  el.animate([{transform:'translateY(3px) scale(.985)'},{transform:'none'}],
             {duration:150,easing:'cubic-bezier(.2,.75,.2,1)'});
 }else{
  el.animate([{opacity:.32},{opacity:.55}],{duration:150,easing:'ease-out'});
 }
}function renderTimedLyrics(){if(!timedLyrics.length)return;let lo=0,hi=timedLyrics.length;while(lo<hi){const mid=(lo+hi)>>1;if(timedLyrics[mid].time+(typeof lyricShiftSec==="number"?lyricShiftSec:0)<=audio.currentTime)lo=mid+1;else hi=mid}const i=lo,line=timedLyrics[i-1],next=timedLyrics[i],previous=timedLyrics[i-2];const text=line?.text||'';if($('lyricsCurrent').textContent!==text)$('lyricsCurrent').textContent=text;if(prefs.showLyrics===false)return;if(readingLyrics()){highlightVerse(i-1);return}setFloatingLyric($('inlineLyric'),text,true,line?.time??-1);setFloatingLyric($('inlineLyricNext'),next?.text||'',true,next?.time??-1);setFloatingLyric($('inlineLyricPrev'),previous?.text||'',true,previous?.time??-1)}for(const e of [localAudio,directAudio]){e.addEventListener('timeupdate',renderTimedLyrics);e.addEventListener('seeked',renderTimedLyrics);}$('lyricsOpen').onclick=()=>{refreshLyrics();$('captionStatus').textContent=lyricSources[current?.id]||'';$('fetchCaptions').disabled=!current?.youtubeId||standaloneWeb;$('lyricsDialog').showModal();updateCaptionControls();if(current?.youtubeId&&!standaloneWeb&&!lyricBook[current.id]&&!current.lyrics)loadCaptions(false)};$('lyricsImport').onchange=async e=>{if(!current||!e.target.files[0])return;const id=current.id, file=e.target.files[0];if(file.size>200000)return toast('Lyrics file too large');lyricBook[id]=await file.text();lyricSources[id]='Imported lyrics';try{localStorage.setItem('relay-lyrics',JSON.stringify(lyricBook));localStorage.setItem('relay-lyric-sources',JSON.stringify(lyricSources))}catch{}refreshLyrics();e.target.value=''};
attachScrub('seek','elapsed');attachScrub('visualSeek','visualTime');
let groupNames={folder:[],playlists:[]};try{const stored=JSON.parse(localStorage.getItem('relay-groups')||'{}');for(const k of ['folder','playlists'])if(Array.isArray(stored[k]))groupNames[k]=stored[k].filter(x=>typeof x==='string')}catch{};
let groupTrack=null,groupTracks=[],groupKind='playlists';
function groupPatch(track,kind,picked,bulk){return {...track,[kind]:kind==='folder'?(picked[0]||''):bulk?[...new Set([...(track.playlists||[]),...picked])]:picked}}
function openBulkGroup(ids){const valid=[...new Set(ids)].filter(id=>getCached(id)&&!jobFor(id));if(!valid.length){toast('No available saved songs selected');return}groupTracks=valid;groupTrack=null;groupKind='playlists';$('groupTitle').textContent=`Add ${valid.length} songs to playlists`;$('newGroupName').value='';$('applyGroups').hidden=false;showGroupChoices();$('groupDialog').showModal()}
function groupHeading(){return groupTracks.length?`${groupKind==='folder'?'Move':'Add'} ${groupTracks.length} songs ${groupKind==='folder'?'to folder':'to playlists'}`:(groupTrack?'Add to ':'Create ')+(groupKind==='folder'?'folder':'playlist')}function namesFor(k){return [...new Set([...groupNames[k],...cached.flatMap(e=>k==='folder'?[e.track.folder||'']:e.track.playlists||[])])].filter(Boolean).sort((a,b)=>a.localeCompare(b))}
function showGroupChoices(){const el=$('groupChoices');el.replaceChildren();if(!groupTrack&&!groupTracks.length)return;const track=groupTracks.length?{}:getCached(groupTrack)?.track;if(!track)return;for(const name of namesFor(groupKind)){const lab=document.createElement('label'),box=document.createElement('input');box.type=groupKind==='folder'?'radio':'checkbox';box.name='groupChoice';box.value=name;box.checked=groupKind==='folder'?track.folder===name:(track.playlists||[]).includes(name);lab.append(box,document.createTextNode(name));el.append(lab)}if(groupKind==='folder'){const lab=document.createElement('label'),box=document.createElement('input');box.type='radio';box.name='groupChoice';box.value='';box.checked=!groupTracks.length&&!track.folder;lab.append(box,document.createTextNode('No folder'));el.append(lab)}}
function openGroup(kind,t=null){groupKind=kind;groupTracks=[];groupTrack=t?.id||null;$('groupTitle').textContent=(groupTrack?'Add to ':'Create ')+(kind==='folder'?'folder':'playlist');$('newGroupName').value='';$('applyGroups').hidden=!groupTrack;showGroupChoices();$('groupDialog').showModal()}
function chooseGroup(t){if(!getCached(t.id)){toast('Save this track offline before organizing it');return}if($('trackEditDialog').open)$('trackEditDialog').close();openGroup('playlists',t)}
const groupSwitch=document.createElement('div');groupSwitch.className='chips';for(const [k,label] of [['playlists','Playlists'],['folder','Folders']])groupSwitch.append(button(label,label,()=>{groupKind=k;$('groupTitle').textContent=groupHeading();showGroupChoices()}));$('groupChoices').before(groupSwitch);
$('newPlaylist').onclick=()=>openGroup('playlists');$('newFolder').onclick=()=>openGroup('folder');$('visualOrganize').onclick=()=>current&&chooseGroup(current);$('editGroups').onclick=()=>{const t=getCached(editingTrack)?.track;if(t)chooseGroup(t)};
$('newGroupForm').onsubmit=e=>{e.preventDefault();const name=$('newGroupName').value.trim();if(!name)return;const picked=[...$('groupChoices').querySelectorAll('input:checked')].map(x=>x.value);if(!groupNames[groupKind].includes(name))groupNames[groupKind].push(name);localStorage.setItem('relay-groups',JSON.stringify(groupNames));$('newGroupName').value='';if(groupTrack||groupTracks.length){showGroupChoices();for(const x of $('groupChoices').querySelectorAll('input'))x.checked=x.value===name||(groupKind==='playlists'&&picked.includes(x.value))}else{$('groupDialog').close();$('groupField').value=groupKind;updateGroups();$('groupValue').value=name;render()}};
$('applyGroups').onclick=async()=>{const bulk=groupTracks.length>0,ids=bulk?groupTracks.slice():[groupTrack],kind=groupKind,picked=[...$('groupChoices').querySelectorAll('input:checked')].map(x=>x.value);if(bulk&&!picked.length){toast('Choose a destination first');return}let count=0;const apply=$('applyGroups');apply.disabled=true;try{for(const id of ids){const entry=getCached(id);if(!entry||jobFor(id))continue;const track=groupPatch(entry.track,kind,picked,bulk);await updateStore({put:{...entry,track}});remember(track);if(current?.id===track.id)current=track;count++}$('groupDialog').close();updateGroups();toast(`${count} ${count===1?'song':'songs'} updated`)}catch(e){toast(`${count} songs updated · ${e.message}`)}finally{apply.disabled=false}};
function vttToLrc(vtt,rolling=true){
 const out=[],stamp=s=>s.trim().split(/\s/)[0].replace(',','.').split(':').reduce((v,n)=>v*60+Number(n),0);
 function mark(t){const cs=Math.round(100*t);return '['+Math.floor(cs/6000)+':'+((cs%6000)/100).toFixed(2).padStart(5,'0')+']'}
 let lastEnd=-1,last='';
 for(const block of vtt.replace(/\r/g,'').split(/\n\s*\n/)){
  const lines=block.split('\n'),i=lines.findIndex(x=>x.includes('-->'));if(i<0)continue;
  const [start,end]=lines[i].split('-->').map(stamp);
  if(!(start>=0&&end>start&&Number.isFinite(end)))continue;
  const parts=lines.slice(i+1).map(x=>x.replace(/<[^>]+>/g,'').replace(/&nbsp;/g,' ').replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/&#39;|&apos;/g,"'").replace(/&quot;/g,'"').replace(/&amp;/g,'&').replace(/\s+/g,' ').trim()).filter(Boolean);
  const norm=x=>x.toLowerCase().replace(/’/g,"'").replace(/[​♪]/g,'').replace(/[.,!?…:;。，！？]+$/g,'');
  const raw=parts.filter((v,i)=>!rolling||!i||norm(parts[i-1])!==norm(v)).join(' ');if(!raw)continue;
  let text=raw;
  if(rolling&&last&&start<lastEnd+.16){
   const clean=norm;
   const prior=last.split(' ').slice(-64).map(clean),tokens=raw.split(' '),keys=tokens.slice(0,64).map(clean);
   for(let n=Math.min(prior.length,keys.length);n>0;n--){
    if(n===1&&start>=lastEnd&&tokens.length>1&&parts[0]!==tokens[0]&&prior.length>1)break;
    if(keys.slice(0,n).every((v,i)=>v===prior[prior.length-n+i])){text=tokens.slice(n).join(' ');break}
   }
  }
  if(rolling&&start<lastEnd&&raw.includes(' ')&&(' '+norm(last)+' ').includes(' '+norm(raw)+' '))text='';
  if(text)last=raw;
  if(!text){lastEnd=Math.max(lastEnd,end);continue}
  if(lastEnd>=0&&start-lastEnd>1.2)out.push(mark(lastEnd));
  out.push(mark(start)+text);lastEnd=Math.max(lastEnd,end)
 }
 if(lastEnd>=0)out.push(mark(lastEnd));
 return out.join('\n')
}
const captionAttempts=new Map(),captionPending=new Set(),captionGenerating=new Set();
let localCaptionAuto=false;try{localCaptionAuto=localStorage.getItem('relay-local-caption-auto')==='1'}catch{}
function captionCooldown(id,ms){captionAttempts.delete(id);captionAttempts.set(id,Date.now()+ms);while(captionAttempts.size>128)captionAttempts.delete(captionAttempts.keys().next().value)}
function captionSaved(t){return !!t&&(!!t.disk||!!getCached(t.id)?.native)}
function updateCaptionControls(){if(readingLyrics())readerStatus();if($('offerSpeech')?.dataset?.track!==current?.id&&$('offerSpeech'))$('offerSpeech').hidden=true;const t=current,local=captionSaved(t)&&!standaloneWeb;const generate=$('generateCaptions'),option=$('autoCaptionOption');generate.hidden=!local;$('speechLanguageBox').hidden=!local;generate.textContent=t&&captionGenerating.has(t.id)?'Generating…':(t&&(lyricBook[t.id]||t.lyrics)?'Regenerate AI lyrics':'Generate AI lyrics');generate.disabled=!local||captionGenerating.has(t.id);option.hidden=standaloneWeb;$('autoCaptions').checked=localCaptionAuto;$('fetchCaptions').disabled=!t?.youtubeId||standaloneWeb||captionPending.has(t.id)}
function saveCaptionResult(t,vtt,previous,source){const lrc=vttToLrc(vtt,!source.startsWith("AI"));if(!hasLyricText(lrc))throw Error('No usable captions');if((lyricBook[t.id]||t.lyrics||'')!==previous)return false;lyricBook[t.id]=lrc;lyricSources[t.id]=source;try{localStorage.setItem('relay-lyrics',JSON.stringify(lyricBook));localStorage.setItem('relay-lyric-sources',JSON.stringify(lyricSources))}catch{}if(current?.id===t.id){refreshLyrics();$('captionStatus').textContent=source}return true}
async function generateLocalCaptions(t=current,automatic=false){if(!t||!captionSaved(t)||standaloneWeb||captionGenerating.has(t.id))return;const previous=lyricBook[t.id]||t.lyrics||'';if(automatic&&previous)return;captionGenerating.add(t.id);if(current?.id===t.id){updateCaptionControls();$('captionStatus').textContent='Generating local AI captions… This can take several minutes.'}try{const ready=await fetch('/api/caption-engine').then(r=>r.json());if(!ready.ready){if(current?.id===t.id)offerSpeech();throw Error(window.pywebview?.api?.speech_setup?'Install Whisper to generate captions on this PC.':'Local Whisper setup required on the host computer.')}const r=await fetch('/api/generate-captions',{method:'POST',headers:{'Content-Type':'application/json','X-Relay-Library':'1'},body:JSON.stringify({id:t.id,local:!!t.disk&&!getCached(t.id)?.native,force:!automatic,filterBass:!automatic&&$('speechBass').checked,language:automatic?'auto':$('speechLanguage').value})});const data=await r.json();if(!r.ok)throw Error(data.error||'Transcription unavailable');if(automatic)saveCaptionResult(t,data.vtt,previous,'AI-generated captions • approximate vocals, not verified lyrics');else{
 const draft=vttToLrc(data.vtt,false);if(!hasLyricText(draft))throw Error('No usable captions');
 if(current?.id===t.id)$('captionStatus').textContent='Transcription complete. Your saved lyrics stay unchanged until you save.';
 if(!$('lyricDraft').open)openLyricDraft(t,draft,previous,true);else toast('Finish your current lyric edit first.')
}}catch(e){if(current?.id===t.id)$('captionStatus').textContent=e.message}finally{captionGenerating.delete(t.id);if(current?.id===t.id)updateCaptionControls()}}
function ensureInlineLyrics(){if(prefs.showLyrics===false||standaloneWeb||audio.readyState<3)return;const t=current;if(!t||lyricBook[t.id]||t.lyrics||captionPending.has(t.id)||captionGenerating.has(t.id)||(captionAttempts.get(t.id)||0)>Date.now())return;if(t.youtubeId)loadCaptions(false);else if(localCaptionAuto&&captionSaved(t)){captionCooldown(t.id,3600000);generateLocalCaptions(t,true)}}
async function loadCaptions(manual=false){const t=current;if(!t?.youtubeId||standaloneWeb||captionPending.has(t.id))return;const previous=lyricBook[t.id]||t.lyrics||'';if(!manual&&(previous||(captionAttempts.get(t.id)||0)>Date.now()))return;captionPending.add(t.id);const label=$('captionStatus');updateCaptionControls();label.textContent='Finding available English captions…';try{const r=await fetch('/api/captions?video='+encodeURIComponent(t.youtubeId));const data=await r.json();if(!r.ok){if(data.code==='no_captions'){if(current?.id===t.id&&captionSaved(t)&&!previous)offerSpeech();captionCooldown(t.id,21600000);if(localCaptionAuto&&captionSaved(t)&&!previous){await generateLocalCaptions(t,true);return}}throw Error(data.error||'Captions unavailable')}saveCaptionResult(t,data.vtt,previous,'Video captions • may not be accurate lyrics');captionCooldown(t.id,21600000)}catch(e){if(!(captionAttempts.get(t.id)>Date.now()))captionCooldown(t.id,30000);if(current?.id===t.id)label.textContent=e.message}finally{captionPending.delete(t.id);if(current?.id===t.id)updateCaptionControls()}}
$('fetchCaptions').onclick=()=>loadCaptions(true);$('generateCaptions').onclick=()=>generateLocalCaptions(current);$('autoCaptions').onchange=e=>{localCaptionAuto=e.target.checked;try{localStorage.setItem('relay-local-caption-auto',localCaptionAuto?'1':'0')}catch{}if(localCaptionAuto&&current){captionAttempts.delete(current.id);ensureInlineLyrics()}};
async function refreshLocal(){if(standaloneWeb)return;try{const r=await fetch('/api/local-library',{cache:'no-store'});const x=await r.json();if(!r.ok)throw Error(x.error||'Local library unavailable');localTracks=x.tracks||[];if(tab==='local'){render();status(`${localTracks.length} local audio files · ${x.scanning?'Scanning…':'Ready'}`)}return x}catch(e){if(tab==='local')status(e.message)}}
async function scanLocal(){if(scanBusy)return;if(!await confirmRelay('Scan accessible folders on this computer for audio files? Files stay in place and are not shared with phones.'))return;scanBusy=true;$('scanLocal').disabled=true;try{const r=await fetch('/api/local-scan',{method:'POST',headers:{'Content-Type':'application/json'},body:'{}'});if(!r.ok)throw Error((await r.json()).error||'Scan failed');let x;do{x=await refreshLocal();if(x?.scanning)await new Promise(r=>setTimeout(r,1200))}while(x?.scanning);toast(`Found ${localTracks.length} local audio files`)}catch(e){toast(e.message)}finally{scanBusy=false;$('scanLocal').disabled=false}}
(async()=>{connection();let storageError=null;try{db=await openDB();cached=await readAll()}catch(e){storageError=e;console.error('IndexedDB read failed:',e)}await initNativeLibrary();try{refresh();if(cached.length)setTab('offline');const last=Object.values(library).filter(x=>x?.played&&x.track?.id&&getCached(x.track.id)).sort((a,b)=>b.played-a.played)[0];if(last){setCurrent(last.track);queue=listForTab();loadAudio(last.track,getCached(last.track.id),false,true)}}catch(e){status('Library display error: '+e.message);console.error('Library display:',e)}if(storageError&&!nativeStore)status('Offline storage read failed: '+storageError.message);if(!standaloneWeb){refreshSession().catch(console.warn);initDevices().catch(console.warn)}else{$('searchSource').value='openverse';$('searchSource').options[0].disabled=true;$('deviceSyncStatus').textContent='Standalone web edition';$('sessionStatus').textContent='No Relay host needed for Openverse or local audio.';$('diagnosticStatus').textContent='No local media engine on iOS web edition.';}if('serviceWorker'in navigator&&window.isSecureContext){if(standaloneWeb)navigator.serviceWorker.register('./sw.js').catch(e=>console.warn('Offline app shell unavailable',e));else navigator.serviceWorker.getRegistration().then(r=>r?.unregister()).catch(()=>{})}})();

async function refreshInternetConnect(){try{const info=await apiDevice('/api/devices/connect');if(!$('connectUrl').value)$('connectUrl').value=info.url||'';$('connectStatus').textContent=info.status||'Disabled';$('connectDisable').disabled=!info.enabled}catch(e){$('connectStatus').textContent=e.message}}
$('connectEnable').onclick=async()=>{try{await apiDevice('/api/devices/connect',{url:$('connectUrl').value.trim(),key:$('connectKey').value.trim(),enabled:true});$('connectKey').value='';await refreshInternetConnect()}catch(e){$('connectStatus').textContent=e.message}};
$('connectDisable').onclick=async()=>{try{await apiDevice('/api/devices/connect',{enabled:false});await refreshInternetConnect();$('deviceLinks').hidden=true}catch(e){$('connectStatus').textContent=e.message}};
$('devicesOpen').addEventListener('click',refreshInternetConnect);setInterval(()=>{if($('devicesDialog').open&&$('deviceHost').hidden===false)refreshInternetConnect()},3000);

// Native bridge polls the local default endpoint. Browser fallback only reacts to exposed output labels.
window.addEventListener("pywebviewready",checkLocalHeadphones);
if(navigator.mediaDevices?.addEventListener)navigator.mediaDevices.addEventListener("devicechange",checkLocalHeadphones);
window.addEventListener("focus",checkLocalHeadphones);
document.addEventListener("visibilitychange",()=>{if(!document.hidden)checkLocalHeadphones()});
let lastRoutePoll=0;setInterval(()=>{const active=!audio.paused||!!headphoneRoute.pending||powerHold;if(window.pywebview?.api?.audio_route&&(active||Date.now()-lastRoutePoll>=2000)){lastRoutePoll=Date.now();checkLocalHeadphones()}},300);
checkLocalHeadphones();

// Native Windows audio activity; not available to ordinary browser tabs.
setInterval(checkOtherMedia,250);

const pauseOtherControl=$("pauseOtherMedia");
function updateMediaControl(){const row=$("pauseOtherMediaRow");if(row)row.hidden=!(window.pywebview?.api?.other_audio&&/Windows/i.test(navigator.userAgent||''))}
window.addEventListener('pywebviewready',updateMediaControl);updateMediaControl();
if(pauseOtherControl){pauseOtherControl.checked=prefs.pauseOtherMedia;pauseOtherControl.onchange=()=>{prefs.pauseOtherMedia=pauseOtherControl.checked;mediaEpoch++;otherMedia.pending=null;otherMedia.override=false;otherMedia.active=false;otherMedia.mediaSince=null;setMediaDuck(1);persist()}}

const volumeGuardControl=$("protectHeadphoneVolume");
function updateVolumeGuardControl(){const row=$("protectHeadphoneVolumeRow");if(row)row.hidden=!(window.pywebview?.api?.audio_route&&/Windows/i.test(navigator.userAgent||''))}
window.addEventListener('pywebviewready',updateVolumeGuardControl);updateVolumeGuardControl();
if(volumeGuardControl){volumeGuardControl.checked=prefs.protectHeadphoneVolume!==false;volumeGuardControl.onchange=()=>{prefs.protectHeadphoneVolume=volumeGuardControl.checked;if(!prefs.protectHeadphoneVolume){powerHold=false;applyVolume()}persist();checkLocalHeadphones()}}

// Keyboard controls and light-dismiss: never intercept text entry or modal controls.
function relayShortcut(e){
 if(e.defaultPrevented||e.isComposing||e.ctrlKey||e.metaKey||e.altKey||document.querySelector('dialog[open]'))return;
 if(e.key==='Escape'&&!$('visualDialog').hidden&&$('visualDialog').classList?.contains('reading-lyrics')){e.preventDefault();setReader(false);return}
 const target=e.target;
 if(target?.closest?.('input,textarea,select,[contenteditable]:not([contenteditable="false"]),[role="textbox"]')||target?.isContentEditable)return;
 if(target?.closest?.('button:focus-visible,a:focus-visible,[role="button"]:focus-visible,summary:focus-visible'))return;
 if(e.key==='Escape'&&!$('visualDialog').hidden){e.preventDefault();setTab(tab);return}
 if(!current)return;
 const actions={' ':()=> $('play').click(),'ArrowLeft':()=>e.shiftKey?step(-1):seekBy(-5),'ArrowRight':()=>e.shiftKey?step(1):seekBy(5),'ArrowUp':()=>{prefs.volume=Math.min(2,Number(prefs.volume)+.05);applyVolume();persist()},'ArrowDown':()=>{prefs.volume=Math.max(0,Number(prefs.volume)-.05);applyVolume();persist()}};
 const action=Object.hasOwn(actions,e.key)?actions[e.key]:null;if(!action)return;e.preventDefault();if(e.repeat&&(e.key===' '||e.shiftKey))return;action();
}
document.addEventListener('keydown',relayShortcut);
let backdropDown=null;
function outsideDialog(dialog,event){if(event.target!==dialog||dialog.tagName!=='DIALOG'||!dialog.open)return false;const r=dialog.getBoundingClientRect();return event.clientX<r.left||event.clientX>r.right||event.clientY<r.top||event.clientY>r.bottom}
document.addEventListener('pointerdown',e=>{backdropDown=e.button===0&&outsideDialog(e.target,e)?e.target:null},true);
document.addEventListener('click',e=>{const d=backdropDown;backdropDown=null;if(!d||!outsideDialog(d,e))return;if(d.id==='releaseDialog'){$('releaseLater').click();return}d.close()},true);

// Portable playlist import: metadata only; no subscription audio or credential extraction.
function parsePlaylist(text,name){
 const clean=x=>String(x??'').trim().slice(0,500),out=[];
 const add=(title,artist,album='',duration=0)=>{title=clean(title);artist=clean(artist);if(title&&out.length<5000)out.push({title,artist,album:clean(album),duration:Math.max(0,Number(duration)||0)})};
 if(/\.json$/i.test(name)){const j=JSON.parse(text);const lists=Array.isArray(j.playlists)?j.playlists:[{name:j.name,items:Array.isArray(j)?j:j.tracks||j.items||[]}];return lists.map((l,i)=>{out.length=0;for(const row of l.items||l.tracks||[]){if(!row||typeof row!=="object"||row.track===null)continue;const t=row.track||row;add(t.trackName||t.title||t.name,t.artistName||t.artist||t.artists?.map(a=>a.name||a).join(', '),t.albumName||t.album?.name||t.album,t.duration_ms/1000||t.duration)}return {name:clean(l.name)||name.replace(/\.[^.]+$/,'')+(i?' '+(i+1):''),rows:out.slice()}})}
 if(/\.m3u8?$/i.test(name)){for(const line of text.split(/\r?\n/)){if(!line.startsWith('#EXTINF:'))continue;const m=line.match(/^#EXTINF:([^,]*),(.*)$/);if(m){const [a,...b]=m[2].split(' - ');add(b.length?b.join(' - '):a,b.length?a:'','',m[1])}}}
 else if(/\.xml$/i.test(name)){const doc=new DOMParser().parseFromString(text,'application/xml');if(doc.querySelector('parsererror'))throw Error('Invalid XML');const dict=d=>{const obj=Object.create(null);const a=[...(d?.children||[])];for(let i=0;i+1<a.length;i+=2)if(a[i].tagName==='key')obj[a[i].textContent]=a[i+1];return obj};const root=dict(doc.documentElement.querySelector('dict'));const tracks=dict(root.Tracks);const lists=[...(root.Playlists?.children||[])];return lists.filter(x=>x.tagName==='dict').map(x=>{const l=dict(x);out.length=0;for(const item of l['Playlist Items']?.children||[]){const id=dict(item)['Track ID']?.textContent;const t=tracks[id];if(t){const v=dict(t);add(v.Name?.textContent,v.Artist?.textContent,v.Album?.textContent,Number(v['Total Time']?.textContent)/1000)}}return {name:clean(l.Name?.textContent)||name,rows:out.slice()}}).filter(l=>l.rows.length)}
 else if(/\.csv$/i.test(name)){const rows=[];let row=[],cell='',quoted=false;for(let i=0;i<text.length;i++){const c=text[i];if(c==='"'){if(quoted&&text[i+1]==='"'){cell+='"';i++}else quoted=!quoted}else if(!quoted&&(c===','||c==='\n')){row.push(cell.trim());cell='';if(c==='\n'){rows.push(row);row=[]}}else cell+=c}row.push(cell.trim());rows.push(row);const keys=(rows.shift()||[]).map(x=>x.toLowerCase().replace(/[^a-z]/g,''));const idx=(...names)=>keys.findIndex(k=>names.includes(k));const ti=idx('trackname','track','title','name','song'),ai=idx('artistname','artist','artists','artistnames'),al=idx('albumname','album');if(ti<0)throw Error('CSV needs a Title or Track Name column');for(const r of rows)add(r[ti],r[ai],r[al])}
 else throw Error('Unsupported playlist format');
 return [{name:name.replace(/\.[^.]+$/,''),rows:out}];
}
function importKey(x){return String(x||'').normalize('NFKC').toLowerCase().replace(/[^\p{L}\p{N}]+/gu,' ').trim()}
function exactImportMatch(row,t){return !!importKey(row.artist)&&importKey(row.title)===importKey(t.title)&&importKey(row.artist)===importKey(t.artist)&&(!row.album||!t.album||importKey(row.album)===importKey(t.album))&&(!row.duration||!t.duration||Math.abs(row.duration-t.duration)<=5)}
let importState=null,importRunning=false,importStop=false;
function persistImport(){localStorage.setItem('relay-import-queue',JSON.stringify(importState))}
function showImport(){const d=$('playlistImportDialog');if(!d)return;try{if(!importState)importState=JSON.parse(localStorage.getItem('relay-import-queue')||'null')}catch{};drawImport();if(!d.open)d.showModal()}
function drawImport(){const el=$('importSummary');if(!el)return;el.replaceChildren();for(const p of importState?.lists||[]){const h=document.createElement('h3');h.textContent=p.name;el.append(h);const counts={};for(const r of p.rows)counts[r.status||'pending']=(counts[r.status||'pending']||0)+1;const msg=document.createElement('p');msg.textContent=Object.entries(counts).map(([k,v])=>v+' '+k).join(' · ');el.append(msg);for(const r of p.rows.slice(0,100)){const line=document.createElement('p');line.textContent=r.title+' — '+r.artist+' · '+(r.status||'pending');el.append(line)}}$('importRun').disabled=importRunning||!importState;$('importPause').disabled=!importRunning}
async function attachImported(p,row,t){const entry=getCached(t.id);if(!entry)throw Error('Track not saved');const track={...entry.track,playlists:[...new Set([...(entry.track.playlists||[]),p.name])]};await updateStore({put:{...entry,track}});row.id=t.id;row.status='saved';importedOrders[p.name]=p.rows.filter(r=>r.id).map(r=>r.id);localStorage.setItem('relay-import-orders',JSON.stringify(importedOrders));if(!groupNames.playlists.includes(p.name))groupNames.playlists.push(p.name);localStorage.setItem('relay-groups',JSON.stringify(groupNames));updateGroups()}
async function runImport(){if(importRunning||!importState)return;if(!await confirmRelay('Match saved tracks and download exact matches from the openly licensed catalog? Existing songs will be kept.'))return;importRunning=true;importStop=false;drawImport();try{for(const p of importState.lists){for(const row of p.rows){if(importStop)return;if(row.status==='saved'&&getCached(row.id))continue;try{const local=cached.map(displayEntry).filter(t=>t&&exactImportMatch(row,t));if(!importKey(row.artist)){row.status='ambiguous'}else if(local.length===1){await attachImported(p,row,local[0])}else if(local.length>1){row.status='ambiguous'}else{if(!navigator.onLine||!networkAllowsDownload())throw Error('Offline or Wi-Fi required');const url=new URL('https://api.openverse.org/v1/audio/');url.search=new URLSearchParams({q:row.title+' '+row.artist,category:'music',page_size:'20'});const r=await fetch(url);if(!r.ok)throw Error('Catalog HTTP '+r.status);const data=await r.json(),matches=(data.results||[]).map(normalize).filter(t=>t.url&&licensed.has(t.license)&&exactImportMatch(row,t));if(matches.length!==1)row.status=matches.length?'ambiguous':'unavailable';else{if(importStop)return;const t=matches[0];await saveTrack(t,true);await attachImported(p,row,t)}}}catch(e){row.status='pending';$('importMessage').textContent=e.message+' — resume when ready';return}finally{persistImport();drawImport()}}} $('importMessage').textContent='Import finished. Unavailable and ambiguous tracks were not downloaded.'}finally{importRunning=false;drawImport()}}
if($('playlistImportOpen')){$('playlistImportOpen').onclick=showImport;$('importClose').onclick=()=> $('playlistImportDialog').close();$('importFileInput').onchange=async e=>{try{if(importRunning)throw Error('Pause the current import first');const file=e.target.files[0];if(!file)return;if(file.size>5000000)throw Error('Playlist file exceeds 5 MB');const lists=parsePlaylist(await file.text(),file.name).filter(p=>p.rows.length);if(!lists.length)throw Error('No playlist tracks found');if(importState&&!await confirmRelay('Replace the pending import queue? Saved music will remain.'))return;importState={lists};persistImport();$('importMessage').textContent='Ready to match and import';drawImport()}catch(err){$('importMessage').textContent=err.message}finally{e.target.value=''}};$('importRun').onclick=runImport;$('importPause').onclick=()=>{importStop=true;$('importMessage').textContent='Pausing after the current operation'}}

if($('persistentLibrary'))$('persistentLibrary').onclick=requestPersistentLibrary;

// Listening statistics are independent of the library, cache and sync metadata.
const listeningKey='relay-listening-stats-v1';
function localListeningDay(date=new Date()){return [date.getFullYear(),String(date.getMonth()+1).padStart(2,'0'),String(date.getDate()).padStart(2,'0')].join('-')}
function listenedDelta(previous,next){if(!previous||!next||previous.id!==next.id||!previous.active||!next.active)return 0;const dt=next.time-previous.time,dp=next.position-previous.position;if(!Number.isFinite(dt)||!Number.isFinite(dp)||dt<=0||dt>15000||dp<=0||dp>dt/1000*Math.max(previous.rate,next.rate)*1.5+.35)return 0;return Math.min(dt,dp*1000/Math.max(.1,previous.rate));}
function newListeningStats(){return {tracks:{},days:{},months:{}}}
let listenStats=newListeningStats();try{const saved=JSON.parse(localStorage.getItem(listeningKey)||'null');if(saved&&saved.tracks&&saved.days)listenStats=saved}catch{}
let listeningPrevious=null,listeningSession={id:null,ms:0,counted:false},listeningDirty=false,lastListeningWrite=0;
function recordListening(stats,session,track,ms,day){if(!(ms>0)||!track?.id)return;if(session.id!==track.id){session.id=track.id;session.ms=0;session.counted=false}const id='track:'+track.id;const t=stats.tracks[id]||(stats.tracks[id]={title:track.title||'Unknown track',artist:track.artist||'',ms:0,plays:0});t.title=track.title||t.title;t.artist=track.artist||t.artist;if(track.channelId)t.channelId=track.channelId;t.lastHeard=day;t.ms+=ms;stats.days[day]=(stats.days[day]||0)+ms;session.ms+=ms;const qualified=!session.counted&&session.ms>=10000;if(qualified){t.plays++;session.counted=true}const months=stats.months||(stats.months={}),key=day.slice(0,7),m=months[key]||(months[key]={tracks:{},days:{}}),mt=m.tracks[id]||(m.tracks[id]={title:t.title,artist:t.artist,ms:0,plays:0});mt.title=t.title;mt.artist=t.artist;mt.ms+=ms;if(qualified)mt.plays++;m.days[day]=(m.days[day]||0)+ms;}
function persistListening(){if(!listeningDirty)return;try{localStorage.setItem(listeningKey,JSON.stringify(listenStats));listeningDirty=false;lastListeningWrite=Date.now()}catch{}}
function sampleListening(){const active=!!(current&&loadedId===current.id&&!audio.paused&&!audio.ended&&!audio.seeking&&audio.readyState>=2);const next={id:loadedId,time:performance.now(),position:audio.currentTime,rate:audio.playbackRate||1,active};if(current&&listeningSession.id!==current.id)listeningSession={id:current.id,ms:0,counted:false};const ms=listenedDelta(listeningPrevious,next);if(ms>0&&current){recordListening(listenStats,listeningSession,current,ms,localListeningDay());listeningDirty=true}listeningPrevious=next;if(Date.now()-lastListeningWrite>5000)persistListening();}
for(const el of [localAudio,directAudio]){el.addEventListener('timeupdate',()=>{if(el===audio)sampleListening()});for(const evt of ['playing','waiting','pause','seeking','seeked','emptied','ratechange','error','ended'])el.addEventListener(evt,()=>{if(el!==audio)return;listeningPrevious=null;if(evt==='ended')listeningSession={id:null,ms:0,counted:false};persistListening()})}
window.addEventListener('pagehide',persistListening);document.addEventListener('visibilitychange',persistListening);
function listeningDuration(ms){const m=Math.floor(ms/60000);return m>=60?`${Math.floor(m/60)}h ${m%60}m`:m?`${m} min`:`${Math.floor(ms/1000)} sec`}
function listeningSummary(stats,now=new Date()){const tracks=Object.values(stats.tracks);const days=Array.from({length:7},(_,i)=>{const d=new Date(now);d.setDate(d.getDate()-6+i);return {day:localListeningDay(d),label:d.toLocaleDateString(undefined,{weekday:'short'}),ms:stats.days[localListeningDay(d)]||0}});return {total:tracks.reduce((a,t)=>a+t.ms,0),plays:tracks.reduce((a,t)=>a+t.plays,0),unique:tracks.length,today:days[6].ms,week:days.reduce((a,d)=>a+d.ms,0),days,top:tracks.slice().sort((a,b)=>b.ms-a.ms).slice(0,10),popular:tracks.slice().sort((a,b)=>b.plays-a.plays||b.ms-a.ms).slice(0,10)}}
function monthlyReplay(stats,month){const m=stats.months?.[month]||{tracks:{},days:{}},tracks=Object.values(m.tracks).filter(t=>t.ms>0),days=Object.entries(m.days).sort((a,b)=>b[1]-a[1]);const artists=new Map();for(const t of tracks){const name=(t.artist||'Unknown artist').trim()||'Unknown artist';artists.set(name,(artists.get(name)||0)+t.ms)}return {total:tracks.reduce((n,t)=>n+t.ms,0),plays:tracks.reduce((n,t)=>n+t.plays,0),unique:tracks.length,activeDays:days.length,peak:days[0]||null,top:tracks.sort((a,b)=>b.ms-a.ms||b.plays-a.plays).slice(0,5),artists:[...artists].sort((a,b)=>b[1]-a[1]).slice(0,5)} }
function replayMonthLabel(month){return new Date(Number(month.slice(0,4)),Number(month.slice(5))-1,1).toLocaleDateString(undefined,{month:'long',year:'numeric'})}
function replayPreviousMonth(month){const [y,m]=month.split('-').map(Number);return `${m===1?y-1:y}-${String(m===1?12:m-1).padStart(2,'0')}`}
function replayReleaseDate(month){const [y,m]=month.split('-').map(Number);return new Date(y,m,1)}
function replayUnlocked(month,now=new Date()){return /^\d{4}-(0[1-9]|1[0-2])$/.test(month)&&now>=replayReleaseDate(month)}
function replayStreak(days){let longest=0,run=0,prev=null;for(const day of Object.keys(days).filter(d=>days[d]>0).sort()){const n=Date.parse(day+'T00:00:00Z');run=prev!==null&&n-prev===86400000?run+1:1;longest=Math.max(longest,run);prev=n}return longest}
const replayLines = {"intro":["The receipts are in. Your headphones have some explaining to do.","The music department has filed its monthly report. It is very loud.","Welcome to your personal soundtrack audit. No spreadsheets required.","Another month, another episode of You vs. the play button.","Your listening history has entered the chat.","A little chaos, a little rhythm, a whole month of you."],"intro_repeat":["A certain song would like to thank you for your continued service.","Plot twist: the play button had a favorite.","This month had a main character. Spoiler: it was a song.","The repeat button has requested a performance review."],"intro_explore":["Your queue had more plot twists than a season finale.","Your music library apparently has side quests.","One soundtrack? You said absolutely not.","The shuffle button respects your commitment to variety."],"heavy":["Your headphones deserve a tiny vacation.","Your soundtrack put in a full shift. Several, actually.","Silence was clearly not the headliner.","The play button is asking for overtime pay."],"medium":["That is a respectable amount of sonic research.","A solid month of pressing play and meaning it.","The speakers understood the assignment.","A soundtrack with excellent attendance."],"light":["Small sample, big soundtrack energy.","Quality over quantity. The queue approves.","A little music goes a long way.","The opening credits are looking promising."],"anthem_high":["At this point, this track should be paying rent.","Other songs were available. You had other plans.","The repeat button knows this one by heart.","A very committed relationship with one audio file."],"anthem_low":["It won a very competitive election.","Your library held auditions. This one got the lead.","A quiet favorite with a loud result.","The leaderboard has spoken."],"lineup":["The rest of the squad has entered the chat.","Your personal charts. No industry executives involved.","The supporting cast deserves a round of applause.","Five-star main-character energy, ranked by actual listening time."],"On Repeat":["The repeat button and you are now coworkers.","Your favorite track basically has a reserved seat.","Commitment looks good on your queue.","You found the sauce and refused to change the recipe."],"Sound Explorer":["Your queue needs a passport.","You treat the library like an open-world game.","Side quests? All of them.","Your playlist refuses to stay in one lane."],"Daily Soundtracker":["Music showed up to your routine with perfect paperwork.","Your headphones have a recurring calendar invite.","Consistency: unlocked. Silence: optional.","Your soundtrack has become a recurring character."],"Deep Listener":["Your headphones have logged serious mileage.","The queue clocked in and stayed a while.","You have made listening into a whole extracurricular.","Music was not just background scenery this month."],"Mood Collector":["Your soundtrack is a little museum of moods.","A carefully curated dose of whatever hits.","Your queue is a choose-your-own-adventure.","A small personal universe of sound."],"combo_repeat_streak":["Bonus title: Repeat Button Regular. A favorite and a routine.","Side quest unlocked: consistency with a theme song.","One track, many days. That is dedication."],"combo_explore_heavy":["Bonus title: Full-Time Side Quest Hunter.","Variety plus volume of listening: a very busy queue.","Your audio passport is running out of pages."],"combo_streak":["Bonus title: Soundtrack Attendance Champion.","Your music has a remarkably reliable schedule.","The queue appreciates your recurring visits."],"combo_other":["No two soundtracks are quite the same.","Your queue writes its own plot.","Your music, your rules."],"fingerprints":["Achievements, not accusations.","The following evidence was collected at the scene of the play button.","Your unofficial music achievement cabinet.","Your listening habits have left fingerprints. Very musical ones."],"outro":["See you next month. The play button will be here.","Credits roll. The queue absolutely does not.","Same app, new soundtrack. See you at the next drop.","End of episode. Your music is still the main character.","That concludes this month’s extremely important audio business."],"up":["The sequel had a bigger soundtrack.","Your queue leveled up.","More listening entered the chat."],"down":["A shorter soundtrack is still a soundtrack.","The queue took the scenic route.","A different pace, same personal radio."],"equal":["Perfectly balanced. The audio universe approves.","A suspiciously consistent soundtrack.","The numbers are twins."],"no_prior":["The origin story begins here.","No earlier chapter on record.","The sequel will have something to compare."]};
function replayQuip(seed,slot,bank){let hash=0;for(const c of (seed+"|"+slot).split(""))hash=(Math.imul(hash,31)+c.charCodeAt(0))|0;const lines=replayLines[bank];return lines[((hash%lines.length)+lines.length)%lines.length]}
function replayStory(stats,month,now=new Date()){
 if(!replayUnlocked(month,now))return {locked:true,release:replayReleaseDate(month)};
 const r=monthlyReplay(stats,month);if(!r.total)return {empty:true};
 const lead=r.top[0],share=lead.ms/r.total,streak=replayStreak(stats.months[month].days),prior=monthlyReplay(stats,replayPreviousMonth(month));
 const kind=share>=.55?'On Repeat':r.unique>=25&&share<.25?'Sound Explorer':streak>=10?'Daily Soundtracker':r.total>=36000000?'Deep Listener':'Mood Collector';
 const lines={'On Repeat':`${Math.round(share*100)}% of your listening time belonged to one track. You found your sound and stuck with it.`, 'Sound Explorer':`${r.unique} different tracks, with no single song dominating your month.`, 'Daily Soundtracker':`${streak} consecutive listening days. Music became part of your routine.`, 'Deep Listener':`${listeningDuration(r.total)} of music. You made time for the good stuff.`, 'Mood Collector':`${r.unique} tracks made up your soundtrack this month.`};
 const seed=[month,lead.title,lead.artist||'',Math.floor(r.total/1000),r.unique,r.plays,r.activeDays,streak].join('|'),quip=(slot,bank)=>replayQuip(seed,slot,bank);const combo=share>=.55&&streak>=7?'combo_repeat_streak':kind==='Sound Explorer'&&r.total>=36000000?'combo_explore_heavy':streak>=7?'combo_streak':'combo_other';
 const topArtist=r.artists.find(([a])=>a!=='Unknown artist');const badges=[];if(lead.plays>=10)badges.push('Loop Legend · 10+ plays of your anthem');if(streak>=7)badges.push('Seven-day streak');if(r.unique>=25)badges.push('Sound Explorer · 25+ tracks');if(r.activeDays>=20)badges.push('Daily Driver · 20+ active days');if(!badges.length)badges.push('First Tracks · your soundtrack is yours');
 const cards=[{k:'01 / THE DROP',title:replayMonthLabel(month),body:quip('intro',kind==='On Repeat'?'intro_repeat':kind==='Sound Explorer'?'intro_explore':'intro'),detail:'A month of music, made entirely by you.'},{k:'02 / TIME WELL SPENT',title:listeningDuration(r.total),body:`${r.activeDays} listening days · ${r.plays} qualified plays`,detail:`${r.unique} different tracks heard. ${quip('time',r.total>=36000000?'heavy':r.total>=3600000?'medium':'light')}`},{k:'03 / YOUR ANTHEM',title:lead.title,body:lead.artist||'Your most-listened track',detail:`${listeningDuration(lead.ms)} · ${Math.round(share*100)}% of listening time. ${quip('anthem',share>=.55?'anthem_high':'anthem_low')}`},{k:'04 / THE LINEUP',title:'Your top tracks',body:quip('lineup','lineup'),rows:r.top.map((t,i)=>({name:`${i+1}. ${t.title}`,value:listeningDuration(t.ms),fraction:t.ms/lead.ms}))},{k:'05 / YOUR SOUND',title:kind,body:lines[kind]+' '+quip('identity',kind),detail:(topArtist?`Top artist: ${topArtist[0]} · ${listeningDuration(topArtist[1])}`:'Artist information was unavailable.')+' '+quip('combo',combo)},{k:'06 / THE LITTLE THINGS',title:'Your listening fingerprints',body:quip('fingerprints','fingerprints'),rows:[{name:'Longest listening streak',value:`${streak} days`},{name:'Biggest day',value:r.peak?`${r.peak[0].slice(5)} · ${listeningDuration(r.peak[1])}`:'—'},...badges.map(b=>({name:b,value:'Unlocked'}))]},{k:'07 / THE ENCORE',title:'That was your month.',body:`${kind} · ${listeningDuration(r.total)}. ${quip('outro','outro')}`,detail:prior.total?`Compared with the previous month: ${r.total>=prior.total?'+':'−'}${listeningDuration(Math.abs(r.total-prior.total))} listening time. ${quip('compare',r.total>prior.total?'up':r.total<prior.total?'down':'equal')}`:'No listening history for the previous month to compare. '+quip('compare','no_prior'),rows:[{name:'Your anthem',value:lead.title},{name:'Your tracks',value:String(r.unique)},{name:'Your active days',value:String(r.activeDays)}]}];
 return {cards,kind};
}
function renderMonthlyReplay(root,month){const story=replayStory(listenStats,month);root.replaceChildren();const add=(parent,tag,value,cls)=>{const el=document.createElement(tag);el.textContent=value;if(cls)el.className=cls;parent.append(el);return el};if(story.locked){add(root,'p','RELAY REPLAY · '+replayMonthLabel(month),'replay-kicker');add(root,'h2','Your Replay is still in the making.','replay-total');add(root,'p','Unlocks '+story.release.toLocaleDateString(undefined,{month:'long',day:'numeric',year:'numeric'}));add(root,'p','Keep listening. Your completed month will be here when it ends.');return}if(story.empty){add(root,'h2','No Replay for '+replayMonthLabel(month),'replay-total');add(root,'p','No month-specific listening was recorded.');return}let page=0;const draw=()=>{root.replaceChildren();const c=story.cards[page],panel=add(root,'section','','replay-story-card replay-scene-'+page);const progress=add(panel,'div','','replay-progress');story.cards.forEach((_,i)=>{add(progress,'span','',''+(i<=page?'filled':''))});add(panel,'p','RELAY REPLAY · '+c.k,'replay-kicker');add(panel,'h2',c.title,'replay-total');if(c.body)add(panel,'p',c.body,'replay-story-body');if(c.detail)add(panel,'p',c.detail,'replay-story-detail');for(const r of c.rows||[]){const row=add(panel,'div','','replay-story-row');add(row,'span',r.name);add(row,'strong',r.value);if(r.fraction){const meter=add(row,'div','','replay-story-meter');const bar=add(meter,'div','');bar.style.width=(r.fraction*100)+'%'}}const nav=add(root,'div','','replay-story-nav');const back=add(nav,'button','Previous','subtle');back.disabled=page===0;back.onclick=()=>{page--;draw()};add(nav,'span',`${page+1} / ${story.cards.length}`);const next=add(nav,'button',page===story.cards.length-1?'Replay again':'Next','primary');next.onclick=()=>{page=(page+1)%story.cards.length;draw()}};draw()}
function openMonthlyReplay(){sampleListening();persistListening();const select=$('replayMonth'),now=localListeningDay().slice(0,7),previous=replayPreviousMonth(now);const months=[...new Set([now,previous,...Object.keys(listenStats.months||{}).filter(m=>m<=now)])].sort().reverse();select.replaceChildren();for(const month of months){const opt=document.createElement('option');opt.value=month;opt.textContent=replayMonthLabel(month)+(replayUnlocked(month)?'':' · upcoming');select.append(opt)}const initial=months.find(m=>replayUnlocked(m)&&monthlyReplay(listenStats,m).total)||now;select.value=initial;renderMonthlyReplay($('replayBody'),initial);$('replayDialog').showModal()}
function showListeningStats(){
 persistListening();
 const s=listeningSummary(listenStats),root=$('listeningStatsBody');root.replaceChildren();
 function add(parent,tag,label='',cls=''){const e=document.createElement(tag);e.textContent=label;e.className=cls;parent.append(e);return e}
 const now=new Date(),days=Array.from({length:35},(_,i)=>{
    const d=new Date(now);d.setDate(d.getDate()+i-34);
    return {label:d.toLocaleDateString(undefined,{month:'short',day:'numeric'}),ms:listenStats.days[localListeningDay(d)]||0}
 });
 const prior=days.slice(-14,-7).reduce((sum,d)=>sum+d.ms,0),delta=s.week-prior;
 const hero=add(root,'section','','icePanel week');
 const intro=add(hero,'div','','weekSummary');
 add(intro,'small','LAST 7 DAYS');add(intro,'strong',listeningDuration(s.week));
 add(intro,'span',prior?delta===0?'Same as last week':listeningDuration(Math.abs(delta))+(delta>0?' more':' less')+' than last week':s.week?'Your first active week in 14 days':'Play a song to get started');
 const graph=add(hero,'div','','weekPlot'),peak=Math.max(1,...s.days.map(d=>d.ms));
 for(const d of s.days){
   const col=add(graph,'div','','dayCol');col.title=d.day+' · '+listeningDuration(d.ms);
   add(col,'small',d.ms?Math.max(1,Math.round(d.ms/60000))+'m':'–');
   const bar=add(col,'i');bar.style.height=Math.max(3,82*d.ms/peak)+'px';if(!d.ms)bar.style.opacity='.22';
   add(col,'span',d.label);
 }
 const strip=add(root,'div','','listen-stat-grid');
 for(const [label,value] of [['Today',listeningDuration(s.today)],['All time',listeningDuration(s.total)],['Tracks',s.unique],['Plays (10s+)',s.plays]]){
    const card=add(strip,'div','','listen-stat-card');add(card,'small',label);add(card,'strong',String(value))
 }
 const cal=add(root,'div','','activity');
 const detail=add(cal,'div','','activityLabel'),active=days.filter(d=>d.ms).length;
 add(detail,'strong',active+' active day'+(active===1?'':'s'));const caption=add(detail,'small','Past 5 weeks · select a day');
 const grid=add(cal,'div','','iceGrid'),max=Math.max(1,...days.map(d=>d.ms));
 for(const d of days){
    const cell=add(grid,'button');cell.type='button';cell.title=d.label+' · '+listeningDuration(d.ms);cell.setAttribute('aria-label',cell.title);
    cell.style.setProperty('--level',d.ms?.23+.77*Math.sqrt(d.ms/max):.075);
    cell.onclick=cell.onfocus=()=>caption.textContent=cell.title
 }
 const ranks=add(root,'div','','statRankTabs'),list=add(root,'div','','statRanks');
 const artists=new Map();
 for(const t of Object.values(listenStats.tracks)){
    const title=t.artist||'Unknown artist',group=artists.get(title)||{title,ms:0,plays:0,n:0};group.ms+=t.ms;group.n++;artists.set(title,group)
 }
 const byArtist=[...artists.values()].sort((a,b)=>b.ms-a.ms).slice(0,10);
 for(const [title,tracks,plays] of [['Top tracks',s.top,false],['Artists',byArtist,false],['Most played',s.popular.filter(t=>t.plays),true]]){
    const tab=add(ranks,'button',title,'subtle');
    tab.onclick=()=>{
      for(const el of ranks.children)el.setAttribute('aria-pressed',String(el===tab));
      list.replaceChildren();
      if(!tracks.length)add(list,'p','No qualifying plays yet.');
      for(const [i,t] of tracks.entries()){
        const row=add(list,'div','','listen-rank');
        add(row,'span',String(i+1).padStart(2,'0'));const info=add(row,'div');
        add(info,'strong',t.title);add(info,'small',t.n?t.n+(t.n===1?' track':' tracks'):t.artist);
        add(row,'span',plays?t.plays+' plays':listeningDuration(t.ms));
        const bar=add(info,'i');bar.style.width=(100*(plays?t.plays:t.ms)/Math.max(1,plays?tracks[0].plays:tracks[0].ms))+'%';
      }
    }
 }
 ranks.children[0].onclick();
 if(!$('listeningStatsDialog').open)$('listeningStatsDialog').showModal()
}
function winterEnabled(){
 const m=new Date().getMonth();return prefs.winterGlass??(m===11||m===0)
}
function applyProfile(){
 const name=String(prefs.displayName||'').trim().slice(0,32);
 $('profileLabel').textContent=name||'Your profile';$('forName').textContent=name?'For '+name:'For you';
 if(typeof renderPhoto==='function')renderPhoto();$('monogram').textContent=name?Array.from(name)[0].toUpperCase():'♫';$('greeting').textContent=name||'Relay listener';
 document.documentElement.classList.toggle('winter',winterEnabled())
}
function openProfile(){
 applyProfile();$('profileName').value=prefs.displayName||'';$('winterGlass').checked=winterEnabled();$('quickStart').checked=prefs.quickStart!==false;$('quickSetting').hidden=standaloneWeb;
 const forgotten=forgottenTracks(listenStats,library,cached),box=$('forgotten');box.replaceChildren();
 if(!forgotten.length)box.textContent='Star a song or play it three times. After two weeks away, it can appear here.';
 for(const {t,q} of forgotten){
   const b=button(t.title,t.title,()=>{$('profileDialog').close();queue=forgotten.map(x=>x.t);choose(t)});
   b.className='subtle';const sub=document.createElement('small');sub.textContent=(t.artist||'Unknown artist')+' · '+q.split(' · ')[1];b.append(sub);box.append(b)
 }
 $('profileDialog').showModal();$('profileDialog').scrollTop=0
}
$('profileOpen').onclick=openProfile;$('profileClose').onclick=()=>$('profileDialog').close();
$('profileStats').onclick=()=>{$('profileDialog').close();showListeningStats()};
$('profileForm').onsubmit=e=>{e.preventDefault();prefs.displayName=$('profileName').value.trim().slice(0,32);prefs.winterGlass=$('winterGlass').checked;prefs.quickStart=$('quickStart').checked;persist();applyProfile();$('profileDialog').close()};
applyProfile();

$('replayOpen').onclick=openMonthlyReplay;$('replayClose').onclick=()=>$('replayDialog').close();$('replayMonth').onchange=()=>renderMonthlyReplay($('replayBody'),$('replayMonth').value);
$('listeningStatsOpen').onclick=showListeningStats;$('listeningStatsClose').onclick=()=>$('listeningStatsDialog').close();$('listeningStatsRefresh').onclick=showListeningStats;

$('saveSongSound').onclick=rememberSongSound;$('resetSongSound').onclick=clearSongSound;$('exportAdjusted').onclick=exportAdjustedSong;if(standaloneWeb){$('exportAdjusted').hidden=true;}updateSoundButtons();

async function preparePcShares(ids){if(sharing)return toast('Another transfer is running');if(!await confirmRelay('Prepare selected audio for paired devices? Only share files you have permission to copy. Shared copies expire after 24 hours.'))return;sharing=true;let n=0,failed=0;try{for(const id of ids){const e=getCached(id);if(!e)continue;try{await uploadShare(e);n++}catch{failed++}}toast(`${n} tracks prepared · ${failed} failed. Generate a pairing link in Devices.`)}finally{sharing=false}}
async function pcRequest(path,data){const r=await fetch(path,{method:'POST',headers:{'Content-Type':'application/json','X-Relay-Library':'1'},body:JSON.stringify(data)});const j=await r.json();if(!r.ok)throw Error(j.error||'Transfer failed');return j}
let pcSession=null,pcTracks=[],pcReceiving=false;
$('pcReceiveOpen').onclick=()=>{if(!nativeStore||webFiles)return toast('Computer transfers need the local desktop library.');$('pcLink').value='';$('pcReceiveList').replaceChildren();$('pcReceiveStatus').textContent='Paste the local pairing link from the sending computer.';$('pcReceiveStart').disabled=true;pcSession=null;pcTracks=[];$('pcReceiveDialog').showModal()};
$('pcReceiveClose').onclick=()=>{if(!pcReceiving)$('pcReceiveDialog').close()};$('pcReceiveDialog').addEventListener('cancel',e=>{if(pcReceiving)e.preventDefault()});
$('pcConnect').onclick=async()=>{const btn=$('pcConnect');btn.disabled=true;$('pcReceiveStart').disabled=true;pcSession=null;pcTracks=[];$('pcReceiveList').replaceChildren();try{const j=await pcRequest('/api/pc-connect',{link:$('pcLink').value.trim()});pcSession=j.session;pcTracks=(j.tracks||[]).filter(t=>!getCached(t.id));$('pcLink').value='';for(const t of pcTracks){const label=document.createElement('label'),c=document.createElement('input'),name=document.createElement('span');c.type='checkbox';c.value=t.key;c.checked=true;name.textContent=`${t.title} · ${mb(t.size)}`;label.className='transfer-choice-row';label.append(c,name);$('pcReceiveList').append(label)}$('pcReceiveStatus').textContent=pcTracks.length?`${pcTracks.length} missing tracks available. Choose what to receive.`:'No missing shared songs. Prepare tracks on the sending computer.';$('pcReceiveStart').disabled=!pcTracks.length}catch(e){$('pcReceiveStatus').textContent=e.message}finally{btn.disabled=false}};
$('pcReceiveAll').onclick=()=>{for(const c of $('pcReceiveList').querySelectorAll('input'))c.checked=true};$('pcReceiveNone').onclick=()=>{for(const c of $('pcReceiveList').querySelectorAll('input'))c.checked=false};
$('pcReceiveStart').onclick=async()=>{if(pcReceiving||!pcSession)return;const keys=[...$('pcReceiveList').querySelectorAll('input:checked')].map(c=>c.value);if(!keys.length)return;pcReceiving=true;$('pcConnect').disabled=$('pcReceiveClose').disabled=$('pcReceiveStart').disabled=true;let n=0,skipped=0,failed=0;try{for(const key of keys){$('pcReceiveStatus').textContent=`Receiving ${n+skipped+failed+1} of ${keys.length}…`;try{await serialize(async()=>{const target=pcTracks.find(t=>t.key===key);if(getCached(target.id)){skipped++;return}const budget=Math.max(0,Math.floor(prefs.mb*MB-cached.reduce((sum,e)=>sum+e.size,0)));const j=await pcRequest('/api/pc-receive',{session:pcSession,key,budget});if(j.skipped){skipped++;return}if(j.track){cached.push(j.track);remember(j.track.track);refresh();n++}})}catch(e){failed++;console.warn('PC transfer:',e.message);$('pcReceiveStatus').textContent=e.message}}render();$('pcReceiveStatus').textContent=`${n} received · ${skipped} already saved · ${failed} failed. Existing songs kept.`}finally{pcReceiving=false;$('pcConnect').disabled=$('pcReceiveClose').disabled=$('pcReceiveStart').disabled=false}};

// Relay Glass: accessible selection sheet backed by the existing select's value.
// The original select remains the data model (including dynamically generated options).
function installGlassPickers(){
 if(typeof MutationObserver==='undefined'||!document.body||!document.querySelectorAll)return;
 const pickers=new Map();let active=null,opener=null;
 const dialog=document.createElement('dialog');dialog.className='glass-picker-dialog';dialog.setAttribute('aria-labelledby','glassPickerTitle');
 const header=document.createElement('div');header.className='dialog-head';const title=document.createElement('h2');title.id='glassPickerTitle';const close=document.createElement('button');close.type='button';close.textContent='Done';close.className='subtle';header.append(title,close);const list=document.createElement('div');list.className='glass-picker-list';list.setAttribute('role','listbox');list.setAttribute('aria-labelledby','glassPickerTitle');dialog.append(header,list);document.body.append(dialog);
 const labelFor=select=>select.getAttribute('aria-label')||select.labels?.[0]?.querySelector('span,strong')?.textContent?.trim()||select.labels?.[0]?.childNodes[0]?.textContent?.trim()||({replayMonth:'Month',speedMode:'Speed mode',visualSpeedMode:'Speed mode',searchSource:'Search source',groupField:'Group by',groupValue:'Group',sortLibrary:'Sort library',nearbyPhone:'Phone',nearbyMode:'Connection type'}[select.id]||'Choose an option');
 function sync(select,button){const option=select.selectedOptions[0];const label=option?.textContent?.trim()||'Choose';if(button.firstChild.textContent!==label)button.firstChild.textContent=label;if(button.disabled!==select.disabled)button.disabled=select.disabled;if(button.hidden!==select.hidden)button.hidden=select.hidden;const aria=labelFor(select)+': '+label;if(button.getAttribute('aria-label')!==aria)button.setAttribute('aria-label',aria);}
 function show(select,button){if(select.disabled)return;active=select;opener=button;title.textContent=labelFor(select);list.replaceChildren();for(const opt of select.options){const row=document.createElement('button');row.type='button';row.className='glass-picker-option';row.setAttribute('role','option');row.setAttribute('aria-selected',String(opt.selected));row.disabled=opt.disabled||!!opt.closest('optgroup')?.disabled;const label=document.createElement('span');label.textContent=opt.textContent;const mark=document.createElement('span');mark.setAttribute('aria-hidden','true');mark.textContent=opt.selected?'✓':'';row.append(label,mark);row.onclick=()=>{if(!active)return;active.value=opt.value;active.dispatchEvent(new Event('change',{bubbles:true}));sync(select,button);dialog.close();};list.append(row)}button.setAttribute('aria-expanded','true');dialog.showModal();(list.querySelector('[aria-selected="true"]:not(:disabled)')||list.querySelector('button:not(:disabled)')||close).focus();}
 close.onclick=()=>dialog.close();dialog.addEventListener('click',e=>{if(e.target===dialog){const r=dialog.getBoundingClientRect();if(e.clientX<r.left||e.clientX>r.right||e.clientY<r.top||e.clientY>r.bottom)dialog.close()}});dialog.addEventListener('close',()=>{if(opener){opener.setAttribute('aria-expanded','false');opener.focus()}active=opener=null});
 list.addEventListener('keydown',e=>{const items=Array.from(list.querySelectorAll('button:not(:disabled)'));const i=items.indexOf(document.activeElement);if(['ArrowDown','ArrowUp','Home','End'].includes(e.key)&&items.length){e.preventDefault();e.stopPropagation();const j=e.key==='Home'?0:e.key==='End'?items.length-1:Math.max(0,Math.min(items.length-1,i+(e.key==='ArrowDown'?1:-1)));items[j].focus()}});
 for(const select of document.querySelectorAll('select:not([multiple])')){
  const button=document.createElement('button');button.className='glass-select '+(select.classList.contains('themed-select')?'themed-select':'');button.type='button';button.setAttribute('aria-haspopup','listbox');button.setAttribute('aria-expanded','false');const text=document.createElement('span'),arrow=document.createElement('span');arrow.className='glass-chevron';arrow.setAttribute('aria-hidden','true');button.append(text,arrow);select.insertAdjacentElement('afterend',button);select.dataset.relayPicker='true';select.refreshGlass=()=>sync(select,button);button.onclick=e=>{e.preventDefault();e.stopPropagation();show(select,button)};select.addEventListener('change',()=>sync(select,button));new MutationObserver(()=>sync(select,button)).observe(select,{childList:true,subtree:true,attributes:true,characterData:true});pickers.set(select,button);sync(select,button);
 }
 // Existing app code updates values directly, rather than emitting change events.
 // Synchronize only while the document is visible; no effect on playback or storage.
 setInterval(()=>{if(!document.hidden)for(const [s,b] of pickers)if(b.getClientRects().length)sync(s,b)},800);
}
// Relay Glass only updates the surface under the mouse, once per display frame.
function installPointerLighting(){
 const toggle=$('pointerLighting');
 if(!toggle||typeof window.matchMedia!=='function')return;
 const desktop=matchMedia('(hover:hover) and (pointer:fine)');
 const reduced=matchMedia('(prefers-reduced-motion: reduce), (prefers-reduced-transparency: reduce), (forced-colors: active)');
 const surfaces='body > header, body > .player, body > nav :is(button,.import), #searchForm, main .storage, #results .track, .recommend-card, #settings .settings-card, .visual-primary-actions button, .visual-top button';
 let lit=null,next=null,frame=0,x=0,y=0,lastX=-1,lastY=-1;
 function clear(){
  if(frame)cancelAnimationFrame(frame);
  frame=0;next=null;
  if(!lit)return;
  lit.classList.remove('glass-lit');
  lit.style.removeProperty('--shine-x');lit.style.removeProperty('--shine-y');
  lit=null;lastX=lastY=-1;
 }
 function paint(){
  frame=0;
  const node=next;
  if(!node?.isConnected||document.hidden){clear();return}
  const b=node.getBoundingClientRect();
  if(x<b.left||x>b.right||y<b.top||y>b.bottom){clear();return}
  const dx=Math.round(x-b.left),dy=Math.round(y-b.top);
  if(lit!==node){clear();lit=node;lit.classList.add('glass-lit')}
  if(dx!==lastX)lit.style.setProperty('--shine-x',dx+'px');
  if(dy!==lastY)lit.style.setProperty('--shine-y',dy+'px');
  lastX=dx;lastY=dy;
 }
 function move(e){
  if(e.pointerType!=='mouse'||e.buttons){clear();return}
  next=e.target.closest(surfaces);
  if(!next){clear();return}
  x=e.clientX;y=e.clientY;
  if(!frame)frame=requestAnimationFrame(paint);
 }
 function sync(){
  clear();
  const blocked=reduced.matches||prefs.reduceMotion||prefs.lessTransparency;
  toggle.closest('label').hidden=!desktop.matches;
  toggle.checked=prefs.pointerLighting!==false;
  toggle.disabled=blocked;
  document.removeEventListener('pointermove',move);
  if(desktop.matches&&!blocked&&toggle.checked)document.addEventListener('pointermove',move,{passive:true});
 }
 toggle.onchange=()=>{prefs.pointerLighting=toggle.checked;persist();sync()};
 for(const id of ['reduceMotion','lessTransparency'])$(id)?.addEventListener('change',sync);
 for(const media of [desktop,reduced])media.addEventListener?.('change',sync);
 for(const event of ['pointerleave','pointercancel','pointerdown','visibilitychange'])document.addEventListener(event,clear);
 document.addEventListener('scroll',clear,true);
 window.addEventListener('blur',clear);window.addEventListener('resize',clear);
 sync();
}

function setupGlassPreferences(){const motion=$('reduceMotion');if(motion){motion.checked=!!prefs.reduceMotion;document.documentElement.classList?.toggle('relay-reduced-motion',motion.checked);motion.onchange=()=>{prefs.reduceMotion=motion.checked;document.documentElement.classList?.toggle('relay-reduced-motion',motion.checked);persist();updateRaveMode()}}const slider=$('haloIntensity'),label=$('haloIntensityLabel'),solid=$('lessTransparency');if(slider&&label){slider.value=haloIntensity();label.textContent=haloIntensity().toFixed(2)+'×';slider.oninput=()=>{prefs.visualIntensity=Math.max(.5,Math.min(2,Number(slider.value)||1.35));label.textContent=prefs.visualIntensity.toFixed(2)+'×';persist();if(!$('visualDialog').hidden)startVisual()}}if(solid){solid.checked=!!prefs.lessTransparency;document.documentElement.classList?.toggle('relay-solid',solid.checked);solid.onchange=()=>{prefs.lessTransparency=solid.checked;document.documentElement.classList?.toggle('relay-solid',solid.checked);persist()}}}
function installGlassRanges(){const last=new WeakMap(),ranges=[...document.querySelectorAll('input[type=range]')];const draw=el=>{const lo=Number(el.min)||0,hi=Number(el.max)||100,v=Number(el.value)||0;const fill=Math.max(0,Math.min(100,100*(v-lo)/Math.max(.001,hi-lo)))+'%';if(last.get(el)!==fill){last.set(el,fill);el.style.setProperty('--range-fill',fill)}};for(const el of ranges){el.addEventListener('input',()=>draw(el));draw(el)}setInterval(()=>{if(!document.hidden)ranges.forEach(el=>{const dlg=el.closest('dialog');if(!dlg||dlg.open)draw(el)})},500)}
if(typeof MutationObserver!=='undefined'){setupGlassPreferences();installPointerLighting();installGlassPickers();installGlassRanges()}

// Floating glass layout: resize with wrapping controls, font zoom and window size.
(function reserveGlassPanels(){
 if(typeof ResizeObserver!=='function')return;
 const player=document.querySelector('body > .player'),header=document.querySelector('body > header');
 if(!player||!header)return;
 const root=document.documentElement;
 function measure(){
  const p=player.getBoundingClientRect(),h=header.getBoundingClientRect();
  if(p.height>0)root.style.setProperty('--relay-player-footprint',Math.ceil(window.innerHeight-p.top)+'px');
  if(h.height>0)root.style.setProperty('--relay-header-height',Math.ceil(h.height)+'px');
 }
 const observer=new ResizeObserver(measure);observer.observe(player);observer.observe(header);
 window.addEventListener('resize',measure);measure();
})();

window.addEventListener('pywebviewready',async()=>{try{if(!await window.pywebview.api.custom_chrome())return;const bar=document.createElement('div');bar.id='relayChrome';const drag=document.createElement('div');drag.className='pywebview-drag-region';drag.textContent='Relay Music';bar.append(drag);for(const [label,symbol,action] of [['Minimize','—','minimize'],['Maximize / restore','□','toggle'],['Close','×','close']]){const b=document.createElement('button');b.textContent=symbol;b.title=label;b.setAttribute('aria-label',label);b.onclick=()=>window.pywebview.api.window_action(action);bar.append(b)}drag.ondblclick=()=>window.pywebview.api.window_action('toggle');document.body.prepend(bar);document.body.classList.add('relay-custom-chrome');for(const edge of ['n','s','e','w','ne','nw','se','sw']){const grip=document.createElement('div');grip.className='relay-resize relay-resize-'+edge;grip.setAttribute('aria-hidden','true');grip.onpointerdown=e=>{if(e.button===0){e.preventDefault();window.pywebview.api.resize_edge(edge)}};document.body.append(grip)}}catch(e){console.warn('Window chrome:',e)}});

// Studio uses its own bounded graph. No system volume writes, no modification of originals.
if(document.getElementById('studioDialog')?.tagName==='DIALOG')(()=>{
 const dialog=$('studioDialog'),tracks=[],limit=600;let ctx=null,active=[],generation=0,busy=false;
 const status=t=>$('studioStatus').textContent=t;
 const context=()=>ctx||(ctx=new (window.AudioContext||window.webkitAudioContext)());
 function stop(){generation++;for(const s of active){try{s.stop()}catch{}try{s.disconnect()}catch{}}active=[];}
 function field(row,label,key,t,min,max,step){const l=document.createElement('label'),i=document.createElement('input');l.textContent=label+' ';i.type='number';i.min=min;i.max=max;i.step=step;i.value=t[key];i.onchange=()=>{const v=Number(i.value);t[key]=Math.max(min,Math.min(max,Number.isFinite(v)?v:min));i.value=t[key];stop();};l.append(i);row.append(l)}
 function render(){const root=$('studioTracks');root.replaceChildren();tracks.forEach((t,j)=>{const row=document.createElement('section');row.className='studio-track';const title=document.createElement('h3');title.textContent=t.name+' · '+fmt(t.buffer.duration);row.append(title);const canvas=document.createElement('canvas');canvas.width=600;canvas.height=46;canvas.style.width='100%';const g=canvas.getContext('2d'),b=t.buffer.getChannelData(0);g.strokeStyle='#91d7c6';g.beginPath();for(let x=0;x<600;x++){let peak=0,start=Math.floor(x*b.length/600),end=Math.min(b.length,Math.floor((x+1)*b.length/600));for(let k=start;k<end;k+=Math.max(1,Math.floor((end-start)/80)))peak=Math.max(peak,Math.abs(b[k]));g.moveTo(x,23-peak*21);g.lineTo(x,23+peak*21)}g.stroke();row.append(canvas);const inputs=document.createElement('div');inputs.className='studio-fields';for(const [l,k,min,max,step] of [['Start (s)','offset',0,limit,.1],['Trim start (s)','trim',0,t.buffer.duration,.1],['Length (s)','length',.1,limit,.1],['Gain %','gain',0,100,1],['Pan L/R','pan',-100,100,1],['Rate','rate',.5,2,.05],['Bass dB','bass',-12,12,1],['Treble dB','treble',-12,12,1],['Fade in (s)','fadeIn',0,12,.1],['Fade out (s)','fadeOut',0,12,.1]])field(inputs,l,k,t,min,max,step);row.append(inputs);for(const k of ['mute','solo']){const b=document.createElement('button');b.textContent=k+(t[k]?' ✓':'');b.onclick=()=>{stop();t[k]=!t[k];render()};row.append(b)}const remove=document.createElement('button');remove.textContent='Remove';remove.onclick=()=>{stop();tracks.splice(j,1);render()};row.append(remove);root.append(row)})}
 async function add(blob,name,id='',settings={}){if(tracks.length>=8)throw Error('Maximum eight tracks');if(blob.size>80*1024*1024)throw Error('File exceeds Studio 80 MB limit');const probe=new Audio(),url=URL.createObjectURL(blob);try{probe.preload='metadata';probe.src=url;await Promise.race([new Promise((ok,no)=>{probe.onloadedmetadata=ok;probe.onerror=()=>no(Error('Cannot read audio duration'));}),new Promise((_,no)=>setTimeout(()=>no(Error('Audio metadata timed out')),5000))]);if(!Number.isFinite(probe.duration)||probe.duration>limit)throw Error('Studio accepts tracks up to 10 minutes; trim a copy externally first');if(tracks.reduce((n,t)=>n+t.buffer.length*t.buffer.numberOfChannels,0)+probe.duration*context().sampleRate*2>36e6)throw Error('Studio memory limit reached');}finally{probe.removeAttribute('src');probe.load();URL.revokeObjectURL(url)}const buffer=await context().decodeAudioData(await blob.arrayBuffer());if(buffer.duration>limit)throw Error('Studio accepts tracks up to 10 minutes; trim a copy externally first');if(tracks.reduce((n,t)=>n+t.buffer.length*t.buffer.numberOfChannels,0)+buffer.length*buffer.numberOfChannels>36e6)throw Error('Studio memory limit reached');tracks.push({name,id,buffer,offset:0,trim:0,length:Math.min(buffer.duration,limit),gain:80,pan:0,rate:1,bass:0,treble:0,fadeIn:.05,fadeOut:.05,mute:false,solo:false,...Object.fromEntries(Object.entries(settings).filter(([k,v])=>['offset','trim','length','gain','pan','rate','bass','treble','fadeIn','fadeOut','mute','solo'].includes(k)&&((typeof v==='number'&&Number.isFinite(v))||typeof v==='boolean')))});render()}
 function selected(){const solo=tracks.some(t=>t.solo&&!t.mute);return tracks.filter(t=>!t.mute&&(!solo||t.solo))}
 function plan(t){const clamp=(x,a,b)=>Math.max(a,Math.min(b,x));const rate=clamp(t.rate,.5,2),trim=clamp(t.trim,0,t.buffer.duration),offset=clamp(t.offset,0,limit),length=Math.min(clamp(t.length,.1,limit),t.buffer.duration-trim,(limit-offset)*rate);return {rate,trim,offset,length,duration:length/rate}}
 function graph(c,list,when){const sum=c.createGain(),lim=c.createDynamicsCompressor();sum.gain.value=.65/Math.max(1,list.length);lim.threshold.value=-3;lim.knee.value=0;lim.ratio.value=20;sum.connect(lim);lim.connect(c.destination);const sources=[];for(const t of list){const q=plan(t);if(q.length<=0)continue;const s=c.createBufferSource(),g=c.createGain(),pan=c.createStereoPanner(),lo=c.createBiquadFilter(),hi=c.createBiquadFilter();s.buffer=t.buffer;s.playbackRate.value=q.rate;pan.pan.value=Math.max(-1,Math.min(1,t.pan/100));lo.type='lowshelf';lo.frequency.value=180;lo.gain.value=Math.max(-12,Math.min(12,t.bass));hi.type='highshelf';hi.frequency.value=4500;hi.gain.value=Math.max(-12,Math.min(12,t.treble));s.connect(lo).connect(hi).connect(pan).connect(g).connect(sum);const at=when+q.offset,end=at+q.duration,fi=Math.min(q.duration/2,Math.max(0,t.fadeIn)),fo=Math.min(q.duration/2,Math.max(0,t.fadeOut)),v=Math.max(0,Math.min(1,t.gain/100));g.gain.setValueAtTime(fi?0:v,at);g.gain.linearRampToValueAtTime(v,at+fi);g.gain.setValueAtTime(v,end-fo);g.gain.linearRampToValueAtTime(0,end);s.start(at,q.trim,q.length);sources.push(s)}return sources}
 function download(data,name,type){const u=URL.createObjectURL(new Blob([data],{type})),a=document.createElement('a');a.href=u;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(u),30000)}
 function wav(b){const n=b.length,bytes=new ArrayBuffer(44+n*4),v=new DataView(bytes),word=(i,s)=>[...s].forEach((x,j)=>v.setUint8(i+j,x.charCodeAt(0)));word(0,'RIFF');v.setUint32(4,36+n*4,true);word(8,'WAVE');word(12,'fmt ');v.setUint32(16,16,true);v.setUint16(20,1,true);v.setUint16(22,2,true);v.setUint32(24,b.sampleRate,true);v.setUint32(28,b.sampleRate*4,true);v.setUint16(32,4,true);v.setUint16(34,16,true);word(36,'data');v.setUint32(40,n*4,true);const l=b.getChannelData(0),r=b.getChannelData(1);for(let i=0;i<n;i++){v.setInt16(44+i*4,Math.round(Math.max(-1,Math.min(1,l[i]))*32767),true);v.setInt16(46+i*4,Math.round(Math.max(-1,Math.min(1,r[i]))*32767),true)}return bytes}
 async function task(fn){if(busy)return;busy=true;try{await fn()}catch(e){status(e.message||String(e))}finally{busy=false}}
 function savedOptions(){$('studioSaved').replaceChildren();for(const e of cached){const o=document.createElement('option');o.value=e.id;o.textContent=e.track?.title||e.id;$('studioSaved').append(o)}}
 $('studioOpen').onclick=()=>{$('settings').close();audio.pause();savedOptions();dialog.showModal()};$('studioClose').onclick=()=>dialog.close();dialog.addEventListener('close',stop);$('studioStop').onclick=stop;
 $('studioFiles').onchange=()=>task(async()=>{for(const f of $('studioFiles').files)await add(f,f.name);$('studioFiles').value='';status('Tracks ready')});$('studioAddSaved').onclick=()=>task(async()=>{const e=getCached($('studioSaved').value);if(!e)throw Error('Choose saved audio');await add(await entryBlob(e),e.track?.title||e.id,e.id);status('Track ready')});
 $('studioPlay').onclick=()=>task(async()=>{if(powerHold)throw Error('Check headphone volume in the main player first');audio.pause();stop();await context().resume();if(ctx.setSinkId&&ctx.sinkId!==playbackSink)await ctx.setSinkId(playbackSink);active=graph(ctx,selected(),ctx.currentTime+.08);status('Preview playing · Stop to edit')});
 $('studioExport').onclick=()=>task(async()=>{stop();const list=selected(),seconds=Math.max(0,...list.map(t=>{const q=plan(t);return q.offset+q.duration}));if(!seconds)throw Error('Add audible tracks');status('Rendering WAV…');const c=new OfflineAudioContext(2,Math.ceil(seconds*44100),44100);graph(c,list,0);download(wav(await c.startRendering()),'Relay-mix.wav','audio/wav');status('WAV exported')});
 $('studioSave').onclick=()=>download(JSON.stringify({version:1,tracks:tracks.map(({buffer,...t})=>t)},null,2),'Relay-project.json','application/json');$('studioLoad').onclick=()=>$('studioProjectFile').click();$('studioProjectFile').onchange=()=>task(async()=>{const f=$('studioProjectFile').files[0];if(!f)return;const project=JSON.parse(await f.text());if(project.version!==1||!Array.isArray(project.tracks)||project.tracks.length>8)throw Error('Invalid Studio project');stop();tracks.splice(0);render();let missing=0;for(const t of project.tracks){const e=t.id&&getCached(t.id);if(!e){missing++;continue}await add(await entryBlob(e),e.track?.title||e.id,e.id,t)}status(missing?`${missing} external or missing tracks need to be re-added manually`:'Project restored')});
 $('contributorsOpen').onclick=()=>{$('settings').close();$('contributorsDialog').showModal()};$('contributorsClose').onclick=()=>$('contributorsDialog').close();
 // Never continue an independent preview on device changes, wake, or background.
 navigator.mediaDevices?.addEventListener?.('devicechange',stop);window.addEventListener('pagehide',stop);document.addEventListener('visibilitychange',()=>{if(document.hidden)stop()});window.relayStudioStop=stop;
})();

// Local-track crossfade: prepare the outgoing copy before changing the primary source.
// A shared limiter handles both streams; device safety always cancels the outgoing copy.
if(document.getElementById('crossfadeSeconds')?.tagName==='INPUT')(()=>{
 const slider=$('crossfadeSeconds'),label=$('crossfadeLabel');let outgoing=null,serial=0,autoId='',preparing=false;
 const seconds=()=>Math.max(0,Math.min(12,Number(prefs.crossfadeSeconds??3)||0));slider.value=seconds();label.textContent=seconds()+' s';slider.oninput=()=>{prefs.crossfadeSeconds=Number(slider.value);label.textContent=seconds()+' s';persist()};
 function stop(keepGain=false){serial++;if(!outgoing)return;const o=outgoing;outgoing=null;clearTimeout(o.timer);clearInterval(o.tick);try{o.el.pause();o.el.removeAttribute('src');o.el.load();o.node.disconnect();o.gain.disconnect()}catch{}if(o.url)URL.revokeObjectURL(o.url);if(keepGain!==true)transportFade=1;applyVolume(false)}
 window.relayCrossfadeStop=stop;window.relayCrossfadeActive=()=>!!outgoing;
 const originalChoose=choose;
 choose=async function(t){if(preparing){stop();preparing=false;return originalChoose(t)}const old=current,entry=old&&getCached(old.id),next=getCached(t.id),source=audio;stop();if(!seconds()||!old||old.id===t.id||source.paused||source.ended||powerHold||liveId||(!entry&&!old.disk)||(!next&&!t.disk)||source!==localAudio||!visualContext||!visualLimiter)return originalChoose(t);
  const ticket=serial,el=new Audio();let url='',node,gain;preparing=true;try{if(entry?.blob)url=URL.createObjectURL(entry.blob);el.src=url||(entry?nativeUrl(entry.id):'/api/local-audio?id='+encodeURIComponent(old.id));el.preload='auto';el.playbackRate=source.playbackRate;el.preservesPitch=source.preservesPitch;node=visualContext.createMediaElementSource(el);gain=visualContext.createGain();gain.gain.value=0;node.connect(gain).connect(visualLimiter);outgoing={el,node,gain,url};await Promise.race([new Promise((resolve,reject)=>{el.addEventListener('loadedmetadata',resolve,{once:true});el.addEventListener('error',reject,{once:true});el.load()}),new Promise((_,reject)=>setTimeout(()=>reject(Error('crossfade preparation timed out')),750))]);if(ticket!==serial)return;if(source.paused||current!==old||powerHold){stop();return}el.currentTime=source.currentTime;await Promise.race([el.play(),new Promise((_,reject)=>setTimeout(()=>reject(Error("crossfade playback timeout")),750))]);if(ticket!==serial)return;if(source.paused||powerHold){stop();return}const v=Math.min(.8,Math.max(0,Number(prefs.volume)||0)*duckFactor*(prefs.normalize?trackLevel:1));gain.gain.value=v;const o=outgoing;o.timer=setTimeout(stop,4000+seconds()*1000);await originalChoose(t);if(ticket!==serial||!outgoing)return;const begin=()=>{if(ticket!==serial||!outgoing||powerHold)return;cancelTransportFade(0);applyVolume(false);const started=performance.now(),duration=Math.min(seconds(),Math.max(.1,(el.duration-el.currentTime)/el.playbackRate))*1000;o.tick=setInterval(()=>{if(ticket!==serial||powerHold||audio.paused||pausePending){stop();return}if(fadeTimer!==null)cancelTransportFade(transportFade);let x=Math.min(1,(performance.now()-started)/duration);gain.gain.value=Math.min(v,Math.max(0,Number(prefs.volume)||0)*(prefs.normalize?trackLevel:1))*duckFactor*Math.cos(x*Math.PI/2);transportFade=Math.sin(x*Math.PI/2);applyVolume(false);if(x>=1){stop();transportFade=1;applyVolume(false)}},16)};if(!audio.paused&&audio.readyState>=3)begin();else audio.addEventListener('playing',begin,{once:true});}catch(e){if(ticket===serial){stop();if(current===old&&!source.paused)await originalChoose(t)}}finally{preparing=false}};
 localAudio.addEventListener('timeupdate',()=>{if(preparing||outgoing||!seconds()||prefs.repeatOne||audio!==localAudio||audio.paused||liveId||!current||(!getCached(current.id)&&!current.disk))return;const i=queue.findIndex(t=>t.id===current.id),next=queue[i+1],remaining=(audio.duration-audio.currentTime)/audio.playbackRate;if(i>=0&&next&&(getCached(next.id)||next.disk)&&remaining>0&&remaining<=Math.min(seconds()+.16,audio.duration*.42/audio.playbackRate)&&autoId!==current.id){autoId=current.id;choose(next)}});
 localAudio.addEventListener('playing',()=>{if(current?.id!==autoId)autoId=''});localAudio.addEventListener('pause',()=>{if(outgoing?.tick)stop()});window.addEventListener('pagehide',stop);navigator.mediaDevices?.addEventListener?.('devicechange',stop);
})();

// Reuse the player's seek bar and transport. Only the text scrolls.
let activeVerse=-2, followTimer=0, lastReaderTrack=null, lastReaderText=null;
function readingLyrics(){return $('visualDialog').classList.contains('reading-lyrics')}
function setReader(open){
 const page=$('visualDialog');
 page.classList.toggle('reading-lyrics',open);
 $('lyricReader').hidden=!open;
 clearTimeout(followTimer);followTimer=0;
 $('followVerse').hidden=true;
 if(open){
  releaseVisualSurfaces(true);resetVisualClock();visualLastDraw=-1;
  if(prefs.showLyrics===false)setLyricsVisible(true);
  refreshLyrics();ensureInlineLyrics();syncLyricsVisibility();
  $('readerClose').focus({preventScroll:true});
 }else{
  $('verseList').replaceChildren();lastReaderText=lastReaderTrack=null;activeVerse=-2;
  syncLyricsVisibility();resetBass();if(!page.hidden&&(visualArtPending||current&&!$('visualCover').querySelector('img')))refreshVisualArt(current);
  renderTimedLyrics();if(!page.hidden)$('visualLyricsToggle').focus({preventScroll:true});
 }
 if(!page.hidden)startVisual();
}
function refreshReader(content){
 if(!readingLyrics())return;
 const id=current?.id;
 $('readerTrack').textContent=current?[current.title,current.artist].filter(Boolean).join('  ·  '):'Nothing playing';
 if(id===lastReaderTrack&&content===lastReaderText)return;
 lastReaderTrack=id;lastReaderText=content;activeVerse=-2;
 clearTimeout(followTimer);followTimer=0;$('followVerse').hidden=true;
 const list=$('verseList'),frag=document.createDocumentFragment();
 list.classList.toggle('timed',!!timedLyrics.length);
 if(timedLyrics.length){
  for(const cue of timedLyrics){
   const b=document.createElement('button');b.type='button';
   const line=document.createElement('span');line.textContent=cue.text||'♪';
   b.append(line);b.title='Play from '+fmt(cue.time);
   frag.append(b);
  }
 }else if(content){
  for(const line of content.split(/\r?\n/)){
   const text=line.replace(/^\[[^\]]*\]\s*/g,'').trim();if(!text)continue;
   const row=document.createElement('p');row.textContent=text;frag.append(row);
  }
 }else{
  const row=document.createElement('p');row.className='reader-empty';frag.append(row);
 }
 list.replaceChildren(frag);list.scrollTop=0;readerStatus();
}
function readerStatus(){
 const empty=$('verseList').querySelector('.reader-empty');if(!empty)return;
 const id=current?.id;
 const text=!id?'Choose a track to see its lyrics.':captionGenerating.has(id)?'Generating captions…':captionPending.has(id)?'Looking for captions…':'No lyrics yet. Open Edit lyrics to find captions or import a file.';
 if(empty.textContent!==text)empty.textContent=text;
}
function centerVerse(smooth){
 const list=$('verseList'),row=list.children[Math.max(0,activeVerse)];
 if(!row||!timedLyrics.length||followTimer)return;
 const y=row.offsetTop-(list.clientHeight-row.offsetHeight)/2;
 list.scrollTo({top:y,behavior:smooth&&!prefs.reduceMotion&&!matchMedia('(prefers-reduced-motion: reduce)').matches?'smooth':'instant'});
}
function highlightVerse(i){
 if(i===activeVerse)return;
 const rows=$('verseList').children,prev=activeVerse;
 rows[prev]?.removeAttribute('aria-current');rows[i]?.setAttribute('aria-current','true');
 activeVerse=i;centerVerse(prev>=0&&Math.abs(i-prev)===1);
}
function followVerse(){
 clearTimeout(followTimer);followTimer=0;$('followVerse').hidden=true;centerVerse(true);
}
function browseVerses(){
 if(!timedLyrics.length)return;
 clearTimeout(followTimer);$('followVerse').hidden=false;
 followTimer=setTimeout(followVerse,4800);
}
$('verseList').addEventListener('wheel',browseVerses,{passive:true});
$('verseList').addEventListener('touchmove',browseVerses,{passive:true});
$('verseList').addEventListener('keydown',e=>{if(['PageUp','PageDown','ArrowDown','ArrowUp','Tab','Home','End'].includes(e.key))browseVerses()});
$('verseList').onclick=e=>{
 const b=e.target.closest('button');if(!b)return;
 const cue=timedLyrics[Array.prototype.indexOf.call($('verseList').children,b)];
 if(!cue)return;
 if(!canSeek())return toast('Seeking unavailable for this track');
 followVerse();commitSeek(Math.max(0,cue.time+lyricShiftSec));
};
$('readerClose').onclick=()=>setReader(false);
$('readerEdit').onclick=()=>$('lyricsOpen').click();
$('followVerse').onclick=followVerse;
$('inlineLyricsPanel').onclick=()=>setReader(true);
window.addEventListener('resize',()=>{if(readingLyrics())centerVerse(false)});

// Lyrics visibility is independent of imported/cached lyric data.
function setLyricsVisible(on){if(!on&&readingLyrics())setReader(false);prefs.showLyrics=!!on;persist();syncLyricsVisibility();refreshLyrics();if(on)ensureInlineLyrics();}
function syncLyricsVisibility(){const on=prefs.showLyrics!==false,checkbox=$('lyricsVisible'),button=$('visualLyricsToggle');if(checkbox)checkbox.checked=on;if(button){button.textContent='Lyrics';button.setAttribute('aria-pressed',String(readingLyrics()));}}
if($('lyricsVisible'))$('lyricsVisible').onchange=e=>setLyricsVisible(e.target.checked);if($('visualLyricsToggle'))$('visualLyricsToggle').onclick=()=>setReader(true);syncLyricsVisibility();

// Theme is independent of album tint and never modifies playback or library state.
function applyColorTheme(){const mode=['dark','light','system'].includes(prefs.colorTheme)?prefs.colorTheme:'dark';const light=mode==='light'||(mode==='system'&&!!window.matchMedia?.('(prefers-color-scheme: light)').matches);document.documentElement.classList.toggle('relay-light',light);const meta=document.querySelector('meta[name="theme-color"]');if(meta)meta.content=light?'#f4f6fa':'#101319';applyTheme();}
function setupColorTheme(){const picker=$('colorTheme');if(!picker)return;picker.value=prefs.colorTheme||'dark';picker.addEventListener('change',()=>{prefs.colorTheme=picker.value;persist();applyColorTheme()});window.matchMedia?.('(prefers-color-scheme: light)')?.addEventListener?.('change',()=>{if(prefs.colorTheme==='system')applyColorTheme()});applyColorTheme();}
if(typeof MutationObserver!=='undefined')setupColorTheme();

// Opt-in renderer isolation. Never persist test settings or change audio playback.
// Bounded opt-in diagnostic. No titles, audio samples, paths, or artwork are exported.
let relay24Probe=null;
function relay24Start(capture=false){
 relay24Stop();
 const session={schema:'relay-render-profile-2.4',started_utc:new Date().toISOString(),capture,fast_contour:relay24FastContour,samples:[],frames:[],frame_metrics:[],dropped_metrics:0,t0:performance.now(),lastFrame:-Infinity,timer:null};
 relay24Probe=session;
 function sample(){
  if(relay24Probe!==session)return;
  if(session.samples.length>=180){clearInterval(session.timer);return}
  const canvases=['visualCanvas','raveLights'].map(id=>{const c=$(id);return {id,width:c?.width||0,height:c?.height||0}});
  const mem=performance.memory,impulse=typeof room!=='undefined'&&room?.buffer;
  // Buffered time ranges are availability, NOT actual decoded PCM or physical memory.
  let bufferedSeconds=null,bufferedRanges=null;try{if(audio.buffered){bufferedRanges=audio.buffered.length;bufferedSeconds=0;for(let i=0;i<Math.min(bufferedRanges,1000);i++)bufferedSeconds+=Math.max(0,audio.buffered.end(i)-audio.buffered.start(i));}}catch{}
  const observedSampleRate=typeof visualContext!=='undefined'?visualContext?.sampleRate??null:null;
  const fftBytes=visualClockFrames.reduce((sum,f)=>sum+(f?f.db.byteLength+f.bytes.byteLength:0),0);
  session.samples.push({ms:performance.now()-session.t0,backend:typeof relay25HiddenStage!=='undefined'&&relay25HiddenStage?'native-live':raveStageBackend,hidden:document.hidden,paused:audio.paused,js_heap_used:mem?.usedJSHeapSize??null,js_heap_total:mem?.totalJSHeapSize??null,fft_bytes:fftBytes,fft_slots:visualClockFrames.length,halo_arrays_bytes:(haloDisplayFreq?.byteLength||0)+(haloFiltered?.byteLength||0),impulse_pcm_bytes:impulse?impulse.length*impulse.numberOfChannels*4:0,canvas_rgba_estimate_bytes:canvases.reduce((sum,c)=>sum+c.width*c.height*4,0),canvases,palette_entries:paletteCache.size,media_buffered_seconds:bufferedSeconds,media_buffered_ranges:bufferedRanges,web_audio_sample_rate:observedSampleRate,pcm_equivalent_stereo_float32_bytes:bufferedSeconds!==null&&observedSampleRate?bufferedSeconds*observedSampleRate*8:null});
 }
 sample();session.timer=setInterval(sample,1000);return session;
}
function relay24Record(started,realDt,stageMs,w,h,live,calm){
 const a=relay24Probe;if(!a)return;
 const ms=performance.now()-a.t0;
 if(a.frame_metrics.length<12000)a.frame_metrics.push([ms,realDt*1000,stageMs,performance.now()-started,w*h]);
 else a.dropped_metrics++;
 if(!a.capture||!live||calm||relayRenderIsolation==='no-stage'||a.frames.length>=100||ms-a.lastFrame<100)return;
 a.lastFrame=ms;
 a.frames.push({ms,rgb:visualColor.slice(0,3),bass:raveBass,pulse:raveClamp(heavyMotion.pulse),high:raveHigh,points:haloPointBuffer.map(p=>[p[2],p[3]])});
}
function relay24Stop(){const a=relay24Probe;if(a){clearInterval(a.timer);relay24Probe=null}return a}
function relay24Export(a){
 if(!a)return;
 const {timer,t0,lastFrame,...data}=a;
 const url=URL.createObjectURL(new Blob([JSON.stringify(data)],{type:'application/json'}));
 const link=document.createElement('a');link.href=url;link.download='relay-alpha24-render-'+Date.now()+'.json';link.click();
 setTimeout(()=>URL.revokeObjectURL(url),5000);
}

// Alpha 2.5 live native Halo (optional, separate window). Browser stays in control of audio.
let relay25Session=null,relay25HiddenStage=false,relay25LastReport=null,relay26Quiet=false,relay26QuietActive=false,relay27FFT=false,relay27Lights=false,relay27Fast=false,relay27Trim=false,relay27CompareFFT=false;
function relay26QuietEffects(d){
 if(relay26QuietActive)return;relay26QuietActive=true;
 for(const k of ['--pulse','--lyric-beat','--cover-pulse','--heavy-x','--heavy-y','--heavy-angle'])raveSetStyle(d,k,k==='--heavy-angle'?'0deg':k==='--heavy-x'||k==='--heavy-y'?'0%':'0');
 const c=$('raveLights');if(c){const g=raveCanvasContexts.get(c);if(g)raveGradientCache.delete(g);c.width=c.height=1;}
}
function relay26Ack(s,seq){
 if(relay25Session!==s||seq<=s.ack||seq>s.seq)return;
 const previous=s.lastAck;s.ack=seq;s.lastAck=performance.now();
 const t=s.sentTimes.get(seq);if(t!==undefined&&s.latencies.length<12000)s.latencies.push(s.lastAck-t);
 if(previous&&s.intervals.length<12000)s.intervals.push(s.lastAck-previous);
 if(s.status?.isConnected)s.status.textContent=s.mode==='socket-integrated'?'Integrated: Rust contour / original browser surface':'Native Halo '+s.mode+' (separate window); browser Halo off';
}
// One additional FFT snapshot in flight; no audio output or storage.
function relay27IntegratedReady(){const s=relay25Session;return !!(s?.mode==="socket-integrated"&&s.integratedPoints&&performance.now()-s.lastAck<120)}
function relay27FftReset(){
 const s=relay25Session;if(!s)return;s.fftEpoch++;s.fftFrame=null;s.integratedPoints=null;s.fftLast=0;s.fftReset=true;
}
function relay27FftSample(ctx,analyser,now){
 const s=relay25Session;
 if(!s?.fft||!s.startedProcess||!['socket-spectrum','socket-integrated'].includes(s.mode))return null;
 s.fftAnalyser={size:analyser.fftSize,smoothing:analyser.smoothingTimeConstant,rate:ctx.sampleRate};
 if(analyser.fftSize!==2048||Math.abs(analyser.smoothingTimeConstant-.06)>.0001){s.fftFailure='Unsupported analyser configuration';s.fft=false;return null}
 if(s.fftPending&&now-s.fftPending.wall>1500){s.fftFailure="FFT reply timed out (sequence "+s.fftPending.id+")";s.fft=false;s.fftFallbacks++;s.fftFrame=null;return null}
 if(!s.fftPending&&!s.busy&&!s.fftNeedsContour&&now-s.fftSent>=(s.fast?16:32)){
  try{
   if(s.ws.bufferedAmount)return null;
   const pcm=s.fftPcm||(s.fftPcm=new Float32Array(2048));analyser.getFloatTimeDomainData(pcm);
   const b=new ArrayBuffer(8204),v=new DataView(b);v.setUint32(4,++s.fftSeq,true);v.setUint32(8,s.fftReset?1:0,true);
   for(let i=0;i<2048;i++)v.setFloat32(12+i*4,pcm[i],true);
   const reference=s.compareFft?new Float32Array(1024):null;if(reference)analyser.getFloatFrequencyData(reference);
   s.fftPending={reference,id:s.fftSeq,epoch:s.fftEpoch,time:ctx.currentTime-analyser.fftSize/(2*ctx.sampleRate),wall:now};s.fftSent=now;s.fftReset=false;s.ws.send(b);
  }catch(e){s.fftFailure="FFT send: "+String(e.message||e);s.fft=false;s.fftPending=null;s.fftFallbacks++;return null}
 }
 const f=s.fftFrame;s.fftFrame=null;
 if(f&&now-f.wall<120&&f.time<=ctx.currentTime&&ctx.currentTime-f.time<.2)return f;
 if(s.fftLast&&now-s.fftLast<120)return undefined; // retain previous timed spectrum until next update.
 s.fftFallbacks++;return null;
}
function relay27FftReply(s,reply){
 const pending=s.fftPending;if(!pending||reply.getUint32(4,true)!==pending.id)return false;
 s.fftPending=null;s.fftNeedsContour=true;if(pending.epoch!==s.fftEpoch||!s.fft)return true;
 const db=new Float32Array(1024);
 for(let i=0;i<db.length;i++){const x=reply.getFloat32(12+i*4,true);if(!Number.isFinite(x)||x< -160||x>30)return false;db[i]=x;}
 const now=performance.now();if(pending.reference&&s.fftComparison.length<12000){let sum=0,n=0,max=0;for(let i=0;i<1024;i++){const ref=pending.reference[i];if(Number.isFinite(ref)&&ref> -100){const e=db[i]-ref;sum+=e*e;max=Math.max(max,Math.abs(e));n++}}if(n)s.fftComparison.push({bins:n,rmse_db:Math.sqrt(sum/n),max_db:max})}s.fftFrame={db,time:pending.time,wall:now};s.fftLast=now;s.fftHandshake=true;s.fftReplies=(s.fftReplies||0)+1;
 if(s.fftMs.length<12000){s.fftMs.push(now-pending.wall);s.fftComputeUs.push(reply.getUint32(8,true))}return true;
}
function relay27TrimClock(){
 // Release stale FFT history only while native quiet mode is active; preserve up to 0.85s
 // (500ms user offset + selection margin), without changing ring index semantics.
 if(!relay27Trim||!relay25Session?.ack||!relay26Quiet)return;
 const horizon=visualClockLast-.85;
 for(let i=1;i<=visualClockCount;i++){const index=(visualClockHead-i+128)%128;const f=visualClockFrames[index];if(f&&f.time<horizon){for(let j=i;j<=visualClockCount;j++)visualClockFrames[(visualClockHead-j+128)%128]=undefined;visualClockCount=i-1;break;}}
}
function relay26Report(s){return {schema:'relay-live-halo-2.7',mode:s.mode,native_fft:s.fftRequested,native_fft_active:s.fft,native_lights:s.lights,fast_pacing:s.fast,trim_history:relay27Trim,fft_roundtrip_ms:s.fftMs,fft_compute_us:s.fftComputeUs,fft_fallback_samples:s.fftFallbacks,fft_handshake:s.fftHandshake,fft_failure:s.fftFailure,fft_requests:s.fftSeq,fft_replies:s.fftReplies,fft_analyser:s.fftAnalyser,fft_shadow_comparison:s.fftComparison,browser_frame_interval_ms:s.frameMs,browser_stage_submit_ms:s.browserStageMs,quiet_browser_effects:relay26Quiet,elapsed_ms:performance.now()-s.started,submitted:s.seq,acknowledged_seq:s.ack,bridge_busy_skips:s.busySkips,python_queue_drops:s.dropped,ack_latency_ms:s.latencies,ack_interval_ms:s.intervals,rust_decode_contour_us:s.computeUs,gl_cpu_submit_us:s.submitUs,pid:s.pid};}
function relay25Eligible(){
 return !document.hidden&&!$('visualDialog').hidden&&!readingLyrics()&&!audio.paused&&!audio.ended&&audio===localAudio&&!raveReduced()&&relayRenderIsolation==='all';
}
function relay25ResetStage(){
 const c=$('visualCanvas');if(!c)return;
 if(relay25HiddenStage){c.style.visibility='';relay25HiddenStage=false}
}
function relay25HideStage(){
 if(relay25HiddenStage)return;
 const c=$('visualCanvas');if(!c)return;
 const wasHybrid=raveHybridStates.has(c);raveHybridDispose(c);
 const g=raveCanvasContexts.get(c);if(g)raveGradientCache.delete(g);
 c.width=c.height=1;
 let n=c;if(wasHybrid){n=c.cloneNode(false);delete n.dataset.raveBackend;c.replaceWith(n)}
 n.style.visibility='hidden';relay25HiddenStage=true;
}
function relay25Stop(reason='Stopped'){
 const s=relay25Session;if(!s)return;
 relay25Session=null;clearInterval(s.timer);if(s.ws)s.ws.close();relay25ResetStage();relay26QuietActive=false;
 relay25LastReport={...relay26Report(s),reason};
 Promise.resolve().then(()=>window.pywebview?.api?.halo_live?.('stop',s.token)).catch(()=>{});
 if(s.status?.isConnected)s.status.textContent='Native Halo: '+reason+'; original restored';
 startVisual();
}
async function relay25Start(status,mode='pipe'){
 if(relay25Session){relay25Stop('Disabled');return}
 if(!window.pywebview?.api?.halo_live){status.textContent='Native helper requires Relay desktop';return}
 if(!relay25Eligible()){status.textContent='Play a local song in Liquid Halo first';return}
 const token=Date.now().toString(36)+'-'+Math.random().toString(36).slice(2);
 const s={token,status,mode,fft:relay27FFT&&["socket-spectrum","socket-integrated"].includes(mode),fftRequested:relay27FFT&&["socket-spectrum","socket-integrated"].includes(mode),fftEpoch:0,fftSeq:0,fftHandshake:false,fftNeedsContour:false,fftFailure:null,fftAnalyser:null,fftReplies:0,fftPending:null,fftFrame:null,fftLast:0,fftSent:-Infinity,fftReset:true,fftMs:[],fftComputeUs:[],fftFallbacks:0,compareFft:relay27CompareFFT,fftComparison:[],frameMs:[],browserStageMs:[],integratedPoints:null,lights:relay27Lights&&mode!=="pipe"&&mode!=="socket-integrated",fast:relay27Fast&&mode!=="pipe",intervals:[],computeUs:[],submitUs:[],ws:null,started:performance.now(),lastAck:0,lastSent:-Infinity,seq:0,ack:0,busy:false,busySkips:0,dropped:0,latencies:[],sentTimes:new Map(),pid:null,timer:null,startedProcess:false};
 relay25Session=s;status.textContent='Starting native Halo; browser remains active';
 s.timer=setInterval(()=>{
  if(relay25Session!==s)return;
  const now=performance.now();
  if(!relay25Eligible())relay25Stop('Paused, hidden or renderer mode changed');
  else if((s.ack&&now-s.lastAck>1500)||(!s.ack&&now-s.started>10000))relay25Stop('Native renderer timed out');
 },250);
 try{
  const r=await window.pywebview.api.halo_live(mode==='pipe'?'start':mode==='socket-integrated'?'start-integrated':s.lights?'start-direct-lights':'start-direct',token);
  if(relay25Session!==s){if(r?.ok)window.pywebview.api.halo_live('stop',token).catch(()=>{});return}
  if(!r?.ok){relay25Stop(r?.error||'Native startup failed');return}
  s.pid=r.pid;
  if(mode==='pipe'){s.startedProcess=true;startVisual();return}
  if(!Number.isInteger(r.port)||r.port<1||r.port>65535||!(/^[A-Za-z0-9_-]{43}$/).test(r.token))throw Error('Invalid direct endpoint');
  const ws=s.ws=new WebSocket('ws://127.0.0.1:'+r.port+'/'+r.token);ws.binaryType='arraybuffer';
  ws.onopen=()=>{if(relay25Session===s){s.startedProcess=true;startVisual()}else ws.close()};
  ws.onmessage=e=>{if(relay25Session!==s)return;if(!(e.data instanceof ArrayBuffer)||![12,4108,1548].includes(e.data.byteLength)){relay25Stop('Invalid direct ACK');return}const reply=new DataView(e.data),seq=reply.getUint32(0,true);if(e.data.byteLength===4108){if(seq!==0||!relay27FftReply(s,reply))relay25Stop('Invalid FFT reply');return}if(seq!==s.seq){relay25Stop('Unexpected direct ACK');return}
  if(s.mode==='socket-integrated'){
   if(e.data.byteLength!==1548){relay25Stop('Invalid contour reply');return}
   const points=s.integratedPoints||new Float32Array(384);for(let i=0;i<384;i++){const x=reply.getFloat32(12+4*i,true);if(!Number.isFinite(x)||x<0||x>2){relay25Stop('Invalid contour reply');return}points[i]=x}s.integratedPoints=points;
  }else if(e.data.byteLength!==12){relay25Stop('Invalid render ACK');return}if(s.computeUs.length<12000){s.computeUs.push(reply.getUint32(4,true));s.submitUs.push(reply.getUint32(8,true))}relay26Ack(s,seq);s.busy=false};
  ws.onerror=ws.onclose=()=>{if(relay25Session===s)relay25Stop('Direct renderer disconnected')};
 }catch(e){if(relay25Session===s)relay25Stop('Native bridge unavailable: '+String(e.message||e))}
}
function relay25ShouldSkip(calm){
 const s=relay25Session;if(!s)return false;
 if(calm||!relay25Eligible()){relay25Stop('Original renderer required');return false}
 if(!s.ack)return false;if(performance.now()-s.lastAck>1500){relay25Stop('Native renderer stalled');return false}
 if(s.mode==="socket-integrated")return false;
 relay25HideStage();return true;
}
function relay25Send(freq,live){
 const s=relay25Session;if(!s||!s.startedProcess||!live)return;
 const now=performance.now();if(now-s.lastSent<(s.fast?16:32))return;
 // FFT and contour share one socket: never send a contour behind an FFT request.
 if(s.busy||(s.fft&&s.fftPending)||(s.ws&&s.ws.bufferedAmount)){s.busySkips++;return}
 s.lastSent=now;s.busy=true;s.fftNeedsContour=false;
 const values=[];
 if(s.mode==='socket-spectrum'||s.mode==='socket-integrated'){
  if(!haloDisplayFreq||haloDisplayFreq.length!==512){s.busy=false;return}
  values.push(...haloDisplayFreq,...visualColor,raveBass,raveClamp(heavyMotion.pulse),raveHigh,haloIntensity(),raveClamp(heavyMotion.phase),raveClamp(heavyMotion.section));
 }else{
  const points=haloPoints(freq,0,0,1,true,raveBass);
  for(const p of points)values.push(p[2],p[3]);
  values.push(...visualColor,raveBass,raveClamp(heavyMotion.pulse),raveHigh);
 }
 const seq=++s.seq;s.sentTimes.set(seq,now);
 while(s.sentTimes.size>64)s.sentTimes.delete(s.sentTimes.keys().next().value);
 if(s.mode!=='pipe'){
  try{const bytes=new ArrayBuffer(4+4*values.length),view=new DataView(bytes);view.setUint32(0,seq,true);for(let i=0;i<values.length;i++)view.setFloat32(4+4*i,values[i],true);if(s.ws.bufferedAmount)throw Error('Unexpected buffered data');s.ws.send(bytes)}catch(e){relay25Stop('Direct send failed: '+String(e.message||e))}
  return;
 }
 Promise.resolve().then(()=>window.pywebview.api.halo_live('frame',s.token,seq,values)).then(r=>{
  if(relay25Session!==s)return;
  if(!r?.ok){relay25Stop(r?.error||'Native renderer failed');return}
  s.dropped=r.dropped||0;
  relay26Ack(s,r.ack);
 }).catch(()=>{if(relay25Session===s)relay25Stop('Native bridge failed')}).finally(()=>{s.busy=false});
}
function relay25Export(){
 const s=relay25Session;
 const data=s?relay26Report(s):relay25LastReport;
 if(!data)return;
 const url=URL.createObjectURL(new Blob([JSON.stringify(data)],{type:'application/json'}));const link=document.createElement('a');link.href=url;link.download='relay-alpha27-live-'+Date.now()+'.json';link.click();setTimeout(()=>URL.revokeObjectURL(url),5000);
}

function relayShowRenderDiagnostics(){
 if(relayRenderDiagnostic)return;
 const start=performance.now(),phases=[];let heapActive=false,heapBusy=false;const panel=document.createElement('aside');panel.setAttribute('role','dialog');panel.setAttribute('aria-label','Rendering diagnostics');panel.style.cssText='position:fixed;right:12px;bottom:12px;z-index:10000;width:min(360px,calc(100vw - 24px));max-height:80vh;overflow:auto;background:#17212e;color:#fff;padding:12px;border:1px solid #607087;border-radius:12px;font:13px system-ui;box-shadow:0 4px 18px #0005';
 const title=document.createElement('strong');title.textContent='Relay rendering diagnostics';panel.append(title);const desc=document.createElement('p');desc.textContent='Use the same downloaded song. Choose each mode for 20–30 seconds while the external monitor is running. Temporary isolation modes are restored when closed.';panel.append(desc);
 const status=document.createElement('p');panel.append(status);const controls=document.createElement('div');controls.style.cssText='display:flex;gap:6px;flex-wrap:wrap';panel.append(controls);
 function finish(){const a=relayRenderDiagnostic?.current;if(a)a.end=(performance.now()-start)/1000;}
 function choose(mode,isolation){if(typeof relay25Stop!=='undefined'&&relay25Session&&(mode!==relayRenderMode||isolation!=='all'))relay25Stop('Renderer changed');finish();const changed=mode!==relayRenderMode;relayRenderMode=mode;relayRenderIsolation=isolation;document.body.classList.toggle('relay-render-test-static',isolation==='no-css');if(changed)resetRaveCanvasContexts();raveBackgroundAt=-Infinity;const a={mode,isolation,start:(performance.now()-start)/1000,end:0,frames:0,drawSum:0,stageSum:0,lightSum:0,max:0,late:0,pixels:0};phases.push(a);relayRenderDiagnostic.current=a;status.textContent=mode+' / '+isolation+' (phase '+phases.length+')';startVisual();}
 function button(label,action){const b=document.createElement('button');b.type='button';b.textContent=label;b.style.cssText='padding:7px 9px;background:#35465c;color:white;border-radius:7px';b.onclick=action;controls.append(b)}
 function report(){const now=(performance.now()-start)/1000;return ['Relay 5.21.2 render diagnostics', 'Canvas backend is a requested preference, not a GPU counter. JS draw timings do not include deferred GPU execution. Late frames use actual frame intervals; shader submission timing excludes deferred GPU execution.','Start UTC: '+relayRenderDiagnostic.utc,'Requested / actual backend | phase | start/end sec | frames | draw/stage/light ms avg | max draw ms | >40 ms frames | max canvas pixels',...phases.map((a,i)=>[a.mode+' / '+(a.backend||'pending'),a.isolation,(a.start.toFixed(1)+'–'+(a.end||now).toFixed(1)),a.frames,(a.drawSum/Math.max(1,a.frames)).toFixed(2)+' / '+(a.stageSum/Math.max(1,a.frames)).toFixed(2)+' / '+(a.lightSum/Math.max(1,a.frames)).toFixed(2),a.max.toFixed(2),a.late,a.pixels].join(' | '))].join('\n')}
 relayRenderDiagnostic={utc:new Date().toISOString(),current:null};
 button('Hybrid · all',()=>choose('hybrid','all'));button('Software · all',()=>choose('software','all'));button('Browser default · all',()=>choose('browser','all'));button('No halo',()=>choose(relayRenderMode,'no-stage'));button('No background lights',()=>choose(relayRenderMode,'no-lights'));button('Static CSS effects',()=>choose(relayRenderMode,'no-css'));
 button('Copy report',()=>{const text=report();const box=document.createElement('textarea');box.value=text;box.readOnly=true;box.style.cssText='width:100%;height:120px;margin-top:8px;color:#fff;background:#101722';panel.querySelector('textarea')?.remove();panel.append(box);box.select();try{document.execCommand('copy')}catch{}navigator.clipboard?.writeText(text).catch(()=>{});});
 function closeRenderPanel(save){relay24Stop();relay24FastContour=false;finish();if(heapActive||heapBusy){window.pywebview?.api?.python_heap_probe?.('cancel').catch(()=>{});heapActive=false}if(save){try{localStorage.setItem('relay-render-backend',relayRenderMode)}catch{}}const target=save?relayRenderMode:savedRaveBackend(),changed=relayRenderMode!==target;relayRenderMode=target;relayRenderIsolation='all';document.body.classList.remove('relay-render-test-static');relayRenderDiagnostic=null;panel.remove();if(changed)resetRaveCanvasContexts();raveBackgroundAt=-Infinity;startVisual()}
 if(window.pywebview?.api?.python_heap_probe){button('Start Python heap probe',async()=>{if(heapActive||heapBusy)return;heapBusy=true;try{const r=await window.pywebview.api.python_heap_probe('start');heapActive=!!r.active;if(!panel.isConnected&&heapActive){await window.pywebview.api.python_heap_probe('cancel');heapActive=false;return}status.textContent=r.error||'Python probe running · use separately from GPU benchmark'}catch(e){status.textContent='Python probe unavailable'}finally{heapBusy=false}});button('Stop / copy Python probe',async()=>{if(!heapActive||heapBusy)return;heapBusy=true;try{const r=await window.pywebview.api.python_heap_probe('stop');heapActive=false;const text='Relay Python heap probe · 5.21.2\n'+JSON.stringify(r,null,2);const box=document.createElement('textarea');box.value=text;box.readOnly=true;box.style.cssText='width:100%;height:140px;margin-top:8px;color:#fff;background:#101722';panel.querySelector('textarea')?.remove();panel.append(box);box.select();try{document.execCommand('copy')}catch{}navigator.clipboard?.writeText(text).catch(()=>{});status.textContent='Python probe stopped'}catch(e){status.textContent='Python probe failed'}finally{heapBusy=false}})}
 button('Start allocation profile',()=>{relay24Start(false);status.textContent='Allocation profile running (up to 180 samples).'});
 button('Capture native replay',()=>{relay24Start(true);status.textContent='Recording up to 100 live Liquid Halo contours.'});
 button('Stop / export profile',()=>{const a=relay24Stop();if(a){relay24Export(a);status.textContent='Profile exported.'}else status.textContent='Start a profile first.'});
 button('Toggle contour experiment',()=>{if(relay24Probe){status.textContent='Stop profile before changing contour mode.';return}relay24FastContour=!relay24FastContour;status.textContent=relay24FastContour?'Experimental contour filter ON':'Original contour filter ON';});
 button('Toggle live native Halo (pipe)',()=>relay25Start(status));button('Native binary contour',()=>relay25Start(status,'socket-contour'));button('Native binary spectrum / Rust contour',()=>relay25Start(status,'socket-spectrum'));button('Toggle quiet browser effects',()=>{relay26Quiet=!relay26Quiet;status.textContent='Quiet browser effects '+(relay26Quiet?'enabled':'disabled')});button('Integrated Rust contour (original surface)',()=>relay25Start(status,'socket-integrated'));button('Native FFT (next session)',()=>{relay27FFT=!relay27FFT;status.textContent='Native FFT '+(relay27FFT?'ON':'OFF')+' (restart native session)'});button('Native lights (next session)',()=>{relay27Lights=!relay27Lights;status.textContent='Native lights '+(relay27Lights?'ON':'OFF')+' (restart native session)'});button('60 Hz target (next session)',()=>{relay27Fast=!relay27Fast;status.textContent='60 Hz target '+(relay27Fast?'ON':'OFF')+' (restart native session)'});button('FFT parity probe (next session)',()=>{relay27CompareFFT=!relay27CompareFFT;status.textContent='FFT comparison '+(relay27CompareFFT?'ON (extra overhead)':'OFF')});button('Trim stale FFT history',()=>{relay27Trim=!relay27Trim;status.textContent='Trim stale FFT history '+(relay27Trim?'ON':'OFF')});button('Export live transport report',()=>relay25Export());
 button('Use selected backend',()=>closeRenderPanel(true));button('Close / restore',()=>closeRenderPanel(false));
 document.body.append(panel);choose(relayRenderMode,'all');
}
if(typeof document!=='undefined'&&document.addEventListener)document.addEventListener('keydown',e=>{if(!e.repeat&&e.ctrlKey&&e.shiftKey&&e.code==='F9'){e.preventDefault();relayShowRenderDiagnostics()}});

let visualOffsetMs=0,playbackSink='',switchingOutput=false;
try{visualOffsetMs=Math.min(500,Math.max(-200,Number(localStorage.getItem('relay-visual-ms'))||0))}catch{}
$('syncOffset').value=visualOffsetMs;
$('syncValue').textContent=visualOffsetMs+' ms';
$('syncOffset').oninput=e=>{
 visualOffsetMs=+e.target.value;
 $('syncValue').textContent=visualOffsetMs+' ms';
 try{localStorage.setItem('relay-visual-ms',visualOffsetMs)}catch{}
};
async function refreshOutputs(){
 const select=$('playbackOutput'),media=navigator.mediaDevices;
 $('systemSound').hidden=!window.pywebview?.api?.sound_settings;
 const supported=!!(media?.enumerateDevices&&directAudio.setSinkId&&window.AudioContext?.prototype.setSinkId);
 select.disabled=!supported||switchingOutput;
 $('listOutputs').hidden=!supported;
 if(!supported){$('outputMessage').textContent='Use your system sound settings to switch devices.';return}
 $('listOutputs').textContent=media.selectAudioOutput?'Choose device':'Show devices with microphone permission';
 try{
  const list=(await media.enumerateDevices()).filter(d=>d.kind==='audiooutput'&&d.deviceId&&!['default','communications'].includes(d.deviceId));
  $('listOutputs').hidden=!media.selectAudioOutput&&list.length>0&&list.every(d=>d.label);
  select.replaceChildren(new Option('System default',''));
  list.forEach((d,i)=>select.add(new Option(d.label||'Output '+(i+1),d.deviceId)));
  if(playbackSink&&!list.some(d=>d.deviceId===playbackSink)){
   select.add(new Option('Disconnected · select another output',playbackSink));
   cancelRouteResume();localAudio.pause();directAudio.pause();window.relayCrossfadeStop?.();window.relayStudioStop?.();
   $('outputMessage').textContent='Output lost. Playback paused.';
  }
  select.value=playbackSink;
 }catch{$('outputMessage').textContent='Could not list devices. Check sound permissions.'}
}
async function switchOutput(id){
 if(switchingOutput||id===playbackSink)return;
 switchingOutput=true;
 $('playbackOutput').disabled=$('listOutputs').disabled=true;
 try{
  resumeVisualAudio();
  if(!visualContext?.setSinkId||!directAudio.setSinkId)throw Error();
  window.relayStudioStop?.();
  await visualContext.setSinkId(id);
  await directAudio.setSinkId(id);
  playbackSink=id;resetVisualClock();
  $('outputMessage').textContent='Output changed for this session. Windows wake protection monitors the system default.';
 }catch{
  localAudio.pause();directAudio.pause();cancelRouteResume();window.relayCrossfadeStop?.();
  try{await visualContext?.setSinkId(playbackSink);await directAudio.setSinkId(playbackSink)}catch{}
  $('outputMessage').textContent='Switch failed. Check the device and select an output again.';
 }finally{switchingOutput=false;$('listOutputs').disabled=false;await refreshOutputs()}
}
$('playbackOutput').onchange=e=>switchOutput(e.target.value);
$('systemSound').onclick=()=>window.pywebview.api.sound_settings();
$('listOutputs').onclick=async()=>{
 const media=navigator.mediaDevices;
 try{
  if(media.selectAudioOutput){const chosen=await media.selectAudioOutput();await switchOutput(chosen.deviceId)}
  else{
   if(!await confirmRelay('Allow temporary microphone access to list output names? Relay immediately stops the microphone and saves no audio.'))return;
   const stream=await media.getUserMedia({audio:true});stream.getTracks().forEach(t=>t.stop());
  }
  await refreshOutputs();
 }catch{$('outputMessage').textContent='No device selected. System sound settings are also available.'}
};
navigator.mediaDevices?.addEventListener?.('devicechange',()=>{if(playbackSink||$('settings').open)refreshOutputs()});

let speechTimer=0,requestedSong=null,speechManaged=false,speechRequest=0;
function offerSpeech(){
 if(!window.pywebview?.api?.speech_setup||!current)return;
 $('offerSpeech').dataset.track=current.id;
 speechControl('status');
}
async function speechControl(action){
 const api=window.pywebview?.api;
 if(!api?.speech_setup)return;
 clearTimeout(speechTimer);
 const serial=++speechRequest;
 try{
  const s=await api.speech_setup(action);
  if(serial!==speechRequest)return;
  if(!s.supported)return;
  $('speechControls').hidden=false;
  speechManaged=s.managed;
  const quality=$('qualitySpeech');
  if(quality){
    quality.hidden=!s.ready;quality.disabled=s.busy;
    quality.textContent=s.small?'Whisper Small active · return to Base':'Upgrade to Whisper Small · 466 MiB';
    quality.onclick=async()=>{if(await confirmRelay(s.small?'Remove Small and use the standard model again?':'Download the larger multilingual model? It needs 466 MiB of disk space and uses more memory while transcribing.'))speechControl(s.small?'base':'small')}
  }
  $('manageSpeech').hidden=s.ready&&!s.managed;
  $('manageSpeech').disabled=s.busy;
  $('manageSpeech').textContent=s.managed?'Uninstall Whisper':'Install Whisper';
  $('pairSpeechRow').hidden=!s.ready;
  $('pairSpeech').checked=s.paired;
  $('pairSpeech').disabled=s.busy;
  const progress=$('speechProgress');
  progress.hidden=!s.busy;
  if(s.total){progress.max=s.total;progress.value=s.done}else progress.removeAttribute('value');
  const msg=(s.message||(s.ready?'Whisper ready':'Installs only when you choose it.'))+(s.busy&&s.total?' · '+(s.done/1e6).toFixed(1)+' / '+(s.total/1e6).toFixed(1)+' MB':'');
  $('speechMessage').textContent=msg;
  const offer=$('offerSpeech');
  offer.hidden=s.ready||offer.dataset.track!==current?.id||!current;
  offer.disabled=s.busy;
  offer.textContent=s.busy?msg:'Install Whisper · 64 MB';
  if(s.busy){speechTimer=setTimeout(()=>speechControl('status'),600);return}
  const track=requestedSong;requestedSong=null;
  if(track&&track.id===current?.id){
   if(s.ready){if(captionGenerating.has(track.id))setTimeout(()=>{if(current?.id===track.id)generateLocalCaptions(track,true)},200);else generateLocalCaptions(track,true)}
   else $('captionStatus').textContent=msg;
  }
 }catch{$('speechMessage').textContent='Could not reach the local installer.'}
}
$('offerSpeech').onclick=()=>{requestedSong=current;speechControl('install')};
$('manageSpeech').onclick=async()=>{
 if(speechManaged&&!await confirmRelay('Remove the Whisper engine and model? Your saved captions will stay.'))return;
 speechControl(speechManaged?'remove':'install');
};
$('pairSpeech').onchange=e=>speechControl(e.target.checked?'allow':'deny');

// Search the actual settings rows, preserving platform visibility and live controls.
function installSettingsSearch(){
 const dialog=$('settings'),input=$('findSetting'),details=$('advancedSettings'),body=dialog.querySelector('.settings-body');
 const groups=[...body.querySelectorAll(':scope > .settings-section')].map(group=>({
   group,title:group.querySelector('h3').textContent,rows:[...group.querySelector('.settings-card').children]
 }));
 const aliases={spatialSettings:'8d stereo rotate spatial pan width rotation depth reverb headphones drift orbit spin',settingsProfile:'snow holiday name account',speechControls:'whisper ai lyrics transcription',musicFolderPanel:'save location directory',libraryPulse:'beat glow music responsive colour',settingsStyle:'bass bars orbit spectrum visualiser',reduceMotion:'animations',colorTheme:'colour palette'};
 let expanded=null;
 function filter(){
   const words=input.value.toLowerCase().trim().split(/\s+/).filter(Boolean);
   const active=!!words.length;
   $('clearSetting').hidden=!active;
   if(active&&expanded===null)expanded=details.open;
   let count=0;
   for(const {group,title,rows} of groups){
     let hits=0;
     for(const row of rows){
       const key=row.id||row.querySelector('input,select')?.id;
       const text=[title,row.textContent,aliases[key]||''].join(' ').toLowerCase();
       const match=words.every(w=>text.includes(w));
       row.toggleAttribute('data-filter-out',!match);
       if(match&&!row.hidden&&row.style.display!=='none')hits++;
       if(row===details&&active)details.open=match;
     }
     group.toggleAttribute('data-filter-out',active&&!hits);count+=hits;
   }
   if(!active&&expanded!==null){details.open=expanded;expanded=null}
   $('settingsEmpty').hidden=!active||count>0;body.scrollTop=0;
 }
 input.oninput=filter;
 function reset(){input.value='';filter()}
 $('clearSetting').onclick=()=>{reset();input.focus()};
 dialog.addEventListener('close',reset);
 dialog.addEventListener('cancel',e=>{if(input.value){e.preventDefault();reset();input.focus()}});
 $('quickHint').hidden=standaloneWeb;
 $('editProfile').onclick=()=>{dialog.close();openProfile()};
 $('settingsStyle').onchange=e=>{const m=$('raveMode');m.value=e.target.value;m.dispatchEvent(new Event('change',{bubbles:true}))};
}
function installLibraryPulse(){
 const light=document.createElement('div');light.id='libraryLight';light.setAttribute('aria-hidden','true');document.body.prepend(light);
 const motion=matchMedia('(prefers-reduced-motion: reduce)'),page=$('visualDialog'),toggle=$('libraryPulse');
 toggle.checked=prefs.libraryPulse!==false;
 // Keep only timestamp and bass amplitude for Bluetooth output alignment.
 const times=new Float64Array(40),values=new Float32Array(40),db=new Float32Array(24);
 let head=0,count=0,mean=0,last=0,level=0,timer=0;
 const enabled=()=>toggle.checked&&!prefs.reduceMotion&&!motion.matches&&!document.hidden&&page.hidden&&audio===localAudio&&!audio.paused&&!audio.ended&&!audio.seeking;
 function stop(){
   clearTimeout(timer);timer=head=count=0;mean=last=level=0;light.style.opacity='0';
 }
 function sample(){
   timer=0;
   if(!enabled()){stop();return}
   let low=0;
   if(visualAnalyser&&visualContext?.state==='running'&&audio.readyState>=2){
     const ctx=visualContext;
     visualAnalyser.getFloatFrequencyData(db);
     times[head]=ctx.currentTime-visualAnalyser.fftSize/(2*ctx.sampleRate);
     values[head]=motionPeak(db,ctx.sampleRate,visualAnalyser.fftSize,36,130);
     head=(head+1)%times.length;count=Math.min(times.length,count+1);
     const target=outputClockTime(ctx,performance.now())+.020-visualOffsetMs/1000;
     for(let i=1;i<=count;i++){const k=(head-i+times.length)%times.length;
       if(times[k]<=target+.020){if(target-times[k]<.18)low=values[k];break}}
   }
   const kick=raveClamp((low-Math.max(.045,mean*1.08))*3.6+Math.max(0,low-last)*1.25);
   last=low;mean+=(low-mean)*.095;level=Math.max(kick,level*.76);
   const opacity=level<.012?'0':level.toFixed(2);
   if(light.style.opacity!==opacity)light.style.opacity=opacity;
   timer=setTimeout(sample,40)
 }
 function sync(){if(!enabled())stop();else if(!timer)sample()}
 toggle.onchange=()=>{prefs.libraryPulse=toggle.checked;persist();sync()};
 $('reduceMotion').addEventListener('change',sync);motion.addEventListener?.('change',sync);
 for(const event of ['playing','pause','ended','seeking','seeked','emptied','waiting'])localAudio.addEventListener(event,event==='waiting'||event==='emptied'?stop:sync);
 document.addEventListener('visibilitychange',sync);
 new MutationObserver(sync).observe(page,{attributes:true,attributeFilter:['hidden']});
 sync()
}
if($('findSetting')&&typeof MutationObserver!=='undefined'){installSettingsSearch();installLibraryPulse()}

// 8D headphone motion. Both channels keep their original content. The far
// ear gets a small delay and attenuation, with a shared rear distance cue.
var motionGraph;
function syncSpatialAudio(){
 if(!visualContext||!seekGain)return;
 const ctx=visualContext,now=ctx.currentTime;
 const w=prefs.spatialOn&&audio===localAudio&&!audio.paused?(prefs.spatialWidth??72)/100:0;
 const depth=(prefs.spatialDepth??55)/100,dir=prefs.spatialReverse?-1:1;
 if(!motionGraph&&!w)return;
 if(!motionGraph){
  const input=ctx.createGain(),split=ctx.createChannelSplitter(2),merge=ctx.createChannelMerger(2);
  input.channelCountMode='explicit';input.channelCount=2;input.connect(split);
  const turn=ctx.createOscillator(),rear=ctx.createOscillator();
  rear.setPeriodicWave(ctx.createPeriodicWave(new Float32Array([0,1]),new Float32Array([0,0])));
  const mod=(osc,target)=>{const g=ctx.createGain();g.gain.value=0;osc.connect(g).connect(target);return g.gain};
  const ears=[0,1].map(i=>{
    const delay=ctx.createDelay(.002),level=ctx.createGain();
    split.connect(delay,i);delay.connect(level);level.connect(merge,0,i);
    return {delay:delay.delayTime,level:level.gain,lag:mod(turn,delay.delayTime),pan:mod(turn,level.gain),far:mod(rear,level.gain)}
  });
  turn.frequency.value=rear.frequency.value=1/(prefs.spatialPeriod||10);turn.start(now);rear.start(now);
  seekGain.disconnect(ctx.destination);seekGain.connect(input);merge.connect(ctx.destination);
  motionGraph={input,turn,rear,ears,merge}
 }
 const graph=motionGraph;clearTimeout(graph.cleanup);
 const set=(p,v)=>p.setTargetAtTime(v,now,.018);
 for(const osc of [graph.turn,graph.rear])set(osc.frequency,1/(prefs.spatialPeriod||10));
 graph.ears.forEach((e,i)=>{
   const sign=i?-dir:dir;
   const pan=w*.425,back=w*depth*.115,lag=w*depth*.00029;
   set(e.level,1-pan-back);set(e.pan,-sign*pan);set(e.far,back);
   set(e.delay,lag);set(e.lag,sign*lag)
 });
 if(!w)graph.cleanup=setTimeout(()=>{
   if(graph!==motionGraph)return;
   seekGain.disconnect(graph.input);graph.merge.disconnect();seekGain.connect(ctx.destination);
   graph.turn.stop();graph.rear.stop();motionGraph=null
 },170)
}
function installSpatialControls(){
 const fields={Width:72,Period:10,Depth:55,Echo:0},dialog=$('motionDialog');
 function renderMotion(){
   $('motionOn').checked=!!prefs.spatialOn;$('motionReverse').checked=!!prefs.spatialReverse;
   for(const [name,initial] of Object.entries(fields)){
     const val=name==='Echo'?Math.round((prefs.reverb||0)*100):prefs['spatial'+name]??initial;
     $('motion'+name).value=val;$('motion'+name+'Value').textContent=val+(name==='Period'?' s':'%')
   }
   $('motionSummary').textContent=prefs.spatialOn?'On · '+(prefs.spatialPeriod||10)+' s per turn':'Off · Headphone rotation and depth';
   $('motionHelp').textContent=audio===directAudio?'Direct playback has no audio processing. Use a saved track to hear 8D sound.':'Use stereo headphones. Changes apply as you listen.'
 }
 function update(){renderMotion();syncSpatialAudio();persist()}
 $('spatialOpen').onclick=$('spatialMore').onclick=()=>{renderMotion();dialog.showModal()};
 $('motionDone').onclick=()=>dialog.close();
 $('motionOn').onchange=e=>{prefs.spatialOn=e.target.checked;update()};
 $('motionReverse').onchange=e=>{prefs.spatialReverse=e.target.checked;update()};
 for(const name of Object.keys(fields)){
   const el=$('motion'+name);
   el.oninput=()=>{if(name==='Echo')setReverb(+el.value/100);else prefs['spatial'+name]=+el.value;renderMotion();syncSpatialAudio()};
   el.onchange=()=>persist()
 }
 dialog.querySelectorAll('.motionPresets button').forEach((b,i)=>b.onclick=()=>{
   const [spatialWidth,spatialPeriod,spatialDepth,echo]=[[42,18,28,.1],[72,10,55,.2],[94,5,85,.3]][i];
   Object.assign(prefs,{spatialWidth,spatialPeriod,spatialDepth,spatialOn:true});setReverb(echo);update()
 });
 for(const ev of ['playing','pause','emptied','ended'])localAudio.addEventListener(ev,syncSpatialAudio);
 renderMotion()
}
if($('motionDialog')&&typeof MutationObserver!=='undefined')installSpatialControls();

// Relay 5.20. Mixes use local play counts, recency and explicit music metadata.
function blendSong(rgb,epoch){
 const from=visualColor.slice(),start=performance.now();
 const snap=prefs.reduceMotion||document.hidden||matchMedia('(prefers-reduced-motion: reduce)').matches;
 function tick(now){
  if(epoch!==paletteEpoch)return;
  const t=snap?1:Math.min(1,Math.max(0,(now-start)/440)),s=t*t*(3-2*t);
  visualColor=rgb.map((v,i)=>Math.round(from[i]+(v-from[i])*s));
  $('visualDialog').style.setProperty('--art-rgb',visualColor.join(','));applyTheme(t<1);
  if(t<1)requestAnimationFrame(tick)
 }
 tick(start)
}
function localScope(v){return ['local','offline','history','favorites'].includes(v)}
function syncScope(v){
 const sel=$('searchSource');if(!sel||!sel.options)return;
 if(localScope(v))sel.value=v;
 else if(localScope(sel.value))sel.value=standaloneWeb?'openverse':lastSource||'youtube';
 document.body.classList.toggle("browse520",v==="search");sel.refreshGlass?.();
 $('query').placeholder=localScope(v)?'Filter '+(sel.selectedOptions?.[0]?.textContent||v).toLowerCase():'Search music';
 $('query').value=localScope(v)?libraryFilters[v]||'':searchTerm||'';
}
function renderPhoto(){
 const url=localStorage.getItem('relay-photo')||'';
 for(const node of [$('monogram'),$('profileOpen')]){
  if(!node?.style)continue;
  node.classList.toggle('photoOn',!!url);
  node.style.setProperty('--portrait',url.startsWith('data:image/')?'url("'+url+'")':'none')
 }
 if($('adjustPhoto'))$('adjustPhoto').hidden=!url;
 if($('removePhoto'))$('removePhoto').hidden=!url
}
function eligible520(t){
 if(!t||nonMusicQuery(t.title||''))return false;
 if(t.youtubeId||String(t.id).startsWith('yt-')){
  if(!musicCandidate(t))return false;
  return !!t.musicTrack||/^(music|10)$/i.test(t.musicCategory||'')||/ - Topic$|VEVO$/i.test(t.artist||'')||
    /\b(official (audio|music video)|lyrics?|remix|nightcore|instrumental|soundtrack|phonk|sped up|slowed|mashup|lo-?fi|music mix|dj set|visuali[sz]er)\b/i.test(t.title)
 }
 return !!(t.disk||t.local||getCached(t.id)||musicCandidate(t))
}
function mixPicks(ranked,forgotten,recent,familiar){
 const root=$('mixModes');if(!root?.dataset)return ranked;
 const repeat=Object.entries(library).filter(([,x])=>x?.track&&x.played).map(([id,x])=>({t:x.track,plays:listenStats.tracks['track:'+id]?.plays||1,last:x.played,q:'On repeat'})).sort((a,b)=>b.plays-a.plays||b.last-a.last);
 const deep=cached.map(e=>({t:displayEntry(e),last:library[e.id]?.played||0,q:'From your library'})).filter(x=>x.t).sort((a,b)=>a.last-b.last);
 const groups={new:recent,repeat,forgot:forgotten,shelf:deep};
 const pool=groups[root.dataset.kind]||[...ranked,...repeat,...deep],seen=new Set(results.map(t=>t.id)),artists=new Map(),picks=[];
 for(const item of pool){
  const t=item.t;if(seen.has(t.id)||!eligible520(t))continue;
  const key=(t.artist||'').toLowerCase(),n=artists.get(key)||0;
  if(!root.dataset.kind&&key&&n>=3)continue;
  artists.set(key,n+1);seen.add(t.id);picks.push(item);if(picks.length===12)break
 }
 root.picks=picks;$('rollSong').disabled=!picks.length;
 if(!picks.length)$('recommendStatus').textContent=root.dataset.kind==='forgot'?'Favourites you haven’t heard for two weeks will appear here.':'No matching music yet. Try another mix.';
 return picks
}
function upIndex(){return queue.findIndex(t=>t.id===current?.id)}
function ensureQueue(){if(current&&upIndex()<0)queue.unshift(current)}
function enqueueNext(t,tail=false){
 if(t.id===current?.id)return toast('Already playing');
 ensureQueue();queue=queue.filter(x=>x.id!==t.id);queue.splice(tail?queue.length:upIndex()+1,0,t);updatePlayer();toast(tail?'Added to queue':'Playing next · '+t.title)
}
function shuffleUpcoming(){
 ensureQueue();const start=upIndex()+1;
 if(queue.length-start<2)return toast('Add at least two upcoming songs');
 const old=queue[start];for(let i=queue.length-1;i>start;i--){const k=start+Math.floor(Math.random()*(i-start+1));[queue[i],queue[k]]=[queue[k],queue[i]]}
 if(old===queue[start])[queue[start],queue[start+1]]=[queue[start+1],old];
 updatePlayer();if($('nextDialog').open)showNext();else toast('Upcoming songs shuffled')
}
function decks(){try{return JSON.parse(localStorage.getItem('relay-queues'))||[]}catch{return []}}
function showNext(){
 ensureQueue();const first=upIndex()+1,rowbox=$('future'),dialog=$('nextDialog');
 $('queueTitle').textContent='Up next · '+(queue.length-first);$('queueNow').textContent=current?'Playing · '+current.title:'Select a song to begin';
 if(current){const art=document.createElement('span');art.className='cover';cover(art,current);$('queueNow').prepend(art)}
 const saved=$('savedDecks');saved.replaceChildren();
 for(const deck of decks()){
  const b=button('Load '+deck.name,deck.name,()=>{
   const tracks=deck.tracks.map(t=>getCached(t.id)?.track||localTracks.find(x=>x.id===t.id)||library[t.id]?.track||t).filter(t=>t.id!==current?.id);
   queue=[...queue.slice(0,first),...tracks];showNext()
  });
  saved.append(b,button('Delete '+deck.name,'×',()=>{localStorage.setItem('relay-queues',JSON.stringify(decks().filter(x=>x.name!==deck.name)));showNext()}))
 }
 rowbox.replaceChildren();
 const paint=(i)=>{
  const end=Math.min(queue.length,i+50);
  for(;i<end;i++){
   const t=queue[i],at=i,row=document.createElement('div');row.className='deckTrack';
   const move=j=>{if(queue[at]!==t||upIndex()+1!==first){showNext();return}if(j<first||j>=queue.length)return;queue.splice(at,1);queue.splice(j,0,t);showNext()};
   const play=button('Play '+t.title,t.title,()=>{dialog.close();choose(t)});
   const art=document.createElement('span'),text=document.createElement('span'),name=document.createElement('strong'),artist=document.createElement('small');
   art.className='cover';cover(art,t);name.textContent=t.title;artist.textContent=t.artist||'Unknown artist';
   text.append(name,artist);play.replaceChildren(art,text);
   const up=button('Move up','↑',()=>move(at-1)),down=button('Move down','↓',()=>move(at+1));
   up.disabled=at===first;down.disabled=at===queue.length-1;
   row.append(play,up,down,button('Remove from queue','×',()=>{if(queue[at]===t&&upIndex()+1===first)queue.splice(at,1);showNext()}));rowbox.append(row)
  }
  if(end<queue.length){const more=button('Load more songs','Show more',()=>{more.remove();paint(end)});rowbox.append(more)}
 };
 paint(first);if(!rowbox.children.length)rowbox.textContent='Use + Next on a track to add it here.';
 if(!dialog.open)dialog.showModal();updatePlayer()
}
function stopRelay(){
 savePosition(true);cancelRouteResume();closeVideo();resetSeek();++playToken;onlineAttempt=null;
 window.relayCrossfadeStop?.();cancelTransportFade();window.relayStudioStop?.();
 for(const el of [localAudio,directAudio]){el.pause();el.removeAttribute('src');el.load()}
 loadedId=liveId=pendingResume=null;levelGeneration++;
 if(objectUrl){URL.revokeObjectURL(objectUrl);objectUrl=null}
 if($('visualMoreDialog').open)$('visualMoreDialog').close();
 if(!$('visualDialog').hidden)setTab(tab,true);
 current=null;visualArtPending=true;artGeneration++;resetBass();
 $('nowTitle').textContent='Nothing playing';$('nowArtist').textContent='';cover($('nowArt'),null);
 $('seek').value=$('visualSeek').value=0;$('elapsed').textContent=$('duration').textContent='0:00';
 if(navigator.mediaSession){navigator.mediaSession.metadata=null;navigator.mediaSession.playbackState='none'}
 updatePlayer();paintTransport();toast('Playback stopped')
}
const sessionTransfers=new Map();
function paintTransfers(){
 const box=$('transferHistory');if(!box||!$('transferLog').open)return;
 const entries=new Map([...sessionTransfers,...jobs]);box.replaceChildren();
 if(!entries.size)box.textContent='No transfers this session. Your saved music is in Offline.';
 for(const task of [...entries.values()].sort((a,b)=>b.started-a.started)){
    const d=task.display,line=document.createElement('article'),name=document.createElement('strong'),detail=document.createElement('small');
    name.textContent=task.track?.title||task.title||'Audio';
    detail.textContent=[stages[d.stage]||d.stage,d.detail,d.downloaded?mb(d.downloaded):'',d.speed>0?(d.speed/MB).toFixed(2)+' MB/s':'',d.outputAudio?audioLabel(d.outputAudio):''].filter(Boolean).join(' · ');
    line.append(name,detail);box.append(line)
 }
}
function setupRelay520(){
 const quality=$('visualQuality');quality.value=String(prefs.visualFPS||0);quality.refreshGlass?.();
 quality.onchange=()=>{prefs.visualFPS=Number(quality.value);persist()};
 const rate=$('rotationSpeed');rate.value=prefs.turnSpeed||100;
 const turn=()=>{const speed=Number(rate.value)/100;document.documentElement.style.setProperty('--turn-seconds',24/speed+'s');$('rotationText').textContent=speed+'× · '+(24/speed).toFixed(1)+' s per turn'};
 turn();rate.oninput=turn;rate.onchange=()=>{prefs.turnSpeed=Number(rate.value);persist()};
 const spin=$('spinArt');spin.checked=prefs.spinArt!==false;
 spin.onchange=()=>{prefs.spinArt=spin.checked;rotation();persist()};
 const intensity=$('strengthSettings'),other=$('haloIntensity');
 const refreshIntensity=()=>{intensity.value=other.value;$('strengthOutput').textContent=haloIntensity().toFixed(2)+'×'};
 intensity.oninput=()=>{other.value=intensity.value;other.dispatchEvent(new Event('input',{bubbles:true}))};
 other.addEventListener('input',refreshIntensity);refreshIntensity();
 $('manageDeck').onclick=()=>{$('settings').close();showNext()};
 $('tileSettings').onchange=()=>$('tileMode').click();
 const mode=$('tileMode'),grid=on=>{$('tileSettings').checked=on;document.body.classList.toggle('relay-grid',on);mode.textContent=on?'List':'Grid';$('mixTiles').textContent=mode.textContent;mode.setAttribute('aria-pressed',on)};
 $('mixTiles').onclick=()=>mode.click();
 grid(!!prefs.grid520);mode.onclick=()=>{prefs.grid520=!prefs.grid520;grid(prefs.grid520);persist()};
 $('queueDone').onclick=()=>$('nextDialog').close();
 $('playerQueue').onclick=$('quickDeck').onclick=$('queueOpen').onclick=$('visualQueue').onclick=showNext;
 $('stopNow').onclick=$('stopVisual').onclick=stopRelay;
 $('transferOpen').onclick=()=>{$('transferLog').showModal();paintTransfers()};
 $('emptyQueue').onclick=()=>{queue.splice(upIndex()+1);showNext()};
 for(const k of ['visualShuffle','shuffleNext','randomOrder'])$(k).onclick=shuffleUpcoming;
 $('saveDeck').onclick=async()=>{
  const upcoming=queue.slice(upIndex()+1);if(!upcoming.length)return toast('No songs to save');
  let name=await relayDialog('Name this queue',{accept:'Save',title:'Save queue',input:true});if(!name||!name.trim())return;
  name=name.trim().slice(0,32);
  const tracks=upcoming.map(({id,artist,title,disk,local,youtubeId,duration,art})=>({id,artist,title,disk,local,youtubeId,duration,art:art?.startsWith("https://")?art:undefined}));
  try{localStorage.setItem('relay-queues',JSON.stringify([{name,tracks},...decks().filter(d=>d.name!==name)]));showNext()}catch{toast('Not enough storage for this queue')}
 };
 $('mixModes').onclick=e=>{
  const b=e.target.closest('[data-kind]');if(!b)return;
  $('mixModes').dataset.kind=b.dataset.kind==='all'?'':b.dataset.kind;
  for(const el of $('mixModes').querySelectorAll('[data-kind]'))el.setAttribute('aria-pressed',el===b);
  renderRecommendations()
 };
 $('mixModes').firstElementChild.setAttribute('aria-pressed',true);
 $('rollSong').onclick=()=>{const pool=($('mixModes').picks||[]).map(x=>x.t).filter(t=>t.id!==current?.id);if(!pool.length)return toast('No other matches');const t=pool.splice(Math.floor(Math.random()*pool.length),1)[0];queue=[t,...pool];choose(t)};
 const source=$('searchSource'),input=$('query');
 let delay;
 const filter=()=>{libraryFilters[source.value]=input.value;localLimit=250;if(tab!==source.value)setTab(source.value,true);else render()};
 $('searchForm').onsubmit=e=>{e.preventDefault();if(localScope(source.value))filter();else search(input.value)};
 source.onchange=()=>{clearTimeout(delay);if(localScope(source.value)){filter();if(tab==='local'&&!localTracks.length&&!standaloneWeb)refreshLocal()}else if(input.value.trim())search(input.value);else setTab('search',true)};
 input.addEventListener('input',()=>{clearTimeout(delay);if(localScope(source.value))delay=setTimeout(()=>{if(localScope(source.value))filter()},95)});
 $('pickPhoto').onclick=()=>$('photoInput').click();
 $('removePhoto').onclick=()=>{localStorage.removeItem('relay-photo');renderPhoto()};
 let original;
 const photo=$('photoSample'),zoom=$('zoomPhoto'),px=$('photoX'),py=$('photoY');
 function preview(){
  if(!original)return;
  const w=original.naturalWidth,h=original.naturalHeight,side=Math.min(w,h)*100/zoom.value;
  const ctx=photo.getContext('2d');ctx.clearRect(0,0,384,384);ctx.drawImage(original,(w-side)*px.value/100,(h-side)*py.value/100,side,side,0,0,384,384)
 }
 async function editPhoto(url){
  if(!url)return;
  try{const img=new Image();img.src=url;await img.decode();original=img;zoom.value=100;px.value=py.value=50;preview();$('photoCrop').showModal()}
  catch{toast('Could not read this picture')}
 }
 $('adjustPhoto').onclick=()=>editPhoto(localStorage.getItem('relay-photo'));
 $('photoCrop').onclose=()=>{original=null};
 for(const s of [zoom,px,py])s.oninput=preview;
 $('saveCrop').onclick=()=>{try{localStorage.setItem('relay-photo',photo.toDataURL('image/jpeg',.94));renderPhoto();$('photoCrop').close()}catch{toast('Could not save picture')}};
 $('photoInput').onchange=async e=>{
  const file=e.target.files[0];if(!file)return;e.target.value='';
  if(file.size>12000000)return toast('Choose a picture under 12 MB');
  const url=URL.createObjectURL(file);try{await editPhoto(url)}finally{URL.revokeObjectURL(url)}
 };
 const cover=$('visualCover');cover.setAttribute('role','button');cover.tabIndex=0;cover.setAttribute('aria-label','Open lyrics or swipe to change song');
 let anchor,sliding=false;
 const moveArt=x=>{if(!raveMotionDisabled())cover.style.translate=x+'px 0'};
 const resetArt=()=>{anchor=null;cover.style.transition='translate .16s ease-out';cover.style.translate='';cover.style.opacity=''};
 cover.onlostpointercapture=()=>{if(anchor&&!sliding)resetArt()};
 window.addEventListener('online',()=>{if(current&&!$('visualDialog').hidden&&!cover.querySelector('img'))refreshVisualArt(current)});
 cover.onpointerdown=e=>{if(e.isPrimary&&!sliding&&current){anchor=e;cover.style.transition='none';cover.setPointerCapture(e.pointerId)}};
 cover.onpointermove=e=>{if(anchor&&e.pointerId===anchor.pointerId){const at=upIndex(),dx=e.clientX-anchor.clientX;moveArt(at>=0&&queue[at+(dx<0?1:-1)]?dx*.68:0)}};
 cover.onpointercancel=resetArt;
 cover.onpointerup=e=>{
  if(!anchor)return;const dx=e.clientX-anchor.clientX,dy=e.clientY-anchor.clientY;anchor=null;
  if(Math.abs(dx)>40&&Math.abs(dx)>Math.abs(dy)*1.4){
   const dir=dx<0?1:-1,at=upIndex(),to=queue[at+dir],from=current;
   if(at<0||!to){resetArt();return}
   if(raveMotionDisabled()){step(dir);resetArt();return}
   sliding=true;const span=Math.max(160,cover.offsetWidth*1.12);
   cover.style.transition='translate .08s ease-in, opacity .08s';moveArt(-dir*span);cover.style.opacity=0;
   setTimeout(()=>{
    try{if(current===from&&queue[at+dir]===to&&!$('visualDialog').hidden)step(dir)}finally{
    cover.style.transition='none';moveArt(dir*span);void cover.offsetWidth;
    cover.style.transition='translate .145s ease-out, opacity .12s';cover.style.opacity='';cover.style.translate='';sliding=false}
   },82)
  }else{resetArt();if(Math.hypot(dx,dy)<12)setReader(true)}
 };
 let touch;
 document.addEventListener('touchstart',e=>{
  touch=null;if(e.touches.length!==1||e.target.closest('dialog,input,select,textarea,.lyrics-reader,#verseList'))return;
  const pt=e.touches[0],open=!$('visualDialog').hidden;
  if((open&&e.target.closest('#visualDialog'))||(!open&&e.target.closest('.player')))touch={y:pt.clientY,x:pt.clientX,open}
 },{passive:true});
 document.addEventListener('touchend',e=>{
  if(!touch)return;const a=touch;touch=null;const pt=e.changedTouches[0],dy=pt.clientY-a.y;
  if(Math.abs(dy)<65||Math.abs(dy)<1.6*Math.abs(pt.clientX-a.x))return;
  if(a.open&&dy>0)setTab(tab);else if(!a.open&&dy<0&&current)openVisual()
 },{passive:true});
 cover.onkeydown=e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();setReader(true)}};
 const rotation=()=>cover.classList.toggle('turning',prefs.spinArt!==false&&!!current&&!audio.paused&&!document.hidden);
 for(const el of [localAudio,directAudio])for(const ev of ['playing','pause','ended','emptied'])el.addEventListener(ev,rotation);
 document.addEventListener('visibilitychange',rotation);
 const reveal=()=>{$('stemSetup').hidden=$('stemOpen').hidden=!window.pywebview?.api?.separate_audio};
 $('setupSplit').onclick=()=>{$('settings').close();$('stemOpen').click()};
 window.addEventListener('pywebviewready',reveal);reveal();
 $('quickSplit').onchange=()=>{if($('quickSplit').checked)$('fine').checked=false};
 $('fine').onchange=()=>{if($('fine').checked)$('quickSplit').checked=false};
 let target;
 $('stemClose').onclick=()=>$('stems').close();
 $('stemOpen').onclick=()=>{if(!$('splitNow').disabled){target=current;$('stemTrack').textContent=target?.title||'No track selected';$('stemStatus').textContent=captionSaved(target)?'':'Choose a saved or local track first.'}$('stems').showModal()};
 $('splitNow').onclick=async()=>{
  if(!captionSaved(target)){toast('Choose a saved or local track first');return;}
  const execute=consent=>window.pywebview.api.separate_audio(target.id,!!target.disk&&!getCached(target.id)?.native,$('fine').checked,consent,$('quickSplit').checked);
  const note=$('stemStatus');$('splitNow').disabled=true;
  const meter=$('stemMeter');meter.hidden=false;meter.removeAttribute('value');
  let polling=false,ended=false;
  const poll=setInterval(async()=>{
   if(polling||!window.pywebview?.api?.stem_progress)return;
   polling=true;
   try{const state=await window.pywebview.api.stem_progress();if(ended||!state?.stage)return;
    if(state.percent==null)meter.removeAttribute('value');else meter.value=state.percent;
    note.textContent=state.stage+(state.percent!=null?' · ≈ '+state.percent+'%':state.chunks?' · '+state.chunks+' sections':'…')
   }catch{}finally{polling=false}
  },850);
  if($('repairSplit').checked)note.textContent='Preparing a clean installation…';
  try{if(!$('repairSplit').checked)note.textContent='Preparing export…';let r=await execute($('repairSplit').checked);$('repairSplit').checked=false;
   if(r.setup){if(!await confirmRelay('Install private copies of Demucs, CPU PyTorch, FFmpeg and compatible Python? Windows may also ask to install the Microsoft Visual C++ runtime if missing. Allow 4 GB free. Audio stays on this computer.')){note.textContent='Cancelled';return}
    note.textContent='Installing and separating locally. This can take a while…';r=await execute(true)}
   note.textContent=r.message
  }catch(e){note.textContent='Could not reach desktop separation. '+String(e?.message||'Restart Relay and try again.').slice(0,220)}finally{ended=true;clearInterval(poll);meter.hidden=true;$('splitNow').disabled=false}
 }
}
if(typeof MutationObserver!=='undefined'&&$('tileMode')?.tagName==='BUTTON')setupRelay520();

window.relayIdleForUpdate=()=>!current&&audio.paused&&!jobs.size&&!captionGenerating.size&&!captionPending.size&&!document.querySelector('dialog[open]')&&!$('splitNow').disabled&&!document.querySelector('progress:not([hidden]):not([value])');
if(typeof document.querySelector==='function'&&document.querySelector('body > nav')){
 const rail=document.querySelector('body > nav');
 let goal=0,frame=0;
 const glide=()=>{const delta=goal-rail.scrollTop;rail.scrollTop=Math.abs(delta)<2?goal:rail.scrollTop+delta*.34;
 frame=Math.abs(delta)<2?0:requestAnimationFrame(glide)};
 const halt=()=>{cancelAnimationFrame(frame);frame=0};
 rail.addEventListener('pointerdown',halt);
 rail.addEventListener('keydown',halt);
 rail.addEventListener('wheel',e=>{
  if(innerWidth<850||prefs.reduceMotion||e.ctrlKey||e.deltaMode===2||Math.abs(e.deltaY)<48||matchMedia('(prefers-reduced-motion: reduce)').matches){halt();return}
  const maximum=rail.scrollHeight-rail.clientHeight;if(maximum<=0)return;
  if(!frame)goal=rail.scrollTop;
  e.preventDefault();goal=Math.max(0,Math.min(maximum,goal+e.deltaY*(e.deltaMode?16:.74)));
  if(!frame)frame=requestAnimationFrame(glide)
 },{passive:false});
 let previous=0;
 window.addEventListener('scroll',()=>{
  const y=window.scrollY;
  if(Math.abs(y-previous)<16&&y>50)return;
  document.body.classList.toggle('browsingSongs',y>120&&y>previous);previous=y
 },{passive:true})
}
// Alpha 2.9: explicitly opt-in native output. Web Audio is the normal DSP/Halo path.
(function relay29NativeOutput(){
 let active=false,busy=false,closing=false,dialog=null,timer=null,track=null,last=0,wasPlaying=false,previous=null;
 const bins=new Float32Array(1024),bytes=new Uint8Array(1024);
 function publish(r){
  const q=r.spectrum;let sp=null;let db=q?.db10;
    if(q?.db10_le&&typeof atob==="function"){try{const raw=atob(q.db10_le);if(raw.length===2048){const view=new DataView(Uint8Array.from(raw,c=>c.charCodeAt(0)).buffer);db=Array.from({length:1024},(_,i)=>view.getInt16(i*2,true));}}catch{db=null}}
  if(q&&Array.isArray(db)&&db.length===1024&&q.sample_rate>0&&db.every(Number.isFinite)){for(let i=0;i<1024;i++){bins[i]=db[i]/10;bytes[i]=Math.max(0,Math.min(255,Math.floor(255*(bins[i]+100)/70)))}sp={db:bins,bytes,sample_rate:q.sample_rate,seq:q.seq,position:q.position,window_center_estimate:q.window_center_estimate,compute_us:q.compute_us};}
  window.relay30State={...r,spectrum:sp,received:performance.now()};
  if(!$("visualDialog").hidden)startVisual();
 }
 const bridge=()=>window.pywebview?.api?.native_output;
 const call=async(action,value=null)=>{const fn=bridge();if(!fn)throw Error('Native WebView bridge method missing');const result=await fn(action,value);if(!result?.ok){const e=Error(result?.error||'Native command failed');e.detail=result;throw e}return result;};
 function localTrack(){
  if(!current||audio!==localAudio||liveId||loadedId!==current.id)return null;
  const u=new URL(audio.src,location.href);
  if(u.origin!==location.origin||!['/api/local-audio','/api/saved-audio'].includes(u.pathname)||u.searchParams.get('id')!==current.id)return null;
  return {id:current.id,local:u.pathname==='/api/local-audio',position:Number.isFinite(audio.currentTime)?audio.currentTime:0};
 }
 async function finish(reason,resume){
  if(!active||closing)return;closing=true;clearTimeout(timer);
  try{await call('stop')}catch(e){dialog.querySelector('[data-message]').textContent='Could not confirm native output stopped. Close Relay before normal playback: '+e.message;closing=false;return}
  active=false;window.relay29NativeActive=false;window.relay30State=null;closing=false;busy=false;
  if(dialog.open)dialog.close();
  if(previous===audio&&current?.id===track?.id){try{audio.currentTime=last}catch{}if(resume)playAudio()}
  if(!$("visualDialog").hidden)startVisual();if(reason)toast(reason);
 }
 async function run(action,value){
  if(!active||busy||closing)return;
  busy=true;
  try{
   const r=await call(action,value);if(!active||closing)return;
   if(action==="spectrum")publish(r);else {window.relay30State={...r,spectrum:null,received:performance.now()};if(r.playing&&!$("visualDialog").hidden)startVisual();}if(Number.isFinite(r.position))last=r.position;
   const seek=dialog.querySelector('[data-seek]'),label=dialog.querySelector('[data-message]');
   seek.disabled=!(r.duration>0);seek.max=r.duration>0?r.duration:1;if(document.activeElement!==seek)seek.value=last;
   label.textContent=fmt(last)+' / '+(r.duration>0?fmt(r.duration):'Unknown')+(r.playing?' - playing':r.paused?' - paused':'')+' | underruns: '+(r.starvation||0);
   if(r.finished){busy=false;await finish('Native track ended. Normal player restored.',false);return}
  }catch(e){busy=false;await finish('Native audio fallback: '+e.message,wasPlaying);return}
  busy=false;
 }
 function poll(){if(!active||closing)return;run($('visualDialog').hidden?'status':'spectrum').finally(()=>{if(active&&!closing)timer=setTimeout(poll,$('visualDialog').hidden?250:50)})}
 async function open(){
  if(active)return;
  if(powerHold){toast("Playback held. Check audio output first.");return}
  track=localTrack();if(!track){toast('Select a saved or scanned local track first.');return}
  if(!confirm('Try experimental native output? Native EQ, gain, stereo width, reverb and Halo are experimental. Pitch-preserving tempo uses FFmpeg streaming; crossfade and full device protection remain in normal playback. Native volume is capped at 20%.'))return;
  previous=audio;wasPlaying=!audio.paused;last=track.position;active=true;window.relay29NativeActive=true;busy=true;
  window.relayCrossfadeStop?.();window.relayStudioStop?.();audio.pause();levelGeneration++;cancelAnimationFrame(visualFrame);visualFrame=0;releaseVisualSurfaces(true);
  $('visualMoreDialog')?.close();
  dialog=document.createElement('dialog');
  dialog.innerHTML='<div class="dialog-head"><h2>Native audio experiment</h2></div><p>Rust streaming output. Native PCM spectrum feeds the original Halo behind this dialog. Normal Relay restores full effects.</p><p data-message>Opening local track...</p><p data-tags></p><input type="range" data-seek min="0" max="1" step="0.1" disabled aria-label="Native position"><div class="transport"><button data-pause>Pause</button><button data-resume>Play</button><label>Volume <input data-volume type="range" min="0" max="0.2" step="0.01" value="0.15"></label></div><div data-dsp></div><label>Speed (preserves pitch) <input data-speed type="range" min="0.5" max="2" step="0.05" value="1"></label><button data-next>Next local queue track</button><button data-meta>Read native tags</button><button data-return class="primary">Return to normal playback</button><button data-stop>Stop native output</button>';
  document.body.append(dialog);dialog.showModal();
  dialog.addEventListener('cancel',e=>{e.preventDefault();finish('',false)});
  dialog.addEventListener('close',()=>dialog.remove(),{once:true});
  dialog.querySelector('[data-pause]').onclick=()=>run('pause');
  dialog.querySelector('[data-resume]').onclick=()=>run('resume');
  dialog.querySelector('[data-seek]').onchange=e=>run('seek',Number(e.target.value));
  dialog.querySelector('[data-volume]').onchange=e=>run('volume',Number(e.target.value));
  const cfg={gain:1,bass:1,treble:1,width:1,reverb:0},dsp=dialog.querySelector('[data-dsp]');
  // Use familiar native range inputs, separate from saved song settings.
  if(dsp.append)for(const [key,max] of Object.entries({gain:2,bass:2,treble:2,width:2,reverb:1})){
   const label=document.createElement('label'),slider=document.createElement('input');label.textContent=key+' ';slider.type='range';slider.min='0';slider.max=String(max);slider.step='.05';slider.value=String(cfg[key]);slider.onchange=()=>{cfg[key]=Number(slider.value);run('dsp',{...cfg})};label.append(slider);dsp.append(label);
  }
  dialog.querySelector('[data-speed]').onchange=e=>run('speed',Number(e.target.value));
  const nextTrack=()=>{const i=queue.findIndex(t=>t.id===track?.id),t=i>=0?queue[i+1]:null,e=t?getCached(t.id):null;return t&&(t.disk||e?.native)?{t,e,id:t.id,local:!e?.native,position:0}:null;};
  async function prefetchNext(){const n=nextTrack();if(n)try{await call('prefetch',{id:n.id,local:n.local,position:0})}catch{}}
  dialog.querySelector('[data-next]').onclick=async()=>{
   if(busy||closing)return;const n=nextTrack();if(!n){toast('No next local queue track.');return}
   busy=true;clearTimeout(timer);
   try{track={id:n.id,local:n.local,position:0};last=0;setCurrent(n.t);loadAudio(n.t,n.e,false,false);previous=audio;resetBass();await call('open',track);await call('resume');await prefetchNext();busy=false;poll()}
   catch(e){busy=false;await finish('Native switch fallback: '+e.message,true)}
  };
  dialog.querySelector('[data-meta]').onclick=async()=>{if(busy)return;busy=true;try{const r=await call('metadata');dialog.querySelector('[data-tags]').textContent=[r.metadata?.title,r.metadata?.artist,r.metadata?.album].filter(Boolean).join(' - ')}catch(e){await finish('Native metadata failed: '+e.message,wasPlaying)}finally{busy=false}};
  dialog.querySelector('[data-return]').onclick=()=>finish('',true);
  dialog.querySelector('[data-stop]').onclick=()=>finish('',false);
  try{await call('start',track);if(!active||closing)return;busy=false;await run('resume');if(typeof queue!=='undefined')await prefetchNext();poll()}catch(e){busy=false;await finish('Native audio fallback: '+e.message,wasPlaying)}
 }
 let autoBusy=false,autoRunning=false,autoTimer=null,autoStopPromise=null,autoOwned=false,autoEpoch=0;
 let preflight={state:'not_run'};
 async function autoPoll(epoch){if(!autoRunning||epoch!==autoEpoch)return;try{if(!autoBusy){autoBusy=true;const r=await call('spectrum');if(autoRunning&&epoch===autoEpoch)publish(r);autoBusy=false}}catch(e){autoBusy=false;if(epoch===autoEpoch){window.relay30State={error:e.message,received:performance.now()};autoRunning=false}}if(autoRunning&&epoch===autoEpoch)autoTimer=setTimeout(()=>autoPoll(epoch),50)}
 function resetAuto(){autoOwned=false;window.relay29NativeActive=false;window.relay30State=null;autoBusy=false}
 window.relay30AutoStop=()=>{
  if(autoStopPromise)return autoStopPromise;
  autoEpoch++;autoRunning=false;clearTimeout(autoTimer);
  if(!autoOwned){resetAuto();return Promise.resolve()}
  autoStopPromise=call('stop').then(resetAuto).finally(()=>{autoStopPromise=null});return autoStopPromise;
 };
 async function autoOpen(){
  await window.relay30AutoStop();
  const epoch=++autoEpoch;const ready=await call('available');if(epoch!==autoEpoch)throw Error('Native start cancelled');if(!ready.available){const e=Error(ready.reason||'Native helper not configured');e.detail=ready;throw e}
  autoOwned=true;audio.pause();window.relay29NativeActive=true;
  try{const r=await call('start',{id:'relay-auto-test-v1',local:false,position:0});if(epoch!==autoEpoch)throw Error('Native start cancelled');return {r,epoch,ready}}
  catch(e){if(e.detail?.session_alive===false)resetAuto();await window.relay30AutoStop();throw e}
 }
 window.relay30AutoStart=async()=>{
  try{const {epoch}=await autoOpen();await call('volume',.04);if(epoch!==autoEpoch)throw Error('Native start cancelled');await call('resume');if(epoch!==autoEpoch)throw Error('Native start cancelled');autoRunning=true;autoPoll(epoch)}
  catch(e){await window.relay30AutoStop();throw e}
 };
 window.relay30AutoSeek=async()=>{const epoch=autoEpoch;autoBusy=true;try{await call('seek',10);const r=await call('spectrum');if(epoch===autoEpoch)publish(r)}finally{autoBusy=false}};
 window.relay30PreflightStatus=()=>preflight;
 window.relay30Preflight=()=>{
  if(preflight.state==='running')return;
  preflight={state:'running',bridge_exposed:typeof bridge()==='function'};
  (async()=>{try{const {r,ready}=await autoOpen();preflight.diagnostics=ready;preflight.helper_pid=r.helper_pid;
    if(!r.paused||r.playing||!(r.duration>0)||!r.helper_pid)throw Error('Native paused-open handshake invalid');
    await window.relay30AutoStop();preflight.state='passed';
   }catch(e){preflight.error=e.message;preflight.diagnostics=e.detail?.diagnostics||e.detail||preflight.diagnostics||null;
    try{await window.relay30AutoStop()}catch(stopError){preflight.cleanup_error=stopError.message}
    preflight.state='failed';
   }})();
 };
 window.relay29StopNative=()=>finish("Native output stopped after device or power change.",false);
 // Prevent standard player starts while native output owns the experiment.
 for(const el of [localAudio,directAudio])el.addEventListener('play',()=>{if(active){el.pause();finish('Normal player interrupted native experiment; stopped for safety.',false)}});
 document.addEventListener('visibilitychange',()=>{if(document.hidden&&active)finish('Native output stopped while hidden.',false)});
 async function install(){
  try{if(new URLSearchParams(location.search||'').has('autoBenchmark'))return;if(!bridge()||!(await call('available')).available||document.getElementById('relay29Native'))return;
   const panel=$('visualMoreDialog');if(!panel)return;
   const b=document.createElement('button');b.id='relay29Native';b.className='subtle';b.textContent='Try native audio (experimental)';b.onclick=open;panel.append(b);
  }catch{}
 }
 window.addEventListener('pywebviewready',install);install();
})();

/* Alpha 2.7.1: isolated, opt-in benchmark controller. Renderer unchanged. */
(()=>{
 if(!new URLSearchParams(location.search).has('autoBenchmark'))return;
 let enabled=false,phase=null,transition=false,problem=null,measure=null,finished=null,generation=0,failure=null;
 const phaseConfig={
  halo_browser:{},halo_rust_quiet:{mode:'socket-spectrum',quiet:true},halo_trim:{mode:'socket-spectrum',quiet:true,trim:true},
  halo_fft:{mode:'socket-spectrum',quiet:true,fft:true},halo_fft_fast:{mode:'socket-spectrum',quiet:true,fft:true,fast:true},
  halo_native_lights:{mode:'socket-spectrum',quiet:true,fft:true,lights:true},
  halo_integrated:{mode:'socket-integrated',fft:true},halo_native_audio:{audio:true},halo_browser_repeat:{}
 };
 const delay=ms=>new Promise(r=>setTimeout(r,ms));
 async function until(test,gen,label,ms=20000){const deadline=performance.now()+ms;while(performance.now()<deadline){if(gen!==generation)throw Error('Cancelled');if(test())return;await delay(100)}throw Error('Timed out: '+label)}
 function status(){
  const cfg=phaseConfig[phase]||{},s=relay25Session;
  if(cfg.audio){const n=window.relay30State,sp=n?.spectrum,valid=!!(window.relay29NativeActive&&n?.playing&&sp&&performance.now()-n.received<250&&!document.hidden&&!$('visualDialog').hidden&&!raveReduced());return {ok:true,valid,transition,problem:problem||n?.error||null,phase,playing:!!n?.playing,time:n?.position||0,mode:'native-audio',ack:sp?.seq||0,pid:n?.helper_pid||null,fft_active:false,native_pcm_fft:!!sp,fft_compute_us:sp?.compute_us??null,window_center_estimate:sp?.window_center_estimate??null,width:innerWidth,height:innerHeight,dpr:devicePixelRatio,visual_fps:prefs.visualFPS||0,context_rate:sp?.sample_rate||null,starvation:n?.starvation||0};}

  const playback=!window.relay29NativeActive&&audio===localAudio&&current?.id==='relay-auto-test-v1'&&!audio.paused&&!audio.ended&&!audio.seeking&&audio.readyState>=2&&visualContext?.state==='running'&&!document.hidden&&!$('visualDialog').hidden&&!raveReduced();
  const native=!!(s&&s.mode===cfg.mode&&s.ack>0&&performance.now()-s.lastAck<600&&s.fft===!!cfg.fft&&s.lights===!!cfg.lights&&s.fast===!!cfg.fast&&(cfg.mode==='socket-integrated'?relay27IntegratedReady()&&!relay25HiddenStage:relay25HiddenStage)&&(!cfg.fft||(s.fftHandshake&&s.fftLast>0&&performance.now()-s.fftLast<1000)));
  const ok=playback&&(cfg.mode?native:!s&&!relay25HiddenStage)&&relay26Quiet===!!cfg.quiet&&relay27Trim===!!cfg.trim;
  return {ok:true,valid:!!ok,transition,problem,phase,playing:!!playback,time:audio.currentTime,mode:s?.mode||'browser',ack:s?.ack||0,pid:s?.pid||null,fft_active:!!s?.fft,fft_replies:s?.fftMs.length||0,hidden_stage:relay25HiddenStage,width:innerWidth,height:innerHeight,dpr:devicePixelRatio,visual_fps:prefs.visualFPS||0,context_rate:visualContext?.sampleRate||null,fft_fallbacks:s?.fftFallbacks||0,fft_handshake:!!s?.fftHandshake,fft_total_replies:s?.fftReplies||0,fft_age_ms:s?.fftLast?performance.now()-s.fftLast:null,fft_failure:s?.fftFailure||null,fft_pending:s?.fftPending?.id||null,fft_requests:s?.fftSeq||0,fft_analyser:s?.fftAnalyser||null,ack_age_ms:s?.lastAck?performance.now()-s.lastAck:null,ready_state:audio.readyState,paused:audio.paused,seeking:audio.seeking,ended:audio.ended,media_error:audio.error?.code||null,context_state:visualContext?.state||null,document_hidden:document.hidden,visual_hidden:$('visualDialog').hidden,reduced:raveReduced(),track:current?.id||null,quiet:relay26Quiet,trim:relay27Trim,fast:!!s?.fast,lights:!!s?.lights,failure,last_renderer:!s&&cfg.mode&&typeof relay25LastReport!=='undefined'&&relay25LastReport?{reason:relay25LastReport.reason,fft_failure:relay25LastReport.fft_failure,fft_requests:relay25LastReport.fft_requests,fft_replies:relay25LastReport.fft_replies}:null}
 }
 function stop(){if(window.relay29NativeActive)window.relay30AutoStop?.().catch(e=>{problem=e.message});if(relay25Session)relay25Stop('Benchmark phase finished');audio.pause();relay26Quiet=false;relay27FFT=false;relay27Lights=false;relay27Fast=false;relay27Trim=false;relay27CompareFFT=false;}
 async function prepare(id){
  if(transition)throw Error('Transition busy');
  transition=true;problem=null;failure=null;measure=null;finished=null;phase=id;const gen=++generation;
  try{
   stop();if(window.relay30AutoStop)await window.relay30AutoStop();await delay(300);if(gen!==generation)return;const cfg=phaseConfig[id];if(typeof relay25LastReport!=="undefined")relay25LastReport=null;
   Object.assign(prefs,{raveMode:'rave',reduceMotion:false,normalize:false,rate:1,volume:.04,reverb:0,repeatOne:false,showLyrics:false,visualFPS:60});
   relayRenderIsolation='all';relay26Quiet=!!cfg.quiet;relay27FFT=!!cfg.fft;relay27Lights=!!cfg.lights;relay27Fast=!!cfg.fast;relay27Trim=!!cfg.trim;
   const t={id:'relay-auto-test-v1',title:'Relay diagnostic signal',artist:'Local benchmark',duration:85,local:true,art:''};
   if(cfg.audio){setCurrent(t);loadAudio(t,{id:t.id,native:true},false,false);openVisual(true);await window.relay30AutoStart();await until(()=>status().valid,gen,'native output spectrum');return;}
   resumeVisualAudio();setCurrent(t);loadAudio(t,{id:t.id,native:true},true,false);openVisual(true);
   await until(()=>audio===localAudio&&!audio.paused&&!audio.seeking&&audio.readyState>=2&&audio.currentTime>.15&&visualContext?.state==='running',gen,'local playback');
   if(cfg.mode){await relay25Start({isConnected:false,textContent:''},cfg.mode);if(gen!==generation)return;await until(()=>{const st=status();if(st.fft_failure||st.last_renderer?.reason)throw Error(st.fft_failure||st.last_renderer.reason);return st.valid},gen,'native renderer / FFT handshake')}
   else await until(()=>status().valid,gen,'browser playback');
  }catch(e){if(gen===generation){failure=status();problem=String(e.message||e);stop()}}finally{if(gen===generation)transition=false}
 }
 function summary(){
  const s=relay25Session;
  return {status:status(),frame_interval_ms:measure?.frames||[],browser_stage_submit_ms:measure?.stages||[],transport:s?relay26Report(s):null,measurement_start:measure?.position??null,measurement_end:status().time,start_ack:measure?.ack||0,start_fft_fallbacks:measure?.fallbacks||0};
 }
 window.relayAutoEnable=()=>{enabled=true;return true};
 window.relayAutoFrame=(dt,stage)=>{if(measure&&measure.frames.length<12000){measure.frames.push(dt*1000);measure.stages.push(stage)}};
 window.relayAutoCommand=req=>{
  if(!enabled)return {ok:false,error:'Automation disabled'};
  try{
   switch(req.action){
    case 'ping':return {ok:true,version:'6.0.0-alpha.3.1'};
    case 'native_preflight':if(transition||measure)throw Error('Transition busy');window.relay30Preflight();return {ok:true};
    case 'native_preflight_status':return {ok:true,...window.relay30PreflightStatus()};
    case 'prepare':if(!Object.hasOwn(phaseConfig,req.phase)||transition||window.relay30PreflightStatus?.().state==='running')throw Error('Invalid or busy phase');prepare(req.phase);return {ok:true};
    case 'status':return status();
    case 'seek':if(!status().valid)return {ok:true,accepted:false,status:status()};if(phaseConfig[phase]?.audio){window.relay30AutoSeek().catch(e=>{problem=e.message});return {ok:true,accepted:true}}audio.currentTime=10;return {ok:true,accepted:true};
    case 'measure':{
      if(!status().valid||Math.abs(status().time-10)>2)throw Error('Invalid measurement start');
      const s=relay25Session;if(s){for(const k of ['latencies','intervals','computeUs','submitUs','fftMs','fftComputeUs','fftComparison','frameMs','browserStageMs'])s[k].length=0;}
      measure={frames:[],stages:[],position:status().time,ack:s?.ack||0,fallbacks:s?.fftFallbacks||0};return {ok:true,status:status()};
    }
    case 'end':finished=summary();measure=null;return {ok:true,measurement:finished};
    case 'parity':if(!relay25Session?.fft)throw Error('Native FFT unavailable');relay25Session.compareFft=true;relay25Session.fftComparison.length=0;return {ok:true};
    case 'finish':{const parity=relay25Session?.fftComparison?.slice()||[];const final=status();generation++;transition=false;measure=null;stop();return {ok:true,parity,final};}
    default:throw Error('Unknown command')
   }
  }catch(e){return {ok:false,error:String(e.message||e)}}
 };
})();

