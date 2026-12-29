/* Mock browser chrome APIs, verify active tab/session and bounded crop guards. */
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=fs.readFileSync(require.resolve('../visual-background.js'),'utf8');
(async()=>{
 let clock=10000,token,captures=0,opened=false,focus=true,active=1,recognized=0,events={};
 const event=name=>({addListener:fn=>events[name]=fn});const href='https://chatgpt.com/c/abc';const tab={id:1,windowId:3,url:href,active:true};
 const chrome={action:{onClicked:event('action'),setBadgeText:async()=>{},setBadgeBackgroundColor:async()=>{}},tabs:{onActivated:event('activate'),onRemoved:event('remove'),onUpdated:event('update'),sendMessage:async(id,m)=>{if(m.type==='visual-enabled')token=m.token;return {ok:true};},get:async()=>({...tab,active:active===1}),query:async()=>[{id:active}],captureVisibleTab:async()=>{captures++;return 'data:image/png;base64,AA==';}},windows:{onFocusChanged:event('focus'),get:async()=>({focused:focus})},runtime:{id:'ext',onMessage:event('message'),openOptionsPage:async()=>{},getURL:name=>'chrome-extension://ext/'+name,getContexts:async()=>opened?[{}]:[],sendMessage:async m=>{assert.equal(m.type,'ocr-local-line');assert.ok(m.image.startsWith('data:image/png;base64,'));recognized++;return {ok:true,target:'HIGH'};}},offscreen:{createDocument:async()=>{assert.equal(opened,false);opened=true;},closeDocument:async()=>{opened=false;}}};
 const c={chrome,URL,crypto:{randomUUID:()=> '12345678-1234-1234-1234-123456789abc'},Date:{now:()=>clock},atob,btoa,Blob,Uint8Array,Math,Number,createImageBitmap:async()=>({width:1000,height:800,close(){}}),OffscreenCanvas:class{getContext(){return {drawImage(){}};}async convertToBlob(){return new Blob([0],{type:'image/png'});}},setTimeout,clearTimeout,console};
 vm.createContext(c);vm.runInContext(source,c);
 const sender={id:'ext',frameId:0,tab:{id:1,windowId:3},url:href};const request=(t=token,rect={x:20,y:60,w:180,h:24},s=sender)=>new Promise(resolve=>events.message({type:'visual-capture',token:t,rect,viewport:{w:1000,h:800}},s,resolve));
 assert.equal((await request()).ok,false);assert.equal(captures,0);
 await events.action(tab);assert.ok(token);
 assert.equal((await request('wrong')).ok,false);assert.equal((await request(token,{x:20,y:60,w:700,h:24})).ok,false);assert.equal((await request(token,undefined,{...sender,frameId:1})).ok,false);assert.equal(captures,0);
 const valid=await request();assert.equal(valid.ok,true);assert.equal(valid.target,'HIGH');assert.equal(captures,1);assert.equal(recognized,1);assert.equal(opened,false);
 assert.equal((await request()).ok,false,'rate guard');clock+=1200;
 active=2;events.activate({tabId:2,windowId:3});assert.equal((await request()).ok,false);assert.equal(captures,1);
 active=1;await events.action(tab);focus=false;clock+=1200;assert.equal((await request()).ok,false);assert.equal(captures,1);
 console.log('PASS: activeTab opt-in, token/frame binding, crop bound, rate limit, tab/focus revocation and offscreen cleanup');
})().catch(e=>{console.error(e);process.exitCode=1;});
