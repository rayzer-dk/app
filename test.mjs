import {chromium} from 'playwright';
import fs from 'node:fs/promises';
import {createServer} from 'node:http';
import assert from 'node:assert/strict';
import path from 'node:path';
let fail=new Set();
const server=createServer(async(req,res)=>{
 const url=new URL(req.url,'http://localhost'),name=url.pathname;
 if(name.endsWith('/index.html')){res.writeHead(308,{Location:name.replace(/index.html$/,'')});return res.end();}
 if(fail.has(name)){res.writeHead(503);return res.end('temporary failure');}
 try{
  const file=path.join(process.cwd(),name.endsWith('/')?name+'index.html':name),buf=await fs.readFile(file);
  const type=name.endsWith('.js')?'application/javascript':name.endsWith('.json')?'application/json':name.endsWith('.svg')?'image/svg+xml':name.endsWith('.txt')?'text/plain':'text/html';
  res.writeHead(200,{'Content-Type':type,'Cache-Control':'no-store'});res.end(buf);
 }catch{res.writeHead(404);res.end();}
});
await new Promise(r=>server.listen(0,'127.0.0.1',r));
const origin='http://127.0.0.1:'+server.address().port;
const browser=await chromium.launch();
const wait=ms=>new Promise(r=>setTimeout(r,ms));
async function status(page,type='OFFLINE_STATUS'){
 return page.evaluate(async type=>{
 const worker=navigator.serviceWorker.controller;if(!worker)return null;
 return new Promise(resolve=>{const ch=new MessageChannel(),timer=setTimeout(()=>resolve(null),5000);ch.port1.onmessage=e=>{clearTimeout(timer);resolve(e.data)};worker.postMessage({type},[ch.port2]);});
 },type);
}
for (const app of ['luko','dansk']){
 const context=await browser.newContext(),page=await context.newPage(),root=origin+'/'+app+'/';
 const book='/'+app+'/books/fixture.json';
 fail.add(book);
 await page.goto(root);
 await page.evaluate(async()=>{window.reg=await navigator.serviceWorker.register('./sw.js');window.initialWorker=window.reg.installing||window.reg.waiting||window.reg.active;});
 await page.waitForFunction(()=>window.initialWorker?.state==='redundant',null,{timeout:20000});
 assert.equal(await status(page),null,'interrupted installation is not ready');
 fail.delete(book);
 await page.evaluate(async()=>{window.reg=await navigator.serviceWorker.register('./sw.js');try{await window.reg.update();}catch{}});
 await page.waitForFunction(()=>!!navigator.serviceWorker.controller,null,{timeout:20000});
 const first=await status(page);
 assert.equal(first.ready,true);assert.equal(first.done,4);assert.equal(first.total,4);
 await page.evaluate(()=>localStorage.setItem('reader-progress-fixture','saved'));
 // Delete a cached book then detect that offline completeness is false.
 await page.evaluate(async()=>{for(const key of await caches.keys()){const cache=await caches.open(key);for(const request of await cache.keys())if(new URL(request.url).pathname.endsWith('/books/fixture.json'))await cache.delete(request);}});
 const missing=await status(page);assert.equal(missing.ready,false);assert.equal(missing.done,3);
 fail.add(book);const failed=await status(page,'PREPARE_OFFLINE');assert.equal(failed.ready,false);
 fail.delete(book);const restored=await status(page,'PREPARE_OFFLINE');assert.equal(restored.ready,true);
 await context.setOffline(true);
 await page.goto(root+'index.html');
 assert.match(await page.locator('h1').innerText(),/Offline synthetic library/);
 assert.equal(await page.evaluate(async()=>JSON.parse(await (await fetch('./books/fixture.json')).text()).paragraphs[0]),'synthetic text only');
 assert.equal(await page.evaluate(()=>localStorage.getItem('reader-progress-fixture')),'saved');
 assert.equal((await status(page)).ready,true);
 await context.close();
 console.log('PASS '+app+' failed install/retry, exact progress count, missing asset recovery, canonical /index.html cold offline reload, persisted local data');
}
await browser.close();await new Promise(r=>server.close(r));
