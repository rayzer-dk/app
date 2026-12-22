import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import {spawn} from 'node:child_process';
import {createServer} from 'node:http';
import {readFileSync} from 'node:fs';
import {resolve,extname,sep} from 'node:path';
const server=spawn('python3',['-m','http.server','4173','--bind','127.0.0.1','--directory','dist'],{stdio:'ignore'});let browser;
try{
 for(let i=0;i<60;i++){try{if((await fetch('http://127.0.0.1:4173/')).ok)break}catch{}await new Promise(r=>setTimeout(r,200))}
 browser=await chromium.launch();
 for(const width of [320,390,768,1440]){
  const page=await browser.newPage({viewport:{width,height:852},serviceWorkers:'block'});const errors=[];page.on('pageerror',e=>errors.push(String(e)));
  await page.addInitScript(()=>{
    localStorage.setItem('savora:pantry',JSON.stringify(['Яйце']));
    localStorage.setItem('savora:voice-approved','1');
    window.SpeechRecognition=class {
      start(){this.onstart?.();setTimeout(()=>{this.onresult?.({results:[[{transcript:'Додати кріп'}]]});this.onend?.()},20)}
      stop(){this.onend?.()}
      abort(){this.onend?.()}
    };
  });
  await page.route('**/data/fixture-*.json',async route=>{
   const resp=await route.fetch(),data=await resp.json();
   for(const r of data)r.category='Довга тестова категорія '+r.book.split('-').at(-1);
   await route.fulfill({response:resp,json:data});
  });
  await page.goto('http://127.0.0.1:4173/');
  await page.waitForSelector('#results .recipe');
  const box=sel=>page.locator(sel).first().boundingBox();
  const [search,filter,title,count,add,view]=await Promise.all(['.searchbar .search','#filter','.catalog-heading h1','.catalog-heading .page-count','#new-recipe','.view-toggle'].map(box));
  assert.ok(Math.abs(search.y-filter.y)<=2 && filter.x>=search.x+search.width-1,'filter right of search');
  assert.ok(title.y>=search.y+search.height-1,'title below search row');
  assert.ok(add.x-count.x-count.width>=0 && add.x-count.x-count.width<=14,'add beside count');
  assert.ok(Math.abs(title.y+title.height/2-view.y-view.height/2)<=2,'view aligned with title');
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'no horizontal scrolling');
  await page.click('#filter');
  assert.ok(await page.locator('#filters').isVisible());
  await page.click('#apply-filters');
  assert.equal(await page.locator('#filters').isVisible(),false);
  await page.locator('[data-view="list"]').click();
  assert.ok(await page.locator('.recipes.list').isVisible());
  await page.locator('[data-view="grid"]').click();
  await page.click('#new-recipe');
  assert.ok(await page.locator('.recipe-editor').isVisible());
  await page.goBack();
  await page.waitForFunction(()=>!document.querySelector('#recipeDialog')?.open);
  await page.locator('#query').fill('яйце');
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
  await page.locator('#query').fill('');
  await page.screenshot({path:'guide-toolbar-'+width+'.png'});
  const carousel=page.locator('#categories');
  const target=carousel.locator('button[data-cat]').last();
  await target.click();
  const active=await target.getAttribute('data-cat');
  const left=await carousel.evaluate(el=>el.scrollLeft);
  if(width<=390)assert.ok(left>0,'mobile carousel must overflow');
  await page.locator('#results [data-recipe]').first().click();
  await page.waitForSelector('#recipeDialog[open]');
  const all=page.locator('#add-all'),missing=page.locator('#add-missing');
  assert.ok(await all.isVisible() && await missing.isVisible());
  const a=await all.boundingBox(),m=await missing.boundingBox();
  assert.ok(Math.abs(a.y-m.y)<=1 && Math.abs(a.height-m.height)<=1 && m.x>=a.x+a.width-1,'shopping actions share a single row');
  await page.locator('[data-ingredient]').first().check();
  assert.match(await all.innerText(),/Додати вибране/);
  await all.click();
  let items=await page.evaluate(()=>JSON.parse(localStorage.getItem('savora:shop')));
  assert.equal(items.length,1);assert.match(items[0].text,/Яйце/);
  await missing.click();
  items=await page.evaluate(()=>JSON.parse(localStorage.getItem('savora:shop')));
  assert.equal(items.length,2);assert.match(items[1].text,/Картопля/);
  await missing.click();
  assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('savora:shop')).length),2);
  await page.locator('[data-ingredient]').first().uncheck();
  assert.match(await all.innerText(),/Додати все/);
  await page.locator('#recipe-note').fill('Менше солі');
  await page.locator('[data-mic="recipe-note"]').click();
  await page.waitForFunction(()=>document.querySelector('#recipe-note').value==='Менше солі\nДодати кріп');
  assert.equal(await page.evaluate(()=>Object.values(JSON.parse(localStorage.getItem('savora:notes')))[0]),'Менше солі\nДодати кріп');
  assert.equal(await page.locator('[data-mic="recipe-note"]').getAttribute('aria-pressed'),'false');
  await page.locator('.recipe-shopping-actions').scrollIntoViewIfNeeded();
  await page.screenshot({path:'guide-shopping-'+width+'.png'});

  await page.goBack();
  await page.waitForFunction(()=>!document.querySelector('#recipeDialog')?.open);
  assert.equal(await carousel.locator('.on').getAttribute('data-cat'),active);
  assert.equal(await carousel.evaluate(el=>el.scrollLeft),left);
  const sort=page.locator('#sort-recipes');
  assert.equal(await sort.evaluate(e=>getComputedStyle(e).appearance),'none');
  const light=await sort.evaluate(e=>getComputedStyle(e).backgroundColor);
  await page.getByRole('button',{name:'Тема',exact:true}).click();
  assert.notEqual(await sort.evaluate(e=>getComputedStyle(e).backgroundColor),light);
  await sort.selectOption('kcal-asc');
  assert.equal(await sort.inputValue(),'kcal-asc');
  await page.screenshot({path:'guide-catalog-'+width+'.png'});
  await page.getByRole('button',{name:'Тема',exact:true}).click();
  await page.getByRole('button',{name:'Довідник',exact:true}).click();
  await page.locator('[data-guide-group="calc"]').click();
  await page.getByText('Масштабування рецепта',{exact:true}).click();
  const calc=page.locator('[data-guide-tool="portion"]');
  assert.match(await calc.locator('output').innerText(),/200 г/);
  await calc.locator('input').nth(1).fill('6');assert.match(await calc.locator('output').innerText(),/300 г/);
  await page.getByText('Зміна діаметра круглої форми',{exact:true}).click();
  await page.waitForFunction(()=>!document.querySelector('[data-guide="portion-tool"]').open);
  assert.match(await page.locator('[data-guide-tool="pan"] output').innerText(),/144 г/);
  await page.locator('#guide-search').fill('какао');
  await page.getByText('Вага продуктів у склянці та ложці',{exact:true}).click();
  assert.ok(await page.locator('.guide-table').getByText('Какао без цукру',{exact:true}).isVisible());
  await page.locator('#measure-product').selectOption('84');await page.locator('#measure-grams').fill('42');
  assert.match(await page.locator('#measure-result').innerText(),/0\.5 скл\./);
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
  assert.deepEqual(errors,[]);
  await page.screenshot({path:'guide-'+width+'.png',fullPage:true});
  console.log('PASS guide '+width+'px');
  await page.close();
 }
 // Simulate an owner-only manifest: browser must include its same-origin session.
 let authorizedManifestRequests=0,failPhoto=false,delayPhoto=false;
 const root=resolve('dist');
 const fixtureServer=createServer((req,res)=>{
   const pathname=new URL(req.url,'http://127.0.0.1:4174/').pathname;
   if(pathname==='/index.html'){res.writeHead(308,{Location:'/'});return res.end()}
   if(pathname.startsWith('/photos/')&&failPhoto){res.writeHead(503);return res.end('temporary unavailable')}
   if(pathname==='/manifest.webmanifest'){
     if(!req.headers.cookie?.includes('savora_test=owner')){res.writeHead(401);return res.end('not signed in')}
     authorizedManifestRequests++;
   }
   const file=resolve(root,'.'+(pathname==='/'?'/index.html':pathname));
   if(!file.startsWith(root+sep)){res.writeHead(404);return res.end()}
   try{const mime={'.html':'text/html','.js':'text/javascript','.json':'application/json','.webmanifest':'application/manifest+json','.css':'text/css','.png':'image/png','.webp':'image/webp','.svg':'image/svg+xml'};
     const data=readFileSync(file);const send=()=>{res.writeHead(200,{'Content-Type':mime[extname(file)]||'application/octet-stream'});res.end(data)};if(delayPhoto&&pathname.startsWith('/photos/'))setTimeout(send,1700);else send();
   }catch{res.writeHead(404);res.end()}
 });
 await new Promise(resolve=>fixtureServer.listen(4174,'127.0.0.1',resolve));
 try{
  const owner=await browser.newContext({serviceWorkers:'block'});
  await owner.addCookies([{name:'savora_test',value:'owner',url:'http://127.0.0.1:4174/'}]);
  const page=await owner.newPage();
  await page.goto('http://127.0.0.1:4174/');
  await page.waitForSelector('#results .recipe');
  const cdp=await owner.newCDPSession(page);
  const manifest=await cdp.send('Page.getAppManifest');
  assert.equal(JSON.parse(manifest.data).short_name,'Savora','private manifest parsed');
  assert.ok(authorizedManifestRequests>0,'browser sent same-origin session for manifest');
  await page.click('#settings');
  assert.match(await page.locator('#install-state').innerText(),/Через меню браузера|Готово до встановлення/);
  await page.evaluate(()=>{
   const e=new Event('beforeinstallprompt',{cancelable:true});
   e.prompt=async()=>{window.__testPromptCalled=true};
   e.userChoice=Promise.resolve({outcome:'accepted'});
   window.dispatchEvent(e);
  });
  assert.equal(await page.locator('#install-state').innerText(),'Готово до встановлення');
  await page.click('#install-pwa');
  assert.equal(await page.evaluate(()=>window.__testPromptCalled),true);
  assert.match(await page.locator('#dialog-status').innerText(),/Запит на встановлення надіслано/);
  await owner.close();
  console.log('PASS signed-in manifest and install control');
  // Real service worker, initially failed photo, retry and offline reload.
  failPhoto=true;
  const offlineCtx=await browser.newContext({serviceWorkers:'allow',viewport:{width:390,height:852}});
  await offlineCtx.addCookies([{name:'savora_test',value:'owner',url:'http://127.0.0.1:4174/'}]);
  const offlinePage=await offlineCtx.newPage();
  await offlinePage.addInitScript(()=>{
   window.testOffline=[];
   navigator.serviceWorker?.addEventListener('message',e=>{if(e.data?.type?.startsWith('offline-'))window.testOffline.push(e.data)});
  });
  await offlinePage.goto('http://127.0.0.1:4174/');
  await offlinePage.waitForSelector('#results .recipe');
  await offlinePage.waitForFunction(()=>window.testOffline.some(m=>m.type==='offline-error'),{},{timeout:20000});
  await offlinePage.click('#settings');
  await offlinePage.locator('#offline').click();
  await offlinePage.waitForFunction(()=>document.querySelector('#offline-state')?.textContent.includes('Не все збережено'));
  failPhoto=false; delayPhoto=true;
  await offlinePage.locator('#offline').click();
  await offlinePage.waitForFunction(()=>!document.querySelector('#offline-progress')?.hidden);
  assert.match(await offlinePage.locator('#offline-state').innerText(),/Завантажую/);
  await offlinePage.waitForFunction(()=>document.querySelector('#offline-state')?.textContent.includes('Збережено офлайн'),{},{timeout:30000});
  const result=await offlinePage.evaluate(()=>window.testOffline.filter(m=>m.type==='offline-done').at(-1));
  assert.equal(result.completed,result.total);
  await offlinePage.screenshot({path:'guide-offline-complete.png'});
  await offlineCtx.setOffline(true);
  await offlinePage.reload();
  await offlinePage.waitForSelector('#results .recipe');
  await offlinePage.waitForFunction(()=>document.querySelector('#results img')?.naturalWidth>0);
  assert.ok(await offlinePage.locator('#results .recipe').count()>0);
  await offlineCtx.close();
  console.log('PASS real offline failure, progress, retry and airplane-mode reload');
 }finally{fixtureServer.closeAllConnections();await new Promise(resolve=>fixtureServer.close(resolve))}
}finally{await browser?.close();server.kill()}
