import { DurableObject } from "cloudflare:workers";
const json = (value,status=200) => Response.json(value,{status,headers:{"Cache-Control":"no-store"}});
export default {
 async fetch(request,env){
  if(!env.CONTROL_TOKEN || request.headers.get("Authorization") !== "Bearer "+env.CONTROL_TOKEN) return json({error:"Unauthorized"},401);
  const match = new URL(request.url).pathname.match(/^\/sessions\/([a-zA-Z0-9_-]{1,64})$/);
  if(!match) return json({error:"Not found"},404);
  return env.SESSIONS.get(env.SESSIONS.idFromName(match[1])).fetch(request);
 }
};
export class Session extends DurableObject {
 async fetch(request){
  const storage=this.ctx.storage;
  if(request.method==="GET") return json(await storage.get("state") ?? {status:"stopped",revision:0,completed:0,command:"",interval:5});
  if(request.method!=="PATCH") return json({error:"Method not allowed"},405);
  let input;
  try {input=await request.json();} catch {return json({error:"Invalid JSON"},400);}
  if(!input || typeof input!=="object" || Array.isArray(input)) return json({error:"Invalid input"},400);
  const allowed=["revision","command","interval","status"];
  if(Object.keys(input).some(k=>!allowed.includes(k))) return json({error:"Unknown field"},400);
  if(!Number.isSafeInteger(input.revision) || (input.command!==undefined && (typeof input.command!=="string" || input.command.length>16000)) || (input.interval!==undefined && (!Number.isInteger(input.interval)||input.interval<1||input.interval>3600)) || (input.status!==undefined && !["stopped","paused","ready"].includes(input.status))) return json({error:"Invalid settings"},400);
  return storage.transaction(async tx=>{
   const state=await tx.get("state") ?? {status:"stopped",revision:0,completed:0,command:"",interval:5};
   if(state.revision!==input.revision)return json({error:"Revision conflict",state},409);
   const next={...state,...input,revision:state.revision+1,updatedAt:new Date().toISOString()};
   if(next.status==="ready"&&!next.command.trim())return json({error:"Command required"},400);
   await tx.put("state",next);
   return json(next);
  });
 }
}
