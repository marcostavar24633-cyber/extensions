/* Offline timings: actual Chromium, trusted panel edits and synthetic transcript. */
const assert=require("node:assert/strict");
const path=require("node:path");
const { chromium }=require("playwright");
require("../recommendation.js");
const t=globalThis.PMProTiming;
assert.deepEqual(t.defaults(),{idle:10,scroll:0.35,model:0,manualContinue:5,diagnostic:5});
for(const [name,f] of Object.entries(t.fields)){
  assert.equal(t.normalize(name,f.min),f.min);
  assert.equal(t.normalize(name,f.max),f.max);
  for(const invalid of [NaN,Infinity,-Infinity,null,undefined,"2",true,f.min-1,f.max+1,f.min+f.step/3]){
    assert.equal(t.normalize(name,invalid),f.default,name+" invalid");
  }
}
assert.equal(t.ms("scroll",0.35),350);
const url="https://chatgpt.com/c/12345678-1234-1234-1234-123456789abc";
const root=path.resolve(__dirname,"..");
const html=`<!doctype html><meta charset="utf-8"><body><main style="width:800px">
<div id="scroller" style="height:360px;overflow:auto"><article data-turn="user" data-turn-id="old-u">Old</article><article id="old" data-turn="assistant" data-turn-id="old-a" style="height:1000px"><p>Old reply</p><button data-testid="copy-turn-action-button">Copy</button></article></div>
<textarea aria-label="Спросить ChatGPT"></textarea><button aria-haspopup="menu">6.2 Sol High</button></main></body>`;
async function add(page,files){for(const f of files)await page.addScriptTag({path:path.join(root,f==="model-picker.js"?"chrome-model-picker.js":f)});}
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||"/usr/bin/chromium",args:["--no-sandbox"]});
  try{
    const page=await browser.newPage({viewport:{width:1200,height:950}});
    await page.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:html}));
    await page.goto(url);await page.bringToFront();
    await add(page,["recommendation.js","chat-scroll.js","response-watcher.js"]);
    await page.evaluate(()=>{
      window.sc=PMProChatScroll.create(m=>window.note=m);
      sc.configure(2,0.1);window.start=performance.now();sc.start();
    });
    await page.waitForTimeout(650);
    assert.equal(await page.evaluate(()=>scroller.scrollTop),0);
    // Live shortening uses the last trusted gesture, not a reload or jump.
    await page.evaluate(()=>sc.configure(1,0.1));
    await page.waitForFunction(()=>!sc.paused()&&scroller.scrollTop>0,null,{timeout:2500});
    assert.ok(await page.evaluate(()=>performance.now()-start>=980));
    await page.mouse.move(400,200);await page.mouse.wheel(0,-400);
    await page.waitForFunction(()=>sc.paused());
    await page.evaluate(()=>{sc.configure(3,0.1);old.style.height="1800px";});
    await page.waitForTimeout(1250);
    assert.equal(await page.evaluate(()=>sc.paused()),true);
    await page.mouse.wheel(0,-200);
    await page.waitForTimeout(1200);
    assert.equal(await page.evaluate(()=>sc.paused()),true);
    await page.waitForFunction(()=>!sc.paused()&&scroller.scrollTop===scroller.scrollHeight-scroller.clientHeight,null,{timeout:3500});
    // Interval change while following: no immediate scrolling and no sidebar/menu actions.
    await page.evaluate(()=>{sc.configure(3,1);sc.jump();old.style.height="2200px";});
    await page.waitForTimeout(250);
    assert.ok(await page.evaluate(()=>scroller.scrollTop<scroller.scrollHeight-scroller.clientHeight));
    await page.waitForFunction(()=>scroller.scrollTop===scroller.scrollHeight-scroller.clientHeight,null,{timeout:2000});
    await page.evaluate(()=>{sc.stop();sc.configure(1,0.1);scroller.scrollTop=0;});
    await page.waitForTimeout(1200);
    assert.equal(await page.evaluate(()=>scroller.scrollTop),0);
    // Configured extra delay is on top of stability; live edits don't replay.
    await page.evaluate(()=>{
      window.observed=[];window.delay=3;window.at=performance.now();
      window.w=PMProResponseWatcher.watch(()=>{},async(value,guard)=>{if(!guard())throw Error("guard");observed.push({value,elapsed:performance.now()-at});return "Подтверждено: medium";},()=>false,false,()=>delay);
      window.appendTurn=(u,a)=>scroller.insertAdjacentHTML("beforeend",'<article data-turn="user" data-turn-id="'+u+'">New</article><article data-turn="assistant" data-turn-id="'+a+'"><p>MODEL_NEXT: MEDIUM</p><button data-testid="copy-turn-action-button">Copy</button></article>');
      appendTurn("new-u","new-a");
    });
    await page.waitForTimeout(2500);
    assert.deepEqual(await page.evaluate(()=>observed),[]);
    await page.evaluate(()=>delay=1);
    await page.waitForFunction(()=>observed.length===1,null,{timeout:3000});
    assert.ok(await page.evaluate(()=>observed[0].elapsed>=2100));
    await page.evaluate(()=>delay=3);
    await page.waitForTimeout(1300);
    assert.equal(await page.evaluate(()=>observed.length),1);
    await page.evaluate(()=>{appendTurn("second-u","second-a");});
    await page.waitForTimeout(1700);
    await page.evaluate(()=>{history.pushState({},"","/c/another");delay=0;});
    await page.waitForTimeout(1800);
    assert.equal(await page.evaluate(()=>observed.length),1,"navigation cancels delayed choice");
    await page.close();

    const p=await browser.newPage({viewport:{width:1200,height:950}});
    await p.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:html}));
    await p.addInitScript(()=>{
      const keys=()=>JSON.parse(localStorage.getItem("prefs")||"{}");
      const listeners=new Set();
      window.chrome={storage:{local:{get:async k=>({[k]:keys()[k]}),set:async values=>{
        const old=keys();localStorage.setItem("prefs",JSON.stringify({...old,...values}));
        for(const fn of listeners)fn(Object.fromEntries(Object.entries(values).map(([k,v])=>[k,{oldValue:old[k],newValue:v}])),"local");
      }},onChanged:{addListener:f=>listeners.add(f),removeListener:f=>listeners.delete(f)}}};
      const attach=Element.prototype.attachShadow;
      Element.prototype.attachShadow=function(o){const z=attach.call(this,o);if(this.id==="pmp-chrome-model-pilot")window.fixturePilot=z;return z;};
      window.externalTiming=(key,value)=>{for(const fn of listeners)fn({[key]:{newValue:value}},"local");};
    });
    await p.goto(url);await p.bringToFront();
    const scripts=require("../manifest.json").content_scripts[0].js;
    const runPanel=async()=>{await add(p,scripts);await p.waitForTimeout(250);};
    const click=async text=>{
      const r=await p.evaluate(text=>{const el=[...fixturePilot.querySelectorAll("button,summary")].find(x=>x.textContent===text);if(!el)throw Error(text);el.scrollIntoView({block:"nearest"});const r=el.getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2];},text);
      await p.mouse.click(...r);
    };
    const openTiming=async()=>{await click("AutoClick Pro "+require("../manifest.json").version);await click("Настройки");await click("Время и интервалы (сек.)");};
    const field=async(name,value)=>{
      const r=await p.evaluate(name=>{const el=fixturePilot.querySelector('[data-timing="'+name+'"]');el.scrollIntoView({block:"nearest"});const r=el.getBoundingClientRect();return [r.x+15,r.y+r.height/2];},name);
      await p.mouse.click(...r);await p.keyboard.press("Control+A");await p.keyboard.type(String(value));await p.keyboard.press("Tab");
    };
    await runPanel();await openTiming();
    const read=()=>p.evaluate(()=>Object.fromEntries([...fixturePilot.querySelectorAll("[data-timing]")].map(x=>[x.dataset.timing,x.valueAsNumber])));
    assert.deepEqual(await read(),t.defaults());
    await field("idle",4);await field("scroll",0.5);await field("model",7);await field("diagnostic",0);
    assert.deepEqual(await read(),{idle:4,scroll:0.5,model:7,manualContinue:5,diagnostic:0});
    assert.deepEqual(await p.evaluate(()=>JSON.parse(localStorage.prefs)),{
      chromeScrollIdleSecondsV1:4,chromeScrollIntervalSecondsV1:0.5,chromeModelDelaySecondsV1:7,chromeDiagnosticDelaySecondsV1:0
    });
    await field("idle",999);
    assert.equal((await read()).idle,4,"out of range is rejected");
    await p.evaluate(()=>externalTiming("chromeScrollIdleSecondsV1","unsafe"));
    assert.equal((await read()).idle,10,"invalid external storage falls back");
    await p.reload();await p.bringToFront();await runPanel();await openTiming();
    assert.deepEqual(await read(),{idle:4,scroll:0.5,model:7,manualContinue:5,diagnostic:0},"persisted after reload");
    await click("Диагностика");
    let diag=await p.evaluate(()=>fixturePilot.querySelector(".diagnostic").textContent);
    assert.match(diag,/простой=4; прокрутка=0.5; автовыбор=7; ручной ввод=5; диагностика=0/);
    assert.doesNotMatch(diag,/повторная диагностика/);
    await p.evaluate(()=>externalTiming("chromeDiagnosticDelaySecondsV1",1));
    assert.match(await p.evaluate(()=>fixturePilot.querySelector(".diagnostic").textContent),/Через 1 сек/);
    await p.waitForFunction(()=>!fixturePilot.querySelector(".diagnostic").textContent.includes("Через 1 сек"));
    await click("Настройки"); // details is still expanded
    await click("Сбросить интервалы");
    assert.deepEqual(await read(),t.defaults());
    assert.equal(await p.evaluate(()=>document.querySelector("textarea").value),"");
    console.log("PASS: timing validation, live idle/interval changes, delayed model with navigation guard, trusted controls, persistent values, external changes, diagnostic off/refresh/reset, no sends");
  }finally{await browser.close();}
})().catch(err=>{console.error(err);process.exitCode=1;});
