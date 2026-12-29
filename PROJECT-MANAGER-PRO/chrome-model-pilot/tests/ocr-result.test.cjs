const assert=require('node:assert/strict');
const {parse}=require('../ocr-result.js');
for(const target of ['INSTANT','MEDIUM','HIGH','STOP'])assert.equal(parse({text:'MODEL_NEXT: '+target+'\n',confidence:95}),target);
for(const text of ['MODEL_NEXT: MEDIUM\nMODEL_NEXT: HIGH','> MODEL_NEXT: HIGH','MODEL_NEXT: LOW','MODEL_NEXT: EXTRA_HIGH','MODEL_NEXT: medium','MODEL NEXT: HIGH','MODEL_NEXT:HIGH','MODEL_NEXT: HIGH?','"MODEL_NEXT: HIGH"','x MODEL_NEXT: HIGH','MODEL_NEXT: H1GH',''])assert.equal(parse({text,confidence:99}),null,text);
for(const confidence of [NaN,Infinity,-1,0,89.999,101,'99',null])assert.equal(parse({text:'MODEL_NEXT: HIGH',confidence}),null);
console.log('PASS: exact high-confidence OCR parser, ambiguity and unsupported targets rejected');
