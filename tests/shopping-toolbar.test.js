import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const source=readFileSync(new URL('../src/main.js',import.meta.url),'utf8');
test('recipe shopping actions share one responsive row and explain their scope',()=>{
 const detail=source.split('function drawDetail(){')[1].split('function ')[0];
 assert.match(detail,/<div class="recipe-shopping-actions">[\s\S]*?id="add-all"[\s\S]*?Додати все[\s\S]*?id="add-missing"[\s\S]*?Докупити[\s\S]*?<\/div><h2>Приготування/);
 assert.match(source,/Додати вибране/);
});
