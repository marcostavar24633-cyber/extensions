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
          // Physical 0.3.7 report: four explicit Edit labels, seven
          // copies, only three recognized U anchors, UAUAAUA.
          await page.evaluate(markup=>{
            document.querySelector("main").firstElementChild.remove();
            window.resetEditOnlyFixture=()=>{
              const old=innerPairs,fresh=old.cloneNode(false);
              fresh.innerHTML=markup;old.replaceWith(fresh);
              for(const e of fresh.querySelectorAll('button[aria-label="Редактировать сообщение"]')){
                const bar=e.parentElement,prompt=bar.parentElement.parentElement;
                prompt.style.cssText="position:relative;min-height:62px";
                prompt.querySelector("p").style.cssText="width:180px;margin:0";
                bar.style.cssText="position:absolute;left:260px;top:0";
              }
              fresh.children[2].querySelector('button[aria-label="Скопировать сообщение"]').remove();
            };
            resetEditOnlyFixture();
          }, pair("Earlier user","Old answer")+pair("Second user","Old answer")+pair("MODEL_NEXT: STOP","Older answer")+pair("MODEL_NEXT: INSTANT","MODEL_NEXT: HIGH"));
          result=await snapshot();
          assert.equal(result.state,"completed",label+" edit-only user in history\n"+result.diagnostic);
          assert.equal(result.target,"HIGH",label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>{resetEditOnlyFixture();innerPairs.children[2].querySelector('button[aria-label="Редактировать сообщение"]').setAttribute("aria-label","Редактировать");});
          result=await snapshot();
          assert.notEqual(result.state,"completed",label+" generic edit must not prove user");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>{resetEditOnlyFixture();innerPairs.children[2].querySelector('button[aria-label="Редактировать сообщение"]').parentElement.style.left="0px";});
          result=await snapshot();
          assert.notEqual(result.state,"completed",label+" edit-only true overlap");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>{resetEditOnlyFixture();const e=innerPairs.children[2].querySelector('button[aria-label="Редактировать сообщение"]');e.after(e.cloneNode(true));});
          result=await snapshot();
          assert.notEqual(result.state,"completed",label+" duplicated edit");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(()=>{resetEditOnlyFixture();const bar=innerPairs.children[2].querySelector('button[aria-label="Редактировать сообщение"]').parentElement;const div=document.createElement("div");bar.before(div);div.append(bar);});
          result=await snapshot();
          assert.notEqual(result.state,"completed",label+" edit-only path mismatch");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          await page.evaluate(markup=>{resetEditOnlyFixture();innerPairs.insertAdjacentHTML("beforeend",markup);},
            '<div>'+deepUser("Pending request MODEL_NEXT: STOP")+'</div>');
          result=await snapshot();
          assert.equal(result.state,"waiting",label+" pending after edit-only");
          assert.equal(result.target,null,label);
          assert.equal(result.clicks,0,label);
          checked++;
          console.log("PASS", label, "geometry / historical isolated U / latest verified tail / edit-only U / generic and duplicate edit refused / overlap / path mismatch / pending");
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
