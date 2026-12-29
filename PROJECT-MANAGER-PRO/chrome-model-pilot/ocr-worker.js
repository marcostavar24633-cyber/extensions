/* Direct pinned Tesseract.js-core WASM. All inputs are local; each worker
 * processes one crop and terminates. Only fixed stage/target codes leave it. */
'use strict';
importScripts('tesseract-core-lstm.js','ocr-result.js');
async function get(name,max){
  if(!['tesseract-core-lstm.wasm','eng.traineddata.gz'].includes(name))throw Error('asset-name');
  const base=new URL(self.location.href),url=new URL(name,base);
  if(url.protocol!==base.protocol||url.host!==base.host)throw Error('asset-origin');
  const r=await fetch(url.href,{cache:'no-store'});if(!r.ok)throw Error('asset');const b=await r.arrayBuffer();if(b.byteLength>max)throw Error('size');return b;
}
self.onmessage=async ({data:m})=>{
  let core=null,api=null,bitmap=null,stage='start';const mark=s=>{stage=s;self.postMessage({stage:s});};
  try{
    mark('decode');
    if(!m||typeof m.image!=='string'||!m.image.startsWith('data:image/png;base64,')||m.image.length>1400000)throw Error('input');
    const raw=atob(m.image.slice(m.image.indexOf(',')+1)),bytes=Uint8Array.from(raw,c=>c.charCodeAt(0));
    bitmap=await createImageBitmap(new Blob([bytes],{type:'image/png'}));
    if(bitmap.width<20||bitmap.width>1800||bitmap.height<5||bitmap.height>200)throw Error('shape');
    mark('normalize');
    const scale=Math.min(4,Math.max(1,60/bitmap.height),2400/bitmap.width),canvas=new OffscreenCanvas(Math.ceil(bitmap.width*scale)+24,Math.ceil(bitmap.height*scale)+24);
    const ctx=canvas.getContext('2d',{willReadFrequently:true});ctx.fillStyle='#fff';ctx.fillRect(0,0,canvas.width,canvas.height);ctx.drawImage(bitmap,12,12,canvas.width-24,canvas.height-24);bitmap.close();bitmap=null;
    const pixels=ctx.getImageData(12,12,canvas.width-24,canvas.height-24),p=pixels.data;
    let border=0,n=0;
    for(let y=0;y<pixels.height;y++)for(let x=0;x<pixels.width;x++)if(x<2||y<2||x>=pixels.width-2||y>=pixels.height-2){const i=(y*pixels.width+x)*4;border+=(p[i]+p[i+1]+p[i+2])/3;n++;}
    const invert=border/n<128;
    for(let i=0;i<p.length;i+=4){let l=Math.round(.299*p[i]+.587*p[i+1]+.114*p[i+2]);if(invert)l=255-l;p[i]=p[i+1]=p[i+2]=l;p[i+3]=255;}
    ctx.putImageData(pixels,12,12);mark('png');
    const png=await (await canvas.convertToBlob({type:'image/png'})).arrayBuffer();if(png.byteLength>2e6)throw Error('size');
    mark('assets');
    const [wasm,gz]=await Promise.all([get('tesseract-core-lstm.wasm',6e6),get('eng.traineddata.gz',8e6)]);
    const lang=await new Response(new Blob([gz]).stream().pipeThrough(new DecompressionStream('gzip'))).arrayBuffer();if(lang.byteLength>20e6)throw Error('size');
    mark('engine');core=await TesseractCore({wasmBinary:new Uint8Array(wasm),print:()=>{},printErr:()=>{}});
    core.FS.writeFile('eng.traineddata',new Uint8Array(lang));api=new core.TessBaseAPI();
    if(api.Init(null,'eng',1,undefined)!==0){self.postMessage({ok:false,reason:'ocr-init'});return;}
    api.SetVariable('tessedit_pageseg_mode','7');api.SetVariable('preserve_interword_spaces','1');
    core.FS.writeFile('/input',new Uint8Array(png));if(api.SetImageFile(1,0)===1){self.postMessage({ok:false,reason:'ocr-image'});return;}
    mark('recognize');api.Recognize(null);
    const target=PMProOCRResult.parse({text:api.GetUTF8Text(),confidence:api.MeanTextConf()});self.postMessage(target?{ok:true,target}:{ok:false,reason:'ocr-unconfirmed'});
  }catch{self.postMessage({ok:false,reason:'ocr-error-'+stage});}
  finally{try{if(bitmap)bitmap.close();if(api){api.End();api.delete?.();}if(core){core.FS.unlink('/input');core.FS.unlink('eng.traineddata');}}catch{}}
};
