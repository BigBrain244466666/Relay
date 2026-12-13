const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const source=fs.readFileSync(__dirname+'/assets/app.js','utf8');
const policy=vm.runInNewContext(source.slice(source.indexOf('// BEGIN SPEED POLICY'),source.indexOf('// END SPEED POLICY'))+'\npreservePitch');
for(const [rate,mode,expected] of [[.5,'auto',false],[.65,'auto',false],[.7,'auto',false],[.95,'auto',false],[1,'auto',true],[2,'auto',true],[.5,'original',true],[.5,'smooth',false],[1.5,'smooth',false],[.5,undefined,false],[.75,undefined,false]])assert.equal(policy(rate,mode),expected);
const html=fs.readFileSync(__dirname+'/assets/index.html','utf8');for(const id of ['speedMode','visualSpeedMode'])assert.equal((html.match(new RegExp('id="'+id+'"','g'))||[]).length,1);
console.log('13 speed policy and UI assertions passed');
