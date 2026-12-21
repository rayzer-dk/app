import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import {spawn} from 'node:child_process';
const server=spawn('python3',['-m','http.server','4173','--bind','127.0.0.1','--directory','dist'],{stdio:'ignore'});let browser;
try{
 for(let i=0;i<60;i++){try{if((await fetch('http://127.0.0.1:4173/')).ok)break}catch{}await new Promise(r=>setTimeout(r,200))}
 browser=await chromium.launch();
 for(const width of [390,768,1440]){
  const page=await browser.newPage({viewport:{width,height:852},serviceWorkers:'block'});const errors=[];page.on('pageerror',e=>errors.push(String(e)));
  await page.goto('http://127.0.0.1:4173/');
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
