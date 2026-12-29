/* Session-only, explicitly granted activeTab. No capture is saved or sent off device. */
'use strict';
(() => {
  const chat=url=>{try{const u=new URL(url);return u.origin==='https://chatgpt.com'&&/^\/(?:g\/[^/]+\/)?c\/[a-z0-9-]+\/?$/i.test(u.pathname);}catch{return false;}};
  const miss=reason=>({ok:false,reason});
  let session=null,inFlight=false;
  function revoke(reason){
    const s=session;session=null;
    if(s)void chrome.tabs.sendMessage(s.id,{type:'visual-revoked',token:s.token,reason},{frameId:0}).catch(()=>{});
    if(s)void chrome.action.setBadgeText({tabId:s.id,text:''}).catch(()=>{});
  }
  async function current(s){
    if(session!==s||Date.now()-s.created>30*60*1000)return false;
    try{
      const [tab,win,active]=await Promise.all([chrome.tabs.get(s.id),chrome.windows.get(s.windowId),chrome.tabs.query({active:true,windowId:s.windowId})]);
      return session===s&&tab.active&&tab.windowId===s.windowId&&tab.url===s.href&&win.focused&&active.length===1&&active[0].id===s.id;
    }catch{return false;}
  }
  chrome.action.onClicked.addListener(async tab=>{
    if(!chat(tab.url)||!tab.active||!Number.isInteger(tab.id)||!Number.isInteger(tab.windowId)){revoke('other-tab');void chrome.runtime.openOptionsPage();return;}
    if(session?.id===tab.id){revoke('user-off');return;}
    revoke('new-tab');
    const s={id:tab.id,windowId:tab.windowId,href:tab.url,token:crypto.randomUUID(),created:Date.now(),last:0};session=s;
    if(!await current(s)){revoke('context');return;}
    try{
      const ack=await chrome.tabs.sendMessage(s.id,{type:'visual-enabled',token:s.token,href:s.href},{frameId:0});
      if(session!==s||!ack?.ok){if(session===s)revoke('panel-unavailable');return;}
      await chrome.action.setBadgeText({tabId:s.id,text:'OCR'});
      await chrome.action.setBadgeBackgroundColor({tabId:s.id,color:'#147D74'});
    }catch{if(session===s)revoke('panel-unavailable');}
  });
  chrome.tabs.onActivated.addListener(x=>{if(session&&(x.tabId!==session.id||x.windowId!==session.windowId))revoke('tab-changed');});
  chrome.tabs.onRemoved.addListener(id=>{if(session?.id===id)revoke('tab-closed');});
  chrome.tabs.onUpdated.addListener((id,change)=>{if(session?.id===id&&(change.status==='loading'||change.url&&change.url!==session.href))revoke('navigation');});
  chrome.windows.onFocusChanged.addListener(id=>{if(session&&id!==session.windowId)revoke('focus-lost');});
  const number=v=>typeof v==='number'&&Number.isFinite(v);
  function validCrop(r,v){
    return r&&v&&[r.x,r.y,r.w,r.h,v.w,v.h].every(number)&&v.w>=100&&v.w<=10000&&v.h>=100&&v.h<=10000&&
      r.x>=0&&r.y>=0&&r.w>=40&&r.w<=650&&r.h>=8&&r.h<=64&&r.x+r.w<=v.w&&r.y+r.h<=v.h;
  }
  async function crop(data,r,v){
    if(typeof data!=='string'||!data.startsWith('data:image/png;base64,')||data.length>32*1024*1024)throw Error('capture-size');
    const raw=atob(data.slice(data.indexOf(',')+1)),bytes=Uint8Array.from(raw,c=>c.charCodeAt(0));
    const bitmap=await createImageBitmap(new Blob([bytes],{type:'image/png'}));
    try{
      const sx=bitmap.width/v.w,sy=bitmap.height/v.h;
      if(bitmap.width*bitmap.height>32e6||sx<0.5||sx>5||Math.abs(sx/sy-1)>0.025)throw Error('capture-geometry');
      const x=Math.floor(r.x*sx),y=Math.floor(r.y*sy),w=Math.ceil((r.x+r.w)*sx)-x,h=Math.ceil((r.y+r.h)*sy)-y;
      if(w<20||h<5||x+w>bitmap.width||y+h>bitmap.height)throw Error('crop-geometry');
      // Restrict output to the nominated line only, before leaving worker memory.
      const scale=Math.min(1,1800/w,200/h),canvas=new OffscreenCanvas(Math.ceil(w*scale),Math.ceil(h*scale));
      canvas.getContext('2d',{alpha:false}).drawImage(bitmap,x,y,w,h,0,0,canvas.width,canvas.height);
      const blob=await canvas.convertToBlob({type:'image/png'});
      if(blob.size>1024*1024)throw Error('crop-size');
      const b=new Uint8Array(await blob.arrayBuffer());let str='';for(let i=0;i<b.length;i+=8192)str+=String.fromCharCode(...b.subarray(i,i+8192));
      return 'data:image/png;base64,'+btoa(str);
    }finally{bitmap.close();}
  }
  async function hasOCRDocument(){return (await chrome.runtime.getContexts({contextTypes:["OFFSCREEN_DOCUMENT"],documentUrls:[chrome.runtime.getURL("ocr-page.html")]})).length===1;}
  async function recognize(s,image){
    // One extension-owned offscreen document, exclusively used for this crop.
    let timer;
    try{
      if(await hasOCRDocument())await chrome.offscreen.closeDocument();
      if(!await current(s))return miss('context');
      await chrome.offscreen.createDocument({url:'ocr-page.html',reasons:['WORKERS'],justification:'Local OCR of the explicitly authorized final reply line only'});
      if(!await current(s))return miss('context');
      const result=await Promise.race([chrome.runtime.sendMessage({type:'ocr-local-line',image}),new Promise(resolve=>{timer=setTimeout(()=>resolve(miss('ocr-timeout')),18000);})]);
      if(!await current(s))return miss('context');
      return result?.ok&&['INSTANT','MEDIUM','HIGH','STOP'].includes(result.target)?{ok:true,target:result.target}:miss(result?.reason==='ocr-timeout'?'ocr-timeout':'ocr-unconfirmed');
    }finally{clearTimeout(timer);if(await hasOCRDocument())await chrome.offscreen.closeDocument().catch(()=>{});}
  }
  chrome.runtime.onMessage.addListener((m,sender,respond)=>{
    if(!['visual-capture','visual-disable'].includes(m?.type))return false;
    const s=session;
    if(!s||sender.id!==chrome.runtime.id||sender.frameId!==0||sender.tab?.id!==s.id||sender.tab.windowId!==s.windowId||sender.url!==s.href||m.token!==s.token){respond(miss('no-session'));return false;}
    if(m.type==='visual-disable'){revoke('user-off');respond({ok:true});return false;}
    if(Object.keys(m).length!==4||!validCrop(m.rect,m.viewport)||inFlight||Date.now()-s.last<1000){respond(miss('capture-guard'));return false;}
    inFlight=true;s.last=Date.now();
    (async()=>{
      try{
        if(!await current(s))return miss('context');
        let shot=await chrome.tabs.captureVisibleTab(s.windowId,{format:'png'});
        if(!await current(s))return miss('context');
        const image=await crop(shot,m.rect,m.viewport);shot=null;
        if(!await current(s))return miss('context');
        return await recognize(s,image);
      }catch{return miss('capture-or-ocr-error');}
      finally{inFlight=false;}
    })().then(respond,()=>respond(miss('capture-or-ocr-error')));
    return true;
  });
})();
