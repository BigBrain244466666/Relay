const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const source=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const policy=vm.runInNewContext(source.slice(source.indexOf('// BEGIN HEADPHONE POLICY'),source.indexOf('// END HEADPHONE POLICY'))+'\nrouteTransition');
const s={connected:null,pending:null};
for(const [present,playing,token,expected] of [[false,true,'a','none'],[false,true,'a','none'],[true,true,'a','none'],[null,true,'a','none'],[false,true,'a','pause'],[false,false,'a','none'],[true,false,'a','resume'],[true,true,'a','none'],[false,false,'a','none'],[true,false,'a','none'],[false,true,'a','pause'],[true,false,'b','none']])assert.equal(policy(s,present,playing,token),expected);
assert.equal(policy(s,false,true,'a'),'pause');s.pending=null;assert.equal(policy(s,true,false,'a'),'none');console.log('14 headphone transition cases passed');
