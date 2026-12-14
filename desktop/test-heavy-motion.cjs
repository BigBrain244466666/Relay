const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');const context=vm.createContext({prefs:{},window:{}});vm.runInContext(src.slice(src.indexOf('// Relay Rave:'),src.indexOf('function visualTick(){')),context);
const run=code=>vm.runInContext(code,context);
run('for(let i=0;i<60;i++)heavyMotionStep(heavyMotion,.35,.7,1/60,true)');assert.equal(run('heavyMotion.angle'),0);
run('heavyMotionStep(heavyMotion,.38,.8,1/60,true);heavyMotionStep(heavyMotion,.35,.7,1/60,true)');assert.equal(run('heavyMotion.angle'),0); // mild onset
run('heavyMotionStep(heavyMotion,.72,1,1/60,true);heavyMotionStep(heavyMotion,.7,.96,1/60,true)');assert.ok(Math.abs(run('heavyMotion.angle'))>.5);assert.ok(Math.abs(run('heavyMotion.angle'))<=3.2);assert.ok(Math.abs(run('heavyMotion.x'))<=1.45);
run('for(let i=0;i<60;i++)heavyMotionStep(heavyMotion,.7,.96,1/60,true)');assert.equal(run('Math.abs(heavyMotion.angle)'),0);
run('heavyMotionStep(heavyMotion,.9,1,1/60,false)');assert.equal(run('heavyMotion.angle'),0);assert.equal(run('heavyMotion.warm'),0);
run('for(let i=0;i<60;i++)heavyMotionStep(heavyMotion,.05,.8,1/60,true);heavyMotionStep(heavyMotion,.1,1,1/60,true);heavyMotionStep(heavyMotion,.1,1,1/60,true)');assert.equal(run('Math.abs(heavyMotion.angle)'),0);
console.log('Strong onset, mild beat, sustained bass, decay, quiet input and reduced-motion tests passed');
