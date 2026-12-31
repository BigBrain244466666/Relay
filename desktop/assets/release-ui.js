(()=>{
const CURRENT='5.21.2', API='https://api.github.com/repos/BigBrain244466666/Relay/releases?per_page=100';
function parse(s){const m=/^v?(\d{1,8})\.(\d{1,8})\.(\d{1,8})$/.exec(s||'');return m?m.slice(1).map(Number):null}
function compare(a,b){a=parse(a);b=parse(b);if(!a||!b)return 0;for(let i=0;i<3;i++)if(a[i]!==b[i])return a[i]-b[i];return 0}
function combinedNotes(list,current,target,complete=true){const history=new Map();for(const r of list){if(r.draft||!parse(r.tag_name)||compare(r.tag_name,current)<=0||compare(r.tag_name,target)>0)continue;const v=parse(r.tag_name).join('.');if(!history.has(v))history.set(v,(r.body||'').trim()||'No release notes supplied.')}let text=[...history.entries()].sort((a,b)=>compare(b[0],a[0])).map(([v,n])=>'v'+v+'\n'+n).join('\n\n');if(text.length>128000)text=text.slice(0,128000)+'\n\n[More notes on GitHub Releases.]';if(!complete)text+='\n\n[Release history limit reached; older notes may be missing. See GitHub Releases.]';return text||'No release notes supplied.'}
function selectWeb(list,current,complete=true){const rel=list.filter(x=>!x.draft&&parse(x.tag_name)&&compare(x.tag_name,current)>0&&x.assets?.some(a=>a.name==='Relay-iOS-Web-'+x.tag_name.replace(/^v/,'')+'.zip'&&a.state==='uploaded')).sort((a,b)=>compare(b.tag_name,a.tag_name))[0];if(!rel)return null;return {version:rel.tag_name.replace(/^v/,''),notes:combinedNotes(list,current,rel.tag_name,complete)}}
async function fetchHistory(fetcher){const list=[];for(let page=1;page<=10;page++){const r=await fetcher(API+'&page='+page,{cache:'no-store'});if(!r.ok)throw Error('Release check unavailable');const batch=await r.json();if(!Array.isArray(batch))throw Error('Invalid release response');list.push(...batch);if(batch.length<100)return {list,complete:true}}return {list,complete:false}}
function noteRows(raw){
 const rows=[];for(let line of String(raw||'No release notes supplied.').split(/\r?\n/)){
  line=line.trim();if(!line)continue;
  if(/^v\d{1,8}\.\d{1,8}\.\d{1,8}$/.test(line)){rows.push({kind:'version',text:line});continue}
  if(/^\*\*Full Changelog\*\*\s*:/i.test(line)||/^Full Changelog\s*:/i.test(line)){continue}
  const heading=/^#{1,6}\s+(.+)$/.exec(line), bullet=/^(?:[-*+]\s+|\d+\.\s+)(.+)$/.exec(line);
  let text=(heading?.[1]||bullet?.[1]||line).replace(/\[([^\]]+)\]\(https?:\/\/[^)]+\)/g,'$1').replace(/\*\*([^*]+)\*\*/g,'$1').replace(/`([^`]+)`/g,'$1');
  rows.push({kind:heading?'heading':bullet?'bullet':'paragraph',text});
 }
 // A generated changelog URL is not a release note. Fill otherwise empty sections.
 const result=[];for(let i=0;i<rows.length;i++){result.push(rows[i]);if(rows[i].kind==='version'&&(!rows[i+1]||rows[i+1].kind==='version'))result.push({kind:'paragraph',text:'No detailed release notes supplied. See GitHub for changes.'});}return result.length?result:[{kind:'paragraph',text:'No detailed release notes supplied. See GitHub for changes.'}];
}
function renderNotes(container,raw,doc){
 const rows=noteRows(raw);container.replaceChildren();let section=container,list=null;
 for(const row of rows){if(row.kind==='version'){section=doc.createElement('section');section.className='release-version';container.append(section);list=null;const label=doc.createElement('h3');label.textContent=row.text;section.append(label);continue}
 if(row.kind==='bullet'){if(!list){list=doc.createElement('ul');section.append(list)}const el=doc.createElement('li');el.textContent=row.text;list.append(el);continue}
 list=null;const el=doc.createElement(row.kind==='heading'?'h4':'p');el.textContent=row.text;section.append(el)}
}
if(typeof module!=='undefined'&&module.exports){module.exports={combinedNotes,selectWeb,fetchHistory,noteRows,renderNotes};return}
const by=id=>document.getElementById(id), badge=by('releaseBadge'), dialog=by('releaseDialog'), notes=by('releaseNotes'), status=by('releaseStatus'), install=by('releaseInstall');
let pending=null,busy=false,last=0,checking=false;
function defer(){if(pending)try{localStorage.setItem('relayReleaseDeferred',pending.version)}catch{}}
function show(){if(!pending||dialog.open)return;by('releaseTitle').textContent='Update available';by('releaseVersionRange').textContent=CURRENT+' → '+pending.version;renderNotes(notes,pending.notes,document);by('releaseLink').href='https://github.com/BigBrain244466666/Relay/releases/tag/v'+pending.version;status.textContent=pending.hosted===false?'This site must deploy the new release before it can update.':'';install.textContent=pending.hosted===false?'View release':'Update now';dialog.showModal()}
async function webCheck(){const {list,complete}=await fetchHistory(fetch);const rel=selectWeb(list,CURRENT,complete);if(!rel)return null;let hosted=false;try{const p=await fetch('./release.json',{cache:'no-store'});hosted=p.ok&&compare((await p.json()).version,rel.version)>=0}catch{}return {...rel,hosted}}
const auto=by('autoUpdateRelay');
async function updateOption(){
 if(!auto||!window.pywebview?.api?.automatic_updates)return;
 auto.closest('label').hidden=false;
 auto.checked=await window.pywebview.api.automatic_updates();
 auto.onchange=async()=>{auto.checked=await window.pywebview.api.automatic_updates(auto.checked)};
}
let optionReady=updateOption().catch(()=>{});
window.addEventListener('pywebviewready',()=>{optionReady=updateOption().catch(()=>{})});
async function offerPending(){
 if(!pending||dialog.open||document.hidden||busy)return;
 await optionReady;
 if(!pending||dialog.open||document.hidden||busy)return;
 try{if(localStorage.getItem('relayReleaseDeferred')===pending.version)return}catch{}
 if(!auto?.checked||!window.pywebview?.api?.automatic_updates){defer();show();return}
 if(!window.relayIdleForUpdate?.())return;
 busy=true;
 try{
  const result=await window.pywebview.api.install_release(pending.version,true);
  if(result?.error){manualStatus.textContent=result.error;defer();show()}
  else if(result?.ok)defer()
 }catch(e){manualStatus.textContent=e.message;defer();show()}
 finally{busy=false}
}
setInterval(()=>{if(!checking&&pending&&auto?.checked&&navigator.onLine)offerPending()},60000);
const manualButton=by('manualUpdateCheck'), manualStatus=by('manualUpdateStatus');
async function check(force=false,manual=false){
 if(checking||busy){if(manual)manualStatus.textContent=busy?'Update in progress':'Already checking…';return}
 if(!navigator.onLine){if(manual)manualStatus.textContent='Offline. Connect and try again.';return}
 if(!manual&&!force&&Date.now()-last<600000){if(pending)await offerPending();return}
 if(manual){manualButton.disabled=true;manualStatus.textContent='Checking…'}
 checking=true;last=Date.now();try{let found;
  if(window.pywebview?.api?.check_release){const r=await window.pywebview.api.check_release();if(r.error)throw Error(r.error);found=r.release}
  else if(document.body.dataset.standalone==='true')found=await webCheck();
  else{if(manual)manualStatus.textContent='Check for updates in the installed Relay app.';return}
  if(!found){pending=null;badge.hidden=true;if(manual)manualStatus.textContent='You’re up to date.';return}
  pending=found;badge.textContent='↑ '+found.version;badge.hidden=false;let deferred='';try{deferred=localStorage.getItem('relayReleaseDeferred')}catch{}
  if(manual){manualStatus.textContent='Update '+found.version+' available';by('settings').close();show()}
  else if(deferred!==found.version)await offerPending();
 }catch(e){console.debug('Relay update check:',e.message);if(manual)manualStatus.textContent='Could not check: '+e.message}
 finally{checking=false;if(manual)manualButton.disabled=false}
}
const rollbackButton=by('rollbackButton'), rollbackStatus=by('rollbackStatus');
if(rollbackButton&&rollbackStatus){
 let backup=null;
 async function checkBackup(){
  if(!window.pywebview?.api?.rollback_status){rollbackStatus.textContent='Web recovery requires the site owner to redeploy the working version.';rollbackButton.textContent='Recovery releases';return}
  try{const r=await window.pywebview.api.rollback_status();if(r.error)throw Error(r.error);backup=r.backup;rollbackStatus.textContent=backup?'Previous version: '+backup.version+(backup.legacy?' (older backup)':''):'No local rollback backup. Keep your music and settings intact.';rollbackButton.textContent=backup?'Roll back to '+backup.version:'Recovery releases'}catch(e){rollbackStatus.textContent=e.message}
 }
 rollbackButton.onclick=async()=>{if(!backup){window.open('https://github.com/BigBrain244466666/Relay/releases','_blank','noopener');return}rollbackButton.disabled=true;try{const r=await window.pywebview.api.rollback_release(backup.id);if(r.error)throw Error(r.error);if(!r.cancelled){try{localStorage.setItem('relayReleaseDeferred',CURRENT)}catch{}rollbackStatus.textContent='Restoring and restarting…';return}}catch(e){rollbackStatus.textContent=e.message}finally{rollbackButton.disabled=false}};
 window.addEventListener('pywebviewready',checkBackup);by('settingsOpen')?.addEventListener('click',checkBackup);checkBackup();
}
if(manualButton)manualButton.onclick=()=>check(true,true);
badge.onclick=show;by('releaseLater').onclick=()=>{if(busy)return;defer();dialog.close()};dialog.addEventListener('cancel',e=>{if(busy){e.preventDefault();return}defer()});
install.onclick=async()=>{if(!pending||busy)return;busy=true;install.disabled=true;by('releaseLater').disabled=true;status.textContent='Preparing update…';try{if(window.pywebview?.api?.install_release){const r=await window.pywebview.api.install_release(pending.version);if(r.error)throw Error(r.error);status.textContent=r.cancelled?'Update deferred.':'Restarting…';if(r.cancelled){defer();dialog.close()}}else if(!pending.hosted){window.open('https://github.com/BigBrain244466666/Relay/releases/tag/v'+pending.version,'_blank','noopener');dialog.close()}else{const reg=await navigator.serviceWorker?.getRegistration();if(reg){await reg.update();if(!reg.waiting&&reg.installing){await new Promise(resolve=>{const w=reg.installing;const timer=setTimeout(resolve,15000);w.addEventListener('statechange',()=>{if(w.state==='installed'||w.state==='redundant'){clearTimeout(timer);resolve()}})})}if(reg.waiting){await new Promise(resolve=>{const timer=setTimeout(resolve,10000);navigator.serviceWorker.addEventListener('controllerchange',()=>{clearTimeout(timer);resolve()},{once:true});reg.waiting.postMessage('RELAY_ACTIVATE')})}}location.reload()}}catch(e){status.textContent=e.message}finally{busy=false;install.disabled=false;by('releaseLater').disabled=false}};
window.addEventListener('pywebviewready',()=>check(true));window.addEventListener('online',()=>check(true));window.addEventListener('focus',()=>check());document.addEventListener('visibilitychange',()=>{if(!document.hidden)check()});setInterval(()=>check(),1800000);check();
})();
