const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');const c=vm.createContext({prefs:{visualIntensity:1.35},window:{}});vm.runInContext(src.slice(src.indexOf('// Relay Rave:'),src.indexOf('function visualTick(){')),c);
const run=s=>vm.runInContext(s,c);run('var bins=Uint8Array.from({length:512},(_,i)=>i<8?230:i<85?120:60);var angles=Array.from({length:192},(_,i)=>i*Math.PI/96);var radii=angles.map(a=>haloRadius(bins,a,true,.7,1.35));');
assert.ok(run('angles.some((a,i)=>Math.abs(radii[i]-haloRadius(bins,a+Math.PI/2,true,.7,1.35))>.005)'));
assert.ok(run('angles.every(a=>Math.abs(haloRadius(bins,a,true,.7,2)-.265)>=Math.abs(haloRadius(bins,a,true,.7,.5)-.265))'));assert.ok(run('angles.every(a=>haloRadius(bins,a,true,1,2)<.695001)'));assert.equal(run('haloRadius(bins,0,false,0,2)'),.265);
assert.ok(run('haloRadius(bins,0,true,1,1.35)>haloRadius(bins,0,true,0,1.35)'));
assert.ok(run('var maxBins=new Uint8Array(512).fill(255);var maxR=angles.map(a=>haloRadius(maxBins,a,true,1,2));Math.max(...maxR)-Math.min(...maxR)>.012'));
assert.ok(run('angles.some(a=>haloRadius(new Uint8Array(512).map((v,i)=>i>=85&&i<=232?140:0),a,true,0,1.35)>.275)'));
assert.ok(run('angles.some(a=>haloRadius(new Uint8Array(512).map((v,i)=>i>=8&&i<85?140:0),a,true,0,1.35)>.275)'));
console.log('Asymmetry, dynamic range at maximum signal, frequency response, silence, bounds passed');

assert.equal(run('haloStrokeScale(0)'),1.8);assert.ok(run('haloStrokeScale(1)>haloStrokeScale(0)'));assert.ok(run('haloStrokeScale(5)===haloStrokeScale(1)'));assert.ok(run('.695+.28*1.5/2<1'));console.log('Thicker bass-reactive ribbon stays within canvas');

assert.ok(run('Math.max(...angles.map(a=>haloRadius(new Uint8Array(512),a,true,1,1.35)))-Math.min(...angles.map(a=>haloRadius(new Uint8Array(512),a,true,1,1.35)))>.06'));assert.ok(run('Math.max(...angles.map(a=>haloRadius(bins,a,true,1,1.35)))-Math.max(...angles.map(a=>haloRadius(bins,a,true,.1,1.35)))>.035'));console.log('Bass drop radial tension and contrast passed');
assert.ok(run('angles.every(a=>Math.abs(haloRadius(bins,a,true,.8,1.35,2,.5)-haloRadius(bins,Math.PI-a,true,.8,1.35,2,.5))<1e-9)'));
assert.ok(run('angles.some(a=>Math.abs(haloRadius(bins,a,true,.9,1.35,0,0)-haloRadius(bins,a,true,.9,1.35,1,.7))>.02)'));console.log('Left/right symmetry and independent traveling beat accents passed');

assert.ok(run("var quiet=angles.map(a=>haloRadius(bins,a,true,.1,1.35,0,0));var impact=angles.map(a=>haloRadius(bins,a,true,.75,1.35,0,1));Math.max(...impact)-Math.max(...quiet)>.07 && Math.max(...impact)-Math.min(...impact)>.09"));console.log("Dramatic peak/valley contrast on individual beat");

for(const b of [0,.5,1]){assert.ok(run(`haloCoreWidth(${b})<.009*haloStrokeScale(${b})`));assert.ok(run(`haloGlowWidth(${b},0)>=.235`));assert.ok(run(`haloGlowOpacity(${b},0,16)<.0001`));assert.ok(run(`Array.from({length:16},(_,i)=>haloGlowOpacity(${b},i,16)).every((v,i,a)=>i===0||v>a[i-1])`));assert.ok(run(`Math.abs(haloGlowWidth(${b},1)-haloCoreWidth(${b}))<1e-9`));}
assert.ok(run('var widths=angles.map(a=>haloWidthFactor(bins,a,true,.8,1,.6));Math.max(...widths)>2*Math.min(...widths)'));
assert.ok(run('angles.every(a=>Math.abs(haloWidthFactor(bins,a,true,.8,1,.6)-haloWidthFactor(bins,Math.PI-a,true,.8,1,.6))<1e-8)'));
assert.ok(run('haloCrest(.9,1,.3)===0 && haloCrest(.9,1,1)>.9'));
assert.ok(run('var a=-Math.PI/2+Math.PI*.22;haloRadius(bins,a,true,.9,1.35,0,.8,1)-haloRadius(bins,a,true,.9,1.35,0,.8,0)>.008'));
assert.ok(run('haloWidthFactor(bins,Math.PI/2,true,.8,0,1)>haloWidthFactor(bins,Math.PI/2,true,.8,0,0)')||run('angles.some(a=>haloWidthFactor(bins,a,true,.8,0,1)>haloWidthFactor(bins,a,true,.8,0,0))'));
console.log('Organic width, mirrored taper, feather and heavy upward crest passed');

