const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const chosen=new Map(),ctx=vm.createContext({URL,selectedSongs:chosen,selectSong(t,on){if(on)chosen.set(t.id,t);else chosen.delete(t.id)}});
const duration=src.split('\n').find(x=>x.startsWith('function libraryDuration('));
const id=src.split('\n').find(x=>x.startsWith('function playlistId('));
vm.runInContext(duration+'\n'+id+'\nlet dragSelection=null;'+src.split('function bindDragSelection(')[1].split("window.addEventListener('pointerup'")[0].replace(/^/,'function bindDragSelection(')+'\nthis.bind=bindDragSelection;this.duration=libraryDuration;this.id=playlistId;',ctx);
assert.equal(ctx.duration([{track:{duration:3600}},{track:{duration:120}},{track:{}}]),'62 min saved · 1h 2m · 1 unknown duration');
assert.equal(ctx.id('https://www.youtube.com/playlist?list=PLabcdefghijk'),'PLabcdefghijk');assert.equal(ctx.id('https://evil.test/playlist?list=PLabcdefghijk'),'');
const a={},b={},c={},x={disabled:false},y={disabled:false},z={disabled:true};ctx.bind(a,x,{id:'a'});ctx.bind(b,y,{id:'b'});ctx.bind(c,z,{id:'c'});const e={pointerType:'mouse',button:0,buttons:1,target:{closest(){return null}},preventDefault(){}};a.onpointerdown(e);b.onpointerenter(e);c.onpointerenter(e);assert.deepEqual([...chosen.keys()],['a','b']);a.onpointerdown(e);b.onpointerenter(e);assert.equal(chosen.size,0);console.log('Duration statistics, safe playlist links, drag select and drag deselect passed');
