/* Synthetic Chromium: visual route may only nominate a fresh, standalone assistant line. */
const assert=require('node:assert/strict'),path=require('node:path'),{chromium}=require('playwright');
const url='https://chatgpt.com/c/abc';const a=(id,body)=>`<div id="${id}"><div><p>${body}</p><div style="height:24px"><button aria-label="Copy response">Copy</button><button aria-label="Rate response">Rate</button><button aria-label="Read aloud">Voice</button></div></div></div>`;
const u=id=>`<div id="${id}"><div>Prompt</div><button aria-label="Edit message">Edit</button></div>`;
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||'/usr/bin/chromium',args:['--no-sandbox']});
 try{
  const p=await browser.newPage({viewport:{width:1100,height:950}});
  await p.route('**/*',r=>r.request().url()===url?r.fulfill({contentType:'text/html; charset=utf-8',body:`<!doctype html><meta charset="utf-8"><style>main{width:700px}p{font:18px Arial;margin:4px 0 7px}</style><main><div><p>Unrecognized external fragment</p><button aria-label="Unknown control">Unknown</button></div><section id="thread">${u('u0')}${a('a0','Previous reply')}${u('u1')}${a('a1','Old reply')}</section><textarea id="editor"></textarea></main>`}):r.abort());await p.goto(url);await p.bringToFront();
  for(const name of ['recommendation.js','response-watcher.js'])await p.addScriptTag({path:path.resolve(__dirname,'..',name)});
  await p.evaluate(()=>{globalThis.PMProModelPicker={modelReadiness:()=>({ready:true,generating:false,idleControl:'voice',composerNode:document.querySelector('#editor')})};window.base=PMProResponseWatcher.continuationBase();});
  assert.equal(await p.evaluate(()=>PMProResponseWatcher.visualTail(base)),null,'cold start');
  await p.evaluate(html=>thread.insertAdjacentHTML('beforeend',html),u('u2')+a('a2','MODEL_<span>NEXT:</span> MEDIUM'));
  // Public-facing fixture asserts the two possible outcomes: if legacy DOM
  // already proves the answer it wins; otherwise OCR must be local and fresh.
  const verdict=await p.evaluate(()=>{const d=PMProResponseWatcher.continuationSnapshot(base),v=PMProResponseWatcher.visualTail(base,true);return {dom:d?.target,rect:v?.rect,row:v?.row.id,block:v?.block.tagName,reason:PMProResponseWatcher.latestSnapshot().reason};});
  assert.ok(verdict.dom==='MEDIUM'||(verdict.rect&&verdict.row==='a2'&&verdict.block==='P'),JSON.stringify(verdict));
  await p.evaluate(()=>{document.querySelector('#a2 p').innerHTML='<code>MODEL_NEXT: HIGH</code>';});
  assert.equal(await p.evaluate(()=>PMProResponseWatcher.visualTail(base)),null,'code must not be captured');
  await p.evaluate(()=>{document.querySelector('#a2 p').textContent='MODEL_NEXT: HIGH';thread.insertAdjacentHTML('beforeend','<div>Unknown later prompt</div>');});
  assert.equal(await p.evaluate(()=>PMProResponseWatcher.visualTail(base)),null,'unknown tail must not be captured');
  await p.close();console.log('PASS: fresh assistant line only, DOM primary, code and later unknown tail rejected');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
