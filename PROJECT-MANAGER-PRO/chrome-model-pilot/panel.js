(() => {
  "use strict";
  if (window.top!==window || location.origin!=="https://chatgpt.com" ||
      document.getElementById("pmp-chrome-model-pilot")) return;
  const host=document.createElement("div");
  host.id="pmp-chrome-model-pilot";
  host.style.cssText="position:fixed;top:72px;right:12px;z-index:2147483646;max-width:calc(100vw - 24px);pointer-events:auto";
  const root=host.attachShadow({mode:"closed"}), style=document.createElement("style");
  style.textContent=`:host{font:12px/1.35 system-ui;color:#e8edf5;display:block;width:280px;max-width:calc(100vw - 24px)}*{box-sizing:border-box}button{pointer-events:auto;touch-action:manipulation}[hidden]{display:none!important}button,textarea,input[type=number]{font:inherit;color:inherit;background:#26334c;border:1px solid #526078;border-radius:7px;padding:6px;min-width:0}button{cursor:pointer;min-height:30px}button:disabled{opacity:.48;cursor:default}button[aria-pressed=true]{background:#144e4c;border-color:#4ac0a5;color:#d6fff2}button:focus-visible,textarea:focus-visible,input:focus-visible,summary:focus-visible{outline:2px solid #8bb7ff}header{display:flex;gap:5px;align-items:center;background:#152036;border:1px solid #65738a;border-radius:10px;padding:5px;box-shadow:0 5px 18px #0004}header button:first-child{flex:1;text-align:left;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;background:transparent;border:0;font-weight:600}header .handle{touch-action:none;cursor:grab;min-width:28px}section{display:grid;gap:5px;background:#152036;border:1px solid #65738a;border-radius:10px;padding:7px;margin-top:3px;width:100%;box-shadow:0 7px 24px #0005;max-height:calc(100vh - 116px);overflow:auto}.row{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:5px}.tools{display:grid;grid-template-columns:1fr 1fr 1fr;gap:5px}.quick{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:5px}.quick button{font-size:11px;line-height:1.2;padding:5px 3px}.sub{display:grid;gap:5px;border-top:1px solid #44516a;padding-top:6px}textarea{width:100%;resize:vertical;min-height:64px;display:block;margin-top:4px}output{display:block;white-space:pre-wrap;overflow-wrap:anywhere;max-height:44px;overflow:auto;color:#d9e5f4}small{color:#bdc8da}.diagnostic{white-space:pre-wrap;overflow-wrap:anywhere;max-height:150px;overflow:auto}.timing summary{cursor:pointer;padding:7px 0;font-weight:600}.timing-grid{display:grid;gap:8px}.timing-row{display:grid;grid-template-columns:minmax(0,1fr) 78px 20px;align-items:center;gap:5px}.timing-row input{width:100%;text-align:right;font-variant-numeric:tabular-nums}.mode{font-variant-numeric:tabular-nums;color:#a5efda;font-weight:600;font-size:11px;white-space:nowrap}`;
  root.append(style);
  const toggle=document.createElement("button");
  toggle.textContent="AutoClick Pro 0.4.15";toggle.setAttribute("aria-expanded","false");
  const header=document.createElement("header"),mode=document.createElement("span"),handle=document.createElement("button");mode.className="mode";mode.textContent="—";handle.className="handle";handle.textContent="↕";handle.title="Переместить панель";handle.setAttribute("aria-label","Переместить панель");header.append(toggle,mode,handle);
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
  label.append(input);
  // Keep keyboard/clipboard events inside the panel. Do not read the clipboard
  // unless the user actually pastes in this field. No clipboard permission.
  for(const type of ["pointerdown","mousedown","click","keydown","keyup","keypress","beforeinput","input","change","copy","cut","paste","focusin","focusout"])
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
  const note=document.createElement("small");note.textContent="При двух включённых режимах: сначала подтверждение модели, затем «продолжай». До 10 отправок; черновик не заменяется.";
  const status=document.createElement("output");status.setAttribute("aria-live","polite");
  const apply=document.createElement("button");apply.textContent="Применить MODEL_NEXT";
  const inspect=document.createElement("button");inspect.textContent="Диагностика";
  const clear=document.createElement("button");clear.textContent="Очистить";
  const teach=document.createElement("button");teach.textContent="Калибровка ползунка";
  teach.textContent="Калибровка трёх моделей";
  const autoBind=document.createElement("button");autoBind.textContent="Автопривязка моделей";
  const bindMessages=document.createElement("button");bindMessages.textContent="Привязать сообщения";
  const read=document.createElement("button");read.textContent="Прочитать последний ответ";
  const auto=document.createElement("button");auto.textContent="Автовыбор: вкл";auto.setAttribute("aria-pressed","true");
  const autoContinue=document.createElement("button");autoContinue.textContent="Автопродолжение: выкл";autoContinue.setAttribute("aria-pressed","false");
  const scrollToggle=document.createElement("button");scrollToggle.textContent="Автопрокрутка: вкл";scrollToggle.setAttribute("aria-pressed","true");
  const jump=document.createElement("button");jump.textContent="В конец чата";
  const scrollStatus=document.createElement("small");scrollStatus.setAttribute("aria-live","polite");
  const scroll=PMProChatScroll.create((message,on,paused)=>{syncScroll();scrollStatus.textContent=message;scrollToggle.title=message;});
  const settings=document.createElement("button");settings.textContent="Настройки";settings.setAttribute("aria-expanded","false");
  const options=document.createElement("div");options.className="sub";options.hidden=true;options.append(label,read,bindMessages,autoBind,teach,clear,note);
  const timingDetails=document.createElement("details");timingDetails.className="timing";
  const timingTitle=document.createElement("summary");timingTitle.textContent="Время и интервалы (сек.)";
  const timingGrid=document.createElement("div");timingGrid.className="timing-grid";
  const timingFields={};
  for(const [name,f] of Object.entries(PMProTiming.fields)){
    const row=document.createElement("label");row.className="timing-row";
    const caption=document.createElement("span");caption.textContent=f.label;
    const value=document.createElement("input");value.type="number";value.min=String(f.min);value.max=String(f.max);value.step=String(f.step);
    value.value=String(f.default);value.dataset.timing=name;value.title=f.min+"–"+f.max+" сек.";
    const unit=document.createElement("small");unit.textContent="с";
    row.append(caption,value,unit);timingGrid.append(row);timingFields[name]=value;
    value.addEventListener("change",e=>{
      if(!e.isTrusted)return;
      if(!PMProTiming.valid(name,value.valueAsNumber)){
        value.value=String(timings[name]);status.textContent="Допустимо: "+f.min+"–"+f.max+" сек., шаг "+f.step+".";return;
      }
      saveTiming({[name]:value.valueAsNumber});
    });
  }
  const timingNote=document.createElement("small");timingNote.textContent="Пауза автовыбора добавляется только после проверки завершения ответа. Защитные проверки не сокращаются.";
  const resetTiming=document.createElement("button");resetTiming.textContent="Сбросить интервалы";
  resetTiming.addEventListener("click",e=>{if(e.isTrusted)saveTiming(PMProTiming.defaults());});
  timingGrid.append(timingNote,resetTiming);timingDetails.append(timingTitle,timingGrid);options.append(timingDetails);

  const updateButton=document.createElement("button");updateButton.textContent="Обновить";options.append(updateButton);
  updateButton.addEventListener("click",async e=>{if(!e.isTrusted||running||manualBusy)return;try{const result=await chrome.runtime.sendMessage({type:"open-update-page"});if(!result?.ok)throw Error("not opened");}catch{status.textContent="Откройте параметры AutoClick Pro через chrome://extensions.";}});
  const diagnostic=document.createElement("div");diagnostic.className="sub diagnostic";diagnostic.hidden=true;
  const copyDiagnostic=document.createElement("button");copyDiagnostic.textContent="Скопировать диагностику";
  copyDiagnostic.style.cssText="position:sticky;top:0;z-index:1";
  const diagnosticText=document.createElement("div");
  const diagnosticFallback=document.createElement("textarea");diagnosticFallback.hidden=true;diagnosticFallback.readOnly=true;diagnosticFallback.setAttribute("aria-label","Диагностика для копирования");
  diagnostic.append(copyDiagnostic,diagnosticText,diagnosticFallback);
  inspect.setAttribute("aria-expanded","false");
  const switches=document.createElement("div");switches.className="row";switches.append(auto,scrollToggle);
  const visualStatus=document.createElement("small");visualStatus.textContent="OCR: выкл · для доступа нажмите значок расширения в Chrome.";options.prepend(autoContinue,visualStatus);
  const visual=globalThis.PMProVisual?.create((message,on)=>{visualStatus.textContent="OCR: "+message+(on?"":" · нажмите значок расширения");});
  const tools=document.createElement("div");tools.className="tools";tools.append(jump,settings,inspect);
  scrollStatus.hidden=false;
  const quick=document.createElement("div");quick.className="quick";quick.setAttribute("role","group");quick.setAttribute("aria-label","Быстрые команды");
  const extraQuick=document.createElement("div");extraQuick.className="quick";options.append(extraQuick);
  const stopAutomation=document.createElement("button");stopAutomation.textContent="СТОП · Автоматика";
  stopAutomation.title="Выключить автовыбор, автопродолжение и автопрокрутку";
  options.append(stopAutomation);
  stopAutomation.addEventListener("click",e=>{if(!e.isTrusted)return;continueMode?.stop();setPreference("auto",false);setPreference("scroll",false);status.textContent="Автоматика отключена. Повторных отправок нет.";});
  const quickButtons=PMProModelPicker.quickCommands.map((command,index)=>{
    const b=document.createElement("button");b.textContent=command.label;b.title=command.text;
    b.addEventListener("click",async e=>{
      if(!e.isTrusted)return;
      if(running||manualBusy||PMProModelPicker.isBusy()){
        lastQuick="Команда не отправлена: операция или калибровка ещё выполняется.";status.textContent=lastQuick;return;
      }
      manualBusy=true;for(const button of quickButtons)button.disabled=true;
      try{lastQuick=await PMProModelPicker.sendQuick(e,command.text,()=>manualBusy&&!running&&host.isConnected);status.textContent=lastQuick;}
      catch{lastQuick="Команда не подтверждена. Проверьте чат; повтора нет.";status.textContent=lastQuick;}
      finally{manualBusy=false;for(const button of quickButtons)button.disabled=false;}
    });
    (index<6?quick:extraQuick).append(b);return b;
  });
  section.append(switches,quick,apply,tools,status,scrollStatus,options,diagnostic);
  settings.addEventListener("click",e=>{if(!e.isTrusted)return;options.hidden=!options.hidden;settings.setAttribute("aria-expanded",String(!options.hidden));if(!options.hidden){diagnostic.hidden=true;cancelDiagnostic();inspect.setAttribute("aria-expanded","false");}});
  scrollToggle.addEventListener("click",e=>{if(!e.isTrusted)return;
    setPreference("scroll",!prefs.scroll);
  });
  jump.addEventListener("click",e=>{if(!e.isTrusted)return;if(!scroll.jump())status.textContent="Область прокрутки не распознана или открыто меню.";});
  let continueMode=null,continueActive=false,lastContinue="—";
  let running=false,manualBusy=false,watcher=null,lastChoice="—",lastRead="—",lastQuick="—",lastAuto="—";
  // Persistent intent is independent from a page-bound, safety-checked runtime.
  // New chat/focus gap/reload rebases the watcher, never replays an old reply.
  let prefs={auto:true,scroll:true},prefsReady=false,leaving=false,engineHref="",manualKeys=new Set();
  const keys={auto:"chromeAutoSelectEnabledV1",scroll:"chromeAutoScrollEnabledV1"};
  let timings=PMProTiming.defaults(),timingEdits=new Set(),diagnosticTimer=null;
  function syncTiming(){
    for(const name of Object.keys(timingFields))timingFields[name].value=String(timings[name]);
    scroll.configure(timings.idle,timings.scroll);
  }
  function saveTiming(values){
    const changed={};
    for(const [name,value] of Object.entries(values)){
      if(!PMProTiming.valid(name,value))continue;
      timings[name]=value;timingEdits.add(name);changed[PMProTiming.fields[name].key]=value;
    }
    syncTiming();if(!diagnostic.hidden)refreshDiagnostic();
    status.textContent="Интервалы применены.";
    if(storage)void storage.set(changed).catch(()=>{status.textContent="Не удалось сохранить интервалы. Они действуют в этой вкладке.";});
  }
  const activeChat=()=>boundChat()&&document.visibilityState==="visible"&&document.hasFocus()&&host.isConnected;
  const syncAuto=()=>{auto.textContent=prefs.auto?(continueActive?"Автовыбор: в цикле":"Автовыбор: вкл"):"Автовыбор: выкл";auto.setAttribute("aria-pressed",String(prefs.auto));};
  function syncScroll(){scrollToggle.textContent=prefs.scroll?(scroll.paused()?"Автопрокрутка: пауза":"Автопрокрутка: вкл"):"Автопрокрутка: выкл";scrollToggle.setAttribute("aria-pressed",String(prefs.scroll));}
  function stopAuto(){watcher?.stop();watcher=null;syncAuto();}
  function ensureRuntime(){
    if(!prefsReady||leaving)return;
    if(!host.isConnected&&boundChat()&&document.visibilityState==="visible"&&!document.getElementById(host.id)){
      // Restore only our own panel. No queued work is replayed.
      stopAuto();scroll.stop();document.documentElement.append(host);
      status.textContent="Панель восстановлена. Автоматика ждёт новый запрос.";
    }
    if(!activeChat()||engineHref!==location.href){stopAuto();scroll.stop();engineHref=location.href;}
    if(!activeChat()||manualBusy||running||PMProModelPicker.isBusy())return;
    if(continueActive&&watcher)stopAuto();
    if(prefs.auto&&!continueActive&&!watcher?.active())watcher=PMProResponseWatcher.watch(message=>{lastAuto=message;syncAuto();auto.title=message;},(target,guard)=>choose(target,()=>prefs.auto&&guard()),()=>manualBusy||running||PMProModelPicker.isBusy(),true,()=>timings.model);
    if(!prefs.auto&&watcher)stopAuto();
    if(prefs.scroll&&!scroll.enabled())scroll.start();
    if(!prefs.scroll&&scroll.enabled())scroll.stop();
    syncAuto();syncScroll();
  }
  function setPreference(key,on){
    prefs[key]=on;manualKeys.add(key);
    if(!on){if(key==="auto"){stopAuto();visual?.stop();}else scroll.stop();}
    if(storage)void storage.set({[keys[key]]:on}).catch(()=>{status.textContent="Не удалось сохранить настройку. Она действует в этой вкладке.";});
    syncAuto();syncScroll();ensureRuntime();
  }
  autoContinue.addEventListener("click",event=>{
    if(!event.isTrusted||running||manualBusy)return;
    if(continueMode?.active()){continueMode.stop();return;}
    const href=location.href;
    let cycleBase=prefs.auto?PMProResponseWatcher.continuationBase():null;
    const prepare=async (guard,generationAt)=>{
      if(!prefs.auto){cycleBase=null;lastAuto="Автовыбор выключен; только автопродолжение.";return {ok:true,preference:()=>!prefs.auto};}
      if(!cycleBase)return {ok:false,message:"Автовыбор включён посреди цикла. Включите автопродолжение заново."};
      const r=PMProResponseWatcher,active=()=>guard()&&prefs.auto&&location.href===href;
      const fail=message=>{lastAuto=message;return {ok:false,message};};
      manualBusy=true;
      try{
        lastAuto="Автовыбор: проверяю новый завершённый ответ.";status.textContent=lastAuto;
        let first=r.continuationSnapshot(cycleBase),ocr=null;
        if(!first&&visual?.active()){
          ocr=await visual.read(cycleBase,active,generationAt);
          // Prefer the normal reader if it independently becomes confirmed.
          first=r.continuationSnapshot(cycleBase);
          if(first)ocr=null;
          else if(ocr)first={target:ocr.target,reason:null};
        }
        if(!first)return fail("Автовыбор: новый ответ не подтверждён; отправки нет."+(visual?.active()?" OCR: "+visual.status():""));
        const until=performance.now()+1100+PMProTiming.ms("model",timings.model);
        while(performance.now()<until){if(!active())return fail("Автовыбор: контекст изменился; отправки нет.");await new Promise(resolve=>setTimeout(resolve,100));}
        const stable=()=>active()&&(ocr?visual.valid(ocr,cycleBase):r.sameContinuation(first,r.continuationSnapshot(cycleBase,true)));
        if(!stable())return fail("Автовыбор: ответ изменился; отправки нет.");
        if(first.reason||first.target==="STOP"||first.target&&!PMProRecommendation.supported(first.target))return fail("Автовыбор: STOP или неподтверждённая директива; отправки нет.");
        if(first.target){
          const result=await choose(first.target,stable);
          if(!result||!(/^(Подтверждено:|Уже выбрана:)/.test(result))||/Меню не закрылось|Меню оставлено открытым/.test(result)||!stable())return fail("Автовыбор: модель не подтверждена; отправки нет.");
          lastAuto="Автовыбор: "+result+(ocr?" · локальное OCR":"");
        }else lastAuto="Автовыбор: в подтверждённом ответе нет MODEL_NEXT; модель не изменена.";
        const previous=cycleBase;cycleBase=r.continuationBase();
        return {ok:true,target:first.target,preference:()=>prefs.auto&&(!ocr||visual.authorized(ocr)),guard:()=>active()&&(ocr?visual.valid(ocr,previous):r.sameContinuation(first,r.continuationSnapshot(previous,true)))};
      }catch{return fail("Автовыбор: ошибка чтения или выбора; отправки нет.");}
      finally{manualBusy=false;}
    };
    const session=PMProModelPicker.beginAutoContinue(event,(message,on,count)=>{
      continueActive=on;if(!on)visual?.stop();lastContinue=message+" ("+count+"/10)";
      autoContinue.textContent=on?(message.includes("пауза ручного ввода")?"Автопродолжение: пауза":"Автопродолжение: вкл"):"Автопродолжение: выкл";
      autoContinue.setAttribute("aria-pressed",String(on));status.textContent=lastContinue;syncAuto();
    },()=>host.isConnected&&location.href===href&&!leaving,()=>running||manualBusy,prepare,()=>PMProTiming.ms("manualContinue",timings.manualContinue));
    if(session){continueMode=session;stopAuto();}
    else status.textContent="Автопродолжение недоступно: проверьте активный чат и редактор.";
  });
  const show=open=>{section.hidden=!open;toggle.setAttribute("aria-expanded",String(open));if(open&&host.style.left){const r=host.getBoundingClientRect();place(r.left,r.top);}if(!open){options.hidden=true;diagnostic.hidden=true;cancelDiagnostic();settings.setAttribute("aria-expanded","false");inspect.setAttribute("aria-expanded","false");}};
  function refreshMode(){if(!host.isConnected||document.visibilityState!=="visible"||running)return;const match=PMProModelPicker.inspect().match(/^Модель: (instant|medium|high)$/);const value=match?.[1]||"";mode.textContent=({instant:"Instant",medium:"Medium",high:"High"})[value]||"—";for(const [button,key] of [[instant,"instant"],[medium,"medium"],[high,"high"]])button.setAttribute("aria-pressed",String(key===value));}
  const placeKey="compactPanelPositionV1",storage=globalThis.chrome?.storage?.local;let drag=null,moved=false;
  async function loadPrefs(){
    if(storage)await Promise.all([
      ...Object.keys(keys).map(async key=>{try{const v=await storage.get(keys[key]);if(!manualKeys.has(key)&&typeof v[keys[key]]==="boolean")prefs[key]=v[keys[key]];}catch{}}),
      ...Object.entries(PMProTiming.fields).map(async([name,f])=>{try{const v=await storage.get(f.key);if(!timingEdits.has(name))timings[name]=PMProTiming.normalize(name,v[f.key]);}catch{}})
    ]);
    prefsReady=true;syncTiming();syncAuto();syncScroll();ensureRuntime();
  }
  const onStorage=(changes,area)=>{
    if(area!=="local")return;
    for(const key of Object.keys(keys))if(typeof changes[keys[key]]?.newValue==="boolean"){
      prefs[key]=changes[keys[key]].newValue;manualKeys.add(key);
      if(!prefs[key]){if(key==="auto"){stopAuto();visual?.stop();}else scroll.stop();}
    }
    let timingChanged=false;
    for(const [name,f] of Object.entries(PMProTiming.fields))if(Object.hasOwn(changes,f.key)){
      timings[name]=PMProTiming.normalize(name,changes[f.key]?.newValue);timingEdits.add(name);timingChanged=true;
    }
    if(timingChanged){syncTiming();if(!diagnostic.hidden)refreshDiagnostic();}
    syncAuto();syncScroll();ensureRuntime();
  };
  globalThis.chrome?.storage?.onChanged?.addListener(onStorage);
  const runtimeTimer=setInterval(ensureRuntime,500);
  function place(x,y){const r=host.getBoundingClientRect();host.style.right="auto";host.style.left=Math.max(0,Math.min(innerWidth-r.width,x))+"px";const top=Math.max(0,Math.min(Math.max(0,innerHeight-(section.hidden?38:Math.min(260,innerHeight))),y));host.style.top=top+"px";section.style.maxHeight=Math.max(50,innerHeight-top-48)+"px";}
  if(storage)void storage.get(placeKey).then(v=>{const p=v[placeKey];if(p&&Number.isFinite(p.x)&&Number.isFinite(p.y)&&!drag&&!moved)place(p.x,p.y);}).catch(()=>{});
  handle.addEventListener("pointerdown",e=>{if(!e.isTrusted||e.button!==0)return;const r=host.getBoundingClientRect();moved=true;drag={id:e.pointerId,x:e.clientX-r.left,y:e.clientY-r.top};handle.setPointerCapture(e.pointerId);e.preventDefault();});
  handle.addEventListener("pointermove",e=>{if(drag&&e.pointerId===drag.id)place(e.clientX-drag.x,e.clientY-drag.y);});
  function endDrag(e){if(!drag||e.pointerId!==drag.id)return;drag=null;const r=host.getBoundingClientRect();if(storage)void storage.set({[placeKey]:{x:r.left,y:r.top}}).catch(()=>{});}
  handle.addEventListener("pointerup",endDrag);handle.addEventListener("pointercancel",endDrag);
  window.addEventListener("resize",()=>{const r=host.getBoundingClientRect();if(host.style.left)place(r.left,r.top);});
  const modeTimer=setInterval(refreshMode,1200);
  function boundChat(){return /^\/(?:g\/[^/]+\/)?c\/[a-z0-9-]+\/?$/i.test(location.pathname);}
  toggle.addEventListener("click",e=>{
    if(!e.isTrusted||running||manualBusy)return;
    show(section.hidden);
    if(!section.hidden)status.textContent=boundChat()?PMProModelPicker.inspect():"Откройте существующий чат.";
  });
  const composerDiagnostic=()=>{const r=PMProModelPicker.modelReadiness();return r.generating?"stop-square":r.idleControl==="send"?"send-arrow":r.idleControl==="voice"?"voice-icon":"unknown";};
  const reportDiagnostic=()=>"Версия: 0.4.15\nПоследняя команда: "+lastQuick+"\nАвтопродолжение: "+lastContinue+"\nАвтовыбор: "+(continueActive&&prefs.auto?"в цикле: "+lastAuto:lastAuto)+"\nOCR: "+(visual?.status()||"выкл")+"\nПоследний выбор: "+lastChoice+"\nПоследнее чтение: "+lastRead+"\n"+PMProModelPicker.inspect()+"\n"+PMProModelPicker.diagnose()+"\n"+PMProResponseWatcher.diagnose(true)+"\n"+scroll.diagnose()+"\nКомпозер: "+composerDiagnostic()+"\nИнтервалы (сек.): простой="+timings.idle+"; прокрутка="+timings.scroll+"; автовыбор="+timings.model+"; ручной ввод="+timings.manualContinue+"; диагностика="+timings.diagnostic;
  copyDiagnostic.addEventListener("click",async e=>{
    if(!e.isTrusted||running||manualBusy)return;
    const value=reportDiagnostic();diagnosticText.textContent=value;
    try{await navigator.clipboard.writeText(value);diagnosticFallback.hidden=true;status.textContent="Диагностика скопирована, без текста чата.";}
    catch{diagnosticFallback.value=value;diagnosticFallback.hidden=false;diagnosticFallback.focus();diagnosticFallback.select();status.textContent="Нажмите Ctrl+C, чтобы скопировать выделенную диагностику.";}
  });
  function cancelDiagnostic(){clearTimeout(diagnosticTimer);diagnosticTimer=null;}
  function refreshDiagnostic(){
    cancelDiagnostic();diagnosticText.textContent=reportDiagnostic();
    if(timings.diagnostic===0)return;
    const href=location.href;
    diagnosticText.textContent+="\nЧерез "+timings.diagnostic+" сек. повторная диагностика. Можно открыть штатное меню вручную.";
    diagnosticTimer=setTimeout(()=>{
      diagnosticTimer=null;
      if(!running&&!manualBusy&&!diagnostic.hidden&&location.href===href&&document.visibilityState==="visible")
        diagnosticText.textContent=reportDiagnostic();
    },PMProTiming.ms("diagnostic",timings.diagnostic));
  }
  inspect.addEventListener("click",e=>{
    if(!e.isTrusted||running||manualBusy)return;
    diagnostic.hidden=!diagnostic.hidden;inspect.setAttribute("aria-expanded",String(!diagnostic.hidden));if(diagnostic.hidden){cancelDiagnostic();return;}
    options.hidden=true;settings.setAttribute("aria-expanded","false");
    diagnosticFallback.hidden=true;refreshDiagnostic();
  });
  autoBind.addEventListener("click",async e=>{
    if(!e.isTrusted)return;
    if(running||manualBusy||PMProModelPicker.isBusy()){
      status.textContent="Привязка недоступна: завершите текущий выбор или калибровку.";return;
    }
    // Pause the watcher through manualBusy, but preserve the user opt-in state.
    manualBusy=true;autoBind.disabled=true;status.textContent="Проверка расположения пяти точек…";
    try{status.textContent=await PMProModelPicker.autoBind(()=>manualBusy&&!running&&host.isConnected);}
    catch{status.textContent="Автопривязка не подтверждена. Используйте калибровку.";}
    finally{lastChoice=status.textContent;manualBusy=false;autoBind.disabled=false;refreshMode();}
  });
  bindMessages.addEventListener("click",e=>{
    if(!e.isTrusted||running||manualBusy)return;
    stopAuto();scroll.stop();manualBusy=true;
    if(!PMProResponseWatcher.beginCalibration((message,done)=>{status.textContent=message;if(done)manualBusy=false;})){
      manualBusy=false;status.textContent="Откройте активный чат без распознанных ролей сообщений.";
    }
  });
  teach.addEventListener("click",e=>{
    if(!e.isTrusted||running||manualBusy)return;
    stopAuto();
    if(!PMProModelPicker.beginCalibration(message=>{status.textContent=message;},false,true))status.textContent="Дождитесь завершения ответа и очистите редактор.";
  });
  clear.addEventListener("click",e=>{if(!e.isTrusted||running||manualBusy)return;input.value="";status.textContent="Очищено.";});
  async function choose(target,guard=()=>true){
    if(running)return;
    if(!target){status.textContent="Последняя строка MODEL_NEXT не подтверждена.";return;}
    if(target==="STOP"){stopAuto();status.textContent="STOP: текущий выбор отменён. Автовыбор сохранён для следующего запроса.";return;}
    if(!PMProRecommendation.supported(target)){status.textContent="Этот режим пока не поддержан пилотом. Выберите вручную.";return;}
    if(!boundChat()){status.textContent="Откройте существующий чат.";return;}
    running=true;const href=location.href;
    const buttons=[toggle,apply,teach,inspect,clear,instant,medium,high,read,settings,...quickButtons];
    for(const b of buttons)b.disabled=true;
    input.disabled=true;
    status.textContent="Переключение модели…";
    const wasOpen=!section.hidden;
    try { status.textContent=await PMProModelPicker.choose(target.toLowerCase(),()=>location.href===href&&guard()); }
    catch { status.textContent="Выбор не подтверждён. Проверьте вручную."; }
    finally {
      lastChoice=status.textContent;running=false;input.disabled=false;
      if(!host.isConnected&&location.href===href&&!document.getElementById(host.id))document.documentElement.append(host);
      for(const b of buttons)b.disabled=false;
      show(wasOpen);syncAuto();refreshMode();
    }
    return status.textContent;
  }
  instant.addEventListener("click",e=>{if(e.isTrusted&&!running&&!manualBusy){void choose("INSTANT");}});
  medium.addEventListener("click",e=>{if(e.isTrusted&&!running&&!manualBusy){void choose("MEDIUM");}});
  high.addEventListener("click",e=>{if(e.isTrusted&&!running&&!manualBusy){void choose("HIGH");}});
  apply.addEventListener("click",e=>{
    if(!e.isTrusted||running||manualBusy)return;
    if(!input.value.trim()){void readLatest();return;}
    const target=PMProRecommendation.parse(input.value);
    input.value="";
    void applyManual(target);
  });
  async function applyManual(target){
    if(running||manualBusy)return;
    manualBusy=true;const w=watcher,s=PMProResponseWatcher.latestSnapshot();
    try{await choose(target);if(s.state==="completed"&&PMProRecommendation.supported(target))w?.acknowledge(s);}
    finally{manualBusy=false;syncAuto();}
  }
  async function readLatest(){
    if(running||manualBusy)return;manualBusy=true;const href=location.href,w=watcher;
    read.disabled=true;apply.disabled=true;status.textContent="Проверка завершённого ответа…";
    try{const s=await PMProResponseWatcher.read(true);
      lastRead=s.state+"; "+(s.reason||s.signal||"—")+(s.discovery?"; "+s.discovery:"");
      if(location.href!==href||s.state!=="completed"){status.textContent="Завершение не подтверждено: "+(s.reason||s.state)+". Откройте «Диагностика» или привяжите сообщения в настройках.";return;}
      await choose(s.target,()=>location.href===href&&PMProResponseWatcher.same(s,PMProResponseWatcher.latestSnapshot(true)));
      w?.acknowledge(s);
    }catch{lastRead="read-error";status.textContent="Ошибка чтения ответа. Откройте диагностику.";}finally{manualBusy=false;read.disabled=false;apply.disabled=false;syncAuto();}
  }
  read.addEventListener("click",e=>{if(e.isTrusted)void readLatest();});
  auto.addEventListener("click",e=>{
    if(!e.isTrusted)return;
    setPreference("auto",!prefs.auto);
    if(!prefs.auto)status.textContent="Автовыбор выключен.";
  });
  window.addEventListener("pagehide",()=>{leaving=true;continueMode?.stop();cancelDiagnostic();stopAuto();scroll.stop();clearInterval(modeTimer);clearInterval(runtimeTimer);globalThis.chrome?.storage?.onChanged?.removeListener(onStorage);input.value="";});
  root.append(header,section);
  document.documentElement.append(host);
  void loadPrefs();
})();
