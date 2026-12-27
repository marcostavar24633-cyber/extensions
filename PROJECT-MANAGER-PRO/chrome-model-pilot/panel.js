(() => {
  "use strict";
  if (window.top!==window || location.origin!=="https://chatgpt.com" ||
      document.getElementById("pmp-chrome-model-pilot")) return;
  const host=document.createElement("div");
  host.id="pmp-chrome-model-pilot";
  host.style.cssText="position:fixed;top:72px;right:12px;z-index:2147483646;max-width:calc(100vw - 24px)";
  const root=host.attachShadow({mode:"closed"}), style=document.createElement("style");
  style.textContent=":host{font:13px system-ui;color:#fff}button,textarea{font:inherit;box-sizing:border-box;color:#fff;background:#26334c;border:1px solid #65738a;border-radius:8px;padding:8px}button{cursor:pointer}button:disabled{opacity:.5}section{display:grid;gap:8px;background:#152036;border:1px solid #65738a;border-radius:12px;padding:12px;width:260px;max-width:calc(100vw - 48px);box-shadow:0 7px 24px #0005}section[hidden]{display:none}textarea{width:100%;resize:vertical;min-height:76px}output{white-space:pre-wrap;overflow-wrap:anywhere;min-height:20px}small{color:#bdc8da}button:focus-visible,textarea:focus-visible{outline:2px solid #8bb7ff}";
  root.append(style);
  const toggle=document.createElement("button");
  toggle.textContent="PM · Модель 0.1.7";toggle.setAttribute("aria-expanded","false");
  const section=document.createElement("section");section.hidden=true;
  const direct=document.createElement("div");
  direct.style.cssText="display:grid;grid-template-columns:1fr 1fr 1fr;gap:6px";
  const instant=document.createElement("button");instant.textContent="Instant";
  const medium=document.createElement("button");medium.textContent="Средний";
  const high=document.createElement("button");high.textContent="High";
  direct.append(instant,medium,high);section.append(direct);
  const label=document.createElement("label");label.textContent="Последний завершённый ответ (необязательно)";
  const input=document.createElement("textarea");
  input.maxLength=100000;input.placeholder="Вставьте завершённый ответ с MODEL_NEXT";input.setAttribute("aria-label","Завершённый ответ MODEL_NEXT");
  label.append(input);section.append(label);
  // Keep keyboard/clipboard events inside the panel. Do not read the clipboard
  // unless the user actually pastes in this field. No clipboard permission.
  for(const type of ["pointerdown","mousedown","click","keydown","keyup","keypress","beforeinput","input","copy","cut","paste","focusin","focusout"])
    root.addEventListener(type,event=>event.stopPropagation());
  input.addEventListener("click",()=>input.focus({preventScroll:true}));
  input.addEventListener("paste",event=>{
    event.stopPropagation();
    if(!event.isTrusted||!event.clipboardData)return;
    event.preventDefault();
    const text=event.clipboardData.getData("text/plain");
    const from=input.selectionStart??input.value.length,to=input.selectionEnd??from;
    const room=Math.max(0,input.maxLength-(input.value.length-(to-from)));
    input.setRangeText(text.slice(0,room),from,to,"end");
  });
  const note=document.createElement("small");note.textContent="Только выбор модели. Ответ и журнал не сохраняются; сообщения не отправляются.";
  const status=document.createElement("output");status.setAttribute("aria-live","polite");
  const apply=document.createElement("button");apply.textContent="Применить MODEL_NEXT";
  const inspect=document.createElement("button");inspect.textContent="Диагностика";
  const clear=document.createElement("button");clear.textContent="Очистить";
  const teach=document.createElement("button");teach.textContent="Калибровка ползунка";
  const teachHigh=document.createElement("button");teachHigh.textContent="Калибровать High";
  const read=document.createElement("button");read.textContent="Прочитать последний ответ";
  const auto=document.createElement("button");auto.textContent="Автовыбор: выкл";auto.setAttribute("aria-pressed","false");
  const scrollToggle=document.createElement("button");scrollToggle.textContent="Автопрокрутка: выкл";scrollToggle.setAttribute("aria-pressed","false");
  const jump=document.createElement("button");jump.textContent="В конец чата";
  const scrollStatus=document.createElement("small");scrollStatus.setAttribute("aria-live","polite");
  const scroll=PMProChatScroll.create((message,on,paused)=>{scrollToggle.textContent=on?(paused?"Автопрокрутка: пауза":"Автопрокрутка: вкл"):"Автопрокрутка: выкл";scrollToggle.setAttribute("aria-pressed",String(on));scrollStatus.textContent=message;});
  section.append(read,auto,scrollToggle,jump,scrollStatus,apply,teach,teachHigh,inspect,clear,note,status);
  scrollToggle.addEventListener("click",e=>{if(!e.isTrusted)return;
    if(scroll.enabled())scroll.stop();else if(!scroll.start())scrollStatus.textContent="Откройте активный чат.";
  });
  jump.addEventListener("click",e=>{if(!e.isTrusted)return;if(!scroll.jump())scrollStatus.textContent="Область прокрутки не распознана или открыто меню.";});
  let running=false,watcher=null;
  const syncAuto=()=>{const on=!!watcher?.active();auto.textContent=on?"Автовыбор: вкл":"Автовыбор: выкл";auto.setAttribute("aria-pressed",String(on));};
  function stopAuto(){watcher?.stop();watcher=null;syncAuto();}
  const show=open=>{section.hidden=!open;toggle.setAttribute("aria-expanded",String(open));};
  function boundChat(){return /^\/(?:g\/[^/]+\/)?c\/[a-z0-9-]+\/?$/i.test(location.pathname);}
  toggle.addEventListener("click",e=>{
    if(!e.isTrusted||running)return;
    show(section.hidden);
    if(section.hidden)stopAuto();
    if(!section.hidden)status.textContent=boundChat()?PMProModelPicker.inspect():"Откройте существующий чат.";
  });
  inspect.addEventListener("click",e=>{
    if(!e.isTrusted||running)return;
    status.textContent=PMProModelPicker.inspect()+"\n"+PMProModelPicker.diagnose()+"\n"+PMProResponseWatcher.diagnose()+"\n"+scroll.diagnose();
    status.textContent+="\nЧерез 5 секунд повторная диагностика. Можно открыть штатное меню Instant вручную.";
    setTimeout(()=>{if(!running&&!section.hidden)status.textContent=PMProModelPicker.inspect()+"\n"+PMProModelPicker.diagnose()+"\n"+PMProResponseWatcher.diagnose()+"\n"+scroll.diagnose();},5000);
  });
  teach.addEventListener("click",e=>{
    if(!e.isTrusted||running)return;
    stopAuto();
    if(!PMProModelPicker.beginCalibration(message=>{status.textContent=message;}))status.textContent="Дождитесь завершения ответа и очистите редактор.";
  });
  teachHigh.addEventListener("click",e=>{if(!e.isTrusted||running)return;
    if(!PMProModelPicker.beginCalibration(message=>{status.textContent=message;},true))status.textContent="Сначала откалибруйте Instant и Средний в пустом чате.";});
  clear.addEventListener("click",e=>{if(!e.isTrusted||running)return;input.value="";status.textContent="Очищено.";});
  async function choose(target,guard=()=>true){
    if(running)return;
    if(!target){status.textContent="Последняя строка MODEL_NEXT не подтверждена.";return;}
    if(target==="STOP"){stopAuto();status.textContent="STOP: выбор модели отменён. Пилот не отправляет сообщения.";return;}
    if(!PMProRecommendation.supported(target)){status.textContent="Этот режим пока не поддержан пилотом. Выберите вручную.";return;}
    if(!boundChat()){status.textContent="Откройте существующий чат.";return;}
    running=true;const href=location.href;
    const buttons=[toggle,apply,teach,teachHigh,inspect,clear,instant,medium,high,read];
    for(const b of buttons)b.disabled=true;
    input.disabled=true;
    status.textContent="Переключение модели…";
    show(true);
    try { status.textContent=await PMProModelPicker.choose(target.toLowerCase(),()=>location.href===href&&guard()); }
    catch { status.textContent="Выбор не подтверждён. Проверьте вручную."; }
    finally {
      running=false;input.disabled=false;
      if(!host.isConnected&&location.href===href&&!document.getElementById(host.id))document.documentElement.append(host);
      for(const b of buttons)b.disabled=false;
      show(true);syncAuto();
    }
    return status.textContent;
  }
  instant.addEventListener("click",e=>{if(e.isTrusted&&!running){stopAuto();void choose("INSTANT");}});
  medium.addEventListener("click",e=>{if(e.isTrusted&&!running){stopAuto();void choose("MEDIUM");}});
  high.addEventListener("click",e=>{if(e.isTrusted&&!running){stopAuto();void choose("HIGH");}});
  apply.addEventListener("click",e=>{
    if(!e.isTrusted||running)return;
    stopAuto();
    const target=PMProRecommendation.parse(input.value);
    input.value="";
    void choose(target);
  });
  read.addEventListener("click",async e=>{
    if(!e.isTrusted||running)return;stopAuto();const href=location.href;
    read.disabled=true;status.textContent="Проверка завершённого ответа…";
    try{const s=await PMProResponseWatcher.read();
      if(location.href!==href||s.state!=="completed"){status.textContent="Завершение не подтверждено: "+s.state+". Используйте ручную вставку.";return;}
      await choose(s.target,()=>location.href===href&&PMProResponseWatcher.same(s,PMProResponseWatcher.snapshot(true)));
    }finally{read.disabled=false;}
  });
  auto.addEventListener("click",e=>{
    if(!e.isTrusted)return;
    if(watcher?.active()){stopAuto();status.textContent="Автовыбор выключен.";return;}
    if(running||!boundChat())return;
    watcher=PMProResponseWatcher.watch(message=>{status.textContent=message;syncAuto();},(target,guard)=>choose(target,guard));syncAuto();
  });
  window.addEventListener("pagehide",()=>{stopAuto();scroll.stop();input.value="";});
  root.append(toggle,section);
  document.documentElement.append(host);
})();
