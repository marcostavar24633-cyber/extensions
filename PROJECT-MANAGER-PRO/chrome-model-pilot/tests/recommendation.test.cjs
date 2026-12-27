const assert = require("node:assert/strict");
const {parse,supported}=require("../recommendation.js");
const cases=[
 ["Готово.\nMODEL_NEXT: INSTANT","INSTANT"],["MODEL_NEXT: MEDIUM\r\n","MEDIUM"],
 ["MODEL_NEXT: STOP","STOP"],["MODEL_NEXT: HIGH","HIGH"],["MODEL_NEXT: LOW","LOW"],
 ["MODEL_NEXT: EXTRA_HIGH","EXTRA_HIGH"],["MODEL_NEXT: UNKNOWN",null],
 ["MODEL_NEXT: INSTANT\nПродолжай",null],["MODEL_NEXT: HIGH\nMODEL_NEXT: INSTANT",null],
 ["> MODEL_NEXT: INSTANT",null],["model_next: instant",null],["MODEL_NEXT: INSTANT extra",null],
 ["\x60\x60\x60\nMODEL_NEXT: MEDIUM\n\x60\x60\x60",null],
 ["~~~\nMODEL_NEXT: MEDIUM\n~~~\nMODEL_NEXT: INSTANT","INSTANT"],
 ["\x60\x60\x60\nMODEL_NEXT: MEDIUM",null],["",null],["MODEL_NEXT: INSTANT\n\n","INSTANT"]
];
for(const [input,expected] of cases)assert.equal(parse(input),expected);
for(const level of ["LOW","EXTRA_HIGH","STOP",null])assert.equal(supported(level),false);
assert.equal(supported("INSTANT"),true);assert.equal(supported("MEDIUM"),true);assert.equal(supported("HIGH"),true);
console.log("PASS: "+cases.length+" parser cases; only Instant/Medium/High actionable");
