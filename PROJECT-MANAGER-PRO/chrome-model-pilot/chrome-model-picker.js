/* Chrome pilot adapter, based on shared picker 56ad77e67c513d3fdc0f81e0db6c1cae33dd42af. */
(() => {
  "use strict";
  const labels = {
    instant: new Set(["6.2 sol instant", "gpt-6.2 sol instant", "instant"]),
    medium: new Set(["6.2 sol medium", "6.2 sol средний", "gpt-6.2 sol medium", "gpt-6.2 sol средний", "medium", "средний"])
  };
  const clean = s => (s || "").normalize("NFKC").replace(/\s+/g, " ").trim().toLowerCase();
  const inputs = "#prompt-textarea,[data-testid='prompt-textarea']";
  const editables = "textarea,[contenteditable='true'],[contenteditable='plaintext-only']";
  const knownPlaceholder = new Set(["спросить chatgpt", "ask chatgpt", "ask anything", "спросить что угодно"]);
  const controls = "button,[role='button'],[role='menuitemradio'],[role='option']";
  const menus = "[role='menu'],[role='listbox'],[role='dialog']";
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
  function editorCandidates() {
    const known = all(document, inputs).filter(e => e.matches(editables));
    const placeholder = all(document, editables).filter(placeholderMatch);
    return [...new Set([...known,...placeholder])];
  }
  function editor() {
    const list = editorCandidates();
    return list.length === 1 ? list[0] : null;
  }
  function editorIssue() {
    const e = editor();
    if (!e) return "Редактор не распознан.";
    const value = e.value ?? e.innerText;
    if (typeof value !== "string") return "Редактор не распознан.";
    if (clean(value)) return "Редактор содержит текст.";
    if (all(document, "[data-testid='stop-button'],button[aria-label='Stop generating'],button[aria-label='Остановить генерацию']").length)
      return "Ответ генерируется.";
    return null;
  }
  function idle() { return editorIssue() === null; }
  function preflight() { return contextIssue() || editorIssue(); }
  function opener() {
    const e = editor();
    if (!e) return null;
    // Do not search the whole document, the transcript, or arbitrary buttons.
    for (let p = e.parentElement, i = 0; p && i < 7; p = p.parentElement, i++) {
      if (p.matches("main,body,html") || p.querySelector("[data-message-author-role]")) break;
      const candidates = all(p, "button,[role='button']").filter(b =>
        enabled(b) && (level(b) || names(b).some(n => ["select model","выбрать модель","выбор модели"].includes(n))) &&
        (!names(b).some(n => ["instant","medium","средний"].includes(n)) ||
          b.hasAttribute("aria-controls") || b.getAttribute("aria-haspopup")==="menu") &&
        !b.closest(menus));
      if (candidates.length > 1) return null;
      if (candidates.length === 1) return candidates[0];
    }
    return null;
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
  function inspect() {
    const issue = preflight();
    if (issue) return issue;
    const b = opener();
    return b ? "Модель: " + (level(b) ?? "не подтверждена") : "Кнопка выбора модели не распознана.";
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
    return `DOM: редакторы=${n(visibleEdit)}; ID=${n(all(document,inputs))}; метка=${n(visibleEdit.filter(placeholderMatch))}; кандидаты=${n(editorCandidates())}; кнопки модели=${n(exactModels)}; меню=${n(containers)}; ползунки=${n(sliders)}; варианты=${n(candidates)}; модель=${(b && level(b)) || 'unknown'}`;
  }
  async function choose(target, allowed = () => true) {
    if (!Object.hasOwn(labels, target) || pending || !allowed()) return "Действие недоступно.";
    const issue = preflight();
    if (issue) return issue;
    const b = opener();
    if (!b) return "Кнопка выбора модели не распознана. Выберите вручную.";
    if (level(b) === target) return "Уже выбрана: " + target;
    if (all(document, menus).length || b.getAttribute("aria-expanded") === "true" || !hit(b))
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
      b.click();
      const m = await until(() => menuFor(b), guard);
      if (!m) return "Меню или обе точные метки не подтверждены. Выберите вручную.";
      const opts = all(m, controls).filter(e => level(e) === target && enabled(e));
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
  globalThis.PMProModelPicker = Object.freeze({ inspect, diagnose, choose });
})();

