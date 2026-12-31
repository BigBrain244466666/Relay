'use strict';
const $=id=>document.getElementById(id);
const on=(id,fn,event='click')=>$(id)?.addEventListener(event,fn);
const text=(id,v)=>{if($(id))$(id).textContent=v};
const hide=id=>{let e=$(id);if(e)e.hidden=true};
const button=(label,fn,cls='subtle')=>{let b=document.createElement('button');b.type='button';b.className=cls;b.textContent=label;b.addEventListener('click',fn);return b};
const invoke=(cmd,args={})=>window.__TAURI__.core.invoke(cmd,args);
let lib={tracks:[],playlists:[]}, state={}, view='tabLocal', visible=[], page=0, artworkCache=new Map(), generation=0, drawnQueue='', artId=null;
const PAGE=100;
function notice(s){text('notice',s)}
async function guarded(fn){try{return await fn()}catch(e){notice(String(e));console.error(e);return null}}
async function action(verb,args={},reload=false){return guarded(async()=>{apply(await invoke('action',{verb,...args}));if(reload)await refresh();return true})}
async function refresh(){lib=await invoke('library');syncGroups();render();apply(await invoke('snapshot'))}
function track(id){return lib.tracks[id]}
function format(s){s=Math.max(0,Math.floor(s||0));return Math.floor(s/60)+':'+String(s%60).padStart(2,'0')}
function setCover(el,id){
    if(!el)return;el.replaceChildren();el.textContent='♫';el.dataset.track=String(id);
    let t=track(id);if(!t)return;let hue=0;for(const c of t.title.slice(0,60))hue=(hue*31+c.charCodeAt(0))%360;el.style.setProperty('--cover-hue',hue);
    observer.observe(el);
}
const observer=new IntersectionObserver(entries=>{
    for(const entry of entries){if(!entry.isIntersecting)continue;let el=entry.target;observer.unobserve(el);let id=Number(el.dataset.track);
        if(!track(id))continue;
        let request=artworkCache.get(id);if(!request){request=invoke('artwork',{index:id}).catch(()=>null);artworkCache.set(id,request);if(artworkCache.size>96)artworkCache.delete(artworkCache.keys().next().value)}
        request.then(src=>{if(!src||el.dataset.track!==String(id)||!el.isConnected)return;let img=new Image();img.src=src;img.alt='';el.replaceChildren(img)});
    }
},{rootMargin:'100px'});
function syncGroups(){
    let field=$('groupField').value;let select=$('groupValue'),prev=select.value;select.replaceChildren(new Option('All groups',''));
    let values=field==='playlists'?lib.playlists.map((p,i)=>[p.name,String(i)]):field==='artist'||field==='album'?[...new Set(lib.tracks.map(t=>t[field]).filter(Boolean))].sort().map(s=>[s,s]):[];
    for(const [label,val] of values)select.add(new Option(label,val));if([...select.options].some(o=>o.value===prev))select.value=prev;
}
function render(){
    generation++;let source=lib.tracks;
    if(view==='tabFavorites')source=source.filter(t=>t.favorite);
    if(view==='tabPlaying')source=(state.queue||[]).map(track).filter(Boolean);
    const field=$('groupField').value,val=$('groupValue').value;
    if(field==='playlists'&&val!=='')source=(lib.playlists[Number(val)]?.tracks||[]).map(track).filter(Boolean).filter(t=>view!=='tabFavorites'||t.favorite);
    else if(val&&(field==='artist'||field==='album'))source=source.filter(t=>t[field]===val);
    const words=$('libraryQuery').value.toLowerCase().trim().split(/\s+/);source=source.filter(t=>words.every(w=>(t.title+' '+t.artist+' '+t.album).toLowerCase().includes(w)));
    const sort=$('sortLibrary').value;if(['title','artist','album'].includes(sort))source=[...source].sort((a,b)=>a[sort].localeCompare(b[sort]));
    visible=source.map(t=>t.id);page=Math.min(page,Math.max(0,Math.ceil(source.length/PAGE)-1));
    const results=$('results');for(const el of results.querySelectorAll('.cover'))observer.unobserve(el);results.replaceChildren();
    for(const t of source.slice(page*PAGE,(page+1)*PAGE)){
        const row=document.createElement('article');row.className='track'+(state.current===t.id?' active':'');row.dataset.id=t.id;
        const art=document.createElement('div');art.className='cover';setCover(art,t.id);
        const info=document.createElement('div');info.className='track-info';let title=document.createElement('strong'),artist=document.createElement('small');title.textContent=t.title;artist.textContent=[t.artist,t.album,'Local file'].filter(Boolean).join(' · ');info.append(title,artist);
        const time=document.createElement('span');time.className='track-time';time.textContent=state.current===t.id&&state.duration?format(state.duration):'—';
        const controls=document.createElement('div');controls.className='track-actions';
        const play=button(state.current===t.id&&state.playing?'Ⅱ':'▶',()=>state.current===t.id&&(state.playing||state.paused)?action('toggle'):action('play',{index:t.id,indices:visible}),'track-play');play.title='Play '+t.title;
        const fav=button(t.favorite?'♥':'♡',()=>action('favorite',{index:t.id},true));fav.title='Favourite';
        const queue=button('+ Queue',()=>action('queue_add',{index:t.id}));controls.append(play,fav,queue);
        if(lib.playlists.length){let select=document.createElement('select');select.setAttribute('aria-label','Add to playlist');select.add(new Option('+ Playlist',''));lib.playlists.forEach((p,i)=>select.add(new Option(p.name,String(i))));select.onchange=()=>{if(select.value!=='')action('playlist_add',{index:t.id,playlist:Number(select.value)},true)};controls.append(select)}
        if(field==='playlists'&&val!=='')controls.append(button('Remove',()=>action('playlist_remove',{index:t.id,playlist:Number(val)},true)));
        row.append(art,info,time,controls);results.append(row);
    }
    $('empty').hidden=source.length!==0;text('listTitle',view==='tabFavorites'?'Favourites':view==='tabPlaying'?'Up next':'Local music');text('offlineBadge',lib.tracks.length);
    $('searchPaging').hidden=source.length<=PAGE;text('resultPageLabel',(page+1)+' / '+Math.max(1,Math.ceil(source.length/PAGE)));$('resultPrev').disabled=page===0;$('resultNext').disabled=(page+1)*PAGE>=source.length;
    text('connection',lib.tracks.length+' local tracks');
}
function apply(s){
    if(!s)return;let old=state;state=s;let t=track(s.current);
    for(const id of ['nowTitle','visualTitle'])text(id,t?.title||'Nothing playing');
    for(const id of ['nowArtist','visualArtist'])text(id,t?.artist||'Choose a song to start');
    text('nowState',s.error?s.status:s.opening?'Opening…':s.seeking?'Seeking…':s.playing?'Playing':s.paused?'Paused':s.status||'');
    text('visualStatus',s.error?s.status:s.opening?'Opening…':s.seeking?'Seeking…':s.duration?'Native audio level':'Timeline unavailable');
    if(s.error)notice(s.status);
    if(artId!==s.current){artId=s.current;setCover($('nowArt'),s.current);setCover($('visualCover'),s.current)}
    for(const id of ['play','visualPlay']){$(id).disabled=!t&&!s.opening;text(id,s.playing?'Ⅱ':'▶')}
    for(const id of ['seek','visualSeek']){let el=$(id);el.disabled=!s.duration||s.opening||s.seeking;if(!el.matches(':active'))el.value=s.duration?Math.min(+el.max,s.position/s.duration*+el.max):0}
    for(const id of ['elapsed','visualTime'])text(id,format(s.position));for(const id of ['duration','visualDuration'])text(id,s.duration?format(s.duration):'—');
    for(const id of ['volume','visualVolume']){let e=$(id);if(!e.matches(':active'))e.value=s.volume}
    for(const id of ['volumeLabel','visualVolumeLabel'])text(id,Math.round(s.volume*100)+'%');
    for(const id of ['shuffleNext','visualShuffle','randomOrder']){$(id)?.classList.toggle('active',!!s.shuffle);$(id)?.setAttribute('aria-pressed',!!s.shuffle)}
    for(const id of ['repeatOne','visualRepeat']){$(id)?.classList.toggle('active',!!s.repeat);$(id)?.setAttribute('aria-pressed',!!s.repeat);$(id).title=['Repeat off','Repeat one','Repeat all'][s.repeat||0]}
    for(const id of ['favoriteNow','visualFavorite']){$(id).classList.toggle('active',!!t?.favorite);$(id).disabled=!t}
    document.documentElement.classList.toggle('relay-light',!!s.light);$('colorTheme').value=s.light?'light':'dark';
    if(old.current!==s.current||old.playing!==s.playing){for(const row of $('results').children){const active=Number(row.dataset.id)===s.current;row.classList.toggle('active',active);row.querySelector('.track-play').textContent=active&&s.playing?'Ⅱ':'▶'}}
    if(view==='tabPlaying'&&JSON.stringify(old.queue)!==JSON.stringify(s.queue))render();
    if($('nextDialog').open)renderQueue();
}
function renderQueue(){
    let key=JSON.stringify([state.queue,state.current]);if(key===drawnQueue)return;drawnQueue=key;
    text('queueNow',track(state.current)?.title||'Nothing playing');let target=$('future');target.replaceChildren();
    for(const id of state.queue||[]){let t=track(id);if(!t)continue;let row=document.createElement('div');row.className='track';let title=document.createElement('strong');title.textContent=t.title;row.append(title,button('▶',()=>action('play',{index:id,indices:state.queue})),button('↑',()=>action('queue_up',{index:id})),button('↓',()=>action('queue_down',{index:id})),button('Remove',()=>action('queue_remove',{index:id})));target.append(row)}
}
function selectView(id){view=id;page=0;for(const name of ['tabLocal','tabOffline','tabFavorites','tabPlaying']){$(name).classList.toggle('selected',name===id);$(name).setAttribute('aria-pressed',name===id)}render()}
async function doImport(folder){await guarded(async()=>{notice('Scanning audio…');let result=await invoke('pick_import',{folder});if(result.cancelled){notice('Import cancelled');return}await refresh();notice('Imported '+result.added+' tracks'+(result.warnings?.length?' • '+result.warnings.join('; '):''))})}
function showVisual(open){$('visualDialog').hidden=!open;document.body.classList.toggle('hybrid-visual',open);document.body.classList.toggle('now-playing',open);if(open)drawHalo()}
let raf=0;function drawHalo(){if(raf||$('visualDialog').hidden)return;function frame(){raf=0;if($('visualDialog').hidden)return;let c=$('visualCanvas'),r=c.getBoundingClientRect(),scale=Math.min(2,devicePixelRatio);let w=Math.max(1,Math.round(r.width*scale)),h=Math.max(1,Math.round(r.height*scale));if(c.width!==w||c.height!==h){c.width=w;c.height=h}let ctx=c.getContext('2d');ctx.clearRect(0,0,w,h);let level=state.playing?Math.max(0,Math.min(1,state.level||0)):0;ctx.beginPath();ctx.arc(w/2,h/2,Math.min(w,h)*(.36+level*.07),0,Math.PI*2);ctx.strokeStyle='rgba(172,155,255,.85)';ctx.lineWidth=(2+level*10)*scale;ctx.shadowColor='#9977ff';ctx.shadowBlur=level*30;ctx.stroke();if(state.playing)raf=requestAnimationFrame(frame)}raf=requestAnimationFrame(frame)}
async function init(){
    const unsupported=['tabSearch','tabHistory','transferOpen','profileOpen','listeningStatsOpen','devicesOpen','miniOpen','directOpen','exportAll','selectSongs','playlistImportOpen','newFolder','saveDeck','emptyQueue','savedDecks','saveNow','visualSave','visualLyricsToggle','quickDeck','visualMore','speed','speedLabel','speedMode','barReverbLabel','barReverb','visualSpeed','visualSpeedLabel','visualSpeedMode','visualReverbControl','inlineLyricsPanel','speechControls'];
    unsupported.forEach(hide);for(const id of ['speed','barReverb','visualSpeed'])$(id)?.closest('label')?.setAttribute('hidden','');document.querySelectorAll('.hero,.storage,footer').forEach(e=>e.hidden=true);
    for(const id of ['organizePanel','librarySearchPanel','scanLocal'])$(id).hidden=false;
    for(const id of ['date','folder'])for(const option of $('groupField').options)if(option.value===id)option.remove();for(const o of [...$('sortLibrary').options])if(o.value==='date')o.remove();
    const allowedSettings=['colorTheme','tileSettings','manageDeck'];document.querySelectorAll('#settings .setting').forEach(e=>{if(!allowedSettings.some(id=>e.querySelector('#'+id)))e.hidden=true});
    document.querySelectorAll('#settings .settings-section').forEach(e=>{if(!e.querySelector('.setting:not([hidden])'))e.hidden=true});
    hide('advancedSettings');hide('findSetting');hide('clearSetting');
    const settings=$('settings').querySelector('.settings-body');const extras=document.createElement('div');extras.className='settings-card hybrid-options';extras.append(button('Export process-tree diagnostics',()=>guarded(async()=>notice(await invoke('export_diagnostics')))),button('Copy Alpha 2.1 library (empty Hybrid only)',()=>guarded(async()=>{if(!confirm('Copy the native library and playlists into Hybrid? Original data will not change.'))return;await invoke('import_native');await refresh();notice('Native library copied')})));settings.prepend(extras);
    for(const [input,folder] of [['importFile',false],['scanFolder',true]]){let label=$(input).closest('label');let b=button(folder?'Import folder':'＋ Import audio',()=>doImport(folder));label.replaceWith(b)}
    on('scanLocal',()=>doImport(true));text('scanLocal','Import folder');
    for(const id of ['tabLocal','tabOffline','tabFavorites','tabPlaying'])on(id,()=>selectView(id));
    on('libraryQuery',()=>{page=0;render()},'input');on('groupField',()=>{syncGroups();page=0;render()},'change');on('groupValue',()=>{page=0;render()},'change');on('sortLibrary',()=>render(),'change');
    on('newPlaylist',async()=>{let name=prompt('Playlist name');if(name)await action('playlist_new',{name},true)});
    on('resultPrev',()=>{page--;render()});on('resultNext',()=>{page++;render()});
    const controls={play:'toggle',visualPlay:'toggle',prev:'prev',visualPrev:'prev',next:'next',visualNext:'next',stopNow:'stop',shuffleNext:'shuffle',visualShuffle:'shuffle',randomOrder:'shuffle',repeatOne:'repeat',visualRepeat:'repeat'};
    for(const [id,verb] of Object.entries(controls))on(id,()=>action(verb));
    for(const [id,delta] of [['back30',-30],['visualBack',-30],['forward30',30],['visualForward',30]])on(id,()=>action('seek',{value:state.position+delta}));
    for(const id of ['seek','visualSeek'])on(id,()=>action('seek',{value:+$(id).value/+$(id).max*state.duration}),'change');
    for(const id of ['volume','visualVolume']){$(id).max=1;on(id,()=>action('volume',{value:+$(id).value}),'change')}
    for(const id of ['favoriteNow','visualFavorite'])on(id,()=>state.current!=null&&action('favorite',{index:state.current},true));
    for(const id of ['queueOpen','playerQueue','manageDeck'])on(id,()=>{drawnQueue='';$('nextDialog').showModal();renderQueue()});on('queueDone',()=>$('nextDialog').close());
    on('settingsOpen',()=>$('settings').showModal());on('settingsClose',()=>$('settings').close());on('colorTheme',()=>action('light',{value:$('colorTheme').value==='light'?1:0}),'change');
    $('colorTheme').querySelector('option[value=system]')?.remove();
    const grid=()=>{document.body.classList.toggle('relay-grid');$('tileSettings').checked=document.body.classList.contains('relay-grid');text('tileMode',$('tileSettings').checked?'List':'Grid')};on('tileMode',grid);on('tileSettings',grid,'change');
    for(const id of ['visualOpen','nowArt'])on(id,()=>showVisual(true));on('visualClose',()=>showVisual(false));
    document.querySelector('.nav-foot small').textContent='RELAY HYBRID · ALPHA 2.2';
    await window.__TAURI__.event.listen('relay-state',e=>{apply(e.payload);if(!$('visualDialog').hidden)drawHalo()});
    await window.__TAURI__.event.listen('relay-import',e=>guarded(async()=>{await refresh();notice(JSON.stringify(e.payload))}));
    await refresh();selectView('tabLocal');
}
if(window.__TAURI__)guarded(init);else notice('Launch this frontend inside Relay Hybrid.');
