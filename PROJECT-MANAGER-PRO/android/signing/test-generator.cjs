const fs=require('node:fs');
const assert=require('node:assert/strict');
const {X509Certificate,createPrivateKey}=require('node:crypto');
const html=fs.readFileSync(__dirname+'/AutoClick-Signing.html','utf8');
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
 if(process.argv[2])fs.writeFileSync(process.argv[2],JSON.stringify(bundle),{mode:0o600,flag:'wx'});
 console.log('Temporary certificate, key, fingerprint and backup verified');
})();
