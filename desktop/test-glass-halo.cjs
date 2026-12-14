const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');const c=vm.createContext({prefs:{visualIntensity:1.35},window:{}});vm.runInContext(src.slice(src.indexOf('// Relay Rave:'),src.indexOf('function visualTick(){')),c);
vm.runInContext('var bins=Uint8Array.from({length:512},(_,i)=>i<8?230:i<85?120:60);var angles=Array.from({length:96},(_,i)=>i*Math.PI/96);var radii=angles.map(a=>haloRadius(bins,a,true,.7,1.35));',c);
const run=s=>vm.runInContext(s,c);assert.ok(run('angles.every((a,i)=>Math.abs(radii[i]-haloRadius(bins,a+Math.PI/2,true,.7,1.35))<1e-10)'));assert.ok(run('angles.every((a,i)=>Math.abs(radii[i]-haloRadius(bins,-a,true,.7,1.35))<1e-10)'));
assert.ok(run('angles.every(a=>haloRadius(bins,a,true,.7,2)>=haloRadius(bins,a,true,.7,.5))'));assert.ok(run('angles.every(a=>haloRadius(bins,a,true,.7,2)<=.462)'));assert.equal(run('haloRadius(bins,0,false,0,2)'),.265);assert.ok(run('haloRadius(bins,0,true,1,1.35)>haloRadius(bins,0,true,0,1.35)'));
assert.ok(run('haloRadius(new Uint8Array(512).fill(0).map((v,i)=>i>=85&&i<=232?140:0),Math.PI/4,true,0,1.35)>.265'));
assert.ok(run('haloRadius(new Uint8Array(512).fill(0).map((v,i)=>i>=8&&i<85?140:0),Math.PI/12,true,0,1.35)>.265'));
console.log('Balanced four-quadrant halo, independent mid/high signal, intensity, silence and bounds passed');
