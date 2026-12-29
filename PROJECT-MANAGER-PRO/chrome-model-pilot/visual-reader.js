/* Tab-local OCR consent and two-sample gate. Never sends a chat command. */
(() => {
  'use strict';
  function create(report){
    let enabled=null,busy=false,last='выкл';
    const runtime=globalThis.chrome?.runtime;
    const say=reason=>{last=reason;report(reason,!!enabled);};
    const context=()=>document.visibilityState==='visible'&&document.hasFocus()&&/^\/(?:g\/[^/]+\/)?c\/[a-z0-9-]+\/?$/i.test(location.pathname);
    function stop(reason='выкл'){
      const s=enabled;enabled=null;say(reason);
      if(s&&runtime?.sendMessage)void runtime.sendMessage({type:'visual-disable',token:s.token}).catch(()=>{});
    }
    runtime?.onMessage?.addListener((m,sender,respond)=>{
      if(sender.id!==runtime.id||sender.tab)return false;
      if(m?.type==='visual-enabled'&&m.href===location.href&&typeof m.token==='string'&&/^[a-f0-9-]{36}$/i.test(m.token)&&document.visibilityState==='visible'){
        enabled={token:m.token,href:m.href,at:performance.now()};say('вкл · жду новую генерацию');respond({ok:true});return false;
      }
      if(m?.type==='visual-revoked'&&m.token===enabled?.token){enabled=null;say('выкл · доступ завершён');}
      return false;
    });
    window.addEventListener('blur',()=>stop('выкл · потеря фокуса'));
    window.addEventListener('pagehide',()=>stop('выкл · выход из чата'));
    document.addEventListener('visibilitychange',()=>{if(document.visibilityState!=='visible')stop('выкл · вкладка скрыта');});
    const authorized=s=>!!(s&&enabled===s&&context()&&s.href===location.href&&performance.now()-s.at<30*60*1000);
    function valid(result,base){return !!(result&&authorized(result.session)&&PMProResponseWatcher.sameVisual(result.anchor,PMProResponseWatcher.visualTail(base,false)));}
    async function read(base,allowed,generationAt){
      const s=enabled;
      if(!authorized(s)||!Number.isFinite(generationAt)||generationAt<s.at||busy||!runtime?.sendMessage)return null;
      busy=true;
      const guard=()=>authorized(s)&&allowed();
      try{
        // Give the already configured auto-scroll time to expose the last line;
        // no forced scroll, no arbitrary screenshot coordinates.
        const deadline=performance.now()+8000;let a=null;
        while(guard()&&performance.now()<deadline){a=PMProResponseWatcher.visualTail(base,true);if(a)break;await new Promise(r=>setTimeout(r,250));}
        if(!a||!guard()){say('строка не видна или не подтверждена');return null;}
        const sample=async anchor=>{
          if(!guard()||!PMProResponseWatcher.sameVisual(anchor,PMProResponseWatcher.visualTail(base,true),true))return null;
          const r=await runtime.sendMessage({type:'visual-capture',token:s.token,rect:anchor.rect,viewport:anchor.viewport});
          if(!guard()||!PMProResponseWatcher.sameVisual(anchor,PMProResponseWatcher.visualTail(base,true),true))return null;
          return r?.ok&&['INSTANT','MEDIUM','HIGH','STOP'].includes(r.target)?r.target:null;
        };
        say('локальное распознавание 1/2');const first=await sample(a);
        if(!first){say('первое чтение не подтверждено');return null;}
        await new Promise(r=>setTimeout(r,1100));
        if(!guard()){say('контекст изменился');return null;}
        say('локальное распознавание 2/2');const second=await sample(a);
        if(!second||second!==first){say('чтения не совпали');return null;}
        say('подтверждено: '+first);return {target:first,anchor:a,session:s};
      }catch{say('OCR недоступно');return null;}
      finally{busy=false;}
    }
    return Object.freeze({read,valid,authorized:result=>authorized(result?.session),stop,status:()=>last,active:()=>authorized(enabled)});
  }
  globalThis.PMProVisual=Object.freeze({create});
})();