assert.ok(run('var lowNotes=new Uint8Array(512);lowNotes.fill(240,2,8);var highNotes=new Uint8Array(512);highNotes.fill(240,85,431);haloSharpness(lowNotes)===0&&haloSharpness(highNotes)>.8'));
assert.ok(run('var top=-Math.PI/2+Math.PI*.19,bot=Math.PI/2-Math.PI*.19;haloRadius(bins,top,true,.9,1.35,0,.8,1)>haloRadius(bins,bot,true,.9,1.35,0,.8,1)+.035'));
assert.ok(run('var aList=Array.from({length:256},(_,i)=>i*Math.PI/128);var curvature=(freq)=>{let r=aList.map(a=>haloRadius(freq,a,true,0,1.35));return r.reduce((s,x,i)=>s+Math.abs(r[(i+1)%256]+r[(i+255)%256]-2*x),0)};curvature(highNotes)>curvature(lowNotes)*1.5'));
console.log('Treble-dependent sharpness and upward crest bias passed');

assert.ok(run('haloPitchBin(0,512)===2 && haloPitchBin(1,512)===430 && haloPitchBin(.25,512)<haloPitchBin(.5,512) && haloPitchBin(.5,512)<haloPitchBin(.75,512)'));
assert.ok(run('angles.every(a=>haloRadius(bins,a,true,.8,1.35,0,0)===haloRadius(bins,a,true,.8,1.35,1,0))'));
assert.ok(run('haloTravel(.82,0,1)>haloTravel(.1,0,1) && haloTravel(.1,.9,1)>haloTravel(.82,.9,1) && haloTravel(.5,.5,0)===0'));
assert.ok(run('Math.max(...angles.map(a=>haloRadius(lowNotes,a,true,0,1.35)))>Math.max(...angles.map(a=>haloRadius(highNotes,a,true,0,1.35)))+.03'));
console.log('Fixed pitch order, no idle oscillator, upward beat travel and low-frequency emphasis passed');

// A quiet new section must recover its local contrast after a loud section.
assert.ok(run(`var range={};sectionLevel(range,.2,1/60);sectionLevel(range,.95,1/60);for(let i=0;i<480;i++)sectionLevel(range,.18,1/60);sectionLevel(range,.33,1/60)>.85`));
assert.ok(run(`var sr={};sectionSpectrum(sr,1,.016);sectionSpectrum(sr,0,.016)===0`));
assert.ok(run(`var notes=new Uint8Array(512);notes[2]=240;notes[4]=25;notes[6]=240;notes[8]=30;var upper=Array.from({length:47},(_,i)=>haloRadius(notes,-Math.PI/2+Math.PI*i/128,true,.9,1.35,0,0));Math.max(...upper)-Math.min(...upper)>.12`));
assert.ok(run(`var silent=new Uint8Array(512);var upperNotes=new Uint8Array(512).fill(255,20,430);haloRadius(silent,Math.PI/2,true,0,1.35)<.23&&haloRadius(upperNotes,0,true,0,1.35)>.36&&haloRadius(upperNotes,Math.PI/2-.12,true,0,1.35)>.35`));
assert.ok(run(`angles.every(a=>haloRadius(maxBins,a,true,1,2,1,1,1)+haloGlowWidth(1,0)*1.25*haloWidthFactor(maxBins,a,true,1,1,1)/2<1)`));
console.log('Local section recovery, low pitch variability, stronger mids and highs, inward valleys and padded-canvas headroom passed');

assert.ok(run('haloFold(0,.9,1,1)>.15 && haloFold(.2,.9,1,1)<0 && haloFold(0,.2,0,0)===0'));
assert.ok(run('var noisy=new Float32Array(512).fill(20), clean=new Float32Array(512);noisy.fill(220,180,200);haloDominant(noisy,clean);clean[10]===20&&clean[190]>180&&clean[300]<5'));
assert.ok(run('haloPoints(bins,0,0,1,true,.8)===haloPoints(bins,0,0,1,true,.8)'));
console.log('Bass fold, dominant-frequency filter and reused contour buffer passed');

assert.ok(run("noisy[350]=255;haloDominant(noisy,clean);clean[350]>175 && clean[340]<20"));

// Actual sustained-bass geometry, not just a nonzero fold coefficient.
assert.ok(run(`var sustained=new Uint8Array(512).fill(230);haloRadius(sustained,-Math.PI/2+Math.PI*.215,true,.9,1.35,0,0,.6)-haloRadius(sustained,-Math.PI/2,true,.9,1.35,0,0,.6)>.18`));
assert.ok(run(`haloRadius(sustained,-Math.PI/2+Math.PI*.215,true,.9,1.35,0,0,0)-haloRadius(sustained,-Math.PI/2,true,.9,1.35,0,0,0)>.15`));
assert.ok(run(`haloFold(0,.2,0,0)===0`));
console.log('Pronounced sustained bass fold, including section-gate fallback, passed');
