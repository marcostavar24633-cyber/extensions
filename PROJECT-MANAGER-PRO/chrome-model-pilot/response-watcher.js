/* Local, opt-in MODEL_NEXT reading. Never sends or stores conversation contents. */
(() => {
  "use strict";
  const legacyRoles="[data-message-author-role='user'],[data-message-author-role='assistant']";
  const containers="article,section,div,[data-turn-id],[data-testid^='conversation-turn-']";
  const roleAttrs=["data-turn","data-message-role","data-author-role","data-role"];
  const testRoles={"user-message":"user","assistant-message":"assistant","user-turn":"user","assistant-turn":"assistant"};
  const labelRoles={"user message":"user","assistant message":"assistant","сообщение пользователя":"user","ответ ассистента":"assistant"};
  const altRoles=roleAttrs.flatMap(attr=>["user","assistant"].map(v=>containers.split(",").map(tag=>tag+"["+attr+"='"+v+"']").join(","))).join(",")+
    ","+Object.keys(testRoles).map(v=>"div[data-testid='"+v+"'],article[data-testid='"+v+"'],section[data-testid='"+v+"']").join(",")+
    ","+Object.keys(labelRoles).map(v=>"div[aria-label='"+v+"' i],article[aria-label='"+v+"' i],section[aria-label='"+v+"' i]").join(",");
  const roles=legacyRoles+","+altRoles;
  const outside="nav,aside,header,footer,form,dialog,[role=dialog],[role=menu],[role=navigation],pre,code,blockquote,textarea,[contenteditable]";
  let learned=null, teaching=false;
  const signature=e=>e.tagName+"|"+[...e.classList].sort().join(" ");
  function semanticRole(e){
    if(!e)return null;
    const declared=[e.getAttribute("data-message-author-role"),...roleAttrs.map(attr=>e.getAttribute(attr)),
      testRoles[e.getAttribute("data-testid")],labelRoles[(e.getAttribute("aria-label")||"").toLowerCase()]].filter(v=>v==="user"||v==="assistant");
    return declared.length&&declared.every(v=>v===declared[0])?declared[0]:null;
  }
  function learnedRole(e){
    if(!e||!learned||learned.href!==location.href||!learned.parent.isConnected||e.parentElement!==learned.parent)return null;
    const sig=signature(e);
    return sig===learned.user?"user":sig===learned.assistant?"assistant":null;
  }
  function role(e){return semanticRole(e)||learnedRole(e);}
  const clean=s=>(s||"").normalize("NFKC").trim().toLowerCase();
  // IDs are not always exposed by the page. A verified turn node can still
  // have an ephemeral, page-lifetime identity; never persist it or derive
  // an identity from conversation text.
  const nodeKeys=new WeakMap();let nextNodeKey=0;
  function nodeKey(e){if(!e?.isConnected||!role(e))return null;
    if(!nodeKeys.has(e))nodeKeys.set(e,++nextNodeKey);
    return "node:"+role(e)+":"+nodeKeys.get(e);
  }
  const visible=e=>{if(!e?.isConnected||e.closest("[hidden],[aria-hidden='true'],[inert]"))return false;
    const r=e.getBoundingClientRect(),s=getComputedStyle(e);return r.width>0&&r.height>0&&s.display!=="none"&&s.visibility==="visible";};
  const active=()=>location.origin==="https://chatgpt.com"&&/^\/(?:g\/[^/]+\/)?c\/[a-z0-9-]+\/?$/i.test(location.pathname)&&document.visibilityState==="visible"&&document.hasFocus();
  function turns(duringSelection=false){
    const eligible=e=>duringSelection?e.isConnected&&e.getBoundingClientRect().width>0&&e.getBoundingClientRect().height>0:visible(e);
    const mains=[...document.querySelectorAll("main")].filter(eligible);
    if(mains.length>1)return [];
    const scope=mains.length===1?mains[0]:document;
    const all=[...scope.querySelectorAll(roles)].filter(e=>eligible(e)&&!e.closest(outside));
    // Page-lifetime teaching is allowed only in the absence of semantic roles.
    // Reject any unknown visible text-bearing sibling rather than reusing a stale reply.
    if(!all.length&&learned?.href===location.href&&learned.parent.isConnected&&scope.contains(learned.parent)){
      const siblings=[...learned.parent.children].filter(eligible);
      if(siblings.some(e=>!learnedRole(e)&&e.innerText?.trim()))return [];
      const list=siblings.filter(learnedRole);
      if(list.some((e,i)=>i>0&&learnedRole(e)===learnedRole(list[i-1])))return [];
      return list;
    }
    if(all.some(e=>!role(e)))return [];
    const set=new Set(all),groups=new Map();
    function parentIn(e,selected){
      for(let p=e.parentElement;p&&p!==scope;p=p.parentElement)if(selected.has(p))return p;
      return null;
    }
    for(const e of all){
      let root=e,parent;
      while((parent=parentIn(root,set)))root=parent;
      if(role(e)!==role(root))return [];
      if(!groups.has(root))groups.set(root,[]);
      if(e.matches(legacyRoles))groups.get(root).push(e);
    }
    const result=[];
    for(const [root,legacy] of groups){
      const selected=new Set(legacy),unique=legacy.filter(e=>!parentIn(e,selected));
      if(unique.length>1)return [];
      result.push(unique[0]||root);
    }
    return result;
  }
  function key(e){
    if(!e)return null;
    if(learnedRole(e)&&!semanticRole(e))return nodeKey(e);
    const id=e.getAttribute("data-message-id")||e.closest("[data-message-id]")?.getAttribute("data-message-id");
    if(id&&/^[a-z0-9_-]{1,128}$/i.test(id))return "message:"+id;
    const owner=e.closest("[data-turn-id],[data-testid^='conversation-turn-']");
    const tid=owner?.getAttribute("data-turn-id");
    if(tid&&/^[a-z0-9_-]{1,128}$/i.test(tid))return "turn:"+tid+":"+role(e);
    const t=owner?.getAttribute("data-testid");
    return /^conversation-turn-[a-z0-9_-]{1,128}$/i.test(t||"")?t+":"+role(e):nodeKey(e);
  }
  const busy=last=>!!last.closest("[aria-busy=true],[data-is-streaming=true]")||!!last.querySelector("[aria-busy=true],[data-is-streaming=true],.result-streaming")||[...document.querySelectorAll("[data-testid='stop-button'],button,[role='button']")].some(b=>visible(b)&&(b.getAttribute("data-testid")==="stop-button"||
    ["stop generating","stop response","остановить ответ","остановить генерацию","stop","остановить"].includes(clean(b.getAttribute("aria-label")))));
  const named=(b,set)=>set.includes(clean(b.getAttribute("aria-label")))||set.includes(clean(b.getAttribute("title")));
  const copyNames=["copy","copy response","копировать","копировать ответ"];
  const ratingNames=["good response","bad response","like","dislike","хороший ответ","плохой ответ","нравится","не нравится"];
  const excluded="pre,code,blockquote,q,a,textarea,[contenteditable=true]";
  function completionSignal(a,boundary=learned?.parent){
    for(let owner=a,i=0;owner&&i<12;owner=owner.parentElement,i++){
      if(owner.matches("main,body,html")||owner===boundary||[...owner.querySelectorAll(roles)].some(e=>e!==a&&!a.contains(e)&&!e.contains(a)))break;
      const buttons=[...owner.querySelectorAll("button,[role='button']")].filter(b=>visible(b)&&!b.closest(excluded));
      const copy=buttons.some(b=>b.getAttribute("data-testid")==="copy-turn-action-button");
      const generic=buttons.some(b=>named(b,copyNames));
      const feedback=buttons.some(b=>["good-response-turn-action-button","bad-response-turn-action-button"].includes(b.getAttribute("data-testid"))||
        named(b,ratingNames));
      if(copy)return "copy-testid";
      if(generic&&feedback)return "copy+feedback";
    }
    return null;
  }
  // Remove only verified turn-action button captions at the end of a turn.
  // Do not sample one markdown fragment or search text from another message.
  function assistantText(a,signal){
    let text=a.innerText;
    if(typeof text!=="string")return text;
    const actions=[...a.querySelectorAll("button,[role='button']")].filter(b=>
      visible(b)&&!b.closest(excluded)&&(["copy-turn-action-button","good-response-turn-action-button","bad-response-turn-action-button"].includes(b.getAttribute("data-testid"))||
      (signal==="copy+feedback"&&(named(b,copyNames)||named(b,ratingNames)))));
    // Adjacent inline buttons can render as "CopyLike" without a separator.
    // Strip only a verified trailing toolbar, never matching prose elsewhere.
    const tail=document.createRange();
    tail.selectNodeContents(a);
    let end=null;
    for(const button of actions.reverse()){
      tail.setStartAfter(button);
      if(end)tail.setEndBefore(end);
      if(tail.toString().trim())break;
      const caption=button.innerText?.trim();
      if(caption){
        const trimmed=text.trimEnd();
        if(!trimmed.endsWith(caption))break;
        text=trimmed.slice(0,-caption.length).trimEnd();
      }
      end=button;
    }
    return text;
  }
  function snapshot(duringSelection=false){
    const list=turns(duringSelection),last=list.at(-1),prior=list.slice(0,-1).findLast(e=>role(e)==="user");
    const user=role(last)==="user"?last:prior;
    if(!active())return {state:"inactive",user:key(user),reply:key(last),reason:"tab-not-active"};
    if(!list.length)return {state:"waiting",user:null,reply:null,reason:"turn-role-not-recognized"};
    if(role(last)!=="assistant"||(!duringSelection&&!visible(last)))return {state:"waiting",user:key(user),reply:null,reason:"assistant-turn-not-visible"};
    const reply=key(last);
    if(busy(last))return {state:"generating",user:key(user),reply};
    const signal=completionSignal(last);
    if(!duringSelection&&!signal)return {state:"unconfirmed",user:key(user),reply,reason:"completion-marker-missing"};
    // Read the entire explicitly identified assistant turn, never a picked fragment.
    const text=assistantText(last,signal);
    if(typeof text!=="string"||!text.trim()||text.length>100000)return {state:"unconfirmed",user:key(user),reply};
    // Exact command at the end of the assistant's own content; never use a user turn.
    // Rendered Markdown loses fence and quote syntax. Never treat those
    // descendants or interactive captions as model instructions.
    const parsed=PMProRecommendation.parse(text);
    const unsafe=parsed&&[...last.querySelectorAll(excluded+",button,[role=button]")].some(e=>
      /MODEL_NEXT:/.test(e.textContent||""));
    const target=unsafe?null:parsed;
    // Store only an ephemeral fingerprint for stability (not content or conversation IDs on disk).
    let hash=2166136261;for(let i=0;i<text.length;i++)hash=Math.imul(hash^text.charCodeAt(i),16777619);
    return {state:"completed",user:key(user),reply,node:last,stamp:text.length+":"+String(hash>>>0),target,signal,reason:unsafe?"directive-in-quote-code-or-control":null};
  }
  const same=(a,b)=>a.state==="completed"&&b.state==="completed"&&a.reply===b.reply&&(a.reply!==null||a.node===b.node)&&a.user===b.user&&a.stamp===b.stamp&&a.target===b.target;
  const sleep=ms=>new Promise(r=>setTimeout(r,ms));
  async function read(){
    const href=location.href,a=snapshot();
    if(a.state!=="completed")return a;
    await sleep(1100);
    const b=snapshot();
    return location.href===href&&same(a,b)?b:{state:"unconfirmed"};
  }
  function watch(onStatus,onChoice,isPaused=()=>false){
    const href=location.href,baseline=snapshot();
    let lastUser=baseline.user,lastReply=baseline.reply,baselineKnown=!!baseline.user,stable=null,stableAt=0,running=false,stopped=false,status="",pendingNodeUser=null;
    const announce=s=>{if(s!==status){status=s;onStatus(s);}};
    const stop=()=>{if(stopped)return;stopped=true;clearInterval(timer);window.removeEventListener("pagehide",stop);document.removeEventListener("visibilitychange",hidden);};
    const hidden=()=>{if(document.visibilityState!=="visible"){stop();announce("Автовыбор остановлен: вкладка скрыта.");}};
    async function step(){
      if(stopped||running)return;
      if(location.href!==href||!active()){stop();announce("Автовыбор остановлен: чат не активен.");return;}
      if(isPaused()){stable=null;return;}
      const s=snapshot();
      // A new user turn AND a new stable assistant identity are required.
      if(!s.user){stable=null;announce("Автовыбор: сообщения не распознаны. Настройки → Привязать сообщения.");return;}
      if(!baselineKnown){baselineKnown=true;lastUser=s.user;lastReply=s.reply;stable=null;pendingNodeUser=null;announce("Автовыбор: исходный запрос распознан; ожидаю следующий запрос.");return;}
      if(s.user===lastUser){stable=null;pendingNodeUser=null;return;}
      // DOM node identity can change on rerender. Before any ID-less
      // automatic action, observe a distinct user-only turn first.
      if(s.state==="waiting"&&!s.reply){pendingNodeUser=s.user;stable=null;announce("Автовыбор: новый запрос замечен, ожидаю ответ.");return;}
      if((s.user.startsWith("node:")||s.reply?.startsWith("node:"))&&pendingNodeUser!==s.user){stable=null;announce("Автовыбор: ожидаю новый запрос перед ответом без ID.");return;}
      if(!s.reply||s.reply===lastReply){stable=null;announce("Автовыбор: ожидаю новый ответ и его ID.");return;}
      if(s.state!=="completed"){stable=null;announce(s.state==="generating"?"Автовыбор: ответ генерируется.":"Автовыбор: ожидаю подтверждение завершения.");return;}
      if(!stable||!same(stable,s)){stable=s;stableAt=performance.now();return;}
      if(performance.now()-stableAt<1100)return;
      lastUser=s.user;lastReply=s.reply;stable=null;pendingNodeUser=null;
      if(!s.target){announce(s.reason?"Команда в цитате, коде или элементе управления. Выбор отменён.":"Ответ завершён. MODEL_NEXT не найден; модель не изменена.");return;}
      if(s.target==="STOP"){stop();announce("MODEL_NEXT: STOP. Автовыбор остановлен.");return;}
      if(!PMProRecommendation.supported(s.target)){stop();announce("Режим "+s.target+" не поддерживается. Автовыбор остановлен.");return;}
      running=true;
      try{
        const guard=()=>!stopped&&location.href===href&&active()&&same(s,snapshot(true));
        const result=await onChoice(s.target,guard);
        if(!result||!(/^(Подтверждено:|Уже выбрана:)/.test(result))||/Меню не закрылось|Меню оставлено открытым/.test(result)){
          stop();announce("Автовыбор остановлен: "+(result||"выбор не подтверждён."));}
        else announce("Автовыбор: "+result);
      }catch{stop();announce("Автовыбор остановлен: ошибка переключения.");}
      finally{running=false;}
    }
    const timer=setInterval(()=>void step(),500);
    window.addEventListener("pagehide",stop);document.addEventListener("visibilitychange",hidden);
    announce("Автовыбор: ожидаю следующий ответ.");
    function acknowledge(s){if(!stopped&&location.href===href&&s.state==="completed"&&s.user&&s.reply){baselineKnown=true;lastUser=s.user;lastReply=s.reply;stable=null;pendingNodeUser=null;}}
    return {stop,active:()=>!stopped,acknowledge};
  }
  // Learn two distinct sibling wrappers from trusted user clicks. Never click
  // the site, store transcript text, or infer authors from text/alignment.
  function beginCalibration(report){
    if(teaching||!active()||document.querySelector(roles))return false;
    teaching=true;const href=location.href;let user=null;
    function finish(message){
      teaching=false;clearTimeout(timer);document.removeEventListener("click",capture,true);
      document.removeEventListener("keydown",escape,true);document.removeEventListener("visibilitychange",cancel);
      window.removeEventListener("pagehide",cancel);report(message,true);
    }
    function cancel(){finish("Привязка сообщений отменена.");}
    function escape(e){if(e.key==="Escape")cancel();}
    function capture(e){
      if(!e.isTrusted||e.button!==0)return;
      if(href!==location.href||!active()){cancel();return;}
      const el=e.target;
      if(!(el instanceof Element)||el.closest(outside+",button,[role=button],a,#pmp-chrome-model-pilot")||!visible(el))return;
      // Only intercept the two explicit text selections, no site actions.
      e.preventDefault();e.stopImmediatePropagation();
      if(!user){user=el;report("2/2: нажмите текст последнего ответа ChatGPT.");return;}
      if(!user.isConnected||user===el||user.contains(el)||el.contains(user)){finish("Выберите два разных сообщения. Повторите привязку.");return;}
      let parent=user.parentElement;
      while(parent&&!parent.contains(el))parent=parent.parentElement;
      if(!parent||parent.matches("html,body")||parent.closest(outside)||parent.querySelector("textarea,[contenteditable=true],nav,[role=navigation]")){
        finish("Общая область сообщений не подтверждена.");return;
      }
      function child(node){while(node&&node.parentElement!==parent)node=node.parentElement;return node;}
      const u=child(user),a=child(el),siblings=[...parent.children].filter(visible);
      if(!u||!a||u===a||!u.classList.length||!a.classList.length||signature(u)===signature(a)||
         siblings.indexOf(a)!==siblings.indexOf(u)+1||!completionSignal(a,parent)){
        finish("Обёртки или кнопки завершения не различимы. Используйте ручную вставку.");return;
      }
      const previous=learned;
      learned={href,parent,user:signature(u),assistant:signature(a)};
      const list=turns();
      if(list.at(-2)!==u||list.at(-1)!==a||snapshot().state!=="completed"){
        learned=previous;finish("Последняя пара не подтверждена. Выберите последнюю пару или используйте ручную вставку.");return;
      }
      finish("Сообщения привязаны до перезагрузки страницы. Нажмите «Применить MODEL_NEXT» или включите автовыбор.");
    }
    document.addEventListener("click",capture,true);document.addEventListener("keydown",escape,true);
    document.addEventListener("visibilitychange",cancel);window.addEventListener("pagehide",cancel);
    const timer=setTimeout(cancel,60000);
    report("1/2: нажмите текст вашего последнего запроса (не кнопку).");
    return true;
  }
  function diagnose(){
    const s=snapshot(),count=selector=>document.querySelectorAll(selector).length,list=turns();
    const identity=k=>!k?"нет":k.startsWith("node:")?"DOM-узел (временный)":"атрибут";
    return "Ответ: "+s.state+"; запрос="+identity(s.user)+"; ответ="+identity(s.reply)+"; завершение="+(s.signal||s.reason||"нет")+"; причина="+(s.reason||"—")+"; MODEL_NEXT="+(s.target||"нет")+
      "\nСтруктура: main="+count("main")+"; article="+count("article")+"; turn="+count("[data-turn-id],[data-testid^='conversation-turn-']")+"; role="+count("[data-message-author-role]")+"; alt="+count(altRoles)+"; сообщения="+list.length+" (user="+list.filter(e=>role(e)==="user").length+", assistant="+list.filter(e=>role(e)==="assistant").length+"); markdown="+count(".markdown")+"; copy="+count("[data-testid='copy-turn-action-button']")+"; stop="+count("[data-testid='stop-button']");
  }
  globalThis.PMProResponseWatcher=Object.freeze({snapshot,read,watch,diagnose,same,beginCalibration});
})();
