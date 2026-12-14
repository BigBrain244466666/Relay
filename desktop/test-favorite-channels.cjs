const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const src=fs.readFileSync(__dirname+'/assets/app.js','utf8');const ctx=vm.createContext({});
vm.runInContext(src.slice(src.indexOf('function favoriteChannels('),src.indexOf('function recommendationTrack(')),ctx);
ctx.stats={tracks:{'track:yt-abcdefghijk':{artist:'Channel A',ms:1000},'track:yt-ABCDEFGHIJK':{artist:'channel a',ms:3000},'track:yt-12345678901':{artist:'Channel B',ms:2000},'track:local-file':{artist:'Not YouTube',ms:999999},'track:yt-12345678902':{artist:'YouTube',ms:999999}}};
const rows=vm.runInContext('favoriteChannels(stats)',ctx);assert.equal(rows.length,2);assert.equal(rows[0].ms,4000);assert.equal(rows[0].id,'ABCDEFGHIJK');assert.equal(rows[1].name,'Channel B');assert.equal(vm.runInContext('favoriteChannels({}).length',ctx),0);console.log('Favorite channels: listening-time ranking, case-insensitive grouping, valid anchors, and empty history passed');
