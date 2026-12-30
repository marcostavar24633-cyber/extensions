/* Legacy transcript reader retained; independent assistant panel fallback ported from Chrome 0.4.2 de1cb30e690b1e15d637283b1065ed2a6769fa42. Native session owns polling. */
/* Local, opt-in MODEL_NEXT reading. Never sends or stores conversation contents. */
(() => {
  "use strict";
  const legacyRoles="[data-message-author-role='user'],[data-message-author-role='assistant']";
  const containers="article,section,div,[data-turn-id],[data-testid^='conversation-turn-']";
  const roleAttrs=["data-turn","data-message-role","data-author-role","data-role","data-message-type","data-sender-role"];
  const testRoles={"user-message":"user","assistant-message":"assistant","user-turn":"user","assistant-turn":"assistant"};
  const labelRoles={"user message":"user","assistant message":"assistant","сообщение пользователя":"user","ответ ассистента":"assistant"};
  const altRoles=roleAttrs.flatMap(attr=>["user","assistant"].map(v=>containers.split(",").map(tag=>tag+"["+attr+"='"+v+"']").join(","))).join(",")+
    ","+Object.keys(testRoles).map(v=>"div[data-testid='"+v+"'],article[data-testid='"+v+"'],section[data-testid='"+v+"']").join(",")+
    ","+Object.keys(labelRoles).map(v=>"div[aria-label='"+v+"' i],article[aria-label='"+v+"' i],section[aria-label='"+v+"' i]").join(",");
  const roles=legacyRoles+","+altRoles;
  const outside="nav,aside,header,footer,form,dialog,[role=dialog],[role=menu],[role=navigation],pre,code,blockquote,textarea,[contenteditable]";
  let learned=null, teaching=false;
  let detected=new WeakMap(), completionRoots=new WeakMap(), pairRoots=new WeakMap(), responseParts=new WeakMap(), discovery={source:"none",reason:"not-scanned",candidates:0,examined:0,shadows:0};
  const mainSelector="main,[role='main']";
  let anchorMemory=null;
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
  function role(e){return semanticRole(e)||learnedRole(e)||detected.get(e)||null;}
  const clean=s=>(s||"").normalize("NFKC").trim().toLowerCase();
  // IDs are not always exposed by the page. A verified turn node can still
  // have an ephemeral, page-lifetime identity; never persist it or derive
  // an identity from conversation text.
  const nodeKeys=new WeakMap();let nextNodeKey=0;
  function nodeKey(e){if(!e?.isConnected||!role(e))return null;
    const identity=role(e)==="user"?(pairRoots.get(e)||e):e;
    if(!nodeKeys.has(identity))nodeKeys.set(identity,++nextNodeKey);
    return "node:"+role(e)+":"+nodeKeys.get(identity);
  }
  const present=e=>!!e?.isConnected&&e.getBoundingClientRect().width>0&&e.getBoundingClientRect().height>0;
  // Traverse only open, rendered shadow trees. Hidden hosts cannot prove a turn.
  function blocked(e,selector){
    for(let n=e;n;n=n.getRootNode()?.host)if(n.closest?.(selector))return true;
    return false;
  }
  const visible=e=>{if(!e?.isConnected||blocked(e,"[hidden],[aria-hidden='true'],[inert]"))return false;
    const r=e.getBoundingClientRect(),s=getComputedStyle(e);return r.width>0&&r.height>0&&s.display!=="none"&&s.visibility==="visible";};
  const active=()=>location.origin==="https://chatgpt.com"&&/^\/(?:g\/[^/]+\/)?c\/[a-z0-9-]+\/?$/i.test(location.pathname)&&document.visibilityState==="visible"&&document.hasFocus();
  function openScopes(root,eligible){
    const scopes=[root];
    for(let i=0;i<scopes.length&&scopes.length<16;i++){
      for(const e of scopes[i].querySelectorAll("*")){
        if(e.shadowRoot&&eligible(e)&&!blocked(e,outside)&&scopes.length<16)scopes.push(e.shadowRoot);
      }
    }
    return scopes;
  }
  function explicitTurns(scope,eligible){
    const all=[...scope.querySelectorAll(roles)].filter(e=>eligible(e)&&!blocked(e,outside));
    if(!all.length)return {found:false,list:[]};
    if(all.some(e=>!semanticRole(e)))return {found:true,list:[]};
    const set=new Set(all),groups=new Map();
    function parentIn(e,selected){
      for(let p=e.parentElement;p&&p!==scope;p=p.parentElement)if(selected.has(p))return p;
      return null;
    }
    for(const e of all){
      let root=e,parent;
      while((parent=parentIn(root,set)))root=parent;
      if(semanticRole(e)!==semanticRole(root))return {found:true,list:[]};
      if(!groups.has(root))groups.set(root,[]);
      if(e.matches(legacyRoles))groups.get(root).push(e);
    }
    const list=[];
    for(const [root,legacy] of groups){
      const selected=new Set(legacy),unique=legacy.filter(e=>!parentIn(e,selected));
      if(unique.length>1)return {found:true,list:[]};
      list.push(unique[0]||root);
    }
    return {found:true,list};
  }
  function turns(duringSelection=false){
    detected=new WeakMap();completionRoots=new WeakMap();pairRoots=new WeakMap();responseParts=new WeakMap();discovery={source:"none",reason:"turn-role-not-recognized",candidates:0,examined:0,shadows:0};
    const eligible=duringSelection?present:visible;
    const mains=[...document.querySelectorAll(mainSelector)].filter(e=>eligible(e)&&!e.parentElement?.closest(mainSelector));
    if(mains.length>1){discovery.reason="ambiguous-main";return [];}
    const scope=mains[0]||document;
    const scopes=mains.length?openScopes(scope,eligible):[scope];
    discovery.shadows=scopes.length-1;
    const explicit=scopes.map(s=>explicitTurns(s,eligible)).filter(x=>x.found);
    if(explicit.length){
      discovery.source="semantic";
      if(explicit.length!==1||!explicit[0].list.length){discovery.reason="ambiguous-semantic-turns";return [];}
      discovery.reason="ok";return explicit[0].list;
    }
    // User-confirmed page-lifetime binding still takes precedence over inference.
    if(learned?.href===location.href&&learned.parent.isConnected&&scopes.some(s=>s.contains(learned.parent))){
      discovery.source="manual";
      const siblings=[...learned.parent.children].filter(eligible);
      if(siblings.some(e=>!learnedRole(e)&&e.innerText?.trim())){discovery.reason="unknown-sibling";return [];}
      const list=siblings.filter(learnedRole);
      if(list.some((e,i)=>i>0&&learnedRole(e)===learnedRole(list[i-1]))){discovery.reason="ambiguous-order";return [];}
      discovery.reason="ok";return list;
    }
    if(!mains.length)return [];
    const discovered=scopes.flatMap(s=>structuralCandidates(s,eligible));
    const rejected=discovered.some(c=>c.layout==="grouped-rejected");
    const groupedCandidates=discovered.filter(c=>c.layout==="grouped");
    // A flat pair discovered inside a verified grouped transcript is not a
    // separate transcript. Only exact matching nodes/roles may be absorbed.
    let candidates=discovered.filter(c=>c.layout!=="grouped-rejected"&&(c.layout==="grouped"||!groupedCandidates.some(g=>
      g.rows.some(row=>row.contains(c.parent))&&c.entries.every(([e,r])=>g.entries.some(([n,role])=>n===e&&role===r)))));
    // A strict anchor-first fallback is independent of the immediate sibling
    // shape. Do not use it to resolve two competing verified transcripts.
    if(!candidates.length||rejected){
      const anchored=scopes.map(s=>anchorTranscript(s,eligible)).filter(Boolean);
      if(anchored.length===1&&(!candidates.length||candidates.every(c=>
        anchored[0].rows.some(row=>row.contains(c.parent))&&c.entries.every(([e,r])=>anchored[0].entries.some(([n,role])=>n===e&&role===r)))))candidates=anchored;
      else if(rejected){discovery.reason="grouped-transcript-ambiguous";return [];}
      else if(anchored.length>1)candidates=anchored;
    }
    discovery.candidates=candidates.length;
    if(candidates.length!==1){
      discovery.reason=candidates.length?"ambiguous-transcript":
        ["structure-budget","assistant-action-anchor-missing","transcript-boundary-not-found"].includes(discovery.reason)?discovery.reason:"no-confirmed-transcript";
      return [];
    }
    const chosen=candidates[0];
    if(!duringSelection&&chosen.anchorExamples?.length>=2)anchorMemory={href:location.href,scope:chosen.anchorScope,parent:chosen.parent,examples:chosen.anchorExamples};
    for(const [e,r,completion,row,parts] of chosen.entries){detected.set(e,r);if(completion)completionRoots.set(e,completion);if(row)pairRoots.set(e,row);if(parts)responseParts.set(e,parts);}
    discovery.container=chosen.parent;discovery.layout=chosen.layout||"flat";
    discovery.source="structure";discovery.reason=chosen.pending?"unknown-streaming-tail":"ok";
    return chosen.entries.map(([e])=>e);
  }
  function key(e){
    if(!e)return null;
    if((learnedRole(e)||detected.has(e))&&!semanticRole(e))return nodeKey(e);
    const id=e.getAttribute("data-message-id")||e.closest("[data-message-id]")?.getAttribute("data-message-id");
    if(id&&/^[a-z0-9_-]{1,128}$/i.test(id))return "message:"+id;
    const owner=e.closest("[data-turn-id],[data-testid^='conversation-turn-']");
    const tid=owner?.getAttribute("data-turn-id");
    if(tid&&/^[a-z0-9_-]{1,128}$/i.test(tid))return "turn:"+tid+":"+role(e);
    const t=owner?.getAttribute("data-testid");
    return /^conversation-turn-[a-z0-9_-]{1,128}$/i.test(t||"")?t+":"+role(e):nodeKey(e);
  }
  const controlSelector="button,[role='button']";
  // Message-specific toolbars can be in a local header/footer inside main.
  // Navigation, menus, composer fields and quoted content remain excluded.
  const actionOutside="nav,aside,form,dialog,[role=dialog],[role=menu],[role=navigation],pre,code,blockquote,textarea,[contenteditable]";
  const copyNames=["copy","copy response","copy message","copy answer","копировать","копировать ответ","копировать сообщение","скопировать","скопировать ответ","скопировать сообщение"];
  const upNames=["good response","good answer","like","like response","like this response","thumbs up","thumb up","thumbsup","helpful","positive feedback","rate response as good","mark as helpful","upvote","хороший ответ","нравится","нравится ответ","лайк","поставить лайк","оценить положительно","положительная оценка ответа","положительная оценка","полезный ответ","отметить как полезный","отметить как хороший ответ"];
  const downNames=["bad response","bad answer","dislike","dislike response","dislike this response","thumbs down","thumb down","thumbsdown","not helpful","negative feedback","rate response as bad","mark as not helpful","downvote","плохой ответ","не нравится","не нравится ответ","дизлайк","поставить дизлайк","оценить отрицательно","отрицательная оценка ответа","отрицательная оценка","неполезный ответ","отметить как плохой ответ"];
  const rateNames=["rate response","rate answer","give feedback on response","feedback on response","оценить ответ","оценка ответа","оставить отзыв об ответе","отзыв об ответе"];
  const editNames=["edit message","edit prompt","edit user message","редактировать сообщение","изменить сообщение","редактировать запрос","изменить запрос"];
  const genericEdit=["edit","редактировать","изменить","править"];
  const stopNames=["stop generating","stop response","stop generation","остановить ответ","остановить генерацию","stop","остановить","прекратить генерацию"];
  const voiceNames=["read aloud","read response aloud","read answer aloud","read the response aloud","listen to response","listen to answer","прочитать вслух","прочесть вслух","читать вслух","прочитать ответ вслух","прочесть ответ вслух","озвучить","озвучить ответ","прослушать ответ","воспроизвести ответ","чтение вслух","прослушать"];
  const shareNames=["share","share response","share answer","поделиться","поделиться ответом","поделиться сообщением"];
  const regenerateNames=["regenerate","regenerate response","regenerate answer","retry","retry response","try again","повторить","повторить ответ","перегенерировать ответ","сгенерировать заново","попробовать снова"];
  const moreNames=["more","more actions","more options","other actions","другие действия","дополнительные действия","больше действий","ещё","еще"];
  const excluded="pre,code,blockquote,q,a,textarea,[contenteditable=true]";
  const kinds=[
    ["copy",copyNames,["copy-turn-action-button","copy-message-button"],["copy"]],
    ["up",upNames,["good-response-turn-action-button"],["thumbs-up","thumb-up"]],
    ["down",downNames,["bad-response-turn-action-button"],["thumbs-down","thumb-down"]],
    ["rate",rateNames,[],[]],
    ["edit-message",editNames,["edit-message-button","edit-turn-action-button"],[]],
    ["edit",genericEdit,[],["pencil","pencil-line","edit","edit-2","square-pen"]],
    ["stop",stopNames,["stop-button"],["square","square-stop"]],
    ["voice",voiceNames,["read-aloud-turn-action-button"],["volume-2","volume-up"]],
    ["share",shareNames,["share-turn-action-button"],["share","share-2"]],
    ["regenerate",regenerateNames,["regenerate-turn-action-button"],["refresh-cw","rotate-ccw"]],
    ["more",moreNames,[],["ellipsis","ellipsis-vertical","more-horizontal","more-vertical"]]
  ];
  const completionKinds=["up","down","rate","voice","share","regenerate"];
  // A rating cluster or two different, named response actions (not just Copy,
  // Share or More) can prove the assistant's completed action row.
  function responseActionSet(kinds){
    const set=new Set(kinds);
    return set.has("copy")&&(set.has("up")||set.has("down")||set.has("rate")||
      set.has("voice")&&(set.has("share")||set.has("regenerate"))||
      set.has("regenerate")&&set.has("share"));
  }
  function actionInfo(b){
    const refs=(b.getAttribute("aria-labelledby")||"").split(/\s+/).filter(Boolean).slice(0,3);
    const root=b.getRootNode();
    const labelled=refs.map(id=>root.getElementById?.(id)?.textContent||"").join(" ");
    const names=[b.getAttribute("aria-label"),b.getAttribute("title"),b.getAttribute("data-tooltip"),b.getAttribute("data-tooltip-content"),labelled].map(clean).filter(Boolean);
    const test=b.getAttribute("data-testid");
    // Never export labels, icons, selectors or values. Exact allowlists only;
    // arbitrary SVG paths or anonymous graphics are not proof of an action.
    const exact=kinds.filter(([,labels,ids])=>ids.includes(test)||names.some(n=>labels.includes(n)));
    if(exact.length===1)return {kind:exact[0][0],proof:"label"};
    if(exact.length>1||names.length)return null;
    const body=clean(b.innerText);
    const textMatch=kinds.filter(([,labels])=>labels.includes(body));
    if(textMatch.length===1)return {kind:textMatch[0][0],proof:"label"};
    if(body)return null;
    const icons=[...b.querySelectorAll("svg,[data-icon]")].slice(0,4);
    const explicit=kinds.filter(([, , , names])=>names.some(name=>icons.some(e=>
      e.getAttribute("data-icon")===name||e.classList.contains("lucide-"+name)||e.classList.contains("icon-"+name))));
    // A square icon alone could be a layout control, not a stop button.
    return explicit.length===1&&explicit[0][0]!=="stop"?{kind:explicit[0][0],proof:"icon"}:null;
  }
  function actions(root,eligible=visible,allowHover=false){
    const result=[];
    for(const b of root.querySelectorAll(controlSelector)){
      if(blocked(b,actionOutside+","+excluded))continue;
      const shown=eligible(b);
      // User actions often appear only on hover. Read a rendered DOM label
      // even with CSS visibility:hidden, but NEVER use it as completion or
      // click it. Hidden/inert/aria-hidden or display:none nodes do not count.
      const hover=allowHover&&!shown&&present(b)&&!blocked(b,"[hidden],[aria-hidden=true],[inert]")&&
        getComputedStyle(b).visibility==="hidden";
      if(!shown&&!hover)continue;
      const info=actionInfo(b);
      if(info&&(shown||["edit-message","edit","copy"].includes(info.kind)))result.push({b,...info,shown});
    }
    return result;
  }
  function grouped(a,b,root){
    // Two controls must belong to the same compact toolbar, not distant
    // sections of a transcript or unrelated controls inside generated content.
    for(let e=a.parentElement,i=0;e&&i<4;e=e.parentElement,i++){
      if(!root.contains(e))return false;
      if(e.contains(b))return e.querySelectorAll(controlSelector).length<=12;
      if(e===root)break;
    }
    return false;
  }
  function toolbar(root,eligible=visible){
    const all=actions(root,eligible,true),copy=all.filter(x=>x.kind==="copy");
    const edits=all.filter(x=>x.kind==="edit-message"||x.kind==="edit");
    const assistants=[];
    for(const c of copy.filter(x=>x.shown)){
      const peers=all.filter(r=>r.shown&&completionKinds.includes(r.kind)&&grouped(c.b,r.b,root));
      const ratings=peers.filter(r=>r.kind==="up"||r.kind==="down"||r.kind==="rate");
      if(ratings.some(r=>c.proof==="label"&&r.proof==="label")||
         ratings.some(r=>r.kind==="up")&&ratings.some(r=>r.kind==="down")){
        assistants.push({c,signal:"copy+feedback"});continue;
      }
      // The live report contains Edit and Copy, but no rating labels.
      // Two DISTINCT response-specific action names in the same toolbar
      // are sufficient; unknown/anonymous controls cannot fill the gap.
      const named=peers.filter(r=>r.proof==="label"&&["voice","share","regenerate"].includes(r.kind));
      const variants=new Set(named.map(r=>r.kind));
      if(c.proof==="label"&&variants.size>=2&&(variants.has("voice")||variants.has("regenerate")))
        assistants.push({c,signal:"copy+response-actions"});
    }
    const users=edits.filter(e=>e.kind==="edit-message"||copy.some(c=>grouped(c.b,e.b,root)));
    const weakEdit=edits.length===1&&edits[0].kind==="edit"&&edits[0].proof==="label"&&!users.length&&
      !all.some(x=>completionKinds.includes(x.kind)||x.kind==="copy");
    const conflict=assistants.length>1||users.length>1||!!assistants.length&&!!edits.length;
    return {assistant:assistants.length===1,signal:assistants.length===1?assistants[0].signal:null,
      user:users.length===1,weakEdit,conflict,all};
  }
  const busy=(last,eligible=visible)=>!!last?.closest("[aria-busy=true],[data-is-streaming=true]")||
    !!last?.querySelector("[aria-busy=true],[data-is-streaming=true],.result-streaming")||
    [document,...(last?.getRootNode() instanceof ShadowRoot?[last.getRootNode()]:[])].some(root=>
      [...root.querySelectorAll("[data-testid='stop-button'],"+controlSelector)].some(b=>eligible(b)&&!blocked(b,excluded)&&actionInfo(b)?.kind==="stop"));
  const classRoles={user:["user-message","message-user","message--user","user-turn","chat-message-user","user-message-bubble"],
    assistant:["assistant-message","message-assistant","message--assistant","assistant-turn","chat-message-assistant"]};
  function wrapperRole(e){
    const role=Object.keys(classRoles).filter(r=>classRoles[r].some(c=>e.classList.contains(c)));
    if(role.length>1)return "conflict";
    // Hidden accessibility headings are UI metadata. Do not match ordinary
    // visible headings that happen to say "You said" inside a prompt.
    const labels={"you said:":"user","you said":"user","вы сказали:":"user","вы сказали":"user","chatgpt said:":"assistant","chatgpt said":"assistant","chatgpt ответил:":"assistant","chatgpt ответил":"assistant"};
    const headings=[...e.children].filter(n=>n.matches("h1,h2,h3,h4,h5,h6,[role=heading]")&&(n.classList.contains("sr-only")||n.classList.contains("visually-hidden")));
    const ids=(e.getAttribute("aria-labelledby")||"").split(/\s+/).filter(Boolean).slice(0,2);
    for(const id of ids){const label=e.getRootNode().getElementById?.(id);if(label&&e.contains(label))headings.push(label);}
    const found=[...new Set(headings.map(n=>Object.hasOwn(labels,clean(n.textContent))?labels[clean(n.textContent)]:null).filter(Boolean))];
    const markers=[...new Set([...role,...found])];
    return markers.length===1?markers[0]:markers.length?"conflict":null;
  }
  function contentPresent(e){
    const walker=document.createTreeWalker(e,NodeFilter.SHOW_TEXT);
    let n,i=0;
    while((n=walker.nextNode())&&i++<500)if(n.textContent.trim()&&!n.parentElement?.closest(controlSelector+",script,style,[hidden],[aria-hidden=true],.sr-only,.visually-hidden"))return true;
    return false;
  }
  function structuralCandidates(scope,eligible){
    // Only assistant action anchors and known wrapper markers inside one
    // visible main region can nominate a transcript; never scan prose for roles.
    const branches=new Map(),anchors=actions(scope,eligible,true).filter(x=>["copy","edit-message","edit",...completionKinds].includes(x.kind));
    if(!responseActionSet(anchors.filter(x=>x.shown).map(x=>x.kind)))discovery.reason="assistant-action-anchor-missing";
    if(anchors.length>1200){discovery.reason="structure-budget";return [];}
    for(const {b,kind} of anchors){
      for(let p=b.parentElement,i=0;p&&p!==scope&&i<16;p=p.parentElement,i++){
        // p is a direct branch of the possible transcript parent. Controls
        // next to each other inside a toolbar cannot themselves be turns.
        const parent=p.parentElement;
        if(!parent||!scope.contains(parent)||parent.children.length<2||parent.children.length>600)continue;
        let map=branches.get(parent);if(!map)branches.set(parent,map=new Map());
        let set=map.get(p);if(!set)map.set(p,set=new Set());
        set.add(kind);
      }
    }
    const parents=[...branches].filter(([parent,children])=>{
      const hasAssistant=[...children.values()].some(responseActionSet);
      return hasAssistant&&(children.size>1||[...parent.children].some(e=>wrapperRole(e)==="user"));
    }).map(([parent])=>parent);
    discovery.examined+=parents.length;
    if(!parents.length&&discovery.reason!=="assistant-action-anchor-missing")discovery.reason="transcript-boundary-not-found";
    if(parents.length>160){discovery.reason="structure-budget";return [];}
    const cache=new WeakMap(),result=[];
    function inspect(e){
      if(cache.has(e))return cache.get(e);
      const t=toolbar(e,eligible),marker=wrapperRole(e);
      const conflict=t.conflict||marker==="conflict"||marker==="user"&&t.assistant||marker==="assistant"&&t.user;
      const r=conflict?"conflict":marker||(t.assistant?"assistant":t.user||t.weakEdit?"user":null);
      const item={r,marker,completion:t.assistant,weakEdit:t.weakEdit&&!marker,explicitEdit:t.all.some(x=>x.kind==="edit-message"),content:contentPresent(e),actionCount:t.all.length,strongUser:t.user&&!conflict&&!t.weakEdit};
      cache.set(e,item);return item;
    }
    // A role-free transcript can contain repeated *pair* wrappers instead
    // of alternating direct message siblings. Find two independent complete
    // pairs, each with disjoint user and assistant action branches. A third
    // branch may be the assistant body when its toolbar is a separate sibling.
    const meaningful=e=>[...e.children].filter(n=>eligible(n)&&!blocked(n,outside))
      .map(n=>({e:n,...inspect(n)})).filter(x=>x.content||x.e.matches(controlSelector)||x.e.querySelector(controlSelector+",img,svg,canvas,video,iframe"));
    function pair(row){
      let boundary=row;
      for(let depth=0;depth<12;depth++){
        if([...boundary.childNodes].some(n=>n.nodeType===Node.TEXT_NODE&&n.textContent.trim()))return null;
        const parts=meaningful(boundary);
        if(parts.length===1&&parts[0].e!==boundary){
          const only=parts[0];
          if(only.strongUser&&only.r==="user"&&only.content)return {entries:[[only.e,"user"]],complete:false};
          boundary=only.e;continue;
        }
        if(parts.length<2||parts.length>3||parts.some(x=>x.r==="conflict"))return null;
        const [u,m,a]=parts;
        if(!u.strongUser||u.r!=="user"||!u.content)return null;
        if(parts.length===2&&m.r==="assistant"&&m.completion&&m.content)
          return {entries:[[u.e,"user"],[m.e,"assistant",m.e]],complete:true};
        if(parts.length===3&&!m.r&&m.content&&!m.actionCount&&a.r==="assistant"&&a.completion&&!a.content)
          return {entries:[[u.e,"user"],[m.e,"assistant",a.e]],complete:true};
        // A new user plus an unfinished body may be observed before its
        // completion toolbar exists. Never read the body at this stage.
        if(parts.length===2&&!m.r&&m.content&&!m.actionCount)
          return {entries:[[u.e,"user"]],complete:false};
        return null;
      }
      return null;
    }
    function groupedTranscript(parent,rows){
      const pairs=rows.map(x=>x.actionCount?pair(x.e):null);
      const complete=pairs.filter(p=>p?.complete).length;
      if(complete<2)return null;
      // Once two complete pairs prove the grouped layout, a conflicting
      // sibling must invalidate the whole transcript, not permit an old
      // nested flat pair to be mistaken for the latest response.
      const rejected={parent,layout:"grouped-rejected"};
      if([...parent.childNodes].some(n=>n.nodeType===Node.TEXT_NODE&&n.textContent.trim()))return rejected;
      const entries=[];let pending=false;
      for(let i=0;i<rows.length;i++){
        const p=pairs[i],x=rows[i];
        if(p?.complete){entries.push(...p.entries.map(([e,r,c])=>[e,r,c,x.e]));continue;}
        if(i===rows.length-1&&(p&&!p.complete||x.strongUser&&x.r==="user"&&x.content)){
          entries.push(...(p?p.entries:[[x.e,"user"]]).map(([e,r,c])=>[e,r,c,x.e]));pending=true;continue;
        }
        return rejected;
      }
      return {parent,entries,pending,layout:"grouped",rows:rows.map(x=>x.e)};
    }
    for(const parent of parents){
      if(parent.matches("body,html")||blocked(parent,outside)||parent.querySelector("textarea,[contenteditable=true],[contenteditable=plaintext-only],nav,[role=navigation],form"))continue;
      const rows=[...parent.children].filter(e=>eligible(e)&&!blocked(e,outside))
        .map(e=>({e,...inspect(e)})).filter(x=>x.content||x.e.querySelector(controlSelector+",img,svg,canvas,video,iframe"));
      const paired=groupedTranscript(parent,rows);
      if(paired){result.push(paired);continue;}
      if(rows.length<2||rows.some(x=>x.r==="conflict"))continue;
      const anchors=rows.filter(x=>x.content&&x.r);
      const assistantCount=anchors.filter(x=>x.r==="assistant"&&x.completion).length;
      const userCount=anchors.filter(x=>x.r==="user").length;
      if(!assistantCount||!userCount)continue;
      // Generic Edit without Copy is only a tentative user signal.
      // Require two fully confirmed assistant action rows and two editable
      // request wrappers, never classify a single isolated Edit.
      if(anchors.some(x=>x.weakEdit)&&(assistantCount<2||userCount<2))continue;
      // A single pair needs a positive user-message edit label or an explicit
      // user wrapper. With generic Pencil + Copy, require two observed pairs.
      if((assistantCount<2||userCount<2)&&!anchors.some(x=>x.r==="user"&&(x.explicitEdit||x.marker==="user")))continue;
      // Reuse a role-specific wrapper fingerprint only if two strong examples
      // of each role agree and no observed role conflicts. No parity inference.
      const profiles=new Map();
      for(const x of anchors){
        if(!x.e.classList.length||x.r==="assistant"&&!x.completion)continue;
        const sig=signature(x.e);let v=profiles.get(sig);if(!v)profiles.set(sig,v={user:0,assistant:0});v[x.r]++;
      }
      const entries=[];let failed=false,pending=false;
      for(let i=0;i<rows.length;i++){
        const x=rows[i];let r=x.r;
        if(!r&&x.content&&assistantCount>=2&&userCount>=2){
          const v=profiles.get(signature(x.e));
          if(v?.user>=2&&!v.assistant)r="user";
          if(v?.assistant>=2&&!v.user)r="assistant";
        }
        if(!r||!x.content){
          if(i===rows.length-1&&entries.at(-1)?.[1]==="user"&&busy(x.e,eligible)){pending=true;break;}
          failed=true;break;
        }
        if(entries.at(-1)?.[1]===r){failed=true;break;}
        entries.push([x.e,r]);
      }
      if(failed||entries.length<2||!entries.some(([e,r],i)=>r==="assistant"&&inspect(e).completion&&entries[i-1]?.[1]==="user"))continue;
      // An earlier abandoned answer may be missing completion, but the last
      // assistant must prove completion separately before reading MODEL_NEXT.
      result.push({parent,entries,pending});
    }
    return result;
  }
  // Resolve compact local action bars before climbing message ancestors.
  // Never combine a user's copy with a distant assistant's rating.
  function anchorTranscript(scope,eligible){
    const controls=actions(scope,eligible,true),bars=new Map();
    const stats={user:0,assistant:0,sequence:"",rows:0,parts:0,liftedPairs:0,liftedParts:0,innerPairs:0,innerParts:0,geometry:"not-needed",outer:"",reason:"anchor-missing",outline:""};
    discovery.anchor=stats;
    if(controls.length>1200){stats.reason="anchor-budget";return null;}
    for(const x of controls){
      if(x.kind!=="edit-message"&&x.kind!=="copy")continue;
      for(let e=x.b.parentElement,depth=0;e&&e!==scope&&depth<8;e=e.parentElement,depth++){
        if(e.querySelectorAll(controlSelector).length>12||contentPresent(e))break;
        const t=toolbar(e,eligible);
        if(t.conflict)break;
        if(t.all.filter(a=>a.kind==="copy").length!==1)continue;
        const r=x.kind==="edit-message"&&t.user&&t.all.some(a=>a.kind==="edit-message")?"user":
          x.kind==="copy"&&t.assistant?"assistant":null;
        if(r){bars.set(e,r);break;}
      }
    }
    // Edit controls can disappear from the rendered chat while a reply is
    // streaming. Reuse only bars already proven in this page, or one newly
    // appended row matching a path repeated by TWO still-connected proven
    // rows and having its own independently confirmed assistant toolbar.
    // A generic Copy button is never sufficient without that prior proof.
    const strongBars=new Set([...bars].filter(([,r])=>r==="user").map(([e])=>e));
    const reused=new Set();
    const rowOf=(parent,node)=>{for(let e=node,i=0;e&&i<36;e=e.parentElement,i++)if(e.parentElement===parent)return e;return null;};
    const barPath=(row,bar)=>{
      const path=[];
      for(let e=bar;e&&e!==row&&path.length<36;e=e.parentElement){
        if(!e.parentElement)return null;
        path.unshift(e.tagName+":"+[...e.parentElement.children].indexOf(e));
        if(e.parentElement===row)return path.join("/");
      }
      return null;
    };
    const mem=anchorMemory;
    if(mem&&mem.href===location.href&&mem.scope===scope&&mem.parent.isConnected&&scope.contains(mem.parent)){
      const live=mem.examples.filter(x=>x.row.isConnected&&x.bar.isConnected&&x.row.parentElement===mem.parent&&x.row.contains(x.bar));
      const paths=new Map();
      for(const x of live)paths.set(x.path,(paths.get(x.path)||0)+1);
      const newRows=new Map(),oldRows=new Set(live.map(x=>x.row));
      const last=live.at(-1)?.row;
      // Admit an existing known bar even if its Edit control is hidden;
      // otherwise require two same-path examples for a single new row.
      for(const {b,kind,proof,shown} of controls){
        if(kind!=="copy"||proof!=="label"||!shown)continue;
        for(let e=b.parentElement,i=0;e&&e!==scope&&i<8;e=e.parentElement,i++){
          if(e.querySelectorAll(controlSelector).length>12||contentPresent(e))break;
          const t=toolbar(e,eligible);
          if(t.conflict||t.assistant)break;
          if(t.all.length!==1||t.all[0].kind!=="copy")continue;
          const row=rowOf(mem.parent,e);
          if(!row||!mem.parent.contains(e)||bars.has(e))continue;
          if(live.some(x=>x.row===row&&x.bar===e)){
            bars.set(e,"user");reused.add(e);break;
          }
          const path=barPath(row,e);
          if(oldRows.has(row)||!last||!(last.compareDocumentPosition(row)&Node.DOCUMENT_POSITION_FOLLOWING)||
            (paths.get(path)||0)<2||![...bars].some(([bar,r])=>r==="assistant"&&row.contains(bar)))continue;
          const candidates=newRows.get(row)||new Set();candidates.add(e);newRows.set(row,candidates);
        }
      }
      if(newRows.size===1){
        const candidates=[...newRows.values()][0];
        if(candidates.size===1){const e=[...candidates][0];bars.set(e,"user");reused.add(e);}
      }
    }
    const ordered=[...bars].map(([e,r])=>({e,r})).sort((a,b)=>a.e.compareDocumentPosition(b.e)&Node.DOCUMENT_POSITION_FOLLOWING?-1:1);
    stats.reused=reused.size;
    stats.user=ordered.filter(a=>a.r==="user").length;stats.assistant=ordered.filter(a=>a.r==="assistant").length;
    stats.sequence=ordered.slice(-16).map(a=>a.r==="user"?"U":"A").join("");
    const fail=reason=>{stats.reason=reason;return null;};
    if(stats.assistant<2||stats.user<2)return fail("anchor-too-few-pairs");
    if(ordered.length>120||ordered.some((a,i)=>i>0&&a.r===ordered[i-1].r||i===0&&a.r!=="user")||
      ordered.some((a,i)=>ordered.some((b,j)=>i!==j&&a.e.contains(b.e))))return fail("anchor-order-conflict");
    function common(nodes){
      for(let e=nodes[0],i=0;e&&i<36;e=e.parentElement,i++)if(nodes.every(n=>e.contains(n)))return e;
      return null;
    }
    function branch(root,node){
      for(let e=node,i=0;e&&i<36;e=e.parentElement,i++)if(e.parentElement===root)return e;
      return null;
    }
    const parent=common(ordered.map(a=>a.e));
    if(!parent||parent===scope||blocked(parent,outside)||parent.querySelector("textarea,[contenteditable=true],[contenteditable=plaintext-only],nav,[role=navigation],form"))
      return fail("anchor-transcript-boundary");
    const shown=e=>eligible(e);
    const hasText=e=>shown(e)&&contentPresent(e);
    const bareText=e=>[...e.childNodes].some(n=>n.nodeType===Node.TEXT_NODE&&n.textContent.trim());
    const meaningful=e=>hasText(e)||shown(e)&&(e.matches(controlSelector)||e.querySelector(controlSelector+",img,svg,canvas,video,iframe"));
    // The common action-bar ancestor can be smaller than the visual message
    // pair (e.g. a grid/portal-like layout with the answer in an outer sibling).
    // Only DOM-rendered text boxes may corroborate these extra branches.
    // Coordinates are local, never copied, stored or used for clicking.
    const textBox=e=>{
      const walker=document.createTreeWalker(e,NodeFilter.SHOW_TEXT),range=document.createRange();
      let n,seen=0,top=Infinity,bottom=-Infinity;const rects=[];
      while((n=walker.nextNode())){
        if(++seen>4000)return null;
        const el=n.parentElement;
        if(!n.textContent.trim()||!el||el.closest(controlSelector+",script,style,[hidden],[aria-hidden=true],.sr-only,.visually-hidden")||
          getComputedStyle(el).visibility!=="visible")continue;
        range.selectNodeContents(n);
        for(const r of range.getClientRects()){
          if(r.width>0&&r.height>0&&Number.isFinite(r.top)&&Number.isFinite(r.bottom)){
            top=Math.min(top,r.top);bottom=Math.max(bottom,r.bottom);if(rects.length>=4096)return null;rects.push({left:r.left,right:r.right,top:r.top,bottom:r.bottom});
          }
        }
      }
      return Number.isFinite(top)&&bottom>top?{top,bottom,rects}:null;
    };
    const barTop=e=>{
      const boxes=actions(e,eligible).filter(x=>x.shown&&["copy",...completionKinds].includes(x.kind))
        .map(x=>x.b.getBoundingClientRect()).filter(r=>r.width>0&&r.height>0&&Number.isFinite(r.top));
      return boxes.length?Math.min(...boxes.map(r=>r.top)):null;
    };
    const positionParts=(user,assistant,parts,after=null)=>{
      const u=textBox(user),a=barTop(assistant);
      if(!u||a===null||u.bottom>=a)return {reason:"anchor-lifted-endpoints"};
      const boxes=parts.map(node=>({node,box:textBox(node)}));
      if(boxes.some(x=>!x.box))return {reason:"anchor-lifted-no-text-box"};
      if(boxes.some(x=>x.box.top<Math.max(u.bottom,after??u.bottom)-1))return {reason:"anchor-lifted-before-user"};
      if(boxes.some(x=>x.box.bottom>a+1))return {reason:"anchor-lifted-after-toolbar"};
      boxes.sort((x,y)=>x.box.top-y.box.top);
      if(boxes.some((x,i)=>i>0&&x.box.top<boxes[i-1].box.bottom-1))return {reason:"anchor-lifted-overlap"};
      return {reason:"between",parts:boxes.map(x=>x.node)};
    };
    // Some rows put prompt, its toolbar and the assistant body in one
    // broad U+ branch, with the assistant toolbar as its sibling. Separate
    // the smallest text-bearing prompt wrapper, then require all remaining
    // text to lie AFTER the locally verified user toolbar and before A.
    const insideUser=(ub,u,a)=>{
      let prompt=null;
      for(let e=u.parentElement,i=0;e&&e!==ub&&i<36;e=e.parentElement,i++){
        if(hasText(e)){prompt=e;break;}
      }
      if(!prompt)return {reason:"anchor-inner-user-body"};
      const pbox=textBox(prompt);
      const userButtons=actions(u,eligible,true).filter(x=>x.shown&&["copy","edit-message"].includes(x.kind))
        .map(x=>x.b.getBoundingClientRect()).filter(r=>r.width>0&&r.height>0&&Number.isFinite(r.top)&&Number.isFinite(r.bottom));
      if(!pbox||userButtons.length<(reused.has(u)?1:2))return {reason:"anchor-inner-user-endpoints"};
      const upper=Math.min(...userButtons.map(r=>r.top)),lower=Math.max(...userButtons.map(r=>r.bottom));
      // A compact user toolbar can float at the side of the prompt, sharing
      // its Y range. Require actual disjoint rendered text/button rectangles
      // and still require all assistant parts below BOTH prompt and toolbar.
      if(pbox.bottom>upper+1&&pbox.rects.some(t=>userButtons.some(b=>
        Math.min(t.bottom,b.bottom)-Math.max(t.top,b.top)>1&&
        Math.min(t.right,b.right)-Math.max(t.left,b.left)>1)))
        return {reason:"anchor-inner-user-overlap"};
      const parts=[];
      for(let e=prompt;e!==ub;e=e.parentElement){
        const p=e.parentElement;
        if(!p||bareText(p))return {reason:"anchor-inner-unbounded-text"};
        parts.push(...[...p.children].filter(n=>n!==e&&hasText(n)));
      }
      if(!parts.length)return {reason:"anchor-inner-no-body"};
      const result=positionParts(prompt,a,parts,lower);
      return result.parts?{...result,prompt}:{reason:result.reason};
    };
    const rowGroups=new Map();
    for(const a of ordered){
      const row=branch(parent,a.e);if(!row)return fail("anchor-row-boundary");
      if(!rowGroups.has(row))rowGroups.set(row,[]);rowGroups.get(row).push(a);
    }
    stats.rows=rowGroups.size;
    // Report only counts, role symbols and text-presence bits, no content,
    // selectors, aria values, class names, URL, account or conversation IDs.
    const shape=e=>[...e.children].filter(shown).slice(0,16).map(n=>{
      const found=ordered.filter(a=>n.contains(a.e)).map(a=>a.r==="user"?"U":"A").join("");
      return (found||"-")+(hasText(n)?"+":"_")+"/"+Math.min(n.querySelectorAll(controlSelector).length,99);
    }).join(",");
    stats.outline=[...rowGroups].slice(-4).map(([row,group])=>{
      const b=group.length===2?common(group.map(a=>a.e)):row;
      return b?shape(b):"-";
    }).join(" | ");
    // All meaningful direct rows must belong to the same verified transcript;
    // no silently skipped later content or second competing transcript.
    if(bareText(parent)||[...parent.children].some(e=>meaningful(e)&&!rowGroups.has(e)))return fail("anchor-extra-transcript-row");
    const entries=[];let pending=false,completed=0;
    for(const [row,group] of rowGroups){
      if(group.length===1&&group[0].r==="user"&&row===Array.from(rowGroups.keys()).at(-1)&&hasText(row)){
        entries.push([row,"user",null,row]);pending=true;continue;
      }
      if(group.length!==2||group[0].r!=="user"||group[1].r!=="assistant")return fail("anchor-pair-order");
      const u=group[0].e,a=group[1].e,boundary=common([u,a]);
      if(!boundary||!row.contains(boundary)||bareText(boundary))return fail("anchor-pair-boundary");
      // Inventory every text-bearing sibling up to this pair's unique
      // transcript row. Do not discard outer content or treat it as an
      // assistant reply until the independent visual bounds prove ownership.
      const lifted=[],outerShape=[];
      for(let e=boundary;e!==row;e=e.parentElement){
        const p=e.parentElement;
        if(!p||bareText(p))return fail("anchor-direct-pair-text");
        const siblings=[...p.children].filter(shown);
        const extra=siblings.filter(n=>n!==e&&hasText(n));
        if(extra.length){
          lifted.push(...extra);
          outerShape.push(Math.min(p.children.length,99)+":"+Math.min(extra.length,99));
        }
      }
      if(lifted.length){
        stats.liftedParts+=lifted.length;
        stats.outer=[stats.outer,outerShape.join(">")].filter(Boolean).join(" | ").slice(0,240);
      }
      const ub=branch(boundary,u),ab=branch(boundary,a),children=[...boundary.children].filter(shown);
      const ui=children.indexOf(ub),ai=children.indexOf(ab);
      if(ui<0||ai<=ui||!hasText(ub))return fail("anchor-user-body");
      if(children.slice(0,ui).some(hasText)||children.slice(ai+1).some(hasText))return fail("anchor-outside-pair-content");
      const parts=children.slice(ui+1,ai).filter(hasText);
      // Gather the complete response path BEFORE the locally verified
      // assistant toolbar, even if its body is spread across several blocks.
      // Extra UI buttons without a role anchor do not by themselves erase
      // an otherwise proven body. Never include the user branch or toolbar.
      const nested=[];
      for(let e=a;e!==ab;e=e.parentElement){
        const p=e.parentElement;if(!p||bareText(p))return fail("anchor-unbounded-text");
        const siblings=[...p.children].filter(shown),i=siblings.indexOf(e);
        if(i<0||siblings.slice(i+1).some(hasText))return fail("anchor-after-toolbar-text");
        nested.unshift(...siblings.slice(0,i).filter(hasText));
      }
      parts.push(...nested,...lifted);
      let userBody=ub;
      if(!parts.length){
        const result=insideUser(ub,u,a);
        stats.geometry=result.reason;
        if(!result.parts)return fail(result.reason);
        userBody=result.prompt;parts.push(...result.parts);
        stats.innerPairs++;stats.innerParts+=parts.length;
      }
      if(parts.length>64||parts.some(n=>n.contains(u)||n.contains(a)||n.contains(userBody)||userBody.contains(n)||
        actions(n,eligible,true).some(x=>["edit-message","edit","up","down","rate"].includes(x.kind))))return fail("anchor-assistant-body");
      let response=parts;
      if(lifted.length){
        const result=positionParts(ub,a,parts);
        stats.geometry=result.reason;
        if(!result.parts)return fail(result.reason);
        response=result.parts;stats.liftedPairs++;
      }
      // The last body element is only an in-memory identity; all isolated
      // body segments are read together and checked again before selection.
      entries.push([userBody,"user",null,row],[response.at(-1),"assistant",a,row,response]);
      completed++;stats.parts+=response.length;
    }
    if(completed<2)return fail("anchor-too-few-pairs");
    // One unusual interleaving is not enough to authorize a lifted body.
    // At least two separately confirmed rows must exhibit the layout.
    if(stats.liftedPairs===1)return fail("anchor-lifted-not-repeated");
    if(stats.innerPairs===1)return fail("anchor-inner-not-repeated");
    stats.reason="ok";
    let anchorExamples=null;
    if(!reused.size){
      const examples=ordered.filter(x=>x.r==="user"&&strongBars.has(x.e)).map(x=>{
        const row=rowOf(parent,x.e);return {row,bar:x.e,path:row&&rowGroups.get(row)?.length===2&&barPath(row,x.e)};
      }).filter(x=>x.row&&x.path);
      if(examples.length>=2)anchorExamples=examples;
    }
    return {parent,entries,pending,layout:stats.innerPairs?"anchors-inner":stats.liftedPairs?"anchors-lifted":"anchors",rows:[...rowGroups.keys()],anchorExamples,anchorScope:scope};
  }
  function completionSignal(a,boundary=learned?.parent,eligible=visible){
    // A structural turn has an already verified sibling boundary; don't
    // borrow another response's copy button from a shared ancestor.
    if(detected.has(a)){
      const root=completionRoots.get(a)||a;
      const t=toolbar(root,eligible);
      return t.assistant&&!t.conflict?"toolbar-"+t.signal:null;
    }
    for(let owner=a,i=0;owner&&i<12;owner=owner.parentElement,i++){
      if(owner.matches("main,body,html,[role=main]")||owner===boundary||[...owner.querySelectorAll(roles)].some(e=>e!==a&&!a.contains(e)&&!e.contains(a)))break;
      const buttons=[...owner.querySelectorAll(controlSelector)].filter(b=>eligible(b)&&!blocked(b,excluded));
      if(buttons.some(b=>b.getAttribute("data-testid")==="copy-turn-action-button"))return "copy-testid";
      const t=toolbar(owner,eligible);if(t.assistant)return t.signal;
    }
    return null;
  }
  // Remove only verified turn-action button captions at the end of a turn.
  // Do not sample one markdown fragment or search text from another message.
  function assistantText(a,signal){
    let text=a.innerText;
    if(typeof text!=="string")return text;
    const buttons=[...a.querySelectorAll(controlSelector)].filter(b=>present(b)&&!blocked(b,excluded));
    const copy=buttons.filter(b=>actionInfo(b)?.kind==="copy"&&
      (b.getAttribute("data-testid")==="copy-turn-action-button"||toolbar(a,present).assistant));
    const actions=buttons.filter(b=>["copy","up","down","rate","voice","share","regenerate","more"].includes(actionInfo(b)?.kind)&&
      copy.some(c=>c===b||grouped(c,b,a)));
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
    const source=discovery.source,container=discovery.container||null,userNode=pairRoots.get(user)||user;
    if(!active())return {state:"inactive",user:key(user),reply:key(last),reason:"tab-not-active"};
    if(!list.length)return {state:"waiting",user:null,reply:null,reason:"turn-role-not-recognized",discovery:discovery.reason,source};
    if(role(last)!=="assistant"||(!duringSelection&&!visible(last)))return {state:"waiting",user:key(user),userNode,container,reply:null,source,reason:"assistant-turn-not-visible"};
    const reply=key(last);
    const parts=responseParts.get(last)||[last],elig=duringSelection?present:visible;
    if(parts.some(e=>busy(e,elig))||busy(completionRoots.get(last)||last,elig))return {state:"generating",user:key(user),userNode,container,reply,node:last,source};
    const signal=completionSignal(last,learned?.parent,duringSelection?present:visible);
    if((!duringSelection||source==="structure")&&!signal)return {state:"unconfirmed",user:key(user),userNode,container,reply,node:last,source,reason:"completion-marker-missing"};
    // Read the entire explicitly identified assistant turn, never a picked fragment.
    const text=parts.map(e=>assistantText(e,signal)).join("\n");
    if(typeof text!=="string"||!text.trim()||text.length>100000)return {state:"unconfirmed",user:key(user),reply};
    // Exact command at the end of the assistant's own content; never use a user turn.
    // Rendered Markdown loses fence and quote syntax. Never treat those
    // descendants or interactive captions as model instructions.
    const parsed=PMProRecommendation.parse(text);
    const unsafe=parsed&&parts.some(part=>[part,...part.querySelectorAll(excluded+",button,[role=button]")].some(e=>
      e.matches(excluded+",button,[role=button]")&&/MODEL_NEXT:/.test(e.textContent||"")));
    const target=unsafe?null:parsed;
    // Store only an ephemeral fingerprint for stability (not content or conversation IDs on disk).
    let hash=2166136261;for(let i=0;i<text.length;i++)hash=Math.imul(hash^text.charCodeAt(i),16777619);
    return {state:"completed",user:key(user),userNode,container,reply,node:last,source,stamp:text.length+":"+String(hash>>>0),target,signal,completionRoot:completionRoots.get(last)||last,parts,reason:unsafe?"directive-in-quote-code-or-control":null};
  }
  // Independent assistant-panel reader. Never assign a role to prompts,
  // borrow a prior directive, click page actions, or persist conversation text.
  function latestSnapshot(duringSelection=false){
    const legacy=snapshot(duringSelection);
    if(legacy.state==="completed"||legacy.user||!active()||
      discovery.source!=="none"||["ambiguous-main","ambiguous-transcript","grouped-transcript-ambiguous","structure-budget"].includes(discovery.reason))return legacy;
    const eligible=visible,stats={bars:0,reason:"assistant-panel-missing",external:null,externalAccepted:0};
    discovery.direct=stats;
    const fail=reason=>{stats.reason=reason;return {...legacy,reason,source:"assistant-only",target:null};};
    const mains=[...document.querySelectorAll(mainSelector)].filter(e=>eligible(e)&&!e.parentElement?.closest(mainSelector));
    if(mains.length!==1)return legacy;
    const scope=mains[0],controls=actions(scope,eligible),bars=new Map();
    if(controls.length>1200)return fail("assistant-panel-budget");
    const labelSignal=e=>{
      const a=actions(e,eligible),n=k=>a.filter(x=>x.kind===k&&x.proof==="label").length;
      if(a.some(x=>["edit","edit-message","stop"].includes(x.kind))||
        ["rate","up","down","copy","voice"].some(k=>a.filter(x=>x.kind===k).length>1))return null;
      return n("rate")===1||n("up")===1||n("down")===1?"rating":
        n("copy")===1&&n("voice")===1?"copy+voice":null;
    };
    for(const x of controls){
      if(x.proof!=="label"||!["rate","up","down","copy","voice"].includes(x.kind))continue;
      let best=null,signal=null;
      for(let e=x.b.parentElement,i=0;e&&e!==scope&&i<8;e=e.parentElement,i++){
        if(e.querySelectorAll(controlSelector).length>12||contentPresent(e))break;
        const v=labelSignal(e);if(v){best=e;signal=v;}
      }
      if(best)bars.set(best,signal);
    }
    const ordered=[...bars.keys()].sort((a,b)=>a.compareDocumentPosition(b)&Node.DOCUMENT_POSITION_FOLLOWING?-1:1);
    stats.bars=ordered.length;
    if(ordered.length<2||ordered.length>120||ordered.some((a,i)=>ordered.some((b,j)=>i!==j&&a.contains(b))))return fail("assistant-panel-count");
    const common=nodes=>{for(let e=nodes[0],i=0;e&&i<36;e=e.parentElement,i++)if(nodes.every(n=>e.contains(n)))return e;return null;};
    const branch=(parent,node)=>{for(let e=node,i=0;e&&i<36;e=e.parentElement,i++)if(e.parentElement===parent)return e;return null;};
    const parent=common(ordered);
    if(!parent||parent===scope||blocked(parent,outside)||parent.querySelector("textarea,[contenteditable],nav,form,dialog,iframe"))
      return fail("assistant-transcript-boundary");
    const rows=ordered.map(a=>branch(parent,a));
    if(rows.some(r=>!r)||new Set(rows).size!==rows.length)return fail("assistant-competing-panels");
    const bodyText=e=>eligible(e)&&contentPresent(e);
    const meaningful=e=>eligible(e)&&(contentPresent(e)||e.matches(controlSelector+",img,svg,canvas,video,iframe")||e.querySelector(controlSelector+",img,svg,canvas,video,iframe"));
    const bare=e=>[...e.childNodes].some(n=>n.nodeType===Node.TEXT_NODE&&n.textContent.trim());
    const lastRow=rows.at(-1);
    if(bare(parent)||[...parent.children].slice([...parent.children].indexOf(lastRow)+1).some(meaningful))
      return fail("assistant-unconfirmed-tail");
    // No competing chat-like content outside the transcript. A separate
    // visible composer and strictly identified static UI landmarks are
    // allowed, never unknown text, interactive controls, or media.
    const externalMedia="iframe,img,svg,canvas,video,audio,object,embed";
    const externalInteractive=controlSelector+",a,input,select,textarea,form,[contenteditable],[tabindex],[role=link],[role=menu],[role=dialog]";
    const externalTurn=roles+",article,[data-turn-id],[data-testid^='conversation-turn-'],.markdown,.prose";
    const contains=(n,selector)=>n.matches(selector)||!!n.querySelector(selector);
    const chromeText=n=>clean(n).replace(/\s+/g," ");
    const labelLandmark=(n,position)=>{
      const tag=n.tagName.toLowerCase(),roleValue=n.getAttribute("role");
      if(position==="before"&&(tag==="header"&&(!roleValue||roleValue==="banner")||tag==="div"&&roleValue==="banner"))return "banner";
      if(position==="after"&&(tag==="footer"&&(!roleValue||roleValue==="contentinfo")||tag==="div"&&roleValue==="contentinfo"))return "contentinfo";
      return null;
    };
    function staticChrome(n,position){
      const kind=labelLandmark(n,position);
      if(!kind||contains(n,externalMedia)||contains(n,externalInteractive)||contains(n,externalTurn))return false;
      const kids=[...n.querySelectorAll("*")];
      if(kids.length>12||[n,...kids].some(x=>x.shadowRoot||x.hasAttribute("aria-hidden")||x.hasAttribute("hidden")||x.hasAttribute("inert")||x!==n&&!/^(DIV|SPAN|P|SMALL|STRONG|B|EM|I|BR)$/.test(x.tagName)))return false;
      const raw=n.textContent||"",rendered=n.innerText||"";
      if(raw.length>256||rendered.length>256||chromeText(raw)!==chromeText(rendered))return false;
      const phrase=chromeText(rendered);
      return kind==="banner"?phrase==="chatgpt":new Set([
        "chatgpt can make mistakes. check important info.",
        "chatgpt может допускать ошибки. проверяйте важную информацию.",
        "chatgpt может ошибаться. проверяйте важную информацию."
      ]).has(phrase);
    }
    function externalShape(n,position,level){
      const t=n.tagName.toLowerCase(),r=n.getAttribute("role");
      // Only fixed names and bounded counts: never return page text,
      // URL, raw attributes, selectors, IDs or DOM coordinates.
      const tag=["div","section","aside","header","footer","nav","main","article","span","p","iframe","button","form"].includes(t)?t:"other";
      const landmark=["banner","contentinfo","navigation","complementary","region","status","alert","dialog","main"].includes(r)?r:"none-or-other";
      return {level,position,tag,landmark,text:contentPresent(n)?1:0,controls:Math.min(99,n.querySelectorAll(controlSelector).length+(n.matches(controlSelector)?1:0)),media:contains(n,externalMedia)?1:0,turn:contains(n,externalTurn)?1:0,interactive:contains(n,externalInteractive)?1:0};
    }
    for(let e=parent,i=0;e!==scope;e=e.parentElement){
      if(++i>36||!e.parentElement||bare(e.parentElement))return fail("assistant-transcript-boundary");
      const siblings=[...e.parentElement.children],index=siblings.indexOf(e);
      for(let j=0;j<siblings.length;j++){
        const n=siblings[j];
        if(n===e||!meaningful(n)||n.matches("textarea,[contenteditable=true],[contenteditable=plaintext-only]")||n.querySelector("textarea,[contenteditable=true],[contenteditable=plaintext-only]"))continue;
        const position=j<index?"before":"after";
        if(staticChrome(n,position)){stats.externalAccepted++;continue;}
        stats.external=externalShape(n,position,i);
        return fail("assistant-external-content");
      }
    }
    const relPath=(root,node)=>{
      const result=[];for(let e=node,i=0;e&&e!==root&&i<36;e=e.parentElement,i++){
        if(!e.parentElement)return null;
        result.unshift(e.tagName+":"+[...e.parentElement.children].indexOf(e));
        if(e.parentElement===root)return result.join("/");
      }return null;
    };
    const hasControl=e=>e.matches(controlSelector)||!!e.querySelector(controlSelector);
    const localBody=(row,bar)=>{
      let candidate=null;
      // Collect exactly one nearest body branch before the verified bar.
      // Any later visible content is unsafe, even above the nearest ancestor.
      for(let e=bar,i=0;e!==row;e=e.parentElement){
        if(++i>36||!e.parentElement||bare(e.parentElement))return null;
        const siblings=[...e.parentElement.children].filter(meaningful),index=siblings.indexOf(e);
        if(index<0||siblings.slice(index+1).length)return null;
        const before=siblings.slice(0,index);
        if(candidate){if(before.some(n=>!hasControl(n)))return null;continue;}
        const text=before.filter(bodyText);
        if(text.length){candidate=text.at(-1);if(before.at(-1)!==candidate||before.slice(0,-1).some(n=>!hasControl(n)))return null;}
      }
      if(!candidate)return null;
      // A broad branch can contain prompt controls plus a separate final
      // body. Descend only across explicit control-bearing boundaries.
      for(let i=0;hasControl(candidate);i++){
        if(i>=12||bare(candidate))return null;
        const kids=[...candidate.children].filter(meaningful),tail=kids.at(-1);
        if(!tail||!bodyText(tail)||kids.slice(0,-1).some(n=>!hasControl(n)))return null;
        if(kids.length===1&&hasControl(tail)===false)return null;
        candidate=tail;
      }
      if(!bodyText(candidate)||candidate.querySelector("iframe,canvas,video,img,textarea,[contenteditable]"))return null;
      const barRect=bar.getBoundingClientRect(),r=candidate.getBoundingClientRect();
      if(r.width<=0||r.height<=0||r.bottom>barRect.top+1||r.left>barRect.left+Math.max(24,row.getBoundingClientRect().width*.12))return null;
      return candidate;
    };
    const a=ordered.at(-1),b=ordered.at(-2),row=lastRow,previous=rows.at(-2),part=localBody(row,a),other=localBody(previous,b);
    if(!part||!other||relPath(row,a)!==relPath(previous,b)||relPath(row,part)!==relPath(previous,other))
      return fail("assistant-local-body-unconfirmed");
    if(busy(part,eligible)||busy(a,eligible))return fail("assistant-generating");
    const text=part.innerText;
    if(typeof text!=="string"||!text.trim()||text.length>100000)return fail("assistant-empty-body");
    const parsed=PMProRecommendation.parse(text);
    const unsafe=parsed&&[part,...part.querySelectorAll(excluded+",button,[role=button]")].some(e=>
      e.matches(excluded+",button,[role=button]")&&/MODEL_NEXT:/.test(e.textContent||""));
    let hash=2166136261;for(let i=0;i<text.length;i++)hash=Math.imul(hash^text.charCodeAt(i),16777619);
    detected.set(part,"assistant");
    stats.reason="ok";discovery.reason="ok";discovery.source="assistant-only";discovery.layout="assistant-local-panel";
    return {state:"completed",source:"assistant-only",user:null,container:parent,row,reply:nodeKey(part),node:part,
      completionRoot:a,parts:[part],stamp:text.length+":"+String(hash>>>0),target:unsafe?null:parsed,signal:"toolbar-"+bars.get(a),reason:unsafe?"directive-in-quote-code-or-control":null};
  }
  const same=(a,b)=>a.state==="completed"&&b.state==="completed"&&a.reply===b.reply&&(a.reply!==null||a.node===b.node)&&a.user===b.user&&a.stamp===b.stamp&&a.target===b.target&&a.source===b.source&&(!["structure","assistant-only"].includes(a.source)||a.row===b.row&&a.node===b.node&&a.container===b.container&&a.userNode===b.userNode&&a.completionRoot===b.completionRoot&&a.parts.length===b.parts.length&&a.parts.every((p,i)=>p===b.parts[i]));
  const sleep=ms=>new Promise(r=>setTimeout(r,ms));
  async function read(){
    const href=location.href,a=latestSnapshot();
    if(a.state!=="completed")return a;
    await sleep(1100);
    const b=latestSnapshot();
    return location.href===href&&same(a,b)?b:{state:"unconfirmed"};
  }
  // Explicit diagnostics only: static reason codes and bounded counts, no message text,
  // identity, address, DOM class, attributes, clipboard access, or content fingerprint.
  const diagnosticReasons=new Set(["assistant-panel-missing","assistant-panel-budget","assistant-panel-count","assistant-transcript-boundary","assistant-competing-panels","assistant-unconfirmed-tail","assistant-external-content","assistant-local-body-unconfirmed","assistant-generating","assistant-empty-body", "ambiguous-main","ambiguous-order","ambiguous-semantic-turns","anchor-after-toolbar-text","anchor-assistant-body","anchor-body-overlap","anchor-budget","anchor-direct-pair-text","anchor-extra-pair-content","anchor-extra-transcript-row","anchor-inner-no-body","anchor-inner-not-repeated","anchor-inner-unbounded-text","anchor-inner-user-body","anchor-inner-user-endpoints","anchor-inner-user-overlap","anchor-lifted-after-toolbar","anchor-lifted-before-user","anchor-lifted-endpoints","anchor-lifted-no-text-box","anchor-lifted-not-repeated","anchor-lifted-overlap","anchor-missing","anchor-order-conflict","anchor-outside-pair-content","anchor-pair-boundary","anchor-pair-order","anchor-row-boundary","anchor-too-few-pairs","anchor-transcript-boundary","anchor-unbounded-text","anchor-user-body","anchor-user-overlap","assistant-action-anchor-missing","assistant-turn-not-visible","between","completion-marker-missing","directive-in-quote-code-or-control","grouped-transcript-ambiguous","no-confirmed-transcript","none","not-scanned","ok","other","structure-budget","tab-not-active","transcript-boundary-not-found","turn-role-not-recognized","unknown-sibling","unknown-streaming-tail"]);
  const reasonCode=value=>diagnosticReasons.has(value)?value:"other";
  function summary(){
    const s=latestSnapshot(),mains=[...document.querySelectorAll(mainSelector)].filter(e=>visible(e)&&!e.parentElement?.closest(mainSelector));
    const scope=mains.length===1?mains[0]:null;
    const controls=scope?openScopes(scope,visible).flatMap(root=>actions(root,visible,true)):[];
    const n=x=>Math.min(99,x);
    const count=k=>n(controls.filter(x=>x.kind===k).length);
    const state=["inactive","waiting","generating","unconfirmed","completed"].includes(s.state)?s.state:"unconfirmed";
    const source=["none","semantic","manual","structure","assistant-only"].includes(s.source)?s.source:"none";
    const primary=reasonCode(s.reason||s.discovery||discovery.reason||"none");
    const anchor=reasonCode(discovery.anchor?.reason||"none");
    return "RESPONSE: "+state+"; source="+source+"; reason="+primary+"; anchor="+anchor+
      "; user="+Number(!!s.user)+"; reply="+Number(!!s.reply)+"; complete="+Number(!!s.signal)+
      "; main="+n(mains.length)+"; article="+n(scope?.querySelectorAll("article").length||0)+
      "; role="+n(scope?.querySelectorAll(roles).length||0)+"; copy="+count("copy")+
      "; edit="+n(count("edit")+count("edit-message"))+"; stop="+count("stop");
  }
  globalThis.PMProResponseWatcher=Object.freeze({snapshot,latestSnapshot,read,same,summary});
})();
