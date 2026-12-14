const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const step=vm.runInNewContext(src.slice(src.indexOf('// BEGIN MEDIA INTERRUPTION POLICY'),src.indexOf('// END MEDIA INTERRUPTION POLICY'))+'\nmediaTransition');
const state=()=>({active:false,lastSound:0,pending:null,override:false,mediaSince:null,lastMedia:null});
let s=state();let count=0;function check(sound,playing,token,time,expect){assert.equal(step(s,sound,playing,token,time),expect,`${sound} at ${time}`);count++}
check(false,true,'a',0,'none');check('unknown',true,'a',100,'duck');check(false,true,'a',350,'none');check(false,true,'a',750,'unduck');
for(let t=1000;t<=4000;t+=250)check('notification',true,'a',t,'duck');check(false,true,'a',4700,'unduck');
s=state();for(let t=0;t<2000;t+=250)check('unknown',true,'a',t,'duck');check('unknown',true,'a',2000,'pause');check('unknown',false,'a',2250,'none');check(null,false,'a',2500,'none');check(false,false,'a',6000,'none');check(false,false,'a',6250,'resume');check(false,false,'a',7000,'none');
s=state();check('media',true,'a',0,'pause');s.pending=null;s.override=true;check('media',true,'a',250,'none');check(false,false,'a',1000,'unduck');check('media',true,'a',1200,'pause');check(false,false,'b',6000,'unduck');
s=state();check('notification',false,'a',0,'none');check(false,false,'a',800,'unduck');
console.log(`${count} duck/pause/resume/override cases passed`);
