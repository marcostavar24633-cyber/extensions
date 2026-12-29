/* Offline installed-logic fixture: new reply -> confirmed model -> one send. */
const assert=require('node:assert/strict');
const path=require('node:path');
const {chromium}=require('playwright');
const root=path.resolve(__dirname,'..');
const url='https://chatgpt.com/c/12345678-1234-1234-1234-123456789abc';
const html=`<!doctype html><meta charset="utf-8"><main style="width:750px"><section id="turns">
<article data-turn="user" data-turn-id="u0">old prompt</article><article data-turn="assistant" data-turn-id="a0"><p>MODEL_NEXT: HIGH</p><div><button aria-label="Copy">Copy</button><button aria-label="Rate response">Rate</button><button aria-label="Read aloud">Voice</button></div></article></section>
<div id="composer" style="position:fixed;bottom:15px;left:15px"><textarea id="prompt-textarea"></textarea><button id="model" aria-controls="model-menu" aria-expanded="false">6.2 Sol High</button><button id="send" aria-label="Send message">Send</button></div>
<div id="model-menu" role="menu" hidden style="position:fixed;left:20px;bottom:85px"><button role="menuitemradio" aria-checked="false" id="instant">6.2 Sol Instant</button><button role="menuitemradio" aria-checked="false" id="medium">6.2 Sol Средний</button><button role="menuitemradio" aria-checked="true" id="high">6.2 Sol High</button></div></main>
<script>window.events=[];window.rejectModel=false;const model=document.querySelector('#model'),menu=document.querySelector('#model-menu');model.onclick=()=>{menu.hidden=false;model.setAttribute('aria-expanded','true')};for(const opt of menu.querySelectorAll('button'))opt.onclick=()=>{events.push('model:'+opt.id);if(!rejectModel)model.textContent=opt.textContent;menu.hidden=true;model.setAttribute('aria-expanded','false');};document.querySelector('#send').onclick=()=>{const e=document.querySelector('#prompt-textarea');events.push('send:'+e.value);e.value='';};window.startReply=()=>composer.insertAdjacentHTML('beforeend','<button data-testid="stop-button">Stop</button>');window.endReply=(target,append=true)=>{document.querySelector('[data-testid=stop-button]').remove();if(append)turns.insertAdjacentHTML('beforeend','<article data-turn="user" data-turn-id="u1">new prompt</article><article data-turn="assistant" data-turn-id="a1"><p>'+target+'</p><div><button aria-label="Copy">Copy</button><button aria-label="Rate response">Rate</button><button aria-label="Read aloud">Voice</button></div></article>');};</script>`;
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||'/usr/bin/chromium',args:['--no-sandbox']});
 try{
  async function setup(){const p=await browser.newPage({viewport:{width:1250,height:950}});await p.route('https://chatgpt.com/**',r=>r.fulfill({contentType:'text/html; charset=utf-8',body:html}));await p.goto(url);await p.bringToFront();await p.evaluate(()=>{const original=Element.prototype.attachShadow;Element.prototype.attachShadow=function(o){const r=original.call(this,o);if(this.id==='pmp-chrome-model-pilot')window.pilot=r;return r;};});for(const name of require('../manifest.json').content_scripts[0].js)await p.addScriptTag({path:path.join(root,name==='model-picker.js'?'chrome-model-picker.js':name)});await p.waitForTimeout(600);return p;}
  async function press(p,label){const xy=await p.evaluate(t=>{const b=[...pilot.querySelectorAll('button')].find(x=>x.textContent===t);if(!b)throw Error(t);b.scrollIntoView({block:'nearest'});const r=b.getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2];},label);await p.mouse.click(...xy);}
  async function arm(p){await press(p,'AutoClick Pro '+require('../manifest.json').version);await press(p,'Настройки');await press(p,'Автопродолжение: выкл');await p.waitForTimeout(350);}
  for(const scenario of ['success','failed-model','stale','stop','no-directive']){
   const p=await setup();await arm(p);await p.waitForTimeout(2300);assert.deepEqual(await p.evaluate(()=>events),[],'no old reply replay');
   if(scenario==='failed-model')await p.evaluate(()=>rejectModel=true);
   await p.evaluate(()=>startReply());await p.waitForTimeout(650);
   await p.evaluate(({scenario})=>endReply(scenario==='stop'?'MODEL_NEXT: STOP':scenario==='no-directive'?'Completed without directive':'MODEL_NEXT: MEDIUM',scenario!=='stale'),{scenario});
   if(scenario==='success'||scenario==='no-directive'){
     await p.waitForFunction(()=>events.some(e=>e.startsWith('send:')),null,{timeout:10000});
     assert.deepEqual(await p.evaluate(()=>events),scenario==='success'?['model:medium','send:продолжай']:['send:продолжай']);
     await p.waitForTimeout(1000);assert.equal(await p.evaluate(()=>events.filter(e=>e.startsWith('send:')).length),1);
   }else{
     await p.waitForFunction(()=>[...pilot.querySelectorAll('button')].some(b=>b.textContent==='Автопродолжение: выкл'),null,{timeout:12000});
     assert.equal(await p.evaluate(()=>events.filter(e=>e.startsWith('send:')).length),0);
     if(scenario==='stale'||scenario==='stop')assert.deepEqual(await p.evaluate(()=>events),[]);
   }
   await p.close();
  }
  // User typing pauses rather than replacing a draft; a manual send is
  // followed by a newly observed generation, not a replay of the old one.
  const p=await setup();await p.evaluate(()=>{document.body.insertAdjacentHTML('beforeend','<button id="armManual">Enable independent</button>');armManual.onclick=e=>window.session=PMProModelPicker.beginAutoContinue(e,(m,on)=>window.msg=m,()=>true,()=>false,async()=>({ok:true}),()=>1000);});
  await p.locator('#armManual').click();await p.locator('#prompt-textarea').fill('my draft');await p.waitForTimeout(1500);
  assert.equal(await p.evaluate(()=>session.active()),true);assert.equal(await p.locator('#prompt-textarea').inputValue(),'my draft');assert.deepEqual(await p.evaluate(()=>events),[]);
  await p.locator('#send').click();await p.evaluate(()=>startReply());await p.waitForTimeout(600);await p.evaluate(()=>endReply('Completed'));
  await p.waitForFunction(()=>events.length===2,null,{timeout:6000});assert.deepEqual(await p.evaluate(()=>events),['send:my draft','send:продолжай']);await p.close();
  console.log('PASS: sequential model-before-send, no stale/STOP/unverified send, no directive preserves model, manual input pause and new generation');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
