import test from "node:test";
import assert from "node:assert/strict";
import {transition} from "../src/queue.js";
const queued={status:"queued",attempts:0};
test("claim is idempotent",()=>{const event={id:"a",type:"claim"};const job=transition(queued,event,0);assert.equal(transition(job,event,1),job);assert.throws(()=>transition(job,{id:"b",type:"claim"},1));});
test("expired work is never automatically repeated",()=>{const job=transition(queued,{id:"a",type:"claim"},0);const expired=transition(job,{id:"b",type:"expire"},120000);assert.equal(expired.status,"uncertain");assert.throws(()=>transition(expired,{id:"c",type:"claim"},120001));});
test("completion requires matching lease",()=>{const job=transition(queued,{id:"a",type:"claim"},0);assert.throws(()=>transition(job,{id:"b",type:"complete",claimId:"wrong"},1));assert.equal(transition(job,{id:"c",type:"complete",claimId:"a"},1).status,"completed");});
