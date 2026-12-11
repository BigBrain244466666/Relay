import fs from 'node:fs';
import assert from 'node:assert/strict';
import http from 'node:http';
import {Readable} from 'node:stream';
let source=fs.readFileSync('assets/cobalt-internal.js','utf8').replace(/^import .*"undici";$/m,'const request = (...args) => globalThis.mockRequest(...args);').replace(/^import .*"\.\/shared\.js";$/m,'const closeRequest = c=>c.abort(), getHeaders=()=>({}), pipe=(a,b)=>a.pipe(b);').replace(/^import .*"\.\/internal-hls\.js";$/m,'const isHlsResponse=()=>false;');
const {internalStream}=await import('data:text/javascript;base64,'+Buffer.from(source).toString('base64'));
let mode='success';
const realFetch=globalThis.fetch;
globalThis.fetch=async()=>({url:'https://example.invalid/audio',status:mode==='head403'?403:200,headers:new Headers({'content-length':mode==='empty'?'0':'4','content-type':mode==='html'?'text/html':'audio/mpeg'})});
globalThis.mockRequest=async()=>({statusCode:mode==='get403'?403:206,headers:{'content-length':'4','content-type': 'audio/mpeg'},body:Readable.from([Buffer.from('test')])});
const server=http.createServer((req,res)=>{res.status=n=>{res.statusCode=n;return res;};internalStream({service:'youtube',url:'https://example.invalid/audio',controller:new AbortController()},res)});
await new Promise(r=>server.listen(0,'127.0.0.1',r));
try {for (const [m,status,body] of [['success',200,'test'],['head403',403,''],['get403',403,''],['empty',502,''],['html',502,'']]) {mode=m;const r=await realFetch('http://127.0.0.1:'+server.address().port);assert.equal(r.status,status,m);assert.equal(await r.text(),body,m);console.log('Passed',m);}} finally {server.closeAllConnections();server.close();}
