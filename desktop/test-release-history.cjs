const assert=require('node:assert/strict');
const {combinedNotes,selectWeb,fetchHistory}=require('./assets/release-ui.js');
function rel(v,body,extra={}){return {tag_name:'v'+v,body,draft:false,assets:[{name:`Relay-iOS-Web-${v}.zip`,state:'uploaded'}],...extra}}
const list=[rel('5.9.8','Intermediate',{assets:[]}),rel('5.9.10','Newest'),rel('5.9.7','Installed'),rel('5.9.9','Second'),rel('5.9.11','Draft',{draft:true}),rel('5.9.12','Not available',{assets:[]}),rel('5.9.10','Duplicate'),rel('5.9.6','Old'),rel('5.9.13-beta','Invalid')];
const expected='v5.9.10\nNewest\n\nv5.9.9\nSecond\n\nv5.9.8\nIntermediate';
assert.deepEqual(selectWeb(list,'5.9.7'),{version:'5.9.10',notes:expected});
assert.equal(selectWeb(list,'5.9.10'),null);
assert.equal(combinedNotes([rel('5.9.8',null)],'5.9.7','5.9.8'),'v5.9.8\nNo release notes supplied.');
assert.match(combinedNotes(list,'5.9.7','5.9.10',false),/history limit reached/);
assert.match(combinedNotes([rel('5.9.8','x'.repeat(130000))],'5.9.7','5.9.8'),/More notes on GitHub/);
(async()=>{let calls=[];const result=await fetchHistory(async u=>{calls.push(u);return {ok:true,json:async()=>calls.length===1?Array(100).fill(list[0]):[list[1]]}});assert.equal(calls.length,2);assert.equal(result.list.length,101);assert.equal(result.complete,true);assert.match(calls[1],/page=2$/);await assert.rejects(()=>fetchHistory(async()=>({ok:false})));console.log('10 web release-history assertions passed')})().catch(e=>{console.error(e);process.exitCode=1});
