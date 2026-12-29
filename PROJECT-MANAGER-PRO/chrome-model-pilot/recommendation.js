(() => {
  "use strict";
  const levels = new Set(["INSTANT","LOW","MEDIUM","HIGH","EXTRA_HIGH","STOP"]);
  function parse(text) {
    if (typeof text !== "string" || text.length > 100000) return null;
    const lines = text.replace(/\r\n?/g,"\n").split("\n");
    while (lines.length && !lines.at(-1).trim()) lines.pop();
    let fence = null, value = null, index = -1;
    for (let i=0; i<lines.length; i++) {
      const line = lines[i];
      const marker = line.match(/^ {0,3}(\x60{3,}|~{3,})(.*)$/);
      if (marker) {
        if (!fence) fence = { char:marker[1][0], length:marker[1].length };
        else if (marker[1][0]===fence.char && marker[1].length>=fence.length && !marker[2].trim()) fence=null;
        continue;
      }
      if (fence || !/^MODEL_NEXT:/.test(line)) continue;
      const exact = line.match(/^MODEL_NEXT: ([A-Z_]+)$/);
      if (value || !exact || !levels.has(exact[1])) return null;
      value=exact[1]; index=i;
    }
    return !fence && index===lines.length-1 ? value : null;
  }
  const supported = level => level==="INSTANT" || level==="MEDIUM" || level==="HIGH";
  globalThis.PMProRecommendation = Object.freeze({parse,supported});
  if (typeof module !== "undefined" && module.exports) module.exports=globalThis.PMProRecommendation;
})();
/* User-facing timing only. Store numeric seconds, never chat data. */
(() => {
  "use strict";
  const fields=Object.freeze({
    idle:Object.freeze({key:"chromeScrollIdleSecondsV1",label:"Простой до прокрутки",min:1,max:300,step:1,default:10}),
    scroll:Object.freeze({key:"chromeScrollIntervalSecondsV1",label:"Интервал прокрутки",min:0.1,max:5,step:0.05,default:0.35}),
    model:Object.freeze({key:"chromeModelDelaySecondsV1",label:"Пауза перед автовыбором",min:0,max:60,step:1,default:0}),
    manualContinue:Object.freeze({key:"chromeContinueManualIdleSecondsV1",label:"Пауза после ручного ввода",min:1,max:300,step:1,default:5}),
    diagnostic:Object.freeze({key:"chromeDiagnosticDelaySecondsV1",label:"Повтор диагностики (0 — выкл)",min:0,max:60,step:1,default:5})
  });
  const valid=(name,value)=>{
    const f=fields[name];
    return !!f&&typeof value==="number"&&Number.isFinite(value)&&value>=f.min&&value<=f.max&&Math.abs((value-f.min)/f.step-Math.round((value-f.min)/f.step))<1e-8;
  };
  const normalize=(name,value)=>valid(name,value)?value:fields[name].default;
  const defaults=()=>Object.fromEntries(Object.keys(fields).map(name=>[name,fields[name].default]));
  const ms=(name,value)=>Math.round(normalize(name,value)*1000);
  globalThis.PMProTiming=Object.freeze({fields,valid,normalize,defaults,ms});
})();
