const assert=require("node:assert/strict");
const {report}=require("../webview-model-next.js");
const model="DOM: меню=0; ползунки=0; варианты=0; модель=high";
const response="RESPONSE: waiting; source=none; reason=no-confirmed-transcript; anchor=none; user=0; reply=0; complete=0; main=1; article=0; role=0; copy=5; edit=3; stop=0";
assert.equal(report({summary:()=>response},{diagnose:()=>model}),model+"\n"+response);
assert.equal(report({summary:()=>{throw Error("must not read")}}, {diagnose:()=>"Чат не в фокусе."}),"next-inactive");
assert.equal(report({summary:()=>{throw Error("must not read")}}, {diagnose:()=>model+"\nprivate"}),"next-inactive");
console.log("PASS: fixed model diagnostic composition and inactive/refused contexts");
