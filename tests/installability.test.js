import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
test('private PWA manifest requests the signed-in session',()=>{
 const html=readFileSync(new URL('../index.html',import.meta.url),'utf8');
 assert.match(html,/<link\b(?=[^>]*rel="manifest")(?=[^>]*crossorigin="use-credentials")[^>]*>/);
});
