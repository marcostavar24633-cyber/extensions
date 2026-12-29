/* Chrome pilot adapter, based on shared picker 56ad77e67c513d3fdc0f81e0db6c1cae33dd42af. */
(() => {
  "use strict";
  const labels = {
    instant: new Set(["6.2 sol instant", "gpt-6.2 sol instant", "instant"]),
    medium: new Set(["6.2 sol medium", "6.2 sol средний", "gpt-6.2 sol medium", "gpt-6.2 sol средний", "medium", "средний"]),
    high: new Set(["6.2 sol high","gpt-6.2 sol high","6.2 sol высокий","gpt-6.2 sol высокий","high","высокий"])
  };
  const clean = s => (s || "").normalize("NFKC").replace(/\s+/g, " ").trim().toLowerCase();
  const inputs = "#prompt-textarea,[data-testid='prompt-textarea']";
  const editables = "textarea,[contenteditable='true'],[contenteditable='plaintext-only']";
  const knownPlaceholder = new Set(["спросить chatgpt", "ask chatgpt", "ask anything", "спросить что угодно"]);
  const controls = "[role=radio],button,[role='button'],[role='menuitemradio'],[role='option']";
  const menus = "[role=radiogroup],[role='menu'],[role='listbox'],[role='dialog']";
  const visible = e => {
    if (!e?.isConnected || e.closest("[hidden],[aria-hidden='true'],[inert],[data-message-author-role]")) return false;
    const r = e.getBoundingClientRect(), s = getComputedStyle(e);
    return r.width > 0 && r.height > 0 && s.visibility === "visible" && s.display !== "none";
  };
  const all = (root, selector) => [...root.querySelectorAll(selector)].filter(visible);
  const names = e => [e.getAttribute("aria-label"), e.innerText, e.getAttribute("title")].map(clean).filter(Boolean);
  function level(e) {
    const found = Object.keys(labels).filter(k => names(e).some(n => labels[k].has(n)));
    return found.length === 1 ? found[0] : null;
  }
  const enabled = e => !e.disabled && e.getAttribute("aria-disabled") !== "true";
  const hit = e => {
    const r = e.getBoundingClientRect();
    const h = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
    return !!h && (h === e || e.contains(h));
  };
  function context() {
    return contextIssue() === null;
  }
  function contextIssue() {
    if (location.origin !== "https://chatgpt.com") return "Откройте активный чат ChatGPT.";
    if (!/^\/(?:g\/[^/]+\/)?c\/[a-z0-9-]+\/?$/i.test(location.pathname)) return "Не распознан адрес открытого чата.";
    if (document.visibilityState !== "visible") return "Чат не виден.";
    if (!document.hasFocus()) return "Чат не в фокусе.";
    return null;
  }
  function placeholderMatch(e) {
    const attrs = x => ["placeholder","aria-label","data-placeholder"].map(a => clean(x.getAttribute(a)));
    return attrs(e).some(v => knownPlaceholder.has(v)) ||
      [...e.querySelectorAll("[data-placeholder]")].some(x => attrs(x).some(v => knownPlaceholder.has(v)));
  }
  // 0.3.4 physical report: exactly one visible editable, but neither old
  // ID nor placeholder. Require independent proof of its composer: a real
  // model opener in the same bounded, transcript-free subtree. A lone
  // arbitrary editable is never sufficient (e.g. title or message edit).
  const transcriptActions=new Set(["copy","copy message","копировать","копировать сообщение",
    "edit","edit message","редактировать","редактировать сообщение","изменить сообщение",
    "good response","bad response","хороший ответ","плохой ответ","share","поделиться"]);
  const transcriptSelector="[data-message-author-role],article[data-turn],[data-testid^='conversation-turn-'],[data-testid='copy-turn-action-button'],[data-testid='edit-message-button']";
  function spansTranscript(p){
    return !!p.querySelector(transcriptSelector)||all(p,"button,[role='button']").some(b=>
      names(b).some(n=>transcriptActions.has(n)));
  }
  function safeEditor(e){
    return e&&enabled(e)&&!e.readOnly&&!e.closest("nav,aside,header,[role='navigation'],[role='complementary'],"+menus+","+transcriptSelector);
  }
  function composerScopes(e){
    const result=[];
    for(let p=e.parentElement,i=0;p&&i<18;p=p.parentElement,i++){
      if(p.matches("main,[role='main'],body,html,nav,aside")||spansTranscript(p)||
         all(p,editables).some(other=>other!==e&&!e.contains(other)))break;
      result.push(p);
    }
    return result;
  }
  function modelControl(b){
    const n=names(b),exact=level(b);
    return enabled(b)&&(exact||n.some(x=>["select model","выбрать модель","выбор модели"].includes(x)))&&
      (!n.some(x=>["instant","medium","средний","high","высокий"].includes(x))||
        b.hasAttribute("aria-controls")||b.getAttribute("aria-haspopup")==="menu")&&!b.closest(menus);
  }
  function composerModel(e){
    for(const p of composerScopes(e)){
      const candidates=all(p,"button,[role='button']").filter(modelControl);
      if(candidates.length>1)return {button:null,reason:"ambiguous-model-control"};
      if(candidates.length===1)return {button:candidates[0],reason:"composer-model-confirmed"};
    }
    return {button:null,reason:"model-control-outside-composer"};
  }
  function editorAudit(){
    const known=[...new Set([...all(document,inputs).filter(e=>e.matches(editables)),...all(document,editables).filter(placeholderMatch)])];
    if(known.length)return {candidates:known,reason:"known-id-or-label"};
    const visibleEdits=all(document,editables);
    // Reject competing fields even if one is a simple editable. Never search
    // an iframe or unknown closed shadow root or guess from screen position.
    if(visibleEdits.length!==1){
      // For model observation/selection only, a separate empty editable is
      // not equivalent to two possible composers. Require exactly one
      // independently scoped model opener; reject a second draft or focused
      // field. Quick command sends retain the stricter unique-field guard.
      const proven=visibleEdits.filter(e=>safeEditor(e)&&composerModel(e).button);
      if(proven.length===1&&visibleEdits.every(e=>e===proven[0]||
        !clean(e.value??e.innerText)&&document.activeElement!==e&&!e.contains(document.activeElement)&&!e.closest(menus)))
        return {candidates:proven,reason:"unique-scoped-editor-among-empty-fields"};
      return {candidates:[],reason:"unnamed-editor-not-unique"};
    }
    const e=visibleEdits[0];
    if(!safeEditor(e))return {candidates:[],reason:"unnamed-editor-unsafe-context"};
    const proof=composerModel(e);
    if(!proof.button)return {candidates:[],reason:proof.reason};
    return {candidates:[e],reason:"unique-editor-with-model-control"};
  }
  function editorCandidates(){return editorAudit().candidates;}
  function editor() {
    const list = editorCandidates();
    return list.length === 1 ? list[0] : null;
  }
  function editorIssue() {
    const e = editor();
    if (!e) return editorCandidates().length>1?"Редактор не распознан. Несколько полей.":"Редактор не распознан.";
    const value = e.value ?? e.innerText;
    if (typeof value !== "string") return "Редактор не распознан.";
    if (clean(value)) return "Редактор содержит текст.";
    if (all(document, "[data-testid='stop-button'],button[aria-label='Stop generating'],button[aria-label='Остановить генерацию'],button[aria-label='Остановить'],button[aria-label='Stop']").length)
      return "Ответ генерируется.";
    return null;
  }
  function idle() { return editorIssue() === null; }
  function preflight() { return contextIssue() || editorIssue(); }
  function opener(){
    const e=editor();
    return e?composerModel(e).button:null;
  }
  const selected = e => e.getAttribute("aria-checked") === "true" || e.getAttribute("aria-selected") === "true";
  function menuFor(button) {
    const id = button.getAttribute("aria-controls");
    const candidates = all(document, menus).filter(m => {
      if (id && m.id !== id) return false;
      const opts = all(m, controls).map(level);
      // A model menu must expose exact named model options, not chat text.
      return opts.includes("instant") && opts.includes("medium");
    });
    return candidates.length === 1 ? candidates[0] : null;
  }
  const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
  async function until(fn, guard, ms = 1600) {
    const end = performance.now() + ms;
    while (performance.now() < end) {
      if (!guard()) return null;
      const result = fn();
      if (result) return result;
      await sleep(80);
    }
    return null;
  }
  let pending = false;
  // The physical UI exposes a custom five-position rail without role=slider.
  // Learn only two user-confirmed positions, within the same visible model popup.
  let calibration = null, teaching = false;
  let lastBinding="not-checked", lastQuickReason="not-checked";
  const storageKey="modelRailCalibrationV1";
  const storage=globalThis.chrome?.storage?.local;
  function validPoints(points){
    if(!points||typeof points!=="object")return false;
    const keys=Object.keys(points);
    if(!keys.includes("instant")||!keys.includes("medium")||keys.some(k=>!["instant","medium","high"].includes(k)))return false;
    for(const k of keys){
      const pt=points[k];
      if(!pt||!Number.isFinite(pt.x)||!Number.isFinite(pt.y)||!Number.isFinite(pt.aspect)||pt.y<0||pt.y>1||pt.aspect<4||pt.aspect>100||
        !Array.isArray(pt.path)||!pt.path.length||pt.path.length>12||
        pt.path.some(x=>!x||!Number.isInteger(x.index)||x.index<0||x.index>100||typeof x.sig!=="string"||!/^\w+(?::[\w-]*)?:\d+$/.test(x.sig)))return false;
      if(k==="instant"?pt.x<0||pt.x>0.16:k==="medium"?pt.x<0.16||pt.x>0.40:pt.x<=0.40||pt.x>1)return false;
      if(JSON.stringify(pt.path)!==JSON.stringify(points.instant.path)||Math.abs(pt.aspect/points.instant.aspect-1)>0.2)return false;
    }
    return points.medium.x-points.instant.x>=0.12&&(!points.high||points.high.x-points.medium.x>=0.12);
  }
  const storageReady=(async()=>{
    if(!storage)return;
    try {
      const saved=(await storage.get(storageKey))[storageKey];
      if(saved?.schema===1&&Number.isFinite(saved.savedAt)&&Date.now()-saved.savedAt>=0&&Date.now()-saved.savedAt<30*86400000&&validPoints(saved.points)&&!calibration&&!teaching)
        calibration={href:location.href,points:saved.points};
    }catch{}
  })();
  async function saveCalibration(){
    if(!storage||!calibration||!validPoints(calibration.points))return false;
    try{await storage.set({[storageKey]:{schema:1,savedAt:Date.now(),points:calibration.points}});return true;}catch{return false;}
  }
  const fullLevel = e => {
    const found = Object.keys(labels).filter(k => names(e).some(n => /^(?:gpt-)?6\.2 sol /.test(n) && labels[k].has(n)));
    return found.length===1 ? found[0] : null;
  };
  function popupMode(m) {
    const modes = new Set(all(m,"button,[role='button'],div,span").map(fullLevel).filter(Boolean));
    return modes.size===1 ? [...modes][0] : null;
  }
  function sliderPopup(b) {
    if(!b) return null;
    const id=b.getAttribute("aria-controls");
    const ms=all(document,menus).filter(m=>(!id||m.id===id)&&popupMode(m)&&
      !all(m,"[role='menuitemradio'],[role='option']").length&&all(m,"div,span,[role='slider'],input[type='range']").some(e=>railShape(e)&&!fullLevel(e)&&!all(e,"button,div,span,[role='button']").some(fullLevel)));
    return ms.length===1 ? ms[0] : null;
  }
  const railShape = e => {
    const r=e.getBoundingClientRect();
    return visible(e)&&r.width>=100&&r.height>=12&&r.height<=60&&r.width/r.height>=4;
  };
  const signature=e=>[e.tagName,e.getAttribute("role")||"",e.childElementCount].join(":");
  function pathTo(menu,rail) {
    const path=[];
    for(let e=rail;e!==menu;e=e.parentElement){
      if(!e?.parentElement||path.length>=12)return null;
      path.unshift({index:[...e.parentElement.children].indexOf(e),sig:signature(e)});
    }
    return path.length?path:null;
  }
  function resolveRail(menu,path) {
    let e=menu;
    for(const part of path){
      e=e.children[part.index];
      if(!e||signature(e)!==part.sig)return null;
    }
    return railShape(e)?e:null;
  }
  function capturePoint(m,ev,target){
    const h=document.elementFromPoint(ev.clientX,ev.clientY);
    if(!h||!m.contains(h))return null;
    for(let e=h;e&&e!==m;e=e.parentElement){
      if(!railShape(e))continue;
      // The label must be elsewhere in the popup, never inside the rail.
      if(fullLevel(e)||all(e,"button,div,span,[role='button']").some(fullLevel))continue;
      const r=e.getBoundingClientRect(),x=(ev.clientX-r.left)/r.width,y=(ev.clientY-r.top)/r.height;
      if(y<0||y>1||x<0||x>1)continue;
      if(target==="instant"?x>0.16:target==="medium"?(x<0.16||x>0.40):x<=0.40)continue;
      const path=pathTo(m,e);
      if(path)return {path,x,y,aspect:r.width/r.height};
    }
    return null;
  }
  function beginCalibration(report,addHigh=false,allThree=false){
    if(teaching||pending||preflight())return false;
    if(addHigh&&(!calibration||calibration.href!==location.href||!validPoints(calibration.points)))return false;
    teaching=true;
    const href=location.href, points=addHigh?{...calibration.points}:{};let target=addHigh?"high":"instant",down=null,verifying=false;
    const cleanUp=()=>{teaching=false;document.removeEventListener("pointerdown",onDown,true);
      document.removeEventListener("pointerup",onUp,true);document.removeEventListener("visibilitychange",cancel);
      window.removeEventListener("pagehide",cancel);clearTimeout(timer);};
    const cancel=()=>{cleanUp();report("Калибровка отменена. Повторите в активном пустом чате.");};
    const guard=()=>teaching&&location.href===href&&context()&&idle();
    function onDown(ev){
      down=null;if(!ev.isTrusted||ev.button!==0||verifying||!guard())return;
      const m=sliderPopup(opener());if(!m)return;
      const pt=capturePoint(m,ev,target);if(pt)down={pt,x:ev.clientX,y:ev.clientY};
    }
    function onUp(ev){
      const d=down;down=null;if(!ev.isTrusted||!d||!guard()||Math.hypot(ev.clientX-d.x,ev.clientY-d.y)>8)return;
      verifying=true;
      setTimeout(()=>{
        verifying=false;if(!guard()){if(teaching)cancel();return;}
        const m=sliderPopup(opener());
        if(!m||popupMode(m)!==target||!resolveRail(m,d.pt.path)){report("Позиция не подтверждена. Нажмите точку "+(target==="instant"?"Instant":target==="medium"?"Средний":"High")+" ещё раз.");return;}
        if(target==="instant"){
          points.instant=d.pt;target="medium";report("Instant подтверждён. Нажмите вторую точку — Средний.");return;
        }
        if(JSON.stringify(points.instant.path)!==JSON.stringify(d.pt.path)||
           Math.abs(points.instant.aspect/d.pt.aspect-1)>0.2||d.pt.x-(target==="high"?points.medium.x:points.instant.x)<0.12){
          cancel();return;
        }
        points[target]=d.pt;if(!validPoints(points)){cancel();return;}
        if(allThree&&target==="medium"){target="high";report("Instant и Средний подтверждены. Теперь выберите High.");return;}
        calibration={href,points};cleanUp();const msg="Калибровка готова: "+(points.high?"Instant, Средний, High":"Instant и Средний")+". Можно нажимать кнопки панели.";
        report(msg);void saveCalibration().then(saved=>{if(saved&&!teaching&&!pending)report(msg+" Сохранена после перезапуска.");});
      },350);
    }
    document.addEventListener("pointerdown",onDown,true);document.addEventListener("pointerup",onUp,true);
    document.addEventListener("visibilitychange",cancel);window.addEventListener("pagehide",cancel);
    const timer=setTimeout(cancel,60000);
    report(addHigh?"Откройте штатное меню и вручную выберите High. Дождитесь точного подтверждения.":allThree?"Калибровка 1/3: откройте меню модели и выберите Instant.":"Откройте штатное меню модели. Нажмите первую точку Instant, затем вторую Средний по подсказке.");
    return true;
  }
  // Owner confirmed five visible positions: Instant=1, Medium=2, High=3.
  // Discover the actual marker centres; never assume pixel coordinates or probe an unnamed rail.
  const presetIndex={instant:0,medium:1,high:2};
  function presetAudit(m){
    const current=popupMode(m);
    if(!Object.hasOwn(presetIndex,current))return {points:null,reason:"current-model-unknown"};
    const candidates=[];
    let rails=0,missingMarks=0,badGeometry=0,thumbMismatch=0,thumbAmbiguous=0;
    let details="";
    for(const rail of all(m,"div,span,[role='slider'],input[type='range']")){
      if(!railShape(rail)||fullLevel(rail)||all(rail,"button,div,span,[role='button']").some(fullLevel))continue;
      rails++;
      const r=rail.getBoundingClientRect(),marks=[];
      for(const el of all(rail,"div,span,button,[role='button']")){
        const q=el.getBoundingClientRect(),x=(q.left+q.width/2-r.left)/r.width,y=(q.top+q.height/2-r.top)/r.height;
        const size=Math.max(q.width,q.height);
        if(Math.min(q.width,q.height)<2||size>42||q.width/q.height<0.65||q.width/q.height>1.5||x<0||x>1||Math.abs(y-0.5)>0.35)continue;
        marks.push({x,y,size,active:selected(el)||el.getAttribute("aria-current")==="true"||["checked","selected"].includes(el.getAttribute("data-state"))});
      }
      marks.sort((a,b)=>a.x-b.x);const groups=[];
      for(const mark of marks){const g=groups.at(-1);if(g&&Math.abs(g.x-mark.x)<0.04){const active=g.active||mark.active;if(mark.size>g.size)Object.assign(g,mark);g.active=active;}else groups.push({...mark});}
      if(groups.length!==5){missingMarks++;continue;}
      if(groups[0].x>0.12||groups[4].x<0.88||groups.some((g,i)=>i>0&&(g.x-groups[i-1].x<0.18||g.x-groups[i-1].x>0.28))){badGeometry++;continue;}
      const ordered=[...groups].sort((a,b)=>b.size-a.size);
      const active=groups.filter(g=>g.active),expected=groups[presetIndex[current]];
      const distinctThumb=ordered[0].size>=12&&ordered[0].size>=1.65*ordered[1].size;
      // Equal-size DOM marks require a single accessible selected state.
      // Conflicting geometry and accessibility signals always veto selection.
      details="точки="+groups.map(g=>Math.round(g.x*100)+":"+Math.round(g.size)+(g.active?"*":"")).join(",")+"; текущая="+current;
      if((distinctThumb&&ordered[0]!==expected)||(active.length&&(active.length!==1||active[0]!==expected))){thumbMismatch++;continue;}
      if(!distinctThumb&&!active.length){thumbAmbiguous++;continue;}
      const path=pathTo(m,rail);if(!path)continue;
      const points=Object.fromEntries(Object.entries(presetIndex).map(([name,i])=>[name,{path,x:groups[i].x,y:0.5,aspect:r.width/r.height}]));
      if(validPoints(points))candidates.push({rail,points});
    }
    const deepest=candidates.filter(c=>!candidates.some(other=>other!==c&&c.rail.contains(other.rail)));
    if(deepest.length===1)return {points:deepest[0].points,reason:"ok"};
    if(deepest.length>1)return {points:null,reason:"ambiguous-rail"};
    if(!rails)return {points:null,reason:"rail-not-found"};
    if(thumbMismatch)return {points:null,reason:"selected-thumb-mismatch",details};
    if(thumbAmbiguous)return {points:null,reason:"selected-thumb-ambiguous",details};
    if(badGeometry)return {points:null,reason:"five-marker-geometry-mismatch"};
    if(missingMarks)return {points:null,reason:"five-dom-markers-missing"};
    return {points:null,reason:"rail-path-unverified"};
  }

  async function closeConfirmedSlider(target,guard,point=calibration?.points[target]){
    const confirmed="Подтверждено: "+target;
    const opened=all(document,menus);
    if(!opened.length)return confirmed;
    const b=opener(),m=sliderPopup(b);
    if(!guard()||!b||!m||opened.length!==1||opened[0]!==m||popupMode(m)!==target||
       !point||!resolveRail(m,point.path))
      return confirmed+". Меню оставлено открытым: закройте вручную.";
    // Escape addresses only the confirmed model popup; fallback once through its exact opener.
    const focus=document.activeElement;
    const receiver=focus&&m.contains(focus)?focus:m;
    receiver.dispatchEvent(new KeyboardEvent("keydown",{key:"Escape",code:"Escape",bubbles:true,cancelable:true,composed:true}));
    let closed=await until(()=>all(document,menus).length===0,guard,350);
    if(!closed&&guard()&&sliderPopup(opener())===m&&popupMode(m)===target&&hit(b)&&all(document,menus).length===1){
      b.click();closed=await until(()=>all(document,menus).length===0,guard);
    }
    if(!closed)return confirmed+". Меню не закрылось: закройте вручную.";
    const current=opener(),mode=current&&level(current);
    if(mode&&mode!==target)return "Меню закрыто, но выбранный режим изменился. Проверьте вручную.";
    return confirmed;
  }
  async function selectCalibrated(m,target,guard){
    const manual=calibration?.points[target]||null;
    const audit=presetAudit(m);
    const conflict=["selected-thumb-mismatch","ambiguous-rail","five-marker-geometry-mismatch"].includes(audit.reason);
    const pt=audit.points?.[target]||(!conflict&&manual);
    if(!pt)return "Автопривязка не подтверждена ("+audit.reason+"). Нужна калибровка выбранной позиции ползунка.";
    if(popupMode(m)===target)return await closeConfirmedSlider(target,guard,pt);
    const rail=resolveRail(m,pt.path);
    if(!rail)return "Ползунок изменился. Повторите калибровку.";
    const r=rail.getBoundingClientRect();
    if(Math.abs((r.width/r.height)/pt.aspect-1)>0.2||!guard())return "Ползунок изменился. Повторите калибровку.";
    const x=r.left+pt.x*r.width,y=r.top+pt.y*r.height,h=document.elementFromPoint(x,y);
    if(!h||!(h===rail||rail.contains(h))||!enabled(h)||!guard())return "Позиция перекрыта. Выберите вручную.";
    // One bounded click gesture. Never repeat or use a more expensive model when rejected.
    const before=popupMode(m);
    const init={bubbles:true,cancelable:true,composed:true,clientX:x,clientY:y,button:0};
    h.dispatchEvent(new PointerEvent("pointerdown",{...init,pointerId:1,pointerType:"mouse",isPrimary:true,buttons:1}));
    if(h.isConnected)h.dispatchEvent(new PointerEvent("pointerup",{...init,pointerId:1,pointerType:"mouse",isPrimary:true,buttons:0}));
    if(!guard())return "Действие отменено.";
    if(h.isConnected&&sliderPopup(opener())===m&&popupMode(m)===before&&document.elementFromPoint(x,y)===h)h.dispatchEvent(new MouseEvent("click",init));
    const ok=await until(()=>{const current=sliderPopup(opener());return current&&popupMode(current)===target||
      !all(document,menus).length&&level(opener()||h)===target;},guard);
    return ok?await closeConfirmedSlider(target,guard,pt):"Ползунок не подтвердил выбор. Переключите вручную.";
  }

  function inspect() {
    const issue = preflight();
    if (issue) return issue;
    const b = opener();
    return b ? "Модель: " + (level(b) ?? (sliderPopup(b)&&popupMode(sliderPopup(b))) ?? "не подтверждена") : "Кнопка выбора модели не распознана.";
  }
  function diagnose() {
    const issue = contextIssue();
    if (issue) return issue;
    const containers = all(document, menus);
    const sliders = all(document, "input[type='range'],[role='slider']");
    const candidates = containers.flatMap(m => all(m, controls)).filter(e => level(e));
    const b = opener();
    const n = list => Math.min(99, new Set(list).size);
    const visibleEdit = all(document, editables);
    const exactModels = all(document, "button,[role='button']").filter(e => level(e));
    const popup=b&&sliderPopup(b),autoReason=popup?presetAudit(popup):{points:null,reason:b?"model-popup-not-open-or-unrecognized":"model-opener-not-found"};
    const stored=!!(calibration&&validPoints(calibration.points));
    return `DOM: редакторы=${n(visibleEdit)}; ID=${n(all(document,inputs))}; метка=${n(visibleEdit.filter(placeholderMatch))}; кандидаты=${n(editorCandidates())}; редактор-причина=${editorAudit().reason}; кнопки модели=${n(exactModels)}; меню=${n(containers)}; ползунки=${n(sliders)}; варианты=${n(candidates)}; автопривязка=${autoReason.points?'да':'нет'}; причина=${autoReason.reason}; ${autoReason.details||""} сохранённая калибровка=${stored?'да':'нет'}; последняя привязка=${lastBinding}; команда=${lastQuickReason}; отправка=${lastSendDetail}; модель=${(b && level(b)) || 'unknown'}`;
  }
  async function choose(target, allowed = () => true, bindOnly=false) {
    await storageReady;
    if (!Object.hasOwn(labels,target)) return "Действие недоступно (unsupported-target).";
    if(pending)return "Действие недоступно (model-action-in-progress): дождитесь текущего выбора.";
    if(teaching)return "Действие недоступно (model-calibration-in-progress): завершите или отмените калибровку.";
    if(!allowed())return "Действие недоступно (response-context-changed): ответ или контекст изменился.";
    const issue = preflight();
    if (issue) return issue;
    const b = opener();
    if (!b) return "Кнопка выбора модели не распознана. Выберите вручную.";
    const existing=sliderPopup(b);
    if(existing&&all(document,menus).length!==1)return "Закройте другие открытые меню.";
    if (!bindOnly && level(b) === target && !existing) return "Уже выбрана: " + target;
    if (!existing && (all(document, menus).length || b.getAttribute("aria-expanded") === "true" || !hit(b)))
      return "Закройте открытое меню или освободите кнопку.";
    pending = true;
    const href = location.href;
    let cancelled = false;
    // Any actual editing, navigation or loss of visibility invalidates this attempt.
    const cancel = () => { cancelled = true; };
    const onEdit = ev => { const e = editor(); if (!e || ev.target === e || e.contains(ev.target)) cancel(); };
    document.addEventListener("input", onEdit, true);
    document.addEventListener("visibilitychange", cancel);
    window.addEventListener("pagehide", cancel);
    const guard = () => !cancelled && allowed() && context() && location.href === href && idle();
    try {
      if (!guard()) return "Действие отменено.";
      if(!existing)b.click();
      const result=await until(()=>{const standard=menuFor(b);if(standard)return {standard};
        const slider=sliderPopup(b);if(slider)return {slider};return null;},guard);
      if(!result)return "Меню или обе точные метки не подтверждены. Выберите вручную.";
      if(bindOnly){
        if(result.standard){
          const exact=Object.keys(labels).every(key=>all(result.standard,controls).filter(e=>enabled(e)&&level(e)===key).length===1);
          if(!exact){lastBinding="standard-incomplete";return "Не все три модели подтверждены в штатном меню. Закройте меню.";}
          lastBinding="standard-confirmed";
          if(!existing&&guard()&&menuFor(b)===result.standard&&hit(b)&&all(document,menus).length===1){
            b.click();await until(()=>!all(document,menus).length,guard,600);
          }
          return "Штатное меню всех трёх моделей распознано. Калибровка не требуется."+(all(document,menus).length?" Закройте меню.":"");
        }
        const m=result.slider,mode=popupMode(m);
        const saved=calibration?.points.high&&Object.values(calibration.points).every(pt=>{const rail=resolveRail(m,pt.path);if(!rail)return false;const r=rail.getBoundingClientRect();return Math.abs((r.width/r.height)/pt.aspect-1)<=0.2;})?calibration.points:null;
        const audit=presetAudit(m);lastBinding=audit.reason;
        const points=audit.points||(["five-dom-markers-missing","rail-path-unverified","selected-thumb-ambiguous"].includes(audit.reason)&&saved);
        if(!points||!points[mode])return "Автопривязка не подтверждена ("+audit.reason+"). Требуются пять различимых DOM-точек и подтверждённая текущая модель. Калибруйте вручную.";
        const closed=await closeConfirmedSlider(mode,guard,points[mode]);
        if(closed!=="Подтверждено: "+mode)return closed;
        lastBinding=audit.points?"preset-confirmed":"manual-revalidated";
        return !audit.points&&saved?"Сохранённая калибровка подтверждена по структуре ползунка.":"Автопривязка подтверждена: Instant 1, Средний 2, High 3.";
      }
      if(result.slider)return await selectCalibrated(result.slider,target,guard);
      const m=result.standard;
      const opts = all(m, controls).filter(e => level(e) === target && enabled(e));
      if (!opts.length) return "Модель недоступна в открытом меню ("+target+"). Выберите вручную.";
      if (opts.length !== 1 || !hit(opts[0]) || !guard())
        return "Выбор неоднозначен или перекрыт. Выберите вручную.";
      const option = opts[0];
      if (!selected(option)) option.click();
      // The visible composer must independently reflect the chosen model.
      const verified = await until(() => { const current = opener(); return current && level(current) === target &&
        !all(document, menus).length; }, guard);
      return verified ? "Подтверждено: " + target : "Результат не подтверждён. Проверьте вручную.";
    } finally {
      pending = false;
      document.removeEventListener("input", onEdit, true);
      document.removeEventListener("visibilitychange", cancel);
      window.removeEventListener("pagehide", cancel);
    }
  }
  // Manual quick commands still require their own trusted click. The separate
  // auto-continue session is limited to one fixed word and explicit opt-in.
  const quickCommands=Object.freeze([
    Object.freeze({label:"П · Продолжай",text:"п"}),
    Object.freeze({label:"Д · Действуй",text:"д"}),
    Object.freeze({label:"С · Статус",text:"с"}),
    Object.freeze({label:"Проверка",text:"Проверь текущий результат, выполни необходимые проверки и сообщи об ошибках."}),
    Object.freeze({label:"План",text:"Составь краткий план следующих действий, пока ничего не меняй."}),
    Object.freeze({label:"Передай проект",text:"Передай проект"}),
    Object.freeze({label:"Исправь",text:"Исправь выявленные ошибки и проверь результат."}),
    Object.freeze({label:"Тестируй",text:"Выполни тесты и сообщи об их фактических результатах."}),
    Object.freeze({label:"Отчёт",text:"Дай краткий отчёт о выполненном, блокерах и следующих шагах."}),
    Object.freeze({label:"Следующая",text:"Продолжай следующую согласованную задачу."})
  ]);
  const sendLabels=new Set(["send","send message","send prompt","отправить","отправить сообщение","отправить запрос"]);
  const stopControls="[data-testid='stop-button'],button[aria-label='Stop generating'],button[aria-label='Остановить генерацию'],button[aria-label='Остановить'],button[aria-label='Stop']";
  const attachmentControls="[data-testid*='attachment'],[data-testid*='upload-preview'],[data-testid*='file-preview'],button[aria-label^='Remove attachment'],button[aria-label^='Удалить вложение']";
  function composerChain(e){return composerScopes(e);}
  function sendCandidates(e){
    const buttons=[...new Set(composerChain(e).flatMap(p=>all(p,"button,[role='button']").filter(b=>!b.closest(menus)&&
        (b.getAttribute("data-testid")==="send-button"||names(b).some(n=>sendLabels.has(n))))))];
    return buttons;
  }
  function sendButton(e){const buttons=sendCandidates(e);return buttons.length===1?buttons[0]:null;}
  function sendAudit(e){const b=sendCandidates(e);return b.length===0?"send-button-missing":b.length>1?"send-button-ambiguous":!enabled(b[0])?"send-button-disabled":!hit(b[0])?"send-button-covered":"send-button-ready";}
  function hasAttachments(e){
    return !!e.querySelector("img,video,audio,iframe,[contenteditable=false]")||
      composerChain(e).some(p=>all(p,attachmentControls).length);
  }
  function quickContext(e,href){
    return location.href===href&&context()&&!pending&&!teaching&&!all(document,menus).length&&
      editorAudit().reason!=="unique-scoped-editor-among-empty-fields"&&
      editor()===e&&e.isConnected&&enabled(e)&&!e.readOnly&&!all(document,stopControls).length&&!hasAttachments(e);
  }
  let quickBusy=false,lastQuickAt=-Infinity,lastSendDetail="not-checked";
  const editorFocused=e=>document.activeElement===e||e.contains(document.activeElement);
  const exactText=(e,command)=>e.value===command||e.value===undefined&&
    e.textContent===command&&typeof e.innerText==="string"&&e.innerText.replace(/\n$/,"")===command;
  const quickResult=(reason,message)=>{lastQuickReason=reason;return message;};
  async function sendQuick(evt,command,allowed=()=>true){
    if(!evt?.isTrusted||!quickCommands.some(c=>c.text===command)||!allowed())return quickResult("invalid-action","Команда не выполнена: действие не подтверждено.");
    return sendConfirmed(command,allowed);
  }
  async function sendConfirmed(command,allowed,rechecks=0,onWait=()=>{}){
    if(quickBusy||!allowed())return quickResult("invalid-action","Команда не выполнена: действие не подтверждено.");
    if(performance.now()-lastQuickAt<1200)return quickResult("duplicate","Повторное нажатие заблокировано. Дождитесь ответа.");
    const issue=preflight();if(issue)return quickResult("preflight",issue);
    const e=editor(),href=location.href;
    if(!e||!quickContext(e,href))return quickResult("composer-guard","Команда отменена: редактор, вложение или меню требуют проверки.");
    // The empty composer may show a microphone instead of Send. The native
    // control must appear and be uniquely confirmed AFTER staging exact text.
    quickBusy=true;lastSendDetail="staging";
    let edited=false,watchEdit=false;
    const userEdit=ev=>{if(watchEdit&&(ev.target===e||e.contains(ev.target)))edited=true;};
    document.addEventListener("input",userEdit,true);
    try{
      e.focus({preventScroll:true});
      if(!allowed()||!quickContext(e,href)||!editorFocused(e)||clean(e.value??e.innerText))return quickResult("focus-or-draft","Команда отменена: редактор изменился.");
      // Native text insertion produces the normal input event; do not set
      // app internals, submit a form, forge Enter or force a disabled control.
      const inserted=document.execCommand("insertText",false,command);
      if(!inserted||!exactText(e,command))return quickResult("insert-unconfirmed","Вставка не подтверждена. Проверьте редактор.");
      watchEdit=true;
      let invalid=false;
      const guard=()=>{
        if(invalid)return false;
        if(!allowed()||!quickContext(e,href)){lastSendDetail="context-changed";invalid=true;}
        else if(!editorFocused(e)){lastSendDetail="focus-changed";invalid=true;}
        else if(edited||!exactText(e,command)){lastSendDetail="staged-text-changed";invalid=true;}
        return !invalid;
      };
      const find=()=>{lastSendDetail=sendAudit(e);return lastSendDetail==="send-button-ready"?sendButton(e):null;};
      let b=await until(find,guard,1600);
      // Only recheck BEFORE any click. Same staged text, same editor, no
      // reinsertion or retry after unknown delivery. Manual quick sends unchanged.
      for(let retry=1;!b&&retry<=rechecks&&guard();retry++){
        onWait(retry,lastSendDetail);
        const untilAt=performance.now()+3000;
        while(performance.now()<untilAt&&guard())await sleep(100);
        if(guard())b=find();
      }
      if(!b||!guard()||sendButton(e)!==b||!enabled(b)||!hit(b)){
        if(!invalid)lastSendDetail=sendAudit(e);
        return quickResult("send-unconfirmed","Команда оставлена в редакторе. Отправка не подтверждена ("+lastSendDetail+"); проверьте вручную.");
      }
      // One click only, no automatic retry or replay. A click is not proof
      // of receipt, even if the page clears the editor.
      lastQuickAt=performance.now();lastSendDetail="click-attempted";b.click();
      return quickResult("click-attempted","Команда передана кнопке отправки. Проверьте ответ в чате.");
    }catch{return quickResult("exception","Команда не подтверждена. Проверьте редактор и чат; повторной отправки нет.");}
    finally{quickBusy=false;document.removeEventListener("input",userEdit,true);}
  }
  function completionState(e){
    const stops=all(document,stopControls);
    const generating=!!(context()&&e?.isConnected&&stops.length===1&&composerScopes(e).some(p=>p.contains(stops[0])));
    const voiceNames=new Set(["voice","voice mode","start voice mode","start voice conversation","start voice chat","dictate","dictation","dictate message","голосовой режим","голосовой чат","начать голосовой режим","начать голосовой чат","диктовка","диктовать","диктовать сообщение","голосовой ввод"]);
    const voiceIds=new Set(["voice-mode-button","start-voice-button","composer-speech-button","dictation-button"]);
    let idleControl=null;
    if(context()&&e&&!stops.length){
      if(sendButton(e))idleControl="send";
      else{
        const voices=[...new Set(composerScopes(e).flatMap(p=>all(p,"button,[role='button']").filter(b=>!b.closest(menus)&&
          (voiceIds.has(b.getAttribute("data-testid"))||names(b).some(n=>voiceNames.has(n))))))];
        if(voices.length===1)idleControl="voice";
      }
    }
    return {generating,idleControl};
  }
  function modelReadiness(){
    const issue=preflight();
    const proven=all(document,editables).filter(e=>safeEditor(e)&&composerModel(e).button);
    const composerNode=proven.length===1?proven[0]:null;
    return {ready:!issue&&!pending&&!teaching&&!quickBusy,reason:issue||"—",...completionState(composerNode),composerNode};
  }
  // Session authorization lives only in this closure. No synthetic event,
  // persisted opt-in, model recommendation, transcript text or background worker.
  let continueSession=null;
  function beginAutoContinue(evt,report,allowed=()=>true,paused=()=>false,prepare=async()=>({ok:true}),manualDelay=()=>5000){
    if(!evt?.isTrusted||continueSession?.active()||!allowed()||quickBusy||pending||teaching||!context())return null;
    const e=editor(),href=location.href;
    if(!e||!safeEditor(e)||editorAudit().reason==="unique-scoped-editor-among-empty-fields")return null;
    let stopped=false,armed=false,idleAt=0,idleKind=null,inFlight=false,attemptAt=0,count=0,timer=null,manualUntil=0,editEpoch=0,generationAt=0;
    const bound=()=>!stopped&&allowed()&&location.href===href&&context()&&e.isConnected;
    const valid=()=>bound()&&!paused()&&editor()===e&&
      editorAudit().reason!=="unique-scoped-editor-among-empty-fields"&&!pending&&!teaching&&!all(document,menus).length&&!hasAttachments(e);
    const stop=(message="Автопродолжение выключено.")=>{
      if(stopped)return;stopped=true;clearInterval(timer);
      document.removeEventListener("click",cancelClick,true);
      document.removeEventListener("input",manualInput,true);
      document.removeEventListener("visibilitychange",lost);
      window.removeEventListener("blur",lost);window.removeEventListener("pagehide",lost);
      report(message,false,count);
    };
    const lost=()=>stop("Автопродолжение остановлено: чат потерял фокус или изменился.");
    const cancelClick=event=>{
      if(event.isTrusted&&event.target instanceof Element&&event.target.closest(stopControls))stop("Автопродолжение остановлено пользователем.");
    };
    const manualInput=event=>{
      if(!event.isTrusted||!(event.target===e||e.contains(event.target))||quickBusy)return;
      editEpoch++;manualUntil=performance.now()+Math.max(1000,Math.min(300000,Number(manualDelay())||5000));
      armed=false;idleAt=0;idleKind=null;generationAt=0;
      report("Автопродолжение: пауза ручного ввода.",true,count);
    };
    async function step(){
      if(stopped||inFlight)return;
      if(!bound()){stop("Автопродолжение остановлено: контекст не подтверждён.");return;}
      if(!valid()){
        // No replay of a completion that occurred during a transient ambiguity.
        armed=false;idleAt=0;idleKind=null;generationAt=0;
        if(attemptAt&&performance.now()-attemptAt>15000){stop("Новая генерация не подтверждена. Повторной отправки нет.");return;}
        report("Автопродолжение: пауза, жду подтверждённый редактор и новую генерацию.",true,count);return;
      }
      const state=completionState(e);
      if(state.generating){if(!armed)generationAt=performance.now();armed=true;idleAt=0;idleKind=null;attemptAt=0;report("Автопродолжение: ожидаю завершения ответа.",true,count);return;}
      if(attemptAt){
        if(performance.now()-attemptAt>15000)stop("Новая генерация не подтверждена. Повторной отправки нет.");
        return;
      }
      if(manualUntil){
        if(performance.now()<manualUntil||clean(e.value??e.innerText)){
          idleAt=0;idleKind=null;report("Автопродолжение: пауза ручного ввода; черновик не изменяется.",true,count);return;
        }
        manualUntil=0;report(armed?"Автопродолжение: проверяю новый ответ.":"Автопродолжение: ожидаю новую генерацию.",true,count);
      }
      if(!armed)return;
      if(!state.idleControl||!quickContext(e,href)){idleAt=0;idleKind=null;report("Автопродолжение: ожидаю подтверждённую стрелку или голосовую кнопку.",true,count);return;}
      if(all(document,"[role=alert]").some(x=>clean(x.innerText))){stop("Автопродолжение остановлено: видимое предупреждение в чате.");return;}
      if(clean(e.value??e.innerText)){stop("В редакторе черновик. Автопродолжение остановлено.");return;}
      if(!idleAt||idleKind!==state.idleControl){idleKind=state.idleControl;idleAt=performance.now();report("Автопродолжение: проверка завершения (2 с).",true,count);return;}
      if(performance.now()-idleAt<2000)return;
      armed=false;idleAt=0;inFlight=true;
      try{
        const epoch=editEpoch;
        const prepareGuard=()=>bound()&&editor()===e&&editEpoch===epoch&&!teaching&&!quickBusy&&!hasAttachments(e)&&!all(document,stopControls).length&&!clean(e.value??e.innerText);
        const plan=await prepare(prepareGuard,generationAt);
        if(stopped)return;
        if(editEpoch!==epoch){report("Автопродолжение: ручной ввод, жду новую генерацию.",true,count);return;}
        if(!plan?.ok){stop(plan?.message||"Автопродолжение: модель не подтверждена; отправки нет.");return;}
        if(!prepareGuard()||!valid()||(plan.guard&&!plan.guard())){stop("Автопродолжение: контекст изменился до отправки.");return;}
        const sendGuard=()=>valid()&&editEpoch===epoch&&(!plan.preference||plan.preference())&&(!plan.target||(()=>{const b=opener();return !!b&&level(b)===plan.target.toLowerCase();})());
        const result=await sendConfirmed("продолжай",sendGuard,4,(retry,reason)=>report("Автопродолжение: проверка кнопки через 3 с ("+retry+"/4; "+reason+").",true,count));
        if(stopped)return;
        if(lastQuickReason!=="click-attempted"||!result.startsWith("Команда передана кнопке отправки.")){stop(result);return;}
        count++;attemptAt=performance.now();
        if(count>=10){stop("Автопродолжение: 10 попыток отправки. Лимит сеанса; включите заново при необходимости.");return;}
        report("Команда передана кнопке. Ожидаю новую генерацию; повтора нет.",true,count);
      }catch{stop("Автопродолжение остановлено: отправка не подтверждена.");}
      finally{inFlight=false;}
    }
    continueSession={active:()=>!stopped,stop};
    document.addEventListener("click",cancelClick,true);
    document.addEventListener("input",manualInput,true);
    document.addEventListener("visibilitychange",lost);
    window.addEventListener("blur",lost);window.addEventListener("pagehide",lost);
    timer=setInterval(()=>void step(),250);
    report("Автопродолжение: ожидаю новую генерацию.",true,count);
    return continueSession;
  }
  globalThis.PMProModelPicker = Object.freeze({ inspect, diagnose, choose, beginCalibration, quickCommands, sendQuick, modelReadiness, beginAutoContinue,
    isBusy:()=>pending||teaching||quickBusy,autoBind:(allowed=()=>true)=>choose("instant",allowed,true) });
})();

