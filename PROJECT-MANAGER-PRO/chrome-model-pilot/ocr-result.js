/* Exact, high-confidence local OCR result; never return recognized free text. */
(() => {
  'use strict';
  function parse(data){
    if(!data||typeof data.text!=='string'||data.text.length>80||!Number.isFinite(data.confidence)||data.confidence<90||data.confidence>100)return null;
    const m=/^MODEL_NEXT: (INSTANT|MEDIUM|HIGH|STOP)$/.exec(data.text.trim());
    return m?m[1]:null;
  }
  globalThis.PMProOCRResult=Object.freeze({parse});
  if(typeof module!=='undefined'&&module.exports)module.exports=globalThis.PMProOCRResult;
})();
