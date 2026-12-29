/* Offline prebuild regression matrix. No real account, network, or clicks. */
const assert = require("node:assert/strict");
const path = require("node:path");
const { chromium } = require("playwright");

const url = "https://chatgpt.com/c/12345678-1234-1234-1234-123456789abc";
const button = name => '<button aria-label="' + name + '"><svg width="16" height="16"></svg></button>';
const deepUser = text => '<div><div><div><div><div><div><p>' + text + '</p><div><div>' +
  button("Скопировать сообщение") + button("Редактировать сообщение") + button("UNKNOWN_USER_ACTION") +
  '</div></div></div></div></div></div></div></div>';
const responseBar = () => '<div><div>' + button("Скопировать ответ") + button("Оценить ответ") +
  button("Озвучить ответ") + button("Поделиться ответом") + button("UNKNOWN_RESPONSE_ACTION") + '</div></div>';
const pair = (q, a) => '<div><div><div>' + deepUser(q) + button("UNKNOWN_USER_EXTRA") +
  '<div><p>' + a + '</p></div></div>' + responseBar() + '</div></div>';
// Synthetic text only; deliberately no stable role/turn attributes.
const html = '<!doctype html><html><head><meta charset="utf-8"></head><body><main><div id="innerPairs">' +
  pair("Private fixture prompt", "Answer A1") + pair("Second prompt", "Answer A2") +
  pair("MODEL_NEXT: INSTANT", "MODEL_NEXT: HIGH") +
  '</div><textarea aria-label="Спросить ChatGPT"></textarea></main></body></html>';
