// Exercise the actual supplied public download router with exact signed release bytes.
// Local fixture only: no production upload/publish or stored admin credentials.
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import {createReadStream} from 'node:fs';
import {createHash} from 'node:crypto';
import os from 'node:os';
import path from 'node:path';
import {once} from 'node:events';
import express from 'express';
import {createUpdateCenter} from '../serverpc/updater/update-center.mjs';
import {releaseMetadata} from '../serverpc/updater/release-policy.mjs';
const [androidArg,questArg,outArg]=process.argv.slice(2);
assert(androidArg&&questArg&&outArg,'Pass signed Android APK, signed Quest APK and output report JSON');
const root=await fs.mkdtemp(path.join(os.tmpdir(),'spudzware-mobile-delivery-'));await fs.mkdir(path.join(root,'files'));
const hashFile=async file=>{const hash=createHash('sha256');for await(const bytes of createReadStream(file))hash.update(bytes);return hash.digest('hex');};
const signer='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0';
const releases=[];
for(const [file,platform,version,code,pkg] of [[androidArg,'android','0.6.0-launcher-flow-dev19',4019,'net.spudzware.launcher.mobile'],[questArg,'quest-arm64','0.7.0-quest-launcher-flow-dev24',4024,'net.spudzware.launcher.quest']]){
 const artifact=path.resolve(file),sha256=await hashFile(artifact),filename=sha256+'-'+path.basename(artifact),size=(await fs.stat(artifact)).size;
 const input={platform,channel:'dev',version,versionCode:code,packageId:pkg,signerSha256:signer,filename,sha256,notes:'Shared canonical managed paths and safe existing receipt recovery.',required:false};
 const release={...releaseMetadata(input),size,pubDate:new Date().toISOString()};await fs.link(artifact,path.join(root,'files',filename));releases.push(release);
}
await fs.writeFile(path.join(root,'launcher-releases.json'),JSON.stringify({schema:2,channels:{dev:Object.fromEntries(releases.map(r=>[r.platform,r]))},publishedFiles:releases.map(r=>r.filename)}));
const app=express();app.use(createUpdateCenter({dataDir:root}));const server=app.listen(0,'127.0.0.1');await once(server,'listening');const origin=`http://127.0.0.1:${server.address().port}`;const checks=[];
try {
 for(const r of releases){
  const latest=await fetch(`${origin}/api/launcher/update/check?platform=${r.platform}&channel=dev&currentVersion=0.0.0`);assert.equal(latest.status,200);const metadata=await latest.json();assert.equal(metadata.sha256,r.sha256);assert.equal(metadata.packageId,r.packageId);assert.equal(metadata.signerSha256,signer);assert.equal(metadata.versionCode,r.versionCode);
  const route=new URL(metadata.url).pathname,response=await fetch(origin+route);assert.equal(response.status,200);assert.equal(response.headers.get('content-type'),'application/vnd.android.package-archive');assert.equal(Number(response.headers.get('content-length')),r.size);
  const h=createHash('sha256');let received=0;for await(const bytes of response.body){h.update(bytes);received+=bytes.length;}assert.equal(received,r.size);assert.equal(h.digest('hex'),r.sha256);
  const head=await fetch(origin+route,{method:'HEAD'});assert.equal(head.status,200);assert.equal(Number(head.headers.get('content-length')),r.size);
  const range=await fetch(origin+route,{headers:{Range:'bytes=0-4095'}});assert.equal(range.status,206);assert.equal(Number(range.headers.get('content-length')),4096);assert.equal((await range.arrayBuffer()).byteLength,4096);
  checks.push({platform:r.platform,packageId:r.packageId,versionCode:r.versionCode,versionName:r.version,sha256:r.sha256,bytes:received,contentType:response.headers.get('content-type'),fullTransfer:'PASS',downloadedHash:'PASS',HEAD:'PASS',range:'PASS',publishMetadata:r});
 }
 const result={scope:'Local HTTP fixture using actual supplied update router and exact final signed APKs. Does not claim production deployment or physical installation.',checks};await fs.writeFile(path.resolve(outArg),JSON.stringify(result,null,2)+'\n');console.log(JSON.stringify(result));
}finally{server.closeAllConnections();await new Promise(resolve=>server.close(resolve));await fs.rm(root,{recursive:true,force:true});}
