const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');const c=vm.createContext({prefs:{},window:{}});vm.runInContext(src.slice(src.indexOf('// Relay Rave:'),src.indexOf('function visualTick(){')),c);const run=s=>vm.runInContext(s,c);
run('for(let i=0;i<60;i++)heavyMotionStep(heavyMotion,.35,.7,1/60,true)');assert.equal(run('heavyMotion.section'),0);
run('heavyMotionStep(heavyMotion,.72,1,1/60,true)');assert.ok(Math.abs(run('heavyMotion.angle'))>.5);
run('for(let i=0;i<120;i++)heavyMotionStep(heavyMotion,i%20===0?.8:.4,i%20===0?1:.4,1/60,true)');assert.ok(run('heavyMotion.section')>.4);
run('for(let i=0;i<120;i++)heavyMotionStep(heavyMotion,.72,.96,1/60,true)');assert.ok(run('heavyMotion.section')>.8);assert.ok(Math.abs(run('heavyMotion.angle'))<=3.05);
run('for(let i=0;i<240;i++)heavyMotionStep(heavyMotion,.05,.1,1/60,true)');assert.equal(run('heavyMotion.section'),0);
run('heavyMotionStep(heavyMotion,.9,1,1/60,false)');assert.equal(run('heavyMotion.angle'),0);assert.equal(run('heavyMotion.warm'),0);
console.log('Fast onset, sustained heavy section, release, quiet input, reduced motion passed');
