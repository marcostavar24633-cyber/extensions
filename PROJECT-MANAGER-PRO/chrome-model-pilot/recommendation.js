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
