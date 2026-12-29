/* Native WebView MODEL_NEXT: deterministic, single-use local decisions.
 * No prompts, message contents, IDs or hashes leave the lexical module.
 * Auto-apply gate is separate from the user's persisted preference. */
(() => {
  "use strict";
  const supported=t=>["INSTANT","MEDIUM","HIGH"].includes(t);
  const assistantOnly=s=>s?.source==="assistant-only";
  const completed=s=>s?.state==="completed"&&!!s.reply&&!!s.signal&&
    (assistantOnly(s)?!s.user&&!!s.row&&!!s.container:!!s.user&&s.user!==s.reply);
  const capture=(watcher,duringSelection=false)=>(watcher.latestSnapshot||watcher.snapshot)(duringSelection);
  const reason=s=>{
    if(s?.state==="inactive")return "next-inactive";
    if(s?.state==="generating"||s?.reason==="assistant-generating")return "next-generating";
    if(s?.state==="unconfirmed"||assistantOnly(s))return "next-unconfirmed";
    if(!s?.user)return "next-no-transcript";
    if(!s.reply)return "next-await-reply";
    return "next-unconfirmed";
  };
  const targetStatus=s=>!s.target?s.reason==="directive-in-quote-code-or-control"?"next-unsafe":"next-none":
    s.target==="STOP"?"next-stop":supported(s.target)?"next-"+s.target.toLowerCase():"next-unsupported";
  function createTracker({same,now=()=>performance.now(),continuity=(a,b)=>a.userNode?.isConnected&&b.userNode?.isConnected&&
    !!a.container&&a.container===b.container&&a.container.contains(a.userNode)&&a.container.contains(b.userNode)&&
    !!(a.userNode.compareDocumentPosition(b.userNode)&Node.DOCUMENT_POSITION_FOLLOWING),
    assistantContinuity=(a,b)=>a.row?.isConnected&&b.row?.isConnected&&a.container===b.container&&a.container?.isConnected&&
      a.container.contains(a.row)&&a.container.contains(b.row)&&!!(a.row.compareDocumentPosition(b.row)&Node.DOCUMENT_POSITION_FOLLOWING)}){
    let baseline=null,witness=null,stable=null,stableAt=0,stopped=false,consumed=null;
    let assistantBase=null,assistantGap=null,assistantStable=null,assistantStableAt=0;
    function observeAssistant(s,ready,generating){
      // A witnessed, verified composer Stop is the only causal evidence in
      // assistant-only mode. Missing anchors or a newly mounted DOM are not evidence.
      if(generating){
        if(assistantBase?.row?.isConnected&&assistantBase.container?.contains(assistantBase.row)&&!assistantGap)
          assistantGap={base:assistantBase,at:now()};
        assistantStable=null;
        return {status:"next-generating"};
      }
      if(!completed(s)||!assistantOnly(s)){assistantStable=null;return {status:reason(s)};}
      if(!assistantBase||!assistantBase.row?.isConnected||assistantBase.container!==s.container||
        !s.container?.isConnected||!s.container.contains(assistantBase.row)){
        assistantBase=s;assistantGap=null;assistantStable=null;return {status:"next-baseline"};
      }
      if(s.reply===assistantBase.reply||s.row===assistantBase.row){
        // Stop disappeared but the old (or edited) row is still the latest.
        // An idle composer proves that the previous generation ended without
        // a distinct appended reply; its witness must not authorize later DOM.
        if(ready){
          if(!same(assistantBase,s)&&consumed?.reply===assistantBase.reply)consumed=null;
          assistantBase=s;assistantGap=null;
        }
        assistantStable=null;return {status:consumed?.reply===s.reply?consumed.status:"next-baseline"};
      }
      if(!assistantGap||assistantGap.base!==assistantBase||now()-assistantGap.at>=120000||!assistantContinuity(assistantBase,s)){
        assistantBase=s;assistantGap=null;assistantStable=null;return {status:"next-no-new-request"};
      }
      if(!ready){assistantStable=null;return {status:"next-composer-busy"};}
      if(!assistantStable||!same(assistantStable,s)){assistantStable=s;assistantStableAt=now();return {status:"next-stabilizing"};}
      if(now()-assistantStableAt<1100)return {status:"next-stabilizing"};
      const status=targetStatus(s);assistantBase=s;assistantGap=null;assistantStable=null;consumed={reply:s.reply,status};
      if(s.target==="STOP")stopped=true;
      return {status,target:supported(s.target)?s.target:null,proof:s};
    }
    return Object.freeze({observe(s,ready=true,generating=false){
      if(stopped)return {status:"next-stop"};
      if(assistantOnly(s)||(!s?.user&&assistantBase)){
        // Switching discovery modes clears paired-transcript pending proof.
        baseline=null;witness=null;stable=null;
        return observeAssistant(s,ready,generating);
      }
      assistantBase=null;assistantGap=null;assistantStable=null;
      if(!s?.user){stable=null;return {status:reason(s)};}
      // Establish a baseline; old messages are never auto-applied, even on reload.
      if(!baseline){baseline=s;return {status:"next-baseline"};}
      if(s.user===baseline.user){
        stable=null;
        if(completed(s)){baseline=s;witness=null;}
        return {status:consumed&&consumed.user===s.user?consumed.status:"next-baseline"};
      }
      if(s.source==="structure"&&!continuity(baseline,s)){
        stable=null;witness=null;
        if(completed(s))baseline=s;
        return {status:"next-rebased"};
      }
      if((s.state==="waiting"&&!s.reply)||s.state==="generating"){witness=s.user;stable=null;return {status:reason(s)};}
      if(!completed(s)||s.reply===baseline.reply||!ready){stable=null;return {status:!ready?"next-composer-busy":reason(s)};}
      if((s.user.startsWith("node:")||s.reply.startsWith("node:"))&&witness!==s.user){
        stable=null;return {status:"next-no-new-request"};
      }
      if(!stable||!same(stable,s)){stable=s;stableAt=now();return {status:"next-stabilizing"};}
      if(now()-stableAt<1100)return {status:"next-stabilizing"};
      const status=targetStatus(s);baseline=s;witness=null;stable=null;consumed={user:s.user,status};
      if(s.target==="STOP")stopped=true;
      return {status,target:supported(s.target)?s.target:null,proof:s};
    }});
  }
  async function manual(watcher,picker,approved,apply){
    if(!approved())return "next-inactive";
    const href=location.href;
    if(picker.modelReadiness().generating)return "next-generating";
    const s=await watcher.read();
    if(!approved()||location.href!==href)return "next-inactive";
    if(picker.modelReadiness().generating)return "next-generating";
    if(!completed(s))return reason(s);
    const status=targetStatus(s);
    if(!apply||!supported(s.target))return status;
    const guard=()=>approved()&&location.href===href&&watcher.same(s,capture(watcher,true));
    if(!guard())return "next-unconfirmed";
    return picker.choose(s.target.toLowerCase(),guard);
  }
  function createSession(watcher,picker,approved,allowAutoApply=false,now=()=>performance.now()){
    const newTracker=()=>createTracker({same:watcher.same,now});
    let tracker=newTracker();
    let busy=false,stopped=false;
    const href=location.href;
    return Object.freeze({cancel(){stopped=true;},async step(){
      if(stopped||busy)return "next-inactive";
      if(location.href!==href){stopped=true;return "next-inactive";}
      if(!approved()){tracker=newTracker();return "next-inactive";}
      busy=true;
      try{
        const s=capture(watcher),readiness=picker.modelReadiness();
        const d=tracker.observe(s,readiness.ready,readiness.generating===true);
        if(!d.target||!allowAutoApply)return d.status;
        // Only a new, stable response and explicit native authorization can reach here.
        const guard=()=>!stopped&&approved()&&location.href===href&&watcher.same(d.proof,capture(watcher,true));
        if(!guard())return "next-unconfirmed";
        const result=await picker.choose(d.target.toLowerCase(),guard);
        if(!["Подтверждено: "+d.target.toLowerCase(),"Уже выбрана: "+d.target.toLowerCase()].includes(result))stopped=true;
        return result;
      }finally{busy=false;}
    }});
  }
  function report(watcher,picker){
    const model=picker.diagnose();
    if(!/^DOM: меню=[0-9]{1,2}; ползунки=[0-9]{1,2}; варианты=[0-9]{1,2}; модель=(instant|medium|high|unknown)$/.test(model))return "next-inactive";
    return model+"\n"+watcher.summary();
  }
  globalThis.PMProWebViewNext=Object.freeze({createTracker,createSession,manual,report});
  if(typeof module!=="undefined"&&module.exports)module.exports=globalThis.PMProWebViewNext;
})();
