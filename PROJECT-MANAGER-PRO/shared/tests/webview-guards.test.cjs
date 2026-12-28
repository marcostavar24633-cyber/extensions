const assert=require("node:assert/strict");
const fs=require("node:fs");
const path=require("node:path");
const vm=require("node:vm");
const moduleSource=name=>fs.readFileSync(path.resolve(__dirname,"..",name),"utf8");
(async()=>{
  let touched=0;
  const ctx=vm.createContext({
    performance:{now:()=>10000},
    location:{origin:"https://auth.openai.com",pathname:"/c/test",href:"https://auth.openai.com/c/test"},
    document:{visibilityState:"visible",hasFocus:()=>true,querySelectorAll:()=>{touched++; throw Error("Unexpected DOM touch");}}
  });
  vm.runInContext(moduleSource("webview-quick.js"),ctx);
  vm.runInContext(moduleSource("webview-chat-scroll.js"),ctx);
  const api=ctx.PMProNativeQuick, scroll=ctx.PMProChatScroll;
  assert.match(await api.sendNative(0),/действие не подтверждено/);
  assert.match(await api.sendNative(-1,()=>true),/действие не подтверждено/);
  assert.match(await api.sendNative(6,()=>true),/действие не подтверждено/);
  assert.match(await api.sendNative("0",()=>true),/действие не подтверждено/);
  assert.match(await api.sendNative(0,()=>true),/Откройте активный чат/);
  assert.equal(scroll.jumpOnce(),"scroll-inactive");
  ctx.location.origin="https://chatgpt.com";
  ctx.location.pathname="/auth/login";
  assert.match(await api.sendNative(0,()=>true),/Не распознан адрес/);
  assert.equal(scroll.jumpOnce(),"scroll-inactive");
  ctx.location.pathname="/c/test";
  ctx.document.visibilityState="hidden";
  assert.match(await api.sendNative(0,()=>true),/Чат не виден/);
  assert.equal(scroll.jumpOnce(),"scroll-inactive");
  ctx.document.visibilityState="visible";
  ctx.document.hasFocus=()=>false;
  assert.match(await api.sendNative(0,()=>true),/Чат не в фокусе/);
  assert.equal(scroll.jumpOnce(),"scroll-inactive");
  assert.equal(touched,0);
  console.log("PASS: 13 fail-closed guard checks (no DOM access)");
})().catch(err=>{console.error(err);process.exitCode=1;});
