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
    let enabled=false,paused=false,href="",timer=null,target=null,lastTop=0,lastMessage="";
    const announce=s=>{if(s!==lastMessage){lastMessage=s;report(s,enabled,paused);}};
    const stop=()=>{enabled=false;paused=false;target=null;clearInterval(timer);timer=null;announce("Автопрокрутка: выкл");};
    function pause(){if(enabled&&!paused){paused=true;announce("Автопрокрутка: пауза — нажмите «В конец»");}}
    function tick(force=false){
      if(!enabled&&!force)return false;
      if(enabled&&location.href!==href){stop();return false;}
      if(!active()||modal()||paused&&!force)return false;
      const e=findTarget();
      if(!e){target=null;if(enabled)announce("Автопрокрутка: ожидаю область чата");return false;}
      target=e;const max=Math.max(0,e.scrollHeight-e.clientHeight);
      if(max-e.scrollTop>3)e.scrollTop=max;
      lastTop=e.scrollTop;
      if(enabled)announce("Автопрокрутка: вкл");
      return true;
    }
    function start(){
      if(!active())return false;
      if(enabled){paused=false;tick(true);return true;}
      enabled=true;paused=false;href=location.href;lastMessage="";
      announce("Автопрокрутка: вкл");tick();timer=setInterval(()=>tick(),350);return true;
    }
    function jump(){if(!active())return false;if(enabled)paused=false;return tick(true);}
    function inChat(node){return !!target&&node instanceof Node&&(target===document.scrollingElement?!!node.parentElement?.closest(mainSelector)||node===document.body:target.contains(node));}
    // Trusted human movement upward pauses; programmatic scrolling does not emit wheel/key gestures.
    document.addEventListener("wheel",e=>{if(e.isTrusted&&e.deltaY<0&&inChat(e.target))pause();},{capture:true,passive:true});
    document.addEventListener("keydown",e=>{
      if(!e.isTrusted||!enabled||!["PageUp","Home","ArrowUp"].includes(e.key)&&!(e.key===" "&&e.shiftKey))return;
      if(e.target?.closest?.("input,textarea,[contenteditable='true'],button,#pmp-chrome-model-pilot"))return;
      if(inChat(e.target)||e.target===document.body)pause();
    },true);
    document.addEventListener("scroll",e=>{
      if(!enabled||paused||!target||!(e.target===target||target===document.scrollingElement&&e.target===document))return;
      const now=target.scrollTop;
      if(now<lastTop-8)pause();
      lastTop=now;
    },true);
    window.addEventListener("pagehide",stop);
    return Object.freeze({start,stop,jump,enabled:()=>enabled,paused:()=>paused,diagnose:()=>findTarget()?"Область прокрутки: найдена":"Область прокрутки: не распознана"});
  }
  globalThis.PMProChatScroll=Object.freeze({create});
})();
