(() => {
  "use strict";
  if (window.top !== window || document.querySelector("#pmp-model-picker-pilot")) return;
  const host = document.createElement("div");
  host.id = "pmp-model-picker-pilot";
  host.style.cssText = "position:fixed;top:max(60px,env(safe-area-inset-top));right:8px;z-index:2147483646;width:max-content;max-width:calc(100vw - 16px);";
  const root = host.attachShadow({mode:"closed"});
  const style = document.createElement("style");
  style.textContent = ":host{font:14px system-ui;color:#fff}button{font:inherit;color:#fff;background:#29334a;border:1px solid #68778c;border-radius:9px;padding:9px 12px;cursor:pointer}section{display:grid;gap:8px;background:#172133;padding:10px;border:1px solid #68778c;border-radius:12px;max-width:230px}section[hidden]{display:none}output{line-height:1.35;overflow-wrap:anywhere}button:disabled{opacity:.55}";
  root.append(style);
  const toggle = document.createElement("button");
  toggle.textContent = "PM · Модель";
  toggle.setAttribute("aria-expanded","false");
  const section = document.createElement("section");
  section.hidden = true;
  const status = document.createElement("output");
  status.setAttribute("aria-live","polite");
  const buttons = [];
  for (const [label,target] of [["Instant","instant"],["Средний","medium"],["Проверить",null]]) {
    const button = document.createElement("button");
    button.textContent = label;
    button.addEventListener("click", async event => {
      if (!event.isTrusted) return;
      if (!target) { status.textContent = PMProModelPicker.inspect(); return; }
      // Collapse panel while the visible page control is used.
      section.hidden = true;
      toggle.setAttribute("aria-expanded","false");
      buttons.forEach(b => b.disabled = true);
      toggle.disabled = true;
      try { status.textContent = await PMProModelPicker.choose(target); }
      catch { status.textContent = "Выбор не подтверждён. Проверьте вручную."; }
      finally {
        buttons.forEach(b => b.disabled = false);
        toggle.disabled = false;
        section.hidden = false;
        toggle.setAttribute("aria-expanded","true");
      }
    });
    buttons.push(button);
    section.append(button);
  }
  section.append(status);
  toggle.addEventListener("click", event => {
    if (!event.isTrusted) return;
    section.hidden = !section.hidden;
    toggle.setAttribute("aria-expanded",String(!section.hidden));
    if (!section.hidden) status.textContent = PMProModelPicker.inspect();
  });
  root.append(toggle, section);
  document.documentElement.append(host);
})();
