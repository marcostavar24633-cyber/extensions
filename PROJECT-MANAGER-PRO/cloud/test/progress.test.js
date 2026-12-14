import test from "node:test";
import assert from "node:assert/strict";
import {inspectProgress} from "../src/progress.js";
test("retry one transient read and inspect only returned SHA",async()=>{
 const paths=[];
 const snap=await inspectProgress("a/b","feature/x","mock",async(url,options)=>{
  paths.push(url);
  assert.equal(options.redirect,"error");
  if(paths.length===1)return new Response(null,{status:503});
  return Response.json(paths.length===2?[{sha:"abc"}]:{total_count:2,check_runs:[]});
 });
 assert.equal(paths.length,3);
 assert.match(paths[2],/commits\/abc\/check-runs/);
 assert.equal(snap.truncated,true);
});
test("no retry on limits or explicit backoff",async()=>{
 for(const status of [403,429,503]){
  let calls=0;
  await assert.rejects(inspectProgress("a/b","b","mock",async()=>{
   calls++;
   return new Response(null,{status,headers:{"retry-after":"60"}});
  }));
  assert.equal(calls,1);
 }
});
