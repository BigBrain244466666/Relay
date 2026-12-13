const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const s=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const requests=[];const accepted=[];
class Img {set src(v){this.url=v;requests.push(this)} finish(w,h){this.naturalWidth=w;this.naturalHeight=h;this.onload()} fail(){this.onerror()}}
const c=vm.createContext({URL,Image:Img,navigator:{onLine:true},artGeneration:1});
vm.runInContext(s.slice(s.indexOf('function visualArtCandidates('),s.indexOf('function refreshVisualArt(')),c);
const t={id:'yt-abcdefghijk',art:'https://i.ytimg.com/vi/abcdefghijk/mqdefault.jpg'};c.t=t;c.accept=(img,url)=>accepted.push(url);
const candidates=()=>Array.from(vm.runInContext('visualArtCandidates(t)',c));
assert.deepEqual(candidates().map(x=>x.split('/').pop()),['maxresdefault.jpg','sddefault.jpg','hqdefault.jpg','mqdefault.jpg']);
assert.deepEqual(Array.from(vm.runInContext('visualArtCandidates(t,false)',c)),[t.art]);
assert.deepEqual(Array.from(vm.runInContext('visualArtCandidates({id:"local-test",art:"data:image/png;base64,ABC"})',c)),['data:image/png;base64,ABC']);
vm.runInContext('loadVisualArtwork(t,1,accept)',c);requests[0].finish(120,90);requests[1].fail();requests[2].finish(480,360);assert.match(accepted[0],/hqdefault/);
vm.runInContext('loadVisualArtwork(t,1,accept)',c);const stale=requests.at(-1);c.artGeneration=2;stale.finish(1280,720);assert.equal(accepted.length,1);
vm.runInContext('loadVisualArtwork(t,2,accept)',c);requests.at(-1).finish(1280,720);assert.match(accepted[1],/maxresdefault/);
c.navigator.onLine=false;vm.runInContext('loadVisualArtwork(t,2,accept)',c);requests.at(-1).finish(320,180);assert.equal(accepted[2],t.art);
console.log('HD artwork selection, placeholder rejection, fallback, offline source and stale-track guard passed');
