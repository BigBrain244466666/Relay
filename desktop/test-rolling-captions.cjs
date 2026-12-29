const {readFileSync}=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const code=readFileSync(__dirname+'/assets/app.js','utf8');
const parse=vm.runInNewContext('('+code.slice(code.indexOf('function vttToLrc('),code.indexOf('const captionAttempts='))+')');
const rolling='00:00 --> 00:02\nintro four five!\n\n00:02 --> 00:03\nFour <c>five</c> six\n\n00:03 --> 00:04\nfive six\nSeven\n\n00:06 --> 00:07\nSeven';
assert.equal(parse(rolling),'[0:00.00]intro four five!\n[0:02.00]six\n[0:03.00]Seven\n[0:04.00]\n[0:06.00]Seven\n[0:07.00]');
assert.match(parse(rolling,false),/Four five six/);
console.log('Rolling multiword captions, intentional repeats and independent AI cues passed');
