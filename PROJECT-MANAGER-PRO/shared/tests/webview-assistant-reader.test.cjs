/* Offline Android WebView reader compatibility fixtures; no real chat or network. */
const assert=require("node:assert/strict");
const path=require("node:path");
const {chromium}=require("playwright");
const url="https://chatgpt.com/c/offline-fixture";
const button=n=>'<button aria-label="'+n+'"><svg width="16" height="16"></svg></button>';
const rating=button("Оценить ответ");
const copyVoice=button("Скопировать ответ")+button("Озвучить ответ");
const row=(q,a,bar=rating)=>'<div><div><div><div><p>'+q+'</p><button aria-label="UNKNOWN_PROMPT_CONTROL"></button></div><div><p>'+a+'</p></div></div><div><div>'+bar+'</div></div></div></div>';
const two=bar=>row("MODEL_NEXT: STOP","Old reply",bar)+row("MODEL_NEXT: INSTANT","MODEL_NEXT: HIGH",bar);
const html='<html><head><meta charset="utf-8"></head><body><main><div id="transcript">'+two(rating)+'</div><div id="composer"><textarea id="prompt-textarea"></textarea></div></main></body></html>';
const files=["recommendation.js","response-watcher.js","model-picker.js","webview-model-next.js"];
(async()=>{
 const options={args:["--no-sandbox"]};
 if(process.env.CHROMIUM_PATH)options.executablePath=process.env.CHROMIUM_PATH;
 const browser=await chromium.launch(options);
 let checked=0;
 try{
  for(const width of [360,480,900])for(const zoom of [1,1.25]){
   const page=await browser.newPage({viewport:{width,height:800}});
   try{
    await page.route("**/*",route=>route.request().url()===url?route.fulfill({contentType:"text/html; charset=utf-8",body:html}):route.abort());
    await page.goto(url);await page.bringToFront();
    await page.evaluate(z=>{document.body.style.zoom=String(z);window.clicks=0;document.addEventListener("click",()=>window.clicks++,true);},zoom);
    for(const f of files)await page.addScriptTag({path:path.resolve(__dirname,"..",f)});
    const set=markup=>page.evaluate(markup=>{transcript.innerHTML=markup;},markup);
    const read=()=>page.evaluate(()=>{const s=PMProResponseWatcher.latestSnapshot();return {state:s.state,source:s.source,target:s.target??null,reason:s.reason,summary:PMProResponseWatcher.summary(),clicks};});
    const good=async()=>{const r=await read();assert.equal(r.state,"completed",JSON.stringify(r));assert.equal(r.source,"assistant-only");assert.equal(r.target,"HIGH");assert.match(r.summary,/source=assistant-only/);assert.equal(r.clicks,0);checked++;};
    const reject=async()=>{const r=await read();assert.equal(r.target,null,JSON.stringify(r));assert.equal(r.clicks,0);checked++;};
    await good();
    await set(two(copyVoice));await good();
    await page.evaluate(()=>{transcript.insertAdjacentHTML("beforebegin","<header>ChatGPT</header>");transcript.insertAdjacentHTML("afterend","<footer>ChatGPT can make mistakes. Check important info.</footer>");});await good();
    await page.evaluate(()=>document.querySelector("footer").textContent="PRIVATE_SAMPLE 778899");await reject();
    assert.doesNotMatch((await read()).summary,/PRIVATE_SAMPLE|778899/);
    await page.evaluate(()=>{document.querySelector("header").remove();document.querySelector("footer").remove();});
    await set(two(rating));await page.evaluate(()=>transcript.insertAdjacentHTML("beforeend","<div>Streaming or unrecognized user tail MODEL_NEXT: STOP</div>"));await reject();
    await set(two(button("Copy response")));await reject();
    await set(two(rating));await page.evaluate(()=>transcript.lastElementChild.querySelector('button[aria-label="Оценить ответ"]').style.visibility="hidden");await reject();
    await set(two(rating));await page.evaluate(()=>[...transcript.lastElementChild.querySelectorAll("p")].at(-1).outerHTML="<blockquote>MODEL_NEXT: HIGH</blockquote>");await reject();
    await set(two(rating));await page.evaluate(()=>[...transcript.lastElementChild.querySelectorAll("p")].at(-1).textContent="No directive");await reject();
    await set(two(rating));
    assert.equal(await page.evaluate(()=>PMProWebViewNext.manual(PMProResponseWatcher,PMProModelPicker,()=>true,false)),"next-high");checked++;
    // Use real picker readiness against the offline composer, not a mock Stop.
    await page.evaluate(()=>{composer.insertAdjacentHTML("beforeend",'<button id="s" aria-label="Stop generating">Stop</button>');});
    assert.deepEqual(await page.evaluate(()=>PMProModelPicker.modelReadiness()),{ready:false,generating:true});
    await reject();
    assert.equal(await page.evaluate(()=>PMProWebViewNext.manual(PMProResponseWatcher,PMProModelPicker,()=>true,false)),"next-generating");
    await page.evaluate(()=>{s.remove();document.querySelector("main").insertAdjacentHTML("beforeend",'<button id="stray" aria-label="Stop generating">Stop</button>');});
    assert.equal(await page.evaluate(()=>PMProModelPicker.modelReadiness().generating),false);await reject();
    await page.evaluate(()=>stray.remove());
    // Offline gate exercises the single-use path without clicking any page element.
    await page.evaluate(()=>{window.clock=0;window.choices=[];const actual=PMProModelPicker;
     window.session=PMProWebViewNext.createSession(PMProResponseWatcher,{modelReadiness:actual.modelReadiness,choose:async(level,guard)=>{if(!guard())throw Error("guard");choices.push(level);return "Подтверждено: "+level;}},()=>true,true,()=>clock);});
    const step=()=>page.evaluate(()=>session.step());
    assert.equal(await step(),"next-baseline");
    await page.evaluate(()=>{composer.insertAdjacentHTML("beforeend",'<button id="s" aria-label="Stop generating">Stop</button>');transcript.insertAdjacentHTML("beforeend",'<div id="pending">Streaming</div>');});
    assert.equal(await step(),"next-generating");
    await page.evaluate(markup=>{s.remove();pending.remove();transcript.insertAdjacentHTML("beforeend",markup);},row("MODEL_NEXT: STOP","MODEL_NEXT: MEDIUM"));
    assert.equal(await step(),"next-stabilizing");
    await page.evaluate(()=>clock=1099);assert.equal(await step(),"next-stabilizing");
    await page.evaluate(()=>clock=1100);assert.equal(await step(),"Подтверждено: medium");
    await step();
    assert.deepEqual(await page.evaluate(()=>choices),["medium"]);
    await page.evaluate(markup=>transcript.insertAdjacentHTML("beforeend",markup),row("Prompt","MODEL_NEXT: HIGH"));
    assert.equal(await step(),"next-no-new-request");
    await page.evaluate(()=>clock+=2000);await step();
    assert.deepEqual(await page.evaluate(()=>choices),["medium"]);
    // A canceled generation can leave the old confirmed reply visible.
    // Its Stop witness must not be reused by an unrelated appended row.
    await page.evaluate(()=>composer.insertAdjacentHTML("beforeend",'<button id="s" aria-label="Stop generating">Stop</button>'));
    assert.equal(await step(),"next-generating");
    await page.evaluate(()=>s.remove());
    assert.equal(await step(),"next-baseline");
    await page.evaluate(markup=>transcript.insertAdjacentHTML("beforeend",markup),row("Prompt","MODEL_NEXT: INSTANT"));
    assert.equal(await step(),"next-no-new-request");
    await page.evaluate(()=>clock+=2000);await step();
    assert.deepEqual(await page.evaluate(()=>choices),["medium"]);
    // The following genuine observed generation still works.
    await page.evaluate(()=>{composer.insertAdjacentHTML("beforeend",'<button id="s" aria-label="Stop generating">Stop</button>');transcript.insertAdjacentHTML("beforeend",'<div id="pending">Streaming</div>');});
    assert.equal(await step(),"next-generating");
    await page.evaluate(markup=>{s.remove();pending.remove();transcript.insertAdjacentHTML("beforeend",markup);},row("Prompt","MODEL_NEXT: HIGH"));
    assert.equal(await step(),"next-stabilizing");
    await page.evaluate(()=>clock+=1100);assert.equal(await step(),"Подтверждено: high");
    await step();assert.deepEqual(await page.evaluate(()=>choices),["medium","high"]);
    assert.equal(await page.evaluate(()=>clicks),0);checked+=5;
    console.log("PASS",width,"zoom",zoom,"assistant panel, tail, quote, current composer, no replay");
   }finally{await page.close();}
  }
 }finally{await browser.close();}
 console.log("PASS",checked,"offline Android reader assertion groups");
})().catch(err=>{console.error(err);process.exitCode=1;});
