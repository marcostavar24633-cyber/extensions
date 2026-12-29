/* Offscreen controller: only forwards a bounded local PNG to a disposable
 * dedicated worker. Every stage is time-bounded; no screenshot/text logs. */
'use strict';
let busy=false;
const allowedStages=new Set(['start','decode','normalize','png','assets','engine','recognize']);
async function readLine(data){
  let worker=null,timer,stage='start';
  try{
    worker=new Worker(chrome.runtime.getURL('ocr-worker.js'));
    return await new Promise(resolve=>{
      timer=setTimeout(()=>resolve({ok:false,reason:'ocr-timeout-'+stage}),15000);
      worker.onmessage=e=>{
        const r=e.data;
        if(allowedStages.has(r?.stage)){stage=r.stage;return;}
        clearTimeout(timer);
        resolve(r?.ok&&['INSTANT','MEDIUM','HIGH','STOP'].includes(r.target)?{ok:true,target:r.target}:{ok:false,reason:typeof r?.reason==='string'&&/^ocr-[a-z-]+$/.test(r.reason)?r.reason:'ocr-engine'});
      };
      worker.onerror=()=>{clearTimeout(timer);resolve({ok:false,reason:'ocr-worker-error-'+stage});};
      worker.postMessage({image:data});
    });
  }catch{return {ok:false,reason:'ocr-controller-error-'+stage};}
  finally{clearTimeout(timer);if(worker)worker.terminate();}
}
chrome.runtime.onMessage.addListener((m,sender,respond)=>{
  if(sender.id!==chrome.runtime.id||sender.tab)return false;
  if(m?.type==='ocr-local-ping'&&Object.keys(m).length===1){respond({ok:true});return false;}
  if(m?.type!=='ocr-local-line'||busy||Object.keys(m).length!==2||typeof m.image!=='string'||!m.image.startsWith('data:image/png;base64,')||m.image.length>1400000)return false;
  busy=true;readLine(m.image).then(respond,()=>respond({ok:false,reason:'ocr-controller-error'})).finally(()=>{busy=false;});return true;
});
