const assert = require("node:assert/strict");
const path = require("node:path");
const { chromium } = require("playwright");
// Assert panel and diagnostic versions against the actual manifest on every build.
const manifestVersion = require("../manifest.json").version;
assert.match(manifestVersion, /^\d+\.\d+\.\d+$/);
const panelLabel = "AutoClick Pro " + manifestVersion;
const diagnosticVersion = new RegExp("Скопировать диагностику.*Версия: " + manifestVersion.replaceAll(".", "\\."), "s");
const source = path.resolve(__dirname, "../chrome-model-picker.js");
const url = "https://chatgpt.com/c/12345678-1234-1234-1234-123456789abc";
function fixture({draft="",duplicate=false,hidden=false,slider=false,unconfirmed=false,busy=false,navigate=false,modern=false,ambiguousEditor=false}={}) {
  return `<!doctype html><html><head><meta charset="utf-8"></head><body>
  <div id="composer" style="position:fixed;bottom:20px;left:20px">
  ${modern?`<div contenteditable="true" style="min-height:20px;min-width:180px" aria-label="Спросить ChatGPT">${draft}</div>`:`<textarea id="prompt-textarea">${draft}</textarea>`}
  ${ambiguousEditor?'<textarea placeholder="Ask ChatGPT"></textarea>':''}
  <button id="model" aria-controls="model-menu" aria-expanded="false">${modern?"Instant":"6.2 Sol Instant"}</button>
  ${duplicate?'<button>6.2 Sol Instant</button>':''}
  ${busy?'<button data-testid="stop-button">Stop</button>':''}
  <button id="send">Send</button></div>
  <div data-message-author-role="assistant"><button>6.2 Sol Средний</button></div>
  <div id="model-menu" role="menu" hidden style="position:fixed;left:30px;top:80px">
    ${slider?'<div role="slider" aria-valuenow="0" aria-valuemin="0" aria-valuemax="4">6.2 Sol</div>':
    '<button role="menuitemradio" aria-checked="true" id="instant">'+(modern?"Instant":"6.2 Sol Instant")+'</button><button role="menuitemradio" aria-checked="false" id="medium" '+(hidden?'hidden':'')+'>'+(modern?"Средний":"6.2 Sol Средний")+'</button>'}
  </div>
  <script>
  window.clicks={menu:0,option:0,send:0};
  const b=document.querySelector('#model'),m=document.querySelector('#model-menu');
  b.onclick=()=>{clicks.menu++;m.hidden=false;b.setAttribute('aria-expanded','true');${navigate?"history.pushState({},'', '/c/other')":""}};
  document.querySelector('#send').onclick=()=>clicks.send++;
  for(const opt of m.querySelectorAll('button')) opt.onclick=()=>{
    clicks.option++;
    ${unconfirmed?"":"b.textContent=opt.textContent;"} 
    for(const o of m.querySelectorAll('button'))o.setAttribute('aria-checked',String(o===opt));
    m.hidden=true;b.setAttribute('aria-expanded','false');
  };
  </script></body></html>`;
}
(async () => {
  const browser = await chromium.launch({executablePath:process.env.CHROMIUM_PATH||"/usr/bin/chromium", args:["--no-sandbox"]});
  try {
    let count=0;
    async function run(options, expected, menu, option, target="medium", reverse=false) {
      const page=await browser.newPage();
      await page.route("https://chatgpt.com/**", r=>r.fulfill({contentType:"text/html; charset=utf-8",body:fixture(options)}));
      page.on('pageerror',error=>console.error('Offline fixture script error:',error.message));
      await page.goto(url);
      await page.bringToFront();
      await page.addScriptTag({path:source});
      const outcome=await page.evaluate(t=>PMProModelPicker.choose(t), target);
      if(!expected.test(outcome)) {
        console.error("Fixture state",await page.evaluate(()=>({
          clicks,focus:document.hasFocus(),visibility:document.visibilityState,
          menuHidden:document.querySelector('#model-menu').hidden,
          model:document.querySelector('#model').textContent,
          options:[...document.querySelectorAll('#model-menu button')].map(e=>({name:e.innerText,visible:e.getBoundingClientRect().width>0,hidden:e.hidden})),
          inspect:PMProModelPicker.inspect(),diagnose:PMProModelPicker.diagnose()
        })));
      }
      assert.match(outcome,expected);
      assert.deepEqual(await page.evaluate(()=>clicks), {menu,option,send:0});
      if(reverse) {
        assert.match(await page.evaluate(()=>PMProModelPicker.choose("instant")),/Подтверждено: instant/);
        assert.deepEqual(await page.evaluate(()=>clicks),{menu:2,option:2,send:0});
      }
      await page.close();
      count++;
    }
    await run({},/Подтверждено: medium/,1,1,"medium",true);
    await run({},/Уже выбрана/,0,0,"instant");
    const rejectedGuard=await browser.newPage();
    await rejectedGuard.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:fixture()}));
    await rejectedGuard.goto(url);await rejectedGuard.bringToFront();await rejectedGuard.addScriptTag({path:source});
    assert.match(await rejectedGuard.evaluate(()=>PMProModelPicker.choose("medium",()=>false)),/response-context-changed/);
    assert.deepEqual(await rejectedGuard.evaluate(()=>clicks),{menu:0,option:0,send:0});
    // Observe square -> arrow or voice, without clicking any composer control.
    const completion=()=>rejectedGuard.evaluate(()=>{const r=PMProModelPicker.modelReadiness();return {generating:r.generating,idleControl:r.idleControl,uniqueEditor:r.composerNode===document.querySelector("#prompt-textarea")};});
    assert.deepEqual(await completion(),{generating:false,idleControl:"send",uniqueEditor:true});
    await rejectedGuard.evaluate(()=>{document.querySelector("#send").hidden=true;document.querySelector("#composer").insertAdjacentHTML("beforeend",'<button id="completionStop" data-testid="stop-button" aria-label="Stop generating">Stop</button>');});
    assert.deepEqual(await completion(),{generating:true,idleControl:null,uniqueEditor:true});
    await rejectedGuard.evaluate(()=>{completionStop.remove();});
    assert.deepEqual(await completion(),{generating:false,idleControl:null,uniqueEditor:true});
    await rejectedGuard.evaluate(()=>{document.querySelector("#composer").insertAdjacentHTML("beforeend",'<button id="completionVoice" aria-label="Start voice mode">Voice</button>');});
    assert.deepEqual(await completion(),{generating:false,idleControl:"voice",uniqueEditor:true});
    assert.deepEqual(await rejectedGuard.evaluate(()=>clicks),{menu:0,option:0,send:0});
    console.log("PASS: verified composer Stop to Send/Voice witness without clicks");
    await rejectedGuard.close();
    await run({draft:"do not touch"},/Редактор содержит текст/,0,0);
    await run({busy:true},/Ответ генерируется/,0,0);
    await run({duplicate:true},/не распознана/,0,0);
    await run({hidden:true},/не подтверждены/,1,0);
    await run({slider:true},/не подтверждены|калибровка/,1,0);
    await run({unconfirmed:true},/Результат не подтверждён/,1,1);
    await run({navigate:true},/не подтверждены/,1,0);
    await run({modern:true},/Подтверждено: medium/,1,1,"medium",true);
    await run({modern:true,draft:"do not touch"},/Редактор содержит текст/,0,0);
    await run({modern:true,ambiguousEditor:true},/Редактор не распознан/,0,0);
    // Test the pilot panel with a real browser gesture. Intercept its closed
    // root ONLY in the offline test fixture; production remains closed.
    const panelPage=await browser.newPage();
    await panelPage.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:fixture()}));
    await panelPage.goto(url);await panelPage.bringToFront();
    await panelPage.evaluate(()=>{
      const original=Element.prototype.attachShadow;
      Element.prototype.attachShadow=function(options){
        const shadow=original.call(this,options);
        if(this.id==="pmp-chrome-model-pilot")window.fixturePilot=shadow;
        return shadow;
      };
      window.fixtureKeyEvents=0;
      document.addEventListener("keydown",()=>window.fixtureKeyEvents++);
    });
    await panelPage.addScriptTag({path:source});
    await panelPage.addScriptTag({path:path.resolve(__dirname,"../recommendation.js")});
    await panelPage.addScriptTag({path:path.resolve(__dirname,"../response-watcher.js")});
    await panelPage.addScriptTag({path:path.resolve(__dirname,"../chat-scroll.js")});
    await panelPage.addScriptTag({path:path.resolve(__dirname,"../panel.js")});
    async function panelClick(label){
      const pos=await panelPage.evaluate(text=>{
        const b=[...fixturePilot.querySelectorAll("button")].find(x=>x.textContent===text);
        if(!b)throw Error("Fixture panel button missing: "+text);
        const r=b.getBoundingClientRect();return {x:r.left+r.width/2,y:r.top+r.height/2};
      },label);
      await panelPage.mouse.click(pos.x,pos.y);
    }
    await panelClick(panelLabel);
    assert.ok(await panelPage.evaluate(()=>fixturePilot.querySelector("section").getBoundingClientRect().height<=340));
    assert.equal(await panelPage.evaluate(()=>fixturePilot.querySelector(".sub").hidden),true);
    await panelClick("Настройки");
    assert.equal(await panelPage.evaluate(()=>fixturePilot.querySelector(".sub").hidden),false);
    assert.ok(await panelPage.evaluate(()=>[...fixturePilot.querySelectorAll("button")].some(b=>b.textContent==="Обновить")));
    await panelPage.evaluate(()=>[...fixturePilot.querySelectorAll("button")].find(x=>x.textContent==="Средний").click());
    assert.deepEqual(await panelPage.evaluate(()=>clicks),{menu:0,option:0,send:0});
    const inputPos=await panelPage.evaluate(()=>{const r=fixturePilot.querySelector("textarea").getBoundingClientRect();return {x:r.left+8,y:r.top+8};});
    await panelPage.mouse.click(inputPos.x,inputPos.y);
    await panelPage.keyboard.type("MODEL_NEXT: MEDIUM");
    assert.equal(await panelPage.evaluate(()=>fixturePilot.querySelector("textarea").value),"MODEL_NEXT: MEDIUM");
    assert.equal(await panelPage.evaluate(()=>document.querySelector("#prompt-textarea").value),"");
    assert.equal(await panelPage.evaluate(()=>fixtureKeyEvents),0);
    await panelPage.evaluate(()=>document.querySelector("#medium").addEventListener("click",()=>document.getElementById("pmp-chrome-model-pilot").remove(),{once:true}));
    await panelClick("Средний");
    await panelPage.waitForFunction(()=>fixturePilot.querySelector("output").textContent==="Подтверждено: medium");
    assert.deepEqual(await panelPage.evaluate(()=>clicks),{menu:1,option:1,send:0});
    assert.equal(await panelPage.evaluate(()=>document.getElementById("pmp-chrome-model-pilot")?.isConnected&&!fixturePilot.querySelector("section").hidden),true);
    await panelClick("Instant");
    await panelPage.waitForFunction(()=>fixturePilot.querySelector("output").textContent==="Подтверждено: instant");
    assert.deepEqual(await panelPage.evaluate(()=>clicks),{menu:2,option:2,send:0});
    await panelClick("Настройки");
    await panelClick("Диагностика");
    assert.equal(await panelPage.evaluate(()=>fixturePilot.querySelector(".diagnostic").hidden),false);
    assert.match(await panelPage.evaluate(()=>fixturePilot.querySelector(".diagnostic").textContent),diagnosticVersion);
    await panelClick("Диагностика");
    assert.ok(await panelPage.evaluate(()=>fixturePilot.querySelector("section").getBoundingClientRect().height<=340));
    // Manual apply must leave previously enabled auto on, including an unconfirmed DOM read.
    await panelPage.evaluate(()=>fixturePilot.querySelector("textarea").value="");
    assert.ok(await panelPage.evaluate(()=>[...fixturePilot.querySelectorAll("button")].some(b=>b.textContent==="Автовыбор: вкл")));
    await panelClick("Применить MODEL_NEXT");
    await panelPage.waitForFunction(()=>fixturePilot.querySelector("output").textContent.includes("Завершение не подтверждено"));
    assert.ok(await panelPage.evaluate(()=>[...fixturePilot.querySelectorAll("button")].some(b=>b.textContent==="Автовыбор: вкл")));
    await panelClick("Настройки");
    await panelPage.evaluate(()=>fixturePilot.querySelector("textarea").value="MODEL_NEXT: MEDIUM");
    await panelClick("Применить MODEL_NEXT");
    await panelPage.waitForFunction(()=>fixturePilot.querySelector("output").textContent==="Подтверждено: medium");
    assert.ok(await panelPage.evaluate(()=>[...fixturePilot.querySelectorAll("button")].some(b=>b.textContent==="Автовыбор: вкл")));
    assert.equal(await panelPage.evaluate(()=>clicks.send),0);
    // Actual panel -> watcher -> picker. No manual paste and no send.
    await panelPage.evaluate(()=>{
      document.querySelector("[data-message-author-role]").remove();
      document.body.insertAdjacentHTML("beforeend",'<main><article data-turn="user" data-turn-id="base-u">Old</article><article data-turn="assistant" data-turn-id="base-a">OK<button data-testid="copy-turn-action-button">Copy</button></article></main>');
    });
    await panelPage.waitForTimeout(800);
    await panelPage.evaluate(()=>document.querySelector("main").insertAdjacentHTML("beforeend",'<article data-turn="user" data-turn-id="next-u">New</article><article data-turn="assistant" data-turn-id="next-a"><p>MODEL_NEXT: INSTANT</p><button data-testid="copy-turn-action-button">Copy</button></article>'));
    await panelPage.waitForFunction(()=>clicks.option===4,null,{timeout:6000});
    await panelPage.waitForTimeout(1300);
    assert.deepEqual(await panelPage.evaluate(()=>clicks),{menu:4,option:4,send:0});
    // Replace semantic turns with a role-free transcript. Rebase the existing
    // watcher, then confirm a new request changes only the model.
    await panelPage.evaluate(()=>{
      window.roleFreeUser=t=>'<div class="request"><p>'+t+'</p><div><button aria-label="Edit message"></button><button aria-label="Copy"></button></div></div>';
      window.roleFreeAssistant=t=>'<div class="reply"><p>'+t+'</p><div><button title="Copy"></button><button title="Good response"></button><button title="Bad response"></button></div></div>';
      document.querySelector("main").innerHTML='<div id="role-free">'+roleFreeUser("Old user")+roleFreeAssistant("Old answer")+'</div>';
    });
    await panelPage.waitForTimeout(1800);
    assert.deepEqual(await panelPage.evaluate(()=>clicks),{menu:4,option:4,send:0});
    await panelPage.evaluate(()=>document.querySelector("#role-free").insertAdjacentHTML("beforeend",roleFreeUser("New user")));
    await panelPage.waitForTimeout(850);
    await panelPage.evaluate(()=>document.querySelector("#role-free").insertAdjacentHTML("beforeend",roleFreeAssistant("MODEL_NEXT: MEDIUM")));
    await panelPage.waitForFunction(()=>clicks.option===5,null,{timeout:6500});
    assert.deepEqual(await panelPage.evaluate(()=>clicks),{menu:5,option:5,send:0});
    await panelPage.waitForTimeout(1300);
    assert.equal(await panelPage.evaluate(()=>clicks.option),5);
    // Physical 0.2.6 report: Copy=3, Edit=3, no recognized feedback.
    // User rows contain only generic Edit, assistant rows contain a named
    // Copy + Read aloud + Share group. No guessed anonymous action.
    await panelPage.evaluate(()=>{
      window.ruUser=t=>'<div class="prompt-row"><p>'+t+'</p><div><button aria-label="Редактировать"></button></div></div>';
      window.ruReply=t=>'<div class="answer-row"><p>'+t+'</p><div><button aria-label="Копировать"></button><button aria-label="Читать вслух"></button><button aria-label="Поделиться"></button><button aria-label="Другие действия"></button></div></div>';
      document.querySelector("main").innerHTML='<div id="physical-shape">'+ruUser("One")+ruReply("First")+ruUser("Two")+ruReply("Second")+ruUser("Three")+ruReply("MODEL_NEXT: MEDIUM")+'</div>';
    });
    await panelPage.waitForTimeout(1700);
    assert.match(await panelPage.evaluate(()=>PMProResponseWatcher.diagnose()),/copy=3; edit=3; up=0; down=0; voice=3; share=3/);
    assert.equal(await panelPage.evaluate(()=>PMProResponseWatcher.snapshot().target),"MEDIUM");
    assert.equal(await panelPage.evaluate(()=>clicks.option),5);
    await panelPage.evaluate(()=>document.querySelector("#physical-shape").insertAdjacentHTML("beforeend",ruUser("Next")));
    await panelPage.waitForTimeout(850);
    await panelPage.evaluate(()=>document.querySelector("#physical-shape").insertAdjacentHTML("beforeend",ruReply("MODEL_NEXT: INSTANT")));
    await panelPage.waitForFunction(()=>clicks.option===6,null,{timeout:6500});
    assert.deepEqual(await panelPage.evaluate(()=>clicks),{menu:6,option:6,send:0});
    // A same-ID extension reload retains explicit preference and position, not conversation or an in-flight action.
    await panelPage.addInitScript(()=>{
      window.chrome=window.chrome||{};
      window.chrome.storage={local:{
        get:async key=>({[key]:JSON.parse(localStorage.getItem(key)||"null")}),
        set:async data=>{for(const [key,value] of Object.entries(data))localStorage.setItem(key,JSON.stringify(value));}
      }};
      const attach=Element.prototype.attachShadow;
      Element.prototype.attachShadow=function(options){
        const root=attach.call(this,options);
        if(this.id==="pmp-chrome-model-pilot")window.fixturePilot=root;
        return root;
      };
    });
    await panelPage.evaluate(()=>localStorage.setItem("compactPanelPositionV1",JSON.stringify({x:120,y:90})));
    async function reloadPanel(){
      await panelPage.reload();await panelPage.bringToFront();
      for(const f of require("../manifest.json").content_scripts[0].js)
        await panelPage.addScriptTag({path:f==="model-picker.js"?source:path.resolve(__dirname,"..",f)});
      await panelPage.waitForFunction(()=>document.getElementById("pmp-chrome-model-pilot").style.left!=="");
    }
    await reloadPanel();
    await panelClick(panelLabel);
    assert.equal(await panelPage.evaluate(()=>[...fixturePilot.querySelectorAll("button")].find(b=>b.textContent==="Автовыбор: вкл")?.getAttribute("aria-pressed")),"true");
    assert.equal(await panelPage.evaluate(()=>[...fixturePilot.querySelectorAll("button")].find(b=>/^Автопрокрутка: (вкл|пауза)$/.test(b.textContent))?.getAttribute("aria-pressed")),"true");
    await panelClick("Автовыбор: вкл");await panelClick(await panelPage.evaluate(()=>[...fixturePilot.querySelectorAll("button")].find(b=>/^Автопрокрутка: (вкл|пауза)$/.test(b.textContent)).textContent));
    await panelPage.waitForFunction(()=>localStorage.chromeAutoSelectEnabledV1==="false"&&localStorage.chromeAutoScrollEnabledV1==="false");
    await panelClick(panelLabel);
    const handle=await panelPage.evaluate(()=>{
      const host=document.getElementById("pmp-chrome-model-pilot");
      const box=fixturePilot.querySelector(".handle").getBoundingClientRect();
      return [host.style.left,host.style.top,box.x+8,box.y+8];
    });
    assert.deepEqual(handle.slice(0,2),["120px","90px"]);
    await panelPage.mouse.move(handle[2],handle[3]);await panelPage.mouse.down();
    await panelPage.mouse.move(handle[2]+60,handle[3]+40);await panelPage.mouse.up();
    await panelPage.waitForFunction(()=>JSON.parse(localStorage.compactPanelPositionV1).x===180);
    await reloadPanel();
    assert.deepEqual(await panelPage.evaluate(()=>{
      const host=document.getElementById("pmp-chrome-model-pilot");
      return [host.style.left,host.style.top,fixturePilot.querySelector("textarea").value,
        fixturePilot.querySelector("section").hidden,clicks.send,Object.keys(localStorage).sort(),
        [...fixturePilot.querySelectorAll("button")].filter(b=>/Автовыбор: выкл|Автопрокрутка: выкл/.test(b.textContent)).length];
    }),["180px","130px","",true,0,["chromeAutoScrollEnabledV1","chromeAutoSelectEnabledV1","compactPanelPositionV1"],2]);
    await panelClick(panelLabel);await panelClick("Автовыбор: выкл");await panelClick("Автопрокрутка: выкл");
    await panelPage.waitForFunction(()=>localStorage.chromeAutoSelectEnabledV1==="true"&&localStorage.chromeAutoScrollEnabledV1==="true");
    await panelClick(panelLabel);
    await reloadPanel();
    assert.equal(await panelPage.evaluate(()=>[...fixturePilot.querySelectorAll("button")].filter(b=>/Автовыбор: вкл|Автопрокрутка: (вкл|пауза)/.test(b.textContent)).length),2);
    await panelPage.evaluate(()=>history.pushState({},"","/c/other"));
    await panelPage.waitForTimeout(800);
    assert.equal(await panelPage.evaluate(()=>[...fixturePilot.querySelectorAll("button")].filter(b=>/Автовыбор: вкл|Автопрокрутка: (вкл|пауза)/.test(b.textContent)).length),2);
    console.log("PASS: persistent opt-in/opt-out, position, reload and navigation, empty input and no send");
    await panelPage.close();
    // Isolated quick-command fixture: only a trusted panel click may send;
    // no old reply, arbitrary payload, double click, draft, busy or duplicate button.
    for(const layout of ["legacy","modern","unnamed"]){
      const modern=layout!=="legacy";
      const q=await browser.newPage();
      await q.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:fixture({modern})}));
      await q.goto(url);await q.bringToFront();
      if(layout==="unnamed")await q.evaluate(()=>document.querySelector("[contenteditable=true]").removeAttribute("aria-label"));
      await q.evaluate(()=>{
        const attach=Element.prototype.attachShadow;
        Element.prototype.attachShadow=function(options){const z=attach.call(this,options);if(this.id==="pmp-chrome-model-pilot")window.fixturePilot=z;return z;};
        window.delivered=[];
        document.querySelector("#send").setAttribute("aria-label","Отправить сообщение");
        document.querySelector("#send").onclick=()=>{const e=document.querySelector("#prompt-textarea,[contenteditable=true]");delivered.push(e.value??e.innerText);if(e.tagName==="TEXTAREA")e.value="";else e.textContent="";};
      });
      for(const f of require("../manifest.json").content_scripts[0].js)
        await q.addScriptTag({path:f==="model-picker.js"?source:path.resolve(__dirname,"..",f)});
      if(layout==="unnamed")assert.match(await q.evaluate(()=>PMProModelPicker.diagnose()),/ID=0; метка=0; кандидаты=1; редактор-причина=unique-editor-with-model-control/);
      const press=async(label,trusted=true)=>{
        const xy=await q.evaluate(([label,trusted])=>{const b=[...fixturePilot.querySelectorAll("button")].find(x=>x.textContent===label);if(!trusted){b.click();return null;}const r=b.getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2];},[label,trusted]);
        if(xy)await q.mouse.click(...xy);
      };
      await press(panelLabel);
      await press("П · Продолжай",false);
      await q.waitForTimeout(150);
      assert.deepEqual(await q.evaluate(()=>delivered),[]);
      await press("П · Продолжай");
      await q.waitForFunction(()=>delivered.length===1);
      await press("П · Продолжай");await q.waitForTimeout(150);assert.equal(await q.evaluate(()=>delivered.length),1);
      await q.waitForTimeout(1200);
      await press("Д · Действуй");await q.waitForFunction(()=>delivered.length===2);await q.waitForTimeout(1250);
      await press("С · Статус");await q.waitForFunction(()=>delivered.length===3);await q.waitForTimeout(1250);
      assert.deepEqual(await q.evaluate(()=>delivered),["п","д","с"]);
      await q.evaluate(()=>{const e=document.querySelector("#prompt-textarea,[contenteditable=true]");if(e.tagName==="TEXTAREA")e.value="draft";else e.textContent="draft";});
      await press("Проверка");
      await q.waitForTimeout(150);
      assert.deepEqual(await q.evaluate(()=>{const e=document.querySelector("#prompt-textarea,[contenteditable=true]");return [delivered.length,e.value??e.innerText];}),[3,"draft"]);
      await q.evaluate(()=>{const e=document.querySelector("#prompt-textarea,[contenteditable=true]");if(e.tagName==="TEXTAREA")e.value="";else e.textContent="";document.querySelector("#composer").insertAdjacentHTML("beforeend",'<button data-testid="stop-button">Stop</button>');});
      await press("С · Статус");await q.waitForTimeout(150);assert.equal(await q.evaluate(()=>delivered.length),3);
      await q.evaluate(()=>{document.querySelector("[data-testid=stop-button]").remove();document.querySelector("#composer").insertAdjacentHTML("beforeend",'<button aria-label="Send message">Send</button>');});
      await press("П · Продолжай");await q.waitForTimeout(1850);
      assert.equal(await q.evaluate(()=>delivered.length),3);
      assert.equal(await q.evaluate(()=>{const e=document.querySelector("#prompt-textarea,[contenteditable=true]");return e.value??e.innerText;}),"п");
      assert.match(await q.evaluate(()=>fixturePilot.querySelector("output").textContent),/Отправка не подтверждена/);
      // Deep wrapper in modern composer: preserve explicit editor identity;
      // no ambiguous controls or transcript searches.
      await q.evaluate(()=>{
        const e=document.querySelector("#prompt-textarea,[contenteditable=true]");
        if(e.tagName==="TEXTAREA")e.value="";else e.textContent="";
        document.querySelector("#composer button[aria-label='Send message']").remove();
        for(let i=0;i<8;i++){const wrapper=document.createElement("div");e.replaceWith(wrapper);wrapper.append(e);}
      });
      await press("П · Продолжай");await q.waitForFunction(()=>delivered.length===4);
      assert.equal(await q.evaluate(()=>delivered.at(-1)),"п");
      await q.evaluate(()=>document.getElementById("pmp-chrome-model-pilot").remove());
      await q.waitForFunction(()=>document.getElementById("pmp-chrome-model-pilot")?.isConnected);
      assert.equal(await q.evaluate(()=>delivered.length),4);
      await q.close();
    }
    console.log("PASS: trusted quick commands, exact Cyrillic in both editors, draft/busy/ambiguous send refusal, no retry");
    // Independent auto-continue is explicitly armed by a trusted click,
    // with no model opener, reply reader or MODEL_NEXT. Only fixed literal.
    {
      const q=await browser.newPage();
      await q.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:fixture({})}));
      await q.goto(url);await q.bringToFront();
      await q.addScriptTag({path:source});
      await q.evaluate(()=>{
        document.querySelector("#model").remove();
        window.delivered=[];window.continueStatus="";
        const send=document.querySelector("#send");send.setAttribute("aria-label","Отправить сообщение");
        send.onclick=()=>{const e=document.querySelector("#prompt-textarea");delivered.push(e.value);e.value="";};
        document.body.insertAdjacentHTML("afterbegin",'<button id="activateContinue">Enable</button>');
        activateContinue.addEventListener("click",event=>{if(window.continueMode?.active())continueMode.stop();else window.continueMode=PMProModelPicker.beginAutoContinue(event,(m,on)=>{continueStatus=m;window.continueOn=on;});});
        window.startStop=()=>document.querySelector("#composer").insertAdjacentHTML("beforeend",'<button data-testid="stop-button">Stop</button>');
        window.finishStop=()=>document.querySelector("[data-testid=stop-button]").remove();
      });
      await q.evaluate(()=>activateContinue.click());
      assert.equal(await q.evaluate(()=>continueMode),null,"untrusted activation refused");
      await q.locator("#activateContinue").click();
      await q.waitForTimeout(2300);
      assert.deepEqual(await q.evaluate(()=>delivered),[],"no cold-start send");
      await q.evaluate(()=>startStop());await q.waitForTimeout(600);
      await q.evaluate(()=>finishStop());await q.waitForTimeout(1200);
      assert.deepEqual(await q.evaluate(()=>delivered),[],"2s settle guard");
      await q.waitForFunction(()=>delivered.length===1,{},{timeout:6500});
      assert.deepEqual(await q.evaluate(()=>delivered),["продолжай"]);
      await q.waitForTimeout(2400);assert.equal(await q.evaluate(()=>delivered.length),1,"no retry while no new generation");
      await q.evaluate(()=>startStop());await q.waitForTimeout(600);
      await q.evaluate(()=>finishStop());
      await q.waitForFunction(()=>delivered.length===2,{},{timeout:6500});
      await q.evaluate(()=>startStop());await q.waitForTimeout(600);
      await q.locator("[data-testid=stop-button]").click();await q.evaluate(()=>finishStop());await q.waitForTimeout(2400);
      assert.equal(await q.evaluate(()=>delivered.length),2,"manual stop cancels session");
      assert.equal(await q.evaluate(()=>continueMode.active()),false);
      await q.locator("#activateContinue").click();
      await q.evaluate(()=>startStop());await q.waitForTimeout(600);
      await q.evaluate(()=>{document.querySelector("#prompt-textarea").value="draft";finishStop();});await q.waitForTimeout(2400);
      assert.deepEqual(await q.evaluate(()=>[delivered.length,document.querySelector("#prompt-textarea").value,continueMode.active()]),[2,"draft",false],"draft preserved");
      // A late send button: no reinsertion and no click until the original
      // staged text and button have been revalidated after the 3s delay.
      await q.evaluate(()=>{
        const e=document.querySelector("#prompt-textarea");e.value="";
        const send=document.querySelector("#send");send.hidden=true;
        document.querySelector("#composer").insertAdjacentHTML("beforeend",'<button id="lateVoice" aria-label="Start voice mode">Voice</button>');
        window.insertions=0;
        e.addEventListener("input",()=>{insertions++;setTimeout(()=>{lateVoice.hidden=true;send.hidden=false;},2300);},{once:true});
      });
      await q.locator("#activateContinue").click();
      await q.evaluate(()=>startStop());await q.waitForTimeout(600);
      await q.evaluate(()=>finishStop());
      await q.waitForFunction(()=>continueStatus.includes("проверка кнопки через 3 с"),{},{timeout:6500});
      assert.deepEqual(await q.evaluate(()=>[delivered.length,insertions]),[2,1]);
      await q.waitForFunction(()=>delivered.length===3,{},{timeout:8500});
      assert.deepEqual(await q.evaluate(()=>[delivered.at(-1),insertions]),["продолжай",1]);
      await q.waitForTimeout(3500);
      assert.equal(await q.evaluate(()=>delivered.length),3,"never repeat an attempted click");
      await q.locator("#activateContinue").click(); // stop existing session
      await q.locator("#activateContinue").click();
      await q.evaluate(()=>startStop());await q.waitForTimeout(600);
      await q.evaluate(()=>{document.querySelector("#model-menu").hidden=false;finishStop();});
      await q.waitForTimeout(700);
      assert.equal(await q.evaluate(()=>continueMode.active()),true,"temporary menu pauses session");
      await q.evaluate(()=>document.querySelector("#model-menu").hidden=true);
      await q.waitForTimeout(2400);
      assert.equal(await q.evaluate(()=>delivered.length),3,"no stale completion after pause");
      await q.evaluate(()=>startStop());await q.waitForTimeout(600);await q.evaluate(()=>finishStop());
      await q.waitForFunction(()=>delivered.length===4,{},{timeout:6500});
      // Exhaust all four pre-click rechecks, preserving the original draft.
      await q.evaluate(()=>{
        const send=document.querySelector("#send");send.hidden=true;lateVoice.hidden=false;
        window.recheckSeen=[];
        const original=window.continueMode;original.stop();
        activateContinue.replaceWith(activateContinue.cloneNode(true));
        document.querySelector("#activateContinue").addEventListener("click",event=>window.continueMode=PMProModelPicker.beginAutoContinue(event,(m,on)=>{
          continueStatus=m;window.continueOn=on;const n=m.match(/\(([1-4])\/4;/);if(n)recheckSeen.push(Number(n[1]));
        }));
      });
      await q.locator("#activateContinue").click();await q.evaluate(()=>startStop());await q.waitForTimeout(600);await q.evaluate(()=>finishStop());
      await q.waitForFunction(()=>!continueMode.active(),{},{timeout:22000});
      assert.deepEqual(await q.evaluate(()=>[recheckSeen,delivered.length,document.querySelector("#prompt-textarea").value]),[[1,2,3,4],4,"продолжай"]);
      assert.match(await q.evaluate(()=>PMProModelPicker.diagnose()),/отправка=send-button-missing/);
      await q.close();
    }
    console.log("PASS: scoped auto-continue trusted opt-in, no model binding, settle, exact fixed word, fresh generation, manual stop and draft, late send pre-click recheck, pause without stale replay");

    // Physical 0.3.3 report: one nameless editor, one known model opener.
    // A valid shared composer passes; a lone editable or transcript edit never does.
    for(const scenario of ["valid","orphan","duplicate","transcript","modal","separate-empty","separate-draft","separate-focused"]){
      const page=await browser.newPage();
      await page.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:fixture({modern:true})}));
      await page.goto(url);await page.bringToFront();
      await page.evaluate(scenario=>{
        const e=document.querySelector("[contenteditable=true]"),composer=document.querySelector("#composer");
        e.removeAttribute("aria-label");
        if(scenario==="orphan"){const main=document.createElement("main");document.body.append(main);main.append(e);}
        if(scenario==="duplicate"){const other=e.cloneNode();composer.append(other);}
        if(scenario.startsWith("separate-")){
          const aside=document.createElement("aside"),other=e.cloneNode();aside.append(other);document.body.append(aside);
          if(scenario==="separate-draft")other.textContent="Do not touch";
          if(scenario==="separate-focused")other.focus();
        }
        if(scenario==="transcript")composer.insertAdjacentHTML("beforeend",'<button aria-label="Edit message">Edit</button><button aria-label="Copy">Copy</button>');
        if(scenario==="modal")composer.setAttribute("role","dialog");
        if(scenario==="valid"){
          document.querySelector("#model-menu").insertAdjacentHTML("beforeend",'<button role="menuitemradio">High</button>');
          // Model button remains in the same composer, even after a deeper
          // wrapper change; the precise model menu is still checked separately.
          for(let i=0;i<9;i++){const wrapper=document.createElement("div");e.replaceWith(wrapper);wrapper.append(e);}
        }
      },scenario);
      await page.addScriptTag({path:source});
      if(scenario==="valid"){
        assert.match(await page.evaluate(()=>PMProModelPicker.diagnose()),/ID=0; метка=0; кандидаты=1; редактор-причина=unique-editor-with-model-control/);
        assert.match(await page.evaluate(()=>PMProModelPicker.autoBind()),/Штатное меню всех трёх моделей распознано/);
        await page.evaluate(()=>{document.querySelector("#model-menu").hidden=true;document.querySelector("#model").setAttribute("aria-expanded","false");});
        assert.equal(await page.evaluate(()=>PMProModelPicker.choose("medium")),"Подтверждено: medium");
      }else if(scenario==="separate-empty"){
        assert.match(await page.evaluate(()=>PMProModelPicker.diagnose()),/кандидаты=1; редактор-причина=unique-scoped-editor-among-empty-fields/);
        assert.equal(await page.evaluate(()=>PMProModelPicker.choose("medium")),"Подтверждено: medium");
        await page.evaluate(()=>{const b=document.createElement("button");b.id="quickTest";b.textContent="Quick test";document.body.prepend(b);
          b.addEventListener("click",async evt=>window.quickResult=await PMProModelPicker.sendQuick(evt,"п"));});
        await page.locator("#quickTest").click();
        await page.waitForFunction(()=>window.quickResult);
        assert.match(await page.evaluate(()=>quickResult),/Команда отменена/);
        assert.equal(await page.evaluate(()=>document.querySelector("#composer [contenteditable]").innerText),"");
      }else{
        assert.match(await page.evaluate(()=>PMProModelPicker.autoBind()),/Редактор не распознан/);
        assert.deepEqual(await page.evaluate(()=>clicks),{menu:0,option:0,send:0});
      }
      assert.equal(await page.evaluate(()=>clicks.send),0);
      await page.close();
    }
    console.log("PASS: anonymous editor with independently verified composer; orphan, duplicate, transcript editing and modal refused");
    // Custom rail without role=slider: trusted manual calibration then bounded test gesture.
    const railPage=await browser.newPage();
    await railPage.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:`<!doctype html><html><body>
      <div id="composer" style="position:fixed;bottom:20px;left:20px"><textarea id="prompt-textarea"></textarea><button id="opener" aria-controls="popup" aria-expanded="false">Выбрать модель</button><button id="send">Send</button></div>
      <div id="popup" role="dialog" hidden style="position:fixed;left:40px;top:80px;width:320px;padding:10px;background:#ddd"><button id="modelTitle">6.2 Sol Средний</button><div id="rail" style="width:300px;height:30px;background:#aaa;position:relative"><span style="position:absolute;left:5%;top:12px">•</span><span style="position:absolute;left:27%;top:12px">•</span></div></div>
      <script>window.railClicks=0;window.sent=0;window.closeClicks=0;window.refuseClose=false;window.escapes=0;window.mode="medium";const popup=document.querySelector("#popup"), opener=document.querySelector("#opener"),rail=document.querySelector("#rail");
      opener.onclick=()=>{if(!popup.hidden){closeClicks++;if(refuseClose)return;popup.hidden=true;opener.setAttribute("aria-expanded","false");}else{popup.hidden=false;opener.setAttribute("aria-expanded","true");}};
      popup.addEventListener("keydown",e=>{if(e.key==="Escape"){escapes++;if(!refuseClose){popup.hidden=true;opener.setAttribute("aria-expanded","false");}}});
      document.querySelector("#send").onclick=()=>sent++;
      rail.onclick=e=>{railClicks++;const x=(e.clientX-rail.getBoundingClientRect().left)/rail.getBoundingClientRect().width;mode=x<0.16?"instant":x<0.4?"medium":"high";document.querySelector("#modelTitle").textContent=mode==="instant"?"6.2 Sol Instant":mode==="medium"?"6.2 Sol Средний":"6.2 Sol High";};
      </script></body></html>`}));
    // Offline fixture emulates the extension storage API; no site storage used in production.
    await railPage.addInitScript(()=>{window.chrome=window.chrome||{};window.chrome.storage={local:{get:async k=>({[k]:JSON.parse(localStorage.getItem(k)||"null")}),set:async obj=>{for(const [k,v] of Object.entries(obj))localStorage.setItem(k,JSON.stringify(v));}}};});
    await railPage.goto(url);await railPage.bringToFront();await railPage.addScriptTag({path:source});
    assert.match(await railPage.evaluate(()=>PMProModelPicker.choose("instant")),/калибровка/i);
    assert.equal(await railPage.evaluate(()=>railClicks),0);
    await railPage.evaluate(()=>{window.calText=""; if(!PMProModelPicker.beginCalibration(t=>window.calText=t,false,true))throw Error("calibration start failed");});
    const rr=await railPage.locator("#rail").boundingBox();
    await railPage.mouse.click(rr.x+0.05*rr.width,rr.y+0.5*rr.height);
    await railPage.waitForFunction(()=>calText.includes("Instant подтверждён"));
    await railPage.mouse.click(rr.x+0.27*rr.width,rr.y+0.5*rr.height);
    await railPage.waitForFunction(()=>calText.includes("Теперь выберите High"));
    assert.equal(await railPage.evaluate(()=>localStorage.getItem("modelRailCalibrationV1")),null);
    await railPage.mouse.click(rr.x+0.51*rr.width,rr.y+0.5*rr.height);
    await railPage.waitForFunction(()=>calText.includes("Калибровка готова"));
    await railPage.waitForFunction(()=>JSON.parse(localStorage.getItem("modelRailCalibrationV1")||"null")?.points?.high);
    assert.equal(await railPage.evaluate(()=>PMProModelPicker.choose("instant")),"Подтверждено: instant");
    assert.equal(await railPage.evaluate(()=>document.querySelector("#popup").hidden),true);
    assert.equal(await railPage.evaluate(()=>PMProModelPicker.choose("medium")),"Подтверждено: medium");
    assert.equal(await railPage.evaluate(()=>document.querySelector("#popup").hidden),true);
    assert.deepEqual(await railPage.evaluate(()=>({railClicks,sent,mode,closeClicks,escapes})),{railClicks:5,sent:0,mode:"medium",closeClicks:0,escapes:2});
    await railPage.evaluate(()=>window.refuseClose=true);
    assert.match(await railPage.evaluate(()=>PMProModelPicker.choose("instant")),/Подтверждено: instant.*Меню не закрылось/);
    assert.deepEqual(await railPage.evaluate(()=>({railClicks,sent,closeClicks,escapes})),{railClicks:6,sent:0,closeClicks:1,escapes:3});
    await railPage.evaluate(()=>document.querySelector("#prompt-textarea").value="draft");
    assert.match(await railPage.evaluate(()=>PMProModelPicker.choose("instant")),/Редактор содержит текст/);
    assert.equal(await railPage.evaluate(()=>railClicks),6);
    await railPage.evaluate(()=>{document.querySelector("#prompt-textarea").value="";window.refuseClose=false;window.calText="";if(!PMProModelPicker.beginCalibration(t=>window.calText=t,true))throw Error("high calibration failed");});
    await railPage.mouse.click(rr.x+0.51*rr.width,rr.y+0.5*rr.height);
    await railPage.waitForFunction(()=>calText.includes("High")&&calText.includes("готова"));
    assert.match(await railPage.evaluate(()=>PMProModelPicker.choose("instant")),/Подтверждено: instant/);
    assert.match(await railPage.evaluate(()=>PMProModelPicker.choose("high")),/Подтверждено: high/);
    assert.equal(await railPage.evaluate(()=>sent),0);
    const saved=await railPage.evaluate(()=>JSON.parse(localStorage.getItem("modelRailCalibrationV1")));
    assert.deepEqual(Object.keys(saved).sort(),["points","savedAt","schema"]);
    assert.ok(saved.points.high);
    await railPage.reload();await railPage.bringToFront();await railPage.addScriptTag({path:source});
    assert.match(await railPage.evaluate(()=>PMProModelPicker.choose("high")),/Подтверждено: high/);
    assert.equal(await railPage.evaluate(()=>sent),0);
    await railPage.close();
    console.log("PASS: custom slider calibration, confirmed Instant/Medium, one close attempt, close refusal, draft blocked, no sends");
    // Owner-confirmed preset requires five real marker centres and a matching selected thumb.
    const autoPage=await browser.newPage();
    await autoPage.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:`<!doctype html><html><body>
    <div id="composer" style="position:fixed;bottom:20px;left:20px"><textarea id="prompt-textarea"></textarea><button id="opener" aria-controls="popup" aria-expanded="false">Выбрать модель</button><button id="send">Send</button></div>
    <div id="popup" role="dialog" hidden style="position:fixed;left:40px;top:80px;width:350px;padding:10px;background:#ddd"><button id="title">6.2 Sol Средний</button><div id="rail" style="width:320px;height:32px;background:#aaa;position:relative">
    ${[5,27.5,50,72.5,95].map(x=>'<span class="dot" style="position:absolute;width:6px;height:6px;left:'+x+'%;top:50%;transform:translate(-50%,-50%);background:#555;border-radius:50%"></span>').join("")}
    <span id="thumb" style="position:absolute;width:32px;height:32px;left:27.5%;top:50%;transform:translate(-50%,-50%);background:#fff;border-radius:50%"></span></div></div>
    <script>window.presetClicks=0;window.sent=0;window.mode="medium";const popup=document.querySelector("#popup"),opener=document.querySelector("#opener"),rail=document.querySelector("#rail"),thumb=document.querySelector("#thumb");
    function close(){popup.hidden=true;opener.setAttribute("aria-expanded","false");}opener.onclick=()=>{if(!popup.hidden)close();else{popup.hidden=false;opener.setAttribute("aria-expanded","true");}};
    popup.addEventListener("keydown",e=>{if(e.key==="Escape")close();});document.querySelector("#send").onclick=()=>sent++;
    rail.onclick=e=>{presetClicks++;const x=(e.clientX-rail.getBoundingClientRect().left)/rail.getBoundingClientRect().width;mode=x<0.16?"instant":x<0.4?"medium":"high";thumb.style.left=mode==="instant"?"5%":mode==="medium"?"27.5%":"50%";document.querySelector("#title").textContent=mode==="instant"?"6.2 Sol Instant":mode==="medium"?"6.2 Sol Средний":"6.2 Sol High";};</script></body></html>`}));
    await autoPage.goto(url);await autoPage.bringToFront();await autoPage.addScriptTag({path:source});
    assert.match(await autoPage.evaluate(()=>PMProModelPicker.autoBind()),/Автопривязка подтверждена/);
    assert.equal(await autoPage.evaluate(()=>presetClicks),0);
    for(const target of ["high","instant","medium"]){
      assert.equal(await autoPage.evaluate(t=>PMProModelPicker.choose(t),target),"Подтверждено: "+target);
      assert.equal(await autoPage.evaluate(()=>popup.hidden),true);
    }
    assert.equal(await autoPage.evaluate(()=>presetClicks),3);
    await autoPage.evaluate(()=>thumb.style.left="72.5%");
    assert.match(await autoPage.evaluate(()=>PMProModelPicker.choose("high")),/Автопривязка не подтверждена/);
    assert.equal(await autoPage.evaluate(()=>presetClicks),3);
    await autoPage.evaluate(()=>{thumb.style.left="27.5%";document.querySelector(".dot").remove();});
    assert.match(await autoPage.evaluate(()=>PMProModelPicker.choose("high")),/Автопривязка не подтверждена/);
    assert.equal(await autoPage.evaluate(()=>presetClicks),3);
    assert.equal(await autoPage.evaluate(()=>sent),0);
    assert.match(await autoPage.evaluate(()=>PMProModelPicker.diagnose()),/причина=five-dom-markers-missing/);
    await autoPage.evaluate(()=>{
      const rail=document.querySelector("#rail");
      rail.innerHTML=[5,27.5,50,72.5,95].map((x,i)=>'<span aria-current="'+(i===1)+'" style="display:block;position:absolute;width:8px;height:8px;left:'+x+'%;top:50%;transform:translate(-50%,-50%)"></span>').join("");
    });
    assert.match(await autoPage.evaluate(()=>PMProModelPicker.autoBind()),/Автопривязка подтверждена/);
    await autoPage.evaluate(()=>document.querySelector("#rail span").setAttribute("aria-current","true"));
    assert.match(await autoPage.evaluate(()=>PMProModelPicker.choose("high")),/selected-thumb-mismatch/);
    assert.equal(await autoPage.evaluate(()=>presetClicks),3);
    // No selected state is not a contradiction: fail closed until manual teaching.
    await autoPage.evaluate(()=>document.querySelectorAll("#rail span").forEach(x=>x.removeAttribute("aria-current")));
    assert.match(await autoPage.evaluate(()=>PMProModelPicker.choose("high")),/selected-thumb-ambiguous/);
    assert.equal(await autoPage.evaluate(()=>presetClicks),3);
    await autoPage.evaluate(()=>document.querySelectorAll("#rail span")[1].setAttribute("data-state","checked"));
    assert.match(await autoPage.evaluate(()=>PMProModelPicker.autoBind()),/Автопривязка подтверждена/);
    assert.equal(await autoPage.evaluate(()=>presetClicks),3);
    await autoPage.close();
    console.log("PASS: auto-binding five confirmed centres, direct modes, no blind clicks on mismatched thumb or missing dot");
    // Completed-response watcher: new user/assistant IDs, positive completion, stable text,
    // old responses and streaming do not trigger, STOP shuts down without a model click.
    const watchPage=await browser.newPage();
    await watchPage.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:`<!doctype html><html><body><main id="chat">
      <article><div data-message-author-role="user" data-message-id="u1">Old request</div></article>
      <article><div data-message-author-role="assistant" data-message-id="a1">MODEL_NEXT: HIGH</div><button data-testid="copy-turn-action-button" aria-label="Copy"></button></article>
      </main><script>window.addTurn=(id,text,done,busy)=>{const chat=document.querySelector("#chat"),u=document.createElement("article"),a=document.createElement("article"),ue=document.createElement("div"),ae=document.createElement("div");ue.setAttribute("data-message-author-role","user");ue.setAttribute("data-message-id","u"+id);ue.textContent="MODEL_NEXT: HIGH";u.append(ue);ae.setAttribute("data-message-author-role","assistant");ae.setAttribute("data-message-id","a"+id);ae.textContent=text;a.append(ae);if(done){const b=document.createElement("button");b.dataset.testid="copy-turn-action-button";b.setAttribute("aria-label","Copy");a.append(b);}chat.append(u,a);if(busy){const b=document.createElement("button");b.dataset.testid="stop-button";b.textContent="Stop";document.body.append(b);}};</script></body></html>`}));
    await watchPage.goto(url);await watchPage.bringToFront();
    await watchPage.addScriptTag({path:path.resolve(__dirname,"../recommendation.js")});
    await watchPage.addScriptTag({path:path.resolve(__dirname,"../response-watcher.js")});
    assert.equal(await watchPage.evaluate(async()=> (await PMProResponseWatcher.read()).target),"HIGH");
    await watchPage.evaluate(()=>{window.chosen=[];window.w=PMProResponseWatcher.watch(m=>window.watchStatus=m,async(t,g)=>{if(!g())throw Error("guard");chosen.push(t);return "Подтверждено: "+t.toLowerCase();});});
    await watchPage.waitForTimeout(1900);
    assert.deepEqual(await watchPage.evaluate(()=>chosen),[]);
    await watchPage.evaluate(()=>addTurn(2,"MODEL_NEXT: MEDIUM",true,true));
    await watchPage.waitForTimeout(1900);
    assert.deepEqual(await watchPage.evaluate(()=>chosen),[]);
    await watchPage.evaluate(()=>document.querySelector("[data-testid='stop-button']").remove());
    await watchPage.waitForFunction(()=>chosen.length===1);
    assert.deepEqual(await watchPage.evaluate(()=>chosen),["MEDIUM"]);
    await watchPage.waitForTimeout(1900);
    assert.deepEqual(await watchPage.evaluate(()=>chosen),["MEDIUM"]);
    await watchPage.evaluate(()=>{addTurn(3,"MODEL_NEXT: HIGH",true,false);const s=PMProResponseWatcher.snapshot();w.acknowledge(s);});
    await watchPage.waitForTimeout(1900);
    assert.deepEqual(await watchPage.evaluate(()=>chosen),["MEDIUM"]);
    await watchPage.evaluate(()=>{addTurn(4,"MODEL_NEXT: HIGH",true,false);const a=document.querySelector("[data-message-id=a4]"),u=document.querySelector("[data-message-id=u4]");a.removeAttribute("data-message-id");u.removeAttribute("data-message-id");a.parentElement.dataset.turnId="assistant-turn-ab";u.parentElement.dataset.turnId="user-turn-ab";});
    await watchPage.waitForFunction(()=>chosen.length===2);
    assert.deepEqual(await watchPage.evaluate(()=>chosen),["MEDIUM","HIGH"]);
    await watchPage.evaluate(()=>addTurn(5,"MODEL_NEXT: STOP",true,false));
    await watchPage.waitForFunction(()=>!w.active());
    assert.deepEqual(await watchPage.evaluate(()=>chosen),["MEDIUM","HIGH"]);
    // Modern turn-level role attributes without any data-message-author-role.
    await watchPage.evaluate(()=>{document.querySelector("main").innerHTML='<article data-turn="user" data-turn-id="new-u">Запрос</article><article data-turn="assistant" data-turn-id="new-a"><div class="markdown">Готово<br>MODEL_NEXT: HIGH</div><button data-testid="copy-turn-action-button" aria-label="Copy"></button></article>';});
    assert.equal(await watchPage.evaluate(async()=>(await PMProResponseWatcher.read()).target),"HIGH");
    assert.match(await watchPage.evaluate(()=>PMProResponseWatcher.diagnose()),/role=0; alt=2; сообщения=2/);
    await watchPage.evaluate(()=>{document.querySelector('[data-turn="assistant"]').setAttribute("data-message-role","user");});
    assert.equal(await watchPage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    await watchPage.evaluate(()=>{document.querySelector('[data-turn="assistant"]').removeAttribute("data-message-role");document.querySelector("main").innerHTML="";window.late=[];window.w2=PMProResponseWatcher.watch(()=>{},async target=>{late.push(target);return "Подтверждено: "+target.toLowerCase();});});
    await watchPage.evaluate(()=>{document.querySelector("main").innerHTML='<article data-turn="user" data-turn-id="old-u">Запрос</article><article data-turn="assistant" data-turn-id="old-a"><div class="markdown">MODEL_NEXT: HIGH</div><button data-testid="copy-turn-action-button" aria-label="Copy"></button></article>';});
    await watchPage.waitForTimeout(1900);
    assert.deepEqual(await watchPage.evaluate(()=>late),[]);
    await watchPage.evaluate(()=>document.querySelector("main").insertAdjacentHTML("beforeend",'<article data-turn="user" data-turn-id="new-u2">Запрос</article><article data-turn="assistant" data-turn-id="new-a2"><div class="markdown">MODEL_NEXT: INSTANT</div><button data-testid="copy-turn-action-button" aria-label="Copy"></button></article>'));
    await watchPage.waitForFunction(()=>late.length===1);
    assert.deepEqual(await watchPage.evaluate(()=>late),["INSTANT"]);
    // Modern visible turns may have no stable data-message-id or data-turn-id.
    // Use ephemeral DOM node identity, never user text or a guessed transcript index.
    await watchPage.evaluate(()=>{
      document.querySelector("main").innerHTML='<article data-turn="user">Old prompt</article><article data-turn="assistant"><div>MODEL_NEXT: HIGH</div><button data-testid="copy-turn-action-button">Copy</button></article>';
      window.noId=[];window.w3=PMProResponseWatcher.watch(()=>{},async(target,guard)=>{if(!guard())throw Error("stale guard");noId.push(target);return "Подтверждено: "+target.toLowerCase();});
    });
    assert.equal(await watchPage.evaluate(async()=>(await PMProResponseWatcher.read()).target),"HIGH");
    assert.match(await watchPage.evaluate(()=>PMProResponseWatcher.diagnose()),/DOM-узел \(временный\)/);
    await watchPage.waitForTimeout(1900);
    assert.deepEqual(await watchPage.evaluate(()=>noId),[]);
    // A rerendered old transcript has fresh DOM nodes, but must not be replayed.
    await watchPage.evaluate(()=>{
      document.querySelector("main").innerHTML='<article data-turn="user">Old prompt</article><article data-turn="assistant"><div>MODEL_NEXT: HIGH</div><button data-testid="copy-turn-action-button">Copy</button></article>';
    });
    await watchPage.waitForTimeout(1700);
    assert.deepEqual(await watchPage.evaluate(()=>noId),[]);
    await watchPage.evaluate(()=>document.querySelector("main").insertAdjacentHTML("beforeend",'<article data-turn="user">Fresh prompt</article>'));
    await watchPage.waitForTimeout(700); // Observe the user-only phase.
    await watchPage.evaluate(()=>document.querySelector("main").insertAdjacentHTML("beforeend",'<article data-turn="assistant"><div>MODEL_NEXT: MEDIUM</div><button data-testid="copy-turn-action-button">Copy</button></article>'));
    await watchPage.waitForFunction(()=>noId.length===1);
    assert.deepEqual(await watchPage.evaluate(()=>noId),["MEDIUM"]);
    await watchPage.waitForTimeout(1500);
    assert.deepEqual(await watchPage.evaluate(()=>noId),["MEDIUM"]);
    await watchPage.evaluate(()=>{
      w3.stop();
      document.querySelector("main").innerHTML='<article data-turn="user">No marker</article><article data-turn="assistant"><div>MODEL_NEXT: HIGH</div></article>';
    });
    assert.equal(await watchPage.evaluate(()=>PMProResponseWatcher.snapshot().state),"unconfirmed");
    assert.match(await watchPage.evaluate(()=>PMProResponseWatcher.diagnose()),/completion-marker-missing/);
    // A copy-toolbar label containing a false MODEL_NEXT must never count as reply content.
    await watchPage.evaluate(()=>{document.querySelector("main").innerHTML='<article data-turn="user">No command</article><article data-turn="assistant"><div>Done</div><button data-testid="copy-turn-action-button">MODEL_NEXT: HIGH</button></article>';});
    const falseCommand=await watchPage.evaluate(()=>PMProResponseWatcher.snapshot());
    assert.equal(falseCommand.state,"completed");
    assert.equal(falseCommand.target,null);
    // Toolbars without test IDs, quoted commands, streaming and mixed identity.
    await watchPage.evaluate(()=>{
      w2.stop();
      document.querySelector("main").innerHTML='<article data-turn="user" data-turn-id="u0">Prompt</article><article data-turn="assistant" data-turn-id="a0"><p>MODEL_NEXT: HIGH</p><button aria-label="Copy response">Copy</button><button aria-label="Good response">Like</button></article>';
    });
    assert.equal(await watchPage.evaluate(()=>PMProResponseWatcher.snapshot().target),"HIGH");
    for(const tag of ["blockquote","code","pre","button","a"]){
      await watchPage.evaluate(tag=>{document.querySelector('[data-turn="assistant"]').innerHTML='<'+tag+'>MODEL_NEXT: HIGH</'+tag+'><button data-testid="copy-turn-action-button"></button>';},tag);
      assert.equal(await watchPage.evaluate(()=>PMProResponseWatcher.snapshot().target),null,tag);
    }
    await watchPage.evaluate(()=>{
      const a=document.querySelector('[data-turn="assistant"]');
      a.innerHTML='<p>MODEL_NEXT: INSTANT</p><button data-testid="copy-turn-action-button">Copy</button>';
      a.setAttribute("aria-busy","true");
    });
    assert.equal(await watchPage.evaluate(()=>PMProResponseWatcher.snapshot().state),"generating");
    await watchPage.evaluate(()=>{
      document.querySelector('[data-turn="assistant"]').removeAttribute("aria-busy");
      window.mixed=[];
      window.w4=PMProResponseWatcher.watch(()=>{},async(t,g)=>{if(g())mixed.push(t);return "Подтверждено: medium";});
      document.querySelector("main").insertAdjacentHTML("beforeend",'<article data-turn="user" data-turn-id="u1">Fresh</article>');
    });
    await watchPage.waitForTimeout(700);
    await watchPage.evaluate(()=>document.querySelector("main").insertAdjacentHTML("beforeend",'<article data-turn="assistant"><p>MODEL_NEXT: MEDIUM</p><button data-testid="copy-turn-action-button">Copy</button></article>'));
    await watchPage.waitForFunction(()=>mixed.length===1,null,{timeout:4500});
    await watchPage.waitForTimeout(1200);
    assert.deepEqual(await watchPage.evaluate(()=>{w4.stop();return mixed;}),["MEDIUM"]);
    // New exact semantic wrapper attributes outside article.
    await watchPage.evaluate(()=>{document.querySelector("main").innerHTML='<div data-role="user">Запрос</div><section data-testid="assistant-message"><p>MODEL_NEXT: HIGH</p><button aria-label="Copy response"></button><button aria-label="Good response"></button></section>';});
    assert.equal(await watchPage.evaluate(()=>PMProResponseWatcher.snapshot().target),"HIGH");
    // Real UI without semantic message roles: trusted clicks teach distinctly
    // structured sibling wrappers; a new unknown text sibling blocks reading.
    await watchPage.evaluate(()=>{
      document.querySelector("main").innerHTML='<div id="transcript"><div class="human"><p id="teach-user">Запрос</p></div><div class="bot"><p id="teach-assistant">MODEL_NEXT: MEDIUM</p><button aria-label="Copy response"></button><button aria-label="Good response"></button></div></div>';
      window.teachStatus="";window.teachDone=false;
      if(!PMProResponseWatcher.beginCalibration((m,d)=>{teachStatus=m;teachDone=!!d;}))throw Error("teaching did not start");
      document.querySelector("#teach-user").click(); // untrusted synthetic click ignored
    });
    assert.match(await watchPage.evaluate(()=>teachStatus),/1\/2/);
    await watchPage.locator("#teach-user").click();
    assert.match(await watchPage.evaluate(()=>teachStatus),/2\/2/);
    await watchPage.locator("#teach-assistant").click();
    assert.match(await watchPage.evaluate(()=>teachStatus),/Сообщения привязаны/);
    assert.equal(await watchPage.evaluate(()=>teachDone),true);
    assert.equal(await watchPage.evaluate(async()=>(await PMProResponseWatcher.read()).target),"MEDIUM");
    await watchPage.evaluate(()=>{window.taught=[];window.w5=PMProResponseWatcher.watch(()=>{},async(t,g)=>{if(g())taught.push(t);return "Подтверждено: "+t.toLowerCase();});});
    await watchPage.evaluate(()=>document.querySelector("#transcript").insertAdjacentHTML("beforeend",'<div class="human"><p>New prompt</p></div>'));
    await watchPage.waitForTimeout(700);
    await watchPage.evaluate(()=>document.querySelector("#transcript").insertAdjacentHTML("beforeend",'<div class="bot"><p>MODEL_NEXT: INSTANT</p><button aria-label="Copy response"></button><button aria-label="Good response"></button></div>'));
    await watchPage.waitForFunction(()=>taught.length===1);
    assert.deepEqual(await watchPage.evaluate(()=>taught),["INSTANT"]);
    await watchPage.evaluate(()=>{w5.stop();document.querySelector("#transcript").insertAdjacentHTML("beforeend",'<div class="unknown">Unknown latest turn</div>');});
    assert.equal(await watchPage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    await watchPage.close();
    console.log("PASS: response watcher manual read, no stale/streaming trigger, fallback node identity, completion guard, STOP, no sends");
    // Site variant with zero role/turn/markdown/testid attributes. Named
    // icons plus repeated distinguishable sibling wrappers prove the roles.
    const structurePage=await browser.newPage();
    await structurePage.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:`<!doctype html><html><body><main><div id="transcript"></div><textarea aria-label="Спросить ChatGPT"></textarea></main>
      <script>
      window.icon=n=>'<button><svg class="lucide-'+n+'" width="16" height="16"></svg></button>';
      window.human=(text,controls=true)=>'<div class="row human"><p>'+text+'</p>'+(controls?'<div>'+icon("pencil")+icon("copy")+'</div>':'')+'</div>';
      window.bot=(text,controls=true)=>'<div class="row bot"><p>'+text+'</p>'+(controls?'<div>'+icon("copy")+icon("thumbs-up")+icon("thumbs-down")+'</div>':'')+'</div>';
      window.base=human("PRIVATE_SENTINEL_113")+bot("Old answer")+human("Prompt 2")+bot("MODEL_NEXT: HIGH");
      document.querySelector("#transcript").innerHTML=base;
      </script></body></html>`}));
    await structurePage.goto(url);await structurePage.bringToFront();
    await structurePage.addScriptTag({path:path.resolve(__dirname,"../recommendation.js")});
    await structurePage.addScriptTag({path:path.resolve(__dirname,"../response-watcher.js")});
    const structural=await structurePage.evaluate(()=>({s:PMProResponseWatcher.snapshot(),d:PMProResponseWatcher.diagnose()}));
    assert.equal(structural.s.source,"structure");
    assert.equal(structural.s.target,"HIGH");
    assert.match(structural.d,/role=0; alt=0; сообщения=4/);
    assert.match(structural.d,/источник=structure/);
    assert.doesNotMatch(structural.d,/PRIVATE_SENTINEL_113|#transcript|row human|row bot/);
    await structurePage.evaluate(()=>{window.observed=[];window.sw=PMProResponseWatcher.watch(()=>{},async(t,g)=>{if(!g())throw Error("stale guard");observed.push(t);return "Подтверждено: "+t.toLowerCase();});});
    await structurePage.waitForTimeout(1600);
    assert.deepEqual(await structurePage.evaluate(()=>observed),[]);
    // New user wrapper without actions is matched only against two strong
    // prior examples. User directives are never consumed as assistant ones.
    await structurePage.evaluate(()=>document.querySelector("#transcript").insertAdjacentHTML("beforeend",human("MODEL_NEXT: HIGH",false)));
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    await structurePage.waitForTimeout(700);
    await structurePage.evaluate(()=>{document.querySelector("#transcript").insertAdjacentHTML("beforeend",bot("MODEL_NEXT: MEDIUM",false));document.querySelector("main").insertAdjacentHTML("beforeend",'<button aria-label="Stop generating" id="running"></button>');});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"generating");
    await structurePage.waitForTimeout(1400);
    assert.deepEqual(await structurePage.evaluate(()=>observed),[]);
    await structurePage.evaluate(()=>{document.querySelector("#transcript").lastElementChild.insertAdjacentHTML("beforeend",'<div>'+icon("copy")+icon("thumbs-up")+icon("thumbs-down")+'</div>');});
    await structurePage.waitForTimeout(1400);
    assert.deepEqual(await structurePage.evaluate(()=>observed),[]);
    await structurePage.evaluate(()=>document.querySelector("#running").remove());
    await structurePage.waitForFunction(()=>observed.length===1,null,{timeout:6000});
    assert.deepEqual(await structurePage.evaluate(()=>observed),["MEDIUM"]);
    await structurePage.evaluate(()=>{const t=document.querySelector("#transcript");t.innerHTML=t.innerHTML;});
    await structurePage.waitForTimeout(1800);
    assert.deepEqual(await structurePage.evaluate(()=>observed),["MEDIUM"]);
    // Identical text on a genuinely new turn still works, unlike a rerender.
    await structurePage.evaluate(()=>document.querySelector("#transcript").insertAdjacentHTML("beforeend",human("Next",true)));
    await structurePage.waitForTimeout(750);
    await structurePage.evaluate(()=>document.querySelector("#transcript").insertAdjacentHTML("beforeend",bot("MODEL_NEXT: MEDIUM")));
    await structurePage.waitForFunction(()=>observed.length===2,null,{timeout:6000});
    assert.deepEqual(await structurePage.evaluate(()=>observed),["MEDIUM","MEDIUM"]);
    await structurePage.evaluate(()=>{sw.stop();document.querySelector("#transcript").insertAdjacentHTML("beforeend",'<div class="other-unverified">Unrecognized trailing message</div>');});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    // Two separate plausible transcripts never authorize inferred roles.
    await structurePage.evaluate(()=>{const t=document.querySelector("#transcript");t.innerHTML=base;t.insertAdjacentHTML("afterend",'<div>'+base+'</div>');});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    assert.match(await structurePage.evaluate(()=>PMProResponseWatcher.diagnose()),/ambiguous-transcript/);
    // Only one generic pencil/copy pair is insufficient for inference.
    await structurePage.evaluate(()=>{document.querySelector("main").innerHTML='<div>'+human("Single")+bot("MODEL_NEXT: HIGH")+'</div>';});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    // User edit controls can exist but be visually hidden until hover.
    // A real, visible assistant action cluster may be in a local footer.
    await structurePage.evaluate(()=>{document.querySelector("main").innerHTML='<div><div class="user-row"><p>Request</p><header style="visibility:hidden"><button title="Edit message"></button><button title="Copy"></button></header></div><div class="answer-row"><p>MODEL_NEXT: HIGH</p><footer><button aria-label="Copy"></button><button aria-label="Good response"></button></footer></div></div>';});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),"HIGH");
    assert.match(await structurePage.evaluate(()=>PMProResponseWatcher.diagnose()),/скрытые hover=2/);
    await structurePage.evaluate(()=>document.querySelector("footer").style.visibility="hidden");
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    // Closed roots are never inspected; an open, visible root is supported.
    await structurePage.evaluate(()=>{document.querySelector("main").innerHTML='<div id="shadow-host" style="display:block"></div>';const root=document.querySelector("#shadow-host").attachShadow({mode:"open"});root.innerHTML='<div>'+base+'</div>';});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),"HIGH");
    assert.match(await structurePage.evaluate(()=>PMProResponseWatcher.diagnose()),/открытые shadow=1/);
    // A differently localized, no-rating toolbar. No match based only on
    // Copy, Edit, number of anonymous controls, or More.
    await structurePage.evaluate(()=>{
      const user=t=>'<div class="u"><p>'+t+'</p><button aria-label="Изменить"></button></div>';
      const answer=(t,withVoice,withShare)=>'<div class="a"><p>'+t+'</p><div><button aria-label="Скопировать ответ"></button>'+(withVoice?'<button aria-label="Прочесть ответ вслух"></button>':'')+(withShare?'<button aria-label="Поделиться ответом"></button>':'')+'<button aria-label="Другие действия"></button><button aria-label="UNRECOGNIZED_PRIVATE_LABEL"></button></div></div>';
      window.alternate=(v,s,count=3)=>Array.from({length:count},(_,i)=>user("PRIVATE_PROMPT_"+i)+answer("MODEL_NEXT: HIGH",v,s)).join("");
      document.querySelector("main").innerHTML='<div>'+alternate(true,true)+'</div>';
    });
    const alternate=await structurePage.evaluate(()=>({s:PMProResponseWatcher.snapshot(),d:PMProResponseWatcher.diagnose()}));
    assert.equal(alternate.s.target,"HIGH");
    assert.equal(alternate.s.signal,"toolbar-copy+response-actions");
    assert.match(alternate.d,/copy=3; edit=3; up=0; down=0; voice=3; share=3/);
    assert.match(alternate.d,/Анонимная структура якорей/);
    assert.doesNotMatch(alternate.d,/PRIVATE_PROMPT|UNRECOGNIZED_PRIVATE_LABEL/);
    await structurePage.evaluate(()=>document.querySelector("main").innerHTML='<div>'+alternate(false,false)+'</div>');
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    assert.match(await structurePage.evaluate(()=>PMProResponseWatcher.diagnose()),/assistant-action-anchor-missing/);
    await structurePage.evaluate(()=>document.querySelector("main").innerHTML='<div>'+alternate(true,false)+'</div>');
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    await structurePage.evaluate(()=>document.querySelector("main").innerHTML='<div>'+alternate(true,true,1)+'</div>');
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    // New response audio/share labels must be visible to prove completion.
    await structurePage.evaluate(()=>{document.querySelector("main").innerHTML='<div>'+alternate(true,true)+'</div>';document.querySelector("main").lastElementChild.lastElementChild.querySelectorAll("button")[1].style.visibility="hidden";});
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    // 0.2.7 physical report: three repeated pairs; user Edit/Copy toolbar,
    // response Copy/Rate/Voice/Share toolbar; common ancestor has both action
    // groups, but the response body is a separate sibling of its toolbar.
    // This is a redacted synthetic approximation, not a live DOM capture.
    await structurePage.evaluate(()=>{
      window.button=n=>'<button aria-label="'+n+'"><svg width="16" height="16"></svg></button>';
      window.promptBranch=t=>'<div><div><div><div><p>'+t+'</p><div><div>'+button("Скопировать сообщение")+button("Редактировать сообщение")+button("UNKNOWN_USER_ACTION")+'</div></div></div></div></div></div>';
      window.responseBar=()=>'<div><div>'+button("Скопировать ответ")+button("Оценить ответ")+button("Озвучить ответ")+button("Поделиться ответом")+button("UNKNOWN_RESPONSE_ACTION")+'</div></div>';
      window.responseBody=t=>'<div><p>'+t+'</p></div>';
      window.pairRow=(q,a,joined=false)=>'<div><div><div>'+promptBranch(q)+(a===null?'':joined?'<div>'+responseBody(a)+responseBar()+'</div>':responseBody(a)+responseBar())+'</div></div></div>';
      window.pairBase=()=>pairRow("Prompt 1","Answer 1")+pairRow("Prompt 2","Answer 2")+pairRow("MODEL_NEXT: INSTANT","MODEL_NEXT: HIGH");
      document.querySelector("main").innerHTML='<div id="pairs">'+pairBase()+'</div><textarea aria-label="Спросить ChatGPT"></textarea>';
    });
    const paired=await structurePage.evaluate(()=>({s:PMProResponseWatcher.snapshot(),d:PMProResponseWatcher.diagnose()}));
    assert.equal(paired.s.state,"completed",paired.d);
    assert.equal(paired.s.target,"HIGH");
    assert.match(paired.d,/схема=grouped/);
    assert.match(paired.d,/сообщения=6 \(user=3, assistant=3\)/);
    assert.match(paired.d,/copy=6; edit=3; up=0; down=0; voice=3; share=3/);
    assert.doesNotMatch(paired.d,/UNKNOWN_USER_ACTION|UNKNOWN_RESPONSE_ACTION|Prompt 1/);
    await structurePage.evaluate(()=>{window.pairObserved=[];window.pairWatcher=PMProResponseWatcher.watch(()=>{},async(t,g)=>{if(!g())throw Error("stale grouped guard");pairObserved.push(t);return "Подтверждено: "+t.toLowerCase();});});
    await structurePage.waitForTimeout(1600);
    assert.deepEqual(await structurePage.evaluate(()=>pairObserved),[]);
    await structurePage.evaluate(()=>pairs.insertAdjacentHTML("beforeend",pairRow("MODEL_NEXT: INSTANT",null)));
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    await structurePage.waitForTimeout(800);
    await structurePage.evaluate(()=>{pairs.lastElementChild.firstElementChild.firstElementChild.insertAdjacentHTML("beforeend",responseBody("MODEL_NEXT: MEDIUM"));});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    await structurePage.evaluate(()=>{document.querySelector("main").insertAdjacentHTML("beforeend",'<button id="pairStop" aria-label="Stop generating"></button>');pairs.lastElementChild.firstElementChild.firstElementChild.insertAdjacentHTML("beforeend",responseBar());});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"generating");
    await structurePage.waitForTimeout(1500);
    assert.deepEqual(await structurePage.evaluate(()=>pairObserved),[]);
    await structurePage.evaluate(()=>pairStop.remove());
    await structurePage.waitForFunction(()=>pairObserved.length===1,null,{timeout:6500});
    assert.deepEqual(await structurePage.evaluate(()=>pairObserved),["MEDIUM"]);
    await structurePage.evaluate(()=>{pairs.innerHTML=pairs.innerHTML;});
    await structurePage.waitForTimeout(1800);
    assert.deepEqual(await structurePage.evaluate(()=>pairObserved),["MEDIUM"]);
    await structurePage.evaluate(()=>pairs.insertAdjacentHTML("beforeend",pairRow("New identical response",null)));
    await structurePage.waitForTimeout(800);
    await structurePage.evaluate(()=>pairs.lastElementChild.firstElementChild.firstElementChild.insertAdjacentHTML("beforeend",responseBody("MODEL_NEXT: MEDIUM")+responseBar()));
    await structurePage.waitForFunction(()=>pairObserved.length===2,null,{timeout:6500});
    assert.deepEqual(await structurePage.evaluate(()=>pairObserved),["MEDIUM","MEDIUM"]);
    await structurePage.evaluate(()=>{pairWatcher.stop();pairs.innerHTML=pairBase()+pairRow("MODEL_NEXT: HIGH","No instruction");});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),null);
    // Hidden completion, unknown third text branch, competing transcript,
    // and a single split pair may not read a directive.
    await structurePage.evaluate(()=>{pairs.innerHTML=pairBase();pairs.lastElementChild.querySelector('button[aria-label="Оценить ответ"]').style.visibility="hidden";pairs.lastElementChild.querySelector('button[aria-label="Озвучить ответ"]').style.visibility="hidden";});
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    await structurePage.evaluate(()=>{pairs.innerHTML=pairBase();pairs.lastElementChild.firstElementChild.firstElementChild.insertAdjacentHTML("beforeend","<div>Unknown text branch</div>");});
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    await structurePage.evaluate(()=>{pairs.innerHTML=pairBase();pairs.insertAdjacentHTML("afterend","<div>"+pairBase()+"</div>");});
    assert.match(await structurePage.evaluate(()=>PMProResponseWatcher.diagnose()),/ambiguous-transcript/);
    await structurePage.evaluate(()=>{pairs.nextElementSibling.remove();pairs.innerHTML=pairRow("Single","MODEL_NEXT: HIGH");});
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    // Complete body and toolbar may also share one response-only wrapper.
    await structurePage.evaluate(()=>pairs.innerHTML=pairRow("Prompt 1","Answer 1",true)+pairRow("Prompt 2","MODEL_NEXT: MEDIUM",true));
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),"MEDIUM");
    console.log("PASS: repeated grouped pairs, separate assistant body/actions, stable row identity, streaming, ambiguity, no stale or user directive");
    // Physical 0.2.8 report: user action chain is deeper than the answer
    // chain; there are extra UI actions and a final user-only row. The
    // anchor fallback must find a local bar first, not a fixed child count.
    await structurePage.evaluate(()=>{
      window.deepUser=t=>'<div><div><div><div><div><div><p>'+t+'</p><div><div>'+button("Скопировать сообщение")+button("Редактировать сообщение")+button("UNKNOWN_USER_ACTION")+'</div></div></div></div></div></div></div></div>';
      window.extraBody=t=>'<div><p>Answer introduction</p>'+button("Поделиться")+'</div><div><p>'+t+'</p></div>';
      window.deepPair=(q,a)=>'<div><div><div><div><div>'+deepUser(q)+(a===null?'':extraBody(a)+responseBar()+button("UNKNOWN_ROW_ACTION"))+'</div></div></div></div></div>';
      window.anchorBase=()=>deepPair("Prompt 1","Answer 1")+deepPair("Prompt 2","MODEL_NEXT: HIGH");
      document.querySelector("main").innerHTML='<div id="anchors">'+anchorBase()+deepPair("MODEL_NEXT: HIGH",null)+'</div><textarea aria-label="Спросить ChatGPT"></textarea>';
    });
    const anchorPending=await structurePage.evaluate(()=>({s:PMProResponseWatcher.snapshot(),d:PMProResponseWatcher.diagnose()}));
    assert.equal(anchorPending.s.state,"waiting",anchorPending.d);
    assert.equal(anchorPending.s.source,"structure",anchorPending.d);
    assert.match(anchorPending.d,/схема=anchors/);
    assert.match(anchorPending.d,/сообщения=5 \(user=3, assistant=2\)/);
    assert.match(anchorPending.d,/Якорный поиск: user=3; assistant=2; порядок=UAUAU/);
    assert.doesNotMatch(anchorPending.d,/Prompt 1|Answer introduction|UNKNOWN_ROW_ACTION/);
    await structurePage.evaluate(()=>anchors.innerHTML=anchorBase());
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),"HIGH");
    await structurePage.evaluate(()=>{window.anchorObserved=[];window.anchorWatch=PMProResponseWatcher.watch(()=>{},async(t,g)=>{if(!g())throw Error("stale anchor guard");anchorObserved.push(t);return "Подтверждено: "+t.toLowerCase();});});
    await structurePage.waitForTimeout(1500);
    assert.deepEqual(await structurePage.evaluate(()=>anchorObserved),[]);
    await structurePage.evaluate(()=>anchors.insertAdjacentHTML("beforeend",deepPair("MODEL_NEXT: INSTANT",null)));
    await structurePage.waitForTimeout(800);
    await structurePage.evaluate(()=>{const b=anchors.lastElementChild.firstElementChild.firstElementChild.firstElementChild.firstElementChild;b.insertAdjacentHTML("beforeend",extraBody("MODEL_NEXT: MEDIUM"));document.querySelector("main").insertAdjacentHTML("beforeend",'<button id="anchorStop" aria-label="Stop generating"></button>');});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    await structurePage.evaluate(()=>anchors.lastElementChild.firstElementChild.firstElementChild.firstElementChild.firstElementChild.insertAdjacentHTML("beforeend",responseBar()+button("UNKNOWN_ROW_ACTION")));
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"generating");
    await structurePage.waitForTimeout(1500);
    assert.deepEqual(await structurePage.evaluate(()=>anchorObserved),[]);
    await structurePage.evaluate(()=>anchorStop.remove());
    await structurePage.waitForFunction(()=>anchorObserved.length===1,null,{timeout:6500});
    assert.deepEqual(await structurePage.evaluate(()=>anchorObserved),["MEDIUM"]);
    await structurePage.evaluate(()=>anchors.innerHTML=anchors.innerHTML);
    await structurePage.waitForTimeout(1700);
    assert.deepEqual(await structurePage.evaluate(()=>anchorObserved),["MEDIUM"]);
    await structurePage.evaluate(()=>{anchorWatch.stop();anchors.innerHTML=anchorBase()+deepPair("MODEL_NEXT: HIGH","No directive");});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),null);
    // A directive in an earlier block, followed by another part, cannot fire.
    await structurePage.evaluate(()=>{const b=anchors.lastElementChild.firstElementChild.firstElementChild.firstElementChild.firstElementChild;b.children[1].querySelector("p").textContent="MODEL_NEXT: HIGH";});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),null);
    // Quoted directives, unrecognized text AFTER the assistant bar, and a
    // second transcript remain non-actionable.
    await structurePage.evaluate(()=>{anchors.innerHTML=anchorBase();const b=anchors.lastElementChild.firstElementChild.firstElementChild.firstElementChild.firstElementChild;b.children[2].innerHTML="<blockquote>MODEL_NEXT: HIGH</blockquote>";});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),null);
    await structurePage.evaluate(()=>{anchors.innerHTML=anchorBase();anchors.lastElementChild.firstElementChild.firstElementChild.firstElementChild.firstElementChild.insertAdjacentHTML("beforeend","<div>Unknown trailing text</div>");});
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    await structurePage.evaluate(()=>{anchors.innerHTML=anchorBase();anchors.insertAdjacentHTML("afterend","<div>"+anchorBase()+"</div>");});
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    console.log("PASS: anchor-first deep branches, two confirmed pairs plus pending request, multi-block read, no stale/quoted/user directive");
    // 0.2.9 live diagnostic: UAUAUA, three rows, common action
    // boundary U+/4,A_/5, extra text higher in the pair. Approximate that
    // shape with a visual grid in which the body is outside the action
    // boundary. It must be in the same row, AFTER user text and BEFORE
    // the answer toolbar, regardless of DOM order.
    await structurePage.evaluate(()=>{
      window.liftBar=(r=3)=>'<div class="lift-assistant" style="grid-row:'+r+'">'+responseBar()+'</div>';
      window.liftBody=(t,r=2)=>'<div class="lift-body" style="grid-row:'+r+'"><p>Answer introduction</p><p>'+t+'</p></div>';
      window.liftPair=(q,a,mode="between",reverse=false)=>{
        const userRow=mode==="before"?2:1,bodyRow=mode==="before"?1:mode==="after"?3:2,barRow=mode==="after"?2:3;
        const tools='<div class="lift-boundary" style="display:contents"><div style="grid-row:'+userRow+'">'+deepUser(q)+button("UNKNOWN_USER_EXTRA")+'</div>'+(a===null?'':liftBar(barRow))+'</div>';
        const body=a===null?'':liftBody(a,bodyRow);
        return '<div class="lift-row"><div class="lift-grid" style="display:grid;grid-template-columns:minmax(0,1fr);grid-template-rows:auto auto auto">'+(reverse?body+tools:tools+body)+'</div></div>';
      };
      window.liftBase=()=>liftPair("Prompt one","Answer one")+liftPair("Prompt two","Answer two","between",true)+liftPair("MODEL_NEXT: INSTANT","MODEL_NEXT: HIGH");
      document.querySelector("main").innerHTML='<div id="lifted">'+liftBase()+'</div><textarea aria-label="Спросить ChatGPT"></textarea>';
    });
    const liftResult=await structurePage.evaluate(()=>({s:PMProResponseWatcher.snapshot(),d:PMProResponseWatcher.diagnose()}));
    assert.equal(liftResult.s.state,"completed",liftResult.d);
    assert.equal(liftResult.s.target,"HIGH");
    assert.match(liftResult.d,/схема=anchors-lifted/);
    assert.match(liftResult.d,/user=3; assistant=3; порядок=UAUAUA; строки=3; части=3; причина=ok/);
    assert.match(liftResult.d,/U\+\/4,A_\/5/);
    assert.match(liftResult.d,/внешние пары=3; внешние части=3; положение=between/);
    assert.doesNotMatch(liftResult.d,/Prompt one|Answer introduction|UNKNOWN_USER_EXTRA|lift-grid/);
    assert.equal(await structurePage.evaluate(async()=>(await PMProResponseWatcher.read()).target),"HIGH");
    await structurePage.evaluate(()=>{window.liftObserved=[];window.liftWatch=PMProResponseWatcher.watch(()=>{},async(t,g)=>{if(!g())throw Error("stale lifted guard");liftObserved.push(t);return "Подтверждено: "+t.toLowerCase();});});
    await structurePage.waitForTimeout(1500);
    assert.deepEqual(await structurePage.evaluate(()=>liftObserved),[]);
    await structurePage.evaluate(()=>lifted.insertAdjacentHTML("beforeend",liftPair("MODEL_NEXT: HIGH",null)));
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    await structurePage.waitForTimeout(800);
    await structurePage.evaluate(()=>{lifted.lastElementChild.querySelector(".lift-grid").insertAdjacentHTML("beforeend",liftBody("MODEL_NEXT: MEDIUM"));document.querySelector("main").insertAdjacentHTML("beforeend",'<button id="liftStop" aria-label="Stop generating"></button>');});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    await structurePage.evaluate(()=>lifted.lastElementChild.querySelector(".lift-boundary").insertAdjacentHTML("beforeend",liftBar()));
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"generating");
    await structurePage.waitForTimeout(1500);
    assert.deepEqual(await structurePage.evaluate(()=>liftObserved),[]);
    await structurePage.evaluate(()=>liftStop.remove());
    await structurePage.waitForFunction(()=>liftObserved.length===1,null,{timeout:6500});
    assert.deepEqual(await structurePage.evaluate(()=>liftObserved),["MEDIUM"]);
    await structurePage.evaluate(()=>lifted.innerHTML=lifted.innerHTML);
    await structurePage.waitForTimeout(1800);
    assert.deepEqual(await structurePage.evaluate(()=>liftObserved),["MEDIUM"]);
    await structurePage.evaluate(()=>{liftWatch.stop();lifted.innerHTML=liftBase()+liftPair("MODEL_NEXT: HIGH","No instruction");});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),null);
    // Extra body above user, below the toolbar, or a single occurrence of
    // lifted layout is not enough evidence. No skipping to an older reply.
    await structurePage.evaluate(()=>lifted.innerHTML=liftBase()+liftPair("Another prompt","MODEL_NEXT: MEDIUM","before"));
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    assert.match(await structurePage.evaluate(()=>PMProResponseWatcher.diagnose()),/anchor-lifted-before-user/);
    await structurePage.evaluate(()=>lifted.innerHTML=liftBase()+liftPair("Another prompt","MODEL_NEXT: MEDIUM","after"));
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    assert.match(await structurePage.evaluate(()=>PMProResponseWatcher.diagnose()),/anchor-lifted-after-toolbar/);
    await structurePage.evaluate(()=>lifted.innerHTML=deepPair("Prompt U1","Old answer")+deepPair("Prompt U2","Other answer")+liftPair("Prompt U3","MODEL_NEXT: HIGH"));
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    assert.match(await structurePage.evaluate(()=>PMProResponseWatcher.diagnose()),/anchor-lifted-not-repeated/);
    await structurePage.evaluate(()=>{lifted.innerHTML=liftBase();lifted.lastElementChild.querySelector(".lift-body").innerHTML="<pre>MODEL_NEXT: HIGH</pre>";});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),null);
    await structurePage.evaluate(()=>{lifted.innerHTML=liftBase();lifted.lastElementChild.querySelector(".lift-body").insertAdjacentHTML("beforeend","<p>Text after directive</p>");});
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),null);
    console.log("PASS: lifted response outside action ancestor, visual user/toolbar bounds, repeated pairs, no stale/streaming/user directive");
    // Live 0.3.0 report: no external text parts, U+/4 or U+/6 and A_/5.
    // The assistant body can be inside the broad U branch, below the prompt
    // wrapper and its own compact edit/copy toolbar, above the assistant bar.
    await structurePage.evaluate(()=>{
      window.innerPair=(q,a,reverse=false)=>'<div><div><div>'+(reverse?responseBody(a||"Other text"):"")+deepUser(q)+button("UNKNOWN_USER_EXTRA")+(a!==null&&!reverse?responseBody(a):"")+'</div>'+(a===null?"":responseBar())+'</div></div>';
      window.innerBase=()=>innerPair("Prompt U1","Answer A1")+innerPair("MODEL_NEXT: INSTANT","MODEL_NEXT: HIGH");
      document.querySelector("main").innerHTML='<div id="innerPairs">'+innerBase()+'</div><textarea aria-label="Спросить ChatGPT"></textarea>';
    });
    const innerResult=await structurePage.evaluate(()=>({s:PMProResponseWatcher.snapshot(),d:PMProResponseWatcher.diagnose()}));
    assert.equal(innerResult.s.state,"completed",innerResult.d);
    assert.equal(innerResult.s.target,"HIGH");
    assert.match(innerResult.d,/схема=anchors-inner/);
    assert.match(innerResult.d,/внутренние пары=2; внутренние части=2/);
    // Toolbar can share Y with the prompt if the text rectangles and controls
    // are horizontally disjoint. Real intersections remain blocked.
    await structurePage.evaluate(()=>{
      innerPairs.innerHTML=innerBase();
      for(const e of innerPairs.querySelectorAll('button[aria-label="Редактировать сообщение"]')){
        const bar=e.parentElement;const prompt=bar.parentElement.parentElement;
        prompt.style.position="relative";prompt.style.minHeight="62px";
        const p=prompt.querySelector("p");if(p){p.style.width="180px";p.style.margin="0";}
        bar.style.position="absolute";bar.style.left="260px";bar.style.top="0";
      }
    });
    const floated=await structurePage.evaluate(()=>({s:PMProResponseWatcher.snapshot(),d:PMProResponseWatcher.diagnose()}));
    assert.equal(floated.s.state,"completed",floated.d);assert.equal(floated.s.target,"HIGH");
    await structurePage.evaluate(()=>{for(const e of innerPairs.querySelectorAll('button[aria-label="Редактировать сообщение"]'))e.parentElement.style.left="0px";});
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    await structurePage.evaluate(()=>innerPairs.innerHTML=innerBase());
    await structurePage.evaluate(()=>innerPairs.insertAdjacentHTML("beforeend",innerPair("New pending",null)));
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"waiting");
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().source),"structure");
    await structurePage.evaluate(()=>innerPairs.innerHTML=innerBase()+innerPair("New user","MODEL_NEXT: MEDIUM",true));
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    await structurePage.evaluate(()=>innerPairs.innerHTML=innerBase()+innerPair("MODEL_NEXT: INSTANT","No directive"));
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().target),null);
    console.log("PASS: inner assistant body beyond isolated prompt and edit bar, pending user, no user directive");
    // 0.3.4 physical report: message Edit controls disappear altogether
    // and the response can finish before an independently visible new U
    // anchor appears. First learn two fully confirmed rows, then prove the
    // generation gap using a real Stop control scoped to the composer.
    await structurePage.evaluate(()=>{
      innerPairs.innerHTML=innerBase();
      document.querySelector("main textarea").remove();
      document.body.insertAdjacentHTML("beforeend",'<div id="gapComposer" style="position:fixed;bottom:5px;left:8px"><textarea aria-label="Спросить ChatGPT"></textarea><button aria-haspopup="menu">6.2 Sol High</button></div>');
    });
    await structurePage.addScriptTag({path:source});
    await structurePage.evaluate(()=>{
      window.gapObserved=[];window.gapStatus="";
      window.gapWatch=PMProResponseWatcher.watch(t=>gapStatus=t,async(t,g)=>{if(!g())throw Error("stale gap guard");gapObserved.push(t);return "Подтверждено: "+t.toLowerCase();});
      window.hideEdits=()=>{for(const b of innerPairs.querySelectorAll('button[aria-label="Редактировать сообщение"]'))b.hidden=true;};
    });
    assert.equal(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    await structurePage.evaluate(()=>{
      innerPairs.insertAdjacentHTML("beforeend",innerPair("New request",null));
      hideEdits();gapComposer.insertAdjacentHTML("beforeend",'<button id="gapStop" data-testid="stop-button" aria-label="Stop generating">Stop</button>');
    });
    assert.equal(await structurePage.evaluate(()=>PMProModelPicker.modelReadiness().generating),true);
    await structurePage.waitForTimeout(1300);
    assert.deepEqual(await structurePage.evaluate(()=>gapObserved),[]);
    await structurePage.evaluate(()=>{
      const row=innerPairs.lastElementChild.firstElementChild;
      row.firstElementChild.insertAdjacentHTML("beforeend",responseBody("MODEL_NEXT: MEDIUM"));
      row.insertAdjacentHTML("beforeend",responseBar());
      gapComposer.querySelector("textarea").value="Draft must remain";gapStop.remove();
    });
    const recovered=await structurePage.evaluate(()=>({s:PMProResponseWatcher.snapshot(),d:PMProResponseWatcher.diagnose()}));
    assert.equal(recovered.s.state,"completed",recovered.d);
    assert.equal(recovered.s.target,"MEDIUM");
    assert.match(recovered.d,/восстановленные якоря=3/);
    await structurePage.waitForTimeout(1900);
    assert.deepEqual(await structurePage.evaluate(()=>gapObserved),[]);
    await structurePage.evaluate(()=>gapComposer.querySelector("textarea").value="");
    await structurePage.waitForFunction(()=>gapObserved.length===1,null,{timeout:6500});
    assert.deepEqual(await structurePage.evaluate(()=>gapObserved),["MEDIUM"]);
    await structurePage.waitForTimeout(1800);
    assert.deepEqual(await structurePage.evaluate(()=>gapObserved),["MEDIUM"]);
    // Destroyed DOM identities are never used to infer unfamiliar copy-only rows.
    await structurePage.evaluate(()=>{gapWatch.stop();innerPairs.innerHTML=innerPairs.innerHTML;});
    assert.notEqual(await structurePage.evaluate(()=>PMProResponseWatcher.snapshot().state),"completed");
    console.log("PASS: proven user-bar memory, missing anchors during scoped generation, deferred idle selection, no stale repeat or cold copy-only inference");
    await structurePage.close();
    console.log("PASS: role-free toolbar inference, no-rating copy/voice/share and weak-edit alternation, panel integration, streaming/identical/rerender/ambiguity/privacy/open shadow guards");
    const scrollPage=await browser.newPage();
    await scrollPage.route("https://chatgpt.com/**",r=>r.fulfill({contentType:"text/html; charset=utf-8",body:`<!doctype html><html><body style="margin:0;display:flex">
      <aside id="side" style="width:240px;height:500px;overflow:auto"><div style="height:1800px">Side</div></aside>
      <main style="width:800px"><div id="scroller" style="height:400px;overflow-y:auto"><div id="turn" data-message-author-role="assistant" style="height:1300px">Answer</div></div></main>
      </body></html>`}));
    await scrollPage.goto(url);await scrollPage.bringToFront();await scrollPage.addScriptTag({path:path.resolve(__dirname,"../recommendation.js")});await scrollPage.addScriptTag({path:path.resolve(__dirname,"../chat-scroll.js")});
    await scrollPage.evaluate(()=>{window.sc=PMProChatScroll.create((m,on,p)=>{window.scrollNote=m;});if(!sc.start())throw Error("start failed");});
    assert.equal(await scrollPage.evaluate(()=>sc.paused()&&scroller.scrollTop===0),true);
    await scrollPage.waitForTimeout(900);
    assert.equal(await scrollPage.evaluate(()=>scroller.scrollTop),0,"initial idle delay");
    const startRemaining=await scrollPage.evaluate(()=>performance.now());
    await scrollPage.waitForFunction(()=>!sc.paused()&&scroller.scrollTop===scroller.scrollHeight-scroller.clientHeight,null,{timeout:14000});
    assert.ok(await scrollPage.evaluate(t=>performance.now()-t>=8500,startRemaining),"initial 10s delay");
    await scrollPage.evaluate(()=>turn.style.height="1700px");
    await scrollPage.waitForFunction(()=>scroller.scrollTop===scroller.scrollHeight-scroller.clientHeight);
    assert.equal(await scrollPage.evaluate(()=>side.scrollTop),0);
    await scrollPage.mouse.move(500,200);await scrollPage.mouse.wheel(0,-400);
    await scrollPage.waitForFunction(()=>sc.paused());
    const oldTop=await scrollPage.evaluate(()=>scroller.scrollTop);
    await scrollPage.evaluate(()=>turn.style.height="2200px");
    await scrollPage.waitForTimeout(900);
    assert.ok(await scrollPage.evaluate(()=>scroller.scrollTop<scroller.scrollHeight-scroller.clientHeight));
    assert.ok(oldTop>0);
    // A second trusted gesture restarts the full deadline. Keep real elapsed
    // time here; the browser timers and scroll events must interact correctly.
    await scrollPage.waitForTimeout(4500);
    await scrollPage.mouse.wheel(0,-100);
    const resetAt=await scrollPage.evaluate(()=>performance.now());
    await scrollPage.waitForTimeout(5200);
    assert.equal(await scrollPage.evaluate(()=>sc.paused()),true,"deadline must restart");
    assert.ok(await scrollPage.evaluate(()=>scroller.scrollTop<scroller.scrollHeight-scroller.clientHeight));
    await scrollPage.waitForFunction(()=>!sc.paused()&&scroller.scrollTop===scroller.scrollHeight-scroller.clientHeight,null,{timeout:9000});
    assert.ok(await scrollPage.evaluate(t=>performance.now()-t>=9800,resetAt),"no early resume");
    await scrollPage.mouse.wheel(0,-100);
    await scrollPage.waitForFunction(()=>sc.paused());
    await scrollPage.evaluate(()=>sc.jump());
    await scrollPage.waitForFunction(()=>!sc.paused()&&scroller.scrollTop===scroller.scrollHeight-scroller.clientHeight);
    await scrollPage.evaluate(()=>{const d=document.createElement("div");d.id="dialog";d.setAttribute("role","dialog");d.textContent="Model menu";document.body.append(d);turn.style.height="2600px";});
    await scrollPage.waitForTimeout(800);
    assert.ok(await scrollPage.evaluate(()=>scroller.scrollTop<scroller.scrollHeight-scroller.clientHeight));
    await scrollPage.evaluate(()=>document.querySelector("#dialog").remove());
    await scrollPage.waitForFunction(()=>scroller.scrollTop===scroller.scrollHeight-scroller.clientHeight);
    await scrollPage.evaluate(()=>{sc.stop();scroller.scrollTop=0;});
    await scrollPage.waitForTimeout(600);
    assert.equal(await scrollPage.evaluate(()=>!sc.enabled()&&scroller.scrollTop===0),true,"explicit off");
    await scrollPage.evaluate(()=>sc.start());
    await scrollPage.evaluate(()=>history.pushState({},"","/c/another"));
    await scrollPage.waitForFunction(()=>!sc.enabled());
    assert.equal(await scrollPage.evaluate(()=>side.scrollTop),0);
    await scrollPage.close();
    console.log("PASS: chat scroll follows new content, pauses on interaction, resumes after 10s idle/reset, explicit jump/off, respects modal/navigation; no sidebar scroll");
    const updatePage=await browser.newPage();
    const updateHtml=require("node:fs").readFileSync(path.resolve(__dirname,"../update.html"),"utf8").replace(/<script[^>]*><\/script>/g,"").replace(/<link[^>]*>/g,"");
    await updatePage.setContent(updateHtml);
    await updatePage.evaluate(()=>{
      window.permissionGranted=false;window.requests=0;window.reloaded=0;
      window.chrome={runtime:{getManifest:()=>({version:"0.2.0"}),reload:()=>reloaded++},permissions:{request:async()=>permissionGranted}};
      const sha="a".repeat(40),run={id:123,status:"completed",conclusion:"success",event:"pull_request",head_branch:"codex/chrome-model-next-pilot",head_repository:{full_name:"marcostavar24633-cyber/extensions"},path:".github/workflows/chrome-model-pilot.yml",head_sha:sha};
      const manifest={name:"AutoClick Pro — Chrome MODEL_NEXT (pilot)",manifest_version:3,version:"0.2.1"};
      const b64=btoa(String.fromCharCode(...new TextEncoder().encode(JSON.stringify(manifest))));
      window.fetch=async url=>{requests++;return {ok:true,json:async()=>url.includes("/workflows/")?{workflow_runs:[run]}:url.includes("/contents/")?{content:b64,encoding:"base64"}:{artifacts:[{id:456,name:"chrome-model-pilot-unpacked-test-only",expired:false,size_in_bytes:1000}]}};};
    });
    await updatePage.addScriptTag({path:path.resolve(__dirname,"../update-core.js")});
    await updatePage.addScriptTag({path:path.resolve(__dirname,"../update.js")});
    await updatePage.locator("#check").click();await updatePage.waitForFunction(()=>document.querySelector("#status").textContent.includes("не предоставлен"));
    assert.equal(await updatePage.evaluate(()=>requests),0);
    await updatePage.evaluate(()=>permissionGranted=true);
    await updatePage.locator("#check").click();await updatePage.waitForFunction(()=>document.querySelector("#available").textContent==="0.2.1");
    assert.equal(await updatePage.locator("#download").getAttribute("href"),"https://github.com/marcostavar24633-cyber/extensions/actions/runs/123/artifacts/456");
    assert.equal(await updatePage.evaluate(()=>requests),3);
    assert.equal(await updatePage.evaluate(()=>reloaded),0);
    // One-click update: deny permissions, confirm exact folder marker and
    // host version, wait for a completed safe download, and only reload
    // after the native application confirms the exact target version.
    await updatePage.evaluate(()=>{
      const oldFetch=window.fetch;
      window.nativeCalls=[];window.downloadCalls=[];window.installOk=true;window.downloadDanger="safe";
      chrome.runtime.id="a".repeat(32);chrome.runtime.getURL=p=>"https://fixture.test/"+p;
      chrome.runtime.sendNativeMessage=async(host,request)=>{nativeCalls.push({host,request});return request.action==="status"?{ok:true,version:"0.2.0",binding:"b".repeat(32)}:installOk?{ok:true,version:"0.2.1",binding:"b".repeat(32)}:{ok:false,code:"zip-digest"};};
      chrome.downloads={download:async o=>{downloadCalls.push(o);return 42;},search:async()=>[{state:"complete",url:downloadCalls.at(-1).url,filename:"C:/Downloads/AutoClickPro-123-456.zip",danger:downloadDanger,exists:true}]};
      window.fetch=async(url,options)=>{
        if(String(url).includes("autoclick-updater-binding.json"))return {ok:true,json:async()=>({extensionId:chrome.runtime.id,binding:"b".repeat(32)})};
        if(String(url).includes("/artifacts?"))return {ok:true,json:async()=>({artifacts:[{id:456,name:"chrome-model-pilot-unpacked-test-only",expired:false,size_in_bytes:1000,digest:"sha256:"+"a".repeat(64)}]})};
        return oldFetch(url,options);
      };
      permissionGranted=false;
    });
    await updatePage.locator("#auto").click();await updatePage.waitForFunction(()=>document.querySelector("#status").textContent.includes("не предоставлены"));
    assert.equal(await updatePage.evaluate(()=>nativeCalls.length),0);
    await updatePage.evaluate(()=>{permissionGranted=true;downloadDanger="dangerous";});
    await updatePage.locator("#auto").click();await updatePage.waitForFunction(()=>document.querySelector("#status").textContent.includes("не подтвердил безопасное"));
    assert.equal(await updatePage.evaluate(()=>nativeCalls.filter(x=>x.request.action==="install").length),0);
    await updatePage.evaluate(()=>{downloadDanger="safe";installOk=false;});
    await updatePage.locator("#auto").click();await updatePage.waitForFunction(()=>document.querySelector("#status").textContent.includes("Контрольная сумма"));
    assert.equal(await updatePage.evaluate(()=>reloaded),0);
    await updatePage.evaluate(()=>installOk=true);
    await updatePage.locator("#auto").click();await updatePage.waitForFunction(()=>reloaded===1);
    assert.equal(await updatePage.evaluate(()=>nativeCalls.at(-1).request.artifactId),456);
    assert.equal(await updatePage.evaluate(()=>nativeCalls.at(-1).host),"com.autoclickpro.chrome_updater");
    await updatePage.close();
    console.log("PASS: manual update, native binding, safe download, integrity refusal, reload only on confirmed installation");
    console.log("PASS: panel input isolation, trusted explicit direct choices, no send clicks");
    console.log(`PASS: ${count} fixture cases; no send clicks`);
  } finally { await browser.close(); }
})().catch(err=>{console.error(err);process.exitCode=1;});
