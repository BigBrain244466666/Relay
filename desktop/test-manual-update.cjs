const assert=require('node:assert/strict'),fs=require('fs'),vm=require('vm');const src=fs.readFileSync(__dirname+'/assets/release-ui.js','utf8');
(async()=>{let response={release:null},calls=0;const elements={};const get=id=>elements[id]??=( {open:false,hidden:false,textContent:'',disabled:false,showModal(){this.open=true},close(){this.open=false},addEventListener(){},children:[],replaceChildren(...x){this.children=x},append(...x){this.children.push(...x)}} );const nav={onLine:true};const win={pywebview:{api:{check_release:async()=>{calls++;return response}}},addEventListener(){}};const store=new Map();vm.runInNewContext(src,{window:win,document:{getElementById:get,createElement:tag=>({tag,children:[],textContent:'',append(...x){this.children.push(...x)}}),body:{dataset:{}},hidden:false,addEventListener(){}},navigator:nav,localStorage:{getItem:k=>store.get(k),setItem:(k,v)=>store.set(k,v)},console:{debug(){}},setInterval(){},Date});await new Promise(setImmediate);const manual=get('manualUpdateCheck');await manual.onclick();assert.equal(calls,2);assert.match(get('manualUpdateStatus').textContent,/up to date/);response={release:{version:'5.11.7',notes:'New release'}};store.set('relayReleaseDeferred','5.11.7');await manual.onclick();assert.equal(get('releaseDialog').open,true);assert.equal(get('releaseNotes').children[0].textContent,'New release');assert.equal(get('releaseVersionRange').textContent,'5.21.1 → 5.11.7');assert.equal(get('releaseBadge').hidden,false);get('releaseLater').onclick();assert.equal(get('releaseDialog').open,false);nav.onLine=false;await manual.onclick();assert.match(get('manualUpdateStatus').textContent,/Offline/);nav.onLine=true;response={error:'Rate limited'};await manual.onclick();assert.match(get('manualUpdateStatus').textContent,/Rate limited/);assert.equal(manual.disabled,false);console.log('9 manual update assertions passed (mock native bridge)')})().catch(e=>{console.error(e);process.exitCode=1});

(async()=>{
 const el={},timers=[];
 const get=id=>el[id]??={hidden:true,open:false,addEventListener(){},closest(){return this},showModal(){this.open=true}};
 const storage=new Map();
 let idle=false, installs=0;
 const win={addEventListener(){},relayIdleForUpdate:()=>idle,pywebview:{api:{
  automatic_updates:async()=>true,
  check_release:async()=>({release:{version:'6.0.0'}}),
  install_release:async(version,auto)=>{assert.equal(version,'6.0.0');assert.equal(auto,true);installs++;return {ok:true}}
 }}};
 vm.runInNewContext(src,{window:win,document:{getElementById:get,body:{dataset:{}},hidden:false,addEventListener(){}},
  navigator:{onLine:true},localStorage:{getItem:k=>storage.get(k),setItem:(k,v)=>storage.set(k,v)},console,
  setInterval(fn,ms){if(ms===60000)timers.push(fn)},Date});
 await new Promise(setImmediate);
 assert.equal(get('autoUpdateRelay').checked,true);
 assert.equal(get('releaseDialog').open,false);
 assert.equal(installs,0);
 idle=true;
 for(let i=0;i<2;i++){timers[0]();await new Promise(setImmediate)}
 assert.equal(installs,1);
 assert.equal(get('releaseDialog').open,false);
 console.log('Automatic update waits for idle and installs once');
})().catch(e=>{console.error(e);process.exitCode=1});