const scripts = ["recommendation.js", "response-watcher.js"];
(async () => {
  const launch = { args: ["--no-sandbox"] };
  if (process.env.CHROMIUM_PATH) launch.executablePath = process.env.CHROMIUM_PATH;
  const browser = await chromium.launch(launch);
  let checked = 0;
  try {
    for (const width of [640, 900, 1440]) {
      for (const zoom of [0.8, 1, 1.25, 1.5]) {
        const label = width + "px @ CSS zoom " + zoom;
        const page = await browser.newPage({ viewport: { width, height: 900 } });
        try {
          await page.route("**/*", route => route.request().url() === url
            ? route.fulfill({ contentType: "text/html; charset=utf-8", body: html })
            : route.abort());
          await page.goto(url);
          await page.bringToFront();
          for (const file of scripts) await page.addScriptTag({ path: path.resolve(__dirname, "..", file) });
          await page.evaluate(z => {
            document.body.style.zoom = String(z);
            window.clickCount = 0;
            // Synthetic verified composer; actual picker contract tested separately.
            window.fixtureComposer=document.querySelector("textarea");
            globalThis.PMProModelPicker={modelReadiness:()=>({ready:true,generating:false,idleControl:"send",composerNode:window.fixtureComposer})};
            document.addEventListener("click", () => window.clickCount++, true);
            for (const e of innerPairs.querySelectorAll('button[aria-label="Редактировать сообщение"]')) {
              const bar = e.parentElement, prompt = bar.parentElement.parentElement;
              prompt.style.position = "relative";
              prompt.style.minHeight = "62px";
              const p = prompt.querySelector("p");
              p.style.width = "180px";
              p.style.margin = "0";
              bar.style.position = "absolute";
              bar.style.left = "260px";
              bar.style.top = "0";
            }
          }, zoom);
          const snapshot = () => page.evaluate(() => ({
            state: PMProResponseWatcher.snapshot().state,
            target: PMProResponseWatcher.snapshot().target ?? null,
            diagnostic: PMProResponseWatcher.diagnose(),
            clicks: window.clickCount
          }));
          let result = await snapshot();
          assert.equal(result.state, "completed", label + "\n" + result.diagnostic);
          assert.equal(result.target, "HIGH", label);
          assert.match(result.diagnostic, /схема=anchors-inner/, label);
          assert.doesNotMatch(result.diagnostic, /Private fixture prompt|UNKNOWN_USER_ACTION/, label);
          assert.equal(result.clicks, 0, label);
          checked++;
          // A full text-node range includes preserved spaces. Prove that the
          // button intersects the full range but NOT the non-whitespace text.
          const whitespaceFixture = await page.evaluate(() => {
            const bar = innerPairs.querySelector('button[aria-label="Редактировать сообщение"]').parentElement;
            const p = bar.parentElement.parentElement.querySelector("p");
            window.savedPrompt = p.textContent;
            p.textContent = "Prompt" + " ".repeat(30);
            p.style.whiteSpace = "pre";
            p.style.fontFamily = "monospace";
            p.style.fontSize = "16px";
            bar.style.left = "100px";
            const range = document.createRange(), node = p.firstChild;
            const intersects = (t,b) => Math.min(t.bottom,b.bottom)-Math.max(t.top,b.top)>1 &&
              Math.min(t.right,b.right)-Math.max(t.left,b.left)>1;
            const boxes = [...bar.querySelectorAll("button")].slice(0,2).map(b=>b.getBoundingClientRect());
            range.selectNodeContents(node);
            const full = [...range.getClientRects()].some(t=>boxes.some(b=>intersects(t,b)));
            range.setStart(node,0); range.setEnd(node,6);
            const ink = [...range.getClientRects()].some(t=>boxes.some(b=>intersects(t,b)));
            return {full,ink};
          });
          assert.deepEqual(whitespaceFixture, {full:true,ink:false}, label + " invalid whitespace fixture");
          result = await snapshot();
          assert.equal(result.state, "completed", label + " whitespace-only intersection\n" + result.diagnostic);
          assert.match(result.diagnostic, /пересечение: пробелы=1, текст=0, не подтверждено=0/, label);
          assert.equal(result.target, "HIGH", label);
          assert.equal(result.clicks, 0, label);
          checked++;
          await page.evaluate(() => {
            const bar = innerPairs.querySelector('button[aria-label="Редактировать сообщение"]').parentElement;
            const p = bar.parentElement.parentElement.querySelector("p");
            p.textContent = window.savedPrompt;
            p.style.whiteSpace = "";
            p.style.fontFamily = "";
            p.style.fontSize = "";
            bar.style.left = "260px";
          });
          // Introduce a real overlap in precisely ONE of the three message rows.
          // Refusal is correct, not success: don't read or act on an ambiguous transcript.
          await page.evaluate(() => innerPairs.querySelector('button[aria-label="Редактировать сообщение"]').parentElement.style.left = "0px");
          result = await snapshot();
          assert.notEqual(result.state, "completed", label + "\n" + result.diagnostic);
          assert.equal(result.target, null, label);
          assert.match(result.diagnostic, /anchor-inner-user-overlap/, label);
          assert.match(result.diagnostic, /пересечение: пробелы=0, текст=1, не подтверждено=0/, label);
          assert.equal(result.clicks, 0, label);
          checked++;
          // Reflow the bar back without navigation or manual calibration.
          await page.evaluate(() => innerPairs.querySelector('button[aria-label="Редактировать сообщение"]').parentElement.style.left = "260px");
          result = await snapshot();
          assert.equal(result.state, "completed", label + "\n" + result.diagnostic);
          assert.equal(result.target, "HIGH", label);
          assert.equal(result.clicks, 0, label);
          checked++;
          // Reproduce the physical UAUUAUA diagnostic: one isolated user row
          // without a response between independently confirmed pairs.
          await page.evaluate(markup => {
            innerPairs.children[1].insertAdjacentHTML("beforebegin", markup);
          }, '<div id="orphanFixture">'+deepUser("MODEL_NEXT: INSTANT")+'</div>');
          // Right-aligned colored bubble is only corroboration, not a role.
          await page.evaluate(() => {
            const p=orphanFixture.querySelector("p");
            p.style.cssText="width:180px;margin-left:auto;background:rgb(38,100,210);border-radius:12px;padding:4px";
          });
          result = await snapshot();
          assert.match(result.diagnostic, /порядок=UAUUAUA/, label);
          assert.match(result.diagnostic, /отдельные U=1; визуально справа=[1-4]; цветное облако=1/, label);
          assert.equal(result.state, "completed", label + " historical standalone user\n" + result.diagnostic);
          assert.equal(result.target, "HIGH", label + " do not read the orphan user's directive");
          assert.equal(result.clicks, 0, label);
          checked++;
          // A second unexplained text branch in that row is not a proven
          // user-only row, even if it carries a plausible model directive.
          await page.evaluate(() => orphanFixture.insertAdjacentHTML("beforeend", '<div id="unprovenFixture"><p>MODEL_NEXT: STOP</p></div>'));
          result = await snapshot();
          assert.notEqual(result.state, "completed", label + " unproven sibling\n" + result.diagnostic);
          assert.equal(result.target, null, label);
          assert.equal(result.clicks, 0, label);
          checked++;
          await page.evaluate(() => {unprovenFixture.remove();orphanFixture.querySelector("p").removeAttribute("style");});
          // Consecutive user anchors within the SAME row must remain invalid.
          await page.evaluate(() => innerPairs.children[2].prepend(orphanFixture));
          result = await snapshot();
          assert.notEqual(result.state, "completed", label + " duplicate in same row\n" + result.diagnostic);
          assert.equal(result.target, null, label);
          assert.equal(result.clicks, 0, label);
          checked++;
          await page.evaluate(() => {innerPairs.children[1].before(orphanFixture);});
          // A trailing user-only message must wait, never read an older reply.
          await page.evaluate(markup => innerPairs.insertAdjacentHTML("beforeend", markup),
            '<div id="pendingFixture">'+deepUser("MODEL_NEXT: STOP")+'</div>');
          result = await snapshot();
          assert.equal(result.state, "waiting", label + " pending user\n" + result.diagnostic);
          assert.equal(result.target, null, label);
          assert.equal(result.clicks, 0, label);
          checked++;
          await page.evaluate(() => pendingFixture.remove());
          result = await snapshot();
          assert.equal(result.state, "completed", label + " recovered history\n" + result.diagnostic);
          assert.equal(result.target, "HIGH", label);
          assert.equal(result.clicks, 0, label);
          checked++;
          // A fresh DOM has lost the old Edit controls, but the latest TWO
          // pairs still have independently verified exact action bars.
          // Never resurrect the old request from page-lifetime memory.
          await page.evaluate(markup => {
            window.resetLatestFixture=()=>{
              const old=document.getElementById("innerPairs"),fresh=old.cloneNode(false);
              fresh.innerHTML=markup;old.replaceWith(fresh);
              for(const e of fresh.querySelectorAll('button[aria-label="Редактировать сообщение"]')){
                const bar=e.parentElement,prompt=bar.parentElement.parentElement,p=prompt.querySelector("p");
                prompt.style.cssText="position:relative;min-height:62px";
                p.style.cssText="width:180px;margin:0";
                bar.style.cssText="position:absolute;left:260px;top:0";
              }
              fresh.firstElementChild.querySelector('button[aria-label="Редактировать сообщение"]').remove();
            };
            resetLatestFixture();
          }, pair("Historical prompt", "MODEL_NEXT: STOP")+pair("Second prompt", "Earlier reply")+pair("MODEL_NEXT: INSTANT", "MODEL_NEXT: HIGH"));
          result=await snapshot();
          assert.match(result.diagnostic,/порядок=AUAUA/,label);
          assert.equal(result.state,"completed",label+" latest independent answer\n"+result.diagnostic);
          assert.match(result.diagnostic,/схема=anchors-latest-inner/,label);
          assert.match(result.diagnostic,/старые A без чтения=1/,label);
          assert.equal(result.target,"HIGH",label+" no old STOP or user's INSTANT");
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>[...innerPairs.lastElementChild.querySelectorAll("p")].at(-1).textContent="Plain reply");
          result=await snapshot();
          assert.equal(result.state,"completed",label+" no directive");
          assert.equal(result.target,null,label+" no old/user fallback");
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>[...innerPairs.lastElementChild.querySelectorAll("p")].at(-1).outerHTML="<blockquote>MODEL_NEXT: HIGH</blockquote>");
          result=await snapshot();
          assert.equal(result.target,null,label+" quoted directive");
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>{resetLatestFixture();innerPairs.insertAdjacentHTML("beforeend","<div><p>Unknown trailing message MODEL_NEXT: STOP</p></div>");});
          result=await snapshot();
          assert.notEqual(result.state,"completed",label+" unknown tail");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(markup=>{resetLatestFixture();innerPairs.insertAdjacentHTML("beforeend",markup);},
            '<div>'+deepUser("New pending request MODEL_NEXT: STOP")+'</div>');
          result=await snapshot();
          assert.equal(result.state,"waiting",label+" latest pending user");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>{
            resetLatestFixture();
            const bar=innerPairs.firstElementChild.querySelector('button[aria-label="Скопировать ответ"]').parentElement;
            const wrapper=document.createElement("div");bar.before(wrapper);wrapper.append(bar);
          });
          result=await snapshot();
          assert.notEqual(result.state,"completed",label+" mismatched historical assistant path");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>{
            resetLatestFixture();
            innerPairs.lastElementChild.querySelector('button[aria-label="Редактировать сообщение"]').remove();
          });
          result=await snapshot();
          assert.notEqual(result.state,"completed",label+" last assistant without verified user");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>{resetLatestFixture();for(const b of innerPairs.querySelectorAll('button[aria-label="Редактировать сообщение"]'))b.remove();});
          result=await snapshot();
          assert.notEqual(result.state,"completed",label+" all A-only cold history");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(markup=>{resetLatestFixture();document.querySelector("main").insertAdjacentHTML("afterbegin",'<div>'+markup+'</div>');},
            pair("Competing user", "MODEL_NEXT: MEDIUM")+pair("Competing user", "MODEL_NEXT: STOP"));
          result=await snapshot();
          assert.notEqual(result.state,"completed",label+" competing transcript");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          // No user role attributes, Edit or user Copy. Only the assistant
          // panel and a repeated local body boundary in each independent row.
          const directPair=(q,a,bar)=>'<div><div><div><div><p>'+q+'</p><button aria-label="UNKNOWN_PROMPT_CONTROL"></button></div><div><p>'+a+'</p></div></div><div><div>'+bar+'</div></div></div></div>';
          const directBar1=button("Оценить ответ"),directBar2=button("Скопировать ответ")+button("Озвучить ответ");
          const directMarkup=bar=>directPair("MODEL_NEXT: STOP","Old reply",bar)+directPair("MODEL_NEXT: INSTANT","MODEL_NEXT: HIGH",bar);
          const direct=()=>page.evaluate(()=>{
            const s=(PMProResponseWatcher.latestSnapshot||PMProResponseWatcher.snapshot)();
            return {state:s.state,target:s.target??null,source:s.source,reason:s.reason,discovery:s.discovery,clicks:window.clickCount};
          });
          await page.evaluate(markup=>{
            document.querySelector("main").firstElementChild.remove();
            window.setDirectFixture=html=>{const old=innerPairs,n=old.cloneNode(false);n.innerHTML=html;old.replaceWith(n);};
            setDirectFixture(markup);
          },directMarkup(directBar1));
          result=await direct();
          assert.equal(result.state,"completed",label+" rating-only independent reader "+JSON.stringify(result));
          assert.equal(result.source,"assistant-only",label);
          assert.equal(result.target,"HIGH",label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(markup=>setDirectFixture(markup),directMarkup(directBar2));
          result=await direct();
          assert.equal(result.state,"completed",label+" copy+voice independent reader "+JSON.stringify(result));
          assert.equal(result.target,"HIGH",label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(markup=>setDirectFixture(markup),directMarkup(button("Озвучить текст")));
          result=await direct();assert.equal(result.state,"completed",label+" one voice anchor per response "+JSON.stringify(result));assert.equal(result.target,"HIGH",label);assert.equal(result.clicks,0,label);assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/якорь=voice/,label);checked++;
          // Voice anchor must be the final confirmed row before the editor.
          await page.evaluate(()=>innerPairs.before(fixtureComposer));
          result=await direct();assert.equal(result.reason,"assistant-voice-not-before-composer",label);assert.equal(result.target,null,label);checked++;
          await page.evaluate(()=>innerPairs.after(fixtureComposer));
          result=await direct();assert.equal(result.target,"HIGH",label+" last voice above editor");checked++;
          await page.evaluate(()=>{window.savedComposer=fixtureComposer;fixtureComposer=null;});
          result=await direct();assert.equal(result.reason,"assistant-voice-not-before-composer",label);assert.equal(result.target,null,label);checked++;
          await page.evaluate(()=>{fixtureComposer=savedComposer;});
          await page.evaluate(markup=>setDirectFixture(markup),directMarkup(directBar2));
          // Exact non-conversation chrome outside the assistant-panel
          // container must not mask a locally verified current answer.
          await page.evaluate(()=>{
            innerPairs.insertAdjacentHTML("beforebegin",'<header id="externalHeader">ChatGPT</header>');
            innerPairs.insertAdjacentHTML("afterend",'<footer id="externalFooter">ChatGPT can make mistakes. Check important info.</footer>');
          });
          result=await direct();
          assert.equal(result.state,"completed",label+" known static external landmarks "+JSON.stringify(result));
          assert.equal(result.target,"HIGH",label);
          assert.equal(result.clicks,0,label);
          checked++;
          // Unknown text cannot be treated as UI chrome even in a footer.
          await page.evaluate(()=>{externalFooter.textContent="Private external sample 778899";});
          result=await direct();
          assert.equal(result.reason,"assistant-external-content",label);
          assert.equal(result.target,null,label);
          const externalDiag=await page.evaluate(()=>PMProResponseWatcher.diagnose(true));
          assert.match(externalDiag,/внешний блок: .*позиция=after.*тип=footer/,label);
          assert.doesNotMatch(externalDiag,/Private external sample|778899|externalFooter/,label);
          checked++;
          await page.evaluate(()=>{externalFooter.textContent="ChatGPT can make mistakes. Check important info.";externalFooter.insertAdjacentHTML("beforeend",'<button aria-label="Оценить ответ">x</button>');});
          result=await direct();
          assert.equal(result.target,null,label+" external action control is not chrome");
          checked++;
          await page.evaluate(()=>{externalFooter.innerHTML='ChatGPT can make mistakes. Check important info.<span hidden>MODEL_NEXT: STOP</span>';});
          result=await direct();
          assert.equal(result.target,null,label+" hidden directive outside conversation");
          checked++;
          await page.evaluate(()=>{externalFooter.innerHTML='ChatGPT can make mistakes. Check important info.<iframe title="unknown" src="about:blank"></iframe>';});
          result=await direct();
          assert.equal(result.target,null,label+" external iframe remains unsafe");
          checked++;
          await page.evaluate(()=>{externalHeader.remove();externalFooter.remove();innerPairs.insertAdjacentHTML("afterend",'<div id="externalUnknown" role="contentinfo">New external message</div>');});
          result=await direct();
          assert.equal(result.target,null,label+" unknown contentinfo remains unsafe");
          checked++;
          await page.evaluate(()=>externalUnknown.remove());
          result=await direct();
          assert.equal(result.state,"completed",label+" recover after external removal");
          assert.equal(result.target,"HIGH",label);
          assert.equal(result.clicks,0,label);
          checked++;
          // Physical 0.4.5: four assistant bars, a header 23 ancestors
          // above the transcript, four icon controls, no response text.
          // Only positively identified navigation controls are excluded.
          await page.evaluate(markup=>{
            setDirectFixture(markup);
            const first=innerPairs;let outer=first;
            for(let i=0;i<22;i++){const wrap=document.createElement("div");outer.before(wrap);wrap.append(outer);outer=wrap;}
            outer.id="headerFixtureOuter";
            outer.insertAdjacentHTML("beforebegin",'<header id="interactiveHeaderFixture"><button aria-label="Open sidebar"><svg width="16" height="16"><path d="M1 1L12 12"/></svg></button><button aria-label="Choose model"><svg width="16" height="16"></svg></button><button aria-label="Share chat"><svg width="16" height="16"></svg></button><button aria-label="Conversation options"><svg width="16" height="16"></svg></button></header>');
          },directPair("first","First answer",directBar1)+directPair("second","Second answer",directBar1)+directPair("third","Third answer",directBar1)+directPair("last","MODEL_NEXT: HIGH",directBar1));
          result=await direct();
          assert.equal(result.state,"completed",label+" deep recognized header "+JSON.stringify(result));
          assert.equal(result.target,"HIGH",label);
          assert.equal(result.clicks,0,label);
          assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/шапок=1/,label);
          checked++;
          await page.evaluate(()=>{interactiveHeaderFixture.firstElementChild.hidden=true;});
          result=await direct();assert.equal(result.target,"HIGH",label+" responsive hidden header icon");assert.equal(result.clicks,0,label);checked++;
          await page.evaluate(()=>{const b=interactiveHeaderFixture.firstElementChild;b.hidden=false;const w=document.createElement("div");w.setAttribute("role","button");b.before(w);w.append(b);});
          result=await direct();assert.equal(result.target,"HIGH",label+" redundant non-focusable role wrapper");checked++;
          await page.evaluate(()=>{const w=interactiveHeaderFixture.firstElementChild,b=w.firstElementChild;w.before(b);w.remove();});
          await page.evaluate(()=>interactiveHeaderFixture.lastElementChild.setAttribute("aria-label","Private unrelated label 23456"));
          result=await direct();
          assert.equal(result.reason,"assistant-external-content",label);
          assert.equal(result.target,null,label);
          const headerDiag=await page.evaluate(()=>PMProResponseWatcher.diagnose(true));
          assert.match(headerDiag,/шапка-отказ=header-unknown-control/,label);
          assert.doesNotMatch(headerDiag,/Private unrelated label|23456|interactiveHeaderFixture/,label);
          checked++;
          await page.evaluate(()=>interactiveHeaderFixture.lastElementChild.setAttribute("aria-label","Оценить ответ"));
          result=await direct();assert.equal(result.target,null,label+" assistant action not navigation");checked++;
          await page.evaluate(()=>{interactiveHeaderFixture.lastElementChild.setAttribute("aria-label","Conversation options");interactiveHeaderFixture.insertAdjacentHTML("beforeend",'<span hidden>MODEL_NEXT: STOP</span>');});
          result=await direct();assert.equal(result.target,null,label+" hidden external directive");checked++;
          await page.evaluate(()=>{interactiveHeaderFixture.lastElementChild.remove();interactiveHeaderFixture.style.cssText="position:absolute;top:0;left:0;width:100%;height:1000px";});
          result=await direct();assert.equal(result.target,null,label+" overlapping header");checked++;
          await page.evaluate(()=>{interactiveHeaderFixture.style.cssText="";headerFixtureOuter.after(interactiveHeaderFixture);});
          result=await direct();assert.equal(result.target,null,label+" header after transcript");checked++;
          await page.evaluate(()=>{headerFixtureOuter.before(interactiveHeaderFixture);interactiveHeaderFixture.insertAdjacentHTML("beforeend",'<iframe src="about:blank"></iframe>');});
          result=await direct();assert.equal(result.target,null,label+" embedded header content");checked++;
          await page.evaluate(()=>{interactiveHeaderFixture.lastElementChild.remove();interactiveHeaderFixture.remove();headerFixtureOuter.before(innerPairs);headerFixtureOuter.remove();});
          result=await direct();assert.equal(result.state,"completed",label+" restore after header");assert.equal(result.target,"HIGH",label);assert.equal(result.clicks,0,label);checked++;
          // Physical 0.4.3: an anonymous media-only sibling at ancestor
          // level 3 before three assistant panels. The former external-media
          // guard rejects this whole transcript even though the latest body
          // and completion bar are independently verified.
          const visualSvg='<div id="priorVisual"><span><svg aria-hidden="true" width="24" height="24"><path d="M1 1L12 12"/></svg></span></div>';
          await page.evaluate(({markup,svg})=>{
            setDirectFixture(markup);
            const main=document.querySelector("main"),a=document.createElement("div"),b=document.createElement("div");
            a.id="visualL1";b.id="visualL2";innerPairs.before(b);b.append(a);a.append(innerPairs);
            b.insertAdjacentHTML("beforebegin",svg);
          },{markup:directPair("Past request","Past answer",directBar2)+directMarkup(directBar2),svg:visualSvg});
          result=await direct();
          assert.equal(result.state,"completed",label+" prior SVG at third ancestor "+JSON.stringify(result));
          assert.equal(result.target,"HIGH",label);
          assert.equal(result.source,"assistant-only",label);
          const visualDiag=await page.evaluate(()=>PMProResponseWatcher.diagnose(true));
          assert.match(visualDiag,/количество=3; причина=ok;.*визуальных до ответа=1/,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>priorVisual.innerHTML='<img width="24" height="24" alt="" src="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7">');
          result=await direct();
          assert.equal(result.state,"completed",label+" prior static image");
          assert.equal(result.target,"HIGH",label);
          checked++;
          // The same visual markup after the transcript is still unknown
          // content; it may be a pending input or an unfinished answer.
          await page.evaluate(()=>visualL2.after(priorVisual));
          result=await direct();
          assert.equal(result.reason,"assistant-external-content",label);
          assert.equal(result.target,null,label);
          const mediaDiag=await page.evaluate(()=>PMProResponseWatcher.diagnose(true));
          assert.match(mediaDiag,/уровень=3; позиция=after.*медиа-типы=img/,label);
          assert.doesNotMatch(mediaDiag,/priorVisual|data:image|R0lGOD/,label);
          checked++;
          await page.evaluate(()=>{visualL2.before(priorVisual);priorVisual.style.cssText="position:absolute;top:0;left:0;width:100%;height:1000px";});
          result=await direct();
          assert.equal(result.target,null,label+" overlapping visual prefix");
          assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/выше последнего=0/,label);
          checked++;
          await page.evaluate(()=>{priorVisual.style.cssText="";priorVisual.innerHTML='<img width="24" height="24" alt=""><span hidden>MODEL_NEXT: STOP</span>';});
          result=await direct();
          assert.equal(result.target,null,label+" hidden text is not visual-only");
          checked++;
          // 0.4.4 real blocker was SVG, above the last row, with no
          // exposed content/actions/turn markers. Reproduce independently
          // plausible old refusals: sprite size, filters, ordinary SVG
          // metadata, and neutral wrapping. Never read SVG metadata as reply.
          await page.evaluate(()=>{
            priorVisual.innerHTML='<section><span><svg aria-hidden="true" width="24" height="24"><title>Decorative icon</title><desc>Static graphic</desc><style>.fixture-never-match { fill: black; }</style><defs><filter id="fixtureFilter"><feGaussianBlur stdDeviation="1"/><feDropShadow dx="1" dy="1"/></filter><symbol id="fixtureSprite" role="graphics-symbol" viewBox="0 0 24 24">'+
              '<path d="M1 1L12 12"/>'.repeat(1600)+'</symbol></defs><use href="#fixtureSprite"/></svg></span></section>';
          });
          result=await direct();
          assert.equal(result.state,"completed",label+" large static SVG sprite + filters and metadata "+JSON.stringify(result));
          assert.equal(result.target,"HIGH",label);
          assert.equal(result.clicks,0,label);
          assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/визуальных до ответа=1/,label);
          checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<figure><p><svg role="graphics-document" width="24" height="24"><title>Icon title</title><desc>Icon description</desc><metadata>Source metadata</metadata><path d="M1 1L12 12"/></svg></p></figure>';});
          result=await direct();
          assert.equal(result.state,"completed",label+" non-rendered SVG descriptive metadata");
          assert.equal(result.target,"HIGH",label);
          checked++;
          // The extension still refuses text anywhere outside SVG metadata,
          // including a hidden text node in an otherwise decorative block.
          await page.evaluate(()=>{priorVisual.innerHTML='<svg aria-hidden="true" width="24" height="24"><text>Private SVG content 73192</text></svg>';});
          result=await direct();
          assert.equal(result.target,null,label+" SVG text not decorative");
          let visualReason=await page.evaluate(()=>PMProResponseWatcher.diagnose(true));
          assert.match(visualReason,/визуальный-отказ=visual-text; узлов=/,label);
          assert.doesNotMatch(visualReason,/Private SVG content|73192/,label);
          checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<svg aria-hidden="true" width="24" height="24"><title>MODEL_NEXT: STOP</title><path d="M1 1L12 12"/></svg>';});
          result=await direct();
          assert.equal(result.target,null,label+" metadata directive refused");
          assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/визуальный-отказ=visual-directive/,label);
          checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<svg width="24" height="24"><path d="M1 1L12 12"/></svg><span hidden>Private hidden words</span>';});
          result=await direct();
          assert.equal(result.target,null,label+" hidden HTML text remains refused");
          assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/визуальный-отказ=visual-text/,label);
          checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<svg width="24" height="24"><animate attributeName="opacity" values="1;0" dur="1s"/><path d="M1 1L12 12"/></svg>';});
          result=await direct();
          assert.equal(result.target,null,label+" active SVG element refused");
          assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/визуальный-отказ=visual-svg-element/,label);
          checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<svg width="24" height="24" role="status"><path d="M1 1L12 12"/></svg>';});
          result=await direct();
          assert.equal(result.target,null,label+" status role not decoration");
          assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/визуальный-отказ=visual-role/,label);
          checked++;
          // Actual 0.4.6 reports level-3 seven-node visual-role refusal.
          // Neutral group/figure roles and safe fallback role lists are
          // accepted only on an otherwise static SVG-only prefix.
          await page.evaluate(()=>{priorVisual.setAttribute("role","group");priorVisual.innerHTML='<span role="generic"><svg role="graphics-symbol img" width="24" height="24"><g role="group"><path d="M1 1L12 12"/><path d="M2 2L8 8"/></g></svg></span>';});
          result=await direct();assert.equal(result.state,"completed",label+" group and safe fallback roles "+JSON.stringify(result));assert.equal(result.target,"HIGH",label);assert.equal(result.clicks,0,label);checked++;
          await page.evaluate(()=>{priorVisual.setAttribute("role","figure");});
          result=await direct();assert.equal(result.target,"HIGH",label+" figure role");checked++;
          await page.evaluate(()=>{priorVisual.querySelector("g").setAttribute("role","progressbar");});
          result=await direct();assert.equal(result.target,null,label+" progressbar refused");
          assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/визуальная-роль=progressbar; узел-роли=svg/,label);checked++;
          await page.evaluate(()=>{priorVisual.querySelector("g").setAttribute("role","group mystery-private-role-24680");});
          result=await direct();assert.equal(result.target,null,label+" unknown fallback role refused");
          const roleDiag=await page.evaluate(()=>PMProResponseWatcher.diagnose(true));
          assert.match(roleDiag,/визуальная-роль=other; узел-роли=svg/,label);assert.doesNotMatch(roleDiag,/mystery-private-role|24680/,label);checked++;
          await page.evaluate(()=>{priorVisual.querySelector("g").setAttribute("role","group");priorVisual.setAttribute("aria-live","polite");});
          result=await direct();assert.equal(result.target,null,label+" live group refused");assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/визуальный-отказ=visual-live/,label);checked++;
          await page.evaluate(()=>{priorVisual.removeAttribute("aria-live");priorVisual.setAttribute("aria-busy","true");});
          result=await direct();assert.equal(result.target,null,label+" busy group refused");checked++;
          await page.evaluate(()=>{priorVisual.removeAttribute("aria-busy");priorVisual.setAttribute("role","status");priorVisual.insertAdjacentHTML("afterend",'<div id="secondBlock"><svg width="24" height="24" role="progressbar"><path d="M1 1L12 12"/></svg></div>');});
          result=await direct();assert.equal(result.target,null,label+" multiple blockers refused");
          const multiDiag=await page.evaluate(()=>PMProResponseWatcher.diagnose(true));
          assert.match(multiDiag,/визуальная-роль=status; узел-роли=html/,label);
          assert.match(multiDiag,/Дополнительные внешние блоки: .*visual-role\/progressbar\/svg/,label);checked++;
          await page.evaluate(()=>{secondBlock.remove();priorVisual.removeAttribute("role");});
          await page.evaluate(()=>{priorVisual.innerHTML='<div role="status"><span><svg width="24" height="24"><g><path d="M1 1L12 12"/><path d="M2 2L8 8"/></g></svg></span></div>';});
          result=await direct();assert.equal(result.target,"HIGH",label+" tiny empty prior status");assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/пустых статусов=1/,label);checked++;
          await page.evaluate(()=>priorVisual.querySelector('[role=status]').setAttribute("aria-label","Loading"));
          result=await direct();assert.equal(result.target,null,label+" labeled status refused");checked++;
          await page.evaluate(()=>{priorVisual.querySelector('[role=status]').removeAttribute("aria-label");priorVisual.querySelector("svg").animate([{opacity:1},{opacity:0}],{duration:1000,iterations:Infinity});});
          result=await direct();assert.equal(result.target,null,label+" animated status refused");checked++;
          await page.evaluate(()=>{priorVisual.getAnimations({subtree:true}).forEach(a=>a.cancel());priorVisual.querySelector('[role=status]').setAttribute("aria-busy","true");});
          result=await direct();assert.equal(result.target,null,label+" busy status refused");checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<svg width="24" height="24"><defs>'+'<path d="M1 1L12 12"/>'.repeat(8200)+'</defs></svg>';});
          result=await direct();
          assert.equal(result.target,null,label+" bounded sprite budget");
          assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/визуальный-отказ=visual-budget; узлов=8193/,label);
          checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<svg width="24" height="24" tabindex="0"><path d="M1 1L12 12"/></svg>';});
          result=await direct();
          assert.equal(result.target,null,label+" interactive visual prefix refused");
          checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<svg width="24" height="24"><foreignObject width="20" height="20"><div></div></foreignObject></svg>';});
          result=await direct();
          assert.equal(result.target,null,label+" SVG foreignObject refused");
          checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<iframe title="Private media 246810" width="24" height="24" src="about:blank"></iframe>';});
          result=await direct();
          assert.equal(result.target,null,label+" earlier iframe not static visual");
          const iframeDiag=await page.evaluate(()=>PMProResponseWatcher.diagnose(true));
          assert.match(iframeDiag,/медиа-типы=iframe/,label);
          assert.doesNotMatch(iframeDiag,/Private media|246810|about:blank/,label);
          checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<svg width="24" height="24" onclick="void(0)"><path d="M1 1L12 12"/></svg>';});
          result=await direct();
          assert.equal(result.target,null,label+" inline interactive handler refused");
          checked++;
          await page.evaluate(()=>{priorVisual.innerHTML='<svg width="24" height="24"><path d="M1 1L12 12"/></svg>';priorVisual.setAttribute("data-message-author-role","user");});
          result=await direct();
          assert.equal(result.target,null,label+" earlier visual with message role is not decoration");
          checked++;
          await page.evaluate(()=>{priorVisual.remove();visualL2.before(innerPairs);visualL2.remove();});
          result=await direct();
          assert.equal(result.state,"completed",label+" restore after visual prefix");
          assert.equal(result.target,"HIGH",label);
          checked++;
          await page.evaluate(()=>[...innerPairs.lastElementChild.querySelectorAll("p")].at(-1).textContent="No directive");
          result=await direct();
          assert.equal(result.state,"completed",label+" no directive");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>[...innerPairs.lastElementChild.querySelectorAll("p")].at(-1).outerHTML="<blockquote>MODEL_NEXT: HIGH</blockquote>");
          result=await direct();
          assert.equal(result.target,null,label+" quote");
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(markup=>{setDirectFixture(markup);innerPairs.insertAdjacentHTML("beforeend","<div><p>New unverified message MODEL_NEXT: STOP</p></div>");},directMarkup(directBar1));
          result=await direct();
          assert.notEqual(result.state,"completed",label+" trailing user or streaming body");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(markup=>{setDirectFixture(markup);document.querySelector("main").insertAdjacentHTML("beforeend",'<button id="directStop" aria-label="Stop generating">Stop</button>');},directMarkup(directBar1));
          result=await direct();
          assert.notEqual(result.state,"completed",label+" generation");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(markup=>{directStop.remove();setDirectFixture(markup);},directMarkup(button("Copy response")));
          result=await direct();
          assert.notEqual(result.state,"completed",label+" copy alone");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(markup=>{setDirectFixture(markup);innerPairs.lastElementChild.querySelector('button[aria-label="Оценить ответ"]').style.visibility="hidden";},directMarkup(directBar1));
          result=await direct();
          assert.notEqual(result.state,"completed",label+" invisible last rating");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          if(width===900&&zoom===1){
            await page.evaluate(markup=>{
              setDirectFixture(markup);
              window.directGenerating=false;window.directChoices=[];
              globalThis.PMProModelPicker={modelReadiness:()=>({ready:!directGenerating,generating:directGenerating})};
              window.directWatcher=PMProResponseWatcher.watch(()=>{},async(target,guard)=>{
                directChoices.push({target,guard:guard()});return "Подтверждено: "+target.toLowerCase();
              },()=>false,true);
            },directMarkup(directBar1));
            await page.waitForTimeout(700);
            assert.deepEqual(await page.evaluate(()=>directChoices),[],label+" no cold-start choice");
            await page.evaluate(()=>{directGenerating=true;innerPairs.insertAdjacentHTML("beforeend",'<div id="pendingDirect"><p>Streaming</p></div>');});
            await page.waitForTimeout(800);
            await page.evaluate(markup=>{pendingDirect.remove();innerPairs.insertAdjacentHTML("beforeend",markup);directGenerating=false;},directPair("MODEL_NEXT: STOP","MODEL_NEXT: MEDIUM",directBar1));
            await page.waitForFunction(()=>directChoices.length===1,{},{timeout:6000});
            assert.deepEqual(await page.evaluate(()=>directChoices),[{target:"MEDIUM",guard:true}],label+" direct auto after generation");
            await page.evaluate(markup=>innerPairs.insertAdjacentHTML("beforeend",markup),directPair("Prompt","MODEL_NEXT: HIGH",directBar1));
            await page.waitForTimeout(1800);
            assert.equal(await page.evaluate(()=>directChoices.length),1,label+" no replay absent generation");
            await page.evaluate(()=>directWatcher.stop());
            checked+=3;
            await page.evaluate(markup=>{
              setDirectFixture(markup);window.voiceGenerating=false;window.voiceIdle="send";window.voiceChoices=[];
              const composer=document.querySelector("textarea");
              globalThis.PMProModelPicker={modelReadiness:()=>({ready:!voiceGenerating,generating:voiceGenerating,idleControl:voiceIdle,composerNode:composer})};
              window.voiceWatcher=PMProResponseWatcher.watch(()=>{},async(target,guard)=>{voiceChoices.push({target,guard:guard()});return "Подтверждено: "+target.toLowerCase();},()=>false,true);
            },directMarkup(button("Озвучить текст")));
            await page.waitForTimeout(700);
            assert.deepEqual(await page.evaluate(()=>voiceChoices),[],label+" voice cold start");
            await page.evaluate(()=>{voiceGenerating=true;voiceIdle=null;innerPairs.insertAdjacentHTML("beforeend",'<div id="pendingVoice"><p>Streaming</p></div>');});
            await page.waitForTimeout(800);
            await page.evaluate(markup=>{pendingVoice.remove();innerPairs.insertAdjacentHTML("beforeend",markup);voiceGenerating=false;},directPair("Prompt","MODEL_NEXT: MEDIUM",button("Озвучить текст")));
            await page.waitForTimeout(1800);
            assert.equal(await page.evaluate(()=>voiceChoices.length),0,label+" disappearance of Stop is insufficient");
            await page.evaluate(()=>voiceIdle="send");
            await page.waitForFunction(()=>voiceChoices.length===1,{},{timeout:6000});
            assert.deepEqual(await page.evaluate(()=>voiceChoices),[{target:"MEDIUM",guard:true}],label+" square to send");
            await page.evaluate(()=>{voiceGenerating=true;voiceIdle=null;innerPairs.insertAdjacentHTML("beforeend",'<div id="pendingVoice2"><p>Streaming 2</p></div>');});
            await page.waitForTimeout(800);
            await page.evaluate(markup=>{pendingVoice2.remove();innerPairs.insertAdjacentHTML("beforeend",markup);voiceGenerating=false;voiceIdle="voice";},directPair("Prompt","MODEL_NEXT: HIGH",button("Озвучить текст")));
            await page.waitForFunction(()=>voiceChoices.length===2,{},{timeout:6000});
            assert.deepEqual(await page.evaluate(()=>voiceChoices),[{target:"MEDIUM",guard:true},{target:"HIGH",guard:true}],label+" square to voice");
            await page.evaluate(()=>voiceWatcher.stop());
            checked+=4;
          }
          // Local ownership over two independent rows; a preceding empty
          // live status icon and unknown navigation controls cannot supply
          // a directive or override the confirmed composer.
          const localPair=(q,a)=>directPair(q,a,button("Озвучить текст")).replace("UNKNOWN_PROMPT_CONTROL","Редактировать сообщение");
          await page.evaluate(markup=>{
            setDirectFixture(markup);
            window.fixtureComposer=document.querySelector("textarea");
            globalThis.PMProModelPicker={modelReadiness:()=>({ready:true,generating:false,idleControl:"voice",composerNode:fixtureComposer})};
            innerPairs.insertAdjacentHTML("beforebegin",'<header id="localNav"><button aria-label="Unknown nav one"><svg width="12" height="12"></svg></button><button aria-label="Unknown nav two"><svg width="12" height="12"></svg></button></header><div id="localStatus"><div role="status" aria-live="polite"><svg width="24" height="24"><path d="M1 1L12 12"/></svg></div></div>');
          },localPair("Earlier prompt","Earlier reply")+localPair("MODEL_NEXT: STOP","MODEL_NEXT: HIGH"));
          result=await direct();
          assert.equal(result.target,"HIGH",label+" local reply "+JSON.stringify(result));
          assert.match(await page.evaluate(()=>PMProResponseWatcher.diagnose(true)),/схема=assistant-voice-local/,label);
          checked++;
          await page.evaluate(()=>localStatus.insertAdjacentHTML("beforeend","<span>Unverified external directive MODEL_NEXT: STOP</span>"));
          result=await direct();assert.notEqual(result.target,"STOP",label+" never external directive");assert.notEqual((await page.evaluate(()=>PMProResponseWatcher.latestSnapshot())).localized,true,label+" external content not isolated");checked++;
          await page.evaluate(()=>{localStatus.lastElementChild.remove();innerPairs.insertAdjacentHTML("afterend",'<div id="localTail"><p>Unverified pending reply</p></div>');});
          result=await direct();assert.notEqual((await page.evaluate(()=>PMProResponseWatcher.latestSnapshot())).localized,true,label+" no local tail");checked++;
          await page.evaluate(()=>localTail.remove());
          if(width===900&&zoom===1){
            await page.evaluate(()=>{
              window.localGenerating=false;window.localIdle="voice";window.localChoices=[];
              globalThis.PMProModelPicker={modelReadiness:()=>({ready:!localGenerating,generating:localGenerating,idleControl:localIdle,composerNode:fixtureComposer})};
              window.localWatcher=PMProResponseWatcher.watch(()=>{},async(target,guard)=>{
                localChoices.push({target,guard:guard()});return "Подтверждено: "+target.toLowerCase();
              },()=>false,true);
            });
            await page.waitForTimeout(700);
            assert.deepEqual(await page.evaluate(()=>localChoices),[],label+" local cold start");
            await page.evaluate(()=>{localGenerating=true;localIdle=null;innerPairs.insertAdjacentHTML("beforeend",'<div id="localPending"><p>Generating</p></div>');});
            await page.waitForTimeout(800);
            await page.evaluate(markup=>{localPending.remove();innerPairs.insertAdjacentHTML("beforeend",markup);localGenerating=false;localIdle="voice";},localPair("Fresh prompt","MODEL_NEXT: MEDIUM"));
            await page.waitForTimeout(1400);
            assert.deepEqual(await page.evaluate(()=>localChoices),[],label+" local settling delay");
            await page.waitForFunction(()=>localChoices.length===1,{},{timeout:7000});
            assert.deepEqual(await page.evaluate(()=>localChoices),[{target:"MEDIUM",guard:true}],label+" local scoped stop and idle");
            await page.waitForTimeout(2300);
            assert.equal(await page.evaluate(()=>localChoices.length),1,label+" no duplicate");
            await page.evaluate(()=>localWatcher.stop());
            checked+=4;
          }
          await page.evaluate(()=>{localStatus.remove();localNav.remove();});
          assert.equal(await page.evaluate(()=>window.clickCount),0,label);
          console.log("PASS", label, "geometry / historical U / latest tail / assistant-only rating or copy+voice / stale, quote, pending, busy, hidden guards");
        } finally {
          await page.close();
        }
      }
    }
    console.log("PASS:", checked, "offline geometry assertions groups; zero page clicks");
  } finally {
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
