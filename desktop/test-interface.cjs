const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const {noteRows,renderNotes}=require('./assets/release-ui.js');
const raw='v5.9.15\n# Clean update\n- **Faster** search\n- <img src=x onerror=alert(1)>\n\n**Full Changelog**: https://github.com/compare\n\nv5.9.12\n## Keyboard\n1. `Space` plays\n[Details](https://example.com)';
assert.deepEqual(noteRows(raw).map(x=>x.kind),['version','heading','bullet','bullet','version','heading','bullet','paragraph']);
assert.equal(noteRows(raw)[2].text,'Faster search');assert.equal(noteRows(raw)[7].text,'Details');
const make=tag=>({tag,children:[],append(x){this.children.push(x)},replaceChildren(){this.children=[]}});
const dest=make('div');renderNotes(dest,raw,{createElement:make});assert.equal(dest.children.length,2);assert.equal(dest.children[0].children[2].tag,'ul');assert.equal(dest.children[0].children[2].children[1].textContent,'<img src=x onerror=alert(1)>');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8').split('// Keyboard controls and light-dismiss:')[1].split('// Listening statistics are independent')[0];
let modal=null,events={},calls=[],prefs={volume:.85};const play={click(){calls.push('play')}};const later={click(){calls.push('later');modal.close()}};const vis={hidden:true};
const context={document:{querySelector:()=>modal,addEventListener:(k,f)=>events[k]=f},$:id=>({play,releaseLater:later,visualDialog:vis})[id],current:{id:'song'},prefs,seekBy:n=>calls.push(n),step:n=>calls.push('step'+n),applyVolume:()=>calls.push('volume'),persist:()=>{},setTab:()=>{},tab:'search'};
vm.runInNewContext('// Keyboard controls and light-dismiss:'+src,context);
function key(key,extras={}){let prevented=false;events.keydown({key,target:{closest:()=>null},preventDefault(){prevented=true},...extras});return prevented}
assert.equal(key(' '),true);assert.equal(calls.pop(),'play');key('ArrowLeft');assert.equal(calls.pop(),-5);key('ArrowRight',{shiftKey:true});assert.equal(calls.pop(),'step1');key('ArrowUp');assert.equal(calls.pop(),'volume');assert.ok(Math.abs(prefs.volume-.9)<1e-9);assert.equal(key(' ',{target:{closest:()=>true}}),false);key(' ',{repeat:true});assert.equal(calls.length,0);
function dialog(id){return {id,tagName:'DIALOG',open:true,getBoundingClientRect:()=>({left:10,right:50,top:10,bottom:50}),close(){this.open=false}}}
modal=dialog('releaseDialog');assert.equal(key(' '),false);function pointer(type,x,y){events[type]({target:modal,button:0,clientX:x,clientY:y})}pointer('pointerdown',20,20);pointer('click',2,2);assert.equal(modal.open,true);pointer('pointerdown',2,2);pointer('click',2,2);assert.equal(calls.pop(),'later');assert.equal(modal.open,false);modal=dialog('settings');pointer('pointerdown',2,2);pointer('click',2,2);assert.equal(modal.open,false);
console.log('Release formatting, safe text, keyboard and modal dismissal assertions passed.');

assert.deepEqual(noteRows("v5.13.10\n**Full Changelog**: https://example.com").map(r=>r.kind),["version","paragraph"]);
