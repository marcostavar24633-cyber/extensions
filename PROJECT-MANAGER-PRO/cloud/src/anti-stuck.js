export function evaluateProgress(previous,current,unchanged=0){
 if(!current?.head || !Array.isArray(current.checks) || current.truncated)return {action:"wait",reason:"Incomplete evidence",unchanged};
 if(current.checks.some(c=>c.status!=="completed"))return {action:"wait",reason:"CI running",unchanged};
 if(current.checks.some(c=>["failure","timed_out","action_required"].includes(c.conclusion)))return {action:"review",reason:"CI requires investigation",unchanged};
 if(!previous?.head || previous.head!==current.head)return {action:"continue",reason:"New commit observed",unchanged:0};
 const count=unchanged+1;
 return {action:count>=5?"switch_direction":count>=3?"review":"continue",reason:"No new commit observed",unchanged:count};
}

// Select only explicitly approved, independent backlog work. Never bypass a blocker.
export function selectAlternative(tasks,blockedId){
 return tasks.filter(t=>t.id!==blockedId && t.approved===true && t.status==="ready" && Array.isArray(t.dependencies) && t.dependencies.length===0 && Number.isFinite(t.priority)).sort((a,b)=>b.priority-a.priority || String(a.id).localeCompare(String(b.id)))[0]??null;
}
