/* Public, fixed-repository CI metadata only. No install or code execution. */
(function(root){
  "use strict";
  const repo="marcostavar24633-cyber/extensions",branch="codex/chrome-model-next-pilot";
  const api="https://api.github.com/repos/"+repo,web="https://github.com/"+repo;
  const manifestPath="PROJECT-MANAGER-PRO/chrome-model-pilot/manifest.json";
  const validId=n=>Number.isSafeInteger(n)&&n>0;
  const version=v=>typeof v==="string"&&/^(0|[1-9]\d{0,4})\.(0|[1-9]\d{0,4})\.(0|[1-9]\d{0,4})$/.test(v)?v.split(".").map(Number):null;
  function compare(a,b){
    const x=version(a),y=version(b);
    if(!x||!y)throw Error("Некорректная версия.");
    for(let i=0;i<3;i++)if(x[i]!==y[i])return Math.sign(x[i]-y[i]);
    return 0;
  }
  function validRun(r){return r?.status==="completed"&&r.conclusion==="success"&&r.event==="pull_request"&&r.head_branch===branch&&r.head_repository?.full_name===repo&&r.path===".github/workflows/chrome-model-pilot.yml"&&validId(r.id)&&/^[a-f0-9]{40}$/.test(r.head_sha||"");}
  const runsUrl=api+"/actions/workflows/chrome-model-pilot.yml/runs?branch="+encodeURIComponent(branch)+"&event=pull_request&status=success&per_page=10";
  function candidate(run,manifest,artifacts,current){
    if(!validRun(run)||manifest?.name!=="AutoClick Pro — Chrome MODEL_NEXT (pilot)"||manifest.manifest_version!==3)throw Error("Не подтверждена сборка AutoClick Pro.");
    const order=compare(manifest.version,current);
    const matches=Array.isArray(artifacts)?artifacts.filter(a=>a?.name==="chrome-model-pilot-unpacked-test-only"&&a.expired===false&&validId(a.id)&&validId(a.size_in_bytes)&&(!a.workflow_run||a.workflow_run.id===run.id&&a.workflow_run.head_sha===run.head_sha)):[];
    if(matches.length!==1)throw Error("ZIP не найден, просрочен или неоднозначен.");
    const a=matches[0];
    return {version:manifest.version,order,commit:run.head_sha,runId:run.id,artifactId:a.id,digest:/^sha256:[a-f0-9]{64}$/.test(a.digest||"")?a.digest:null,size:a.size_in_bytes,runUrl:web+"/actions/runs/"+run.id,downloadUrl:web+"/actions/runs/"+run.id+"/artifacts/"+matches[0].id};
  }
  async function check(current,fetcher=fetch){
    async function json(url){
      const response=await fetcher(url,{credentials:"omit",cache:"no-store",redirect:"error",signal:AbortSignal.timeout(12000),headers:{"Accept":"application/vnd.github+json"}});
      if(!response.ok)throw Error("GitHub HTTP "+response.status+".");
      return response.json();
    }
    const list=await json(runsUrl);
    const run=list.workflow_runs?.find(validRun);
    if(!run)throw Error("Нет подтверждённой CI-сборки в тестовом канале.");
    const [blob,artifacts]=await Promise.all([json(api+"/contents/"+manifestPath+"?ref="+run.head_sha),json(api+"/actions/runs/"+run.id+"/artifacts?per_page=20")]);
    if(blob.encoding!=="base64"||typeof blob.content!=="string"||blob.content.length>32000)throw Error("Manifest недоступен.");
    const manifest=JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(blob.content),c=>c.charCodeAt(0))));
    return candidate(run,manifest,artifacts.artifacts,current);
  }
  const exported=Object.freeze({compare,validRun,candidate,check,runsUrl});
  if(typeof module!=="undefined"&&module.exports)module.exports=exported;else root.PMProUpdate=exported;
})(globalThis);
