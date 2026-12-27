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
  toggle.textContent="PM · Модель 0.1.0";toggle.setAttribute("aria-expanded","false");
  const section=document.createElement("section");section.hidden=true;
  const label=document.createElement("label");label.textContent="Последний завершённый ответ";
  const input=document.createElement("textarea");
  input.maxLength=100000;input.placeholder="Вставьте завершённый ответ с MODEL_NEXT";input.setAttribute("aria-label","Завершённый ответ MODEL_NEXT");
  label.append(input);section.append(label);
  const note=document.createElement("small");note.textContent="Только выбор модели. Ответ и журнал не сохраняются; сообщения не отправляются.";
  const status=document.createElement("output");status.setAttribute("aria-live","polite");
  const apply=document.createElement("button");apply.textContent="Применить MODEL_NEXT";
  const inspect=document.createElement("button");inspect.textContent="Диагностика";
  const clear=document.createElement("button");clear.textContent="Очистить";
  section.append(apply,inspect,clear,note,status);
  let running=false;
  const show=open=>{section.hidden=!open;toggle.setAttribute("aria-expanded",String(open));};
  function boundChat(){return /^\/(?:g\/[^/]+\/)?c\/[a-z0-9-]+\/?$/i.test(location.pathname);}
  toggle.addEventListener("click",e=>{
    if(!e.isTrusted||running)return;
    show(section.hidden);
    if(!section.hidden)status.textContent=boundChat()?PMProModelPicker.inspect():"Откройте существующий чат.";
  });
  inspect.addEventListener("click",e=>{
    if(!e.isTrusted||running)return;
    status.textContent=PMProModelPicker.inspect()+"\n"+PMProModelPicker.diagnose();
  });
  clear.addEventListener("click",e=>{if(!e.isTrusted||running)return;input.value="";status.textContent="Очищено.";});
  apply.addEventListener("click",async e=>{
    if(!e.isTrusted||running)return;
    const target=PMProRecommendation.parse(input.value);
    // Clear the private response promptly; only an allowlisted enum survives.
    input.value="";
    if(!target){status.textContent="Последняя строка MODEL_NEXT не подтверждена.";return;}
    if(target==="STOP"){status.textContent="STOP: выбор модели отменён. Пилот не отправляет сообщения.";return;}
    if(!PMProRecommendation.supported(target)){status.textContent="Этот режим пока не поддержан пилотом. Выберите вручную.";return;}
    if(!boundChat()){status.textContent="Откройте существующий чат.";return;}
    running=true;const href=location.href;
    for (const b of [toggle,apply,inspect,clear]) b.disabled=true;
    // Hide the pilot during the one bounded semantic interaction.
    host.style.visibility="hidden";
    try { status.textContent=await PMProModelPicker.choose(target.toLowerCase(),()=>location.href===href); }
    catch { status.textContent="Выбор не подтверждён. Проверьте вручную."; }
    finally {
      host.style.visibility="";running=false;
      for(const b of [toggle,apply,inspect,clear]) b.disabled=false;
      show(true);
    }
  });
  window.addEventListener("pagehide",()=>{input.value="";});
  root.append(toggle,section);
  document.documentElement.append(host);
})();
