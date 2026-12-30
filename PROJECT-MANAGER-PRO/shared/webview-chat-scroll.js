/* Target discovery from Chrome 0.3.5 51deb6d586b827bddad01585510b6f8d9daec703; no page timers. */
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
  // One bounded operation: native Activity owns cadence and persisted preference.
  function jumpOnce(){
    if(!active()||modal())return "scroll-inactive";
    const e=findTarget();
    if(!e)return "scroll-unrecognized";
    const max=Math.max(0,e.scrollHeight-e.clientHeight);
    if(max-e.scrollTop>3)e.scrollTop=max;
    return "scroll-ok";
  }
  globalThis.PMProChatScroll=Object.freeze({jumpOnce});
})();
