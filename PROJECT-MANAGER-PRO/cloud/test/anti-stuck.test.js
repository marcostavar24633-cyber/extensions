import test from "node:test";
import assert from "node:assert/strict";
import {evaluateProgress,selectAlternative} from "../src/anti-stuck.js";
const snapshot={head:"abc",checks:[],truncated:false};
test("new commit resets stagnation",()=>assert.equal(evaluateProgress({head:"old"},snapshot,4).unchanged,0));
test("persistent stagnation switches direction",()=>assert.equal(evaluateProgress(snapshot,snapshot,4).action,"switch_direction"));
test("running CI does not count as stagnation",()=>assert.equal(evaluateProgress(snapshot,{...snapshot,checks:[{status:"in_progress"}]},4).action,"wait"));
test("only approved independent tasks selected",()=>{
 const task={id:"ui",approved:true,status:"ready",dependencies:[],priority:2};
 assert.equal(selectAlternative([task,{...task,id:"blocked",priority:9},{...task,id:"unsafe",approved:false,priority:10}], "blocked").id,"ui");
 assert.equal(selectAlternative([{...task,dependencies:["blocked"]}],"blocked"),null);
});
