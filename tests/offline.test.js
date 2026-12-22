import test from 'node:test';import assert from 'node:assert/strict';import fs from 'node:fs';import vm from 'node:vm';
test('core activates quickly; full catalog and photos download, offline navigation and failed update retention',async()=>{
 const code=fs.readFileSync('dist/sw.js','utf8'), files=JSON.parse(code.match(/,ALL=(\[.*?\]);/)[1]);
 const old=new Map([['savora-old',new Map([['https://test.local/index.html',new Response('old')],['https://test.local/assets/index-old.js',new Response('old js')]])]]),handlers={};let failCore=false,failPhotos=false,offline=false,skipped=false,claimed=false;
 const url=r=>typeof r==='string'?new URL(r,'https://test.local/').href:r.url;
 const caches={open:async k=>{if(!old.has(k))old.set(k,new Map());const m=old.get(k);return {match:async r=>m.get(url(r)),put:async(r,v)=>{m.set(url(r),v.clone())}}},keys:async()=>[...old.keys()],delete:async k=>old.delete(k)};
 const fetch=async r=>{let f=new URL(url(r)).pathname.slice(1);if(f==='index.html'){const r=new Response(fs.readFileSync('dist/index.html'));Object.defineProperty(r,'redirected',{value:true});return r}if(!f)f='index.html';if(offline||failPhotos&&f.startsWith('photos/')||failCore&&f.endsWith('.json'))throw Error('offline');return new Response(fs.readFileSync('dist/'+f))};
 vm.runInNewContext(code,{URL,Response,location:{origin:'https://test.local'},caches,fetch,self:{registration:{scope:'https://test.local/'},addEventListener:(k,fn)=>handlers[k]=fn,skipWaiting:async()=>{skipped=true},clients:{claim:async()=>{claimed=true}}}});
 const event=async(k,extras={})=>{let result;handlers[k]({...extras,waitUntil:p=>{result=p},respondWith:p=>{result=p}});return result};
 failCore=true;await assert.rejects(event('install'));assert.equal(skipped,false);assert.ok(old.has('savora-old'));
 failCore=false;failPhotos=true;await event('install');assert.equal(skipped,true);const key=[...old.keys()].find(k=>k!=='savora-old');assert.equal(old.get(key).size,files.filter(x=>!x.startsWith('photos/')).length);
 await event('activate');assert.ok(claimed);assert.equal(old.has('savora-old'),true);
 let msg, updates=[];await event('message',{data:{type:'download',automatic:true},source:{postMessage:v=>{msg=v;updates.push(v)}}});assert.equal(msg.type,'offline-error');
 assert.ok(updates.some(v=>v.type==='offline-progress'&&v.total===files.length&&v.completed<files.length),'partial download reports progress');
 assert.ok(msg.completed<msg.total,'failure must not report full cache');
 
 failPhotos=false;await event('message',{data:{type:'download',automatic:true},source:{postMessage:v=>msg=v}});assert.equal(msg.type,'offline-done');assert.equal(old.get(key).size,files.length);assert.equal(msg.completed,files.length);assert.equal(msg.total,files.length);
 await event('message',{data:{type:'offline-status'},source:{postMessage:v=>msg=v}});assert.equal(msg.type,'offline-status');assert.equal(msg.completed,msg.total);
 offline=true;
 const page=await event('fetch',{request:{url:'https://test.local/',method:'GET',mode:'navigate'}});assert.ok((await page.clone().text()).includes('Savora'));const photo=files.find(x=>x.startsWith('photos/'));assert.ok((await (await event('fetch',{request:{url:'https://test.local/'+photo,method:'GET',mode:'cors'}})).clone().arrayBuffer()).byteLength>0);
 const catalog=await event('fetch',{request:{url:'https://test.local/data/books.json',method:'GET',mode:'cors'}});assert.ok((await catalog.clone().json()).length>=5);
 const oldAsset=await event('fetch',{request:{url:'https://test.local/assets/index-old.js',method:'GET',mode:'cors'}});assert.equal(await oldAsset.clone().text(),'old js');
 old.get(key).delete('https://test.local/index.html');old.get('savora-old').set('https://test.local/index.html',new Response('<div id="app">previous release</div>'));const recovered=await event('fetch',{request:{url:'https://test.local/',method:'GET',mode:'navigate'}});assert.ok((await recovered.text()).includes('previous release'));old.get('savora-old').delete('https://test.local/index.html');const unavailable=await event('fetch',{request:{url:'https://test.local/',method:'GET',mode:'navigate'}});assert.equal(unavailable.status,503);assert.ok((await unavailable.text()).includes('Ваші дані не видалено'))
})
