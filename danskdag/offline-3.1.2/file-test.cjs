const assert = require('node:assert/strict');
const path = require('node:path');
const {pathToFileURL} = require('node:url');
const {chromium} = require('playwright');

(async () => {
  const browser = await chromium.launch();
  try {
    const context = await browser.newContext({offline:true,viewport:{width:1440,height:940}});
    const page = await context.newPage();
    const errors = [], http = [];
    page.on('pageerror', error => errors.push(error.message));
    page.on('request', request => { if (/^https?:/.test(request.url())) http.push(request.url()); });
    await page.goto(pathToFileURL(path.resolve(__dirname, 'app/Danskdag.html')).href);
    await page.locator('.learn-home').waitFor();
    assert.equal(await page.locator('html').getAttribute('data-offline'), 'true');
    assert.equal(await page.locator('meta[name=danskdag-version]').getAttribute('content'), '3.1.2');
    const tip = page.getByRole('dialog',{name:'Слово дня',exact:true});
    if (await tip.isVisible()) await tip.getByRole('button',{name:'Пізніше',exact:true}).click();
    await page.locator('.sidebar button[data-page="forms"]').click({timeout:8000});
    const sections = page.locator('.word-class-entry>summary');
    assert.equal(await sections.count(), 10);
    await sections.nth(1).click();
    await sections.nth(0).click();
    assert.equal(await page.locator('.word-class-entry[open]').getAttribute('data-part'), 'noun');
    assert.equal(await page.locator('.word-class-entry[open]').count(), 1);
    await page.locator('.app-header .app-home').click();
    await page.locator('.learn-home').waitFor();
    assert.deepEqual(errors, []);
    assert.deepEqual(http, []);
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
