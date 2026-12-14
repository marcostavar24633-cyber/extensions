export async function inspectProgress(repository, branch, token, fetcher=fetch) {
 if(!/^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/.test(repository) || !branch || !token) throw new Error("Invalid GitHub configuration");
 const headers={Authorization:"Bearer "+token,Accept:"application/vnd.github+json","User-Agent":"AutoClick-Pro-Cloud","X-GitHub-Api-Version":"2022-11-28"};
 const base="https://api.github.com/repos/"+repository;
 const get=async path=>{
  const request=()=>fetcher(base+path,{headers,redirect:"error",signal:AbortSignal.timeout(8000)});
  let r=await request();
  // One bounded retry for a transient upstream failure. Respect backoff and quota notices.
  if([502,503,504].includes(r.status) && !r.headers.has("retry-after")){
   await r.body?.cancel();
   await new Promise(resolve=>setTimeout(resolve,300));
   r=await request();
  }
  if(!r.ok)throw new Error("GitHub HTTP "+r.status);
  return r.json();
 };
 const commits=await get("/commits?sha="+encodeURIComponent(branch)+"&per_page=1");
 const head=commits[0]?.sha;
 if(!head)throw new Error("No branch head");
 const checks=await get("/commits/"+encodeURIComponent(head)+"/check-runs?per_page=100");
 return {head,observedAt:new Date().toISOString(),checks:checks.check_runs.map(c=>({name:c.name,status:c.status,conclusion:c.conclusion})),truncated:checks.total_count>checks.check_runs.length};
}
