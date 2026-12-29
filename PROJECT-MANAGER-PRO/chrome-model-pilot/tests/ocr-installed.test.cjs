const assert=require('node:assert/strict');
const {chromium}=require('playwright');
const path=require('node:path'),fs=require('node:fs'),os=require('node:os');
const ext=path.resolve(process.argv[2]||'chrome-pilot-dist');
(async()=>{
 const profile=fs.mkdtempSync(path.join(os.tmpdir(),'pmp-ocr-'));
 const ctx=await chromium.launchPersistentContext(profile,{channel:'chromium',headless:true,viewport:{width:1250,height:950},args:['--disable-extensions-except='+ext,'--load-extension='+ext,'--disable-background-networking','--disable-sync','--disable-component-update','--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE localhost']});
 try{
  const requests=[];await ctx.route('http://**/*',r=>{requests.push(r.request().url());return r.abort();});await ctx.route('https://**/*',r=>{requests.push(r.request().url());return r.abort();});
  const sw=ctx.serviceWorkers()[0]||await ctx.waitForEvent('serviceworker',{timeout:15000});assert.equal(await sw.evaluate(()=>chrome.runtime.getManifest().version),'0.4.15');
  const p=ctx.pages()[0]||await ctx.newPage();await p.goto('about:blank');
  for(const [target,dark] of [['MEDIUM',false],['HIGH',true],['STOP',false],['INSTANT',true]]){
   const image=await p.evaluate(({target,dark})=>{const c=document.createElement('canvas'),x=c.getContext('2d');x.font='36px Arial';const t='MODEL_NEXT: '+target;c.width=Math.ceil(x.measureText(t).width)+14;c.height=52;x.fillStyle=dark?'#212121':'#fff';x.fillRect(0,0,c.width,c.height);x.font='36px Arial';x.fillStyle=dark?'#f5f5f5':'#161616';x.textBaseline='middle';x.fillText(t,7,26);return c.toDataURL();},{target,dark});
   const output=await sw.evaluate(async image=>{await chrome.offscreen.createDocument({url:'ocr-page.html',reasons:['WORKERS'],justification:'Offline synthetic OCR test'});try{const ping=await Promise.race([chrome.runtime.sendMessage({type:'ocr-local-ping'}),new Promise(r=>setTimeout(()=>r({ok:false,reason:'ping-timeout'}),3000))]);if(!ping?.ok)return ping||{ok:false,reason:'ping-no-reply'};return await Promise.race([chrome.runtime.sendMessage({type:'ocr-local-line',image}),new Promise(r=>setTimeout(()=>r({ok:false,reason:'controller-timeout'}),22000))]);}finally{await chrome.offscreen.closeDocument();}},image);
   assert.deepEqual(output,{ok:true,target},'local OCR '+target+' / '+dark);
  }
  assert.deepEqual(requests,[],'OCR may not use web requests');
  console.log('PASS: installed MV3 local WASM OCR, four recognized directives, light/dark, no network');
 }finally{await ctx.close();fs.rmSync(profile,{recursive:true,force:true});}
})().catch(err=>{console.error(err);process.exitCode=1;});
