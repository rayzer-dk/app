import test from 'node:test';
import assert from 'node:assert/strict';
globalThis.window={addEventListener(){}};
const {appendDictation}=await import('../src/pwa.js');
test('note dictation appends text without replacing existing notes',()=>{
 assert.equal(appendDictation('Менше солі','додати кріп',3000),'Менше солі\nдодати кріп');
 assert.equal(appendDictation('','  додати кріп  ',3000),'додати кріп');
 assert.equal(appendDictation('Менше солі','  ',3000),'Менше солі');
 assert.equal(appendDictation('1234','5678',7),'1234\n56');
 assert.equal(appendDictation('1234567','8',7),'1234567');
});
