import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const source=readFileSync(new URL('../src/main.js',import.meta.url),'utf8');
test('catalog places search and filter before compact title controls',()=>{
 const catalog=source.split('function catalog(){')[1].split('function drawResults')[0];
 assert.ok(catalog.indexOf('searchBox()') < catalog.indexOf('compactTitle(')||catalog.indexOf('searchBox()') < catalog.indexOf('catalog-heading'), 'search row must precede title row');
 assert.match(catalog,/catalog-heading/);
 const search=source.split('function searchBox(){')[1].split('function filterPanel')[0];
 assert.match(search,/id="filter"/);
 assert.doesNotMatch(search,/viewSwitch/);
});
