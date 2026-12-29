/* OCR lives in an offscreen extension document. Explicit local asset paths,
 * no CDN, no language cache, no logging or storing screenshot/text. */
'use strict';
let busy=false;
async function readLine(data){
  let worker=null;
  try{
    const image=new Image();image.src=data;await image.decode();
    if(image.width<20||image.width>1800||image.height<5||image.height>200)return {ok:false,reason:'image-shape'};
    // Enlarge small screen text and normalize dark backgrounds. Add a blank
    // border to protect characters touching the edge of the selected line.
    const scale=Math.min(4,Math.max(1,60/image.height),2400/image.width);
    const c=document.createElement('canvas');c.width=Math.ceil(image.width*scale)+24;c.height=Math.ceil(image.height*scale)+24;
    const ctx=c.getContext('2d',{willReadFrequently:true});ctx.fillStyle='#fff';ctx.fillRect(0,0,c.width,c.height);ctx.drawImage(image,12,12,c.width-24,c.height-24);
    const pixels=ctx.getImageData(12,12,c.width-24,c.height-24),p=pixels.data;
    let border=0,n=0;
    for(let y=0;y<pixels.height;y++)for(let x=0;x<pixels.width;x++)if(x<2||y<2||x>=pixels.width-2||y>=pixels.height-2){const i=(y*pixels.width+x)*4;border+=(p[i]+p[i+1]+p[i+2])/3;n++;}
    const invert=border/n<128;
    for(let i=0;i<p.length;i+=4){let l=Math.round(.299*p[i]+.587*p[i+1]+.114*p[i+2]);if(invert)l=255-l;p[i]=p[i+1]=p[i+2]=l;p[i+3]=255;}
    ctx.putImageData(pixels,12,12);
    const url=name=>chrome.runtime.getURL(name);
    const get=async(name,max)=>{const response=await fetch(url(name),{cache:'no-store'});if(!response.ok)throw Error('asset');const bytes=await response.arrayBuffer();if(bytes.byteLength>max)throw Error('size');return bytes;};
    const [wasm,gz,png]=await Promise.all([get('tesseract-core-lstm.wasm',6e6),get('eng.traineddata.gz',8e6),new Promise((resolve,reject)=>c.toBlob(b=>b?b.arrayBuffer().then(resolve,reject):reject(Error('image')),'image/png'))]);
    const lang=await new Response(new Blob([gz]).stream().pipeThrough(new DecompressionStream('gzip'))).arrayBuffer();
    if(lang.byteLength>20e6||png.byteLength>2e6)return {ok:false,reason:'ocr-size'};
    worker=new Worker(url('ocr-worker.js'));
    return await new Promise(resolve=>{
      const timer=setTimeout(()=>resolve({ok:false,reason:'ocr-worker-timeout'}),14000);
      worker.onmessage=e=>{clearTimeout(timer);const r=e.data;resolve(r?.ok&&['INSTANT','MEDIUM','HIGH','STOP'].includes(r.target)?{ok:true,target:r.target}:{ok:false,reason:r?.reason||'ocr-engine'});};
      worker.onerror=()=>{clearTimeout(timer);resolve({ok:false,reason:'ocr-worker-error'});};
      worker.postMessage({wasm,lang,png},[wasm,lang,png]);
    });
  }catch{return {ok:false,reason:'ocr-error'};}
  finally{if(worker)worker.terminate();}
}
chrome.runtime.onMessage.addListener((m,sender,respond)=>{
  if(m?.type!=='ocr-local-line'||sender.id!==chrome.runtime.id||sender.tab||busy||Object.keys(m).length!==2||typeof m.image!=='string'||!m.image.startsWith('data:image/png;base64,')||m.image.length>1400000)return false;
  busy=true;readLine(m.image).then(respond,()=>respond({ok:false,reason:'ocr-error'})).finally(()=>{busy=false;});return true;
});
