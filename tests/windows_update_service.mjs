import assert from 'node:assert/strict';
import {test,before,after} from 'node:test';
import {mkdtemp,rm} from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import express from 'express';
import crypto from 'node:crypto';
import {createWindowsService} from '../serverpc/updater/windows-service.mjs';
let root,server,old,origin,legacyRequests=[];
const publisherToken='fixture-publisher-token-00000000000000000';
const {publicKey,privateKey}=crypto.generateKeyPairSync('ed25519'),keyId=crypto.randomBytes(8);
const windowsKey=Buffer.from('untrusted comment: ephemeral test\n'+Buffer.concat([Buffer.from('Ed'),keyId,publicKey.export({format:'der',type:'spki'}).subarray(-32)]).toString('base64')).toString('base64');
function signed(bytes,version){const signature=crypto.sign(null,crypto.createHash('blake2b512').update(bytes).digest(),privateKey),comment='timestamp:1\tfile:setup.exe\tversion:'+version;return Buffer.from('untrusted comment: test\n'+Buffer.concat([Buffer.from('ED'),keyId,signature]).toString('base64')+'\ntrusted comment: '+comment+'\n'+crypto.sign(null,Buffer.concat([signature,Buffer.from(comment)]),privateKey).toString('base64')).toString('base64');}
before(async()=>{
  root=await mkdtemp(path.join(os.tmpdir(),'spudz-win-updater-'));
  const legacy=express();legacy.use((req,res)=>{legacyRequests.push({path:req.originalUrl,headers:req.headers});res.json({legacy:true,path:req.originalUrl});});
  old=legacy.listen(0,'127.0.0.1');await new Promise(r=>old.once('listening',r));
  server=createWindowsService({dataDir:root,adminToken:publisherToken,windowsKey,legacyOrigin:`http://127.0.0.1:${old.address().port}`}).listen(0,'127.0.0.1');
  await new Promise(r=>server.once('listening',r));origin=`http://127.0.0.1:${server.address().port}`;
});
after(async()=>{for(const s of [server,old]){s.closeAllConnections();await new Promise(r=>s.close(r));}await rm(root,{recursive:true,force:true});});
test('dedicated service requires secret and loopback legacy target',()=>{
  assert.throws(()=>createWindowsService({dataDir:root,adminToken:''}));
  assert.throws(()=>createWindowsService({dataDir:root,adminToken:'x'.repeat(32),legacyOrigin:'http://example.com'}));
});
test('Windows check and admin auth reach the isolated updater',async()=>{
  let r=await fetch(origin+'/api/launcher/update/check?platform=windows-x86_64&currentVersion=0.4.10');assert.equal(r.status,200);assert.equal((await r.json()).reason,'no_release');
  r=await fetch(origin+'/api/launcher/update/admin/status');assert.equal(r.status,401);
  r=await fetch(origin+'/health');assert.equal((await r.json()).service,'spudzware-windows-updater');
});
test('phone and Quest public requests keep the old backend without forwarding credentials',async()=>{
  for(const platform of ['android','quest-arm64']){
    const r=await fetch(origin+'/api/launcher/update/check?platform='+platform,{headers:{Authorization:'Bearer never-forward-publisher-secret',Cookie:'private=never-forward'}});
    assert.equal((await r.json()).legacy,true);
    const last=legacyRequests.at(-1);assert.equal(last.headers.authorization,undefined);assert.equal(last.headers.cookie,undefined);assert(last.path.endsWith(platform));
  }
});
test('old public artifact requests retain existing download paths',async()=>{
  const r=await fetch(origin+'/api/launcher/update/files/old-setup.exe',{headers:{Range:'bytes=0-5'}});
  assert.equal((await r.json()).legacy,true);assert.equal(legacyRequests.at(-1).headers.range,'bytes=0-5');
});
test('publisher refuses non-Windows release mutations',async()=>{
  const r=await fetch(origin+'/api/launcher/update/admin/publish',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({platform:'android'})});assert.equal(r.status,400);
});
test('dedicated publisher uploads, verifies, publishes and serves signed Windows bytes',async()=>{
  const bytes=Buffer.from('MZ-isolated-windows-update-fixture');const sha256=crypto.createHash('sha256').update(bytes).digest('hex');
  const authorization='Bearer '+publisherToken;
  let reply=await fetch(origin+'/api/launcher/update/admin/artifacts/setup.exe',{method:'PUT',headers:{Authorization:authorization,'X-SPUDZWARE-SHA256':sha256},body:bytes});
  assert.equal(reply.status,200);const uploaded=await reply.json();assert.equal(uploaded.published,false);
  const metadata={platform:'windows-x86_64',channel:'stable',version:'0.4.10',filename:uploaded.filename,sha256,required:false,notes:'Test only',signature:signed(bytes,'0.4.10')};
  reply=await fetch(origin+'/api/launcher/update/admin/publish',{method:'POST',headers:{Authorization:authorization,'Content-Type':'application/json'},body:JSON.stringify(metadata)});assert.equal(reply.status,200);
  reply=await fetch(origin+'/api/launcher/update/latest?platform=windows-x86_64&currentVersion=0.4.9');const manifest=await reply.json();assert.equal(manifest.version,'0.4.10');assert.equal(manifest.platforms['windows-x86_64'].sha256,sha256);
  const before=legacyRequests.length;
  reply=await fetch(origin+'/api/launcher/update/files/'+uploaded.filename);assert.equal(reply.status,200);assert.deepEqual(Buffer.from(await reply.arrayBuffer()),bytes);assert.equal(legacyRequests.length,before,'Own published files must not go to old backend');
  reply=await fetch(origin+'/api/launcher/update/latest?platform=windows-x86_64&currentVersion=0.4.10');assert.equal(reply.status,204);
});
