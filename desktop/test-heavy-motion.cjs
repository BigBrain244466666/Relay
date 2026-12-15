const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');const c=vm.createContext({prefs:{},window:{}});vm.runInContext(src.slice(src.indexOf('// Relay Rave:'),src.indexOf('function visualTick(){')),c);const run=s=>vm.runInContext(s,c);
run('for(let i=0;i<120;i++)heavyMotionStep(heavyMotion,.08,1,1/60,true,.5)');assert.equal(run('heavyMotion.section'),0);assert.equal(run('heavyMotion.angle'),0);
run('for(let i=0;i<120;i++)heavyMotionStep(heavyMotion,.28,1,1/60,true,.8)');assert.equal(run('heavyMotion.section'),0);
run('heavyMotionStep(heavyMotion,.55,1,1/60,true,.2)');assert.equal(run('heavyMotion.angle'),0);run('heavyMotionStep(heavyMotion,.80,1,1/60,true,.2)');assert.ok(Math.abs(run('heavyMotion.angle'))>.5);
run('for(let i=0;i<120;i++)heavyMotionStep(heavyMotion,i%20===0?.55:.04,i%20===0?1:.1,1/60,true,.2)');assert.ok(run('heavyMotion.section')>.4);
run('for(let i=0;i<120;i++)heavyMotionStep(heavyMotion,.55,.96,1/60,true,.2)');assert.ok(run('heavyMotion.section')>.8);assert.ok(Math.abs(run('heavyMotion.angle'))<=3.05);
run('for(let i=0;i<120;i++)heavyMotionStep(heavyMotion,.05,1,1/60,true,.8)');assert.equal(run('heavyMotion.section'),0);assert.equal(run('heavyMotion.angle'),0);
run('heavyMotionStep(heavyMotion,.9,1,1/60,false)');assert.equal(run('heavyMotion.angle'),0);assert.equal(run('heavyMotion.warm'),0);
assert.ok(run('var db=new Float32Array(1024).fill(-Infinity);db[4]=20*Math.log10(.21*.5);db[80]=20*Math.log10(.21*.9);Math.abs(motionPeak(db,48000,2048,35,170)-.5)<.001 && Math.abs(motionPeak(db,48000,2048,200,9000)-.9)<.001'));
console.log('Absolute bass gate, loud treble rejection, sustained heavy section, release, reduced motion and FFT amplitude passed');

run("resetHeavyMotion(heavyMotion);for(let i=0;i<120;i++)heavyMotionStep(heavyMotion,.35,.95,1/60,true,.1)");assert.equal(run("heavyMotion.x"),0);assert.equal(run("heavyMotion.angle"),0);run("heavyMotionStep(heavyMotion,.75,1,1/60,true,.1)");assert.ok(Math.abs(run("heavyMotion.x"))>.5);run("for(let i=0;i<60;i++)heavyMotionStep(heavyMotion,.75,1,1/60,true,.1)");assert.equal(run("heavyMotion.x"),0);assert.equal(run("heavyMotion.angle"),0);console.log("Only strong transient moves whole stage; sustained bass remains centered");
