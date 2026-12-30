/* Offline Chromium regression for the WebView's DOM modules. No traffic to ChatGPT. */
const assert=require("node:assert/strict");
const fs=require("node:fs");
const path=require("node:path");
const { chromium }=require("playwright");
const root=path.resolve(__dirname,"..");
const quick=fs.readFileSync(path.join(root,"webview-quick.js"),"utf8");
const scroll=fs.readFileSync(path.join(root,"webview-chat-scroll.js"),"utf8");
const url="https://chatgpt.com/c/offline-fixture";
const pageHTML=(options={})=>`<!doctype html><meta charset=utf-8><style>body{margin:0}main{height:400px} #history{height:240px;overflow:auto}#history div{height:900px}#compose{position:fixed;bottom:15px;left:8px;display:grid;gap:8px} textarea,[contenteditable]{width:250px;height:48px}button{height:38px}</style>
<main><section id=history><div data-message-author-role=assistant>Anonymous fixture history</div></section></main>
<div id=compose>${options.editable?'<div contenteditable="true" id="prompt-textarea"></div>':'<textarea id=prompt-textarea>'+ (options.draft||'')+'</textarea>'}
<button aria-label="6.2 Sol Instant">Instant</button>${options.other?'<textarea id=other></textarea>':''}${options.stop?'<button aria-label="Stop generating">Stop</button>':''}
${options.attachment?'<div data-testid="attachment-file">file</div>':''}${options.noSend?'':'<button id=send data-testid=send-button aria-label="Send message">Send</button>'}${options.ambiguous?'<button aria-label="Send message">Send 2</button>':''}
</div>${options.menu?'<div role=dialog style="height:40px">Dialog</div>':''}
<script>window.sends=0;window.sent="";const e=document.getElementById("prompt-textarea");const b=document.getElementById("send");if(b)b.onclick=()=>{window.sends++;window.sent=e.value??e.innerText;};</script>`;
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||undefined,headless:true,args:["--no-sandbox"]});
 let count=0;
 try{
   const ctx=await browser.newContext({viewport:{width:390,height:800}});
   let html=pageHTML();
   await ctx.route("**/*",route=>route.request().url()===url?route.fulfill({contentType:"text/html",body:html}):route.abort());
   const page=await ctx.newPage();
   const load=async(options={})=>{html=pageHTML(options);await page.goto(url);await page.bringToFront();};
   const click=async(index=0,allow=true)=>page.evaluate(({quick,index,allow})=>new Function("index","allow",`const globalThis=Object.create(null);\n${quick}\nreturn globalThis.PMProNativeQuick.sendNative(index,()=>allow);`)(index,allow),{quick,index,allow});
   const state=()=>page.evaluate(()=>({sends:window.sends,sent:window.sent,draft:document.querySelector("#prompt-textarea").value??document.querySelector("#prompt-textarea").innerText}));
   const jump=()=>page.evaluate(scroll=>new Function(`const globalThis=Object.create(null);\n${scroll}\nreturn globalThis.PMProChatScroll.jumpOnce();`)(),scroll);
   for(const [index,expected] of [[0,"п"],[1,"д"],[2,"с"],[3,"Проверь текущий результат, выполни необходимые проверки и сообщи об ошибках."],[4,"Составь краткий план следующих действий, пока ничего не меняй."],[5,"Передай проект"]]){
     await load();assert.match(await click(index),/передана кнопке/);assert.equal((await state()).sent,expected);assert.equal((await state()).sends,1);count++;
   }
   await load({editable:true});assert.match(await click(),/передана кнопке/);assert.equal((await state()).sent,"п");count++;
   for(const opts of [{draft:"не изменять"},{draft:" "},{other:true},{stop:true},{attachment:true},{menu:true}]){
     await load(opts);await click();const s=await state();assert.equal(s.sends,0);assert.equal(s.draft,opts.draft||"");count++;
   }
   for(const opts of [{noSend:true},{ambiguous:true}]){
     await load(opts);assert.match(await click(),/Отправка не подтверждена/);assert.deepEqual(await state(),{sends:0,sent:"",draft:"п"});count++;
   }
   await load();await click(0,false);assert.equal((await state()).draft,"");assert.equal((await state()).sends,0);count++;
   await load();await click(6);assert.equal((await state()).sends,0);count++;
   await load();await click();await click();assert.equal((await state()).sends,1);count++;
   await load();assert.equal(await jump(),"scroll-ok");assert.ok(await page.locator("#history").evaluate(e=>e.scrollTop>0));assert.equal((await state()).sends,0);count++;
   await load({menu:true});assert.equal(await jump(),"scroll-inactive");assert.equal(await page.locator("#history").evaluate(e=>e.scrollTop),0);count++;
   await load();await page.locator("#history").evaluate(e=>e.removeAttribute("id"));await page.locator("main").evaluate(e=>e.innerHTML='<div style="height:240px;overflow:auto"><div style="height:900px"></div></div><div style="height:240px;overflow:auto"><div style="height:900px"></div></div>');assert.equal(await jump(),"scroll-unrecognized");count++;
   console.log(`PASS: ${count} offline Chromium cases`);
 }finally{await browser.close();}
})().catch(err=>{console.error(err);process.exitCode=1;});
