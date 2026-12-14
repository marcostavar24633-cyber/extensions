const green=s=>s && !s.truncated && s.checks?.length>0 &&
 s.checks.every(c=>c.status==="completed" && c.conclusion==="success");
const stalled=count=>count>=5?"switch_direction":count>=3?"review":"continue";

export function evaluateProgress(previous,current,unchanged=0){
 if(!current?.head || !Array.isArray(current.checks) || current.truncated)return {action:"wait",reason:"Incomplete evidence",unchanged};
 if(!current.checks.length)return {action:"wait",reason:"No CI evidence",unchanged};
 if(current.checks.some(c=>c.status!=="completed"))return {action:"wait",reason:"CI running",unchanged};
 if(current.checks.some(c=>c.conclusion!=="success"))return {action:"review",reason:"CI requires investigation",unchanged};
 if(!previous?.head || previous.head!==current.head)return {action:"continue",reason:"New commit observed",unchanged:0};
 const count=unchanged+1;
 return {action:stalled(count),reason:"No new commit observed",unchanged:count};
}

// Select only explicitly approved, independent backlog work. Never bypass a blocker.
export function selectAlternative(tasks,blockedId){
 return tasks.filter(t=>t.id!==blockedId && t.approved===true && t.status==="ready" && Array.isArray(t.dependencies) && t.dependencies.length===0 && Number.isFinite(t.priority)).sort((a,b)=>b.priority-a.priority || String(a.id).localeCompare(String(b.id)))[0]??null;
}

// A poll is not a development iteration. Count at most once per minute and
// ignore slower requests superseded by a more recent observation.
export function assessSnapshot(prior,snapshot,started){
 if(prior && prior.started>=started)return prior;
 const same=prior?.snapshot.head===snapshot.head;
 const count=same ? prior.assessment.unchanged : 0;
 let assessment=evaluateProgress(prior?.snapshot,snapshot,count);
 let countedAt=same ? prior.countedAt : started;
 if(assessment.unchanged>count){
  const resumed=!green(prior.snapshot);
  if(resumed || started-countedAt<60000){
   assessment={action:stalled(count),reason:"No new observation interval",unchanged:count};
   if(resumed)countedAt=started;
  }else countedAt=started;
 }
 return {started,countedAt,snapshot,assessment};
}
