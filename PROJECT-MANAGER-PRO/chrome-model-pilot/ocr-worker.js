/* Explicit local Tesseract.js-core WASM. A worker is created per crop and
 * destroyed afterwards. No runtime network, cache, storage or raw-text output. */
'use strict';
importScripts('tesseract-core-lstm.js','ocr-result.js');
self.onmessage=async ({data:m})=>{
  let core=null,api=null;
  try{
    if(!m||!(m.wasm instanceof ArrayBuffer)||!(m.lang instanceof ArrayBuffer)||!(m.png instanceof ArrayBuffer)||m.wasm.byteLength>6e6||m.lang.byteLength>20e6||m.png.byteLength>2e6)throw Error('input');
    core=await TesseractCore({wasmBinary:new Uint8Array(m.wasm),print:()=>{},printErr:()=>{}});
    core.FS.writeFile('eng.traineddata',new Uint8Array(m.lang));
    api=new core.TessBaseAPI();
    if(api.Init(null,'eng',1,undefined)!==0){self.postMessage({ok:false,reason:'ocr-init'});return;}
    api.SetVariable('tessedit_pageseg_mode','7');api.SetVariable('preserve_interword_spaces','1');
    core.FS.writeFile('/input',new Uint8Array(m.png));
    if(api.SetImageFile(1,0)===1){self.postMessage({ok:false,reason:'ocr-image'});return;}
    api.Recognize(null);
    const target=PMProOCRResult.parse({text:api.GetUTF8Text(),confidence:api.MeanTextConf()});
    self.postMessage(target?{ok:true,target}:{ok:false,reason:'ocr-unconfirmed'});
  }catch{self.postMessage({ok:false,reason:'ocr-engine'});}
  finally{try{if(api){api.End();api.delete?.();}if(core){core.FS.unlink('/input');core.FS.unlink('eng.traineddata');}}catch{}}
};
