import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import {spawn} from 'node:child_process';
const server=spawn('python3',['-m','http.server','4173','--bind','127.0.0.1','--directory','dist'],{stdio:'ignore'});let browser;
try{
 for(let i=0;i<60;i++){try{if((await fetch('http://127.0.0.1:4173/')).ok)break}catch{}await new Promise(r=>setTimeout(r,200))}
 browser=await chromium.launch();
 for(const width of [390,768,1440]){
  const page=await browser.newPage({viewport:{width,height:852},serviceWorkers:'block'});const errors=[];page.on('pageerror',e=>errors.push(String(e)));
  await page.route('**/data/fixture-*.json',async route=>{
   const resp=await route.fetch(),data=await resp.json();
   for(const r of data)r.category='Довга тестова категорія '+r.book.split('-').at(-1);
   await route.fulfill({response:resp,json:data});
  });
  await page.goto('http://127.0.0.1:4173/');
  const carousel=page.locator('#categories');
  const target=carousel.locator('button[data-cat]').last();
  await target.click();
  const active=await target.getAttribute('data-cat');
  const left=await carousel.evaluate(el=>el.scrollLeft);
  if(width===390)assert.ok(left>0,'mobile carousel must overflow');
  await page.locator('#results [data-recipe]').first().click();
  await page.waitForSelector('#recipeDialog[open]');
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
}finally{await browser?.close();server.kill()}
