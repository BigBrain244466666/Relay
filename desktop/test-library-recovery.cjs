const assert=require('node:assert/strict'),fs=require('fs'),vm=require('vm');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');
class Element{constructor(){this.children=[];this.classList={add(){},toggle(){}};this.value='';this.hidden=false;this.textContent=''}replaceChildren(){this.children=[]}append(...x){this.children.push(...x)}querySelector(){return new Element()}}
const els=new Map();const $=id=>{if(!els.has(id))els.set(id,new Element());return els.get(id)};
const ctx=vm.createContext({$,document:{createElement:()=>new Element()},console:{warn(){}},library:{old:{track:{title:'Recovered name'}}},cached:[{id:'old',blob:{size:4}},{id:'new',track:{id:'new',title:'New song',artist:'Artist',art:123,playlists:'bad'}}],tab:'offline',localTracks:[],libraryFilters:{offline:'',local:''},results:[],current:null,jobFor(){return null},deviceInfo:null,audio:{paused:true},prefs:{resume:true},localLimit:250,searchTerm:'',searchPage:1,pageCount:1,renderRecommendations(){throw Error('Broken optional recommendations')},cover(){},button(){return new Element()},audioLabel(){return ''},fmt(){return ''},permitted(){return true},validVideoId(){return false}});
for(const name of ['listForTab','displayTrack','displayEntry','organizedTracks','emptyDescription','render'])vm.runInContext(src.split('\n').find(l=>l.startsWith('function '+name+'(')),ctx);
vm.runInContext('const getCached=id=>cached.find(x=>x.id===id)',ctx);
assert.equal(vm.runInContext('listForTab().length',ctx),2);assert.equal(vm.runInContext('displayEntry(cached[0]).title',ctx),'Recovered name');assert.equal(vm.runInContext('displayEntry(cached[1]).art',ctx),'');assert.equal(vm.runInContext('displayEntry(cached[1]).playlists.length',ctx),0);
vm.runInContext('render()',ctx);assert.equal($('results').children.length,2);assert.equal($('recommendations').hidden,true);
vm.runInContext("tab='search';results=[{id:'yt-abcdefghijk',title:'Search result',youtubeId:'abcdefghijk'}];render()",ctx);assert.equal($('results').children.length,1);
assert.equal(vm.runInContext('cached.length',ctx),2);assert.match(src,/cached=await readAll\(\)/);console.log('9 library rendering/recovery assertions passed (mock DOM)');
