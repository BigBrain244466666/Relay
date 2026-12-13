const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const step=vm.runInNewContext(src.slice(src.indexOf('// BEGIN MEDIA INTERRUPTION POLICY'),src.indexOf('// END MEDIA INTERRUPTION POLICY'))+'\nmediaTransition');
const s={active:false,lastSound:0,pending:null,override:false};
for(const [sound,playing,token,time,expect] of [[false,true,'a',0,'none'],[true,true,'a',100,'pause'],[true,false,'a',200,'none'],[null,false,'a',5000,'none'],[false,false,'a',1000,'none'],[true,false,'a',2000,'none'],[false,false,'a',5999,'none'],[false,false,'a',6000,'resume'],[false,false,'a',7000,'none'],[true,false,'a',8000,'none'],[true,true,'a',8100,'pause'],[false,false,'b',13000,'none']])assert.equal(step(s,sound,playing,token,time),expect);
assert.equal(step(s,true,true,'a',14000),'pause');s.pending=null;s.override=true;assert.equal(step(s,true,true,'a',15000),'none');assert.equal(step(s,false,false,'a',19000),'none');assert.equal(step(s,true,true,'a',20000),'pause');
console.log('16 other-media transition cases passed');
