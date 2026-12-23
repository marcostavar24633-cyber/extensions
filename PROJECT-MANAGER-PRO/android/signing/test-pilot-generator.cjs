const fs=require('node:fs');
const assert=require('node:assert/strict');
const {X509Certificate,createPrivateKey}=require('node:crypto');
const {spawnSync}=require('node:child_process');
const html=fs.readFileSync(__dirname+'/AutoClick-PILOT-Signing.html','utf8');
const lib=html.split('<script>')[1].split('</script>')[0];
const {generate,backup,unlock}=new Function(lib+';return {generate,backup,unlock}')();
(async()=>{
 const bundle=await generate();
 const password=crypto.randomUUID();
 const file=await backup(bundle,password);
 assert.deepEqual(await unlock(file,password),bundle);
 await assert.rejects(unlock(file,"wrong"));
 const cert=new X509Certificate(Buffer.from(bundle.cert,'base64'));
 assert(cert.verify(cert.publicKey));
 assert(cert.checkPrivateKey(createPrivateKey({key:Buffer.from(bundle.key,'base64'),format:'der',type:'pkcs8'})));
 assert.equal(cert.fingerprint256.replaceAll(':','').toLowerCase(),bundle.sha256);

 const runCheck=(secret,pin=bundle.sha256)=>spawnSync('bash',[__dirname+'/sign-pilot.sh','--check'],{env:{...process.env,PILOT_SIGNING_BUNDLE:secret,PILOT_CERT_SHA256:pin},encoding:'utf8'});
 const good=runCheck(JSON.stringify(bundle));
 assert.equal(good.status,0,good.stderr);
 const reject=(secret,pin,pattern)=>{
   const result=runCheck(secret,pin);
   assert.equal(result.status,1);
   assert.match(result.stderr,pattern);
   assert(!result.stderr.includes(bundle.key));
   assert(!result.stdout.includes(bundle.key));
 };
 reject('invalid JSON',bundle.sha256,/not valid JSON/);
 reject(JSON.stringify(file),bundle.sha256,/wrong structure/);
 reject(JSON.stringify(bundle),'0'.repeat(64),/differs from/);
 reject(JSON.stringify({...bundle,cert:'not base64'}),bundle.sha256,/invalid base64/);
 reject(JSON.stringify({...bundle,cert:Buffer.from('bad cert').toString('base64')}),bundle.sha256,/certificate bytes/);
 reject(JSON.stringify({...bundle,key:(await generate()).key}),bundle.sha256,/do not form/);
 console.log('Temporary certificate, key, fingerprint, backup and signer preflight verified');
})();
