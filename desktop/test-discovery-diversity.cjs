const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8'), c=vm.createContext({});
vm.runInContext(src.slice(src.indexOf('function diverseRecommendations('),src.indexOf('async function fetchRecommendations(')),c);
const rows=vm.runInContext(`diverseRecommendations([[1,2,3,4].map(id=>({t:{id,artist:'Channel A'}})),[5,6,7].map(id=>({t:{id,artist:'Channel B'}})),[8,9,10].map(id=>({t:{id,artist:'Channel C'}}))],6,new Set([1]))`,c);
assert.equal(rows.length,6);assert.equal(new Set(rows.map(x=>x.t.artist)).size,3);assert.ok(!rows.some(x=>x.t.id===1));assert.equal(rows.filter(x=>x.t.artist==='Channel A').length,2);assert.equal(rows[0].t.id,2);
console.log('Discovery interleaving, artist cap, history exclusion passed');
