/* No browser/account: mocked Chrome runtime to exercise consent and two-sample guards. */
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=fs.readFileSync(require.resolve('../visual-reader.js'),'utf8');
(async()=>{
 let now=100,listener,captures=0,response=['MEDIUM','MEDIUM'],epoch=0,focus=true;
 const anchor={rect:{x:10,y:15,w:180,h:24},viewport:{w:1000,h:700}};
 const callbacks={};
 const c={location:{href:'https://chatgpt.com/c/abc',pathname:'/c/abc'},document:{visibilityState:'visible',hasFocus:()=>focus,addEventListener:(k,fn)=>callbacks[k]=fn},window:{addEventListener:(k,fn)=>callbacks[k]=fn},performance:{now:()=>now},setTimeout:fn=>{now+=1100;queueMicrotask(fn);},chrome:{runtime:{id:'ext',onMessage:{addListener:fn=>listener=fn},sendMessage:async m=>{if(m.type==='visual-capture'){captures++;return {ok:true,target:response.shift()};}return {ok:true};}}},PMProResponseWatcher:{visualTail:()=>({anchor,epoch,rect:anchor.rect,viewport:anchor.viewport}),sameVisual:(a,b)=>a.epoch===b.epoch},console};
 vm.createContext(c);vm.runInContext(source,c);const v=c.PMProVisual.create(()=>{}),enable=()=>listener({type:'visual-enabled',token:'12345678-1234-1234-1234-123456789abc',href:c.location.href},{id:'ext'},()=>{});
 assert.equal(await v.read({},()=>true,101),null);assert.equal(captures,0);
 listener({type:'visual-enabled',token:'12345678-1234-1234-1234-123456789abc',href:c.location.href},{id:'other'},()=>{});assert.equal(v.active(),false);
 enable();assert.equal(v.active(),true);assert.equal(await v.read({},()=>true,99),null);assert.equal(captures,0);
 let result=await v.read({},()=>true,101);assert.equal(result.target,'MEDIUM');assert.equal(captures,2);assert.equal(v.valid(result,{}),true);
 epoch++;assert.equal(v.valid(result,{}),false);response=['HIGH','MEDIUM'];assert.equal(await v.read({},()=>true,101),null);assert.equal(captures,4);
 callbacks.blur();assert.equal(v.active(),false);assert.equal(await v.read({},()=>true,101),null);assert.equal(captures,4);
 enable();focus=false;assert.equal(await v.read({},()=>true,now+1),null);assert.equal(captures,4);
 console.log('PASS: consent, fresh generation, two matching OCR samples, changed anchor, mismatch and focus revocation');
})().catch(e=>{console.error(e);process.exitCode=1;});
