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
  const voiceNames=["read aloud","read response aloud","read answer aloud","read the response aloud","listen to response","listen to answer","прочитать вслух","прочесть вслух","читать вслух","прочитать ответ вслух","прочесть ответ вслух","озвучить","озвучить ответ","озвучить текст","read text aloud","прослушать ответ","воспроизвести ответ","чтение вслух","прослушать"];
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
    const stats={user:0,assistant:0,sequence:"",rows:0,parts:0,liftedPairs:0,liftedParts:0,innerPairs:0,innerParts:0,latestPrefix:0,isolatedUsers:0,rightUsers:0,bubbleUsers:0,overlapWhitespace:0,overlapText:0,overlapUnconfirmed:0,geometry:"not-needed",outer:"",reason:"anchor-missing",outline:""};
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
    const firstUser=ordered.findIndex(a=>a.r==="user");
    // Historical A-only prefix is not evidence of a new prompt or a reply
    // to read. Defer this one bounded exception to the row/path verification.
    // Adjacent A within the verified tail and nested anchors still conflict.
    if(ordered.length>120||firstUser<0||firstUser>24||
      ordered.some((a,i)=>i>firstUser&&a.r==="assistant"&&ordered[i-1].r==="assistant")||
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
    const renderedTextNode=n=>{
      const el=n.parentElement;
      return !!(n.textContent.trim()&&el&&!el.closest(controlSelector+",script,style,[hidden],[aria-hidden=true],.sr-only,.visually-hidden")&&
        getComputedStyle(el).visibility==="visible");
    };
    const textBox=e=>{
      const walker=document.createTreeWalker(e,NodeFilter.SHOW_TEXT),range=document.createRange();
      let n,seen=0,top=Infinity,bottom=-Infinity;const rects=[];
      while((n=walker.nextNode())){
        if(++seen>4000)return null;
        if(!renderedTextNode(n))continue;
        range.selectNodeContents(n);
        for(const r of range.getClientRects()){
          if(r.width>0&&r.height>0&&Number.isFinite(r.top)&&Number.isFinite(r.bottom)){
            top=Math.min(top,r.top);bottom=Math.max(bottom,r.bottom);if(rects.length>=4096)return null;rects.push({left:r.left,right:r.right,top:r.top,bottom:r.bottom});
          }
        }
      }
      return Number.isFinite(top)&&bottom>top?{top,bottom,rects}:null;
    };
    const intersects=(t,b)=>Math.min(t.bottom,b.bottom)-Math.max(t.top,b.top)>1&&
      Math.min(t.right,b.right)-Math.max(t.left,b.left)>1;
    // A range spanning an entire text node may include preserved spaces.
    // Re-check only the intersecting node's non-whitespace runs, with the
    // same text eligibility as textBox. Keep actual glyph overlap and any
    // malformed/unbounded evidence fail-closed. No text/rects leave this function.
    const classifyPromptOverlap=(prompt,buttons)=>{
      const walker=document.createTreeWalker(prompt,NodeFilter.SHOW_TEXT),range=document.createRange();
      let n,seen=0,runs=0,matched=0;
      const validRect=r=>r.width>0&&r.height>0&&
        [r.left,r.right,r.top,r.bottom].every(Number.isFinite);
      while((n=walker.nextNode())){
        if(++seen>500)return "unconfirmed";
        if(!renderedTextNode(n))continue;
        range.selectNodeContents(n);
        const whole=[...range.getClientRects()];
        if(whole.some(r=>r.width>0&&r.height>0&&!validRect(r)))return "unconfirmed";
        if(!whole.filter(validRect).some(t=>buttons.some(b=>intersects(t,b))))continue;
        matched++;
        let renderedRuns=0;
        for(const m of n.textContent.matchAll(/\S+/gu)){
          if(++runs>256)return "unconfirmed";
          range.setStart(n,m.index);range.setEnd(n,m.index+m[0].length);
          const rects=[...range.getClientRects()];
          // If the whole range intersects but a word cannot be measured,
          // lack of geometry is not evidence that the region is empty.
          if(!rects.length||rects.some(r=>!validRect(r)))return "unconfirmed";
          renderedRuns++;
          if(rects.some(t=>buttons.some(b=>intersects(t,b))))return "text";
        }
        if(!renderedRuns)return "unconfirmed";
      }
      return matched?"whitespace":"unconfirmed";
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
      if(pbox.bottom>upper+1&&pbox.rects.some(t=>userButtons.some(b=>intersects(t,b)))){
        const verdict=classifyPromptOverlap(prompt,userButtons);
        if(verdict==="text"){stats.overlapText++;return {reason:"anchor-inner-user-overlap"};}
        if(verdict!=="whitespace"){stats.overlapUnconfirmed++;return {reason:"anchor-inner-user-overlap-unconfirmed"};}
        // Only a proven whitespace-only intersection may proceed. The
        // independent assistant/toolbar bounds and all ownership checks below
        // still run; never accept an answer overlapping the prompt.
        stats.overlapWhitespace++;
      }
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
    // A historical user-only row is allowed only between independent
    // complete U/A rows. Prove a single local text branch and the original
    // exact Edit+Copy toolbar; never absorb other unexplained row content.
    const isolatedUser=(row,b)=>{
      if(!strongBars.has(b)||reused.has(b)||row.querySelector("iframe,canvas,video,img,[contenteditable],textarea,form,dialog,[aria-busy=true],[data-is-streaming=true]"))return null;
      const t=toolbar(row,eligible);
      if(t.conflict||!t.user||t.assistant||t.all.length!==2||
        !t.all.every(x=>b.contains(x.b)&&x.proof==="label"&&["copy","edit-message"].includes(x.kind)))return null;
      if([...row.querySelectorAll(controlSelector)].some(c=>!b.contains(c)))return null;
      const bodies=[];
      for(let e=b,i=0;e!==row;e=e.parentElement){
        if(++i>36||!e?.parentElement||bareText(e.parentElement))return null;
        for(const child of e.parentElement.children){
          if(child===e)continue;
          if(contentPresent(child)){
            if(child.matches(controlSelector)||child.querySelector(controlSelector)||!shown(child))return null;
            bodies.push(child);
          }else if(meaningful(child))return null;
        }
      }
      if(bodies.length!==1||!textBox(bodies[0]))return null;
      return bodies[0];
    };
    // Visual corroboration is intentionally optional: themes, widths and
    // prompt formatting vary. Never infer a message role from color alone.
    const visualUser=(prompt,row)=>{
      const box=textBox(prompt),bounds=parent.getBoundingClientRect();
      if(box&&bounds.width>0){
        const left=Math.min(...box.rects.map(r=>r.left)),right=Math.max(...box.rects.map(r=>r.right));
        if((left+right)/2>bounds.left+bounds.width*0.55)stats.rightUsers++;
      }
      for(let e=prompt,i=0;e&&row.contains(e)&&i<20;e=e.parentElement,i++){
        const style=getComputedStyle(e),bg=style.backgroundColor;
        if(bg!=="transparent"&&bg!=="rgba(0, 0, 0, 0)"&&parseFloat(style.borderTopLeftRadius)>0){
          stats.bubbleUsers++;break;
        }
      }
    };
    const completeGroup=g=>g?.length===2&&g[0].r==="user"&&g[1].r==="assistant";
    let groups=[...rowGroups];
    if(firstUser>0){
      // Never read historical A-only bodies, reconstruct their U roles, or
      // use their MODEL_NEXT text. Permit only whole leading sibling rows
      // with ONE assistant toolbar and a path independently repeated by the
      // two immediately following complete, exact-label U/A rows. No
      // arbitrary unknown middle/tail row, competing or nested toolbar.
      const history=groups.slice(0,firstUser),tail=groups.slice(firstUser);
      if(reused.size||history.length!==firstUser||!completeGroup(tail[0]?.[1])||
        !completeGroup(tail[1]?.[1])||history.some(([,g])=>g.length!==1||g[0].r!=="assistant"))
        return fail("anchor-latest-prefix-unconfirmed");
      const aPath=barPath(tail[0][0],tail[0][1][1].e);
      if(!aPath||aPath!==barPath(tail[1][0],tail[1][1][1].e)||
        [tail[0],tail[1]].some(([,g])=>!strongBars.has(g[0].e)||
          !toolbar(g[0].e,eligible).all.every(x=>x.proof==="label"))||
        history.some(([row,g])=>barPath(row,g[0].e)!==aPath||
          actions(row,eligible,true).some(x=>["edit-message","edit","stop"].includes(x.kind))||
          !toolbar(g[0].e,eligible).assistant))
        return fail("anchor-latest-prefix-path");
      stats.latestPrefix=history.length;
      groups=tail;
    }
    const entries=[];let pending=false,completed=0;
    for(let index=0;index<groups.length;index++){
      const [row,group]=groups[index];
      if(group.length===1&&group[0].r==="user"&&index<groups.length-1){
        if(stats.isolatedUsers||!completeGroup(groups[index-1]?.[1])||!completeGroup(groups[index+1]?.[1]))
          return fail("anchor-historical-user-order");
        const prompt=isolatedUser(row,group[0].e);
        if(!prompt)return fail("anchor-historical-user-unconfirmed");
        stats.isolatedUsers++;visualUser(prompt,row);
        entries.push([prompt,"user",null,row]);continue;
      }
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
      visualUser(userBody,row);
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
    return {parent,entries,pending,layout:stats.latestPrefix?(stats.innerPairs?"anchors-latest-inner":stats.liftedPairs?"anchors-latest-lifted":"anchors-latest"):stats.innerPairs?"anchors-inner":stats.liftedPairs?"anchors-lifted":"anchors",rows:groups.map(([row])=>row),anchorExamples,anchorScope:scope};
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
    const structural=discovery.source==="structure";
    const legacyConfirmed=legacy.state==="completed"||!!legacy.user;
    if(!active()||(!structural&&legacyConfirmed)||
      !["none","structure"].includes(discovery.source)||["ambiguous-main","ambiguous-transcript","grouped-transcript-ambiguous","structure-budget"].includes(discovery.reason))return legacy;
    const eligible=visible,stats={bars:0,reason:"assistant-panel-missing",external:null,externalBlocks:[],externalAccepted:0,visualPrefixAccepted:0,headerAccepted:0,statusAccepted:0};
    discovery.direct=stats;
    const fail=reason=>{stats.reason=reason;return legacyConfirmed?legacy:{...legacy,reason,source:"assistant-only",target:null};};
    const mains=[...document.querySelectorAll(mainSelector)].filter(e=>eligible(e)&&!e.parentElement?.closest(mainSelector));
    if(mains.length!==1)return legacy;
    const scope=mains[0],controls=actions(scope,eligible),bars=new Map();
    if(controls.length>1200)return fail("assistant-panel-budget");
    const voiceOnly=controls.filter(x=>x.proof==="label"&&x.kind==="voice").length>=2;
    const labelSignal=e=>{
      const a=actions(e,eligible),n=k=>a.filter(x=>x.kind===k&&x.proof==="label").length;
      if(a.some(x=>["edit","edit-message","stop"].includes(x.kind))||
        ["rate","up","down","copy","voice"].some(k=>a.filter(x=>x.kind===k).length>1))return null;
      if(voiceOnly)return n("voice")===1?"voice":null;
      return n("rate")===1||n("up")===1||n("down")===1?"rating":
        n("copy")===1&&n("voice")===1?"copy+voice":null;
    };
    for(const x of controls){
      if(x.proof!=="label"||!(voiceOnly?x.kind==="voice":["rate","up","down","copy","voice"].includes(x.kind)))continue;
      let best=null,signal=null;
      for(let e=x.b.parentElement,i=0;e&&e!==scope&&i<8;e=e.parentElement,i++){
        if(e.querySelectorAll(controlSelector).length>12||contentPresent(e))break;
        const v=labelSignal(e);if(v){best=e;signal=v;}
      }
      if(best)bars.set(best,signal);
    }
    stats.voiceOnly=voiceOnly;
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
    const meaningful=e=>eligible(e)&&(contentPresent(e)||e.matches(controlSelector+",img,svg,canvas,video,iframe,audio,object,embed")||e.querySelector(controlSelector+",img,svg,canvas,video,iframe,audio,object,embed"));
    const bare=e=>[...e.childNodes].some(n=>n.nodeType===Node.TEXT_NODE&&n.textContent.trim());
    const lastRow=rows.at(-1);
    if(bare(parent)||[...parent.children].slice([...parent.children].indexOf(lastRow)+1).some(meaningful))
      return fail("assistant-unconfirmed-tail");
    // No competing chat-like content outside the transcript. A separate
    // visible composer, strictly identified static UI landmarks, and a
    // proven earlier noninteractive visual-only prefix are allowed.
    // Never use external nodes as message bodies or accept visual tails.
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
    const mediaKinds=n=>["svg","img","canvas","iframe","video","audio","object","embed"].filter(tag=>contains(n,tag));
    const aboveLast=n=>{const r=n.getBoundingClientRect(),last=lastRow.getBoundingClientRect();return r.width>0&&r.height>0&&r.bottom<=last.top+1;};
    // An interactive top-level banner is not a response. Require positive
    // identification of every control, not merely a header tag or empty text.
    // Unknown labels are counted, never returned or clicked.
    const headerLabels=new Map([
      ...["open sidebar","close sidebar","toggle sidebar","открыть боковую панель","закрыть боковую панель","открыть меню","свернуть боковую панель"].map(x=>[x,"sidebar"]),
      ...["new chat","start new chat","новый чат","начать новый чат"].map(x=>[x,"new"]),
      ...["choose model","select model","switch model","model selector","model switcher","выбрать модель","выбор модели","сменить модель","переключить модель"].map(x=>[x,"model"]),
      ...["share","share chat","share conversation","поделиться","поделиться чатом","поделиться беседой"].map(x=>[x,"share"]),
      ...["conversation options","chat options","open conversation menu","more options","more actions","опции чата","меню чата","действия с чатом","другие действия","ещё","еще"].map(x=>[x,"menu"])
    ]);
    const headerIds=new Map([["model-switcher-dropdown-button","model"],["share-chat-button","share"],
      ["conversation-options-button","menu"],["new-chat-button","new"],["open-sidebar-button","sidebar"],["close-sidebar-button","sidebar"]]);
    const headerKind=raw=>{
      const v=chromeText(raw);
      return headerLabels.get(v)||(/^(?:chatgpt(?: 6\.2 sol)?|6\.2 sol)(?: (?:instant|thinking|medium|high|средний|высокий))?$/.test(v)?"model":null);
    };
    function interactiveHeader(n,position){
      const reject=(reason,known=0,total=0)=>({ok:false,reason,known,total});
      if(labelLandmark(n,position)!=="banner")return reject("header-not-banner");
      if(!aboveLast(n))return reject("header-overlap");
      if(contains(n,externalTurn)||contains(n,"iframe,img,canvas,video,audio,object,embed,script,form,input,select,textarea,a,[contenteditable],[role=link],[role=menu],[role=dialog]"))return reject("header-foreign");
      if(contentPresent(n))return reject("header-content");
      const buttons=[...n.querySelectorAll(controlSelector)],total=Math.min(99,buttons.length);
      if(buttons.length<2||buttons.length>6)return reject("header-count",0,total);
      const accepted=new Set(),categories=new Set(),dormant=new Set();
      const classify=b=>{
        const labels=[b.getAttribute("aria-label"),b.getAttribute("title"),b.innerText].filter(v=>v?.trim());
        const id=headerIds.get(b.getAttribute("data-testid")),kinds=labels.map(headerKind);
        const values=new Set([...kinds,...(id?[id]:[])]);
        return kinds.some(k=>!k)||values.size>1?null:values.size===1?[...values][0]:undefined;
      };
      const rendered=el=>{const r=el.getBoundingClientRect(),v=getComputedStyle(el);return r.width>0&&r.height>0&&v.display!=="none"&&v.visibility==="visible";};
      for(const b of buttons){
        const children=buttons.filter(other=>other!==b&&b.contains(other));
        if(!visible(b)){
          // A responsive hidden icon is not a navigation witness. It must
          // genuinely have no painted descendants or raw text, not merely
          // aria-hidden over a still-visible control.
          if([b,...b.querySelectorAll("*")].some(rendered)||(b.textContent||"").trim()||children.length)
            return reject("header-hidden-control",accepted.size,total);
          const k=classify(b);
          if(k===null)return reject("header-hidden-unknown",accepted.size,total);
          dormant.add(b);accepted.add(b);continue;
        }
        if(children.length){
          // Collapse only a redundant, non-focusable role wrapper around
          // exactly one independently named native button.
          const inner=children[0],k=classify(b),ik=classify(inner);
          if(children.length!==1||b.tagName==="BUTTON"||b.getAttribute("role")!=="button"||
            b.hasAttribute("tabindex")&&b.getAttribute("tabindex")!=="-1"||!visible(inner)||inner.tagName!=="BUTTON"||!ik||k===null||k&&k!==ik)
            return reject("header-nested-control",accepted.size,total);
          accepted.add(b);continue;
        }
        const k=classify(b);
        if(!k)return reject("header-unknown-control",accepted.size,total);
        accepted.add(b);categories.add(k);
      }
      if(categories.size<2||![...categories].some(k=>["sidebar","new","model"].includes(k)))return reject("header-menu-only",accepted.size,total);
      const all=[n,...n.querySelectorAll("*")];
      if(all.length>1024||(n.textContent||"").length>2048||/MODEL_NEXT\s*:/i.test(n.textContent||""))return reject("header-budget-or-directive",accepted.size,total);
      const svgNS="http://www.w3.org/2000/svg";
      const htmlTags=new Set(["header","div","span","button","p","small","strong","b","i","em","br"]);
      const svgTags=new Set(["svg","g","path","rect","circle","ellipse","line","polyline","polygon","defs","symbol","use","clipPath","mask","linearGradient","radialGradient","stop","title","desc"]);
      for(const el of all){
        const role=el.getAttribute("role");
        if(el.shadowRoot||((el.hasAttribute("hidden")||el.hasAttribute("inert"))&&![...dormant].some(b=>b===el||b.contains(el)))||el.getAttribute("focusable")==="true"||el.getAttributeNames().some(a=>/^on/i.test(a)))return reject("header-active",accepted.size,total);
        if(!accepted.has(el)&&(el.hasAttribute("tabindex")||role&&!["banner","none","presentation","img"].includes(role)))return reject("header-extra-control",accepted.size,total);
        if(el.namespaceURI===svgNS?!svgTags.has(el.localName):!htmlTags.has(el.localName))return reject("header-element",accepted.size,total);
        for(const child of el.childNodes){
          if(child.nodeType!==Node.TEXT_NODE||!child.textContent.trim())continue;
          // Only previously identified button labels; no arbitrary hidden
          // markup or external conversation text, including SVG captions.
          const b=el.closest(controlSelector);
          if(!b||!accepted.has(b)||el.namespaceURI===svgNS||!visible(el)||!headerKind(child.textContent))return reject("header-raw-text",accepted.size,total);
        }
      }
      return {ok:true,reason:"header-confirmed",known:accepted.size,total};
    }
    function staticVisualPrefix(n,position){
      // A prior visual-only sibling is never a message source. The root
      // must precede and lie above the final independently verified row.
      // Permit ordinary complex SVG sprites, not just simple icon paths.
      // All reasons are fixed enums; never expose text or raw DOM attributes.
      const reject=(reason,nodes=0,roleKind="none",roleNode="none")=>({ok:false,reason,nodes,roleKind,roleNode});
      if(position!=="before")return reject("visual-after");
      if(!aboveLast(n))return reject("visual-overlap");
      if(contains(n,externalInteractive)||contains(n,externalTurn))return reject("visual-control-or-turn");
      if(contains(n,"canvas,iframe,video,audio,object,embed"))return reject("visual-embedded");
      if(!contains(n,"svg,img"))return reject("visual-no-svg-img");
      const all=[n,...n.querySelectorAll("*")],nodes=Math.min(all.length,8193);
      if(all.length>8192)return reject("visual-budget",nodes);
      const htmlTags=new Set(["div","span","section","p","i","b","small","strong","em","figure","picture","source","img","br","header","footer","aside"]);
      const svgTags=new Set([
        "svg","g","path","rect","circle","ellipse","line","polyline","polygon","defs","symbol","use","clipPath","mask",
        "linearGradient","radialGradient","stop","title","desc","pattern","marker","filter","image","view","switch",
        "metadata","style","text","tspan","textPath","feBlend","feColorMatrix","feComponentTransfer","feComposite",
        "feConvolveMatrix","feDiffuseLighting","feDisplacementMap","feDistantLight","feDropShadow","feFlood","feFuncA",
        "feFuncB","feFuncG","feFuncR","feGaussianBlur","feImage","feMerge","feMergeNode","feMorphology","feOffset",
        "fePointLight","feSpecularLighting","feSpotLight","feTile","feTurbulence"
      ]);
      const svgNS="http://www.w3.org/2000/svg",htmlNS="http://www.w3.org/1999/xhtml";
      const nonRenderingSvgText=new Set(["title","desc","metadata","style"]);
      // Neutral grouping/document structure on otherwise static media is safe
      // to ignore. Do not equate live/status/progress roles with graphics.
      const visualRoles=new Set(["none","presentation","img","graphics-document","graphics-object","graphics-symbol","group","generic","figure","region","separator"]);
      const diagnosticRoles=new Set([...visualRoles,"status","alert","progressbar","log","timer","marquee","meter","button","link","list","listitem","heading","dialog","menu","navigation","banner","contentinfo","tooltip","application","document","graphics"]);
      const roleCategory=token=>diagnosticRoles.has(token)?token:"other";
      // A tiny, empty status wrapper before all confirmed response rows
      // is not a completion signal. It is ignorable ONLY if static and
      // unlabeled, and the scoped composer still governs generation.
      const statusNodes=all.filter(el=>(el.getAttribute("role")||"").trim().toLowerCase()==="status");
      const staticStatus=statusNodes.length===1&&statusNodes[0]!==n&&statusNodes[0].namespaceURI===htmlNS&&
        nodes<=16&&n.querySelectorAll("svg").length===1&&!contains(n,"img")&&!(n.textContent||"").trim()&&
        !all.some(el=>el.hasAttribute("aria-label")||el.hasAttribute("aria-labelledby")||el.hasAttribute("aria-describedby")||
          el.hasAttribute("aria-busy")&&el.getAttribute("aria-busy")!=="false"||
          el.hasAttribute("aria-live")&&el.getAttribute("aria-live")!=="off")&&
        typeof n.getAnimations==="function"&&!n.getAnimations({subtree:true}).some(a=>a.playState!=="finished"&&a.playState!=="idle");
      // SVG may contain harmless title/desc, metadata, stylesheet or filters.
      // Text in a visible SVG text node or in ANY HTML wrapper is still
      // refused (including hidden spans). No external directive is accepted,
      // not even in metadata. We never inspect image bytes or use this text.
      const raw=n.textContent||"";
      if(raw.length>131072)return reject("visual-text-budget",nodes);
      if(/MODEL_NEXT\s*:/i.test(raw))return reject("visual-directive",nodes);
      for(const el of all){
        const role=el.getAttribute("role");
        if(el.shadowRoot)return reject("visual-shadow",nodes);
        if(el.getAttribute("focusable")==="true"||el.getAttributeNames().some(a=>/^on/i.test(a)))return reject("visual-handler",nodes);
        const roleTokens=(role||"").trim().toLowerCase().split(/\s+/).filter(Boolean);
        const badRole=roleTokens.find(token=>!visualRoles.has(token)&&!(token==="status"&&staticStatus&&el===statusNodes[0]&&roleTokens.length===1));
        const roleNode=el.namespaceURI===svgNS?"svg":"html";
        if(badRole)return reject("visual-role",nodes,roleCategory(badRole),roleNode);
        // Even a neutral role can carry an active live region or busy signal.
        if(el.hasAttribute("aria-live")&&el.getAttribute("aria-live")!=="off"||
          el.hasAttribute("aria-busy")&&el.getAttribute("aria-busy")!=="false"||
          el.hasAttribute("aria-valuenow")||el.hasAttribute("aria-valuetext"))
          return reject("visual-live",nodes,roleTokens.length?roleCategory(roleTokens[0]):"none",roleNode);
        if(el.namespaceURI===svgNS){
          if(!svgTags.has(el.localName))return reject("visual-svg-element",nodes);
        }else if(el.namespaceURI!==htmlNS||!htmlTags.has(el.localName))return reject("visual-wrapper",nodes);
        for(const child of el.childNodes){
          if(child.nodeType!==Node.TEXT_NODE||!child.textContent.trim())continue;
          if(el.namespaceURI!==svgNS||!nonRenderingSvgText.has(el.localName))return reject("visual-text",nodes);
        }
      }
      return {ok:true,reason:staticStatus?"visual-empty-status":"visual-static",nodes};
    }
    function externalShape(n,position,level,visual,header){
      const t=n.tagName.toLowerCase(),r=n.getAttribute("role");
      // Only fixed names and bounded counts: never return page text,
      // URL, raw attributes, selectors, IDs or DOM coordinates.
      const tag=["div","section","aside","header","footer","nav","main","article","span","p","iframe","button","form"].includes(t)?t:"other";
      const landmark=["banner","contentinfo","navigation","complementary","region","status","alert","dialog","main"].includes(r)?r:"none-or-other";
      return {level,position,tag,landmark,text:contentPresent(n)?1:0,controls:Math.min(99,n.querySelectorAll(controlSelector).length+(n.matches(controlSelector)?1:0)),media:contains(n,externalMedia)?1:0,mediaKinds:mediaKinds(n).join("+")||"none",aboveLast:aboveLast(n)?1:0,visualReason:visual.reason,visualNodes:visual.nodes,visualRole:visual.roleKind||"none",visualRoleNode:visual.roleNode||"none",headerReason:header.reason,headerKnown:header.known,headerTotal:header.total,turn:contains(n,externalTurn)?1:0,interactive:contains(n,externalInteractive)?1:0};
    }
    const rejectedPrefixes=[];
    for(let e=parent,i=0;e!==scope;e=e.parentElement){
      if(++i>36||!e.parentElement||bare(e.parentElement))return fail(stats.external?"assistant-external-content":"assistant-transcript-boundary");
      const siblings=[...e.parentElement.children],index=siblings.indexOf(e);
      for(let j=0;j<siblings.length;j++){
        const n=siblings[j];
        if(n===e||!meaningful(n)||n.matches("textarea,[contenteditable=true],[contenteditable=plaintext-only]")||n.querySelector("textarea,[contenteditable=true],[contenteditable=plaintext-only]"))continue;
        const position=j<index?"before":"after";
        if(staticChrome(n,position)){stats.externalAccepted++;continue;}
        const header=interactiveHeader(n,position);
        if(header.ok){stats.headerAccepted++;continue;}
        const visual=staticVisualPrefix(n,position);
        if(visual.ok){stats.visualPrefixAccepted++;if(visual.reason==="visual-empty-status")stats.statusAccepted++;continue;}
        const shape=externalShape(n,position,i,visual,header);
        if(!stats.external)stats.external=shape;
        stats.externalBlocks.push(shape);
        rejectedPrefixes.push({n,position});
        if(stats.externalBlocks.length>=6)return fail("assistant-external-content");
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
    const readiness=globalThis.PMProModelPicker?.modelReadiness?.(),composerNode=readiness?.composerNode;
    // Independent local ownership: a single exact Edit on each of the two
    // last rows precedes its separate text body and exact Read Aloud toolbar.
    // Historical alignment is not evidence. No external prefix is read.
    const localEdit=(r,p,bar)=>{
      const edits=actions(r,eligible).filter(x=>x.kind==="edit-message"&&x.proof==="label");
      return edits.length===1&&!p.contains(edits[0].b)&&!bar.contains(edits[0].b)&&
        !!(edits[0].b.compareDocumentPosition(p)&Node.DOCUMENT_POSITION_FOLLOWING)&&
        !actions(p,eligible).length;
    };
    const localVoice=voiceOnly&&localEdit(row,part,a)&&localEdit(previous,other,b);
    // Unknown earlier chrome may be isolated, never treated as response.
    // Require a content-free branch, no competing turns, no foreign media,
    // no reply controls, no later sibling. Explicit busy still blocks.
    const isolatedPrefix=({n,position})=>{
      if(position!=="before"||!aboveLast(n)||contains(n,externalTurn)||
        contains(n,"iframe,img,canvas,video,audio,object,embed,form,input,textarea,select,[contenteditable],dialog,[role=dialog],[role=menu]"))return false;
      if(contentPresent(n)||/MODEL_NEXT\s*:/i.test(n.textContent||""))return false;
      const all=[n,...n.querySelectorAll("*")];
      if(all.length>1024||all.some(e=>e.shadowRoot||e.getAttribute("aria-busy")==="true"||
        ["alert","progressbar","log","timer"].includes(e.getAttribute("role"))||
        e.getAttributeNames().some(k=>/^on/i.test(k))))return false;
      if(n.matches("header,[role=banner]")){
        const buttons=[...n.querySelectorAll(controlSelector)];
        if(!buttons.length||buttons.length>6||actions(n,eligible).some(x=>!["share","more"].includes(x.kind)))return false;
        // Hidden/unknown navigation controls are never selected, and text
        // outside the controls is not allowed in this local exception.
        return all.every(e=>[...e.childNodes].every(c=>c.nodeType!==Node.TEXT_NODE||!c.textContent.trim()||!!e.closest(controlSelector)));
      }
      // An empty prior status icon is outside both confirmed rows.
      return !contains(n,externalInteractive)&&!(n.textContent||"").trim()&&
        all.length<=16&&n.querySelectorAll("svg").length===1&&
        all.filter(e=>e.getAttribute("role")==="status").length===1&&
        !contains(n,"foreignObject,animate,animateMotion,animateTransform,script");
    };
    const localized=localVoice&&rejectedPrefixes.every(isolatedPrefix);
    if(stats.external&&!localized)return fail("assistant-external-content");
    if(legacyConfirmed&&!localized)return legacy;
    if(localized&&!duringSelection&&(!readiness?.ready||!["send","voice"].includes(readiness.idleControl)))return fail("assistant-local-composer-not-idle");
    // The last read-aloud anchor must belong to the last confirmed row
    // BEFORE the unique editor, not a panel below it. DOM order remains
    // stable when the chat scrolls or zoom changes; no screen coordinates.
    if(voiceOnly&&(!composerNode?.isConnected||!visible(composerNode)||row.contains(composerNode)||
      composerNode.contains(row)||a.ownerDocument!==composerNode.ownerDocument||
      !(a.compareDocumentPosition(composerNode)&Node.DOCUMENT_POSITION_FOLLOWING)||
      !(row.compareDocumentPosition(composerNode)&Node.DOCUMENT_POSITION_FOLLOWING)))
      return fail("assistant-voice-not-before-composer");
    if(busy(part,eligible)||busy(a,eligible)||readiness?.generating)return fail("assistant-generating");
    const text=part.innerText;
    if(typeof text!=="string"||!text.trim()||text.length>100000)return fail("assistant-empty-body");
    const parsed=PMProRecommendation.parse(text);
    const unsafe=parsed&&[part,...part.querySelectorAll(excluded+",button,[role=button]")].some(e=>
      e.matches(excluded+",button,[role=button]")&&/MODEL_NEXT:/.test(e.textContent||""));
    let hash=2166136261;for(let i=0;i<text.length;i++)hash=Math.imul(hash^text.charCodeAt(i),16777619);
    detected.set(part,"assistant");
    stats.reason="ok";discovery.source="assistant-only";discovery.layout=localized?"assistant-voice-local":"assistant-local-panel";
    return {state:"completed",source:"assistant-only",user:null,container:parent,row,reply:nodeKey(part),node:part,
      completionRoot:a,composerNode:voiceOnly?composerNode:null,localized,parts:[part],stamp:text.length+":"+String(hash>>>0),target:unsafe?null:parsed,signal:"toolbar-"+bars.get(a),reason:unsafe?"directive-in-quote-code-or-control":null};
  }
  // For the sequential cycle, remember the previous reply and compact labelled
  // toolbars even when the complete conversation cannot be reconstructed.
  // Only transient DOM references; no text is saved.
  function continuationBars(){
    const mains=[...document.querySelectorAll(mainSelector)].filter(e=>visible(e)&&!e.parentElement?.closest(mainSelector));
    if(mains.length!==1)return null;
    const main=mains[0],items=actions(main,visible,true);
    if(items.length>1200)return null;
    const bars=new Set();
    for(const x of items.filter(x=>x.shown&&x.proof==="label"&&x.kind==="voice")){
      let best=null;
      for(let p=x.b.parentElement,i=0;p&&p!==main&&i<8;p=p.parentElement,i++){
        if(p.querySelectorAll(controlSelector).length>12||contentPresent(p))break;
        const a=actions(p,visible),n=k=>a.filter(v=>v.kind===k&&v.proof==="label").length;
        if(a.some(v=>["edit","edit-message","stop"].includes(v.kind))||n("voice")!==1)break;
        if(n("copy")===1&&(n("rate")===1||n("up")===1||n("down")===1||n("share")===1))best=p;
      }
      if(best)bars.add(best);
    }
    const ordered=[...bars].sort((a,b)=>a.compareDocumentPosition(b)&Node.DOCUMENT_POSITION_FOLLOWING?-1:1);
    if(!ordered.length||ordered.length>120||ordered.some((a,i)=>ordered.some((b,j)=>i!==j&&a.contains(b))))return null;
    return {main,bar:ordered.at(-1),edits:items.filter(x=>x.proof==="label"&&x.kind==="edit-message").map(x=>x.b)};
  }
  const follows=(a,b)=>!!(a&&b&&a!==b&&a.isConnected&&b.isConnected&&!a.contains(b)&&!b.contains(a)&&(a.compareDocumentPosition(b)&Node.DOCUMENT_POSITION_FOLLOWING));
  function continuationBase(){return {href:location.href,snapshot:latestSnapshot(),marks:continuationBars()};}
  function continuationFrame(base,marks=continuationBars()){
    if(!base||base.href!==location.href||!active())return null;
    const prev=base?.marks;
    if(!prev||!marks||prev.main!==marks.main||!follows(prev.bar,marks.bar))return null;
    const editor=globalThis.PMProModelPicker?.modelReadiness?.().composerNode;
    const edit=marks.edits.at(-1);
    if(!follows(marks.bar,editor)||!follows(prev.bar,edit)||!follows(edit,marks.bar)||marks.edits.filter(e=>follows(prev.bar,e)&&follows(e,marks.bar)).length!==1)return null;
    // New reply toolbar and last user Edit must belong to distinct branches.
    let common=edit.parentElement;
    while(common&&!common.contains(marks.bar))common=common.parentElement;
    if(!common||!marks.main.contains(common))return null;
    let row=marks.bar;
    while(row.parentElement!==common){row=row.parentElement;if(!row)return null;}
    if(row.contains(edit)||row.contains(prev.bar)||blocked(row,outside)||semanticRole(row)==="user"||[...row.querySelectorAll(roles)].some(e=>semanticRole(e)==="user")||row.querySelector("[contenteditable],textarea,form,iframe,dialog")||
      actions(row,visible,true).some(a=>["edit","edit-message","stop"].includes(a.kind)))return null;
    return {row,edit,bar:marks.bar,editor};
  }
  // Nominate a single, fully visible last line from a newly appended local
  // assistant row. The OCR path does not choose a region by matching words.
  // No screenshot for an already confirmed DOM answer, ambiguous transcript,
  // user content, code/quotes, multiple directives or covered/offscreen lines.
  function visualTail(base,forCapture=true){
    if(!base||base.href!==location.href||!active())return null;
    const s=latestSnapshot(!forCapture);
    if(s.state==="completed"||!["assistant-local-body-unconfirmed","assistant-unconfirmed-tail","assistant-external-content","assistant-empty-body","turn-role-not-recognized"].includes(s.reason))return null;
    const frame=continuationFrame(base);
    if(!frame)return null;
    const {row,bar,edit,editor}=frame,walker=document.createTreeWalker(row,NodeFilter.SHOW_TEXT);
    // Reject a meaningful unknown tail before the verified composer. A
    // later user request without an Edit control is not safe to read past.
    const main=bar.closest(mainSelector),tailWalker=document.createTreeWalker(main,NodeFilter.SHOW_TEXT);
    let t,tailCount=0;
    while((t=tailWalker.nextNode())){
      if(++tailCount>5000)return null;
      if(t.nodeValue.trim()&&follows(bar,t)&&follows(t,editor)&&visible(t.parentElement)&&!t.parentElement.closest(controlSelector+",script,style,[hidden],[aria-hidden=true],.sr-only,.visually-hidden"))return null;
    }
    if([...main.querySelectorAll("img,svg,video,canvas,iframe,audio,object,embed")].some(e=>visible(e)&&follows(bar,e)&&follows(e,editor)&&!e.closest(controlSelector)))return null;
    let last=null,n,visited=0;
    while((n=walker.nextNode())){
      if(++visited>1200)return null;
      const p=n.parentElement;
      if(!n.nodeValue.trim()||!p||!visible(p)||p.closest(controlSelector+",script,style,[hidden],[aria-hidden=true],.sr-only,.visually-hidden"))continue;
      if(bar.contains(p))continue;
      if(!follows(n,bar))return null;
      last=n;
    }
    if(!last||last.parentElement.closest(excluded+",[role=link],li,table,svg,button,[role=button]"))return null;
    const block=last.parentElement.closest("p,div");
    if(!block||block===row||!row.contains(block)||block.contains(bar)||block.querySelector(excluded+",button,[role=button],img,svg,video,iframe,[role=link]"))return null;
    if([...row.querySelectorAll("img,svg,video,canvas,iframe,audio,object,embed")].some(e=>visible(e)&&!bar.contains(e)&&follows(block,e)&&follows(e,bar)))return null;
    const text=block.innerText;
    if(!text.trim()||text.length>160||(row.innerText.match(/MODEL_NEXT:/g)||[]).length>1)return null;
    let hash=2166136261;for(let i=0;i<text.length;i++)hash=Math.imul(hash^text.charCodeAt(i),16777619);
    const result={row,bar,edit,editor,block,stamp:text.length+":"+(hash>>>0)};
    if(!forCapture)return result;
    if(window.visualViewport&&(Math.abs(visualViewport.scale-1)>0.01||visualViewport.offsetLeft||visualViewport.offsetTop))return null;
    const range=document.createRange();range.selectNodeContents(block);
    const rects=[...range.getClientRects()].filter(r=>r.width>0&&r.height>0);
    if(!rects.length||rects.length>30)return null;
    const x=Math.floor(Math.min(...rects.map(r=>r.left)))-2,y=Math.floor(Math.min(...rects.map(r=>r.top)))-2;
    const right=Math.ceil(Math.max(...rects.map(r=>r.right)))+2,bottom=Math.ceil(Math.max(...rects.map(r=>r.bottom)))+2;
    const w=right-x,h=bottom-y,br=bar.getBoundingClientRect();
    // All fragments must occupy one line, not a wrapped paragraph or a
    // selected substring. A compact gap to the confirmed toolbar is required.
    if(Math.max(...rects.map(r=>r.top))>=Math.min(...rects.map(r=>r.bottom))||w<40||w>650||h<8||h>64||x<0||y<0||right>innerWidth||bottom>innerHeight||br.top<bottom-2||br.top-bottom>100)return null;
    for(const xx of [x+3,(x+right)/2,right-3])for(const yy of [y+3,(y+bottom)/2,bottom-3]){
      const hit=document.elementFromPoint(xx,yy);
      if(!hit||!(hit===block||block.contains(hit)))return null;
    }
    return {...result,rect:{x,y,w,h},viewport:{w:innerWidth,h:innerHeight}};
  }
  function sameVisual(a,b,geometry=false){
    return !!(a&&b&&["row","bar","edit","editor","block","stamp"].every(k=>a[k]===b[k])&&(!geometry||a.rect&&b.rect&&a.viewport&&b.viewport&&Object.keys(a.rect).every(k=>a.rect[k]===b.rect[k])&&a.viewport.w===b.viewport.w&&a.viewport.h===b.viewport.h));
  }
  function continuationSnapshot(base,during=false){
    if(!base||base.href!==location.href||!active())return null;
    const s=latestSnapshot(during),old=base.snapshot,marks=continuationBars();
    // Normal DOM route: the prior confirmed message must still precede a
    // different newly completed message; never reuse a changed old node.
    if(s.state==="completed"&&old?.state==="completed"&&old.node&&s.node&&
      follows(old.node,s.node)&&old.container===s.container&&
      (!old.user||s.user&&s.user!==old.user))return {...s,continuationSource:"dom"};
    const frame=continuationFrame(base,marks);
    if(!frame)return null;
    const {row,edit}=frame;
    if(s.state==="completed"&&row.contains(s.node))return {...s,continuationSource:"dom"};
    // Independent final-line route. No arbitrary search across history. Only
    // a new, labelled completed toolbar with a local, standalone text block.
    if(!["assistant-local-body-unconfirmed","assistant-unconfirmed-tail","assistant-external-content","assistant-empty-body","turn-role-not-recognized"].includes(s.reason))return null;
    const walker=document.createTreeWalker(row,NodeFilter.SHOW_TEXT);
    let n,last=null,occurrences=0,visited=0;
    while((n=walker.nextNode())){
      if(++visited>1200)return null;
      const p=n.parentElement;
      if(!n.nodeValue.trim()||!p||!visible(p)||p.closest(controlSelector+",script,style,[hidden],[aria-hidden=true],.sr-only,.visually-hidden"))continue;
      if(marks.bar.contains(p))continue;
      if(!follows(n,marks.bar))return null;
      occurrences+=(n.nodeValue.match(/MODEL_NEXT:/g)||[]).length;
      last=n;
    }
    if(!last||occurrences!==1||last.parentElement.closest(excluded+",[role=link],li,table,svg,button,[role=button]"))return null;
    const block=last.parentElement.closest("p,div");
    if(!block||block===row||!row.contains(block)||block.contains(marks.bar)||block.querySelector(excluded+",button,[role=button],img,svg,video,iframe"))return null;
    const text=block.innerText.trim(),target=PMProRecommendation.parse(text);
    if(!/^MODEL_NEXT: (INSTANT|MEDIUM|HIGH|STOP)$/.test(text)||!target)return null;
    return {state:"completed",continuationSource:"local-tail",target,reason:null,row,node:block,bar:marks.bar,edit,stamp:text};
  }
  function sameContinuation(a,b){
    if(!a||!b||a.continuationSource!==b.continuationSource)return false;
    return a.continuationSource==="dom"?same(a,b):a.row===b.row&&a.node===b.node&&a.bar===b.bar&&a.edit===b.edit&&a.target===b.target&&a.stamp===b.stamp;
  }
  const same=(a,b)=>a.state==="completed"&&b.state==="completed"&&a.reply===b.reply&&(a.reply!==null||a.node===b.node)&&a.user===b.user&&a.stamp===b.stamp&&a.target===b.target&&(!["structure","assistant-only"].includes(a.source)||b.source===a.source&&a.row===b.row&&a.node===b.node&&a.container===b.container&&a.userNode===b.userNode&&a.completionRoot===b.completionRoot&&a.composerNode===b.composerNode&&a.localized===b.localized&&a.parts.length===b.parts.length&&a.parts.every((p,i)=>p===b.parts[i]));
  const sleep=ms=>new Promise(r=>setTimeout(r,ms));
  async function read(assistantMode=false){
    const capture=assistantMode?latestSnapshot:snapshot,href=location.href,a=capture();
    if(a.state!=="completed")return a;
    await sleep(1100);
    const b=capture();
    return location.href===href&&same(a,b)?b:{state:"unconfirmed"};
  }
  function watch(onStatus,onChoice,isPaused=()=>false,assistantMode=false,modelDelay=()=>0){
    const capture=assistantMode?latestSnapshot:snapshot,href=location.href,baseline=capture();
    let lastUser=baseline.user,lastReply=baseline.reply,lastUserNode=baseline.userNode,lastContainer=baseline.container,baselineKnown=!!baseline.user,stable=null,stableAt=0,running=false,stopped=false,status="",pendingNodeUser=null,waitingSince=0,waitingUser=null,generationGap=null;
    let assistantBase=baseline.source==="assistant-only"&&baseline.state==="completed"?baseline:null,assistantGap=null,assistantStable=null,assistantStableAt=0;
    const announce=s=>{if(s!==status){status=s;onStatus(s);}};
    // The preference adds to (never replaces) the existing stability gate.
    // Read it on each sample so live edits do not restart/replay the watcher.
    const stableEnough=(s,at)=>{
      const extra=PMProRecommendation.supported(s.target)?PMProTiming.ms("model",modelDelay()):0;
      const elapsed=performance.now()-at;
      const settle=s.localized?2000:1100;
      if(elapsed<settle)return false;
      if(elapsed<settle+extra){announce("Автовыбор: подтверждённый ответ; пауза "+Math.ceil((settle+extra-elapsed)/1000)+" сек.");return false;}
      return true;
    };
    const stop=()=>{if(stopped)return;stopped=true;clearInterval(timer);window.removeEventListener("pagehide",stop);document.removeEventListener("visibilitychange",hidden);};
    const hidden=()=>{if(document.visibilityState!=="visible"){stop();announce("Автовыбор остановлен: вкладка скрыта.");}};
    async function step(){
      if(stopped||running)return;
      if(location.href!==href||!active()){stop();announce("Автовыбор остановлен: чат не активен.");return;}
      if(isPaused()){stable=null;generationGap=null;assistantGap=null;assistantStable=null;return;}
      const s=capture(),readiness=globalThis.PMProModelPicker?.modelReadiness?.();
      if(assistantMode&&(s.source==="assistant-only"||(!s.user&&assistantBase)||(readiness?.generating&&assistantBase))){
        // Only a positively observed generation in the verified composer
        // followed by a distinct appended assistant row authorizes auto.
        // Cold start, DOM replacement or a stale reply simply establishes a baseline.
        if(readiness?.generating&&assistantBase?.row?.isConnected&&assistantBase.container?.contains(assistantBase.row)){
          if(!assistantGap)assistantGap={base:assistantBase,at:performance.now(),composerNode:readiness.composerNode};
          assistantStable=null;announce("Автовыбор: жду завершения нового ответа.");return;
        }
        if(s.state!=="completed"||s.source!=="assistant-only"){assistantStable=null;return;}
        const connected=assistantBase?.row?.isConnected&&assistantBase.container===s.container&&s.container.contains(assistantBase.row);
        if(!connected){assistantBase=s;assistantGap=null;assistantStable=null;announce("Автовыбор: ответ распознан; жду новую генерацию.");return;}
        if(s.reply===assistantBase.reply){assistantStable=null;return;}
        if(!assistantGap||assistantGap.base!==assistantBase||performance.now()-assistantGap.at>120000||
          !(assistantBase.row.compareDocumentPosition(s.row)&Node.DOCUMENT_POSITION_FOLLOWING)){
          assistantBase=s;assistantGap=null;assistantStable=null;announce("Автовыбор: новый ответ без наблюдаемой генерации; ожидаю следующий.");return;
        }
        if(!readiness?.ready){assistantStable=null;return;}
        if(s.signal==="toolbar-voice"&&(!assistantGap.composerNode||assistantGap.composerNode!==readiness.composerNode||!["send","voice"].includes(readiness.idleControl))){assistantStable=null;announce("Автовыбор: жду стрелку отправки или голосовую кнопку в том же редакторе.");return;}
        if(!assistantStable||!same(assistantStable,s)){assistantStable=s;assistantStableAt=performance.now();return;}
        if(!stableEnough(s,assistantStableAt))return;
        assistantBase=s;assistantGap=null;assistantStable=null;
        await applyChoice(s);return;
      }
      assistantBase=null;assistantGap=null;assistantStable=null;
      // Generation may temporarily remove every user anchor. Record only a
      // positive Stop control in the verified composer, never a missing DOM.
      if(readiness?.generating&&baselineKnown&&lastReply&&lastUserNode?.isConnected&&lastContainer?.contains(lastUserNode)){
        generationGap={user:lastUser,reply:lastReply,container:lastContainer,at:performance.now()};
      }
      // A new user turn AND a new stable assistant identity are required.
      if(!s.user){stable=null;announce(readiness?.generating?"Автовыбор: генерация подтверждена; жду возвращения сообщений.":"Автовыбор: сообщения не распознаны. Настройки → Привязать сообщения.");return;}
      if(!baselineKnown){baselineKnown=true;lastUser=s.user;lastReply=s.reply;lastUserNode=s.userNode;lastContainer=s.container;stable=null;pendingNodeUser=null;announce("Автовыбор: исходный запрос распознан; ожидаю следующий запрос.");return;}
      if(s.user===lastUser){stable=null;pendingNodeUser=null;waitingSince=0;waitingUser=null;if(!readiness?.generating)generationGap=null;return;}
      if(waitingUser!==s.user){waitingUser=s.user;waitingSince=performance.now();}
      if(s.state!=="completed"&&performance.now()-waitingSince>120000){
        stable=null;announce("Автовыбор: ответ не подтверждён более 2 минут. Проверьте чат; повторной отправки нет.");return;
      }
      // Without stable IDs, structural inference needs causal continuity:
      // a new user wrapper must be appended after the previously seen user
      // in the same transcript. A virtualized/rerendered transcript is rebased.
      if(s.source==="structure"&&(!lastUserNode?.isConnected||!s.userNode?.isConnected||
         !lastContainer||lastContainer!==s.container||!lastContainer.contains(lastUserNode)||!lastContainer.contains(s.userNode)||
         !(lastUserNode.compareDocumentPosition(s.userNode)&Node.DOCUMENT_POSITION_FOLLOWING))){
        stable=null;pendingNodeUser=null;generationGap=null;
        if(s.state==="completed"){lastUser=s.user;lastReply=s.reply;lastUserNode=s.userNode;lastContainer=s.container;announce("Автовыбор: структура обновилась; ожидаю новый запрос.");}
        return;
      }
      // DOM node identity can change on rerender. Before any ID-less
      // automatic action, observe a distinct user-only turn first.
      if((s.state==="waiting"&&!s.reply)||(s.source==="structure"&&s.state==="generating")){pendingNodeUser=s.user;stable=null;announce("Автовыбор: новый запрос замечен, ожидаю ответ.");return;}
      if(s.source==="structure"&&s.state==="completed"&&s.reply&&s.reply!==lastReply&&generationGap&&
         generationGap.user===lastUser&&generationGap.reply===lastReply&&generationGap.container===s.container&&
         performance.now()-generationGap.at<120000)pendingNodeUser=s.user;
      if((s.user.startsWith("node:")||s.reply?.startsWith("node:"))&&pendingNodeUser!==s.user){stable=null;announce("Автовыбор: ожидаю новый запрос перед ответом без ID.");return;}
      if(!s.reply||s.reply===lastReply){stable=null;announce("Автовыбор: ожидаю новый ответ и его ID.");return;}
      if(s.state!=="completed"){stable=null;announce(s.state==="generating"?"Автовыбор: ответ генерируется.":"Автовыбор: ожидаю подтверждение завершения.");return;}
      // Do not consume the directive before the verified composer is idle.
      // A refused/uncertain click is still never retried.
      if(readiness&&!readiness.ready){stable=null;announce("Автовыбор: ожидаю готовность редактора.");return;}
      if(!stable||!same(stable,s)){stable=s;stableAt=performance.now();return;}
      if(!stableEnough(s,stableAt))return;
      lastUser=s.user;lastReply=s.reply;lastUserNode=s.userNode;lastContainer=s.container;stable=null;pendingNodeUser=null;generationGap=null;
      await applyChoice(s);
    }
    async function applyChoice(s){
      if(!s.target){announce(s.reason?"Команда в цитате, коде или элементе управления. Выбор отменён.":"Ответ завершён. MODEL_NEXT не найден; модель не изменена.");return;}
      if(s.target==="STOP"){stop();announce("MODEL_NEXT: STOP. Автовыбор остановлен.");return;}
      if(!PMProRecommendation.supported(s.target)){stop();announce("Режим "+s.target+" не поддерживается. Автовыбор остановлен.");return;}
      running=true;
      try{
        const guard=()=>!stopped&&location.href===href&&active()&&same(s,capture(true));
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
    function acknowledge(s){if(!stopped&&location.href===href&&s.state==="completed"&&s.source==="assistant-only"){assistantBase=s;assistantGap=null;assistantStable=null;return;}if(!stopped&&location.href===href&&s.state==="completed"&&s.user&&s.reply){baselineKnown=true;lastUser=s.user;lastReply=s.reply;lastUserNode=s.userNode;lastContainer=s.container;stable=null;pendingNodeUser=null;generationGap=null;}}
    return {stop,active:()=>!stopped,acknowledge};
  }
  // Learn two distinct sibling wrappers from trusted user clicks. Never click
  // the site, store transcript text, or infer authors from text/alignment.
  function beginCalibration(report){
    if(teaching||!active()||turns().length&&discovery.source!=="manual")return false;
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
  function unknownLabelHints(scopes){
    const families={
      rating:/feedback|thumb|(?:^|\s)rate(?:\s|$)|vote|helpful|оцен|лайк|нрав|полез/,
      voice:/read|aloud|listen|speech|voice|вслух|прочит|озвуч|прослуш|воспроиз/,
      share:/share|подел/,
      retry:/retry|regenerat|(?:^|\s)again(?:\s|$)|повтор|заново/,
      edit:/edit|редакт|измен/,
      copy:/copy|копир/
    };
    const counts=Object.fromEntries(Object.keys(families).map(k=>[k,0]));let unknown=0;
    for(const root of scopes)for(const b of root.querySelectorAll(controlSelector)){
      if(!visible(b)||blocked(b,actionOutside+","+excluded)||actionInfo(b))continue;
      const label=clean(b.getAttribute("aria-label")||b.getAttribute("title"));if(!label)continue;
      unknown++;
      for(const [k,re] of Object.entries(families))if(re.test(label))counts[k]++;
    }
    return "неизвестные метки="+unknown+"; "+Object.entries(counts).map(([k,n])=>k+"="+n).join(", ");
  }
  function anchorShapes(scopes){
    // Provide bounded anonymous DOM outlines for the latest copy/edit controls:
    // child and button counts + known action kinds, never HTML/text/attrs/IDs.
    const summaries=new Set();
    for(const root of scopes){
      const anchors=actions(root,visible,true).filter(x=>["copy","edit","edit-message"].includes(x.kind)).slice(-8);
      for(const x of anchors){
        const chain=[];
        for(let e=x.b.parentElement,i=0;e&&e!==root&&i<9;e=e.parentElement,i++){
          const known=actions(e,visible,true).map(a=>a.kind);
          const n=e.querySelectorAll(controlSelector).length;
          const tag=e.tagName.toLowerCase();chain.push((["div","section","article","span","main","header","footer","ul","li","p"].includes(tag)?tag:"other")+":"+Math.min(e.children.length,99)+"/"+Math.min(n,99)+"/"+[...new Set(known)].join("+"));
        }
        summaries.add(x.kind+"="+chain.join(">"));
      }
    }
    return [...summaries].slice(0,6).join("; ")||"нет";
  }
  function diagnose(assistantMode=false){
    const count=selector=>document.querySelectorAll(selector).length,list=turns(),s=assistantMode?latestSnapshot():snapshot();
    const info={...discovery};
    const mains=[...document.querySelectorAll(mainSelector)].filter(visible),scope=mains.length===1?mains[0]:null;
    const scopes=scope?openScopes(scope,visible):[];
    const controls=scopes.flatMap(r=>actions(r,visible,true));
    const countAction=k=>controls.filter(x=>x.kind===k).length;
    const identity=k=>!k?"нет":k.startsWith("node:")?"DOM-узел (временный)":"атрибут";
    return "Ответ: "+s.state+"; запрос="+identity(s.user)+"; ответ="+identity(s.reply)+"; завершение="+(s.signal||s.reason||"нет")+"; причина="+(s.reason||"—")+"; MODEL_NEXT="+(s.target||"нет")+
      "\nСтруктура: main="+count(mainSelector)+"; article="+count("article")+"; turn="+count("[data-turn-id],[data-testid^='conversation-turn-']")+"; role="+count("[data-message-author-role]")+"; alt="+count(altRoles)+"; сообщения="+list.length+" (user="+list.filter(e=>role(e)==="user").length+", assistant="+list.filter(e=>role(e)==="assistant").length+"); markdown="+count(".markdown")+"; copy="+count("[data-testid='copy-turn-action-button']")+"; stop="+count("[data-testid='stop-button']")+
      "\nРаспознавание: источник="+info.source+"; причина="+info.reason+"; схема="+(info.layout||"нет")+"; кандидаты переписки="+info.candidates+"; проверено контейнеров="+info.examined+"; открытые shadow="+info.shadows+"; iframe="+count("iframe")+"; data-testid="+count("[data-testid]")+"; data-role="+count("[data-role]")+"; aria-label="+count("[aria-label]")+
      "\nДействия в main: copy="+countAction("copy")+"; edit="+(countAction("edit")+countAction("edit-message"))+"; up="+countAction("up")+"; down="+countAction("down")+"; voice="+countAction("voice")+"; share="+countAction("share")+"; regenerate="+countAction("regenerate")+"; more="+countAction("more")+"; rate="+countAction("rate")+"; stop="+countAction("stop")+"; icon-only="+controls.filter(x=>x.proof==="icon").length+"; скрытые hover="+controls.filter(x=>!x.shown).length+"; кнопки="+scopes.reduce((n,r)=>n+r.querySelectorAll(controlSelector).length,0)+
      "; с aria-label="+scopes.reduce((n,r)=>n+r.querySelectorAll("button[aria-label],[role=button][aria-label]").length,0)+
      "; с title="+scopes.reduce((n,r)=>n+r.querySelectorAll("button[title],[role=button][title]").length,0)+
      "; с SVG="+scopes.reduce((n,r)=>n+[...r.querySelectorAll(controlSelector)].filter(b=>b.querySelector("svg")).length,0)+
      "\nЯкорный поиск: "+(info.anchor?"user="+info.anchor.user+"; assistant="+info.anchor.assistant+"; порядок="+(info.anchor.sequence||"нет")+"; строки="+info.anchor.rows+"; части="+info.anchor.parts+"; причина="+info.anchor.reason+"; ветви="+(info.anchor.outline||"нет")+"; внешние пары="+info.anchor.liftedPairs+"; внешние части="+info.anchor.liftedParts+"; положение="+info.anchor.geometry+"; внешние ветви="+(info.anchor.outer||"нет")+"; внутренние пары="+info.anchor.innerPairs+"; внутренние части="+info.anchor.innerParts+"; восстановленные якоря="+(info.anchor.reused||0)+"; пересечение: пробелы="+info.anchor.overlapWhitespace+", текст="+info.anchor.overlapText+", не подтверждено="+info.anchor.overlapUnconfirmed+"; старые A без чтения="+info.anchor.latestPrefix+"; отдельные U="+info.anchor.isolatedUsers+"; визуально справа="+info.anchor.rightUsers+"; цветное облако="+info.anchor.bubbleUsers:"не требовался")+
      "\nПанели ассистента: "+(info.direct?"количество="+info.direct.bars+"; причина="+info.direct.reason+"; служебных="+info.direct.externalAccepted+"; визуальных до ответа="+info.direct.visualPrefixAccepted+"; шапок="+info.direct.headerAccepted+"; пустых статусов="+info.direct.statusAccepted+"; якорь="+(info.direct.voiceOnly?"voice":"legacy"):"не требовалось")+
      (info.direct?.external?"\nвнешний блок: уровень="+info.direct.external.level+"; позиция="+info.direct.external.position+"; тип="+info.direct.external.tag+"; роль="+info.direct.external.landmark+"; текст="+info.direct.external.text+"; кнопки="+info.direct.external.controls+"; медиа="+info.direct.external.media+"; медиа-типы="+info.direct.external.mediaKinds+"; выше последнего="+info.direct.external.aboveLast+"; визуальный-отказ="+info.direct.external.visualReason+"; узлов="+info.direct.external.visualNodes+"; визуальная-роль="+info.direct.external.visualRole+"; узел-роли="+info.direct.external.visualRoleNode+"; шапка-отказ="+info.direct.external.headerReason+"; известных-кнопок="+info.direct.external.headerKnown+"/"+info.direct.external.headerTotal+"; сообщения="+info.direct.external.turn+"; интерактив="+info.direct.external.interactive:"")+
      (info.direct?.externalBlocks?.length>1?"\nДополнительные внешние блоки: "+info.direct.externalBlocks.slice(1).map(x=>x.level+"/"+x.position+"/"+x.tag+"/"+x.visualReason+"/"+x.visualRole+"/"+x.visualRoleNode+"/"+x.headerReason+"/"+x.headerKnown+"/"+x.headerTotal).join(" | "):"")+
      "\nНеизвестные действия: "+unknownLabelHints(scopes)+"\nАнонимная структура якорей (тег:дети/кнопки/типы): "+anchorShapes(scopes);
  }
  globalThis.PMProResponseWatcher=Object.freeze({snapshot,latestSnapshot,read,watch,diagnose,same,beginCalibration,continuationBase,continuationSnapshot,sameContinuation,visualTail,sameVisual});
})();
