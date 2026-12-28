/* WebView native toolbar adapter. Composer/send semantics extracted from Chrome 0.3.5
 * 51deb6d586b827bddad01585510b6f8d9daec703; user click is authorized by the native Activity, not a forged DOM event.
 * No global callable bridge; the Activity injects into a lexical namespace. */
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
  function sendButton(e){
    const buttons=[...new Set(composerChain(e).flatMap(p=>all(p,"button,[role='button']").filter(b=>!b.closest(menus)&&
        ((b.getAttribute("data-testid")==="send-button" && (!b.getAttribute("aria-label")||sendLabels.has(clean(b.getAttribute("aria-label")))))||names(b).some(n=>sendLabels.has(n))))))];
    return buttons.length===1?buttons[0]:null;
  }
  function hasAttachments(e){
    return !!e.querySelector("img,video,audio,iframe,[contenteditable=false]")||
      composerChain(e).some(p=>all(p,attachmentControls).length);
  }
  function quickContext(e,href){
    return location.href===href&&context()&&!all(document,menus).length&&
      editorAudit().reason!=="unique-scoped-editor-among-empty-fields"&&
      editor()===e&&safeEditor(e)&&!!composerModel(e).button&&
      all(document,editables).every(other=>other===e||e.contains(other))&&
      !all(document,stopControls).length&&!hasAttachments(e);
  }
  let quickBusy=false,lastQuickAt=-Infinity, lastQuickReason="not-checked";
  const editorFocused=e=>document.activeElement===e||e.contains(document.activeElement);
  const exactText=(e,command)=>e.value===command||e.value===undefined&&
    e.textContent===command&&typeof e.innerText==="string"&&e.innerText.replace(/\n$/,"")===command;
  const quickResult=(reason,message)=>{lastQuickReason=reason;return message;};
  async function sendNative(index,allowed=()=>false){
    const command=Number.isInteger(index)&&index>=0&&index<6?quickCommands[index]?.text:null;
    if(quickBusy||!quickCommands.some(c=>c.text===command)||!allowed())return quickResult("invalid-action","Команда не выполнена: действие не подтверждено.");
    if(performance.now()-lastQuickAt<1200)return quickResult("duplicate","Повторное нажатие заблокировано. Дождитесь ответа.");
    const issue=preflight();if(issue)return quickResult("preflight",issue);
    const e=editor(),href=location.href;
    if(!e||!quickContext(e,href))return quickResult("composer-guard","Команда отменена: редактор, вложение или меню требуют проверки.");
    // The empty composer may show a microphone instead of Send. The native
    // control must appear and be uniquely confirmed AFTER staging exact text.
    quickBusy=true;
    try{
      e.focus({preventScroll:true});
      if(!allowed()||!quickContext(e,href)||!editorFocused(e)||(e.value??e.innerText).replace(/\n$/,"").length>0)return quickResult("focus-or-draft","Команда отменена: редактор изменился.");
      // Native text insertion produces the normal input event; do not set
      // app internals, submit a form, forge Enter or force a disabled control.
      const inserted=document.execCommand("insertText",false,command);
      if(!inserted||!exactText(e,command))return quickResult("insert-unconfirmed","Вставка не подтверждена. Проверьте редактор.");
      const guard=()=>allowed()&&quickContext(e,href)&&editorFocused(e)&&exactText(e,command);
      const b=await until(()=>{const b=sendButton(e);return b&&enabled(b)&&hit(b)?b:null;},guard,1600);
      if(!b||!guard()||sendButton(e)!==b||!enabled(b)||!hit(b))
        return quickResult("send-unconfirmed","Команда оставлена в редакторе. Отправка не подтверждена; проверьте вручную.");
      // One click only, no automatic retry or replay. A click is not proof
      // of receipt, even if the page clears the editor.
      lastQuickAt=performance.now();b.click();
      return quickResult("click-attempted","Команда передана кнопке отправки. Проверьте ответ в чате.");
    }catch{return "Команда не подтверждена. Проверьте редактор и чат; повторной отправки нет.";}
    finally{quickBusy=false;}
  }

  globalThis.PMProNativeQuick=Object.freeze({sendNative});
})();
