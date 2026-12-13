import test from "node:test";
import assert from "node:assert/strict";
import {assessSnapshot,evaluateProgress,selectAlternative} from "../src/anti-stuck.js";
const snapshot={head:"abc",checks:[{status:"completed",conclusion:"success"}],truncated:false};
test("new commit resets stagnation",()=>assert.equal(evaluateProgress({head:"old"},snapshot,4).unchanged,0));
test("persistent stagnation switches direction",()=>assert.equal(evaluateProgress(snapshot,snapshot,4).action,"switch_direction"));
test("running CI does not count as stagnation",()=>assert.equal(evaluateProgress(snapshot,{...snapshot,checks:[{status:"in_progress"}]},4).action,"wait"));
test("only approved independent tasks selected",()=>{
 const task={id:"ui",approved:true,status:"ready",dependencies:[],priority:2};
 assert.equal(selectAlternative([task,{...task,id:"blocked",priority:9},{...task,id:"unsafe",approved:false,priority:10}], "blocked").id,"ui");
 assert.equal(selectAlternative([{...task,dependencies:["blocked"]}],"blocked"),null);
});
test("polling, stale responses and pending CI never manufacture stagnation",()=>{
 const first=assessSnapshot(null,snapshot,0);
 const poll=assessSnapshot(first,snapshot,59000);
 assert.equal(poll.assessment.unchanged,0);
 const next=assessSnapshot(poll,snapshot,60000);
 assert.equal(next.assessment.unchanged,1);
 assert.equal(assessSnapshot(next,{...snapshot,head:"old"},12),next);
 const running=assessSnapshot(next,{...snapshot,checks:[]},130000);
 assert.equal(running.assessment.action,"wait");
 assert.equal(assessSnapshot(running,snapshot,160000).assessment.unchanged,1);
});
test("cancelled or missing conclusions never indicate success",()=>{
 for(const conclusion of ["cancelled","action_required",null,"skipped"]){
  const current={...snapshot,checks:[{status:"completed",conclusion}]};
  assert.equal(evaluateProgress(null,current).action,"review");
 }
});
