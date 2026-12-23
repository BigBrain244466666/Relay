const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const js=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const source=js.slice(js.indexOf('function installPointerLighting()'),js.indexOf('function setupGlassPreferences()'));
const document=new EventTarget(),window=new EventTarget(),media=new EventTarget(),reduce=new EventTarget();
media.matches=true;reduce.matches=false;
const controls={pointerLighting:new EventTarget(),reduceMotion:new EventTarget(),lessTransparency:new EventTarget()};
controls.pointerLighting.closest=()=>({});
const frames=new Map(),prefs={};let key=0;
const rect={left:10,top:15,bottom:95,right:310};
function panel(){
 const vars=new Map();
 return {isConnected:true,closest(){return this},getBoundingClientRect:()=>rect,classList:new Set(),vars,
  style:{setProperty:(k,v)=>vars.set(k,v),removeProperty:k=>vars.delete(k)}};
}
const a=panel(),b=panel();
for(const p of [a,b])p.classList.remove=p.classList.delete;
function move(target,x,pointerType='mouse'){
 const e=Object.assign(new Event('pointermove'),{clientX:x,clientY:40,pointerType,buttons:0});
 Object.defineProperty(e,'target',{value:target});
 document.dispatchEvent(e);
}
function flush(){for(const [id,fn] of frames){frames.delete(id);fn()}}
const matchMedia=q=>q.includes('pointer:fine')?media:reduce;
window.matchMedia=matchMedia;
vm.runInNewContext(source+'\ninstallPointerLighting()',{
 document,window,matchMedia,prefs,$:id=>controls[id],persist(){},
 requestAnimationFrame:fn=>{frames.set(++key,fn);return key},cancelAnimationFrame:k=>frames.delete(k)
});
for(let x=20;x<=140;x++)move(a,x);
assert.equal(frames.size,1);flush();assert.equal(frames.size,0);
assert.equal(a.vars.get('--shine-x'),'130px');assert.equal(a.vars.get('--shine-y'),'25px');
move(b,90);flush();assert.equal(a.vars.size,0);assert.ok(b.classList.has('glass-lit'));
document.dispatchEvent(new Event('scroll'));assert.equal(b.vars.size,0);
move(a,40);window.dispatchEvent(new Event('blur'));assert.equal(frames.size,0);
move(a,50,'touch');assert.equal(frames.size,0);
reduce.matches=true;reduce.dispatchEvent(new Event('change'));move(b,60);assert.equal(frames.size,0);
assert.equal(controls.pointerLighting.disabled,true);
console.log('Pointer lighting coalescing, cleanup, idle, touch and reduced motion passed');
