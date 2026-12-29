/* Local chat-only scrolling; never clicks native controls or reads message text. */
(() => {
  "use strict";
  const excluded="nav,aside,[role='navigation'],[role='complementary'],[role='dialog'],[role='menu'],[role='listbox'],pre,code,textarea,[contenteditable='true'],#pmp-chrome-model-pilot";
  const mainSelector="main,[role='main']";
  const turnSelector="[data-message-author-role='assistant'],[data-message-author-role='user'],[data-testid^='conversation-turn-']";
  const active=()=>location.origin==="https://chatgpt.com"&&/^\/(?:g\/[^/]+\/)?c\/[a-z0-9-]+\/?$/i.test(location.pathname)&&document.visibilityState==="visible"&&document.hasFocus();
  const visible=e=>{if(!e?.isConnected||e.closest("[hidden],[aria-hidden='true'],[inert]"))return false;
    const r=e.getBoundingClientRect(),s=getComputedStyle(e);return r.width>0&&r.height>0&&s.display!=="none"&&s.visibility==="visible";};
  const modal=()=>[...document.querySelectorAll("[role='dialog'],[role='menu'],[role='listbox']")].some(visible);
  const tall=e=>{const r=e.getBoundingClientRect();return r.width>=Math.min(280,innerWidth*0.45)&&r.height>=Math.min(180,innerHeight*0.35);};
  const isScroll=e=>visible(e)&&!e.closest(excluded)&&tall(e)&&/^(auto|scroll|overlay)$/.test(getComputedStyle(e).overflowY)&&e.scrollHeight>e.clientHeight+4;
  function findTarget(){
    const mains=[...document.querySelectorAll(mainSelector)].filter(e=>visible(e)&&!e.parentElement?.closest(mainSelector)&&!e.closest(excluded));
    const main=mains.length===1?mains[0]:null;
    const search=main||document;
    const turns=[...search.querySelectorAll(turnSelector)].filter(e=>visible(e)&&!e.closest(excluded));
    const last=turns.at(-1);
    // An actual turn proves ownership of its nearest scrolling ancestor.
    if(last){
      for(let e=last.parentElement;e&&e!==document.body&&e!==document.documentElement;e=e.parentElement){
        if(isScroll(e))return e;
        if(e.closest(excluded))break;
      }
    }
    // New layouts without turn markers: only an unambiguous large scrolling surface in main.
    if(main){
      const candidates=[main,...main.querySelectorAll("div,section,article,[role='region']")].filter(isScroll);
      if(candidates.length===1)return candidates[0];
      // Root scrolling is allowed only for a document with a recognized transcript.
      const root=document.scrollingElement;
      if(last&&!candidates.length&&root&&root.scrollHeight>root.clientHeight+4&&main.getBoundingClientRect().height>innerHeight&&
         ![...document.querySelectorAll("main,[role='main']")].some(e=>e!==main&&!main.contains(e)&&visible(e)))return root;
    }
    return null;
  }
  function create(report){
    let enabled=false,paused=false,href="",timer=null,target=null,lastTop=0,lastMessage="",idleSince=0,held=new Set();
    let idleMs=PMProTiming.ms("idle"),intervalMs=PMProTiming.ms("scroll");
    const announce=s=>{if(s!==lastMessage){lastMessage=s;report(s,enabled,paused);}};
    const stop=()=>{enabled=false;paused=false;idleSince=0;held.clear();target=null;clearTimeout(timer);timer=null;announce("Автопрокрутка: выкл");};
    const pauseStatus=()=>announce("Автопрокрутка: пауза — через "+idleMs/1000+" сек простоя");
    function pause(){if(!enabled)return;paused=true;idleSince=performance.now();pauseStatus();}
    function schedule(){
      clearTimeout(timer);
      timer=enabled?setTimeout(()=>{timer=null;try{tick();}finally{if(enabled)schedule();}},intervalMs):null;
    }
    function configure(idleSeconds,intervalSeconds){
      const nextIdle=PMProTiming.ms("idle",idleSeconds),nextInterval=PMProTiming.ms("scroll",intervalSeconds);
      const changed=idleMs!==nextIdle||intervalMs!==nextInterval;
      idleMs=nextIdle;intervalMs=nextInterval;
      if(enabled&&paused)pauseStatus();
      if(enabled&&changed)schedule();
    }
    function tick(force=false){
      if(!enabled&&!force)return false;
      if(enabled&&location.href!==href){stop();return false;}
      if(!active()||modal())return false;
      if(paused&&!force&&(held.size||performance.now()-idleSince<idleMs))return false;
      const e=findTarget();
      if(!e){target=null;if(enabled)announce("Автопрокрутка: ожидаю область чата");return false;}
      target=e;if(enabled){paused=false;idleSince=0;}const max=Math.max(0,e.scrollHeight-e.clientHeight);
      if(max-e.scrollTop>3)e.scrollTop=max;
      lastTop=e.scrollTop;
      if(enabled)announce("Автопрокрутка: вкл");
      return true;
    }
    function start(){
      if(!active())return false;
      if(enabled){pause();return true;}
      enabled=true;href=location.href;lastMessage="";target=findTarget();lastTop=target?.scrollTop||0;
      pause();schedule();return true;
    }
    function jump(){if(!active()||modal())return false;return tick(true);}
    function inChat(node){
      if(!(node instanceof Element)||node.closest("nav,aside,[role=navigation],[role=complementary],[role=dialog],[role=menu],[role=listbox],#pmp-chrome-model-pilot"))return false;
      const current=target?.isConnected?target:findTarget();
      if(!current)return false;
      if(current===document.scrollingElement)return !!node.closest(mainSelector)||node===document.body;
      return current.contains(node)||!!current.closest(mainSelector)?.contains(node);
    }
    // Each trusted manual gesture resets a monotonic idle deadline. Synthetic
    // wheel/key events and programmatic scrolling do not extend the deadline.
    const manual=e=>{if(e.isTrusted&&inChat(e.target))pause();};
    document.addEventListener("wheel",manual,{capture:true,passive:true});
    document.addEventListener("pointerdown",e=>{if(enabled&&e.isTrusted&&inChat(e.target)){held.add(e.pointerId);pause();}},{capture:true,passive:true});
    for(const event of ["pointerup","pointercancel","lostpointercapture"])document.addEventListener(event,e=>{if(e.isTrusted&&held.delete(e.pointerId))pause();},{capture:true,passive:true});
    window.addEventListener("blur",()=>{if(held.size){held.clear();pause();}});
    document.addEventListener("pointermove",e=>{if(e.buttons||e.pointerType==="touch")manual(e);},{capture:true,passive:true});
    document.addEventListener("keydown",e=>{
      if(!e.isTrusted||!enabled)return;
      const typing=e.target?.closest?.("input,textarea,[contenteditable='true'],[contenteditable='plaintext-only']");
      if(typing){if(inChat(e.target))pause();return;}
      if(!["PageUp","PageDown","Home","End","ArrowUp","ArrowDown"," "].includes(e.key)||e.target?.closest?.("button,#pmp-chrome-model-pilot"))return;
      if(inChat(e.target)||e.target===document.body)pause();
    },true);
    document.addEventListener("scroll",e=>{
      if(!enabled||paused||!target||!(e.target===target||target===document.scrollingElement&&e.target===document))return;
      const now=target.scrollTop;
      if(now<lastTop-8)pause();
      lastTop=now;
    },true);
    window.addEventListener("pagehide",stop);
    return Object.freeze({start,stop,jump,configure,enabled:()=>enabled,paused:()=>paused,diagnose:()=>findTarget()?"Область прокрутки: найдена":"Область прокрутки: не распознана"});
  }
  globalThis.PMProChatScroll=Object.freeze({create});
})();
