export function evaluateProgress(previous,current,unchanged=0){
 if(!current?.head || !Array.isArray(current.checks) || current.truncated)return {action:"wait",reason:"Incomplete evidence",unchanged};
 if(current.checks.some(c=>c.status!=="completed"))return {action:"wait",reason:"CI running",unchanged};
 if(current.checks.some(c=>["failure","timed_out","action_required"].includes(c.conclusion)))return {action:"review",reason:"CI requires investigation",unchanged};
 if(!previous?.head || previous.head!==current.head)return {action:"continue",reason:"New commit observed",unchanged:0};
 const count=unchanged+1;
 return {action:count>=5?"pause":count>=3?"review":"continue",reason:"No new commit observed",unchanged:count};
}
