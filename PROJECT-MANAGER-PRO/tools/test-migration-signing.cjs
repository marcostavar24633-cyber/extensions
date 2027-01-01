// Synthetic, ephemeral test identities only; never supply a release secret.
"use strict";
const fs=require("node:fs"), vm=require("node:vm"), assert=require("node:assert/strict"), c=require("node:crypto");
const {TextEncoder,TextDecoder}=require("node:util");
const html=fs.readFileSync(process.argv[2]||require("node:path").join(__dirname,"AutoClick-Migration-Signing.html"),"utf8");
const ctx=vm.createContext({crypto:c.webcrypto,TextEncoder,TextDecoder,btoa,atob});
const [core,ui]=Array.from(html.matchAll(/<script>([\s\S]*?)<\/script>/g), m=>m[1]);new vm.Script(ui);vm.runInContext(core,ctx);
const run=(code)=>vm.runInContext(code,ctx);
(async()=>{
 assert.ok(html.includes("default-src 'none'")&&html.includes("AUTOCLICK_MIGRATION_SIGNING_BUNDLE")&&!html.includes("/settings/secrets/actions/new"));
 const fixture=await run("generate()");
 ctx.fixture=fixture;
 await run("prove(fixture)");
 const cert=new c.X509Certificate(Buffer.from(fixture.cert,"base64"));
 const key=c.createPrivateKey({key:Buffer.from(fixture.key,"base64"),format:"der",type:"pkcs8"});
 assert.ok(cert.checkPrivateKey(key));assert.ok(cert.verify(cert.publicKey));assert.equal(cert.publicKey.asymmetricKeyDetails.modulusLength,3072);
 assert.equal(cert.fingerprint256.replaceAll(":","").toLowerCase(),fixture.sha256);
 ctx.pw="ephemeral-test-passphrase-only-never-use";
 ctx.saved=await run("backup(fixture,pw)");
 const recovered=await run("unlock(saved,pw)");assert.equal(recovered.sha256,fixture.sha256);
 await assert.rejects(run("unlock(saved,'wrong-password')"));
 await assert.rejects(run("unlock({...saved,v:1},pw)"));
 await assert.rejects(run("unlock({...saved,purpose:'other'},pw)"));
 await assert.rejects(run("prove({...fixture,sha256:'0'.repeat(64)})"));
 ctx.other=await run("generate()");
 await assert.rejects(run("prove({...fixture,key:other.key})"));
 assert.notEqual(ctx.other.sha256,fixture.sha256);
 console.log("PASS: certificate, independent key match, AES backup recovery, wrong password, legacy/purpose mismatch, altered fingerprint, different private key, independent identities; no secrets emitted.");
})().catch(()=>{console.error("FAIL: synthetic migration signing test");process.exitCode=1;});
